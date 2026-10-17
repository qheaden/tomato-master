import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import type { TomatoMasterApp } from '../../src/app';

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

describe('timer state changes', () => {
  let icon: { textContent: string };
  let timerCard: { classList: { toggle: ReturnType<typeof vi.fn> } };

  beforeEach(() => {
    icon = { textContent: '' };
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
