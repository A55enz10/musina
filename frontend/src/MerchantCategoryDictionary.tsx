import { useEffect, useRef, useState } from 'react';
import Dialog from '@mui/material/Dialog';
import DialogTitle from '@mui/material/DialogTitle';
import DialogContent from '@mui/material/DialogContent';
import DialogActions from '@mui/material/DialogActions';
import Button from '@mui/material/Button';
import TextField from '@mui/material/TextField';
import Alert from '@mui/material/Alert';
import * as api from './api';

export function MerchantCategoryDictionary({ onClose, onSessionExpired }: { onClose: () => void; onSessionExpired: () => void }) {
  const [categories, setCategories] = useState<api.MerchantCategory[]>([]);
  const [name, setName] = useState('');
  const [busy, setBusy] = useState(false), [loading, setLoading] = useState(true), [error, setError] = useState('');
  const [removing, setRemoving] = useState<api.MerchantCategory | null>(null);
  const cancel = useRef<HTMLButtonElement>(null);
  function failure(error: unknown) {
    if (error instanceof api.ApiError && error.status === 401) onSessionExpired();
    else setError(error instanceof api.ApiError ? error.message : 'Dizionario non disponibile. Riprova.');
  }
  async function load() { setCategories(await api.listMerchantCategories()); }
  useEffect(() => { let active = true; void api.listMerchantCategories().then(value => { if (active) setCategories(value); }).catch(error => { if (active) failure(error); }).finally(() => { if (active) setLoading(false); }); return () => { active = false; }; }, []);
  useEffect(() => { if (!busy && removing) cancel.current?.focus(); }, [busy, removing]);
  async function add() {
    setBusy(true); setError('');
    try { await api.createMerchantCategory(name.trim()); setName(''); await load(); }
    catch (error) { failure(error); } finally { setBusy(false); }
  }
  async function remove() {
    if (!removing) return;
    setBusy(true); setError('');
    try { await api.removeMerchantCategory(removing.id); await load(); setRemoving(null); }
    catch (error) { failure(error); } finally { setBusy(false); }
  }
  const row = (category: api.MerchantCategory) => <div className="category-dictionary-row" key={category.id}><span>{category.subcategory || category.name}</span><Button aria-label={`Rimuovi ${category.name}`} disabled={busy} onClick={() => { setError(''); setRemoving(category); }}>Rimuovi</Button></div>;
  return <Dialog open fullWidth maxWidth="sm" onClose={() => { if (!busy) onClose(); }} aria-labelledby="category-dictionary-title">
    <DialogTitle id="category-dictionary-title">Dizionario categorie</DialogTitle>
    <DialogContent>
      <form className="category-dictionary-add" onSubmit={event => { event.preventDefault(); if (name.trim() && !busy) void add(); }}>
        <TextField fullWidth label="Nome categoria" value={name} disabled={busy || loading} onChange={event => setName(event.target.value)} slotProps={{ htmlInput: { maxLength: 80 } }} />
        <Button type="submit" variant="contained" disabled={busy || loading || !name.trim()}>Aggiungi categoria</Button>
      </form>
      {error && <Alert severity="error">{error}</Alert>}
      {loading && <p role="status">Caricamento dizionario…</p>}
      <div className="category-dictionary-list">{categories.map(row)}</div>
    </DialogContent>
    <DialogActions><Button disabled={busy} onClick={onClose}>Chiudi dizionario</Button></DialogActions>
    <Dialog open={removing !== null} onClose={() => { if (!busy) setRemoving(null); }} aria-labelledby="remove-category-title">
      <DialogTitle id="remove-category-title">Rimuovi categoria</DialogTitle><DialogContent><p>Rimuovere «{removing?.name}»?</p><p>Le voci senza assegnazioni saranno cancellate. Quelle già usate resteranno nello storico e non saranno più selezionabili.</p>{error && <Alert severity="error">{error}</Alert>}</DialogContent>
      <DialogActions><Button ref={cancel} autoFocus disabled={busy} onClick={() => setRemoving(null)}>Annulla</Button><Button color="error" variant="contained" disabled={busy} onClick={() => void remove()}>Rimuovi</Button></DialogActions>
    </Dialog>
  </Dialog>;
}
