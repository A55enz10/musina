import { useEffect, useRef, useState } from 'react';
import Dialog from '@mui/material/Dialog';
import DialogTitle from '@mui/material/DialogTitle';
import DialogContent from '@mui/material/DialogContent';
import DialogActions from '@mui/material/DialogActions';
import Button from '@mui/material/Button';
import Alert from '@mui/material/Alert';
import TextField from '@mui/material/TextField';
import { UiSelect } from './UiFields';
import * as api from './api';
import { MerchantCategoryDictionary } from './MerchantCategoryDictionary';

export function MerchantCategoryDialog({ account, movement, onClose, onSaved, onSessionExpired, onAssign, onLoadSimilar, onAssignSimilar, required = false, progress }: {
  account: string; movement: api.AccountActivityItem; onClose: () => void; onSaved: () => void; onSessionExpired: () => void;
  onAssign?: (version: number, category: string | null, remember: boolean) => Promise<void>; required?: boolean; progress?: string;
  onLoadSimilar?: (keywords?: string) => Promise<api.SimilarOccurrences>;
  onAssignSimilar?: (version: number, category: string, count: number, keywords?: string) => Promise<api.SimilarOccurrences>;
}) {
  const [categories, setCategories] = useState<api.MerchantCategory[]>([]);
  const [chosen, setChosen] = useState(movement.merchantCategoryId ?? '');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false), [loading, setLoading] = useState(true);
  const cancel = useRef<HTMLButtonElement>(null);
  const [dictionaryOpen, setDictionaryOpen] = useState(false);
  const [similarCount, setSimilarCount] = useState<number | null>(null);
  const [keywords, setKeywords] = useState('');
  const canGroup = !!movement.merchant || movement.refinementRequired === true;
  const selectable = categories.filter(category => !category.archived);
  function failure(error: unknown) {
    if (error instanceof api.ApiError && error.status === 401) onSessionExpired();
    else setError(error instanceof api.ApiError ? error.message : 'Operazione non riuscita. Riprova.');
  }
  useEffect(() => {
    let active = true;
    void api.listMerchantCategories(true).then(value => { if (active) setCategories(value); })
      .catch(error => { if (active) failure(error); }).finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [dictionaryOpen]);
  useEffect(() => { if (!busy) cancel.current?.focus(); }, [busy]);
  useEffect(() => {
    if (!canGroup) return;
    let active = true; setSimilarCount(null);
    const timer = window.setTimeout(() => {
      const words = keywords.trim() || undefined;
      void (onLoadSimilar ? onLoadSimilar(words) : api.similarMovementOccurrences(account, movement.id, words)).then(value => {
        if (active) setSimilarCount(value.count);
      }).catch(error => { if (active) failure(error); });
    }, 300);
    return () => { active = false; window.clearTimeout(timer); };
  }, [account, movement.id, onLoadSimilar, keywords, canGroup]);
  async function save(all = false) {
    setBusy(true); setError('');
    try {
      if (all) {
        if (!chosen || similarCount === null || similarCount < 1) return;
        if (onAssignSimilar) await onAssignSimilar(movement.merchantCategoryVersion ?? 0, chosen, similarCount, keywords.trim() || undefined);
        else await api.assignSimilarMovementCategories(account, movement.id, movement.merchantCategoryVersion ?? 0, chosen, similarCount, keywords.trim() || undefined);
      } else if (onAssign) await onAssign(movement.merchantCategoryVersion ?? 0, chosen || null, false);
      else await api.assignMerchantCategory(account, movement.id, movement.merchantCategoryVersion ?? 0, chosen || null, false);
      onSaved();
    } catch (error) { failure(error); } finally { setBusy(false); }
  }
  return <Dialog open onClose={() => { if (!busy) onClose(); }} aria-labelledby="merchant-category-title" fullWidth maxWidth="sm">
    <DialogTitle id="merchant-category-title">Categoria merceologica</DialogTitle>
    <DialogContent>
      {progress && <p>{progress}</p>}
      <p>{movement.date.split('-').reverse().join('/')} · {movement.amount} {movement.currency}</p>
      <p>{movement.description}</p>
      {movement.merchant && <p>Esercente / riferimento: <strong>{movement.merchant}</strong></p>}
      {movement.sourceMerchantCategory && <p>Categoria indicata dalla banca: <strong>{movement.sourceMerchantCategory}</strong></p>}
      <UiSelect id="merchant-category" label="Categoria" value={chosen} disabled={busy || loading} onChange={event => setChosen(event.target.value)}>
        <option value="" disabled={required}>Da categorizzare</option>
        {selectable.map(category => <option key={category.id} value={category.id}>{category.name}</option>)}
        {categories.filter(category => category.archived && category.id === movement.merchantCategoryId).map(category => <option key={category.id} value={category.id} disabled>{category.name} (rimossa)</option>)}
      </UiSelect>
      {canGroup && <TextField fullWidth className="merchant-keywords" label="Parole chiave" value={keywords} disabled={busy} onChange={event => { setKeywords(event.target.value); setSimilarCount(null); setError(''); }}
        helperText="Fino a 12 parole, tutte presenti in qualsiasi ordine. Vuoto: confronto automatico." slotProps={{ htmlInput: { maxLength: 160 } }} />}
      {canGroup && similarCount === 0 && <p role="status">Nessuna corrispondenza: tutte le parole devono comparire anche nella voce corrente.</p>}
      <p className="hint">Salva modifica solo questa voce.{canGroup ? ` Il salvataggio delle occorrenze simili riguarda ${onAssign ? "questa anteprima" : "tutto lo storico di questo conto"}, conserva le altre scelte manuali e ricorda la regola per i caricamenti successivi.` : ''}</p>
      <Button disabled={busy} onClick={() => setDictionaryOpen(true)}>Gestisci categorie</Button>
      {error && <Alert severity="error">{error}</Alert>}
    </DialogContent>
    <DialogActions className="merchant-category-actions"><Button ref={cancel} autoFocus disabled={busy} onClick={onClose}>{required ? 'Sospendi' : 'Annulla'}</Button><Button variant="contained" disabled={busy || loading || required && !chosen} onClick={() => void save()}>Salva</Button>
      {canGroup && <Button variant="outlined" disabled={busy || loading || !chosen || similarCount === null || similarCount < 1} onClick={() => void save(true)}>Salva tutte le occorrenze simili ({similarCount ?? '…'})</Button>}
    </DialogActions>
    {dictionaryOpen && <MerchantCategoryDictionary onClose={() => { setDictionaryOpen(false); setChosen(movement.merchantCategoryId ?? ''); }} onSessionExpired={onSessionExpired} />}
  </Dialog>;
}
