import { spawn } from 'node:child_process';
import { setTimeout as delay } from 'node:timers/promises';

function run(args, timeout = 10000) {
  return new Promise(resolve => {
    const child = spawn('docker', args, { stdio: 'ignore', windowsHide: true });
    const timer = setTimeout(() => { child.kill(); resolve(false); }, timeout);
    child.once('error', () => { clearTimeout(timer); resolve(false); });
    child.once('exit', code => { clearTimeout(timer); resolve(code === 0); });
  });
}

if (await run(['info', '--format', '{{.ServerVersion}}'])) {
  console.log('Docker disponibile.');
} else if (process.platform !== 'win32') {
  console.error('Avviare Docker Engine e ripetere il task start.');
  process.exitCode = 1;
} else {
  console.log('Docker non disponibile: avvio Docker Desktop e attendo il motore (massimo 120 secondi).');
  // Il comando può attendere il motore: la sua durata è limitata.
  await run(['desktop', 'start'], 60000);
  const deadline = Date.now() + 60000;
  let ready = false;
  while (Date.now() < deadline) {
    if (await run(['info', '--format', '{{.ServerVersion}}'], 5000)) { ready = true; break; }
    console.log('In attesa di Docker Desktop…');
    await delay(3000);
  }
  if (!ready) {
    console.error('Docker non disponibile. Controllare Docker Desktop (engine Linux), poi ripetere start.');
    process.exitCode = 1;
  } else console.log('Docker pronto.');
}
