import { ESLint } from 'eslint';
import { describe, expect, it } from 'vitest';

const eslint = new ESLint();

async function lint(source: string) {
  const [result] = await eslint.lintText(source, { filePath: 'src/lint-example.ts' });
  return result.messages;
}

describe('lint rules', () => {
  it.each([
    'if (ready) run();',
    'if (ready) {\n  run();\n} else stop();',
    'while (ready) run();',
    'for (const item of items) run(item);',
    'do run(); while (ready);',
  ])('requires braces: %s', async (source) => {
    expect(await lint(source)).toEqual(expect.arrayContaining([
      expect.objectContaining({ ruleId: 'curly' }),
    ]));
  });

  it.each([
    'if (ready)\n{\n  run();\n}',
    'if (ready) { run(); }',
    'if (ready) {\n  run();\n}\nelse {\n  stop();\n}',
    'try {\n  run();\n}\ncatch (error) {\n  stop();\n}',
    'try {\n  run();\n}\nfinally {\n  stop();\n}',
  ])('rejects incorrect brace placement: %s', async (source) => {
    expect(await lint(source)).toEqual(expect.arrayContaining([
      expect.objectContaining({ ruleId: '@stylistic/brace-style' }),
    ]));
  });

  it.each([
    'if (ready) {\n  run();\n} stop();',
    'while (ready) {\n  run();\n} stop();',
    'for (;;) {\n  break;\n} stop();',
    'for (const item of items) {\n  run(item);\n} stop();',
    'for (const item in items) {\n  run(item);\n} stop();',
    'try {\n  run();\n} catch (error) {\n  stop();\n} cleanup();',
    'try {\n  run();\n} finally {\n  cleanup();\n} stop();',
    'switch (value) {\n  default: break;\n} stop();',
    'while (ready) {\n  if (ready) {\n    break;\n  }}',
  ])('requires a newline after a control block: %s', async (source) => {
    expect(await lint(source)).toEqual(expect.arrayContaining([
      expect.objectContaining({ ruleId: 'local/control-block-newline' }),
    ]));
  });

  it('fixes the newline after a control block', async () => {
    const fixer = new ESLint({ fix: true });
    const [result] = await fixer.lintText('if (ready) {\n  run();\n} stop();', {
      filePath: 'src/lint-example.ts',
    });
    expect(result.messages).toEqual([]);
    expect(result.output).toContain('}\n');
    expect(await lint(result.output!)).toEqual([]);
  });

  it('accepts TypeScript and same-line else/catch/finally', async () => {
    expect(await lint(`
const ready: boolean = true;
if (ready) {
  run();
} else {
  stop();
}
try {
  run();
} catch (error) {
  stop();
} finally {
  cleanup();
}
run();
do {
  run();
} while (ready);
`)).toEqual([]);
  });

  it.each([
    { branches: 4, errors: 0 },
    { branches: 5, errors: 1 },
  ])('enforces maximum complexity 5: $branches branches', async ({ branches, errors }) => {
    const body = Array.from({ length: branches }, (_, i) => `if (value === ${i}) {\n  return ${i};\n}`).join('\n');
    const messages = await lint(`function example(value: number) {\n${body}\n}`);
    expect(messages).toHaveLength(errors);
    if (errors > 0) {
      expect(messages[0].ruleId).toBe('complexity');
    }
  });
});
