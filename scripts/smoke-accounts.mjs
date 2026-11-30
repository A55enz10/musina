import { randomBytes, randomUUID } from 'node:crypto';
import { execFileSync, spawn } from 'node:child_process';
import { setTimeout as delay } from 'node:timers/promises';
import { fileURLToPath } from 'node:url';

// Database nuovo, effimero e senza volume: non usa né migra il database locale.
const root = fileURLToPath(new URL('../', import.meta.url));
const name = `musina-accounts-smoke-${randomUUID()}`;
const dbPassword = randomBytes(24).toString('hex');
const appPassword = randomBytes(24).toString('hex');
const environment = { ...process.env, POSTGRES_DB: 'musina_dev', POSTGRES_USER: 'musina_dev', POSTGRES_PASSWORD: dbPassword };
function docker(args) {
  return execFileSync('docker', args, { cwd: root, env: environment, encoding: 'utf8', windowsHide: true, stdio: ['ignore', 'pipe', 'pipe'] }).trim();
}
let started = false;
try {
  docker(['run', '-d', '--rm', '--name', name, '--label', 'it.musina.purpose=accounts-browser-tests',
    '-e', 'POSTGRES_DB', '-e', 'POSTGRES_USER', '-e', 'POSTGRES_PASSWORD', '-p', '127.0.0.1::5432', 'postgres:18.7']);
  started = true;
  let ready = false;
  for (let attempt = 0; attempt < 60; attempt++) {
    try { docker(['exec', name, 'pg_isready', '-h', '127.0.0.1', '-U', 'musina_dev', '-d', 'musina_dev']); ready = true; break; }
    catch { await delay(500); }
  }
  if (!ready) throw new Error('PostgreSQL temporaneo non pronto');
  const mapping = docker(['port', name, '5432/tcp']);
  const port = mapping.split(':').at(-1);
  if (!port || !/^\d+$/.test(port)) throw new Error('Porta del database temporaneo non valida');
  console.log('Database browser sintetico isolato pronto; avvio JAR e Playwright.');
  const result = await new Promise((resolve, reject) => {
    const child = spawn(process.execPath, ['scripts/smoke.mjs'], { cwd: root, windowsHide: true, stdio: 'inherit',
      env: { ...process.env, MUSINA_DB_NAME: 'musina_dev', MUSINA_DB_USER: 'musina_dev', MUSINA_DB_PASSWORD: dbPassword,
        MUSINA_DB_PORT: port, MUSINA_BOOTSTRAP_USERNAME: 'accounts.smoke', MUSINA_BOOTSTRAP_PASSWORD: appPassword,
        MUSINA_BOOTSTRAP_FAMILY: 'Famiglia sintetica browser', MUSINA_E2E_USERNAME: 'accounts.smoke', MUSINA_E2E_PASSWORD: appPassword,
        MUSINA_ACCOUNTS_E2E: '1', MUSINA_SMOKE_PORT: process.env.MUSINA_SMOKE_PORT ?? '18082' } });
    child.on('error', reject); child.on('exit', code => resolve(code ?? 1));
  });
  if (result !== 0) throw new Error('Smoke anagrafiche fallito');
} catch {
  console.error('Smoke isolato non riuscito. Consultare i report locali senza condividere credenziali o log integrali.');
  process.exitCode = 1;
} finally {
  if (started) { docker(['stop', name]); console.log('Container browser temporaneo rimosso; database locale non modificato.'); }
}
