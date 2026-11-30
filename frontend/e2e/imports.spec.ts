import { test, expect } from '@playwright/test';

test('import MPS QIF reale: anteprima, conferma, due occorrenze e cancellazione completa', async ({ page }) => {
  test.skip(process.env.MUSINA_ACCOUNTS_E2E !== '1', 'Scritture consentite solo sul DB effimero del runner');
  test.setTimeout(60000);
  await page.addInitScript(() => {
    const violations: string[] = [];
    (window as Window & { musinaCspViolations?: string[] }).musinaCspViolations = violations;
    window.addEventListener('securitypolicyviolation', (event) => violations.push(event.effectiveDirective));
  });
  await page.goto('/');
  await page.getByLabel('Nome utente').fill(process.env.MUSINA_E2E_USERNAME!);
  await page.getByLabel('Password').fill(process.env.MUSINA_E2E_PASSWORD!);
  await page.getByRole('button', { name: 'Accedi', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Importazioni', exact: true })).toBeVisible();
  async function post(path: string, data: unknown) {
    const csrf = await (await page.request.get('/api/auth/csrf')).json();
    const response = await page.request.post(path, { data, headers: { [csrf.headerName]: csrf.token } });
    expect(response.status()).toBe(201);
    return response.json();
  }
  const person = await post('/api/persons', { name: 'Persona import sintetico', archived: false });
  const account = await post('/api/accounts', {
    name: 'Conto import sintetico',
    ownershipType: 'PERSONAL',
    ownerIds: [person.id],
    archived: false,
  });
  await page.getByRole('button', { name: 'Importazioni', exact: true }).click();
  await page.getByLabel('Conto', { exact: true }).selectOption(account.id);
  await page.getByLabel('Tracciato del file').selectOption('mps-qif-bank-v1');
  const qif =
    '!Type:Bank\nD03/02/2025\nPOperazione sintetica\nMNota sintetica\nT-10,30\n^\nD03/02/2025\nPOperazione sintetica\nMNota sintetica\nT-10,30\n^\n';
  const chooserPromise = page.waitForEvent('filechooser');
  await page.getByRole('button', { name: 'Scegli file', exact: true }).click();
  const chooser = await chooserPromise;
  await chooser.setFiles({ name: 'sintetico.qif', mimeType: 'application/octet-stream', buffer: Buffer.from(qif) });
  await expect(page.getByText('sintetico.qif', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Analizza file' }).click();
  const preview = page.getByRole('region', { name: 'Anteprima importazione', exact: true });
  await expect(page.getByRole('dialog', { name: 'Categoria merceologica', exact: true })).not.toBeVisible();
  await expect(preview.getByText('2 righe valide · 0 informative · 0 con errori')).toBeVisible();
  await expect(
    preview.getByRole('img', { name: 'Esito righe: 2 valide, 0 informative, 0 con errori' }).locator('svg'),
  ).toBeVisible();
  await page.setViewportSize({ width: 390, height: 844 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await page.setViewportSize({ width: 1280, height: 900 });
  await expect(preview.getByRole('button', { name: 'Conferma importazione' })).toBeDisabled();
  await preview.getByLabel('Confermo che l’estratto appartiene al conto selezionato').check();
  await preview.getByRole('button', { name: 'Conferma importazione' }).click();
  await page.getByRole('button', { name: 'Vedi movimenti importati' }).click();
  const movementTable = page.getByRole('region', { name: 'Movimenti confermati', exact: true });
  await expect(movementTable.locator('tbody tr')).toHaveCount(2);
  await expect(movementTable.getByText('-10.30 EUR', { exact: true })).toHaveCount(2);
  await post('/api/groups', {
    name: 'Gruppo riepilogo sintetico',
    personIds: [person.id],
    accountIds: [account.id],
    archived: false,
  });
  await page.getByRole('button', { name: 'Conti', exact: true }).click();
  await page.getByRole('button', { name: 'Aggiorna elenco', exact: true }).click();
  await page.getByRole('button', { name: 'Riepilogo Conto import sintetico', exact: true }).click();
  let monthly = page.getByRole('region', { name: 'Riepilogo Conto import sintetico', exact: true });
  const controls = page.locator('.account-period-controls');
  await expect(controls.getByRole('heading', { name: 'febbraio 2025', exact: true })).toBeVisible();
  // Totale al centro della ciambella e voce di legenda.
  await expect(monthly.getByText('20,60 \u20ac', { exact: true })).toHaveCount(2);
  await expect(monthly.getByText('-20,60 \u20ac', { exact: true })).toHaveCount(2);
  await expect(
    monthly.getByRole('group', { name: 'Ripartizione delle uscite del periodo' }).locator('svg'),
  ).toBeVisible();
  await controls.getByRole('button', { name: 'Mese precedente' }).click();
  await expect(controls.getByRole('heading', { name: 'gennaio 2025' })).toBeVisible();
  await expect(monthly.getByText('Nessuna uscita nel periodo selezionato.')).toBeVisible();
  await controls.getByRole('button', { name: 'Mese successivo' }).click();
  await expect(controls.getByRole('heading', { name: 'febbraio 2025' })).toBeVisible();
  await controls.getByRole('button', { name: 'Intervallo personalizzato' }).click();
  const period = page.getByRole('form', { name: 'Periodo di grafico e movimenti', exact: true });
  await period.getByLabel('Dal', { exact: true }).fill('2025-02-03');
  await period.getByLabel('Al', { exact: true }).fill('2025-02-03');
  await period.getByRole('button', { name: 'Applica periodo' }).click();
  await expect(controls.getByRole('heading', { name: '03/02/2025 \u2013 03/02/2025' })).toBeVisible();
  // Totale al centro della ciambella e voce di legenda.
  await expect(monthly.getByText('20,60 \u20ac', { exact: true })).toHaveCount(2);
  await expect(monthly.getByText('-20,60 \u20ac', { exact: true })).toHaveCount(2);
  await page.getByRole('button', { name: 'Gruppi', exact: true }).click();
  await page.getByRole('button', { name: 'Riepilogo Gruppo riepilogo sintetico', exact: true }).click();
  monthly = page.getByRole('region', { name: 'Riepilogo Gruppo riepilogo sintetico', exact: true });
  // Totale al centro della ciambella e voce di legenda.
  await expect(monthly.getByText('20,60 \u20ac', { exact: true })).toHaveCount(2);
  await expect(monthly.getByText('-20,60 \u20ac', { exact: true })).toHaveCount(2);
  await expect(monthly.getByText('1 conto effettivo nel gruppo')).toBeVisible();
  await expect(monthly.getByRole('img').locator('svg')).toBeVisible();
  await page.screenshot({ path: '../.tools/summary-desktop.png', fullPage: true, animations: 'disabled' });
  await page.setViewportSize({ width: 390, height: 844 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  await page.screenshot({ path: '../.tools/summary-mobile.png', fullPage: true, animations: 'disabled' });
  await page.setViewportSize({ width: 1280, height: 900 });
  await page.getByRole('button', { name: 'Importazioni', exact: true }).click();
  await page.getByLabel('Conto', { exact: true }).selectOption(account.id);
  await page.getByRole('button', { name: 'Apri importazione' }).click();
  await page.getByText('Elimina importazione', { exact: true }).click();
  await page.getByLabel('Confermo l’eliminazione completa').check();
  await page.getByRole('button', { name: 'Elimina definitivamente' }).click();
  await expect(page.getByText('Nessuna importazione per questo conto.')).toBeVisible();
  const remaining = await (await page.request.get(`/api/accounts/${account.id}/movements?dateKind=OPERATION`)).json();
  expect(remaining.total).toBe(0);
  expect(
    await page.evaluate(() => (window as Window & { musinaCspViolations?: string[] }).musinaCspViolations),
  ).toEqual([]);
});
