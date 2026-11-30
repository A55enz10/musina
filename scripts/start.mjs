import { spawn } from 'node:child_process';
import { readFileSync, existsSync } from 'node:fs';
import { createServer } from 'node:net';
import { fileURLToPath } from 'node:url';
import { setTimeout as delay } from 'node:timers/promises';

const root = fileURLToPath(new URL('../', import.meta.url));
const local = {};
const envPath = new URL('../.env', import.meta.url);
if (existsSync(envPath)) {
  for (const line of readFileSync(envPath, 'utf8').split(/\r?\n/)) {
    const index = line.indexOf('=');
    if (index > 0 && !line.startsWith('#')) local[line.slice(0, index)] = line.slice(index + 1);
  }
}
const configuredPort = process.env.MUSINA_PORT ?? local.MUSINA_PORT ?? '8080';
if (!/^\d+$/.test(configuredPort) || +configuredPort < 1 || +configuredPort > 65535) throw new Error('Porta Musina non valida.');
const port = +configuredPort;
const url = `http://127.0.0.1:${port}`;

// Evita di aprire per errore un server preesistente sulla stessa porta.
await new Promise((resolve, reject) => {
  const probe = createServer();
  probe.once('error', () => reject(new Error(`Porta ${port} occupata: arrestare il precedente server Musina e riprovare.`)));
  probe.listen(port, '127.0.0.1', () => probe.close(resolve));
});

const app = spawn(process.argv[2], ['-jar', 'backend/build/libs/musina.jar'], {
  cwd: root, stdio: 'inherit', windowsHide: true,
  // Questo launcher CLI gestisce già il browser dopo il controllo HTTP.
  env: { ...process.env, MUSINA_OPEN_BROWSER: 'false' },
});
let stopped = false;
let exited = false;
const completion = new Promise(resolve => {
  app.once('error', () => { exited = true; console.error('Avvio Java non riuscito.'); resolve(1); });
  app.once('exit', code => { exited = true; resolve(stopped ? 0 : code ?? 1); });
});
function stop() { stopped = true; if (!exited) app.kill(); }
process.once('SIGINT', stop);
process.once('SIGTERM', stop);

async function openBrowser() {
  const command = process.platform === 'win32' ? 'powershell.exe' : process.platform === 'darwin' ? 'open' : 'xdg-open';
  const args = process.platform === 'win32'
    ? ['-NoProfile', '-NonInteractive', '-WindowStyle', 'Hidden', '-Command', `Start-Process '${url}'`]
    : [url];
  await new Promise(resolve => {
    const browser = spawn(command, args, { stdio: 'ignore', windowsHide: true });
    browser.once('error', () => { console.log(`Apri il browser su ${url}`); resolve(); });
    browser.once('exit', code => { if (code !== 0) console.log(`Apri il browser su ${url}`); resolve(); });
  });
}

let ready = false;
for (let attempt = 0; attempt < 120 && !exited && !stopped; attempt++) {
  try {
    const response = await fetch(`${url}/api/auth/csrf`, { signal: AbortSignal.timeout(1000) });
    if (response.ok) { ready = true; break; }
  } catch { /* Avvio del server ancora in corso. */ }
  await delay(500);
}
if (ready && !exited && !stopped) {
  console.log(`Musina pronta: ${url}. Arresta questo task per fermare il server; il database viene conservato.`);
  if (process.env.MUSINA_OPEN_BROWSER !== 'false') await openBrowser();
} else if (!exited && !stopped) {
  console.error('Musina non pronta entro il tempo previsto: server arrestato.');
  app.kill();
}
process.exitCode = await completion;
