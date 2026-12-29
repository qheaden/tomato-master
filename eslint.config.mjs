import stylistic from '@stylistic/eslint-plugin';
import tseslint from 'typescript-eslint';
import controlBlockNewline from './eslint-rules/control-block-newline.mjs';

export default [
  { ignores: ['dist/**', 'playwright-report/**', 'test-results/**', 'android/app/build/reports/**'] },
  {
    files: ['**/*.{js,mjs,cjs,ts}'],
    languageOptions: {
      parser: tseslint.parser,
    },
    plugins: {
      '@stylistic': stylistic,
      local: { rules: { 'control-block-newline': controlBlockNewline } },
    },
    rules: {
      'curly': ['error', 'all'],
      '@stylistic/brace-style': ['error', '1tbs', { allowSingleLine: false }],
      'local/control-block-newline': 'error',
      'complexity': ['error', { max: 5 }],
    },
  },
];
