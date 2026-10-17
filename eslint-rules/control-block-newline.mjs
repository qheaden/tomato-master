const controlStatements = new Set([
  'IfStatement',
  'ForStatement',
  'ForInStatement',
  'ForOfStatement',
  'WhileStatement',
  'DoWhileStatement',
  'TryStatement',
  'CatchClause',
  'WithStatement',
]);

const continuationKeywords = {
  IfStatement: ['else'],
  TryStatement: ['catch', 'finally'],
  CatchClause: ['finally'],
  DoWhileStatement: ['while'],
};

export default {
  meta: {
    type: 'layout',
    docs: { description: 'Require a newline after a control block, except before continuation keywords' },
    fixable: 'whitespace',
    schema: [],
    messages: { expectedNewline: 'Start the next statement on a new line after this control block.' },
  },
  create(context) {
    const sourceCode = context.sourceCode;

    function check(node) {
      const closingBrace = sourceCode.getLastToken(node);
      const next = sourceCode.getTokenAfter(closingBrace);
      if (!next || closingBrace.loc.end.line !== next.loc.start.line) {
        return;
      }

      const parent = node.parent;
      if (continuationKeywords[parent.type]?.includes(next.value)) {
        return;
      }

      context.report({
        node: closingBrace,
        messageId: 'expectedNewline',
        fix(fixer) {
          const gap = [closingBrace.range[1], next.range[0]];
          if (sourceCode.text.slice(...gap).trim() === '') {
            return fixer.replaceTextRange(gap, '\n');
          }
          return fixer.insertTextBefore(next, '\n');
        },
      });
    }

    return {
      BlockStatement(node) {
        if (controlStatements.has(node.parent.type)) {
          check(node);
        }
      },
      SwitchStatement: check,
    };
  },
};
