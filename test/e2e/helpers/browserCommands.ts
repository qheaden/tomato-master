import { type Locator, type Page } from 'playwright';

export const APP_BASE_URL = 'http://localhost:5173';

export type AppLocatorTarget =
  | { kind: 'role'; role: string; name?: string }
  | { kind: 'label'; text: string }
  | { kind: 'text'; text: string }
  | { kind: 'testid'; text: string };

export type DragPointerType = 'mouse' | 'touch';

type BrowserCommandContext = {
  context: {
    newPage(): Promise<Page>;
  };
  sessionId: string;
};

const appPages = new Map<string, Page>();
const frozenPages = new WeakSet<Page>();

function getAppLocator(page: Page, target: AppLocatorTarget) {
  switch (target.kind) {
    case 'role':
      return getRoleLocator(page, target);
    case 'label':
      return page.getByLabel(target.text);
    case 'text':
      return page.getByText(target.text);
    case 'testid':
      return page.getByTestId(target.text);
  }
}

function getRoleLocator(page: Page, target: Extract<AppLocatorTarget, { kind: 'role' }>) {
  return page.getByRole(target.role as never, target.name ? { name: target.name } : undefined);
}

async function getDragCoordinates(source: Locator, destination: Locator, dropPosition: 'center' | 'bottom') {
  await source.scrollIntoViewIfNeeded();
  await destination.scrollIntoViewIfNeeded();
  const sourceBox = await source.boundingBox();
  const destinationBox = await destination.boundingBox();
  if (!sourceBox || !destinationBox) {
    throw new Error('Could not calculate drag coordinates');
  }

  return {
    start: {
      clientX: sourceBox.x + sourceBox.width / 2,
      clientY: sourceBox.y + sourceBox.height / 2,
    },
    end: {
      clientX: destinationBox.x + destinationBox.width / 2,
      clientY: dropPosition === 'bottom' ? destinationBox.y + destinationBox.height + 12 : destinationBox.y + destinationBox.height / 2,
    },
  };
}

function getAppPage(sessionId: string): Page {
  const page = appPages.get(sessionId);
  if (!page) {
    throw new Error(`App page has not been opened for session ${sessionId}`);
  }
  return page;
}

export const browserCommands = {
  exerciseTodoist: async ({ sessionId, context }: BrowserCommandContext) => {
    let page = getAppPage(sessionId);
    const items = new Map([['a', 'Imported']]);
    const operations: string[] = [];
    await page.route('https://app.todoist.com/oauth/authorize**', async route => {
      const params = new URL(route.request().url()).searchParams;
      const callback = new URL(params.get('redirect_uri')!);
      callback.searchParams.set('state', params.get('state')!);
      callback.searchParams.set('code', 'mock');
      await route.fulfill({ status: 302, headers: { location: callback.href } });
    });
    const grants: string[] = [];
    const grant = (body: URLSearchParams) => body.get('refresh_token') ?? body.get('grant_type')!;
    const mockApi = (target: Page) => target.route('https://api.todoist.com/**', async route => {
      const req = route.request();
      const path = new URL(req.url()).pathname;
      if (path.endsWith('/access_token')) {
        const body = new URLSearchParams(req.postData()!);
        grants.push(grant(body));
        return route.fulfill({ json: { access_token: 'mock-token', refresh_token: 'refresh-' + grants.length } });
      }
      if (path.endsWith('/user')) {
        return route.fulfill({ json: { id: 'account' } });
      }
      if (path.endsWith('/sync')) {
        const [cmd] = JSON.parse(new URLSearchParams(req.postData()!).get('commands')!);
        operations.push(cmd.type);
        if (cmd.type === 'item_add') {
          items.set('b', cmd.args.content);
        } else {
          items.delete(cmd.args.id);
        }
        return route.fulfill({ json: { sync_status: { [cmd.uuid]: 'ok' }, temp_id_mapping: { [cmd.temp_id]: 'b' } } });
      }
      return route.fulfill({ json: { results: Array.from(items, ([id, content]) => ({ id, content })) } });
    });
    await mockApi(page);
    await page.click('#td-connect');
    await page.locator('#task-list').getByText('Imported', { exact: true }).waitFor();
    await page.getByText('Synced', { exact: true }).waitFor();
    await page.close();
    page = await context.newPage();
    appPages.set(sessionId, page);
    await mockApi(page);
    await page.goto(APP_BASE_URL);
    await page.getByText('Synced', { exact: true }).waitFor();
    await page.fill('#task-input', 'Local addition');
    await page.click('#btn-add-task');
    await page.getByText('Synced', { exact: true }).waitFor();
    await page.locator('#task-list li').filter({ hasText: 'Imported' }).locator('input').check();
    await page.getByText('Synced', { exact: true }).waitFor();
    await page.click('#td-disconnect');
    await page.waitForSelector('#td-connect');
    await page.reload();
    await page.waitForSelector('#td-connect');
    return { grants, operations, remote: [...items.values()], local: await page.locator('#task-list .task-text').allTextContents() };
  },
  appTitle: async ({ sessionId }: BrowserCommandContext) => {
    return getAppPage(sessionId).title();
  },
  freezeAppClock: async ({ sessionId }: BrowserCommandContext) => {
    const page = getAppPage(sessionId);
    await page.clock.install({ time: new Date('2026-01-01T00:00:00Z') });
    await page.clock.pauseAt(new Date('2026-01-01T00:00:01Z'));
    frozenPages.add(page);
  },
  advanceAppClock: async ({ sessionId }: BrowserCommandContext, milliseconds: number) => {
    await getAppPage(sessionId).clock.runFor(milliseconds);
  },
  openAppPage: async ({ context, sessionId }: BrowserCommandContext) => {
    const existing = appPages.get(sessionId);
    if (existing && !existing.isClosed()) {
      await existing.close();
    }

    const page = await context.newPage();
    appPages.set(sessionId, page);
    await page.goto(APP_BASE_URL);
    await page.waitForLoadState('domcontentloaded');
  },
  closeAppPage: async ({ sessionId }: BrowserCommandContext) => {
    const page = appPages.get(sessionId);
    if (page) {
      // Playwright clocks apply to the whole context, including subsequent test files.
      if (frozenPages.has(page)) {
        await page.clock.resume();
      }
      await page.close();
      appPages.delete(sessionId);
    }
  },
  reloadAppPage: async ({ sessionId }: BrowserCommandContext) => {
    const page = getAppPage(sessionId);
    await page.reload();
    await page.waitForLoadState('domcontentloaded');
  },
  clearAppStorage: async ({ context }: BrowserCommandContext) => {
    const tempPage = await context.newPage();
    try {
      await tempPage.goto(APP_BASE_URL);
      await tempPage.evaluate(() => {
        localStorage.clear();
      });
    } finally {
      await tempPage.close();
    }
  },
  appClick: async ({ sessionId }: BrowserCommandContext, target: AppLocatorTarget) => {
    await getAppLocator(getAppPage(sessionId), target).click();
  },
  appFill: async ({ sessionId }: BrowserCommandContext, target: AppLocatorTarget, value: string) => {
    await getAppLocator(getAppPage(sessionId), target).fill(value);
  },
  appText: async ({ sessionId }: BrowserCommandContext, target: AppLocatorTarget) => {
    return (await getAppLocator(getAppPage(sessionId), target).textContent()) ?? '';
  },
  appListItemTexts: async ({ sessionId }: BrowserCommandContext, target: AppLocatorTarget) => {
    return getAppLocator(getAppPage(sessionId), target).getByRole('listitem').allTextContents();
  },
  appVisible: async ({ sessionId }: BrowserCommandContext, target: AppLocatorTarget) => {
    return getAppLocator(getAppPage(sessionId), target).isVisible();
  },
  appChecked: async ({ sessionId }: BrowserCommandContext, target: AppLocatorTarget) => {
    return getAppLocator(getAppPage(sessionId), target).isChecked();
  },
  appDisabled: async ({ sessionId }: BrowserCommandContext, target: AppLocatorTarget) => {
    return getAppLocator(getAppPage(sessionId), target).isDisabled();
  },
  appValue: async ({ sessionId }: BrowserCommandContext, target: AppLocatorTarget) => {
    return getAppLocator(getAppPage(sessionId), target).inputValue();
  },
  appAttribute: async ({ sessionId }: BrowserCommandContext, target: AppLocatorTarget, name: string) => {
    return getAppLocator(getAppPage(sessionId), target).getAttribute(name);
  },
  appClassName: async ({ sessionId }: BrowserCommandContext, target: AppLocatorTarget) => {
    return getAppLocator(getAppPage(sessionId), target).getAttribute('class');
  },
  appDragPointer: async (
    { sessionId }: BrowserCommandContext,
    source: AppLocatorTarget,
    destination: AppLocatorTarget,
    pointerType: DragPointerType = 'mouse',
    dropPosition: 'center' | 'bottom' = 'center',
  ) => {
    const page = getAppPage(sessionId);
    const sourceLocator = getAppLocator(page, source);
    const destinationLocator = getAppLocator(page, destination);
    const { start, end } = await getDragCoordinates(sourceLocator, destinationLocator, dropPosition);

    if (pointerType === 'mouse') {
      await page.mouse.move(start.clientX, start.clientY);
      await page.mouse.down();
      await page.mouse.move(end.clientX, end.clientY);
      await page.mouse.up();
      return;
    }

    await sourceLocator.evaluate((element, point) => {
      element.dispatchEvent(new PointerEvent('pointerdown', {
        bubbles: true,
        pointerId: 1,
        isPrimary: true,
        button: 0,
        buttons: 1,
        clientX: point.clientX,
        clientY: point.clientY,
        pointerType: 'touch',
      }));
    }, start);

    await page.evaluate(({ point }) => {
      document.dispatchEvent(new PointerEvent('pointermove', {
        bubbles: true,
        pointerId: 1,
        isPrimary: true,
        buttons: 1,
        clientX: point.clientX,
        clientY: point.clientY,
        pointerType: 'touch',
      }));
    }, { point: end });

    await page.evaluate(({ point }) => {
      document.dispatchEvent(new PointerEvent('pointerup', {
        bubbles: true,
        pointerId: 1,
        isPrimary: true,
        button: 0,
        buttons: 0,
        clientX: point.clientX,
        clientY: point.clientY,
        pointerType: 'touch',
      }));
    }, { point: end });
  },
};
