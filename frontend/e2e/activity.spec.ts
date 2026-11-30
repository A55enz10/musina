import { test, expect } from '@playwright/test';

test('vista conto: colonna movimenti, filtri per segno e scorrimento oltre la prima pagina', async ({ page }) => {
  test.skip(process.env.MUSINA_ACCOUNTS_E2E !== '1', 'Solo dati sintetici nel DB effimero del runner');
  test.setTimeout(60000);
  await page.addInitScript(() => {
    (window as unknown as { activityCsp: string[] }).activityCsp = [];
    document.addEventListener('securitypolicyviolation', (event) =>
      (window as unknown as { activityCsp: string[] }).activityCsp.push(event.violatedDirective),
    );
  });
  await page.setViewportSize({ width: 1440, height: 1000 });
  await page.goto('/');
  await page.getByLabel('Nome utente').fill(process.env.MUSINA_E2E_USERNAME!);
  await page.getByLabel('Password').fill(process.env.MUSINA_E2E_PASSWORD!);
  await page.getByRole('button', { name: 'Accedi', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Nuovo conto', exact: true })).toBeVisible();
  await expect(page.locator('.brand-wordmark')).toHaveAttribute('src', '/assets/brand/musina-wordmark-gold.svg');
  async function token() {
    return (await page.request.get('/api/auth/csrf')).json();
  }
  async function post(path: string, data: unknown) {
    const csrf = await token();
    const response = await page.request.post(path, { data, headers: { [csrf.headerName]: csrf.token } });
    expect(response.status()).toBe(201);
    return response.json();
  }
  const person = await post('/api/persons', { name: 'Persona storico sintetico', archived: false });
  const account = await post('/api/accounts', {
    name: 'Conto storico sintetico',
    ownershipType: 'PERSONAL',
    ownerIds: [person.id],
    archived: false,
  });
  let qif = '!Type:Bank\n';
  for (let i = 0; i < 60; i++)
    qif += `D${i === 59 ? '03/01/2024' : '03/02/2025'}\nP${i < 24 || i >= 50 ? 'Movimento sintetico' : i < 40 ? 'PAG.POS ESERCENTE SINTETICO' : 'ADDEBITO SDD CREDITORE SINTETICO'}\nMDescrizione sintetica\nT${i < 24 ? '10,00' : i < 59 ? '-10,30' : '0,00'}\n^\n`;
  let csrf = await token();
  const upload = await page.request.post(`/api/accounts/${account.id}/imports`, {
    headers: { [csrf.headerName]: csrf.token },
    multipart: {
      importerId: 'mps-qif-bank-v1',
      file: { name: 'storico-sintetico.qif', mimeType: 'application/octet-stream', buffer: Buffer.from(qif) },
    },
  });
  expect(upload.status()).toBe(201);
  const batch = await upload.json();
  csrf = await token();
  expect(
    (
      await page.request.post(`/api/imports/${batch.id}/confirm`, {
        headers: { [csrf.headerName]: csrf.token },
        data: { version: 1, accountConfirmed: true },
      })
    ).status(),
  ).toBe(200);
  await page.reload();
  await page.getByRole('button', { name: 'Riepilogo Conto storico sintetico', exact: true }).click();
  const summary = page.getByRole('region', { name: 'Riepilogo Conto storico sintetico', exact: true });
  const activity = page.getByRole('region', { name: 'Movimenti del conto Conto storico sintetico', exact: true });
  const scroll = activity.getByRole('region', { name: 'Elenco movimenti del conto', exact: true });
  await expect(activity.getByLabel('Tipo di movimento')).toHaveValue('ALL');
  await expect(activity.getByText('50 di 59 movimenti', { exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Nuovo conto', exact: true })).not.toBeVisible();
  await expect(page.getByRole('button', { name: 'Chiudi riepilogo', exact: true })).not.toBeVisible();
  await expect(summary.locator(':scope > :first-child')).toHaveClass('summary-totals');
  await expect(summary.getByText('+240,00 €', { exact: true })).toHaveClass('cash-positive');
  await expect(summary.getByText('-360,50 €', { exact: true })).toHaveClass('cash-negative');
  await expect(summary.getByText('-120,50 €', { exact: true })).toHaveClass('cash-negative');
  const chart = summary.getByRole('group', { name: 'Ripartizione delle uscite del periodo', exact: true });
  expect((await chart.boundingBox())!.height).toBeGreaterThan(150);
  await expect(summary.getByRole('button', { name: /^Settore / })).not.toHaveCount(0);
  const summaryBox = await summary.boundingBox(),
    activityBox = await activity.boundingBox();
  expect(activityBox!.x).toBeGreaterThanOrEqual(summaryBox!.x + summaryBox!.width);
  expect(
    await scroll.evaluate(
      (node) => node.scrollHeight > node.clientHeight && getComputedStyle(node).overflowY === 'auto',
    ),
  ).toBe(true);
  await scroll.evaluate((node) => {
    node.scrollTop = node.scrollHeight;
  });
  await expect(activity.getByText('59 di 59 movimenti', { exact: true })).toBeVisible();
  await expect(scroll.getByRole('listitem')).toHaveCount(59);
  await expect(scroll.getByText('+0,00 EUR', { exact: true })).toHaveCount(0);
  await expect(scroll.getByText('03/01/2024', { exact: true })).toHaveCount(0);
  await activity.getByLabel('Tipo di movimento').selectOption('INCOMING');
  await expect(scroll.getByRole('listitem')).toHaveCount(24);
  await expect(scroll.getByText('+10,00 EUR', { exact: true })).toHaveCount(24);
  await activity.getByLabel('Tipo di movimento').selectOption('OUTGOING');
  await expect(scroll.getByRole('listitem')).toHaveCount(35);
  await expect(scroll.getByText('-10,30 EUR', { exact: true })).toHaveCount(35);
  await expect(scroll.getByText('Non disponibile', { exact: true })).toHaveCount(0);
  await expect(scroll.getByText('Operazione', { exact: true })).toHaveCount(35);
  await expect(scroll.getByRole('button', { name: 'Modifica tipo', exact: true })).toHaveCount(0);
  await scroll.getByRole('button', { name: 'Classifica', exact: true }).first().click();
  const dialog = page.getByRole('dialog', { name: 'Categoria merceologica', exact: true });
  await dialog.getByLabel('Categoria', { exact: true }).selectOption({ label: 'Alimentari' });
  await dialog.getByRole('button', { name: 'Salva', exact: true }).click();
  await expect(dialog).not.toBeVisible();
  await summary.getByRole('button', { name: 'Filtra categoria Alimentari', exact: true }).click();
  await expect(scroll.getByRole('listitem')).toHaveCount(1);
  await expect(scroll.getByText('Alimentari \u00b7 Manuale', { exact: true })).toBeVisible();
  await summary.getByRole('button', { name: 'Filtra categoria Da categorizzare', exact: true }).click();
  await expect(scroll.getByRole('listitem')).toHaveCount(15);
  await activity.getByRole('button', { name: 'Tutte le categorie', exact: true }).click();
  await expect(scroll.getByRole('listitem')).toHaveCount(35);
  const controls = page.locator('.account-period-controls');
  await controls.getByRole('button', { name: 'Mese precedente', exact: true }).click();
  await expect(controls.getByRole('heading', { name: 'gennaio 2025', exact: true })).toBeVisible();
  await expect(activity.getByText('Nessun movimento in uscita.', { exact: true })).toBeVisible();
  await controls.getByRole('button', { name: 'Intervallo personalizzato', exact: true }).click();
  const period = page.getByRole('form', { name: 'Periodo di grafico e movimenti', exact: true });
  await period.getByLabel('Dal', { exact: true }).fill('2024-01-01');
  await period.getByLabel('Al', { exact: true }).fill('2025-02-28');
  await period.getByRole('button', { name: 'Applica periodo', exact: true }).click();
  await expect(activity.getByLabel('Tipo di movimento')).toHaveValue('OUTGOING');
  await expect(scroll.getByRole('listitem')).toHaveCount(35);
  await activity.getByLabel('Tipo di movimento').selectOption('ALL');
  await expect(activity.getByText('50 di 60 movimenti', { exact: true })).toBeVisible();
  await page.screenshot({ path: '../.tools/account-activity-desktop.png', fullPage: true, animations: 'disabled' });
  await page.setViewportSize({ width: 390, height: 844 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  const mobileSummary = await summary.boundingBox(),
    mobileActivity = await activity.boundingBox();
  expect(mobileActivity!.y).toBeGreaterThan(mobileSummary!.y + mobileSummary!.height);
  await activity.scrollIntoViewIfNeeded();
  await page.screenshot({ path: '../.tools/account-activity-mobile.png', fullPage: true, animations: 'disabled' });
  await page.setViewportSize({ width: 320, height: 740 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  expect(await page.evaluate(() => (window as unknown as { activityCsp: string[] }).activityCsp)).toEqual([]);
});
