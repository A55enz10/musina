import { useEffect, useRef, useState } from 'react';
import Dialog from '@mui/material/Dialog';
import DialogTitle from '@mui/material/DialogTitle';
import DialogContent from '@mui/material/DialogContent';
import DialogActions from '@mui/material/DialogActions';
import Button from '@mui/material/Button';
import TextField from '@mui/material/TextField';
import Alert from '@mui/material/Alert';
import { UiSelect } from './UiFields';
import * as api from './api';

export function MerchantCategoryDictionary({
  onClose,
  onSessionExpired,
}: {
  onClose: () => void;
  onSessionExpired: () => void;
}) {
  const [categories, setCategories] = useState<api.MerchantCategory[]>([]);
  const [name, setName] = useState('');
  const [busy, setBusy] = useState(false),
    [loading, setLoading] = useState(true),
    [error, setError] = useState('');
  const [removing, setRemoving] = useState<api.MerchantCategory | null>(null);
  const [rules, setRules] = useState<api.KeywordRule[]>([]);
  const [removingRule, setRemovingRule] = useState<api.KeywordRule | null>(null);
  const [notice, setNotice] = useState('');
  const cancel = useRef<HTMLButtonElement>(null);
  function failure(error: unknown) {
    if (error instanceof api.ApiError && error.status === 401) onSessionExpired();
    else setError(error instanceof api.ApiError ? error.message : 'Dizionario non disponibile. Riprova.');
  }
  async function load() {
    const [nextCategories, nextRules] = await Promise.all([api.listMerchantCategories(), api.listKeywordRules()]);
    setCategories(nextCategories);
    setRules(nextRules);
  }
  useEffect(() => {
    let active = true;
    void Promise.all([api.listMerchantCategories(), api.listKeywordRules()])
      .then(([nextCategories, nextRules]) => {
        if (!active) return;
        setCategories(nextCategories);
        setRules(nextRules);
      })
      .catch((error) => {
        if (active) failure(error);
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);
  useEffect(() => {
    if (!busy && (removing || removingRule)) cancel.current?.focus();
  }, [busy, removing, removingRule]);
  async function run(action: () => Promise<unknown>) {
    setBusy(true);
    setError('');
    try {
      await action();
      await load();
      return true;
    } catch (error) {
      failure(error);
      return false;
    } finally {
      setBusy(false);
    }
  }
  async function changeNature(category: api.MerchantCategory, nature: api.CategoryNature) {
    if (nature !== category.nature) await run(() => api.updateCategoryNature(category.id, nature));
  }
  async function changeRule(rule: api.KeywordRule, categoryId: string) {
    if (categoryId && categoryId !== rule.categoryId) await run(() => api.saveKeywordRule(rule.keywords, categoryId));
  }
  async function reclassify() {
    setNotice('');
    if (await run(() => api.reclassifyCategories()))
      setNotice('Classificazione ricalcolata. Aggiorna i movimenti per vedere le nuove categorie.');
  }
  async function removeRule() {
    if (!removingRule) return;
    if (await run(() => api.deleteKeywordRule(removingRule.keywords))) setRemovingRule(null);
  }
  async function add() {
    setBusy(true);
    setError('');
    try {
      await api.createMerchantCategory(name.trim());
      setName('');
      await load();
    } catch (error) {
      failure(error);
    } finally {
      setBusy(false);
    }
  }
  async function remove() {
    if (!removing) return;
    setBusy(true);
    setError('');
    try {
      await api.removeMerchantCategory(removing.id);
      await load();
      setRemoving(null);
    } catch (error) {
      failure(error);
    } finally {
      setBusy(false);
    }
  }
  const row = (category: api.MerchantCategory) => (
    <div className="category-dictionary-row" key={category.id}>
      <span>
        {category.subcategory || category.name}
        {category.systemKey && <span className="category-system-badge"> · di sistema</span>}
      </span>
      <select
        className="category-nature-select"
        aria-label={`Natura di ${category.name}`}
        value={category.nature ?? 'CONSUMPTION'}
        disabled={busy}
        onChange={(event) => void changeNature(category, event.target.value as api.CategoryNature)}
      >
        {Object.entries(api.natureLabels).map(([key, label]) => (
          <option key={key} value={key}>
            {label}
          </option>
        ))}
      </select>
      {category.systemKey ? (
        <span className="category-dictionary-spacer" aria-hidden="true" />
      ) : (
        <Button
          aria-label={`Rimuovi ${category.name}`}
          disabled={busy}
          onClick={() => {
            setError('');
            setRemoving(category);
          }}
        >
          Rimuovi
        </Button>
      )}
    </div>
  );
  const selectable = categories.filter((category) => !category.archived);
  return (
    <Dialog
      open
      fullWidth
      maxWidth="sm"
      onClose={() => {
        if (!busy) onClose();
      }}
      aria-labelledby="category-dictionary-title"
    >
      <DialogTitle id="category-dictionary-title">Dizionario categorie</DialogTitle>
      <DialogContent>
        <form
          className="category-dictionary-add"
          onSubmit={(event) => {
            event.preventDefault();
            if (name.trim() && !busy) void add();
          }}
        >
          <TextField
            fullWidth
            label="Nome categoria"
            value={name}
            disabled={busy || loading}
            onChange={(event) => setName(event.target.value)}
            slotProps={{ htmlInput: { maxLength: 80 } }}
          />
          <Button type="submit" variant="contained" disabled={busy || loading || !name.trim()}>
            Aggiungi categoria
          </Button>
        </form>
        {error && <Alert severity="error">{error}</Alert>}
        {loading && <p role="status">Caricamento dizionario…</p>}
        <div className="category-dictionary-list">{categories.map(row)}</div>
        <h3>Regole parole chiave</h3>
        <p className="hint">
          Ricalcola classificazione riapplica regole e categorie di sistema a movimenti e anteprime della famiglia. Le
          scelte manuali restano invariate.
        </p>
        <Button variant="outlined" disabled={busy || loading} onClick={() => void reclassify()}>
          Ricalcola classificazione
        </Button>
        {notice && <p role="status">{notice}</p>}
        {rules.length === 0 ? (
          <p className="hint">Nessuna regola. Compila «Parole chiave» durante la categorizzazione per crearne una.</p>
        ) : (
          <div className="keyword-rule-list">
            {rules.map((rule, index) => (
              <div className="keyword-rule-row" key={rule.keywords}>
                <span>{rule.keywords}</span>
                <UiSelect
                  id={`keyword-rule-${index}`}
                  label={`Categoria per ${rule.keywords}`}
                  value={rule.categoryId}
                  disabled={busy}
                  onChange={(event) => void changeRule(rule, event.target.value)}
                >
                  {selectable.map((category) => (
                    <option key={category.id} value={category.id}>
                      {category.name}
                    </option>
                  ))}
                </UiSelect>
                <Button
                  aria-label={`Elimina regola ${rule.keywords}`}
                  disabled={busy}
                  onClick={() => {
                    setError('');
                    setRemovingRule(rule);
                  }}
                >
                  Elimina
                </Button>
              </div>
            ))}
          </div>
        )}
      </DialogContent>
      <DialogActions>
        <Button disabled={busy} onClick={onClose}>
          Chiudi dizionario
        </Button>
      </DialogActions>
      <Dialog
        open={removing !== null}
        onClose={() => {
          if (!busy) setRemoving(null);
        }}
        aria-labelledby="remove-category-title"
      >
        <DialogTitle id="remove-category-title">Rimuovi categoria</DialogTitle>
        <DialogContent>
          <p>Rimuovere «{removing?.name}»?</p>
          <p>
            Le voci senza assegnazioni saranno cancellate. Quelle già usate resteranno nello storico e non saranno più
            selezionabili.
          </p>
          {error && <Alert severity="error">{error}</Alert>}
        </DialogContent>
        <DialogActions>
          <Button ref={cancel} autoFocus disabled={busy} onClick={() => setRemoving(null)}>
            Annulla
          </Button>
          <Button color="error" variant="contained" disabled={busy} onClick={() => void remove()}>
            Rimuovi
          </Button>
        </DialogActions>
      </Dialog>
      <Dialog
        open={removingRule !== null}
        onClose={() => {
          if (!busy) setRemovingRule(null);
        }}
        aria-labelledby="remove-rule-title"
      >
        <DialogTitle id="remove-rule-title">Elimina regola</DialogTitle>
        <DialogContent>
          <p>Eliminare la regola «{removingRule?.keywords}»?</p>
          <p>
            Le voci assegnate automaticamente da questa regola tornano al riconoscimento automatico. Le scelte manuali
            restano invariate.
          </p>
          {error && <Alert severity="error">{error}</Alert>}
        </DialogContent>
        <DialogActions>
          <Button ref={cancel} autoFocus disabled={busy} onClick={() => setRemovingRule(null)}>
            Annulla
          </Button>
          <Button color="error" variant="contained" disabled={busy} onClick={() => void removeRule()}>
            Elimina
          </Button>
        </DialogActions>
      </Dialog>
    </Dialog>
  );
}
