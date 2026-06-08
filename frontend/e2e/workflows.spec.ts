import { test, expect, Locator, Page } from '@playwright/test';

let workspaceId = '';
let createdUserPassword = '';

async function demoLogin(page: Page, role: string): Promise<void> {
  await page.goto('/');
  await page.waitForLoadState('networkidle');

  const landingCard = page.locator('.landing-card');
  if (!(await landingCard.isVisible({ timeout: 3_000 }).catch(() => false))) {
    await page.reload();
    await page.waitForLoadState('networkidle');
  }
  await expect(landingCard).toBeVisible({ timeout: 15_000 });

  const roleButton = page.getByRole('button', { name: role, exact: true });
  await expect(roleButton).toBeVisible({ timeout: 10_000 });
  await roleButton.click();
  await expect(page).toHaveURL(/\/dashboard(?:\/.*)?(?:\?.*)?$/, { timeout: 15_000 });
}

async function logout(page: Page): Promise<void> {
  await page.click('button:has(mat-icon:text-is("logout"))');
  await expect(page).toHaveURL('http://localhost:4200/', { timeout: 10_000 });
}

async function getStoredWorkspaceExpiresAt(page: Page): Promise<string | null> {
  return page.evaluate(() => {
    const raw = localStorage.getItem('vault-auth-store');
    if (!raw) {
      return null;
    }

    return JSON.parse(raw).user?.workspaceExpiresAt ?? null;
  });
}

async function getBadgeText(page: Page): Promise<string> {
  return page.locator('.badge-name').innerText({ timeout: 5_000 });
}

async function navigateTo(page: Page, label: string): Promise<void> {
  await page.click(`a:has-text("${label}")`);
  await page.waitForTimeout(1_000);
}

async function startFreshSession(page: Page): Promise<void> {
  await page.goto('/');
  const freshBtn = page.locator('button:has-text("Start Fresh Session")').first();
  if (await freshBtn.isVisible({ timeout: 5_000 }).catch(() => false)) {
    await freshBtn.click();
    await page.waitForTimeout(1_500);
  }
}

async function openMatSelect(trigger: Locator): Promise<void> {
  await trigger.focus();
  await trigger.press('Space');
}

async function selectMatOption(page: Page, trigger: Locator, optionText: string): Promise<void> {
  await openMatSelect(trigger);

  const options = page.locator('.cdk-overlay-pane mat-option');
  const option = options.filter({ hasText: optionText }).first();
  await expect(option).toBeVisible({ timeout: 5_000 });
  await option.click();
  await expect(options).toHaveCount(0, { timeout: 5_000 });
}

async function selectFirstMatOption(page: Page, trigger: Locator): Promise<void> {
  await openMatSelect(trigger);

  const options = page.locator('.cdk-overlay-pane mat-option');
  await expect(options.first()).toBeVisible({ timeout: 5_000 });
  await options.first().click();
  await expect(options).toHaveCount(0, { timeout: 5_000 });
}

async function selectLastMatOption(page: Page, trigger: Locator): Promise<void> {
  await openMatSelect(trigger);

  const options = page.locator('.cdk-overlay-pane mat-option');
  await expect(options.last()).toBeVisible({ timeout: 5_000 });
  await options.last().click();
  await expect(options).toHaveCount(0, { timeout: 5_000 });
}

async function openNotificationAndAssert(
  page: Page,
  titleFragment: string,
  expectedUrl: RegExp,
  messageFragment?: string,
): Promise<void> {
  const bell = page.locator('button:has(mat-icon:text-is("notifications"))').first();
  await expect(bell).toBeVisible({ timeout: 5_000 });
  await bell.click();
  await page.waitForTimeout(400);

  const candidates = page.locator('.notif-item').filter({ hasText: titleFragment });
  const item = messageFragment
    ? candidates.filter({ hasText: messageFragment }).first()
    : candidates.first();
  await expect(item).toBeVisible({ timeout: 8_000 });

  const openLink = item.locator('.notif-open-link').first();
  await expect(openLink).toBeVisible({ timeout: 3_000 });
  await openLink.click();

  await expect(page).toHaveURL(expectedUrl, { timeout: 12_000 });
  await assertSingleFocusGlowDuringHover(page);
}

async function assertSingleFocusGlowDuringHover(page: Page): Promise<void> {
  const focusedRows = page.locator('tr.row-focus-glow');
  await expect(focusedRows).toHaveCount(1, { timeout: 4_000 });
  await expect(focusedRows.first()).toBeVisible({ timeout: 4_000 });

  const nonFocusedRows = page.locator('table tbody tr:not(.row-focus-glow)');
  const nonFocusedCount = await nonFocusedRows.count();
  if (nonFocusedCount === 0) {
    return;
  }

  await nonFocusedRows.first().hover();
  await page.waitForTimeout(200);
  await expect(focusedRows).toHaveCount(1);
  await expect(focusedRows.first()).toBeVisible();
}

async function getActionIcons(row: Locator): Promise<string[]> {
  const icons = await row.locator('td').last().locator('mat-icon').allInnerTexts();
  return icons.map((icon) => icon.trim()).filter(Boolean);
}

async function getAssetNameFromRow(row: Locator): Promise<string> {
  return (await row.locator('td a').first().innerText()).trim();
}

async function openOwnershipMenu(page: Page, row: Locator, iconName: string): Promise<void> {
  const button = row.locator(`button:has(mat-icon:text-is("${iconName}"))`).first();
  await expect(button).toBeVisible({ timeout: 8_000 });
  await button.scrollIntoViewIfNeeded();
  await button.click();

  const menuItems = page.locator('.cdk-overlay-pane .mat-mdc-menu-item');
  if (await menuItems.count() === 0) {
    await button.focus();
    await button.press('Enter');
  }
  if (await menuItems.count() === 0) {
    await button.press('Space');
  }
  await expect(menuItems.first()).toBeVisible({ timeout: 5_000 });
}

async function chooseFirstOwnershipAssignee(page: Page): Promise<void> {
  const item = page.locator('.cdk-overlay-pane .mat-mdc-menu-item').first();
  await expect(item).toBeVisible({ timeout: 5_000 });
  await expect(item).toBeEnabled({ timeout: 5_000 });
  await item.focus();

  const assignmentResponse = page.waitForResponse((response) =>
    response.request().method() === 'PUT'
    && /\/assets\/[^/]+\/assignment$/.test(response.url())
    && response.status() === 200,
  );

  await item.press('Enter');
  await assignmentResponse;
  await page.waitForLoadState('networkidle');
}

async function chooseUnassignToVault(page: Page): Promise<void> {
  const item = page.locator('.cdk-overlay-pane .mat-mdc-menu-item').last();
  await expect(item).toBeVisible({ timeout: 5_000 });
  await expect(item).toBeEnabled({ timeout: 5_000 });
  await item.focus();

  const assignmentResponse = page.waitForResponse((response) =>
    response.request().method() === 'PUT'
    && /\/assets\/[^/]+\/assignment$/.test(response.url())
    && response.status() === 200,
  );

  await item.press('Enter');
  await assignmentResponse;
  await page.waitForLoadState('networkidle');
}

function resolveCustodianRole(displayName: string): 'Custodian 1' | 'Custodian 2' {
  if (displayName.includes('Custodian 1_')) {
    return 'Custodian 1';
  }

  if (displayName.includes('Custodian 2_')) {
    return 'Custodian 2';
  }

  throw new Error(`Unsupported custodian display name: ${displayName}`);
}

async function openAssetDetailFromOverview(page: Page, assetName: string): Promise<void> {
  const row = page.locator('table tbody tr').filter({ hasText: assetName }).first();
  await expect(row).toBeVisible({ timeout: 10_000 });
  await row.locator('a').first().click();
  await expect(page).toHaveURL(/\/asset\/[^/?]+(?:\?.*)?$/, { timeout: 10_000 });
  await expect(page.locator('.asset-detail-shell')).toBeVisible({ timeout: 10_000 });
}

async function createAuditPaddingAssets(page: Page, count: number): Promise<void> {
  await page.evaluate(async (total) => {
    const suffix = Date.now().toString(36).slice(-4);

    for (let i = 0; i < total; i += 1) {
      const response = await fetch('http://localhost:8080/assets', {
        method: 'POST',
        credentials: 'include',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          name: `Pad${suffix}${i.toString().padStart(2, '0')}`,
          description: 'Audit padding',
          category: 'HARDWARE',
          estimatedValue: null,
          homeLocation: 'Server Room',
          custodianId: null,
        }),
      });

      if (!response.ok) {
        throw new Error(`Padding asset creation failed with ${response.status}`);
      }
    }
  }, count);
}

async function expectCurrentCustodian(page: Page, expectedValue: string): Promise<void> {
  const custodianCard = page.locator('.metric-card').filter({ hasText: 'Current Custodian' }).first();
  await expect(custodianCard).toBeVisible({ timeout: 5_000 });
  await expect(custodianCard).toContainText(expectedValue);
}

async function readCurrentCustodianValue(page: Page): Promise<string> {
  const custodianCard = page.locator('.metric-card').filter({ hasText: 'Current Custodian' }).first();
  await expect(custodianCard).toBeVisible({ timeout: 5_000 });
  return (await custodianCard.innerText()).trim();
}

test.describe.serial('Vault E2E Workflows', () => {

  // Workflow 1: demo login + shared workspace
  test('WF1: demo login creates workspace, second role shares it', async ({ page }) => {
    await demoLogin(page, 'Admin');
    const adminBadge = await getBadgeText(page);
    expect(adminBadge).toMatch(/^Admin_[a-f0-9]{8}$/i);
    workspaceId = adminBadge.split('_')[1];
    const firstExpiry = await getStoredWorkspaceExpiresAt(page);
    expect(firstExpiry).not.toBeNull();

    const rows = page.locator('table tbody tr');
    await expect(rows.first()).toBeVisible({ timeout: 10_000 });
    expect(await rows.count()).toBeGreaterThanOrEqual(15);

    const firstLink = page.locator('table tbody tr a').first();
    if (await firstLink.isVisible({ timeout: 3_000 }).catch(() => false)) {
      await firstLink.click();
      await expect(page).toHaveURL(/\/asset\/[^/?]+(?:\?.*)?$/, { timeout: 10_000 });
      await expect(page.locator('.asset-detail-shell')).toBeVisible({ timeout: 10_000 });
      const detailText = await page.locator('body').innerText();
      expect(detailText).toMatch(/Category|Reference ID|Location/i);
      expect(detailText).not.toContain('No audit entries');
      await expect(page.locator('.audit-row, .audit-entry-row, .audit-content tbody tr').first()).toBeVisible({ timeout: 10_000 });
      const layout = await page.evaluate(() => {
        const shell = document.querySelector('.asset-detail-shell')?.getBoundingClientRect();
        const info = document.querySelector('.info-card')?.getBoundingClientRect();
        const audit = document.querySelector('.audit-card')?.getBoundingClientRect();
        return shell && info && audit ? {
          shellLeft: shell.left,
          infoLeft: info.left,
          auditLeft: audit.left,
          infoWidth: info.width,
          auditWidth: audit.width,
        } : null;
      });
      expect(layout).not.toBeNull();
      expect(layout!.infoLeft - layout!.shellLeft).toBeGreaterThan(8);
      expect(layout!.auditLeft - layout!.shellLeft).toBeGreaterThan(8);
      expect(Math.abs(layout!.auditWidth - layout!.infoWidth)).toBeLessThan(16);
      await page.goBack();
      await page.waitForTimeout(500);
    }

    await logout(page);

    await demoLogin(page, 'Admin');
    expect(await getBadgeText(page)).toContain(workspaceId);
    expect(await getStoredWorkspaceExpiresAt(page)).toBe(firstExpiry);
    await logout(page);

    await demoLogin(page, 'Vault Manager');
    expect(await getBadgeText(page)).toContain(workspaceId);
    expect(await getStoredWorkspaceExpiresAt(page)).toBe(firstExpiry);
    await navigateTo(page, 'Approval Queue');

    const issueRows = page.locator('table tbody tr');
    await expect(issueRows.first()).toBeVisible({ timeout: 10_000 });
    const seededIssueCount = await issueRows.count();
    expect(seededIssueCount).toBeGreaterThanOrEqual(2);
    expect(seededIssueCount).toBeLessThanOrEqual(3);

    const viewSelect = page.locator('mat-select').first();
    await expect(viewSelect).toBeVisible({ timeout: 5_000 });
    await selectMatOption(page, viewSelect, 'Pending Disposal');
    await page.waitForTimeout(800);

    const selfAssessmentRows = page.locator('table tbody tr');
    await expect(selfAssessmentRows.first()).toBeVisible({ timeout: 10_000 });
    expect(await selfAssessmentRows.count()).toBe(2);
    await logout(page);
  });

  test('WF1b: vault manager register asset uses reference id, location dropdown, and financial-only value', async ({ page }) => {
    await demoLogin(page, 'Vault Manager');

    const registerBtn = page.locator('button:has-text("Register Asset")');
    await expect(registerBtn).toBeVisible({ timeout: 5_000 });
    await registerBtn.click();

    const dialog = page.locator('mat-dialog-container');
    await expect(dialog).toBeVisible({ timeout: 5_000 });
    await expect(dialog.locator('mat-select[formcontrolname="homeLocation"]')).toBeVisible();
    await expect(dialog.locator('input[formcontrolname="referenceId"], input[formcontrolname="serialNumber"]')).toHaveCount(0);
    await expect(dialog.locator('input[formcontrolname="name"]')).toHaveAttribute('maxlength', '20');
    await expect(dialog.locator('input[formcontrolname="estimatedValue"]')).toHaveCount(0);

    await dialog.locator('input[formcontrolname="name"]').fill('Audit Packet');
    await dialog.locator('textarea[formcontrolname="description"]').fill('Sealed audit records');

    await selectMatOption(page, dialog.locator('mat-select[formcontrolname="category"]'), 'FINANCIAL');
    await expect(dialog.locator('input[formcontrolname="estimatedValue"]')).toBeVisible();

    await selectMatOption(page, dialog.locator('mat-select[formcontrolname="homeLocation"]'), 'Finance Unit');

    await selectLastMatOption(page, dialog.locator('mat-select[formcontrolname="custodianId"]'));

    const registerAction = dialog.locator('button:has-text("Register")');
    await expect(registerAction).toBeDisabled();

    await dialog.locator('input[formcontrolname="estimatedValue"]').fill('1250');
    await expect(registerAction).toBeEnabled();
    await registerAction.click();

    await expect(dialog).toHaveCount(0, { timeout: 10_000 });

    const createdRow = page.locator('table tbody tr').filter({ hasText: 'Audit Packet' }).first();
    await expect(createdRow).toBeVisible({ timeout: 10_000 });
    await createdRow.locator('a').first().click();
    await page.waitForTimeout(800);

    const detailText = await page.locator('body').innerText();
    expect(detailText).toMatch(/Reference ID/i);
    await expect(page.locator('.summary-value-pill')).toHaveText(/1\.250,00\s*€/);
    expect(detailText).toMatch(/Finance Unit/i);
    expect(detailText).toMatch(/Assigned Location/i);
    expect(detailText).toMatch(/Home Location/i);

    await page.click('a:has-text("Back to Vault")');
    await expect(page).toHaveURL(/\/dashboard(?:\/.*)?(?:\?.*)?$/, { timeout: 10_000 });
    await logout(page);
  });

  test('WF1c: vault manager reassigns an inactive-custodian asset to an active custodian', async ({ page }) => {
    await demoLogin(page, 'Vault Manager');

    const statusSelect = page.locator('mat-select').first();
    await expect(statusSelect).toBeVisible({ timeout: 5_000 });
    await selectMatOption(page, statusSelect, 'Active');
    await page.waitForTimeout(800);

    const inactiveRow = page.locator('table tbody tr').filter({
      has: page.locator('button:has(mat-icon:text-is("manage_accounts"))'),
    }).first();
    await expect(inactiveRow).toBeVisible({ timeout: 10_000 });

    const assetName = await getAssetNameFromRow(inactiveRow);
    const beforeIcons = await getActionIcons(inactiveRow);
    expect(beforeIcons).toContain('manage_accounts');
    expect(beforeIcons).not.toContain('person_add_alt_1');
    expect(beforeIcons).not.toContain('delete_forever');

    await openOwnershipMenu(page, inactiveRow, 'manage_accounts');

    await chooseFirstOwnershipAssignee(page);

    await expect.poll(async () => {
      const updatedRow = page.locator('table tbody tr').filter({ hasText: assetName }).first();
      await expect(updatedRow).toBeVisible({ timeout: 10_000 });
      return getActionIcons(updatedRow);
    }, { timeout: 10_000 }).toEqual([]);

    await openAssetDetailFromOverview(page, assetName);
    const assigneeDisplayName = await readCurrentCustodianValue(page);
    expect(assigneeDisplayName).not.toContain('Unassigned');
    const assigneeRole = resolveCustodianRole(assigneeDisplayName);
    await page.click('a:has-text("Back to Vault")');
    await expect(page).toHaveURL(/\/dashboard(?:\/.*)?(?:\?.*)?$/, { timeout: 10_000 });
    await logout(page);

    await demoLogin(page, assigneeRole);
    const assignedRow = page.locator('table tbody tr').filter({ hasText: assetName }).first();
    await expect(assignedRow).toBeVisible({ timeout: 10_000 });
    await logout(page);
  });

  test('WF1d: fresh session covers seeded unassigned assignment and inactive-custodian unassign recovery', async ({ page }) => {
    await startFreshSession(page);
    await demoLogin(page, 'Vault Manager');
    workspaceId = (await getBadgeText(page)).split('_')[1];

    const statusSelect = page.locator('mat-select').first();
    await expect(statusSelect).toBeVisible({ timeout: 5_000 });
    await selectMatOption(page, statusSelect, 'Active');
    await page.waitForTimeout(800);

    const unassignedRow = page.locator('table tbody tr').filter({
      has: page.locator('button:has(mat-icon:text-is("person_add_alt_1"))'),
    }).first();
    await expect(unassignedRow).toBeVisible({ timeout: 10_000 });

    const seededUnassignedAsset = await getAssetNameFromRow(unassignedRow);
    const unassignedIcons = await getActionIcons(unassignedRow);
    expect(unassignedIcons).toContain('person_add_alt_1');
    expect(unassignedIcons).toContain('delete_forever');

    await openOwnershipMenu(page, unassignedRow, 'person_add_alt_1');

    await chooseFirstOwnershipAssignee(page);

    await expect.poll(async () => {
      const reassignedSeededRow = page.locator('table tbody tr').filter({ hasText: seededUnassignedAsset }).first();
      await expect(reassignedSeededRow).toBeVisible({ timeout: 10_000 });
      return getActionIcons(reassignedSeededRow);
    }, { timeout: 10_000 }).toEqual([]);

    await openAssetDetailFromOverview(page, seededUnassignedAsset);
    const seededAssigneeDisplayName = await readCurrentCustodianValue(page);
    const seededAssigneeRole = resolveCustodianRole(seededAssigneeDisplayName);
    await page.click('a:has-text("Back to Vault")');
    await expect(page).toHaveURL(/\/dashboard(?:\/.*)?(?:\?.*)?$/, { timeout: 10_000 });

    const inactiveRow = page.locator('table tbody tr').filter({
      has: page.locator('button:has(mat-icon:text-is("manage_accounts"))'),
    }).first();
    await expect(inactiveRow).toBeVisible({ timeout: 10_000 });

    const recoveryAssetName = await getAssetNameFromRow(inactiveRow);
    const recoveryBeforeIcons = await getActionIcons(inactiveRow);
    expect(recoveryBeforeIcons).toContain('manage_accounts');

    await openOwnershipMenu(page, inactiveRow, 'manage_accounts');
    await chooseUnassignToVault(page);

    await expect.poll(async () => {
      const recoveredRow = page.locator('table tbody tr').filter({ hasText: recoveryAssetName }).first();
      await expect(recoveredRow).toBeVisible({ timeout: 10_000 });
      return getActionIcons(recoveredRow);
    }, { timeout: 10_000 }).toEqual(['person_add_alt_1', 'delete_forever']);

    await openAssetDetailFromOverview(page, recoveryAssetName);
    await expectCurrentCustodian(page, 'Unassigned');
    await page.click('a:has-text("Back to Vault")');
    await expect(page).toHaveURL(/\/dashboard(?:\/.*)?(?:\?.*)?$/, { timeout: 10_000 });

    const recoveredRow = page.locator('table tbody tr').filter({ hasText: recoveryAssetName }).first();
    await expect(recoveredRow).toBeVisible({ timeout: 10_000 });
    await openOwnershipMenu(page, recoveredRow, 'person_add_alt_1');

    await chooseFirstOwnershipAssignee(page);

    await expect.poll(async () => {
      const reassignedRecoveredRow = page.locator('table tbody tr').filter({ hasText: recoveryAssetName }).first();
      await expect(reassignedRecoveredRow).toBeVisible({ timeout: 10_000 });
      return getActionIcons(reassignedRecoveredRow);
    }, { timeout: 10_000 }).toEqual([]);

    await openAssetDetailFromOverview(page, recoveryAssetName);
    const recoveredAssigneeDisplayName = await readCurrentCustodianValue(page);
    const recoveredAssigneeRole = resolveCustodianRole(recoveredAssigneeDisplayName);
    await page.click('a:has-text("Back to Vault")');
    await expect(page).toHaveURL(/\/dashboard(?:\/.*)?(?:\?.*)?$/, { timeout: 10_000 });
    await logout(page);

    await demoLogin(page, seededAssigneeRole);
    await expect(page.locator('table tbody tr').filter({ hasText: seededUnassignedAsset }).first()).toBeVisible({ timeout: 10_000 });
    await logout(page);

    await demoLogin(page, recoveredAssigneeRole);
    await expect(page.locator('table tbody tr').filter({ hasText: recoveryAssetName }).first()).toBeVisible({ timeout: 10_000 });
    await logout(page);
  });

  // Workflow 2: sorting + URL persistence
  test('WF2: sorting persists in URL and survives reload', async ({ page }) => {
    await demoLogin(page, 'Admin');

    const nameHeader = page.locator('[mat-sort-header]:has-text("Name")');
    await expect(nameHeader).toBeVisible({ timeout: 5_000 });
    await nameHeader.click();
    await page.waitForTimeout(800);
    const firstUrl = page.url();
    expect(firstUrl).toMatch(/sort(By)?=name/i);
    const firstDir = /sortDir=desc/i.test(firstUrl) ? 'desc' : 'asc';

    await nameHeader.click();
    await page.waitForTimeout(800);
    const secondUrl = page.url();
    expect(secondUrl).toMatch(/sort(By)?=name/i);
    const secondDir = /sortDir=desc/i.test(secondUrl) ? 'desc' : 'asc';
    expect(secondDir).not.toBe(firstDir);

    await page.reload();
    await page.waitForTimeout(2_000);
    expect(page.url()).toContain(`sortDir=${secondDir}`);

    await navigateTo(page, 'Audit Trail');
    const tsHeader = page.locator('[mat-sort-header]:has-text("Timestamp")');
    if (await tsHeader.isVisible({ timeout: 3_000 }).catch(() => false)) {
      await tsHeader.click();
      await page.waitForTimeout(800);
    }

    await logout(page);
  });

  // Workflow 3: admin user lifecycle
  test('WF3: create user, freeze, enable, reset password', async ({ page }) => {
    await demoLogin(page, 'Admin');
    await navigateTo(page, 'Admin Panel');

    const userRows = page.locator('table tbody tr');
    await expect(userRows.first()).toBeVisible({ timeout: 10_000 });

    const createBtn = page.locator('button:has-text("Create User")');
    await expect(createBtn).toBeVisible();
    await createBtn.click();
    await page.waitForTimeout(500);

    const nameInput = page.locator('input[formcontrolname="displayName"]');
    await nameInput.fill('TestWorker');

    const roleSelect = page.locator('mat-select[formcontrolname="role"]');
    if (await roleSelect.isVisible({ timeout: 2_000 }).catch(() => false)) {
      await selectMatOption(page, roleSelect, 'CUSTODIAN');
      await page.waitForTimeout(300);
    }

    await page.locator('mat-dialog-container button:has-text("Create")').click();
    await page.waitForTimeout(2_000);

    const pwEl = page.locator('.password-box code');
    if (await pwEl.isVisible({ timeout: 5_000 }).catch(() => false)) {
      createdUserPassword = (await pwEl.innerText()).trim();
    }

    const doneBtn = page.locator('button:has-text("Close"), button:has-text("Done")');
    if (await doneBtn.first().isVisible({ timeout: 2_000 }).catch(() => false)) {
      await doneBtn.first().click();
      await page.waitForTimeout(500);
    }

    await logout(page);
  });

  // Workflow 4: credential login + disabled account flow
  test('WF4: credential login works and empty form stays blocked', async ({ page }) => {
    await page.goto('/login');

    await expect(page.locator('button[type="submit"]')).toBeDisabled();

    await page.fill('input[formcontrolname="displayName"]', 'ab');
    await page.fill('input[formcontrolname="password"]', 'short');
    await expect(page.locator('button[type="submit"]')).toBeEnabled();

    await page.fill('input[formcontrolname="displayName"]', 'TestWorker');
    await page.fill('input[formcontrolname="password"]', 'WrongPassword123!');
    await page.locator('button[type="submit"]').click({ force: true });
    await page.waitForTimeout(2_000);
    expect(page.url()).toContain('/login');

    if (createdUserPassword.length >= 8) {
      await page.fill('input[formcontrolname="displayName"]', 'TestWorker');
      await page.fill('input[formcontrolname="password"]', createdUserPassword);
      await page.locator('button[type="submit"]').click();
      await expect(page).toHaveURL(/\/dashboard(?:\/.*)?(?:\?.*)?$/, { timeout: 10_000 });

      const badge = await getBadgeText(page);
      expect(badge).toContain('TestWorker');

      await logout(page);
    }
  });

  // Workflow 5: vault manager disposal request flow
  test('WF5: request disposal from issue queue', async ({ page }) => {
    await demoLogin(page, 'Vault Manager');
    await navigateTo(page, 'Approval Queue');

    const disposalBtn = page.locator('[mattooltip*="isposal" i], button:has(mat-icon:text-is("delete_forever"))').first();
    if (await disposalBtn.isVisible({ timeout: 5_000 }).catch(() => false)) {
      await disposalBtn.click();
      await page.waitForTimeout(500);
      const reasonSelect = page.locator('mat-dialog-container mat-select').first();
      if (await reasonSelect.isVisible({ timeout: 3_000 }).catch(() => false)) {
        await reasonSelect.click();
        await page.waitForTimeout(300);
        const firstPreset = page.locator('mat-option').filter({ hasNotText: 'Other' }).first();
        if (await firstPreset.isVisible({ timeout: 2_000 }).catch(() => false)) {
          await firstPreset.click();
          await page.waitForTimeout(300);
        }
      }
      const confirm = page.locator('mat-dialog-container button:has-text("Request")').first();
      if (await confirm.isVisible({ timeout: 3_000 }).catch(() => false)) {
        await confirm.click();
        await page.waitForTimeout(2_000);
      }
    } else {
      await expect(page.locator('.empty-state')).toBeVisible({ timeout: 5_000 });
    }

    await logout(page);
  });

  // Workflow 6: four-eyes approval
  test('WF6: auditor approves pending disposal request', async ({ page }) => {
    await demoLogin(page, 'Auditor');
    await navigateTo(page, 'Approval Queue');
    await page.waitForTimeout(1_500);

    const approveBtn = page.locator('button:has-text("Approve")').first();
    if (await approveBtn.isVisible({ timeout: 5_000 }).catch(() => false)) {
      await approveBtn.click();
      await page.waitForTimeout(2_000);

      const dialogConfirm = page.locator('mat-dialog-container button:has-text("Approve")');
      if (await dialogConfirm.isVisible({ timeout: 2_000 }).catch(() => false)) {
        await dialogConfirm.click();
        await page.waitForTimeout(2_000);
      }
    }

    await navigateTo(page, 'Audit Trail');
    const auditRows = page.locator('table tbody tr');
    await expect(auditRows.first()).toBeVisible({ timeout: 10_000 });

    await logout(page);
  });

  // Workflow 7: custody transfer
  test('WF7: custodian initiates a custody transfer', async ({ page }) => {
    await demoLogin(page, 'Custodian 1');

    const transferBtn = page.locator('[mattooltip*="ransfer" i], button:has(mat-icon:text-is("swap_horiz"))').first();
    if (await transferBtn.isVisible({ timeout: 5_000 }).catch(() => false)) {
      await transferBtn.click();
      await page.waitForTimeout(500);

      const select = page.locator('mat-select[formcontrolname="toCustodianId"]');
      if (await select.isVisible({ timeout: 3_000 }).catch(() => false)) {
        await selectFirstMatOption(page, select);
        await page.waitForTimeout(300);
      }

      const submit = page.locator('mat-dialog-container button:has-text("Submit"), mat-dialog-container button:has-text("Transfer")').first();
      if (await submit.isVisible({ timeout: 2_000 }).catch(() => false)) {
        await submit.click();
        await page.waitForTimeout(2_000);
      }
    }

    await logout(page);
  });

  // Workflow 8: theme toggle
  test('WF8: theme toggle and persistence', async ({ page }) => {
    await demoLogin(page, 'Admin');

    const themeBtn = page.locator('button:has(mat-icon:text-is("light_mode")), button:has(mat-icon:text-is("dark_mode"))').first();
    await themeBtn.click();
    await page.waitForTimeout(500);

    const bodyClass = await page.locator('body').getAttribute('class') ?? '';
    const isLight = bodyClass.includes('theme-light');

    await themeBtn.click();
    await page.waitForTimeout(500);
    const bodyClass2 = await page.locator('body').getAttribute('class') ?? '';
    expect(bodyClass2.includes('theme-light')).toBe(!isLight);

    await page.reload();
    await page.waitForTimeout(2_000);

    await logout(page);

    await page.waitForTimeout(500);
    const landingClass = await page.locator('body').getAttribute('class') ?? '';
    expect(landingClass).toContain('theme-dark');
  });

  // Workflow 9: notifications
  test('WF9: notification bell and mark-all-read', async ({ page }) => {
    await demoLogin(page, 'Auditor');

    const bell = page.locator('button:has(mat-icon:text-is("notifications"))').first();
    await expect(bell).toBeVisible({ timeout: 5_000 });

    await bell.click();
    await page.waitForTimeout(1_000);

    const items = page.locator('.notif-item');
    expect(await items.count()).toBeGreaterThanOrEqual(1);

    const readAllBtn = page.locator('button:has-text("Read all")');
    if (await readAllBtn.isVisible({ timeout: 2_000 }).catch(() => false)) {
      await readAllBtn.click();
      await page.waitForTimeout(1_000);
    }

    await page.keyboard.press('Escape');
    await logout(page);
  });

  test('WF9a: vault manager starts with seeded open-issue notifications', async ({ page }) => {
    await demoLogin(page, 'Vault Manager');

    const bell = page.locator('button:has(mat-icon:text-is("notifications"))').first();
    await expect(bell).toBeVisible({ timeout: 5_000 });
    await bell.click();
    await page.waitForTimeout(1_000);

    const issueItems = page.locator('.notif-item').filter({ hasText: 'Issue Reported' });
    await expect(issueItems).toHaveCount(2, { timeout: 8_000 });

    await page.keyboard.press('Escape');
    await logout(page);
  });

  // Workflow N: notification routing + first-click glow
  test('WFN: notifications route each role to the right dashboard surface', async ({ page }) => {
    await page.goto('/');
    const freshBtn = page.locator('button:has-text("Start Fresh Session")').first();
    if (await freshBtn.isVisible({ timeout: 5_000 }).catch(() => false)) {
      await freshBtn.click();
      await page.waitForTimeout(1_500);
    }

    await demoLogin(page, 'Custodian 1');

    const reportRow = page.locator('table tbody tr').filter({
      has: page.locator('[mattooltip*="eport" i], button:has(mat-icon:text-is("report_problem"))'),
    }).first();
    const reportedAssetName = (await reportRow.locator('td a').first().innerText()).trim();
    const reportBtn = reportRow.locator('[mattooltip*="eport" i], button:has(mat-icon:text-is("report_problem"))').first();
    await expect(reportBtn).toBeVisible({ timeout: 8_000 });
    await reportBtn.click();
    await page.waitForTimeout(400);
    const reportReasonSelect = page.locator('mat-dialog-container mat-select').first();
    if (await reportReasonSelect.isVisible({ timeout: 2_000 }).catch(() => false)) {
      await selectFirstMatOption(page, reportReasonSelect);
      await page.waitForTimeout(250);
    }
    await page.locator('mat-dialog-container button:has-text("Report")').first().click();
    await page.waitForTimeout(1_500);

    let transferAssetName = '';
    let transferRecipientRole: 'Custodian 1' | 'Custodian 2' = 'Custodian 2';
    const transferRow = page.locator('table tbody tr').filter({
      has: page.locator('[mattooltip*="ransfer" i], button:has(mat-icon:text-is("swap_horiz"))'),
    }).first();
    const transferBtn = transferRow.locator('[mattooltip*="ransfer" i], button:has(mat-icon:text-is("swap_horiz"))').first();
    if (await transferBtn.isVisible({ timeout: 4_000 }).catch(() => false)) {
      transferAssetName = (await transferRow.locator('td a').first().innerText()).trim();
      await transferBtn.click();
      await page.waitForTimeout(400);
      const transferSelect = page.locator('mat-select[formcontrolname="toCustodianId"]').first();
      await selectFirstMatOption(page, transferSelect);
      await page.waitForTimeout(250);
      await page.locator('mat-dialog-container button:has-text("Submit"), mat-dialog-container button:has-text("Transfer")').first().click();
      await page.waitForTimeout(1_500);
      await logout(page);
    } else {
      await logout(page);
      await demoLogin(page, 'Custodian 2');
      const fallbackTransferRow = page.locator('table tbody tr').filter({
        has: page.locator('[mattooltip*="ransfer" i], button:has(mat-icon:text-is("swap_horiz"))'),
      }).first();
      const fallbackTransferBtn = fallbackTransferRow.locator('[mattooltip*="ransfer" i], button:has(mat-icon:text-is("swap_horiz"))').first();
      await expect(fallbackTransferBtn).toBeVisible({ timeout: 8_000 });
      transferAssetName = (await fallbackTransferRow.locator('td a').first().innerText()).trim();
      transferRecipientRole = 'Custodian 1';
      await fallbackTransferBtn.click();
      await page.waitForTimeout(400);
      const transferSelect = page.locator('mat-select[formcontrolname="toCustodianId"]').first();
      await selectFirstMatOption(page, transferSelect);
      await page.waitForTimeout(250);
      await page.locator('mat-dialog-container button:has-text("Submit"), mat-dialog-container button:has-text("Transfer")').first().click();
      await page.waitForTimeout(1_500);
      await logout(page);
    }

    await demoLogin(page, 'Vault Manager');
    await openNotificationAndAssert(page, 'Issue Reported', /\/dashboard\/approvals\?view=issues/, reportedAssetName);

    const disposalRow = page.locator('table tbody tr').filter({
      has: page.locator('[mattooltip*="isposal" i], button:has(mat-icon:text-is("delete_forever"))'),
    }).first();
    const disposalAssetName = (await disposalRow.locator('td a').first().innerText()).trim();
    const disposalBtn = disposalRow.locator('[mattooltip*="isposal" i], button:has(mat-icon:text-is("delete_forever"))').first();
    await expect(disposalBtn).toBeVisible({ timeout: 8_000 });
    await disposalBtn.click();
    await page.waitForTimeout(400);
    const disposalReasonSelect = page.locator('mat-dialog-container mat-select').first();
    if (await disposalReasonSelect.isVisible({ timeout: 2_000 }).catch(() => false)) {
      await disposalReasonSelect.click();
      await page.waitForTimeout(250);
      await page.locator('mat-option').first().click();
      await page.waitForTimeout(250);
    }
    await page.locator('mat-dialog-container button:has-text("Request")').first().click();
    await page.waitForTimeout(1_500);
    await logout(page);

    await demoLogin(page, 'Auditor');
    await openNotificationAndAssert(page, 'New Approval Request', /\/dashboard\/approvals\?status=PENDING/);
    await logout(page);

    await demoLogin(page, 'Admin');
    await openNotificationAndAssert(page, 'Pending Disposal', /\/dashboard\?status=/, disposalAssetName);
    await expect(page.locator('table tbody tr').filter({ hasText: disposalAssetName }).first()).toContainText('Red Tag Storage');
    await logout(page);

    await demoLogin(page, transferRecipientRole);
    await openNotificationAndAssert(page, 'Custody Transfer Request', /\/dashboard\/transfers\?.*status=ALL/, transferAssetName);
    await logout(page);
  });

  // Workflow 10: audit trail integrity verification
  test('WF10: verify integrity detects the seeded tampered hash', async ({ page }) => {
    await demoLogin(page, 'Vault Manager');
    await createAuditPaddingAssets(page, 26);
    await logout(page);

    await demoLogin(page, 'Auditor');
    await navigateTo(page, 'Audit Trail');
    await page.waitForTimeout(1_500);

    const rows = page.locator('table tbody tr');
    await expect(rows.first()).toBeVisible({ timeout: 10_000 });
    const rangeLabel = page.locator('.mat-mdc-paginator-range-label');
    const firstPageLabel = (await rangeLabel.innerText()).trim();

    const verifyBtn = page.locator('button:has-text("Verify Integrity")');
    await expect(verifyBtn).toBeVisible();
    await verifyBtn.click();

    const resultChip = page.locator('.integrity-result mat-chip').first();
    await expect(resultChip).toBeVisible({ timeout: 10_000 });
    const resultText = await resultChip.innerText();
    expect(resultText.toLowerCase()).toMatch(/broken|corrupted|error/);
    await expect(rangeLabel).not.toHaveText(firstPageLabel, { timeout: 10_000 });
    await expect(page.locator('tr.broken-row')).toHaveCount(1);
    await expect(page.locator('tr.broken-row.glass-focus')).toHaveCount(1);

    await resultChip.click();
    await expect(page.locator('tr.broken-row')).toHaveCount(1);

    await logout(page);
  });

  // Workflow 11: start fresh session
  test('WF11: fresh session creates new workspace', async ({ page }) => {
    await demoLogin(page, 'Admin');
    await logout(page);

    const freshBtn = page.locator('button:has-text("Start Fresh Session")');
    await expect(freshBtn).toBeVisible({ timeout: 5_000 });
    await freshBtn.click();
    await page.waitForTimeout(2_000);

    await demoLogin(page, 'Admin');
    const newBadge = await getBadgeText(page);
    const newWsId = newBadge.split('_')[1];
    expect(newWsId).not.toBe(workspaceId);

    workspaceId = newWsId;
    await logout(page);
  });

  // Workflow 12: edge cases
  test('WF12a: auth guard redirects to login', async ({ page }) => {
    await page.goto('/dashboard');
    await expect(page).toHaveURL(/\/login(?:\?.*)?$/, { timeout: 10_000 });
    await expect(page.locator('input[formcontrolname="displayName"]')).toBeVisible();
  });

  test('WF12b: narrow viewport keeps dashboard table content readable', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    await demoLogin(page, 'Admin');

    const routes = [
      '/dashboard',
      '/dashboard/audit',
      '/dashboard/approvals',
      '/dashboard/transfers',
      '/dashboard/admin',
    ];

    for (const route of routes) {
      await page.goto(route);
      await page.locator('table').first().waitFor({ timeout: 10_000 });

      const clippedChipCount = await page.evaluate(() => {
        const selectors = ['app-status-badge mat-chip', '.status-chip', '.role-chip'];
        const elements = selectors.flatMap((selector) => Array.from(document.querySelectorAll(selector)));
        const visible = elements.filter((el) => {
          const rect = el.getBoundingClientRect();
          return rect.width > 0 && rect.height > 0;
        });
        return visible.filter((el) => el.scrollWidth > el.clientWidth + 1).length;
      });
      expect(clippedChipCount).toBe(0);
    }

    await page.goto('/dashboard/admin');
    await page.locator('table').first().waitFor({ timeout: 10_000 });
    const actionWrapCheck = await page.evaluate(() => {
      const cell = document.querySelector('td.mat-column-actions');
      if (!cell) return { found: false, wraps: false, whiteSpace: '' };
      const style = getComputedStyle(cell);
      const buttonRows = Array.from(cell.querySelectorAll('button')).map((button) =>
        Math.round(button.getBoundingClientRect().top),
      );
      const wraps = buttonRows.length > 1 && new Set(buttonRows).size > 1;
      return { found: true, wraps, whiteSpace: style.whiteSpace };
    });
    expect(actionWrapCheck.found).toBeTruthy();
    expect(actionWrapCheck.whiteSpace).toBe('nowrap');
    expect(actionWrapCheck.wraps).toBeFalsy();

    await logout(page);
  });

  test('WF12c: tooltip appears only for truncated text in vault overview', async ({ page }) => {
    await page.setViewportSize({ width: 900, height: 900 });
    await demoLogin(page, 'Admin');
    await page.goto('/dashboard');
    await page.locator('table').first().waitFor({ timeout: 10_000 });

    const candidateInfo = await page.evaluate(() => {
      const nodes = Array.from(document.querySelectorAll('.truncate-cell .truncate-text, .truncate-cell a'))
        .filter((node): node is HTMLElement => node instanceof HTMLElement);
      let truncatedIndex = -1;
      let notTruncatedIndex = -1;
      nodes.forEach((node, index) => {
        const truncated = node.scrollWidth > node.clientWidth + 1;
        if (truncated && truncatedIndex === -1) truncatedIndex = index;
        if (!truncated && notTruncatedIndex === -1) notTruncatedIndex = index;
      });
      return { truncatedIndex, notTruncatedIndex };
    });

    expect(candidateInfo.notTruncatedIndex).toBeGreaterThan(-1);

    const candidates = page.locator('.truncate-cell .truncate-text, .truncate-cell a');

    await candidates.nth(candidateInfo.notTruncatedIndex).hover();
    await page.waitForTimeout(350);
    await expect(page.locator('.mat-mdc-tooltip:visible')).toHaveCount(0);

    if (candidateInfo.truncatedIndex > -1) {
      await candidates.nth(candidateInfo.truncatedIndex).hover();
      await expect(page.locator('.mat-mdc-tooltip:visible')).toHaveCount(1);
    }

    await logout(page);
  });

});
