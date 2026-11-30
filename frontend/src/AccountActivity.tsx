import { useEffect, useRef, useState } from 'react';
import Paper from '@mui/material/Paper';
import Alert from '@mui/material/Alert';
import { UiSelect } from './UiFields';
import { UiButton } from './UiButton';
import { euro } from './MonthlySummary';
import * as api from './api';
import { MerchantCategoryDialog } from './MerchantCategoryDialog';
import { MerchantCategoryDictionary } from './MerchantCategoryDictionary';

const dateLabels: Record<api.DateKind, string> = { BOOKING: 'Contabile', OPERATION: 'Operazione', VALUE: 'Valuta' };
export function signedAmount(amount: string, currency: string) {
  return `${amount.startsWith('-') ? '' : '+'}${euro(amount).replace(/ €$/, ` ${currency}`)}`;
}

export function AccountActivity({
  id,
  name,
  onSessionExpired,
  period,
  initialDirection = 'ALL',
  onDirectionChange,
  operationType,
  onClassified,
  merchantFilter,
  onClearMerchantFilter,
}: {
  id: string;
  name: string;
  onSessionExpired: () => void;
  period?: api.ActivityPeriod;
  initialDirection?: api.MovementDirection;
  onDirectionChange?: (direction: api.MovementDirection) => void;
  operationType?: api.BankOperationType;
  onClassified?: () => void;
  merchantFilter?: api.MerchantFilter;
  onClearMerchantFilter?: () => void;
}) {
  const [direction, setDirection] = useState<api.MovementDirection>(initialDirection);
  const [items, setItems] = useState<api.AccountActivityItem[]>([]);
  const [total, setTotal] = useState<number | null>(null);
  const [page, setPage] = useState(0),
    [retry, setRetry] = useState(0);
  const [loading, setLoading] = useState(true),
    [error, setError] = useState('');
  const scroll = useRef<HTMLDivElement>(null),
    next = useRef<HTMLDivElement>(null);
  const [categorizing, setCategorizing] = useState<api.AccountActivityItem | null>(null);
  const [dictionaryOpen, setDictionaryOpen] = useState(false);

  useEffect(() => {
    let current = true;
    const controller = new AbortController();
    setLoading(true);
    setError('');
    void api
      .listAccountActivity(id, direction, page, controller.signal, period, operationType, merchantFilter)
      .then((value) => {
        if (!current) return;
        setItems((previous) => {
          if (page === 0) return value.items;
          const existing = new Set(previous.map((item) => item.id));
          return [...previous, ...value.items.filter((item) => !existing.has(item.id))];
        });
        setTotal(value.total);
      })
      .catch((error) => {
        if (!current) return;
        if (error instanceof api.ApiError && error.status === 401) onSessionExpired();
        else setError(error instanceof api.ApiError ? error.message : 'Movimenti non disponibili. Riprova.');
      })
      .finally(() => {
        if (current) setLoading(false);
      });
    return () => {
      current = false;
      controller.abort();
    };
  }, [id, direction, page, retry, period, operationType, merchantFilter]);

  const more = total !== null && items.length < total;
  useEffect(() => {
    if (loading || error || !more || !next.current || typeof IntersectionObserver === 'undefined') return;
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((entry) => entry.isIntersecting)) {
          observer.disconnect();
          setLoading(true);
          setPage((value) => value + 1);
        }
      },
      { root: scroll.current },
    );
    observer.observe(next.current);
    return () => observer.disconnect();
  }, [loading, error, more, items.length]);

  function filter(value: api.MovementDirection) {
    onDirectionChange?.(value);
    setDirection(value);
    setPage(0);
    setItems([]);
    setTotal(null);
    setError('');
    setLoading(true);
    scroll.current?.scrollTo?.({ top: 0 });
  }
  function refresh() {
    if (onClassified) onClassified();
    else {
      setItems([]);
      setTotal(null);
      setPage(0);
      setRetry((value) => value + 1);
    }
  }
  return (
    <Paper
      component="section"
      variant="outlined"
      className="account-activity"
      aria-label={`Movimenti del conto ${name}`}
    >
      <header className="activity-heading">
        <div>
          <h2>Movimenti</h2>
          <p className="activity-count" aria-live="polite">
            {total !== null ? `${items.length} di ${total} movimenti` : 'Caricamento movimenti…'}
          </p>
        </div>
        <div className="activity-heading-actions">
          <UiButton className="text-button" onClick={() => setDictionaryOpen(true)}>
            Gestisci categorie
          </UiButton>
          <UiButton className="text-button" onClick={refresh}>
            Aggiorna
          </UiButton>
        </div>
      </header>
      <div className="activity-filters">
        <UiSelect
          id="account-activity-direction"
          label="Tipo di movimento"
          value={direction}
          onChange={(event) => filter(event.target.value as api.MovementDirection)}
        >
          <option value="ALL">Tutti</option>
          <option value="INCOMING">Entrate</option>
          <option value="OUTGOING">Uscite</option>
        </UiSelect>
        {merchantFilter && (
          <div className="activity-active-filter">
            <span>
              Categoria: <strong>{merchantFilter.name}</strong>
            </span>
            <UiButton className="text-button" onClick={onClearMerchantFilter}>
              Tutte le categorie
            </UiButton>
          </div>
        )}
      </div>
      <div
        ref={scroll}
        className="activity-scroll"
        role="region"
        aria-label="Elenco movimenti del conto"
        tabIndex={0}
        aria-busy={loading}
      >
        <ul className="activity-list">
          {items.map((item) => (
            <li key={item.id} className="activity-row">
              <p className="activity-description" title={item.description}>
                {item.description}
              </p>
              <strong
                className={`activity-amount ${item.amount.startsWith('-') ? 'activity-outgoing' : 'activity-incoming'}`}
              >
                {signedAmount(item.amount, item.currency)}
              </strong>
              <p className="activity-meta">
                <time dateTime={item.date}>{item.date.split('-').reverse().join('/')}</time>
                <span className="activity-date-kind">{dateLabels[item.dateKind]}</span>
                {item.cause && <span className="activity-cause">{item.cause}</span>}
              </p>
              <button
                type="button"
                className={`category-chip${item.merchantCategoryName ? '' : ' category-chip-empty'}`}
                aria-label={
                  item.merchantCategoryName ? `Modifica categoria ${item.merchantCategoryName}` : 'Classifica'
                }
                onClick={() => setCategorizing(item)}
              >
                {item.merchantCategoryName
                  ? `${item.merchantCategoryName} · ${item.categoryAutomatic ? 'Automatico' : 'Manuale'}`
                  : 'Da categorizzare'}
              </button>
            </li>
          ))}
        </ul>
        {!loading && !error && total === 0 && (
          <p className="activity-empty">
            Nessun movimento{direction === 'INCOMING' ? ' in entrata' : direction === 'OUTGOING' ? ' in uscita' : ''}.
          </p>
        )}
        {loading && <p role="status">Caricamento movimenti…</p>}
        {error && (
          <Alert severity="error">
            {error}
            <UiButton className="secondary" onClick={() => setRetry((value) => value + 1)}>
              Riprova movimenti
            </UiButton>
          </Alert>
        )}
        {more && !error && (
          <div ref={next} className="activity-next">
            <UiButton
              className="secondary"
              disabled={loading}
              onClick={() => {
                setLoading(true);
                setPage((value) => value + 1);
              }}
            >
              Carica altri movimenti
            </UiButton>
          </div>
        )}
      </div>
      {categorizing && (
        <MerchantCategoryDialog
          account={id}
          movement={categorizing}
          onClose={() => setCategorizing(null)}
          onSaved={() => {
            setCategorizing(null);
            refresh();
          }}
          onSessionExpired={onSessionExpired}
        />
      )}
      {dictionaryOpen && (
        <MerchantCategoryDictionary
          onClose={() => {
            setDictionaryOpen(false);
            refresh();
          }}
          onSessionExpired={onSessionExpired}
        />
      )}
    </Paper>
  );
}
