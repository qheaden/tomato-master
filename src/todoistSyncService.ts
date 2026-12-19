import { TaskManager, TodoistLink } from './taskManager';
import { TodoistApi } from './todoistApi';
import { TodoistAuthService } from './todoistAuthService';

export class TodoistSyncService {
  private busy = false;
  private again = false;
  private api: TodoistApi;

  constructor(private tasks: TaskManager, private auth: TodoistAuthService, private status: (message: string) => void) {
    this.api = new TodoistApi(auth);
    this.tasks.onPending = () => void this.sync();
  }

  async sync() {
    if (!this.auth.connected) {
      return;
    }
    if (this.busy) {
      this.again = true;
      return;
    }
    this.busy = true;
    this.status('Syncing…');
    try {
      await this.run();
      this.status('Synced');
    } catch {
      this.reportFailure();
    } finally {
      this.busy = false;
      if (this.again) {
        this.again = false;
        void this.sync();
      }
    }
  }

  private reportFailure() {
    if (this.auth.controller.signal.aborted) {
      return;
    }
    if (!this.auth.connected) {
      this.tasks.pauseSync();
      this.status('Reconnect to sync');
      return;
    }
    this.status(navigator.onLine ? 'Sync failed · retry pending' : 'Offline · retry pending');
  }

  private async write(link: TodoistLink, text: string) {
    if (link.create) {
      const id = await this.api.create(link.create, text);
      this.auth.controller.signal.throwIfAborted();
      this.tasks.acknowledge(link, id);
    }
    if (link.close) {
      await this.api.close(link.close, link.id!);
      this.auth.controller.signal.throwIfAborted();
      this.tasks.acknowledge(link);
    }
  }

  private async run() {
    if (!this.auth.account) {
      await this.auth.bind(await this.api.account());
    }
    const account = this.auth.account!;
    this.tasks.connect(account);
    let failed = false;
    for (const task of this.tasks.pending(account)) {
      const link = task.todoist!;
      try {
        await this.write(link, task.text);
      } catch {
        failed = true;
      }
    }
    const remote = await this.api.tasks();
    this.auth.controller.signal.throwIfAborted();
    this.tasks.reconcile(remote);
    if (failed) {
      throw new Error('Pending changes');
    }
  }
}

export function setupTodoist(tasks: TaskManager, client?: string) {
  if (!client) {
    return;
  }
  let auth = new TodoistAuthService(client);
  const panel = document.getElementById('todoist')!;
  const connect = document.getElementById('td-connect')!;
  const disconnect = document.getElementById('td-disconnect')!;
  const refresh = document.getElementById('td-refresh')!;
  const label = document.getElementById('td-status')!;
  const redirect = location.origin + location.pathname;

  function needsReconnect(message: string) {
    return !auth.connected && !message && tasks.getTasks().some(t => t.todoist);
  }

  function status(message: string) {
    panel.hidden = false;
    label.textContent = message;
    if (needsReconnect(message)) {
      label.textContent = 'Reconnect to sync';
    }
    connect.hidden = auth.connected;
    refresh.hidden = !auth.connected;
    disconnect.hidden = !auth.connected && !tasks.getTasks().some(t => t.todoist);
  }

  let service = new TodoistSyncService(tasks, auth, status);
  const sync = () => void service.sync();
  connect.onclick = async () => {
    try {
      location.assign(await auth.authorize(redirect));
    } catch {
      status('Connection failed · use HTTPS or localhost');
    }
  };
  disconnect.onclick = async () => {
    try {
      await auth.disconnect();
    } catch {
      status('Could not clear saved login · retry disconnect');
      return;
    }
    tasks.connect();
    auth = new TodoistAuthService(client!);
    service = new TodoistSyncService(tasks, auth, status);
    status('');
  };
  refresh.onclick = sync;
  window.addEventListener('online', sync);
  window.addEventListener('focus', sync);
  const visible = () => {
    if (!document.hidden) {
      sync();
    }
  };
  document.addEventListener('visibilitychange', visible);
  window.setInterval(visible, 60000);

  async function initialize() {
    const params = new URLSearchParams(location.search);
    if (params.has('state') && (params.has('code') || params.has('error'))) {
      history.replaceState(null, '', redirect);
      label.textContent = 'Connecting…';
      panel.hidden = false;
      connect.hidden = true;
      void auth.callback(params, redirect).then(sync).catch(() => status('Authorization failed'));
    } else {
      await auth.restore();
      status('');
      sync();
    }
  }
  void initialize().catch(() => status('Could not restore Todoist login'));
}
