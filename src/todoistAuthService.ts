import { type Credential, TodoistCredentials } from './todoistCredentials';

const pendingKey = 'tomato-master:oauth';
const sessionKey = 'tomato-master:todoist';

interface Session {
  access: string;
  id?: string;
  expires: number;
  account?: string;
}

function base64url(bytes: Uint8Array): string {
  return btoa(String.fromCharCode(...bytes)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

export class TodoistAuthService {
  private session?: Session;
  readonly controller = new AbortController();

  private credentials: TodoistCredentials;

  constructor(private client: string, private storage: Storage = sessionStorage) {
    this.credentials = new TodoistCredentials(client);
  }

  async restore() {
    await this.credentials.exclusive(async () => {
      const existing = await this.credentials.read();
      if (existing) {
        this.storage.removeItem(sessionKey);
        // The first API request obtains a new access token, including after an offline start.
        this.session = { id: existing.id, account: existing.account, access: '', expires: 0 };
        return;
      }
      await this.migrate();
    });
  }

  private async migrate() {
    const raw = this.storage.getItem(sessionKey);
    this.storage.removeItem(sessionKey);
    const saved = JSON.parse(String(raw));
    if (saved?.client !== this.client || !saved.access) {
      return;
    }
    const id = await this.persist(saved.refresh, undefined, saved.account);
    this.session = { id, access: saved.access, expires: saved.expires, account: saved.account };
  }

  private async persist(refresh?: string, id: string = crypto.randomUUID(), account?: string) {
    if (!refresh) {
      await this.credentials.remove();
      return undefined;
    }
    await this.credentials.write(id, refresh, account);
    return id;
  }

  get connected() {
    return !!this.session;
  }

  get account() {
    return this.session?.account;
  }

  async authorize(redirect: string): Promise<string> {
    const verifier = base64url(crypto.getRandomValues(new Uint8Array(32)));
    const state = crypto.randomUUID();
    const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(verifier));
    this.storage.setItem(pendingKey, JSON.stringify({ verifier, state, redirect, time: Date.now() }));
    return 'https://app.todoist.com/oauth/authorize?' + new URLSearchParams({
      client_id: this.client, scope: 'data:read_write', response_type: 'code', state,
      code_challenge: base64url(new Uint8Array(digest)), code_challenge_method: 'S256', redirect_uri: redirect,
    });
  }

  async callback(params: URLSearchParams, redirect: string) {
    const saved = JSON.parse(String(this.storage.getItem(pendingKey)));
    this.storage.removeItem(pendingKey);
    const code = params.has('error') ? null : params.get('code');
    if (!code || saved?.state !== params.get('state')) {
      throw new Error('Authorization failed');
    }
    await this.credentials.exclusive(() => this.redeem(saved, redirect, code));
  }

  private async redeem(saved: { redirect: string; time: number; verifier: string }, redirect: string, code: string) {
    if (saved.redirect !== redirect || Date.now() - saved.time > 600000) {
      throw new Error('Authorization expired');
    }
    await this.exchange({ grant_type: 'authorization_code', code, code_verifier: saved.verifier, redirect_uri: redirect });
  }

  async bind(account: string) {
    if (!account || !this.session) {
      throw new Error('Missing account');
    }
    this.controller.signal.throwIfAborted();
    if (this.session.id) {
      await this.credentials.bind(this.session.id, account);
    }
    this.session.account = account;
  }

  private async exchange(fields: Record<string, string>, previous?: Session) {
    const response = await fetch('https://api.todoist.com/oauth/access_token', {
      method: 'POST', body: new URLSearchParams({ client_id: this.client, ...fields }),
      signal: this.controller.signal, redirect: 'error',
    });
    if (!response.ok) {
      if (previous && [400, 401].includes(response.status)) {
        await this.forget();
      }
      throw new Error('Token exchange failed');
    }
    const data = await response.json();
    if (!data.access_token) {
      throw new Error('Missing token');
    }
    this.controller.signal.throwIfAborted();
    await this.accept(data, previous);
  }

  private async accept(data: { access_token: string; refresh_token?: string; expires_in?: number }, previous?: Session) {
    const id = await this.persist(data.refresh_token, previous?.id, previous?.account);
    this.controller.signal.throwIfAborted();
    this.session = { id, account: previous?.account, access: data.access_token,
      expires: Date.now() + (data.expires_in ?? 315360000) * 1000 };
  }

  private requireSession() {
    this.controller.signal.throwIfAborted();
    if (!this.session) {
      throw new Error('Disconnected');
    }
    return this.session;
  }

  async token(force?: boolean): Promise<string> {
    return this.credentials.exclusive(async () => {
      const saved = this.requireSession();
      const credential = await this.credentials.read();
      if (saved.id !== credential?.id) {
        this.session = undefined;
        throw new Error('Connection changed');
      }
      if (force || Date.now() + 30000 >= saved.expires) {
        await this.refresh(saved, credential);
      }
      return this.session!.access;
    });
  }

  private async refresh(saved: Session, credential?: Credential) {
    if (!credential) {
      this.session = undefined;
      throw new Error('Expired');
    }
    let token: string;
    try {
      token = await this.credentials.decrypt(credential);
    } catch {
      await this.forget();
      throw new Error('Cannot decrypt saved login');
    }
    await this.exchange({ grant_type: 'refresh_token', refresh_token: token }, saved);
  }

  private async forget() {
    this.session = undefined;
    this.storage.removeItem(sessionKey);
    this.storage.removeItem(pendingKey);
    await this.credentials.remove();
  }

  async clear() {
    await this.credentials.exclusive(async () => {
      const current = await this.credentials.read();
      if (current?.id === this.session?.id) {
        await this.forget();
      }
      this.session = undefined;
    });
  }

  async disconnect() {
    this.controller.abort();
    await this.clear();
  }
}
