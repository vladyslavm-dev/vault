import fs from 'node:fs';
import path from 'node:path';

const projectRoot = process.cwd();
const sourceRoot = path.join(projectRoot, 'src', 'app');
const allowlistPath = path.join(projectRoot, 'tools', 'quality', 'no-spaghetti-allowlist.json');

const allowlist = fs.existsSync(allowlistPath)
  ? JSON.parse(fs.readFileSync(allowlistPath, 'utf8'))
  : { rules: {} };

const rules = [
  {
    id: 'focusRunSeq',
    description: 'Legacy focus run sequence counters are banned.',
    regex: /\bfocusRunSeq\b/g,
  },
  {
    id: 'loadSeq',
    description: 'Legacy load sequence counters are banned.',
    regex: /\bloadSeq\b/g,
  },
  {
    id: 'runThreeStepFocusPipeline',
    description: 'runThreeStepFocusPipeline utility is banned.',
    regex: /\brunThreeStepFocusPipeline\b/g,
  },
  {
    id: 'focusPageMathFallback',
    description: 'Focus page resolution must not fall back to findIndex/Math.floor.',
    regex: /findIndex\([\s\S]{0,220}Math\.floor/gm,
  },
  {
    id: 'focusDomQuerySelector',
    description: 'Focus success must not rely on data-focus/querySelector DOM probing.',
    regex: /querySelector\(\s*[`'"]\[data-(focus-id|transfer-id)/g,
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

    if (entry.isFile() && /\.(ts|html|scss)$/.test(entry.name)) {
      files.push(fullPath);
    }
  }

  return files;
}

function isAllowed(ruleId, relativePath) {
  const allowed = allowlist.rules?.[ruleId] ?? [];
  return allowed.some((pattern) => relativePath === pattern || relativePath.startsWith(pattern));
}

const violations = [];
const files = walk(sourceRoot);

for (const file of files) {
  const relative = path.relative(projectRoot, file).replaceAll('\\\\', '/');
  const content = fs.readFileSync(file, 'utf8');

  for (const rule of rules) {
    rule.regex.lastIndex = 0;
    if (!rule.regex.test(content)) {
      continue;
    }

    if (isAllowed(rule.id, relative)) {
      continue;
    }

    violations.push({ rule: rule.id, description: rule.description, file: relative });
  }
}

if (violations.length > 0) {
  console.error('Frontend quality guard failed. Detected banned patterns:');
  for (const violation of violations) {
    console.error(`- [${violation.rule}] ${violation.file}`);
  }
  process.exit(1);
}

console.log('Frontend quality guard passed. No banned patterns found.');
