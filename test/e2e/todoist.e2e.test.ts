import { afterEach, expect, test } from 'vitest';
import { commands } from 'vitest/browser';
import { setupApp, closeApp } from './helpers/appFrame';

afterEach(closeApp);

test('connect, import, create, complete and disconnect Todoist', async () => {
  await setupApp();
  const result = await commands.exerciseTodoist();
  expect(result.grants).toEqual(['authorization_code', 'refresh-1']);
  expect(result.operations).toEqual(['item_add', 'item_close']);
  expect(result.remote).toEqual(['Local addition']);
  expect(result.local).toEqual(['Local addition']);
}, 20000);
