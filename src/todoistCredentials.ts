import { createStore, del, get, set } from 'idb-keyval';

export interface Credential {
  id: string;
  account?: string;
  key: CryptoKey;
  iv: Uint8Array<ArrayBuffer>;
  ciphertext: ArrayBuffer;
}

export class TodoistCredentials {
  private store = createStore('tomato-master:todoist', 'credentials');

  constructor(private client: string) {}

  // Hold the lock across the exchange and the durable write of the rotated token.
  exclusive<T>(operation: () => Promise<T>) {
    return navigator.locks.request('tomato-master:todoist:' + this.client, operation);
  }

  read() {
    return get<Credential>(this.client, this.store);
  }

  remove() {
    return del(this.client, this.store);
  }

  async bind(id: string, account: string) {
    await this.exclusive(async () => {
      const current = await this.read();
      if (current?.id !== id) {
        throw new Error('Connection changed');
      }
      await set(this.client, { ...current, account }, this.store);
    });
  }

  private algorithm(id: string, iv: Uint8Array<ArrayBuffer>) {
    const additionalData = new TextEncoder().encode(JSON.stringify([this.client, id]));
    return { name: 'AES-GCM', iv, additionalData };
  }

  async write(id: string, token: string, account?: string) {
    const key = await crypto.subtle.generateKey({ name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt']);
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const ciphertext = await crypto.subtle.encrypt(this.algorithm(id, iv), key, new TextEncoder().encode(token));
    // Replace key and ciphertext atomically. No plaintext token goes to disk.
    await set(this.client, { id, account, key, iv, ciphertext }, this.store);
  }

  async decrypt({ id, key, iv, ciphertext }: Credential) {
    const bytes = await crypto.subtle.decrypt(this.algorithm(id, iv), key, ciphertext);
    return new TextDecoder().decode(bytes);
  }
}
