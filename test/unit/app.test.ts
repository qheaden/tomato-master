import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import type { TomatoMasterApp } from '../../src/app';
import { PomodoroTimer } from '../../src/timer';

let App: typeof TomatoMasterApp;
let app: any;

beforeAll(async () => {
  // Import without booting the app or contacting the YouTube API.
  vi.stubGlobal('document', { addEventListener: vi.fn() });
  ({ TomatoMasterApp: App } = await import('../../src/app'));
  vi.unstubAllGlobals();
});

beforeEach(() => {
  // Exercise event handlers in isolation without invoking the DOM-bound constructor.
  app = Object.create(App.prototype);
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('YouTube state changes', () => {
  beforeEach(() => {
    app.timer = { getCurrentType: vi.fn(() => 'work') };
    app.player = { pauseVideo: vi.fn() };
    app.pendingRestorePosition = null;
    app.startTrackingPlayback = vi.fn();
    app.stopTrackingPlayback = vi.fn();
  });

  it('restores the saved position once when playback starts', () => {
    const target = { seekTo: vi.fn() };
    app.pendingRestorePosition = 42;
    app.onYouTubeStateChange({ data: 3, target });
    expect(target.seekTo).not.toHaveBeenCalled();
    expect(app.pendingRestorePosition).toBe(42);

    app.onYouTubeStateChange({ data: 1, target });
    app.onYouTubeStateChange({ data: 1, target });
    expect(target.seekTo).toHaveBeenCalledExactlyOnceWith(42, true);
    expect(app.pendingRestorePosition).toBeNull();
    expect(app.startTrackingPlayback).toHaveBeenCalledTimes(2);
    expect(app.player.pauseVideo).not.toHaveBeenCalled();
  });

  it('restores position zero', () => {
    const target = { seekTo: vi.fn() };
    app.pendingRestorePosition = 0;
    app.onYouTubeStateChange({ data: 1, target });
    expect(target.seekTo).toHaveBeenCalledWith(0, true);
  });

  it.each([0, 2])('stops tracking and pauses for player state %s', (data) => {
    app.onYouTubeStateChange({ data });
    expect(app.stopTrackingPlayback).toHaveBeenCalledOnce();
    expect(app.player.pauseVideo).toHaveBeenCalledOnce();
  });

  it('stops tracking without pausing while buffering during work', () => {
    app.onYouTubeStateChange({ data: 3 });
    expect(app.stopTrackingPlayback).toHaveBeenCalledOnce();
    expect(app.player.pauseVideo).not.toHaveBeenCalled();
  });

  it.each(['short-break', 'long-break', null])('pauses playback outside work: %s', (type) => {
    app.timer.getCurrentType.mockReturnValue(type);
    app.onYouTubeStateChange({ data: 1 });
    expect(app.player.pauseVideo).toHaveBeenCalledOnce();
  });

  it.each([null, {}])('handles an unavailable player: %s', (player) => {
    app.player = player;
    expect(() => app.onYouTubeStateChange({ data: 2 })).not.toThrow();
  });
});

describe('YouTube playlist loading and timer synchronization', () => {
  beforeEach(() => {
    app.player = { playVideo: vi.fn(), pauseVideo: vi.fn(), setSize: vi.fn(), loadPlaylist: vi.fn() };
    app.youtubeApiReady = true;
    vi.stubGlobal('window', { YT: { Player: vi.fn(function () {
      return app.player;
    }) } });
  });

  it.each([
    { ready: false, yt: { Player: vi.fn() } },
    { ready: true, yt: undefined },
    { ready: true, yt: {} },
  ])('queues a playlist until the API is available: %s', ({ ready, yt }) => {
    app.youtubeApiReady = ready;
    window.YT = yt;
    app.loadYouTubePlaylist('playlist', 'saved-url');
    expect(app.pendingYouTubePlaylistUrl).toBe('saved-url');
    expect(app.player.loadPlaylist).not.toHaveBeenCalled();
  });

  it('creates a player or loads a playlist into the existing player', () => {
    const player = app.player;
    app.player = null;
    vi.mocked(window.YT.Player).mockImplementation(function () {
      return player;
    });
    app.loadYouTubePlaylist('playlist', 'url');
    expect(window.YT.Player).toHaveBeenCalledWith('youtube-player-container', expect.objectContaining({
      playerVars: { listType: 'playlist', list: 'playlist', playsinline: 1 },
    }));
    app.loadYouTubePlaylist('next', 'url');
    expect(player.setSize).toHaveBeenCalledWith('100%', '100%');
    expect(player.loadPlaylist).toHaveBeenCalledWith({ listType: 'playlist', list: 'next' });
  });

  it.each([
    { type: 'work', state: 'running', method: 'playVideo' },
    { type: 'work', state: 'paused', method: 'pauseVideo' },
    { type: 'short-break', state: 'running', method: 'pauseVideo' },
    { type: 'long-break', state: 'idle', method: 'pauseVideo' },
  ])('synchronizes $type/$state', ({ type, state, method }) => {
    app.syncYouTubeWithTimer(type, state);
    expect(app.player[method]).toHaveBeenCalledOnce();
  });

  it.each([null, {}, { playVideo: vi.fn() }, { pauseVideo: vi.fn() }])('ignores incomplete player APIs: %s', (player) => {
    app.player = player;
    expect(() => app.syncYouTubeWithTimer('work', 'running')).not.toThrow();
    expect(app.canControlYouTubePlayback()).toBe(false);
  });
});

describe('timer state changes', () => {
  let icon: { textContent: string };
  let timerCard: { classList: { toggle: ReturnType<typeof vi.fn> } };

  beforeEach(() => {
    icon = { textContent: '' };
    app.defaultTitle = 'Tomato Master';
    app.timer = { getState: vi.fn(() => 'idle'), getRemaining: vi.fn(() => 1500) };
    timerCard = { classList: { toggle: vi.fn() } };
    vi.stubGlobal('document', {
      body: { dataset: {} },
      getElementById: vi.fn(() => timerCard),
    });
    app.pauseResumeBtn = { style: {}, querySelector: vi.fn(() => icon), setAttribute: vi.fn() };
    app.cancelBtn = { style: {} };
    app.timerLabel = { textContent: '' };
    app.sideQuestCard = { classList: { toggle: vi.fn() } };
    app.resetTimerDisplay = vi.fn();
    app.updateTimerButtons = vi.fn();
  });

  it.each([
    { state: 'running', iconText: 'pause', label: 'Pause timer', running: true, paused: false },
    { state: 'paused', iconText: 'play_arrow', label: 'Resume timer', running: false, paused: true },
  ])('updates controls for $state', ({ state, iconText, label, running, paused }) => {
    app.onStateChange(state, 'work');
    expect(icon.textContent).toBe(iconText);
    expect(app.pauseResumeBtn.setAttribute).toHaveBeenCalledWith('aria-label', label);
    expect(app.pauseResumeBtn.style.display).toBe('inline-flex');
    expect(app.cancelBtn.style.display).toBe('inline-flex');
    expect(timerCard.classList.toggle).toHaveBeenCalledWith('timer-running', running);
    expect(timerCard.classList.toggle).toHaveBeenCalledWith('timer-paused', paused);
    expect(app.timerLabel.textContent).toBe('Work Session');
    expect(document.body.dataset.timerType).toBe('work');
    expect(app.sideQuestCard.classList.toggle).toHaveBeenCalledWith('sq-disabled', running);
    expect(app.updateTimerButtons).toHaveBeenCalledWith('work');
  });

  it('resets idle controls and clears the timer type', () => {
    document.body.dataset.timerType = 'work';
    app.onStateChange('idle', null);
    expect(app.pauseResumeBtn.style.display).toBe('none');
    expect(app.cancelBtn.style.display).toBe('none');
    expect(app.resetTimerDisplay).toHaveBeenCalledOnce();
    expect(timerCard.classList.toggle).toHaveBeenCalledWith('timer-running', false);
    expect(timerCard.classList.toggle).toHaveBeenCalledWith('timer-paused', false);
    expect(app.timerLabel.textContent).toBe('Ready');
    expect(document.body.dataset.timerType).toBeUndefined();
    expect(app.sideQuestCard.classList.toggle).toHaveBeenCalledWith('sq-disabled', false);
  });

  it.each([
    { type: 'short-break', label: 'Short Break' },
    { type: 'long-break', label: 'Long Break' },
  ])('labels $type without disabling side quests', ({ type, label }) => {
    app.onStateChange('running', type);
    expect(app.timerLabel.textContent).toBe(label);
    expect(app.sideQuestCard.classList.toggle).toHaveBeenCalledWith('sq-disabled', false);
  });

  it.each(['running', 'paused', 'idle'])('handles missing optional DOM elements for %s', (state) => {
    vi.mocked(document.getElementById).mockReturnValue(null);
    app.pauseResumeBtn.querySelector.mockReturnValue(null);
    expect(() => app.onStateChange(state, null)).not.toThrow();
  });
});

describe('timer document title', () => {
  beforeEach(() => {
    vi.stubGlobal('document', { title: 'Tomato Master', body: { dataset: {} } });
    app.defaultTitle = document.title;
    app.timerDisplay = { textContent: '' };
    app.timerLabel = { textContent: '' };
    app.pauseResumeBtn = { style: {} };
    app.cancelBtn = { style: {} };
    app.sideQuestCard = { classList: { toggle: vi.fn() } };
    app.updateTimerPlaybackControls = vi.fn();
    app.updateTimerButtons = vi.fn();
    app.updateRingProgress = vi.fn();
  });

  it.each([
    { type: 'work', label: 'Work Session', initial: '25:00', ticked: '24:59', duration: 1500 },
    { type: 'short-break', label: 'Short Break', initial: '05:00', ticked: '04:59', duration: 300 },
    { type: 'long-break', label: 'Long Break', initial: '15:00', ticked: '14:59', duration: 900 },
  ] as const)('tracks the full $type lifecycle', ({ type, label, initial, ticked, duration }) => {
    let tick = () => {};
    app.timer = new PomodoroTimer({
      onTick: (remaining) => app.onTick(remaining),
      onStateChange: (state, timerType) => app.onStateChange(state, timerType),
      onComplete: vi.fn(),
    }, (callback) => {
      tick = callback;
      return 1;
    }, vi.fn());

    app.timer.start(type);
    expect(document.title).toBe(`${initial} — ${label} (Running) — Tomato Master`);
    tick();
    expect(document.title).toBe(`${ticked} — ${label} (Running) — Tomato Master`);
    app.timer.pause();
    expect(document.title).toBe(`${ticked} — ${label} (Paused) — Tomato Master`);
    app.timer.resume();
    expect(document.title).toBe(`${ticked} — ${label} (Running) — Tomato Master`);
    app.timer.cancel();
    expect(document.title).toBe('Tomato Master');

    app.timer.start(type);
    for (let second = 0; second < duration; second++) {
      tick();
    }
    expect(document.title).toBe('Tomato Master');
  });
});

describe('drag completion', () => {
  let manager: { moveTaskBefore: ReturnType<typeof vi.fn>; moveTaskToEnd: ReturnType<typeof vi.fn> };

  beforeEach(() => {
    manager = { moveTaskBefore: vi.fn(), moveTaskToEnd: vi.fn() };
    app.draggedTaskId = 'dragged';
    app.draggedTaskListType = 'tasks';
    app.currentDropTargetId = null;
    app.dragOverBottomListType = null;
    app.getTaskRowFromPoint = vi.fn(() => null);
    app.getBottomDropListType = vi.fn(() => null);
    app.getManagerForListType = vi.fn(() => manager);
    app.clearDragState = vi.fn();
  });

  it.each(['tasks', 'side-quests'])('reorders within %s', (listType) => {
    app.draggedTaskListType = listType;
    app.getTaskRowFromPoint.mockReturnValue({ dataset: { listType, id: 'target' } });
    app.finishDrag({ clientX: 10, clientY: 20 });
    expect(app.getTaskRowFromPoint).toHaveBeenCalledWith(10, 20);
    expect(app.getManagerForListType).toHaveBeenCalledWith(listType);
    expect(manager.moveTaskBefore).toHaveBeenCalledWith('dragged', 'target');
    expect(app.clearDragState).toHaveBeenCalledOnce();
  });

  it.each([
    null,
    { dataset: { listType: 'side-quests', id: 'other' } },
    { dataset: { listType: 'tasks', id: 'dragged' } },
  ])('uses the previous drop target when no valid row is under the pointer: %s', (row) => {
    app.currentDropTargetId = 'previous';
    app.getTaskRowFromPoint.mockReturnValue(row);
    app.finishDrag({ clientX: 10, clientY: 20 });
    expect(manager.moveTaskBefore).toHaveBeenCalledWith('dragged', 'previous');
  });

  it.each(['pointer', 'previous'])('moves to the bottom from the %s target', (source) => {
    if (source === 'pointer') {
      app.getBottomDropListType.mockReturnValue('tasks');
    } else {
      app.dragOverBottomListType = 'tasks';
    }
    app.finishDrag({ clientX: 10, clientY: 20 });
    expect(manager.moveTaskToEnd).toHaveBeenCalledWith('dragged');
  });

  it('ignores a row without an ID and an unrelated bottom target', () => {
    app.getTaskRowFromPoint.mockReturnValue({ dataset: { listType: 'tasks' } });
    app.getBottomDropListType.mockReturnValue('side-quests');
    app.finishDrag({ clientX: 10, clientY: 20 });
    expect(manager.moveTaskBefore).not.toHaveBeenCalled();
    expect(manager.moveTaskToEnd).not.toHaveBeenCalled();
    expect(app.clearDragState).toHaveBeenCalledOnce();
  });

  it.each(['draggedTaskId', 'draggedTaskListType'])('ignores pointer events without %s', (property) => {
    app[property] = null;
    app.finishDrag({ clientX: 10, clientY: 20 });
    expect(app.getTaskRowFromPoint).not.toHaveBeenCalled();
    expect(app.clearDragState).not.toHaveBeenCalled();
  });
});

describe('drag feedback and drop boundaries', () => {
  beforeEach(() => {
    app.draggedTaskId = 'dragged';
    app.draggedTaskListType = 'tasks';
    app.draggedTaskElement = {};
    app.setCurrentDropTarget = vi.fn();
    app.setBottomDropTarget = vi.fn();
    app.getTaskRowFromPoint = vi.fn(() => null);
    app.getBottomDropListType = vi.fn(() => 'tasks');
  });

  it('highlights another row in the same list', () => {
    app.getTaskRowFromPoint.mockReturnValue({ dataset: { listType: 'tasks', id: 'target' } });
    app.handleDragPointerMove({ clientX: 1, clientY: 2 });
    expect(app.setCurrentDropTarget).toHaveBeenCalledWith('target');
    expect(app.setBottomDropTarget).toHaveBeenCalledWith(null);
  });

  it.each(['tasks', 'side-quests'])('only highlights the bottom of the dragged list: %s', (listType) => {
    app.getBottomDropListType.mockReturnValue(listType);
    app.handleDragPointerMove({ clientX: 1, clientY: 2 });
    expect(app.setCurrentDropTarget).toHaveBeenCalledWith(null);
    expect(app.setBottomDropTarget).toHaveBeenCalledWith(listType === 'tasks' ? 'tasks' : null);
  });

  it.each(['draggedTaskId', 'draggedTaskListType', 'draggedTaskElement'])('ignores moves without %s', (property) => {
    app[property] = null;
    app.handleDragPointerMove({ clientX: 1, clientY: 2 });
    expect(app.getTaskRowFromPoint).not.toHaveBeenCalled();
  });

  it.each([
    { x: 0, y: 80, expected: 'tasks' },
    { x: 100, y: 132, expected: 'tasks' },
    { x: -1, y: 80, expected: null },
    { x: 101, y: 80, expected: null },
    { x: 50, y: -1, expected: null },
    { x: 50, y: 133, expected: null },
    { x: 50, y: 79, expected: null },
  ])('finds the bottom drop area at $x/$y', ({ x, y, expected }) => {
    app.getBottomDropListType = App.prototype['getBottomDropListType'];
    const row = { getBoundingClientRect: () => ({ bottom: 80 }) };
    app.taskList = {
      getBoundingClientRect: () => ({ left: 0, right: 100, top: 0, bottom: 100 }),
      querySelectorAll: () => [row],
    };
    app.sideQuestList = { ...app.taskList, querySelectorAll: () => [] };
    expect(app.getBottomDropListType(x, y)).toBe(expected);
  });
});

describe('task display feedback', () => {
  it.each([false, true])('renders completed and active row classes: completed=%s', (completed) => {
    const elements: any[] = [];
    vi.stubGlobal('document', {
      createElement: vi.fn(() => {
        const element = { className: '', classList: { toggle: vi.fn() }, dataset: {}, setAttribute: vi.fn(), addEventListener: vi.fn(), appendChild: vi.fn() };
        elements.push(element);
        return element;
      }),
    });
    const listElement = { innerHTML: '', appendChild: vi.fn() };
    const task = { id: '1', text: 'Task', completed };
    app.renderTaskList({ tasks: [task], activeTask: task, listElement, listType: 'tasks', manager: {} });
    expect(elements[0].className).toBe('task-item');
    expect(elements[0].classList.toggle).toHaveBeenCalledWith('completed', completed);
    expect(elements[0].classList.toggle).toHaveBeenCalledWith('active-task', true);
    expect(listElement.appendChild).toHaveBeenCalledWith(elements[0]);
  });

  it('moves the drop highlight from the previous row to the new row', () => {
    const previous = { classList: { toggle: vi.fn() } };
    const next = { classList: { toggle: vi.fn() } };
    const querySelector = vi.fn().mockReturnValueOnce(previous).mockReturnValueOnce(next);
    app.getListElement = vi.fn(() => ({ querySelector }));
    app.currentDropTargetId = 'previous';
    app.draggedTaskListType = 'tasks';
    app.setCurrentDropTarget('next');
    expect(previous.classList.toggle).toHaveBeenCalledWith('drag-over', false);
    expect(next.classList.toggle).toHaveBeenCalledWith('drag-over', true);
    expect(app.currentDropTargetId).toBe('next');
    app.setCurrentDropTarget('next');
    expect(querySelector).toHaveBeenCalledTimes(2);
  });

  it.each([null, { text: 'Active task' }])('updates the active task banner: %s', (task) => {
    const toggle = vi.fn();
    const display = { textContent: '', parentElement: { parentElement: { classList: { toggle } } } };
    app.updateActiveTaskDisplay(display, task);
    expect(display.textContent).toBe(task ? task.text : '');
    expect(toggle).toHaveBeenCalledWith('hidden', !task);
  });

  it('handles missing banner ancestors and drop rows', () => {
    app.updateActiveTaskDisplay({ parentElement: null }, null);
    app.getListElement = vi.fn(() => ({ querySelector: () => null }));
    expect(() => app.toggleTaskDropTarget('task', 'tasks', true)).not.toThrow();
    app.toggleTaskDropTarget(null, 'tasks', true);
    app.toggleTaskDropTarget('task', null, true);
    expect(app.getListElement).toHaveBeenCalledOnce();
  });
});
