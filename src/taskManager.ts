import type { RemoteTask } from './todoistApi';

export interface TodoistLink {
  account: string;
  id?: string;
  imported?: boolean;
  hidden?: boolean;
  create?: string;
  close?: string;
}

export interface Task {
  todoist?: TodoistLink;
  id: string;
  text: string;
  completed: boolean;
  createdAt: number;
}

export interface TaskStorage {
  getItem(key: string): string | null;
  setItem(key: string, value: string): void;
}

export interface TaskManagerConfig {
  onTasksChanged: (tasks: Task[], activeTask: Task | null) => void;
  storage?: TaskStorage;
  storageKey?: string;
}

interface PersistedTaskState {
  tasks: Task[];
  activeTaskId: string | null;
  nextId: number;
}

const STORAGE_KEY = 'tomato-master:tasks';

export class TaskManager {
  private account?: string;
  onPending?: () => void;

  private tasks: Task[] = [];
  private activeTaskId: string | null = null;
  private config: TaskManagerConfig;
  private nextId: number = 1;
  private storage: TaskStorage | null;
  private storageKey: string;

  constructor(config: TaskManagerConfig) {
    this.config = config;
    this.storage = config.storage ?? null;
    this.storageKey = config.storageKey ?? STORAGE_KEY;
    this.loadFromStorage();
  }

  private loadFromStorage(): void {
    if (!this.storage) {
      return;
    }
    const raw = this.storage.getItem(this.storageKey);
    if (!raw) {
      return;
    }
    try {
      this.restoreState(JSON.parse(raw));
    } catch {
      // ignore corrupt data
    }
  }

  private saveToStorage(): void {
    if (!this.storage) {
      return;
    }
    const state: PersistedTaskState = {
      tasks: this.tasks,
      activeTaskId: this.activeTaskId,
      nextId: this.nextId,
    };
    this.storage.setItem(this.storageKey, JSON.stringify(state));
  }

  private restoreState(state: PersistedTaskState): void {
    this.tasks = state.tasks ?? [];
    this.activeTaskId = state.activeTaskId ?? null;
    this.nextId = state.nextId ?? this.tasks.length + 1;
  }

  addTask(text: string): Task {
    const trimmed = text.trim();
    if (!trimmed) {
      throw new Error('Task text cannot be empty');
    }
    const task: Task = {
      id: String(this.nextId++),
      text: trimmed,
      completed: false,
      createdAt: Date.now(),
    };
    if (this.account) {
      task.todoist = { account: this.account, create: crypto.randomUUID() };
    }
    this.tasks.push(task);
    // Auto-set as active if no active task
    if (this.activeTaskId === null) {
      this.activeTaskId = task.id;
    }
    this.notify();
    this.onPending?.();
    return task;
  }

  completeTask(id: string): void {
    const task = this.tasks.find(t => t.id === id);
    if (!task) {
      throw new Error(`Task ${id} not found`);
    }
    if (task.todoist) {
      task.todoist.close = crypto.randomUUID();
    }
    task.completed = true;
    this.repairSelection();
    this.notify();
    this.onPending?.();
  }

  deleteTask(id: string): void {
    const idx = this.tasks.findIndex(t => t.id === id);
    if (idx === -1) {
      throw new Error(`Task ${id} not found`);
    }
    const link = this.tasks[idx].todoist;
    if (link) {
      link.hidden = true;
    } else {
      this.tasks.splice(idx, 1);
    }
    if (this.activeTaskId === id) {
      const next = this.getTasks().find(t => !t.completed);
      this.activeTaskId = next ? next.id : null;
    }
    this.notify();
  }

  setActiveTask(id: string): void {
    const task = this.tasks.find(t => t.id === id);
    if (!task) {
      throw new Error(`Task ${id} not found`);
    }
    if (task.completed) {
      throw new Error('Cannot set a completed task as active');
    }
    this.activeTaskId = id;
    this.notify();
  }

  getActiveTask(): Task | null {
    if (this.activeTaskId === null) {
      return null;
    }
    return this.tasks.find(t => t.id === this.activeTaskId) ?? null;
  }

  getTasks(): Task[] {
    return this.tasks.filter(t => !t.todoist?.hidden);
  }

  getIncompleteTasks(): Task[] {
    return this.getTasks().filter(t => !t.completed);
  }

  moveTaskBefore(taskId: string, beforeTaskId: string): void {
    const taskIndex = this.tasks.findIndex(t => t.id === taskId);
    if (taskIndex === -1) {
      throw new Error(`Task ${taskId} not found`);
    }

    const beforeIndex = this.tasks.findIndex(t => t.id === beforeTaskId);
    if (beforeIndex === -1) {
      throw new Error(`Task ${beforeTaskId} not found`);
    }

    if (taskId === beforeTaskId) {
      return;
    }

    const [task] = this.tasks.splice(taskIndex, 1);
    const adjustedBeforeIndex = this.tasks.findIndex(t => t.id === beforeTaskId);
    this.tasks.splice(adjustedBeforeIndex, 0, task);
    this.notify();
  }

  moveTaskToEnd(taskId: string): void {
    const taskIndex = this.tasks.findIndex(t => t.id === taskId);
    if (taskIndex === -1) {
      throw new Error(`Task ${taskId} not found`);
    }

    if (taskIndex === this.tasks.length - 1) {
      return;
    }

    const [task] = this.tasks.splice(taskIndex, 1);
    this.tasks.push(task);
    this.notify();
  }

  pauseSync() {
    this.account = undefined;
  }

  connect(account?: string) {
    if (account && account === this.account) {
      return;
    }
    this.account = account;
    this.tasks = this.tasks.filter(task => {
      const link = task.todoist;
      if (!link || link.account === account) {
        return true;
      }
      delete task.todoist;
      return !link.imported && !link.hidden;
    });
    this.repairSelection();
    this.notify();
  }

  pending(account: string) {
    return this.tasks.filter(task => task.todoist?.account === account &&
      (task.todoist.create || task.todoist.close));
  }

  acknowledge(link: TodoistLink, id?: string) {
    if (id) {
      link.id = id;
      delete link.create;
    } else {
      delete link.close;
    }
    this.saveToStorage();
  }

  reconcile(remote: RemoteTask[]) {
    if (!this.account) {
      return;
    }
    const remaining = new Map(remote.map(item => [item.id, item.content]));
    for (const task of this.tasks) {
      this.updateLinked(task, remaining);
    }
    for (const [id, text] of remaining) {
      this.tasks.push({ id: String(this.nextId++), text, createdAt: Date.now(), completed: false,
        todoist: { account: this.account, id, imported: true } });
    }
    this.repairSelection();
    this.notify();
  }

  private updateLinked(task: Task, remaining: Map<string, string>) {
    const link = task.todoist;
    if (!link?.id) {
      return;
    }
    const text = remaining.get(link.id);
    remaining.delete(link.id);
    if (link.close) {
      return;
    }
    task.completed = text === undefined;
    task.text = text ?? task.text;
  }

  private repairSelection() {
    const active = this.getActiveTask();
    if (!active || active.completed) {
      this.activeTaskId = this.getIncompleteTasks()[0]?.id ?? null;
    }
  }

  private notify(): void {
    this.saveToStorage();
    this.config.onTasksChanged(this.getTasks(), this.getActiveTask());
  }
}
