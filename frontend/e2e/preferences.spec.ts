import { test, expect } from '@playwright/test';

test('preferenze: reload, filtri, isolamento e conto rimosso', async ({ page }) => {
  let username = 'utente-sintetico',
    familyId = 'famiglia-sintetica';
  let accountId = 'conto-sintetico';
  const violations: string[] = [];
  await page.exposeFunction('recordPreferenceCsp', (directive: string) => violations.push(directive));
  await page.addInitScript(() =>
    document.addEventListener('securitypolicyviolation', (e) => {
      void (window as unknown as { recordPreferenceCsp: (s: string) => Promise<void> }).recordPreferenceCsp(
        e.violatedDirective,
      );
    }),
  );
  await page.route('**/api/**', async (route) => {
    const path = new URL(route.request().url()).pathname;
    const body =
      path === '/api/connection'
        ? { username, familyId, familyName: 'Famiglia sintetica', role: 'ADMIN', message: 'ok' }
        : path === '/api/accounts'
          ? [
              {
                id: accountId,
                name: 'Conto sintetico',
                archived: false,
                ownershipType: 'PERSONAL',
                ownerIds: [],
                currency: 'EUR',
              },
            ]
          : path === '/api/importers'
            ? [{ id: 'mps-qif-bank-v1', name: 'MPS QIF', version: '1', extension: 'qif', dateKinds: ['OPERATION'] }]
            : path.endsWith('/movements')
              ? { items: [], total: 0, missingDate: 0, page: 0, size: 50 }
              : [];
    await route.fulfill({ json: body });
  });
  await page.goto('/');
  await page.getByRole('button', { name: 'Movimenti', exact: true }).click();
  await expect(page.getByLabel('Conto', { exact: true })).toHaveValue(accountId);
  await page.getByLabel('Dal', { exact: true }).fill('2026-01-02');
  await page.getByLabel('Data di riferimento').selectOption('VALUE');
  await page.reload();
  await expect(page.getByRole('heading', { level: 1, name: 'Movimenti' })).toBeVisible();
  await expect(page.getByLabel('Dal', { exact: true })).toHaveValue('2026-01-02');
  await expect(page.getByLabel('Data di riferimento')).toHaveValue('VALUE');
  username = 'altro-utente';
  await page.reload();
  await expect(page.getByRole('heading', { level: 1, name: 'Conti' })).toBeVisible();
  username = 'utente-sintetico';
  familyId = 'altra-famiglia';
  await page.reload();
  await expect(page.getByRole('heading', { level: 1, name: 'Conti' })).toBeVisible();
  familyId = 'famiglia-sintetica';
  accountId = 'nuovo-conto';
  const requested: string[] = [];
  page.on('request', (request) => {
    if (request.url().includes('/movements?')) requested.push(request.url());
  });
  await page.reload();
  await expect(page.getByLabel('Conto', { exact: true })).toHaveValue(accountId);
  await expect(page.getByLabel('Dal', { exact: true })).toHaveValue('');
  await expect.poll(() => requested.length).toBeGreaterThan(0);
  expect(requested.every((url) => url.includes('/accounts/nuovo-conto/'))).toBe(true);
  await page.getByRole('button', { name: 'Importazioni', exact: true }).click();
  await expect(page.getByLabel('File estratto')).toBeVisible();
  await page.screenshot({ path: '../.tools/importer-desktop.png', fullPage: true, animations: 'disabled' });
  await page.setViewportSize({ width: 390, height: 844 });
  await expect(page.getByLabel('File estratto')).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  await page.screenshot({ path: '../.tools/importer-mobile.png', fullPage: true, animations: 'disabled' });
  expect(violations).toEqual([]);
});
