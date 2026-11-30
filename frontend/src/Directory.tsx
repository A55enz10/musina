import { MonthlySummary } from './MonthlySummary';
import { AccountOverview } from './AccountOverview';
import Button from '@mui/material/Button';
import { UiSelect, UiCheck } from './UiFields';
import Alert from '@mui/material/Alert';
import { useUiPreferences, type Section } from './uiPreferences';
import { useEffect, useRef, useState, type FormEvent, type KeyboardEvent } from 'react';
import * as api from './api';
import { Icon } from './Icon';
import { ImportsWorkspace } from './ImportsWorkspace';
import { ReportsWorkspace } from './ReportsWorkspace';
import { UiButton } from './UiButton';
import TextField from '@mui/material/TextField';
import Paper from '@mui/material/Paper';
import Dialog from '@mui/material/Dialog';
import DialogTitle from '@mui/material/DialogTitle';
import DialogContent from '@mui/material/DialogContent';
import DialogContentText from '@mui/material/DialogContentText';
import DialogActions from '@mui/material/DialogActions';

type Tab = Section;
type EntityTab = 'accounts' | 'persons' | 'groups';
type DirectoryItem = api.Person | api.Account | api.Group;
type Draft = {
  id?: string;
  name: string;
  archived: boolean;
  ownershipType: 'PERSONAL' | 'JOINT';
  ownerIds: string[];
  personIds: string[];
  accountIds: string[];
};
const blank = (): Draft => ({
  name: '',
  archived: false,
  ownershipType: 'PERSONAL',
  ownerIds: [],
  personIds: [],
  accountIds: [],
});
const labels: Record<Tab, string> = {
  accounts: 'Conti',
  persons: 'Persone',
  groups: 'Gruppi',
  imports: 'Importazioni',
  movements: 'Movimenti',
  reports: 'Report',
};
const singular: Record<Tab, string> = {
  accounts: 'conto',
  persons: 'persona',
  groups: 'gruppo',
  imports: 'importazione',
  movements: 'movimento',
  reports: 'report',
};
const marker = (item: { archived: boolean }) => (item.archived ? ' · Archiviato' : '');
const isAccount = (item: api.Person | api.Account | api.Group): item is api.Account => 'ownershipType' in item;
const isGroup = (item: api.Person | api.Account | api.Group): item is api.Group => 'effectiveAccounts' in item;
const descriptions: Record<Tab, string> = {
  accounts: 'I conti della famiglia, con i loro titolari. Tutto in un unico spazio condiviso.',
  persons:
    'Le persone della famiglia e i titolari dei conti. Ogni persona è distinta dal suo eventuale accesso a Musina.',
  groups:
    'Riunisci persone e conti per scegliere il tuo perimetro. I conti personali delle persone incluse si aggiornano automaticamente.',
  imports: 'Carica gli estratti MPS, controlla l’anteprima e conferma l’intero file prima di creare movimenti.',
  movements: 'Consulta i movimenti confermati, scegliendo conto, periodo e data di riferimento.',
  reports:
    'Entrate, uscite e differenza di un conto o di un gruppo, con consumi per categoria e andamento mensile. I trasferimenti restano a parte.',
};

export function Directory({
  onSessionExpired,
  menuOpen = false,
  onCloseMenu,
}: {
  onSessionExpired: () => void;
  menuOpen?: boolean;
  onCloseMenu?: () => void;
}) {
  const tab = useUiPreferences((s) => s.section);
  const setTab = useUiPreferences((s) => s.setSection);
  const forgetAccount = useUiPreferences((s) => s.forgetAccount);
  const [expanded, setExpanded] = useState<Record<EntityTab, boolean>>({
    accounts: false,
    persons: false,
    groups: false,
  });
  const [pendingDelete, setPendingDelete] = useState<{ type: EntityTab; item: DirectoryItem } | null>(null);
  const [deleteError, setDeleteError] = useState('');
  const [persons, setPersons] = useState<api.Person[]>([]);
  const [accounts, setAccounts] = useState<api.Account[]>([]);
  const [groups, setGroups] = useState<api.Group[]>([]);
  const [selected, setSelected] = useState<{ type: 'accounts' | 'groups'; id: string; name: string } | null>(null);
  const [draft, setDraft] = useState<Draft | null>(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [preview, setPreview] = useState<api.Account[] | null>(null);
  const [previewError, setPreviewError] = useState('');
  const [importAccount, setImportAccount] = useState<string>();
  const [movementImport, setMovementImport] = useState<string>();
  const navigation = useRef<HTMLElement>(null);
  const heading = useRef<HTMLHeadingElement>(null);
  const cancelDelete = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    // Dopo un errore il pulsante prima disabilitato può aver perso il focus.
    if (pendingDelete && !busy) cancelDelete.current?.focus();
  }, [pendingDelete, busy]);

  useEffect(() => {
    if (menuOpen) navigation.current?.querySelector<HTMLButtonElement>('button')?.focus();
  }, [menuOpen]);

  function menuKeys(event: KeyboardEvent<HTMLElement>) {
    if (!menuOpen || pendingDelete) return;
    if (event.key === 'Escape') {
      event.preventDefault();
      onCloseMenu?.();
    }
    if (event.key === 'Tab') {
      const buttons = navigation.current?.querySelectorAll<HTMLButtonElement>('button:not(:disabled)');
      if (!buttons?.length) return;
      const first = buttons[0],
        last = buttons[buttons.length - 1];
      if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first.focus();
      }
    }
  }

  function selectSection(key: Tab) {
    setSelected(null);
    setTab(key);
    setDraft(null);
    setError('');
    setImportAccount(undefined);
    setMovementImport(undefined);
    onCloseMenu?.();
    requestAnimationFrame(() => heading.current?.focus({ preventScroll: true }));
  }

  function openDirectory(key: EntityTab) {
    setExpanded((value) => ({ ...value, [key]: !value[key] }));
    setSelected(null);
    setTab(key);
    setDraft(null);
    setError('');
    setImportAccount(undefined);
    setMovementImport(undefined);
  }
  function selectItem(type: EntityTab, item: DirectoryItem) {
    selectSection(type);
    if (type === 'persons') {
      edit(item);
      requestAnimationFrame(() => document.getElementById('entity-name')?.focus());
    } else setSelected({ type, id: item.id, name: item.name });
  }
  function addItem(type: EntityTab) {
    selectSection(type);
    setDraft(blank());
    requestAnimationFrame(() => document.getElementById('entity-name')?.focus());
  }
  function askDelete(type: EntityTab, item: DirectoryItem) {
    setDeleteError('');
    setPendingDelete({ type, item });
  }
  async function confirmDelete() {
    if (!pendingDelete || busy) return;
    const { type, item } = pendingDelete;
    setBusy(true);
    setDeleteError('');
    try {
      await api.deleteDirectoryItem(type, item.id);
      // Anche i riepiloghi dei gruppi vanno ricaricati dopo il cambio di perimetro.
      setSelected(null);
      setDraft(null);
      setImportAccount(undefined);
      setMovementImport(undefined);
      if (type === 'accounts') forgetAccount(item.id);
      setTab(type);
      setPendingDelete(null);
      await load();
      requestAnimationFrame(() =>
        navigation.current?.querySelector<HTMLButtonElement>(`[data-section="${type}"]`)?.focus(),
      );
    } catch (error) {
      if (error instanceof api.ApiError && error.status === 401) onSessionExpired();
      else setDeleteError(error instanceof api.ApiError ? error.message : 'Cancellazione non riuscita. Riprova.');
    } finally {
      setBusy(false);
    }
  }

  useEffect(() => {
    if (draft) document.getElementById('entity-name')?.focus();
  }, [draft?.id, !!draft]);

  function fail(error: unknown) {
    if (error instanceof api.ApiError && error.status === 401) {
      onSessionExpired();
      return;
    }
    setError(error instanceof api.ApiError ? error.message : 'Anagrafiche non raggiungibili. Riprova.');
  }
  async function load() {
    setLoading(true);
    setError('');
    try {
      const [p, a, g] = await Promise.all([api.listPersons(), api.listAccounts(), api.listGroups()]);
      setPersons(p);
      setAccounts(a);
      setGroups(g);
    } catch (error) {
      fail(error);
    } finally {
      setLoading(false);
    }
  }
  useEffect(() => {
    void load();
  }, []);
  const peopleSelection = draft?.personIds;
  const accountSelection = draft?.accountIds;
  useEffect(() => {
    setPreview(null);
    setPreviewError('');
    if (tab !== 'groups' || !peopleSelection || !accountSelection) return;
    let current = true;
    void api
      .previewGroup(peopleSelection, accountSelection)
      .then((result) => {
        if (current) setPreview(result);
      })
      .catch((error) => {
        if (!current) return;
        if (error instanceof api.ApiError && error.status === 401) onSessionExpired();
        else setPreviewError('Anteprima non disponibile. Riprova modificando la selezione o riaprendo il gruppo.');
      });
    return () => {
      current = false;
    };
  }, [tab, peopleSelection, accountSelection]);

  function edit(item: api.Person | api.Account | api.Group) {
    setError('');
    setDraft({ ...blank(), ...item });
  }
  function toggle(field: 'ownerIds' | 'personIds' | 'accountIds', id: string) {
    setDraft(
      (value) =>
        value && {
          ...value,
          [field]: value[field].includes(id) ? value[field].filter((x) => x !== id) : [...value[field], id],
        },
    );
  }
  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!draft) return;
    if (
      tab === 'accounts' &&
      (draft.ownershipType === 'PERSONAL' ? draft.ownerIds.length !== 1 : draft.ownerIds.length < 2)
    ) {
      setError('Personale: scegli un titolare. Cointestato: scegli almeno due titolari.');
      return;
    }
    setBusy(true);
    setError('');
    try {
      const common = { name: draft.name.trim(), archived: draft.archived };
      if (tab === 'persons') await api.savePerson(draft.id, common);
      if (tab === 'accounts')
        await api.saveAccount(draft.id, { ...common, ownershipType: draft.ownershipType, ownerIds: draft.ownerIds });
      if (tab === 'groups')
        await api.saveGroup(draft.id, { ...common, personIds: draft.personIds, accountIds: draft.accountIds });
      setDraft(null);
      await load();
    } catch (error) {
      fail(error);
    } finally {
      setBusy(false);
    }
  }
  const items = tab === 'persons' ? persons : tab === 'accounts' ? accounts : groups;
  return (
    <div className="workspace-layout">
      {menuOpen && (
        <UiButton
          type="button"
          className="sidebar-backdrop"
          aria-label="Chiudi menu"
          tabIndex={-1}
          onClick={onCloseMenu}
        />
      )}
      <aside
        ref={navigation}
        className="sidebar"
        data-open={menuOpen}
        role={menuOpen ? 'dialog' : undefined}
        aria-modal={menuOpen || undefined}
        aria-label="Menu principale"
        onKeyDown={menuKeys}
      >
        <div className="sidebar-heading">
          <span className="eyebrow">Menu</span>
          <UiButton type="button" className="icon-button menu-toggle" aria-label="Chiudi menu" onClick={onCloseMenu}>
            <Icon name="close" />
          </UiButton>
        </div>
        <nav id="main-navigation" className="section-navigation" aria-label="Anagrafiche">
          {(Object.keys(labels) as Tab[]).map((key) => {
            if (key === 'imports' || key === 'movements' || key === 'reports')
              return (
                <UiButton
                  type="button"
                  className="navigation-section"
                  key={key}
                  disabled={busy}
                  aria-current={tab === key ? 'page' : undefined}
                  onClick={() => selectSection(key)}
                >
                  <Icon name={key} />
                  <span>{labels[key]}</span>
                </UiButton>
              );
            const children = key === 'accounts' ? accounts : key === 'persons' ? persons : groups;
            return (
              <div className="navigation-group" key={key}>
                <UiButton
                  type="button"
                  className="navigation-section"
                  data-section={key}
                  disabled={busy}
                  aria-current={tab === key ? 'page' : undefined}
                  aria-expanded={expanded[key]}
                  aria-controls={`navigation-${key}`}
                  onClick={() => openDirectory(key)}
                >
                  <Icon name={key} />
                  <span>{labels[key]}</span>
                  <span className="dropdown-chevron" aria-hidden="true">
                    <Icon name="chevronRight" />
                  </span>
                </UiButton>
                {expanded[key] && (
                  <ul className="navigation-items" id={`navigation-${key}`} aria-label={labels[key]}>
                    {loading ? (
                      <li className="navigation-message">Caricamento…</li>
                    ) : (
                      children.map((item) => (
                        <li className="navigation-item" key={item.id}>
                          <UiButton
                            className="navigation-item-name"
                            disabled={busy}
                            title={item.name + marker(item)}
                            aria-label={`Apri ${singular[key]} ${item.name}`}
                            aria-current={
                              tab === key && (key === 'persons' ? draft?.id === item.id : selected?.id === item.id)
                                ? 'true'
                                : undefined
                            }
                            onClick={() => selectItem(key, item)}
                          >
                            <span>
                              {item.name}
                              {marker(item)}
                            </span>
                          </UiButton>
                          <UiButton
                            className="icon-button navigation-delete"
                            disabled={busy}
                            aria-label={`Elimina ${singular[key]} ${item.name}`}
                            title={`Elimina ${singular[key]}`}
                            onClick={() => askDelete(key, item)}
                          >
                            <Icon name="trash" />
                          </UiButton>
                        </li>
                      ))
                    )}
                    {!loading && !children.length && <li className="navigation-message">Nessun elemento</li>}
                    <li>
                      <UiButton className="navigation-add" disabled={busy || loading} onClick={() => addItem(key)}>
                        <Icon name="plus" />
                        <span>Aggiungi nuovo...</span>
                      </UiButton>
                    </li>
                  </ul>
                )}
              </div>
            );
          })}
        </nav>
      </aside>
      <main id="workspace" className="work-area" inert={menuOpen}>
        <div className="work-area-content">
          {tab === 'accounts' ? (
            <h1 className="visually-hidden" ref={heading} tabIndex={-1}>
              Conti
            </h1>
          ) : (
            <div className="section-heading">
              <p className="eyebrow">
                FAMIGLIA /{' '}
                {tab === 'imports' || tab === 'movements' ? 'ESTRATTI' : tab === 'reports' ? 'ANALISI' : 'ANAGRAFICHE'}
              </p>
              <h1 ref={heading} tabIndex={-1}>
                {labels[tab]}
              </h1>
              <p className="section-description">{descriptions[tab]}</p>
            </div>
          )}
          {selected?.type === 'accounts' && tab === 'accounts' && (
            <AccountOverview
              key={selected.id}
              id={selected.id}
              name={selected.name}
              onSessionExpired={onSessionExpired}
            />
          )}
          {selected?.type === 'groups' && tab === 'groups' && (
            <MonthlySummary key={selected.id} {...selected} onSessionExpired={onSessionExpired} />
          )}
          {selected?.type === 'accounts' && tab === 'accounts' ? null : tab === 'reports' ? (
            <ReportsWorkspace onSessionExpired={onSessionExpired} />
          ) : tab === 'imports' || tab === 'movements' ? (
            <ImportsWorkspace
              key={`${tab}-${importAccount ?? ''}`}
              section={tab}
              initialAccount={importAccount}
              initialImport={movementImport}
              onSessionExpired={onSessionExpired}
              onShowMovements={(account, batch) => {
                setImportAccount(account);
                setMovementImport(batch);
                setTab('movements');
              }}
            />
          ) : (
            <Paper component="section" variant="outlined" className="directory" aria-label="Anagrafiche familiari">
              {error && <Alert severity="error">{error}</Alert>}
              {loading ? (
                <p>Caricamento anagrafiche…</p>
              ) : (
                <>
                  <div className="actions">
                    <UiButton
                      type="button"
                      disabled={busy}
                      onClick={() => {
                        setSelected(null);
                        setDraft(blank());
                        setError('');
                      }}
                    >
                      {tab === 'persons' ? 'Nuova persona' : `Nuovo ${singular[tab]}`}
                    </UiButton>
                    <UiButton
                      type="button"
                      className="secondary"
                      disabled={busy}
                      onClick={() => {
                        setSelected(null);
                        setDraft(null);
                        void load();
                      }}
                    >
                      Aggiorna elenco
                    </UiButton>
                  </div>
                  {!items.length && (
                    <div className="empty-state">
                      <span className="empty-icon">
                        <Icon name={tab} />
                      </span>
                      <h2>
                        {tab === 'accounts'
                          ? 'I tuoi conti, da qui.'
                          : tab === 'persons'
                            ? 'Partiamo dalle persone.'
                            : 'Il tuo primo gruppo.'}
                      </h2>
                      <p>Nessun elemento presente.</p>
                      <p className="hint">
                        {tab === 'accounts'
                          ? 'Aggiungi un conto e scegli i suoi titolari per iniziare.'
                          : tab === 'persons'
                            ? 'Aggiungi le persone della famiglia per associarle ai conti.'
                            : 'Includi persone e conti per creare un insieme su misura.'}
                      </p>
                    </div>
                  )}
                  <ul className="entity-list">
                    {items.map((item) => (
                      <li key={item.id}>
                        <div>
                          {isAccount(item) || isGroup(item) ? (
                            <Button
                              variant="text"
                              className="entity-name"
                              aria-label={`Riepilogo ${item.name}`}
                              aria-pressed={selected?.id === item.id}
                              onClick={() => {
                                setDraft(null);
                                setSelected({
                                  type: isAccount(item) ? 'accounts' : 'groups',
                                  id: item.id,
                                  name: item.name,
                                });
                              }}
                            >
                              {item.name}
                            </Button>
                          ) : (
                            <strong>{item.name}</strong>
                          )}
                          {marker(item)}
                          {isAccount(item) && (
                            <p className="hint">
                              {item.ownershipType === 'PERSONAL' ? 'Personale' : 'Cointestato'} · {item.currency} ·
                              Titolari:{' '}
                              {item.ownerIds
                                .map((id) => persons.find((p) => p.id === id)?.name ?? 'Persona')
                                .join(', ')}
                            </p>
                          )}
                          {isGroup(item) && (
                            <p className="hint">
                              {item.effectiveAccounts.length}{' '}
                              {item.effectiveAccounts.length === 1 ? 'conto effettivo' : 'conti effettivi'}
                            </p>
                          )}
                        </div>
                        <div className="entity-actions">
                          {isAccount(item) && (
                            <UiButton
                              type="button"
                              className="secondary"
                              disabled={busy || item.archived}
                              aria-label={`Importa estratto ${item.name}`}
                              onClick={() => {
                                setImportAccount(item.id);
                                setMovementImport(undefined);
                                setTab('imports');
                              }}
                            >
                              Importa estratto
                            </UiButton>
                          )}
                          <UiButton
                            type="button"
                            className="secondary"
                            disabled={busy}
                            aria-label={`Modifica ${item.name}`}
                            onClick={() => {
                              setSelected(null);
                              edit(item);
                            }}
                          >
                            Modifica
                          </UiButton>
                        </div>
                      </li>
                    ))}
                  </ul>
                </>
              )}
              {draft && (
                <form onSubmit={(event) => void submit(event)} aria-label={`Editor ${singular[tab]}`}>
                  <fieldset disabled={busy}>
                    <legend>
                      {draft.id ? 'Modifica' : 'Crea'} {singular[tab]}
                    </legend>
                    <TextField
                      id="entity-name"
                      label="Nome"
                      fullWidth
                      value={draft.name}
                      slotProps={{ htmlInput: { required: true, maxLength: 100 } }}
                      onChange={(e) => setDraft({ ...draft, name: e.target.value })}
                    />
                    <UiCheck
                      checked={draft.archived}
                      onChange={(e) => setDraft({ ...draft, archived: e.target.checked })}
                    >
                      Archiviato
                    </UiCheck>
                    {tab === 'accounts' && (
                      <>
                        <UiSelect
                          id="ownership"
                          label="Titolarità"
                          value={draft.ownershipType}
                          onChange={(e) =>
                            setDraft({ ...draft, ownershipType: e.target.value as Draft['ownershipType'] })
                          }
                        >
                          <option value="PERSONAL">Personale — un titolare</option>
                          <option value="JOINT">Cointestato — almeno due titolari</option>
                        </UiSelect>
                        <fieldset>
                          <legend>Titolari</legend>
                          {!persons.length && <p>Crea prima una persona dalla sezione Persone.</p>}
                          {persons.map((person) => (
                            <UiCheck
                              key={person.id}
                              checked={draft.ownerIds.includes(person.id)}
                              onChange={() => toggle('ownerIds', person.id)}
                            >
                              {person.name}
                              {marker(person)}
                            </UiCheck>
                          ))}
                        </fieldset>
                        <p className="hint">Valuta EUR. Nessuna ripartizione automatica degli importi.</p>
                      </>
                    )}
                    {tab === 'groups' && (
                      <>
                        <fieldset>
                          <legend>Persone incluse</legend>
                          <p className="hint">
                            Includono anche i futuri conti personali. I cointestati restano esclusi.
                          </p>
                          {!persons.length && <p>Nessuna persona disponibile.</p>}
                          {persons.map((person) => (
                            <UiCheck
                              key={person.id}
                              checked={draft.personIds.includes(person.id)}
                              onChange={() => toggle('personIds', person.id)}
                            >
                              {person.name}
                              {marker(person)}
                            </UiCheck>
                          ))}
                        </fieldset>
                        <fieldset>
                          <legend>Conti espliciti</legend>
                          <p className="hint">Aggiungi qui i cointestati e gli altri conti desiderati.</p>
                          {!accounts.length && <p>Nessun conto disponibile.</p>}
                          {accounts.map((account) => (
                            <UiCheck
                              key={account.id}
                              checked={draft.accountIds.includes(account.id)}
                              onChange={() => toggle('accountIds', account.id)}
                            >
                              {account.name} · {account.ownershipType === 'JOINT' ? 'Cointestato' : 'Personale'}
                              {marker(account)}
                            </UiCheck>
                          ))}
                        </fieldset>
                        <section aria-label="Anteprima conti effettivi">
                          <h3>Conti effettivi</h3>
                          {previewError ? (
                            <Alert severity="error">{previewError}</Alert>
                          ) : preview === null ? (
                            <p>Calcolo anteprima…</p>
                          ) : preview.length ? (
                            <ul>
                              {preview.map((a) => (
                                <li key={a.id}>
                                  {a.name}
                                  {marker(a)}
                                </li>
                              ))}
                            </ul>
                          ) : (
                            <p>Nessun conto incluso.</p>
                          )}
                          <p className="hint">
                            Ogni conto compare una sola volta. La composizione corrente vale per tutto lo storico, anche
                            per gli archiviati.
                          </p>
                        </section>
                      </>
                    )}
                    <div className="actions">
                      <UiButton type="submit">{busy ? 'Salvataggio…' : 'Salva'}</UiButton>
                      <UiButton type="button" className="secondary" onClick={() => setDraft(null)}>
                        Annulla
                      </UiButton>
                    </div>
                  </fieldset>
                </form>
              )}
            </Paper>
          )}
          {!(selected?.type === 'accounts' && tab === 'accounts') && tab !== 'reports' && (
            <p className="work-area-note">L’archiviazione conserva lo storico e le associazioni.</p>
          )}
        </div>
      </main>
      <Dialog
        open={pendingDelete !== null}
        onClose={() => {
          if (!busy) setPendingDelete(null);
        }}
        aria-labelledby="delete-title"
        aria-describedby="delete-description"
      >
        <DialogTitle id="delete-title">Elimina {pendingDelete ? singular[pendingDelete.type] : ''}</DialogTitle>
        <DialogContent>
          <DialogContentText id="delete-description">
            Vuoi eliminare definitivamente «{pendingDelete?.item.name}»?{' '}
            {pendingDelete?.type === 'accounts'
              ? 'Saranno eliminati anche tutti i movimenti, le importazioni e i file originali del conto. Il conto sarà rimosso dai gruppi; persone, gruppi e altri conti saranno conservati.'
              : pendingDelete?.type === 'persons'
                ? 'La persona sarà rimossa dai gruppi. Se è titolare di conti, anche archiviati o cointestati, devi prima eliminare quei conti.'
                : 'Sarà eliminato solo il raggruppamento. Persone, conti e movimenti saranno conservati.'}{' '}
            L’operazione non è reversibile.
          </DialogContentText>
          {deleteError && <Alert severity="error">{deleteError}</Alert>}
        </DialogContent>
        <DialogActions>
          <Button ref={cancelDelete} autoFocus disabled={busy} onClick={() => setPendingDelete(null)}>
            Annulla
          </Button>
          <Button color="error" variant="contained" disabled={busy} onClick={() => void confirmDelete()}>
            {busy ? 'Eliminazione…' : 'Elimina definitivamente'}
          </Button>
        </DialogActions>
      </Dialog>
    </div>
  );
}
