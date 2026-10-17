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
      boundingBox: vi.fn(() => ({ x: 10, y: 20, width: 40, height: 60 })),
    };
    page = {
      goto: vi.fn(), waitForLoadState: vi.fn(), close: vi.fn(),
      getByRole: vi.fn(() => locator), getByLabel: vi.fn(() => locator),
      getByText: vi.fn(() => locator), getByTestId: vi.fn(() => locator),
      mouse: { move: vi.fn(), down: vi.fn(), up: vi.fn() },
    };
    commandContext.context.newPage.mockResolvedValue(page as Page);
    await browserCommands.openAppPage(commandContext);
  });

  afterEach(async () => {
    await browserCommands.closeAppPage(commandContext);
  });

  it.each([
    { kind: 'role', role: 'button', name: 'Save' },
    { kind: 'role', role: 'button' },
    { kind: 'label', text: 'Input' },
    { kind: 'text', text: 'Text' },
    { kind: 'testid', text: 'item' },
  ] as const)('resolves $kind locators', async (target) => {
    expect(await browserCommands.appText(commandContext, target)).toBe('text');
    if (target.kind === 'role') {
      expect(page.getByRole).toHaveBeenCalledWith('button', 'name' in target ? { name: 'Save' } : undefined);
    }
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
  });

  it.each([1, 2])('rejects a missing bounding box at position %s', async (missing) => {
    const box = { x: 0, y: 0, width: 10, height: 10 };
    locator.boundingBox.mockReturnValueOnce(missing === 1 ? null : box).mockReturnValueOnce(missing === 2 ? null : box);
    await expect(browserCommands.appDragPointer(commandContext, { kind: 'testid', text: 'source' }, { kind: 'testid', text: 'destination' }))
      .rejects.toThrow('Could not calculate drag coordinates');
  });
});
