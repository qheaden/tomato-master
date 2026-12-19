import type { Page } from 'playwright';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { browserCommands } from '../e2e/helpers/browserCommands';

describe('browser command helpers', () => {
  const commandContext = { sessionId: 'unit-test', context: { newPage: vi.fn() } };
  let page: any;
  let locator: any;

  beforeEach(async () => {
    locator = {
      textContent: vi.fn(() => 'text'),
      scrollIntoViewIfNeeded: vi.fn(),
      boundingBox: vi.fn(() => ({ x: 10, y: 20, width: 40, height: 60 })),
    };
    page = {
      goto: vi.fn(), waitForLoadState: vi.fn(), close: vi.fn(),
      getByRole: vi.fn(() => locator), getByLabel: vi.fn(() => locator),
      getByText: vi.fn(() => locator), getByTestId: vi.fn(() => locator),
      mouse: { move: vi.fn(), down: vi.fn(), up: vi.fn() },
      title: vi.fn(() => 'Page title'),
      clock: { install: vi.fn(), pauseAt: vi.fn(), runFor: vi.fn(), resume: vi.fn() },
    };
    commandContext.context.newPage.mockResolvedValue(page as Page);
    await browserCommands.openAppPage(commandContext);
  });

  afterEach(async () => {
    await browserCommands.closeAppPage(commandContext);
  });

  it('reads the app page title', async () => {
    expect(await browserCommands.appTitle(commandContext)).toBe('Page title');
    expect(page.title).toHaveBeenCalledOnce();
  });

  it('freezes and advances the app clock', async () => {
    await browserCommands.freezeAppClock(commandContext);
    expect(page.clock.install).toHaveBeenCalledExactlyOnceWith({ time: new Date('2026-01-01T00:00:00Z') });
    expect(page.clock.pauseAt).toHaveBeenCalledExactlyOnceWith(new Date('2026-01-01T00:00:01Z'));
    expect(page.clock.install).toHaveBeenCalledBefore(page.clock.pauseAt);
    await browserCommands.advanceAppClock(commandContext, 2000);
    expect(page.clock.runFor).toHaveBeenCalledExactlyOnceWith(2000);
    await browserCommands.closeAppPage(commandContext);
    expect(page.clock.resume).toHaveBeenCalledOnce();
    expect(page.clock.resume).toHaveBeenCalledBefore(page.close);
  });

  it.each([
    { target: { kind: 'role', role: 'button', name: 'Save' }, resolver: 'getByRole', args: ['button', { name: 'Save' }] },
    { target: { kind: 'role', role: 'button' }, resolver: 'getByRole', args: ['button', undefined] },
    { target: { kind: 'label', text: 'Input' }, resolver: 'getByLabel', args: ['Input'] },
    { target: { kind: 'text', text: 'Text' }, resolver: 'getByText', args: ['Text'] },
    { target: { kind: 'testid', text: 'item' }, resolver: 'getByTestId', args: ['item'] },
  ] as const)('resolves $target.kind locators', async ({ target, resolver, args }) => {
    expect(await browserCommands.appText(commandContext, target)).toBe('text');
    expect(page[resolver]).toHaveBeenCalledWith(...args);
    expect(locator.textContent).toHaveBeenCalledOnce();
    for (const method of ['getByRole', 'getByLabel', 'getByText', 'getByTestId']) {
      expect(page[method]).toHaveBeenCalledTimes(method === resolver ? 1 : 0);
    }
  });

  it.each([
    { texts: ['Task C', 'Task A', 'Task B'] },
    { texts: [] },
  ])('reads list item text in locator order: $texts', async ({ texts }) => {
    const items = { allTextContents: vi.fn(() => texts) };
    locator.getByRole = vi.fn(() => items);

    expect(await browserCommands.appListItemTexts(commandContext, { kind: 'role', role: 'list', name: 'Tasks' })).toEqual(texts);
    expect(page.getByRole).toHaveBeenCalledExactlyOnceWith('list', { name: 'Tasks' });
    expect(locator.getByRole).toHaveBeenCalledExactlyOnceWith('listitem');
    expect(items.allTextContents).toHaveBeenCalledOnce();
  });

  it.each([
    { position: 'center', y: 50 },
    { position: 'bottom', y: 92 },
  ] as const)('calculates $position drop coordinates', async ({ position, y }) => {
    await browserCommands.appDragPointer(commandContext, { kind: 'testid', text: 'source' }, { kind: 'testid', text: 'destination' }, 'mouse', position);
    expect(page.mouse.move).toHaveBeenNthCalledWith(1, 30, 50);
    expect(page.mouse.move).toHaveBeenNthCalledWith(2, 30, y);
    expect(page.mouse.down).toHaveBeenCalledOnce();
    expect(page.mouse.up).toHaveBeenCalledOnce();
    expect(locator.scrollIntoViewIfNeeded).toHaveBeenCalledTimes(2);
    expect(locator.scrollIntoViewIfNeeded).toHaveBeenCalledBefore(locator.boundingBox);
  });

  it.each([1, 2])('rejects a missing bounding box at position %s', async (missing) => {
    const box = { x: 0, y: 0, width: 10, height: 10 };
    locator.boundingBox.mockReturnValueOnce(missing === 1 ? null : box).mockReturnValueOnce(missing === 2 ? null : box);
    await expect(browserCommands.appDragPointer(commandContext, { kind: 'testid', text: 'source' }, { kind: 'testid', text: 'destination' }))
      .rejects.toThrow('Could not calculate drag coordinates');
  });
});
