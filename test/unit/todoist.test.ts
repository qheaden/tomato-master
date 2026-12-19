import { IDBFactory } from 'fake-indexeddb';
import { TodoistCredentials } from '../../src/todoistCredentials';
import { beforeEach, afterEach, expect, test, vi } from 'vitest';
import { createHash } from 'node:crypto';
import { TodoistAuthService } from '../../src/todoistAuthService';
import { TodoistSyncService } from '../../src/todoistSyncService';
import { TodoistApi } from '../../src/todoistApi';
import { TaskManager } from '../../src/taskManager';

function storage() {
  const entries = new Map<string, string>();
  return {
    getItem: (key: string) => entries.get(key) ?? null,
    setItem: (key: string, value: string) => entries.set(key, value),
    removeItem: (key: string) => entries.delete(key),
  } as Storage;
}

const redirect = 'http://localhost:5173/';
const request = vi.fn();
beforeEach(() => {
  vi.stubGlobal('indexedDB', new IDBFactory());
  if (!navigator.locks) {
    let queue = Promise.resolve();
    vi.stubGlobal('navigator', { locks: { request: (_name: string, run: () => Promise<void>) => {
      const result = queue.then(run);
      queue = result.catch(() => undefined);
      return result;
    } } });
  }
});
afterEach(() => {
  request.mockReset();
  vi.unstubAllGlobals();
});

async function login(expires = 3600) {
  vi.stubGlobal('fetch', request);
  const store = storage();
  const auth = new TodoistAuthService('client', store);
  const params = new URL(await auth.authorize(redirect)).searchParams;
  request.mockResolvedValueOnce(Response.json({ access_token: 'abc', refresh_token: 'first', expires_in: expires }));
  await auth.callback(new URLSearchParams({ state: params.get('state')!, code: 'code' }), redirect);
  return { auth, store, params };
}

test('PKCE proves possession of the verifier and refresh rotates credentials across reloads', async () => {
  const { auth, store, params } = await login(5);
  const body = request.mock.calls[0][1].body;
  expect(body.has('client_secret')).toBe(false);
  expect(params.get('code_challenge_method')).toBe('S256');
  expect(createHash('sha256').update(body.get('code_verifier')).digest('base64url')).toBe(params.get('code_challenge'));
  request.mockResolvedValueOnce(Response.json({ access_token: 'new', refresh_token: 'second' }));
  expect(await auth.token()).toBe('new');
  expect(request.mock.calls[1][1].body.get('refresh_token')).toBe('first');
  const restored = new TodoistAuthService('client', store);
  await restored.restore();
  request.mockResolvedValueOnce(new Response(null, { status: 400 }));
  await expect(restored.token(true)).rejects.toThrow();
  expect(request.mock.calls[2][1].body.get('refresh_token')).toBe('second');
  expect(restored.connected).toBe(false);
});

test('rejects denial, wrong state and replay before exchange', async () => {
  vi.stubGlobal('fetch', request);
  const auth = new TodoistAuthService('client', storage());
  const params = new URL(await auth.authorize(redirect)).searchParams;
  await expect(auth.callback(new URLSearchParams('state=bad&code=x'), redirect)).rejects.toThrow();
  params.set('code', 'x');
  await expect(auth.callback(params, redirect)).rejects.toThrow();
  const denied = new URL(await auth.authorize(redirect)).searchParams;
  denied.set('error', 'access_denied');
  await expect(auth.callback(denied, redirect)).rejects.toThrow();
  expect(request).not.toHaveBeenCalled();
});

test('pagination follows opaque cursors and rate limits prevent immediate retries', async () => {
  const { auth } = await login();
  const api = new TodoistApi(auth);
  request.mockResolvedValueOnce(Response.json({ results: [{ id: 'one' }], next_cursor: 'x+y' }))
    .mockResolvedValueOnce(Response.json({ results: [{ id: 'two' }] }));
  expect((await api.tasks()).map(t => t.id)).toEqual(['one', 'two']);
  expect(request.mock.calls[2][0]).toContain('cursor=x%2By');
  request.mockResolvedValueOnce(new Response(null, { status: 429 }));
  await expect(api.tasks()).rejects.toThrow();
  await expect(api.tasks()).rejects.toThrow('Rate limited');
  expect(request).toHaveBeenCalledTimes(4);
});

test('offline create and completion survive reload, retry with stable IDs and reopen a recurring task', async () => {
  const { auth } = await login();
  await auth.bind('a');
  const config = { storage: storage(), onTasksChanged: vi.fn() };
  const tasks = new TaskManager(config);
  tasks.connect('a');
  tasks.addTask('Daily');
  tasks.completeTask('1');
  const status = vi.fn();
  request.mockRejectedValueOnce(new Error('offline')).mockRejectedValueOnce(new Error('offline'));
  await new TodoistSyncService(tasks, auth, status).sync();
  const command = (body: URLSearchParams) => JSON.parse(body.get('commands')!)[0];
  const original = command(request.mock.calls[1][1].body);
  const restored = new TaskManager(config);
  const writes: any[] = [];
  request.mockImplementation(async (url, init) => {
    if (url.endsWith('/sync')) {
      const cmd = command(init.body);
      writes.push(cmd);
      return Response.json({ sync_status: { [cmd.uuid]: 'ok' }, temp_id_mapping: { [cmd.temp_id]: 'remote' } });
    }
    return Response.json({ results: [{ id: 'remote', content: 'Tomorrow' }] });
  });
  await new TodoistSyncService(restored, auth, status).sync();
  expect(writes.map(cmd => cmd.type)).toEqual(['item_add', 'item_close']);
  expect(writes[0].uuid).toBe(original.uuid);
  expect(writes[1].args.id).toBe('remote');
  expect(restored.getIncompleteTasks().map(t => t.text)).toEqual(['Tomorrow']);
  expect(restored.pending('a')).toHaveLength(0);
});

test('preserves ordering and local tasks, hides deletions and isolates accounts', () => {
  const tasks = new TaskManager({ onTasksChanged: vi.fn() });
  tasks.addTask('Local');
  tasks.connect('a');
  const remote = [{ id: '1', content: 'Same' }, { id: '2', content: 'Same' }];
  tasks.reconcile(remote);
  tasks.moveTaskBefore('3', '2');
  tasks.reconcile(remote);
  expect(tasks.getTasks().map(t => t.id)).toEqual(['1', '3', '2']);
  tasks.deleteTask('2');
  tasks.reconcile(remote);
  expect(tasks.getTasks().map(t => t.id)).toEqual(['1', '3']);
  tasks.addTask('Mine');
  tasks.connect('b');
  expect(tasks.getTasks().map(t => t.text)).toEqual(['Local', 'Mine']);
  expect(tasks.pending('b')).toHaveLength(0);
});

test('moving an import to the bottom retains its link through remote rename and completion', () => {
  const tasks = new TaskManager({ onTasksChanged: vi.fn() });
  tasks.connect('a');
  tasks.reconcile([{ id: 'a', content: 'First' }, { id: 'b', content: 'Second' }]);
  tasks.moveTaskToEnd('1');
  expect(tasks.pending('a')).toHaveLength(0);
  tasks.reconcile([{ id: 'a', content: 'New name' }, { id: 'b', content: 'Second' }]);
  expect(tasks.getTasks().map(t => t.text)).toEqual(['Second', 'New name']);
  expect(tasks.getActiveTask()?.id).toBe('1');
  tasks.reconcile([{ id: 'b', content: 'Second' }]);
  expect(tasks.getActiveTask()?.id).toBe('2');
  expect(tasks.getIncompleteTasks().map(t => t.id)).toEqual(['2']);
});

test('a failed second page never completes tasks from the missing page', async () => {
  const { auth } = await login();
  const tasks = new TaskManager({ onTasksChanged: vi.fn() });
  tasks.connect('a');
  tasks.reconcile([{ id: 'last', content: 'Keep me' }]);
  request.mockResolvedValueOnce(Response.json({ id: 'a' }))
    .mockResolvedValueOnce(Response.json({ results: [], next_cursor: 'next' }))
    .mockResolvedValueOnce(new Response(null, { status: 503 }));
  await new TodoistSyncService(tasks, auth, vi.fn()).sync();
  expect(request.mock.calls[3][0]).toContain('cursor=next');
  expect(tasks.getIncompleteTasks().map(t => t.text)).toEqual(['Keep me']);
});

test('migrates the previous session and stores only encrypted refresh credentials', async () => {
  const store = storage();
  store.setItem('tomato-master:todoist', JSON.stringify({
    client: 'client', access: 'temporary-access', refresh: 'sensitive-refresh', account: 'user', expires: Date.now() + 60000,
  }));
  const auth = new TodoistAuthService('client', store);
  await auth.restore();
  expect(await auth.token()).toBe('temporary-access');
  expect(store.getItem('tomato-master:todoist')).toBeNull();
  const vault = new TodoistCredentials('client');
  const record = (await vault.read())!;
  expect(record.key.algorithm).toMatchObject({ name: 'AES-GCM', length: 256 });
  expect(record.key.extractable).toBe(false);
  expect(JSON.stringify(record)).not.toContain('temporary-access');
  expect(JSON.stringify(record)).not.toContain('sensitive-refresh');
  expect(new TextDecoder().decode(record.ciphertext)).not.toContain('sensitive-refresh');
  expect(await vault.decrypt(record)).toBe('sensitive-refresh');
  new Uint8Array(record.ciphertext)[0] ^= 1;
  await expect(vault.decrypt(record)).rejects.toThrow();
  const other = new TodoistAuthService('other', storage());
  await other.restore();
  expect(other.connected).toBe(false);
});

test('two tabs serialize rotation, and disconnect prevents stale access and later restoration', async () => {
  const { auth } = await login();
  await auth.bind('user');
  const tab = new TodoistAuthService('client', storage());
  await tab.restore();
  expect(tab.account).toBe('user');
  request.mockResolvedValueOnce(Response.json({ access_token: 'a', refresh_token: 'second' }))
    .mockResolvedValueOnce(Response.json({ access_token: 'b', refresh_token: 'third' }));
  await Promise.all([tab.token(), auth.token(true)]);
  expect(request.mock.calls.slice(1).map(([, init]) => init.body.get('refresh_token'))).toEqual(['first', 'second']);
  await tab.disconnect();
  expect(await new TodoistCredentials('client').read()).toBeUndefined();
  await expect(auth.token()).rejects.toThrow('Connection changed');
  const next = new TodoistAuthService('client', storage());
  await next.restore();
  expect(next.connected).toBe(false);
});

test('a temporary refresh failure preserves the saved login for retry', async () => {
  await login();
  const next = new TodoistAuthService('client', storage());
  await next.restore();
  request.mockResolvedValueOnce(new Response(null, { status: 503 }))
    .mockResolvedValueOnce(Response.json({ access_token: 'back', refresh_token: 'rotated' }));
  await expect(next.token()).rejects.toThrow();
  expect(await next.token()).toBe('back');
  expect(request.mock.calls[2][1].body.get('refresh_token')).toBe('first');
});
