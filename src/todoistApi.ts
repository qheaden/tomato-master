import { TodoistAuthService } from './todoistAuthService';

export interface RemoteTask { id: string; content: string }

interface TaskPage {
  results: RemoteTask[];
  next_cursor: string | null;
}

interface CommandResult {
  sync_status: Record<string, unknown>;
  temp_id_mapping: Record<string, string>;
}

export class TodoistApi {
  private retryAt = 0;
  constructor(private auth: TodoistAuthService) {}

  private async request<T>(path: string, body?: URLSearchParams, retry?: boolean): Promise<T> {
    if (Date.now() < this.retryAt) {
      throw new Error('Rate limited');
    }
    const response = await this.send(path, body, Boolean(retry));
    if (response.status === 401 && !retry) {
      return this.request(path, body, true);
    }
    if (!response.ok) {
      await this.fail(response);
    }
    return response.json();
  }

  private async send(path: string, body: URLSearchParams | undefined, retry: boolean) {
    return fetch('https://api.todoist.com/api/v1/' + path, {
      method: body ? 'POST' : 'GET', body, redirect: 'error', cache: 'no-store',
      headers: { Authorization: 'Bearer ' + await this.auth.token(retry) },
      signal: this.auth.controller.signal,
    });
  }

  private async fail(response: Response): Promise<never> {
    if (response.status === 429) {
      this.retryAt = Date.now() + (Number(response.headers.get('Retry-After')) || 60) * 1000;
    }
    if (response.status === 401) {
      await this.auth.clear();
    }
    throw new Error('Todoist request failed');
  }

  async account(): Promise<string> {
    return (await this.request<{ id: string }>('user')).id;
  }

  async tasks(): Promise<RemoteTask[]> {
    const tasks: RemoteTask[] = [];
    const query = new URLSearchParams({ limit: '200' });
    while (true) {
      const page = await this.request<TaskPage>('tasks?' + query);
      tasks.push(...page.results);
      if (!page.next_cursor) {
        return tasks;
      }
      query.set('cursor', page.next_cursor);
    }
  }

  private async command(uuid: string, command: object) {
    const body = new URLSearchParams({ commands: JSON.stringify([{ uuid, ...command }]) });
    const result = await this.request<CommandResult>('sync', body);
    if (result.sync_status[uuid] !== 'ok') {
      throw new Error('Task change rejected');
    }
    return result;
  }

  async create(uuid: string, content: string): Promise<string> {
    const result = await this.command(uuid, { type: 'item_add', temp_id: uuid, args: { content } });
    const id = result.temp_id_mapping[uuid];
    if (!id) {
      throw new Error('Missing task ID');
    }
    return id;
  }

  async close(uuid: string, id: string) {
    await this.command(uuid, { type: 'item_close', args: { id } });
  }
}
