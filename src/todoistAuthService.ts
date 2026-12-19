const pendingKey = 'tomato-master:oauth';
const sessionKey = 'tomato-master:todoist';

interface Session {
  access: string;
  refresh?: string;
  expires: number;
  account?: string;
  client: string;
}

function base64url(bytes: Uint8Array): string {
  return btoa(String.fromCharCode(...bytes)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

export class TodoistAuthService {
  private session?: Session;
  readonly controller = new AbortController();

  constructor(private client: string, private storage: Storage = sessionStorage) {
    try {
      const saved = JSON.parse(String(storage.getItem(sessionKey)));
      if (saved?.client === client) {
        this.session = saved;
      }
    } catch {
      storage.removeItem(sessionKey);
    }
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
    await this.redeem(saved, redirect, code);
  }

  private async redeem(saved: { redirect: string; time: number; verifier: string }, redirect: string, code: string) {
    if (saved.redirect !== redirect || Date.now() - saved.time > 600000) {
      throw new Error('Authorization expired');
    }
    await this.exchange({ grant_type: 'authorization_code', code, code_verifier: saved.verifier, redirect_uri: redirect });
  }

  private save(session: Session) {
    this.controller.signal.throwIfAborted();
    this.storage.setItem(sessionKey, JSON.stringify(session));
    this.session = session;
  }

  bind(account: string) {
    if (!account || !this.session) {
      throw new Error('Missing account');
    }
    this.save({ ...this.session, account });
  }

  private async exchange(fields: Record<string, string>, account?: string) {
    const response = await fetch('https://api.todoist.com/oauth/access_token', {
      method: 'POST', body: new URLSearchParams({ client_id: this.client, ...fields }),
      signal: this.controller.signal, redirect: 'error',
    });
    if (!response.ok) {
      if ([400, 401].includes(response.status)) {
        this.clear();
      }
      throw new Error('Token exchange failed');
    }
    const data = await response.json();
    if (!data.access_token) {
      throw new Error('Missing token');
    }
    this.save({ client: this.client, account, access: data.access_token, refresh: data.refresh_token,
      expires: Date.now() + (data.expires_in ?? 315360000) * 1000 });
  }

  async token(force?: boolean): Promise<string> {
    const saved = this.session;
    if (!saved) {
      throw new Error('Disconnected');
    }
    const expiring = Date.now() + 30000 >= saved.expires;
    if (force || expiring) {
      if (!saved.refresh) {
        this.clear();
        throw new Error('Expired');
      }
      await this.exchange({ grant_type: 'refresh_token', refresh_token: saved.refresh }, saved.account);
    }
    return this.session!.access;
  }

  clear() {
    this.storage.removeItem(sessionKey);
    this.storage.removeItem(pendingKey);
    this.session = undefined;
  }

  disconnect() {
    this.controller.abort();
    this.clear();
  }
}
