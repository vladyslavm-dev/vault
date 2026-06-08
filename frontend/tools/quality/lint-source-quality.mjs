import fs from 'node:fs';
import path from 'node:path';

const projectRoot = process.cwd();
const sourceRoot = path.join(projectRoot, 'src');
const fileExtensions = new Set(['.ts', '.html', '.scss', '.css']);
const testSuffixes = ['.spec.ts', '.test.ts'];

const rules = [
  {
    id: 'todoComment',
    description: 'TODO/HACK/FIXME/temp comments are not allowed in app source.',
    test: (line) => /^\s*(?:\/\/|\/\*+|\*)\s*(?:TODO|HACK|FIXME|TEMP|temporary)\b/i.test(line),
  },
  {
    id: 'narrationComment',
    description: 'Narration comments are not allowed in app source.',
    test: (line) =>
      /^\s*(?:\/\/|\/\*+|\*)\s*(?:This function|Helper function|Initialize\b|Loop through\b|Check if\b|Handle\b|Return the\b)/i.test(line),
  },
  {
    id: 'tsEscape',
    description: '@ts-ignore and @ts-expect-error are not allowed in app source.',
    test: (line) => /@ts-ignore|@ts-expect-error/.test(line),
  },
  {
    id: 'explicitAny',
    description: 'Explicit any casts/types are not allowed in app source.',
    test: (line) => /\bas any\b|:\s*any\b|<any>/.test(line),
  },
  {
    id: 'consoleLog',
    description: 'console.log is not allowed in app source.',
    test: (line) => /console\.log\s*\(/.test(line),
  },
];

function walk(dir) {
  const entries = fs.readdirSync(dir, { withFileTypes: true });
  const files = [];

  for (const entry of entries) {
    const fullPath = path.join(dir, entry.name);

    if (entry.isDirectory()) {
      files.push(...walk(fullPath));
      continue;
    }

    if (!entry.isFile()) {
      continue;
    }

    if (!fileExtensions.has(path.extname(entry.name))) {
      continue;
    }

    if (testSuffixes.some((suffix) => entry.name.endsWith(suffix))) {
      continue;
    }

    files.push(fullPath);
  }

  return files;
}

const violations = [];

for (const file of walk(sourceRoot)) {
  const relativePath = path.relative(projectRoot, file).replaceAll('\\', '/');
  const lines = fs.readFileSync(file, 'utf8').split('\n');

  lines.forEach((line, index) => {
    for (const rule of rules) {
      if (!rule.test(line)) {
        continue;
      }

      violations.push({
        rule: rule.id,
        description: rule.description,
        file: relativePath,
        line: index + 1,
      });
    }
  });
}

if (violations.length > 0) {
  console.error('guard:source-quality failed. Detected hygiene violations:');
  for (const violation of violations) {
    console.error(`- [${violation.rule}] ${violation.file}:${violation.line} — ${violation.description}`);
  }
  process.exit(1);
}

console.log('guard:source-quality passed. No hygiene violations found in app source.');
