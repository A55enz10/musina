import { test, expect } from '@playwright/test';

test('categoria unica: risoluzione, richiesta delle righe irrisolte e riuso esercente', async ({ page }) => {
  test.skip(process.env.MUSINA_ACCOUNTS_E2E !== '1', 'Solo database sintetico effimero');
  test.setTimeout(60000);
  await page.addInitScript(() => {
    (window as unknown as { categoryCsp: string[] }).categoryCsp = [];
    document.addEventListener('securitypolicyviolation', (event) =>
      (window as unknown as { categoryCsp: string[] }).categoryCsp.push(event.violatedDirective),
    );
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
  const person = await post('/api/persons', { name: 'Persona categorie sintetica', archived: false });
  const account = await post('/api/accounts', {
    name: 'Conto categorie sintetico',
    ownershipType: 'PERSONAL',
    ownerIds: [person.id],
    archived: false,
  });
  await page.getByRole('button', { name: 'Importazioni', exact: true }).click();
  await page.getByLabel('Conto', { exact: true }).selectOption(account.id);
  await page.getByLabel('Tracciato del file').selectOption('mps-qif-bank-v1');
  async function upload(qif: string, name: string) {
    const chooser = page.waitForEvent('filechooser');
    await page.getByRole('button', { name: 'Scegli file', exact: true }).click();
    await (await chooser).setFiles({ name, mimeType: 'application/octet-stream', buffer: Buffer.from(qif) });
    await page.getByRole('button', { name: 'Analizza file', exact: true }).click();
  }
  await upload(
    '!Type:Bank\nD03/02/2025\nPPAG.POS FARMACIA SINTETICA\nT-4,00\n^\nD03/02/2025\nPPAG.POS CANALE NEGOZIO ALFA IMP IN DIV ORIG 10 00 COM E 0 00\nT-10,00\n^\nD03/02/2025\nPPAG.POS CANALE ALFA NEGOZIO IMP IN DIV ORIG 40 50 COM E 1 20\nT-20,00\n^\nD03/02/2025\nPBONIFICO BENEFICIARIO SINTETICO\nT-20,00\n^\nD03/02/2025\nPGIROCONTO SINTETICO\nT-100,00\n^\nD03/02/2025\nPACCREDITO STIPENDIO SINTETICO\nT1500,00\n^\nD03/02/2025\nPADDEBITO SEPA CREDITORE SINTETICO\nT-30,00\n^\n',
    'categorie-sintetiche.qif',
  );
  const dialog = page.getByRole('dialog', { name: 'Categoria merceologica', exact: true });
  await expect(dialog.getByText('3 righe ancora da categorizzare', { exact: true })).toBeVisible();
  await expect(dialog.locator('strong').filter({ hasText: /^CANALE NEGOZIO ALFA IMP IN DIV ORIG/ })).toBeVisible();
  // «Da categorizzare», 15 voci del dizionario e 11 categorie di sistema.
  await expect(dialog.getByLabel('Categoria', { exact: true }).locator('option')).toHaveCount(27);
  await expect(dialog.locator('optgroup')).toHaveCount(0);
  await dialog.getByRole('button', { name: 'Sospendi', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Conferma importazione', exact: true })).toBeDisabled();
  await expect(page.getByText(/Riga .*Salute · Automatico/)).toBeVisible();
  await expect(page.getByText(/Riga .*Giroconti · Automatico/)).toBeVisible();
  await expect(page.getByText(/Riga .*Stipendi · Automatico/)).toBeVisible();
  await expect(page.getByText(/Riga .*Addebiti SEPA · Automatico/)).toBeVisible();
  await page.getByRole('button', { name: 'Completa categorizzazione', exact: true }).click();
  await dialog.getByRole('button', { name: 'Gestisci categorie', exact: true }).click();
  const dictionary = page.getByRole('dialog', { name: 'Dizionario categorie', exact: true });
  await expect(dictionary.getByLabel('Aggiungi a', { exact: true })).toHaveCount(0);
  await expect(dictionary.getByRole('button', { name: 'Rimuovi Imposte e tributi', exact: true })).toHaveCount(0);
  await expect(dictionary.getByText('Nessuna regola.', { exact: false })).toBeVisible();
  await dictionary.getByLabel('Nome categoria', { exact: true }).fill('Categoria sintetica');
  await dictionary.getByRole('button', { name: 'Aggiungi categoria', exact: true }).click();
  await dictionary.getByRole('button', { name: 'Rimuovi Categoria sintetica', exact: true }).click();
  const removal = page.getByRole('dialog', { name: 'Rimuovi categoria', exact: true });
  await removal.getByRole('button', { name: 'Rimuovi', exact: true }).click();
  await expect(removal).not.toBeVisible();
  await dictionary.getByRole('button', { name: 'Chiudi dizionario', exact: true }).click();
  await dialog.getByLabel('Categoria', { exact: true }).selectOption({ label: 'Alimentari' });
  await expect(dialog.getByRole('button', { name: 'Salva tutte le occorrenze simili (1)', exact: true })).toBeEnabled();
  await dialog.getByLabel('Parole chiave', { exact: true }).fill('negozio assente');
  await expect(
    dialog.getByRole('button', { name: 'Salva e applica a tutte le corrispondenze (0)', exact: true }),
  ).toBeDisabled();
  await expect(dialog.getByRole('button', { name: 'Salva', exact: true })).toHaveCount(0);
  await dialog.getByLabel('Parole chiave', { exact: true }).fill('negozio àlfa');
  await expect(
    dialog.getByRole('button', { name: 'Salva e applica a tutte le corrispondenze (2)', exact: true }),
  ).toBeEnabled();
  await page.setViewportSize({ width: 320, height: 740 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  await page.screenshot({ path: '../.tools/category-choice-mobile.png', fullPage: true, animations: 'disabled' });
  await page.setViewportSize({ width: 1280, height: 900 });
  // Campo vuoto: Salva resta singolo e non crea regole.
  await dialog.getByLabel('Parole chiave', { exact: true }).fill('');
  await dialog.getByRole('button', { name: 'Salva', exact: true }).click();
  await expect(dialog.getByText('2 righe ancora da categorizzare', { exact: true })).toBeVisible();
  await expect(dialog.locator('strong').filter({ hasText: /^CANALE ALFA NEGOZIO IMP IN DIV ORIG/ })).toBeVisible();
  await dialog.getByLabel('Categoria', { exact: true }).selectOption({ label: 'Alimentari' });
  await dialog.getByLabel('Parole chiave', { exact: true }).fill('alfa negozio');
  await dialog.getByRole('button', { name: 'Salva e applica a tutte le corrispondenze (1)', exact: true }).click();
  await expect(dialog.getByText('1 riga ancora da categorizzare', { exact: true })).toBeVisible();
  await expect(dialog.locator('strong').filter({ hasText: /^BONIFICO BENEFICIARIO SINTETICO$/ })).toBeVisible();
  await dialog.getByLabel('Categoria', { exact: true }).selectOption({ label: 'Casa' });
  await dialog.getByRole('button', { name: 'Salva', exact: true }).click();
  await expect(dialog).not.toBeVisible();
  await expect(page.getByText('7 di 7 righe categorizzate · 0 da categorizzare', { exact: true })).toBeVisible();
  await page.getByLabel('Confermo che l’estratto appartiene al conto selezionato').check();
  await page.getByRole('button', { name: 'Conferma importazione', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Vedi movimenti importati', exact: true })).toBeVisible();
  await upload(
    '!Type:Bank\nD03/03/2025\nPPAG.POS TERMINALE NEGOZIO ALFA ALTRA DESCRIZIONE IMP IN DIV ORIG 77 80 COM E 2 90\nT-7,00\n^\n',
    'esercente-riconosciuto.qif',
  );
  await expect(page.getByText('1 di 1 righe categorizzate · 0 da categorizzare', { exact: true })).toBeVisible();
  await expect(dialog).not.toBeVisible();
  await expect(page.getByText(/Riga .*Alimentari · Automatico/)).toBeVisible();
  const rules = await (await page.request.get('/api/merchant-keyword-rules')).json();
  expect(rules.map((rule: { keywords: string; categoryName: string }) => [rule.keywords, rule.categoryName])).toEqual([
    ['ALFA NEGOZIO', 'Alimentari'],
  ]);
  await page.getByLabel('Confermo che l’estratto appartiene al conto selezionato').check();
  await page.getByRole('button', { name: 'Conferma importazione', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Vedi movimenti importati', exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Conti', exact: true }).click();
  await page.getByRole('button', { name: 'Aggiorna elenco', exact: true }).click();
  await page.getByRole('button', { name: 'Riepilogo Conto categorie sintetico', exact: true }).click();
  await expect(page.locator('.navigation-item-name').first()).toHaveCSS('justify-content', /^(?:flex|flow)-start$/);
  await expect(page.locator('.navigation-item-name').first()).toHaveCSS('text-align', 'left');
  const activity = page.getByRole('region', { name: 'Movimenti del conto Conto categorie sintetico', exact: true });
  await expect(activity.getByText('Alimentari · Automatico', { exact: true })).toBeVisible();
  await expect(activity.getByRole('button', { name: 'Modifica tipo', exact: true })).toHaveCount(0);
  await expect(activity.getByRole('button', { name: 'Categoria POS', exact: true })).toHaveCount(0);
  await expect(page.getByRole('heading', { name: 'Uscite per categoria', exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Filtra categoria Alimentari', exact: true }).click();
  await expect(activity.getByText('1 di 1 movimenti', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Mese precedente', exact: true }).click();
  // Il giroconto è un trasferimento: fuori da entrate/uscite e dalle ciambelle, indicato nella nota.
  await expect(page.getByRole('button', { name: 'Filtra categoria Giroconti', exact: true })).toHaveCount(0);
  await expect(page.getByText(/trasferimenti esclusi da entrate e uscite: 1, netto -100,00 €/)).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Entrate per categoria', exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Filtra entrate Stipendi', exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Filtra categoria Addebiti SEPA', exact: true }).click();
  await expect(activity.getByText('Addebiti SEPA · Automatico', { exact: true })).toBeVisible();
  await expect(activity.getByText('1 di 1 movimenti', { exact: true })).toBeVisible();
  await activity.getByRole('button', { name: 'Tutte le categorie', exact: true }).click();
  await activity.getByLabel('Tipo di movimento').selectOption('ALL');
  await expect(activity.getByText('Stipendi · Automatico', { exact: true })).toBeVisible();
  await page.screenshot({ path: '../.tools/category-resolution-desktop.png', fullPage: true, animations: 'disabled' });
  // Report: febbraio con stipendio, consumi e giroconto escluso dal confronto.
  await page.getByRole('button', { name: 'Report', exact: true }).click();
  await page.getByLabel('Conto o gruppo', { exact: true }).selectOption({ label: 'Conto categorie sintetico' });
  await expect(page.getByRole('heading', { name: 'marzo 2025', exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Periodo precedente', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'febbraio 2025', exact: true })).toBeVisible();
  const reportSummary = page.getByRole('region', { name: 'Riepilogo', exact: true });
  await expect(reportSummary.getByText('1.500,00 €', { exact: true })).toBeVisible();
  await expect(reportSummary.getByText('84,00 €', { exact: true })).toBeVisible();
  await expect(reportSummary.getByText('+1.416,00 €', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Movimenti di Trasferimenti da verificare', exact: true }).click();
  const drill = page.getByRole('region', { name: 'Movimenti di Trasferimenti da verificare', exact: true });
  await expect(drill.getByText('GIROCONTO SINTETICO', { exact: true })).toBeVisible();
  await expect(drill.getByText('1 di 1 movimenti', { exact: true })).toBeVisible();
  await page.screenshot({ path: '../.tools/report-desktop.png', fullPage: true, animations: 'disabled' });
  await page.setViewportSize({ width: 320, height: 740 });
  await page.screenshot({ path: '../.tools/report-mobile.png', fullPage: true, animations: 'disabled' });
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  expect(await page.evaluate(() => (window as unknown as { categoryCsp: string[] }).categoryCsp)).toEqual([]);
});
