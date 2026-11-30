import TextField from '@mui/material/TextField';
import Alert from '@mui/material/Alert';
import Paper from '@mui/material/Paper';
import { lazy, Suspense, useEffect, useRef, useState, type FormEvent } from 'react';
import { ApiError, connection, login, logout, type Connection } from './api';
import { UiPreferencesProvider } from './uiPreferences';
import { Icon } from './Icon';
import { UiButton } from './UiButton';
import { Brand } from './Brand';

const Directory = lazy(() => import('./Directory').then((module) => ({ default: module.Directory })));

type State =
  { kind: 'loading' } | { kind: 'login'; error?: string } | { kind: 'connected'; data: Connection } | { kind: 'error' };

export function App() {
  const [state, setState] = useState<State>({ kind: 'loading' });
  const [busy, setBusy] = useState(false);
  const [menuOpen, setMenuOpen] = useState(false);
  const menuButton = useRef<HTMLButtonElement>(null);

  function closeMenu() {
    setMenuOpen(false);
    menuButton.current?.focus();
  }

  useEffect(() => {
    const desktop = window.matchMedia?.('(min-width: 761px)');
    if (!desktop) return;
    const reset = () => {
      if (desktop.matches) setMenuOpen(false);
    };
    desktop.addEventListener('change', reset);
    return () => desktop.removeEventListener('change', reset);
  }, []);

  useEffect(() => {
    if (!menuOpen) return;
    const overflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    return () => {
      document.body.style.overflow = overflow;
    };
  }, [menuOpen]);

  async function verify() {
    setMenuOpen(false);
    setState({ kind: 'loading' });
    try {
      setState({ kind: 'connected', data: await connection() });
    } catch (error) {
      setState(error instanceof ApiError && error.status === 401 ? { kind: 'login' } : { kind: 'error' });
    }
  }
  useEffect(() => {
    void verify();
  }, []);

  async function signIn(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const values = new FormData(form);
    setBusy(true);
    try {
      await login(String(values.get('username') ?? ''), String(values.get('password') ?? ''));
      form.reset();
      await verify();
    } catch (error) {
      setState({
        kind: 'login',
        error: error instanceof ApiError ? error.message : 'Backend non raggiungibile. Riprova.',
      });
    } finally {
      setBusy(false);
    }
  }

  async function signOut() {
    setBusy(true);
    try {
      await logout();
      setState({ kind: 'login' });
    } catch {
      setState({ kind: 'error' });
    } finally {
      setBusy(false);
    }
  }

  if (state.kind === 'connected')
    return (
      <div className="app-shell">
        <a className="skip-link" href="#workspace">
          Vai all’area di lavoro
        </a>
        <header className="app-header">
          <div className="header-start">
            <UiButton
              ref={menuButton}
              type="button"
              className="icon-button menu-toggle"
              aria-label="Apri menu"
              aria-expanded={menuOpen}
              aria-controls="main-navigation"
              onClick={() => setMenuOpen(!menuOpen)}
            >
              <Icon name="menu" />
            </UiButton>
            <Brand caption />
          </div>
          <div className="family-context">
            <span className="family-name">{state.data.familyName}</span>
            <span className="session-status" role="status" title="Collegamento al backend verificato">
              <span className="status-dot" aria-hidden="true" />
              <span className="connection-copy">Collegamento al backend verificato</span>
            </span>
          </div>
          <div className="header-user" aria-label="Utente connesso">
            <span className="user-avatar" aria-hidden="true">
              {state.data.username.slice(0, 1).toLocaleUpperCase('it')}
            </span>
            <div className="user-details">
              <strong className="username" title={state.data.username}>
                {state.data.username}
              </strong>
              <span className="user-role">{state.data.role === 'ADMIN' ? 'Amministratore' : 'Membro'}</span>
            </div>
            <UiButton
              type="button"
              className="icon-button connection-button"
              aria-label="Verifica collegamento"
              title="Verifica collegamento"
              onClick={() => void verify()}
            >
              <Icon name="refresh" />
            </UiButton>
            <UiButton type="button" className="logout-button" onClick={() => void signOut()} disabled={busy}>
              <Icon name="logout" />
              <span className="logout-label">Esci</span>
            </UiButton>
          </div>
        </header>
        <UiPreferencesProvider
          key={JSON.stringify([state.data.familyId, state.data.username])}
          familyId={state.data.familyId}
          username={state.data.username}
        >
          <Suspense
            fallback={
              <main id="workspace" className="work-area" aria-busy="true">
                <p role="status">Caricamento dello spazio di famiglia...</p>
              </main>
            }
          >
            <Directory onSessionExpired={() => void verify()} menuOpen={menuOpen} onCloseMenu={closeMenu} />
          </Suspense>
        </UiPreferencesProvider>
      </div>
    );

  return (
    <main className="shell auth-shell">
      <header>
        <Brand />
      </header>
      <Paper component="section" variant="outlined" className="card" aria-labelledby="page-title">
        <p className="eyebrow">Il tuo spazio condiviso per i conti di casa.</p>
        {state.kind === 'loading' && (
          <p role="status" className="notice">
            Verifica del collegamento in corso…
          </p>
        )}
        {state.kind === 'error' && (
          <div className="notice error" role="alert">
            <h2>Backend non raggiungibile</h2>
            <p>Controlla che Musina sia avviata e riprova.</p>
            <UiButton type="button" onClick={() => void verify()}>
              Riprova il collegamento
            </UiButton>
          </div>
        )}
        {state.kind === 'login' && (
          <form onSubmit={(event) => void signIn(event)}>
            <h2>Accedi alla tua famiglia</h2>
            <TextField
              fullWidth
              id="username"
              label="Nome utente"
              name="username"
              autoComplete="username"
              autoFocus
              slotProps={{ htmlInput: { required: true, maxLength: 80 } }}
            />
            <TextField
              fullWidth
              id="password"
              label="Password"
              name="password"
              type="password"
              autoComplete="current-password"
              slotProps={{ htmlInput: { required: true, maxLength: 128 } }}
            />
            {state.error && <Alert severity="error">{state.error}</Alert>}
            <UiButton disabled={busy} type="submit">
              {busy ? 'Accesso in corso…' : 'Accedi'}
            </UiButton>
            <p className="hint">L’accesso è riservato ai membri della famiglia.</p>
          </form>
        )}
      </Paper>
      <footer>Musina · Il tuo spazio locale, condiviso in famiglia.</footer>
    </main>
  );
}
