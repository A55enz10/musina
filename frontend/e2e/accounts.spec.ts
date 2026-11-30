import { test, expect } from '@playwright/test';

test('menu espandibili e cancellazioni confermate con blocco persona titolare', async ({ page }) => {
  test.setTimeout(60000);
  test.skip(process.env.MUSINA_ACCOUNTS_E2E !== '1', 'Solo database effimero sintetico');
  const username = process.env.MUSINA_E2E_USERNAME,
    password = process.env.MUSINA_E2E_PASSWORD;
  if (!username || !password) throw new Error('Credenziali sintetiche mancanti');
  await page.addInitScript(() => {
    (window as unknown as { cspViolations: string[] }).cspViolations = [];
    document.addEventListener('securitypolicyviolation', (event) => {
      (window as unknown as { cspViolations: string[] }).cspViolations.push(event.violatedDirective);
    });
  });
  await page.goto('/');
  await page.getByLabel('Nome utente').fill(username);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: 'Accedi', exact: true }).click();
  const nav = page.getByRole('navigation', { name: 'Anagrafiche' });
  async function expand(name: string) {
    const button = nav.getByRole('button', { name, exact: true });
    if ((await button.getAttribute('aria-expanded')) !== 'true') await button.click();
    return nav.getByRole('list', { name, exact: true });
  }
  let list = await expand('Persone');
  await list.getByRole('button', { name: 'Aggiungi nuovo...', exact: true }).click();
  await page.getByLabel('Nome', { exact: true }).fill('Persona cancellazione');
  await page.getByRole('button', { name: 'Salva', exact: true }).click();
  await expect(nav.getByRole('button', { name: 'Apri persona Persona cancellazione', exact: true })).toBeVisible();
  list = await expand('Conti');
  await list.getByRole('button', { name: 'Aggiungi nuovo...', exact: true }).click();
  await page.getByLabel('Nome', { exact: true }).fill('Conto cancellazione');
  await page
    .getByRole('group', { name: 'Titolari', exact: true })
    .getByLabel('Persona cancellazione', { exact: true })
    .check();
  await page.getByRole('button', { name: 'Salva', exact: true }).click();
  await expect(nav.getByRole('button', { name: 'Apri conto Conto cancellazione', exact: true })).toBeVisible();
  await nav.getByRole('button', { name: 'Apri conto Conto cancellazione', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Conto cancellazione', exact: true })).toBeVisible();
  list = await expand('Gruppi');
  await list.getByRole('button', { name: 'Aggiungi nuovo...', exact: true }).click();
  await page.getByLabel('Nome', { exact: true }).fill('Gruppo cancellazione');
  await page
    .getByRole('group', { name: 'Persone incluse', exact: true })
    .getByLabel('Persona cancellazione', { exact: true })
    .check();
  await page.getByRole('button', { name: 'Salva', exact: true }).click();
  await expect(nav.getByRole('button', { name: 'Apri gruppo Gruppo cancellazione', exact: true })).toBeVisible();
  await nav.getByRole('button', { name: 'Apri gruppo Gruppo cancellazione', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Gruppo cancellazione', exact: true })).toBeVisible();
  await nav.getByRole('button', { name: 'Elimina persona Persona cancellazione', exact: true }).click();
  let dialog = page.getByRole('dialog', { name: 'Elimina persona', exact: true });
  await dialog.getByRole('button', { name: 'Elimina definitivamente', exact: true }).click();
  await expect(dialog.getByRole('alert')).toContainText('Elimina prima i suoi conti');
  await page.keyboard.press('Escape');
  await expect(dialog).not.toBeVisible();
  await expect(nav.getByRole('button', { name: 'Elimina persona Persona cancellazione', exact: true })).toBeFocused();
  // La stessa modale deve restare utilizzabile sopra il menu mobile.
  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByRole('button', { name: 'Apri menu', exact: true }).click();
  await nav.getByRole('button', { name: 'Elimina conto Conto cancellazione', exact: true }).click();
  dialog = page.getByRole('dialog', { name: 'Elimina conto', exact: true });
  await expect(dialog).toContainText('file originali');
  await expect(dialog.getByRole('button', { name: 'Annulla', exact: true })).toBeFocused();
  await dialog.getByRole('button', { name: 'Annulla', exact: true }).click();
  await expect(nav.getByRole('button', { name: 'Apri conto Conto cancellazione', exact: true })).toBeVisible();
  if (process.env.MUSINA_LAYOUT_IMAGES === '1')
    await page.screenshot({ path: '../.tools/menu-mobile.png', fullPage: true });
  await page
    .getByRole('dialog', { name: 'Menu principale', exact: true })
    .getByRole('button', { name: 'Chiudi menu', exact: true })
    .click();
  await page.setViewportSize({ width: 1440, height: 1000 });
  if (process.env.MUSINA_LAYOUT_IMAGES === '1')
    await page.screenshot({ path: '../.tools/menu-desktop.png', fullPage: true });
  for (const [type, name] of [
    ['gruppo', 'Gruppo cancellazione'],
    ['conto', 'Conto cancellazione'],
    ['persona', 'Persona cancellazione'],
  ]) {
    await nav.getByRole('button', { name: `Elimina ${type} ${name}`, exact: true }).click();
    dialog = page.getByRole('dialog', { name: `Elimina ${type}`, exact: true });
    await dialog.getByRole('button', { name: 'Elimina definitivamente', exact: true }).click();
    await expect(dialog).not.toBeVisible();
    await expect(nav.getByRole('button', { name: `Elimina ${type} ${name}`, exact: true })).not.toBeVisible();
    if (type === 'gruppo')
      await expect(nav.getByRole('button', { name: 'Apri conto Conto cancellazione', exact: true })).toBeVisible();
  }
  expect(await page.evaluate(() => (window as unknown as { cspViolations: string[] }).cspViolations)).toEqual([]);
  await page.reload();
  await expect(page.getByRole('main')).not.toContainText('Persona cancellazione');
  expect(await page.evaluate(() => (window as unknown as { cspViolations: string[] }).cspViolations)).toEqual([]);
});

test('persone, titolari, gruppo dinamico, modifica e archiviazione persistenti', async ({ page }) => {
  test.setTimeout(60000);
  test.skip(
    process.env.MUSINA_ACCOUNTS_E2E !== '1',
    'Scritture sintetiche riservate al runner con database effimero dedicato',
  );
  const username = process.env.MUSINA_E2E_USERNAME;
  const password = process.env.MUSINA_E2E_PASSWORD;
  if (!username || !password) throw new Error('Credenziali sintetiche mancanti');
  await page.goto('/');
  await page.getByLabel('Nome utente').fill(username);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: 'Accedi', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Nuovo conto', exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Persone', exact: true }).click();
  for (const name of ['Persona Alfa', 'Persona Beta']) {
    await page.getByRole('button', { name: 'Nuova persona' }).click();
    await page.getByLabel('Nome', { exact: true }).fill(name);
    await page.getByRole('button', { name: 'Salva', exact: true }).click();
    await expect(page.getByRole('button', { name: `Modifica ${name}`, exact: true })).toBeVisible();
  }
  async function createAccount(name: string, joint = false) {
    await page.getByRole('button', { name: 'Conti', exact: true }).click();
    await page.getByRole('button', { name: 'Nuovo conto', exact: true }).click();
    await page.getByLabel('Nome', { exact: true }).fill(name);
    if (joint) await page.getByLabel('Titolarità', { exact: true }).selectOption('JOINT');
    const owners = page.getByRole('group', { name: 'Titolari', exact: true });
    await owners.getByLabel('Persona Alfa', { exact: true }).check();
    if (joint) await owners.getByLabel('Persona Beta', { exact: true }).check();
    await page.getByRole('button', { name: 'Salva', exact: true }).click();
    await expect(page.getByRole('button', { name: `Modifica ${name}`, exact: true })).toBeVisible();
  }
  await createAccount('Conto Alfa');
  await createAccount('Conto Comune', true);
  await page.getByRole('button', { name: 'Gruppi', exact: true }).click();
  await page.getByRole('button', { name: 'Nuovo gruppo', exact: true }).click();
  await page.getByLabel('Nome', { exact: true }).fill('Gruppo Alfa');
  await page
    .getByRole('group', { name: 'Persone incluse', exact: true })
    .getByLabel('Persona Alfa', { exact: true })
    .check();
  const preview = page.getByRole('region', { name: 'Anteprima conti effettivi' });
  await expect(preview.getByRole('listitem')).toHaveText(['Conto Alfa']);
  await page.getByRole('button', { name: 'Salva', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Modifica Gruppo Alfa', exact: true })).toBeVisible();
  await createAccount('Conto Nuovo');
  await page.getByRole('button', { name: 'Gruppi', exact: true }).click();
  await page.getByRole('button', { name: 'Modifica Gruppo Alfa', exact: true }).click();
  await expect(preview.getByRole('listitem')).toHaveText(['Conto Alfa', 'Conto Nuovo']);
  const explicit = page.getByRole('group', { name: 'Conti espliciti', exact: true });
  await explicit.getByLabel('Conto Alfa · Personale', { exact: true }).check();
  await explicit.getByLabel('Conto Comune · Cointestato', { exact: true }).check();
  await expect(preview.getByRole('listitem')).toHaveText(['Conto Alfa', 'Conto Comune', 'Conto Nuovo']);
  await page.getByLabel('Archiviato', { exact: true }).check();
  await page.getByRole('button', { name: 'Salva', exact: true }).click();
  await expect(page.getByRole('form', { name: 'Editor gruppo', exact: true })).not.toBeVisible();
  await expect(page.getByRole('button', { name: 'Modifica Gruppo Alfa', exact: true })).toBeVisible();
  await page.reload();
  await expect(page.getByRole('heading', { name: 'Gruppi', exact: true, level: 1 })).toBeVisible();
  await page.getByRole('button', { name: 'Modifica Gruppo Alfa', exact: true }).click();
  await expect(page.getByLabel('Archiviato', { exact: true })).toBeChecked();
  await expect(explicit.getByLabel('Conto Comune · Cointestato', { exact: true })).toBeChecked();
  await expect(preview.getByRole('listitem')).toHaveText(['Conto Alfa', 'Conto Comune', 'Conto Nuovo']);
  await page.setViewportSize({ width: 390, height: 844 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
});
