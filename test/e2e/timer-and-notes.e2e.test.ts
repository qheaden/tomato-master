import { afterEach, beforeEach, describe, expect, test } from 'vitest';
import { commands } from 'vitest/browser';

import { AppHarness, closeApp, setupApp } from './helpers/appFrame';

describe('Tomato Master timer and notes', () => {
  let app: AppHarness;

  beforeEach(async () => {
    app = await setupApp();
  });

  afterEach(async () => {
    await closeApp();
  });

  test('keeps the title in sync with running, paused, resumed, and idle clocks', async () => {
    await commands.freezeAppClock();
    expect(await commands.appTitle()).toBe('Tomato Master');
    await app.getByRole('button', { name: 'Start work session' }).click();
    expect(await commands.appTitle()).toBe('25:00 — Work Session (Running) — Tomato Master');
    await commands.advanceAppClock(2000);
    expect(await commands.appTitle()).toBe('24:58 — Work Session (Running) — Tomato Master');
    await app.getByRole('button', { name: 'Pause timer' }).click();
    expect(await commands.appTitle()).toBe('24:58 — Work Session (Paused) — Tomato Master');
    await commands.advanceAppClock(5000);
    expect(await commands.appTitle()).toBe('24:58 — Work Session (Paused) — Tomato Master');
    await app.getByRole('button', { name: 'Resume timer' }).click();
    expect(await commands.appTitle()).toBe('24:58 — Work Session (Running) — Tomato Master');
    await commands.advanceAppClock(1000);
    expect(await commands.appTitle()).toBe('24:57 — Work Session (Running) — Tomato Master');
    await app.getByRole('button', { name: 'Cancel timer' }).click();
    expect(await commands.appTitle()).toBe('Tomato Master');
    await app.getByRole('button', { name: 'Skip' }).click();
    await app.getByRole('button', { name: 'Start short break' }).click();
    expect(await commands.appTitle()).toBe('05:00 — Short Break (Running) — Tomato Master');
    await commands.advanceAppClock(5 * 60 * 1000);
    expect(await commands.appTitle()).toBe('Tomato Master');
    await app.getByRole('button', { name: 'Start long break' }).click();
    expect(await commands.appTitle()).toBe('15:00 — Long Break (Running) — Tomato Master');
  });

  test('runs a work session, pauses, resumes, cancels, and saves a context note', async () => {
    const workButton = app.getByRole('button', { name: 'Start work session' });
    await workButton.click();

    expect(await app.getByTestId('timer-label').text()).toBe('Work Session');
    expect(await app.getByTestId('app-body').attribute('data-timer-type')).toBe('work');
    expect(await app.getByRole('button', { name: 'Pause timer' }).visible()).toBe(true);
    expect(await app.getByRole('button', { name: 'Pause timer' }).text()).toContain('pause');
    expect(await app.getByRole('button', { name: 'Cancel timer' }).visible()).toBe(true);
    expect(await workButton.disabled()).toBe(true);
    expect(await app.getByRole('button', { name: 'Start short break' }).disabled()).toBe(true);
    expect(await app.getByRole('button', { name: 'Start long break' }).disabled()).toBe(true);

    const pauseButton = app.getByRole('button', { name: 'Pause timer' });
    await pauseButton.click();
    expect(await app.getByRole('button', { name: 'Resume timer' }).visible()).toBe(true);
    expect(await app.getByRole('button', { name: 'Resume timer' }).text()).toContain('play_arrow');

    await app.getByRole('button', { name: 'Resume timer' }).click();
    expect(await app.getByRole('button', { name: 'Pause timer' }).visible()).toBe(true);
    expect(await app.getByRole('button', { name: 'Pause timer' }).text()).toContain('pause');

    await app.getByRole('button', { name: 'Cancel timer' }).click();
    expect(await app.getByText('Ready').visible()).toBe(true);
    expect(await app.getByTestId('app-body').attribute('data-timer-type')).toBeNull();
    expect(await app.getByRole('button', { name: 'Cancel timer' }).visible()).toBe(false);
    expect(await app.getByText('Session Cancelled').visible()).toBe(true);
    expect((await app.getByTestId('note-modal').className()) ?? '').toContain('visible');

    const noteTextarea = app.getByLabelText('Context note');
    await noteTextarea.fill('Picked up the next task after the break.');
    await app.getByRole('button', { name: 'Save Note' }).click();

    expect(await app.getByRole('alert').visible()).toBe(true);
    expect(await app.getByRole('alert').text()).toContain('Picked up the next task after the break.');

    await app.getByRole('button', { name: 'Dismiss note' }).click();
    expect(await app.getByRole('alert').visible()).toBe(false);
  });

  test('starts a short break and cancels without opening the note modal', async () => {
    await app.getByRole('button', { name: 'Start short break' }).click();

    expect(await app.getByText('05:00').visible()).toBe(true);
    expect(await app.getByTestId('timer-label').text()).toBe('Short Break');
    expect(await app.getByTestId('app-body').attribute('data-timer-type')).toBe('short-break');

    await app.getByRole('button', { name: 'Cancel timer' }).click();
    expect(await app.getByText('Ready').visible()).toBe(true);
    expect((await app.getByTestId('note-modal').className()) ?? '').not.toContain('visible');
  });
});
