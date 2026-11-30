import Chip from '@mui/material/Chip';
import { UiSelect, UiCheck } from './UiFields';
import TextField from '@mui/material/TextField';
import LinearProgress from '@mui/material/LinearProgress';
import Stepper from '@mui/material/Stepper';
import Step from '@mui/material/Step';
import StepLabel from '@mui/material/StepLabel';
import Table from '@mui/material/Table';
import TableHead from '@mui/material/TableHead';
import TableBody from '@mui/material/TableBody';
import TableRow from '@mui/material/TableRow';
import TableCell from '@mui/material/TableCell';
import { useUiPreferences, type MovementFilters } from './uiPreferences';
import { lazy, Suspense, useEffect, useRef, useState, type FormEvent } from 'react';
import * as api from './api';
import Paper from '@mui/material/Paper';
import Alert from '@mui/material/Alert';
import { UiButton } from './UiButton';
import { ImportCategorization } from './ImportCategorization';
const ImportValidationChart = lazy(() => import('./ImportValidationChart'));

const dates: Record<api.DateKind, string> = { BOOKING: 'Contabile', VALUE: 'Valuta', OPERATION: 'Operazione' };
const day = (value: string | null) => (value ? value.split('-').reverse().join('/') : 'Non disponibile');

export function ImportsWorkspace({
  section,
  initialAccount,
  initialImport,
  onSessionExpired,
  onShowMovements,
}: {
  section: 'imports' | 'movements';
  initialAccount?: string;
  initialImport?: string;
  onSessionExpired: () => void;
  onShowMovements: (account: string, batch?: string) => void;
}) {
  const [accounts, setAccounts] = useState<api.Account[]>([]);
  const [importers, setImporters] = useState<api.Importer[]>([]);
  const [batches, setBatches] = useState<api.ImportBatch[]>([]);
  const savedAccount = useUiPreferences((s) => s.accountId);
  const saveAccount = useUiPreferences((s) => s.setAccount);
  const savedFilters = useUiPreferences((s) => s.filters);
  const saveFilters = useUiPreferences((s) => s.setFilters);
  const [account, setAccount] = useState('');
  const [importer, setImporter] = useState('');
  const [file, setFile] = useState<File | null>(null);
  const fileInput = useRef<HTMLInputElement>(null);
  const [batch, setBatch] = useState<api.ImportBatch | null>(null);
  const [confirmedAccount, setConfirmedAccount] = useState(false);
  const [deleteChecked, setDeleteChecked] = useState(false);
  const [rowPage, setRowPage] = useState(0);
  const [page, setPage] = useState(0);
  const [kind, setKind] = useState<api.DateKind>('BOOKING');
  const [from, setFrom] = useState(''),
    [to, setTo] = useState('');
  const [importFilter, setImportFilter] = useState(initialImport ?? '');
  const [movements, setMovements] = useState<api.MovementPage | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(true);
  const [refresh, setRefresh] = useState(0);
  const [categoriesReady, setCategoriesReady] = useState(false);

  function fail(error: unknown) {
    if (error instanceof api.ApiError && error.status === 401) onSessionExpired();
    else
      setError(
        error instanceof api.ApiError ? error.message : 'Operazione non riuscita. Controlla il collegamento e riprova.',
      );
  }
  useEffect(() => {
    let current = true;
    void Promise.all([api.listAccounts(), api.listImporters(), api.listImports()])
      .then(([a, i, b]) => {
        if (!current) return;
        setAccounts(a);
        setImporters(i);
        setBatches(b);
        const preferred = initialAccount ?? savedAccount;
        const selected = a.some((x) => x.id === preferred) ? preferred : (a[0]?.id ?? '');
        const firstImporter =
          i.find((x) => x.id === b.find((x) => x.accountId === selected && x.status === 'CONFIRMED')?.importerId) ??
          i[0];
        setAccount(selected);
        saveAccount(selected);
        setImporter(firstImporter?.id ?? '');
        restoreFilters(selected, firstImporter?.dateKinds[0] ?? 'BOOKING');
      })
      .catch((error) => {
        if (current) fail(error);
      })
      .finally(() => {
        if (current) setLoading(false);
      });
    return () => {
      current = false;
    };
  }, []);

  useEffect(() => {
    if (section !== 'movements' || !account || loading) return;
    let current = true;
    setMovements(null);
    setError('');
    const query = new URLSearchParams({ page: String(page), size: '50', dateKind: kind });
    if (from) query.set('from', from);
    if (to) query.set('to', to);
    if (importFilter) query.set('importId', importFilter);
    void api
      .listMovements(account, query)
      .then((value) => {
        if (current) setMovements(value);
      })
      .catch((error) => {
        if (current) fail(error);
      });
    return () => {
      current = false;
    };
  }, [section, account, loading, page, kind, from, to, importFilter, refresh]);

  function restoreFilters(id: string, defaultKind: api.DateKind) {
    const filters = savedFilters[id];
    setKind(filters?.kind ?? defaultKind);
    setFrom(filters?.from ?? '');
    setTo(filters?.to ?? '');
  }
  function updateFilters(change: Partial<MovementFilters>) {
    const next = { kind, from, to, ...change };
    setKind(next.kind);
    setFrom(next.from);
    setTo(next.to);
    setPage(0);
    saveFilters(account, next);
  }
  function chooseAccount(id: string) {
    setCategoriesReady(false);
    saveAccount(id);
    setFile(null);
    setConfirmedAccount(false);
    setDeleteChecked(false);
    setAccount(id);
    setBatch(null);
    setImportFilter('');
    setPage(0);
    setError('');
    const previous = batches.find((b) => b.accountId === id && b.status === 'CONFIRMED');
    const descriptor = importers.find((i) => i.id === previous?.importerId) ?? importers[0];
    setImporter(descriptor?.id ?? '');
    restoreFilters(id, descriptor?.dateKinds[0] ?? 'BOOKING');
  }
  async function action(work: () => Promise<void>) {
    setBusy(true);
    setError('');
    try {
      await work();
    } catch (error) {
      fail(error);
    } finally {
      setBusy(false);
    }
  }
  async function upload(event: FormEvent) {
    event.preventDefault();
    if (!file || !account || !importer) return;
    if (file.size > 5 * 1024 * 1024) {
      setError('File oltre il limite di 5 MiB.');
      return;
    }
    setCategoriesReady(false);
    await action(async () => {
      setBatch(await api.uploadImport(account, importer, file));
      setConfirmedAccount(false);
      setDeleteChecked(false);
      setRowPage(0);
      setBatches(await api.listImports());
    });
  }
  async function inspect(id: string) {
    await action(async () => {
      setBatch(await api.getImport(id));
      setConfirmedAccount(false);
      setDeleteChecked(false);
      setRowPage(0);
    });
  }
  if (loading) return <p role="status">Caricamento importazioni…</p>;
  return (
    <Paper
      component="section"
      variant="outlined"
      className="directory import-workspace"
      aria-label={section === 'imports' ? 'Gestione importazioni' : 'Elenco movimenti'}
    >
      {error && <Alert severity="error">{error}</Alert>}
      {busy && (
        <div role="status">
          <p>Operazione in corso...</p>
          <LinearProgress />
        </div>
      )}
      {!accounts.length ? (
        <p>Crea un conto con i suoi titolari prima di importare un estratto.</p>
      ) : (
        <>
          <UiSelect
            id="import-account"
            label="Conto"
            disabled={busy}
            value={account}
            onChange={(e) => chooseAccount(e.target.value)}
          >
            {accounts.map((a) => (
              <option key={a.id} value={a.id}>
                {a.name}
                {a.archived ? ' · Archiviato' : ''}
              </option>
            ))}
          </UiSelect>
          {section === 'imports' ? (
            <>
              <Stepper
                activeStep={!batch ? 0 : batch.status === 'CONFIRMED' ? 2 : 1}
                alternativeLabel
                className="import-steps"
              >
                {['Carica estratto', 'Controlla anteprima', 'Conferma movimenti'].map((label) => (
                  <Step key={label}>
                    <StepLabel>{label}</StepLabel>
                  </Step>
                ))}
              </Stepper>
              <form onSubmit={(event) => void upload(event)} aria-label="Carica estratto">
                <fieldset disabled={busy || !!accounts.find((a) => a.id === account)?.archived}>
                  <legend>Importa estratto MPS</legend>
                  <UiSelect
                    id="import-format"
                    label="Tracciato del file"
                    value={importer}
                    onChange={(e) => setImporter(e.target.value)}
                    required
                  >
                    {importers.map((i) => (
                      <option key={i.id} value={i.id}>
                        {i.name} · v{i.version}
                      </option>
                    ))}
                  </UiSelect>
                  <label htmlFor="import-file">File estratto</label>
                  <input
                    ref={fileInput}
                    className="visually-hidden"
                    tabIndex={-1}
                    key={account}
                    id="import-file"
                    type="file"
                    aria-describedby="import-file-help"
                    accept=".xlsx,.qif"
                    required
                    onChange={(e) => {
                      setFile(e.target.files?.[0] ?? null);
                      setBatch(null);
                      setConfirmedAccount(false);
                    }}
                  />
                  <div className="file-picker">
                    <UiButton type="button" className="secondary" onClick={() => fileInput.current?.click()}>
                      Scegli file
                    </UiButton>
                    <span aria-live="polite">{file?.name ?? 'Nessun file selezionato'}</span>
                  </div>
                  <p id="import-file-help" className="hint">
                    Massimo 5 MiB e 5000 righe. Il conto va scelto esplicitamente: il nome del file non ne prova
                    l’appartenenza.
                  </p>
                  <UiButton type="submit" disabled={busy || !file}>
                    {busy ? 'Analisi in corso…' : 'Analizza file'}
                  </UiButton>
                </fieldset>
              </form>
              {accounts.find((a) => a.id === account)?.archived && (
                <p>Il conto è archiviato: puoi consultare le importazioni esistenti.</p>
              )}
              <h2>Importazioni del conto</h2>
              <ul className="entity-list">
                {batches
                  .filter((b) => b.accountId === account)
                  .map((b) => (
                    <li key={b.id}>
                      <div>
                        <strong>{importers.find((i) => i.id === b.importerId)?.name ?? b.importerId}</strong>
                        <p className="hint">
                          <Chip
                            component="span"
                            size="small"
                            variant="outlined"
                            color={b.status === 'CONFIRMED' ? 'success' : 'default'}
                            label={b.status === 'CONFIRMED' ? 'Confermata' : 'Anteprima'}
                          />{' '}
                          · {b.validRows} valide · {b.errorRows} errori
                        </p>
                      </div>
                      <UiButton type="button" className="secondary" disabled={busy} onClick={() => void inspect(b.id)}>
                        Apri importazione
                      </UiButton>
                    </li>
                  ))}
              </ul>
              {!batches.some((b) => b.accountId === account) && <p>Nessuna importazione per questo conto.</p>}
              {batch && (
                <section aria-label="Anteprima importazione" className="import-preview">
                  <h2>{batch.status === 'CONFIRMED' ? 'Importazione confermata' : 'Anteprima importazione'}</h2>
                  <p>
                    {batch.validRows} righe valide · {batch.infoRows} informative · {batch.errorRows} con errori
                  </p>
                  <Suspense fallback={<p>Caricamento riepilogo righe…</p>}>
                    <ImportValidationChart valid={batch.validRows} info={batch.infoRows} errors={batch.errorRows} />
                  </Suspense>
                  <p className="hint">
                    Destinazione: {accounts.find((a) => a.id === batch.accountId)?.name}. Copertura e riconciliazione
                    non verificate.
                  </p>
                  {batch.errorRows > 0 && (
                    <Alert severity="error">
                      L’intero batch è bloccato. Correggi il file e caricalo nuovamente: nessuna riga valida viene
                      importata da sola.
                    </Alert>
                  )}
                  <div className="table-scroll" tabIndex={0} role="region" aria-label="Righe del file">
                    <Table>
                      <TableHead>
                        <TableRow>
                          <TableCell>Riga</TableCell>
                          <TableCell>Contabile</TableCell>
                          <TableCell>Valuta</TableCell>
                          <TableCell>Operazione</TableCell>
                          <TableCell>Descrizione / esito</TableCell>
                          <TableCell>Importo EUR</TableCell>
                        </TableRow>
                      </TableHead>
                      <TableBody>
                        {batch.rows.slice(rowPage * 50, (rowPage + 1) * 50).map((row) => (
                          <TableRow key={row.position}>
                            <TableCell>{row.location}</TableCell>
                            <TableCell>{day(row.bookingDate)}</TableCell>
                            <TableCell>{day(row.valueDate)}</TableCell>
                            <TableCell>{day(row.operationDate)}</TableCell>
                            <TableCell>
                              {row.description || row.message}
                              <span className="row-state">
                                {row.status === 'VALID' ? 'Valida' : row.status === 'INFO' ? 'Informativa' : 'Errore'}
                              </span>
                            </TableCell>
                            <TableCell className="money">{row.amount ?? '—'}</TableCell>
                          </TableRow>
                        ))}
                      </TableBody>
                    </Table>
                  </div>
                  <div className="actions">
                    <UiButton
                      type="button"
                      className="secondary"
                      disabled={rowPage === 0}
                      onClick={() => setRowPage(rowPage - 1)}
                    >
                      Righe precedenti
                    </UiButton>
                    <span>Pagina {rowPage + 1}</span>
                    <UiButton
                      type="button"
                      className="secondary"
                      disabled={(rowPage + 1) * 50 >= batch.rows.length}
                      onClick={() => setRowPage(rowPage + 1)}
                    >
                      Righe successive
                    </UiButton>
                  </div>
                  <a href={`/api/imports/${batch.id}/original`} download>
                    Scarica originale
                  </a>
                  {batch.status === 'PREVIEW' ? (
                    <>
                      <UiCheck checked={confirmedAccount} onChange={(e) => setConfirmedAccount(e.target.checked)}>
                        Confermo che l’estratto appartiene al conto selezionato
                      </UiCheck>
                      <ImportCategorization
                        key={batch.id}
                        batch={batch}
                        onReady={setCategoriesReady}
                        onSessionExpired={onSessionExpired}
                      />
                      <UiButton
                        type="button"
                        disabled={
                          busy || !confirmedAccount || !categoriesReady || batch.errorRows > 0 || batch.validRows === 0
                        }
                        onClick={() =>
                          void action(async () => {
                            setBatch(await api.confirmImport(batch.id, batch.version));
                            setBatches(await api.listImports());
                          })
                        }
                      >
                        Conferma importazione
                      </UiButton>
                    </>
                  ) : (
                    <UiButton type="button" onClick={() => onShowMovements(batch.accountId, batch.id)}>
                      Vedi movimenti importati
                    </UiButton>
                  )}
                  <details className="delete-import">
                    <summary>Elimina importazione</summary>
                    <p>
                      Verranno rimossi originale, righe sorgenti e i movimenti non sostenuti da altre importazioni.
                      L’operazione non è un’archiviazione.
                    </p>
                    <UiCheck checked={deleteChecked} onChange={(e) => setDeleteChecked(e.target.checked)}>
                      Confermo l’eliminazione completa
                    </UiCheck>
                    <UiButton
                      type="button"
                      disabled={busy || !deleteChecked}
                      onClick={() =>
                        void action(async () => {
                          await api.deleteImport(batch.id);
                          setBatch(null);
                          setBatches(await api.listImports());
                        })
                      }
                    >
                      Elimina definitivamente
                    </UiButton>
                  </details>
                </section>
              )}
            </>
          ) : (
            <>
              <div className="movement-filters">
                <UiSelect
                  id="movement-date-kind"
                  label="Data di riferimento"
                  value={kind}
                  onChange={(e) => updateFilters({ kind: e.target.value as api.DateKind })}
                >
                  {Object.entries(dates).map(([key, label]) => (
                    <option key={key} value={key}>
                      {label}
                    </option>
                  ))}
                </UiSelect>
                <TextField
                  label="Dal"
                  type="date"
                  value={from}
                  slotProps={{ inputLabel: { shrink: true } }}
                  onChange={(e) => updateFilters({ from: e.target.value })}
                />
                <TextField
                  label="Al"
                  type="date"
                  value={to}
                  slotProps={{ inputLabel: { shrink: true } }}
                  onChange={(e) => updateFilters({ to: e.target.value })}
                />
              </div>
              {importFilter && (
                <UiButton
                  type="button"
                  className="secondary"
                  onClick={() => {
                    setImportFilter('');
                    setPage(0);
                  }}
                >
                  Mostra tutte le importazioni del conto
                </UiButton>
              )}
              <UiButton type="button" className="secondary" onClick={() => setRefresh(refresh + 1)}>
                Aggiorna movimenti
              </UiButton>
              {!movements && !error && <p>Caricamento movimenti…</p>}
              {movements && (
                <>
                  <p>{movements.total} movimenti</p>
                  {movements.missingDate > 0 && (
                    <p className="notice">
                      {movements.missingDate} movimenti senza data {dates[kind].toLowerCase()} non rappresentabili con
                      questa scelta. Nessuna data sostituita automaticamente.
                    </p>
                  )}
                  <div className="table-scroll" tabIndex={0} role="region" aria-label="Movimenti confermati">
                    <Table>
                      <TableHead>
                        <TableRow>
                          <TableCell>Contabile</TableCell>
                          <TableCell>Valuta</TableCell>
                          <TableCell>Operazione</TableCell>
                          <TableCell>Descrizione</TableCell>
                          <TableCell>Importo</TableCell>
                          <TableCell>Classificazione</TableCell>
                        </TableRow>
                      </TableHead>
                      <TableBody>
                        {movements.items.map((m) => (
                          <TableRow key={m.id}>
                            <TableCell>{day(m.bookingDate)}</TableCell>
                            <TableCell>{day(m.valueDate)}</TableCell>
                            <TableCell>{day(m.operationDate)}</TableCell>
                            <TableCell>{m.description}</TableCell>
                            <TableCell className="money">
                              {m.amount} {m.currency}
                            </TableCell>
                            <TableCell>{m.classification}</TableCell>
                          </TableRow>
                        ))}
                      </TableBody>
                    </Table>
                  </div>
                  {!movements.items.length && <p>Nessun movimento con i filtri selezionati.</p>}
                  <div className="actions">
                    <UiButton
                      type="button"
                      className="secondary"
                      disabled={page === 0}
                      onClick={() => setPage(page - 1)}
                    >
                      Precedenti
                    </UiButton>
                    <span>Pagina {page + 1}</span>
                    <UiButton
                      type="button"
                      className="secondary"
                      disabled={(page + 1) * 50 >= movements.total}
                      onClick={() => setPage(page + 1)}
                    >
                      Successivi
                    </UiButton>
                  </div>
                </>
              )}
            </>
          )}
        </>
      )}
    </Paper>
  );
}
