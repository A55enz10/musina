import { test, expect } from '@playwright/test';

// Solo fixture sintetiche e API simulate: nessuna credenziale o dato locale nelle immagini.
test.beforeEach(async ({ page }) => {
  await page.route('**/api/**', async (route) => {
    const path = new URL(route.request().url()).pathname;
    const body =
      path === '/api/connection'
        ? {
            message: 'ok',
            username: 'utente.demo.sintetico',
            familyId: 'demo',
            familyName: 'Famiglia dimostrativa',
            role: 'ADMIN',
          }
        : path === '/api/auth/csrf'
          ? { token: 'synthetic-token', headerName: 'X-CSRF-TOKEN' }
          : [];
    if (path === '/api/auth/logout') await route.fulfill({ status: 204 });
    else await route.fulfill({ json: body });
  });
});

test('desktop: menu a sinistra, area centrale e identità nel header', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 1000 });
  await page.goto('/');
  const header = page.getByRole('banner');
  await expect(header.getByText('utente.demo.sintetico')).toBeVisible();
  await expect(header.getByText('Amministratore', { exact: true })).toBeVisible();
  await expect(header.getByText('Famiglia dimostrativa', { exact: true })).toBeVisible();
  const sidebar = page.getByRole('complementary', { name: 'Menu principale' });
  const main = page.getByRole('main');
  await expect(main.getByRole('heading', { level: 1, name: 'Conti' })).toBeVisible();
  const navigationBox = await sidebar.boundingBox(),
    mainBox = await main.boundingBox(),
    headerBox = await header.boundingBox();
  expect(navigationBox!.x + navigationBox!.width).toBeLessThanOrEqual(mainBox!.x);
  expect(headerBox!.y + headerBox!.height).toBeLessThanOrEqual(mainBox!.y);
  await sidebar.getByRole('button', { name: 'Persone', exact: true }).click();
  await expect(main.getByRole('heading', { level: 1, name: 'Persone' })).toBeVisible();
  await expect(sidebar.getByRole('button', { name: 'Persone', exact: true })).toHaveAttribute('aria-current', 'page');
  await sidebar.getByRole('button', { name: 'Gruppi', exact: true }).click();
  await expect(main.getByRole('heading', { level: 1, name: 'Gruppi' })).toBeVisible();
  await expect(header.getByText('utente.demo.sintetico')).toBeVisible();
  if (process.env.MUSINA_LAYOUT_IMAGES === '1')
    await page.screenshot({ path: '../.tools/layout-desktop.png', fullPage: true });
});

test('mobile: menu accessibile, selezione, Escape, focus e logout', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/');
  const toggle = page.getByRole('button', { name: 'Apri menu', exact: true });
  await expect(toggle).toBeVisible();
  await expect(page.getByRole('navigation', { name: 'Anagrafiche' })).not.toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await toggle.click();
  const menu = page.getByRole('dialog', { name: 'Menu principale' });
  await expect(menu).toBeVisible();
  await expect(page.locator('#workspace')).toHaveAttribute('inert', '');
  // Ultima voce del menu: Tab deve tornare ciclicamente al primo controllo.
  await menu.getByRole('button', { name: 'Report', exact: true }).focus();
  await page.keyboard.press('Tab');
  await expect(menu.getByRole('button', { name: 'Chiudi menu', exact: true })).toBeFocused();
  await page.keyboard.press('Escape');
  await expect(toggle).toBeFocused();
  await expect(toggle).toHaveAttribute('aria-expanded', 'false');
  await toggle.click();
  await menu.getByRole('button', { name: 'Persone', exact: true }).click();
  await expect(menu.getByRole('button', { name: 'Persone', exact: true })).toHaveAttribute('aria-expanded', 'true');
  await expect(menu).toBeVisible();
  await menu
    .getByRole('list', { name: 'Persone', exact: true })
    .getByRole('button', { name: 'Aggiungi nuovo...', exact: true })
    .click();
  await expect(page.getByLabel('Nome', { exact: true })).toBeFocused();
  await expect(toggle).toHaveAttribute('aria-expanded', 'false');
  await expect(page.locator('.sidebar')).not.toBeVisible();
  const contentBox = await page.locator('.directory').boundingBox();
  expect(contentBox!.x + contentBox!.width).toBeLessThanOrEqual(390);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  if (process.env.MUSINA_LAYOUT_IMAGES === '1')
    await page.screenshot({ path: '../.tools/layout-mobile.png', fullPage: true });
  await page.setViewportSize({ width: 320, height: 740 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await toggle.click();
  await page.setViewportSize({ width: 1280, height: 900 });
  await expect(page.locator('#workspace')).not.toHaveAttribute('inert');
  await expect(page.getByRole('navigation', { name: 'Anagrafiche' })).toBeVisible();
  await page.getByRole('button', { name: 'Esci', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Accedi', exact: true })).toBeVisible();
  await expect(page.getByRole('navigation', { name: 'Anagrafiche' })).not.toBeVisible();
});
