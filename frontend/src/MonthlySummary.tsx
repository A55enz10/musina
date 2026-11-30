import { useEffect, useMemo, useRef, useState, type FormEvent } from 'react';
import { createPortal } from 'react-dom';
import Paper from '@mui/material/Paper';
import Alert from '@mui/material/Alert';
import TextField from '@mui/material/TextField';
import LinearProgress from '@mui/material/LinearProgress';
import { UiButton } from './UiButton';
import { Icon } from './Icon';
import { UiSelect } from './UiFields';
import * as api from './api';
import { CategoryDonut, donutSegments, share } from './CategoryDonut';

const dateLabels = { BOOKING: 'Contabile', VALUE: 'Valuta', OPERATION: 'Operazione' };
export function shiftMonth(from: string, offset: number) {
  const [originalYear, originalMonth] = from.split('-').map(Number);
  const index = originalYear * 12 + originalMonth - 1 + offset;
  const year = Math.floor(index / 12),
    month = (index % 12) + 1;
  if (year < 1 || year > 9999) return null;
  const days = [
    31,
    year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0) ? 29 : 28,
    31,
    30,
    31,
    30,
    31,
    31,
    30,
    31,
    30,
    31,
  ][month - 1];
  const prefix = `${String(year).padStart(4, '0')}-${String(month).padStart(2, '0')}`;
  return { from: `${prefix}-01`, to: `${prefix}-${days}` };
}
export function euro(amount: string) {
  const [whole, fraction = '00'] = amount.split('.');
  return `${whole.replace(/\B(?=(\d{3})+(?!\d))/g, '.')},${fraction} €`;
}
const day = (value: string) => value.split('-').reverse().join('/');
function CashAmount({ amount, outgoing = false }: { amount: string; outgoing?: boolean }) {
  const zero = /^-?0+(?:\.0+)?$/.test(amount);
  const signed = outgoing && !zero && !amount.startsWith('-') ? `-${amount}` : amount;
  return (
    <dd className={zero ? 'cash-zero' : signed.startsWith('-') ? 'cash-negative' : 'cash-positive'}>
      {signed.startsWith('-') ? '' : '+'}
      {euro(signed)}
    </dd>
  );
}
const signedEuro = (amount: string) => `${amount.startsWith('-') ? '' : '+'}${euro(amount)}`;

/** Ciambella e legenda di una direzione (uscite o entrate), con filtro dei movimenti al clic. */
function CategoryBreakdown({
  id,
  title,
  caption,
  slices,
  total,
  filterLabel,
  empty,
  merchantFilter,
  onSelect,
}: {
  id: string;
  title: string;
  caption: string;
  slices: api.MerchantSlice[];
  total: string;
  filterLabel: string;
  empty: string;
  merchantFilter?: api.MerchantFilter;
  onSelect?: (filter: api.MerchantFilter) => void;
}) {
  const donut = useMemo(() => donutSegments(slices), [slices]);
  const patternId = `donut-hatch-${id}`;
  const select = (categoryId: string | null, label: string) => onSelect?.({ id: categoryId, name: label });
  const selected = (slice: api.MerchantSlice) => !!merchantFilter && slice.categoryId === merchantFilter.id;
  return (
    <section className="summary-categories" aria-labelledby={`summary-categories-${id}`}>
      <h3 id={`summary-categories-${id}`}>{title}</h3>
      {slices.length ? (
        <div className="summary-chart-layout">
          <CategoryDonut
            segments={donut.segments}
            total={euro(total)}
            caption={caption}
            patternId={patternId}
            selectedId={merchantFilter ? merchantFilter.id : undefined}
            onSelect={onSelect ? (segment) => select(segment.categoryId ?? null, segment.label) : undefined}
          />
          <ul className="summary-legend">
            {donut.legend.map(({ slice, color, hatched }) => (
              <li key={slice.categoryId ?? 'NONE'}>
                <button
                  type="button"
                  className="summary-legend-button"
                  aria-label={`${filterLabel} ${slice.label}`}
                  aria-pressed={selected(slice)}
                  disabled={!onSelect}
                  onClick={() => select(slice.categoryId, slice.label)}
                >
                  <svg className="summary-swatch" viewBox="0 0 12 12" aria-hidden="true" focusable="false">
                    <rect width="12" height="12" rx="3" fill={hatched ? `url(#${patternId})` : color} />
                  </svg>
                  <span className="summary-legend-label" title={slice.label}>
                    {slice.label}
                  </span>
                  <span className="summary-legend-share">{share(slice.weight)}</span>
                  <strong>{euro(slice.amount)}</strong>
                </button>
              </li>
            ))}
          </ul>
        </div>
      ) : (
        <p>{empty}</p>
      )}
    </section>
  );
}

function monthLabel(value: string) {
  const date = new Date(`${value}T12:00:00Z`);
  return new Intl.DateTimeFormat('it', { month: 'long', year: 'numeric', timeZone: 'Europe/Rome' }).format(date);
}
export function MonthlySummary({
  type,
  id,
  name,
  onSessionExpired,
  controlsContainer,
  onPeriodChange,
  refreshToken = 0,
  merchantFilter,
  onMerchantSelect,
}: {
  type: 'accounts' | 'groups';
  id: string;
  name: string;
  onSessionExpired: () => void;
  controlsContainer?: HTMLElement | null;
  onPeriodChange?: (period: api.ActivityPeriod | null) => void;
  refreshToken?: number;
  merchantFilter?: api.MerchantFilter;
  onMerchantSelect?: (category: api.MerchantFilter, direction: 'OUTGOING' | 'INCOMING') => void;
}) {
  const heading = useRef<HTMLHeadingElement>(null);
  useEffect(() => {
    heading.current?.focus();
  }, [controlsContainer]);
  const [summary, setSummary] = useState<api.PeriodSummary | null>(null);
  const [query, setQuery] = useState<{ from?: string; to?: string; dateKind?: api.DateKind }>({});
  const [from, setFrom] = useState(''),
    [to, setTo] = useState('');
  const [kind, setKind] = useState<api.DateKind>('BOOKING');
  const [loading, setLoading] = useState(true),
    [error, setError] = useState('');
  const [retry, setRetry] = useState(0);
  const [customPeriod, setCustomPeriod] = useState(false);
  useEffect(() => {
    let current = true;
    setLoading(true);
    setError('');
    setSummary(null);
    onPeriodChange?.(null);
    const params = new URLSearchParams(query);
    void api
      .getSummary(type, id, params)
      .then((value) => {
        if (!current) return;
        setSummary(value);
        setFrom(value.from);
        setTo(value.to);
        setKind(value.dateKind);
        onPeriodChange?.({ from: value.from, to: value.to, dateKind: value.dateKind });
      })
      .catch((error) => {
        if (!current) return;
        if (error instanceof api.ApiError && error.status === 401) onSessionExpired();
        else setError(error instanceof api.ApiError ? error.message : 'Riepilogo non disponibile. Riprova.');
      })
      .finally(() => {
        if (current) setLoading(false);
      });
    return () => {
      current = false;
    };
  }, [type, id, query, retry, onPeriodChange, refreshToken]);
  function apply(event: FormEvent) {
    event.preventDefault();
    if (!from || !to || from > to) {
      setError('Scegli un intervallo valido: Dal deve precedere Al.');
      return;
    }
    setQuery({ from, to, dateKind: kind });
  }
  function move(offset: number) {
    if (!summary) return;
    const next = shiftMonth(summary.from, offset);
    if (next) {
      setCustomPeriod(false);
      setQuery({ ...next, dateKind: summary.dateKind });
    }
  }
  function toggleCustomPeriod() {
    setError('');
    if (customPeriod) {
      setCustomPeriod(false);
      if (summary) {
        const month = shiftMonth(summary.from, 0);
        if (month) setQuery({ ...month, dateKind: summary.dateKind });
      }
    } else {
      setCustomPeriod(true);
      requestAnimationFrame(() => document.getElementById('summary-period-from')?.focus());
    }
  }
  function chooseKind(value: api.DateKind) {
    setKind(value);
    if (!customPeriod && summary) setQuery({ from: summary.from, to: summary.to, dateKind: value });
  }
  const standardMonth = summary && shiftMonth(summary.from, 0);
  const fullMonth = standardMonth?.from === summary?.from && standardMonth?.to === summary?.to;

  const periodControls = (
    <div className="summary-period-toolbar">
      <div className="summary-heading">
        <h2 tabIndex={-1} ref={heading} title={name}>
          {name}
        </h2>
      </div>
      {!loading && (
        <>
          <div className="summary-period-bar">
            {summary && (
              <div className="month-navigation">
                <UiButton
                  className="icon-button"
                  aria-label="Mese precedente"
                  disabled={!shiftMonth(summary.from, -1)}
                  onClick={() => move(-1)}
                >
                  <Icon name="chevronLeft" />
                </UiButton>
                <div aria-live="polite">
                  <h3>{fullMonth ? monthLabel(summary.from) : `${day(summary.from)} – ${day(summary.to)}`}</h3>
                </div>
                <UiButton
                  className="icon-button"
                  aria-label="Mese successivo"
                  disabled={!shiftMonth(summary.from, 1)}
                  onClick={() => move(1)}
                >
                  <Icon name="chevronRight" />
                </UiButton>
              </div>
            )}
            <div className="summary-period-options">
              <UiSelect
                id="summary-date-kind"
                label="Data di riferimento"
                value={kind}
                onChange={(e) => chooseKind(e.target.value as api.DateKind)}
              >
                {Object.entries(dateLabels).map(([key, label]) => (
                  <option key={key} value={key}>
                    {label}
                    {summary && !summary.availableDateKinds.includes(key as api.DateKind) ? ' · Non disponibile' : ''}
                  </option>
                ))}
              </UiSelect>
              <UiButton
                className="text-button"
                aria-expanded={customPeriod}
                aria-controls="summary-custom-period"
                onClick={toggleCustomPeriod}
              >
                {customPeriod ? 'Navigazione mensile' : 'Intervallo personalizzato'}
              </UiButton>
            </div>
          </div>
          {customPeriod && (
            <form
              id="summary-custom-period"
              onSubmit={apply}
              className="summary-filters summary-custom-period"
              aria-label={type === 'accounts' ? 'Periodo di grafico e movimenti' : 'Periodo del riepilogo'}
            >
              <TextField
                id="summary-period-from"
                label="Dal"
                type="date"
                value={from}
                onChange={(e) => setFrom(e.target.value)}
                slotProps={{
                  inputLabel: { shrink: true },
                  htmlInput: { required: true, min: '0001-01-01', max: '9999-12-31' },
                }}
              />
              <TextField
                label="Al"
                type="date"
                value={to}
                onChange={(e) => setTo(e.target.value)}
                slotProps={{
                  inputLabel: { shrink: true },
                  htmlInput: { required: true, min: '0001-01-01', max: '9999-12-31' },
                }}
              />
              <UiButton type="submit">Applica periodo</UiButton>
            </form>
          )}
        </>
      )}
    </div>
  );
  return (
    <Paper
      component="section"
      variant="outlined"
      className="directory monthly-summary"
      aria-label={`Riepilogo ${name}`}
    >
      {controlsContainer
        ? createPortal(periodControls, controlsContainer)
        : controlsContainer === undefined
          ? periodControls
          : null}
      {loading && (
        <div role="status">
          <p>Caricamento riepilogo…</p>
          <LinearProgress />
        </div>
      )}
      {error && (
        <Alert severity="error">
          {error}
          <UiButton className="secondary" onClick={() => setRetry(retry + 1)}>
            Riprova
          </UiButton>
        </Alert>
      )}
      {summary && (
        <>
          <dl className="summary-totals">
            <div>
              <dt>Entrate</dt>
              <CashAmount amount={summary.incoming} />
            </div>
            <div>
              <dt>Uscite</dt>
              <CashAmount amount={summary.outgoing} outgoing />
            </div>
            <div>
              <dt>Variazione di cassa</dt>
              <CashAmount amount={summary.net} />
            </div>
          </dl>
          <CategoryBreakdown
            id="outgoing"
            title="Uscite per categoria"
            caption="uscite"
            slices={summary.merchantCategorySlices ?? []}
            total={summary.outgoing}
            filterLabel="Filtra categoria"
            empty="Nessuna uscita nel periodo selezionato."
            merchantFilter={merchantFilter}
            onSelect={onMerchantSelect ? (filter) => onMerchantSelect(filter, 'OUTGOING') : undefined}
          />
          <CategoryBreakdown
            id="incoming"
            title="Entrate per categoria"
            caption="entrate"
            slices={summary.incomingCategorySlices ?? []}
            total={summary.incoming}
            filterLabel="Filtra entrate"
            empty="Nessuna entrata nel periodo selezionato."
            merchantFilter={merchantFilter}
            onSelect={onMerchantSelect ? (filter) => onMerchantSelect(filter, 'INCOMING') : undefined}
          />
          <p className="summary-footnote">
            {summary.movementCount} movimenti nel periodo
            {summary.transfers && summary.transfers.count > 0
              ? ` · trasferimenti esclusi da entrate e uscite: ${summary.transfers.count}, netto ${signedEuro(summary.transfers.net)}`
              : ''}{' '}
            · la variazione di cassa li comprende e non è il saldo del conto (copertura e saldi non verificati).
          </p>
          {summary.missingDate > 0 && (
            <Alert severity="warning">
              {summary.missingDate} movimenti nel perimetro senza data {dateLabels[summary.dateKind].toLowerCase()}:
              esclusi dal riepilogo, periodo non determinabile. Nessuna data sostituita automaticamente.
            </Alert>
          )}
          {type === 'groups' && (
            <details className="summary-scope">
              <summary>
                {summary.accounts.length} {summary.accounts.length === 1 ? 'conto effettivo' : 'conti effettivi'} nel
                gruppo
              </summary>
              <ul>
                {summary.accounts.map((account) => (
                  <li key={account.id}>
                    {account.name}
                    {account.archived ? ' · Archiviato' : ''}
                    {account.missingDate ? ` · ${account.missingDate} movimenti senza la data scelta` : ''}
                  </li>
                ))}
              </ul>
              <p className="hint">
                Composizione corrente applicata a tutto lo storico. Ogni conto è contato una sola volta.
              </p>
            </details>
          )}
        </>
      )}
    </Paper>
  );
}
