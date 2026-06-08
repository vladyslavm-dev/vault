export const ASSET_CATEGORIES = [
  'CREDENTIAL',
  'EQUIPMENT',
  'FINANCIAL',
  'HARDWARE',
  'PROTOTYPE',
] as const;

// Locked demo-domain presets mirrored in backend policy/seeder code; keep in sync intentionally.
export const HOME_LOCATIONS = [
  'Finance Unit',
  'Information Security',
  'Legal Counsel',
  'Marketing Studio',
  'R&D Hardware Lab',
  'Secure Archives',
  'Server Room',
  'Software Engineering',
] as const;

export const ISSUE_REASON_PRESETS = [
  'Broken seal',
  'Physical damage',
  'Device fault',
  'Record mismatch',
] as const;

export const DISPOSAL_REASON_PRESETS = [
  'Failed inspection',
  'Damaged beyond repair',
  'Obsolete unit',
  'Retention expired',
] as const;
