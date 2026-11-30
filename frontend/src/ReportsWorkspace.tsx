import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react';
import Paper from '@mui/material/Paper';
import Alert from '@mui/material/Alert';
import LinearProgress from '@mui/material/LinearProgress';
import TextField from '@mui/material/TextField';
import { UiSelect } from './UiFields';
import { UiButton } from './UiButton';
import { Icon } from './Icon';
import { CategoryDonut, donutSegments, share } from './CategoryDonut';
import { ReportTrendChart } from './ReportTrendChart';
import { euro, shiftMonth } from './MonthlySummary';
import * as api from './api';

type Mode = 'month' | 'year' | 'custom';
type Query = { from?: string; to?: string; dateKind?: api.DateKind };
type Drill = { title: string; filter: Record<string, string> };

const dateLabels: Record<api.DateKind, string> = { BOOKING: 'Contabile', VALUE: 'Valuta', OPERATION: 'Operazione' };
const day = (value: string) => value.split('-').reverse().join('/');
const monthTitle = (value: string) =>
  new Intl.DateTimeFormat('it', { month: 'long', year: 'numeric', timeZone: 'UTC' }).format(
    new Date(`${value}T12:00:00Z`),
  );
const yearRange = (year: number) => ({ from: `${String(year).padStart(4, '0')}-01-01`, to: `${year}-12-31` });
const signClass = (amount: string) =>
  /^-?0+(\.0+)?$/.test(amount) ? 'cash-zero' : amount.startsWith('-') ? 'cash-negative' : 'cash-positive';
const signed = (amount: string) => `${amount.startsWith('-') ? '' : '+'}${euro(amount)}`;

export function ReportsWorkspace({ onSessionExpired }: { onSessionExpired: () => void }) {
  const [accounts, setAccounts] = useState<api.Account[]>([]);
  const [groups, setGroups] = useState<api.Group[]>([]);
  const [scope, setScope] = useState('');
  const [mode, setMode] = useState<Mode>('month');
  const [query, setQuery] = useState<Query>({});
  const [from, setFrom] = useState(''),
    [to, setTo] = useState('');
  const [report, setReport] = useState<api.Report | null>(null);
  const [loading, setLoading] = useState(true),
    [error, setError] = useState('');
  const [drill, setDrill] = useState<Drill | null>(null);

  const fail = useCallback(
    (value: unknown) => {
      if (value instanceof api.ApiError && value.status === 401) onSessionExpired();
      else setError(value instanceof api.ApiError ? value.message : 'Report non disponibile. Riprova.');
    },
    [onSessionExpired],
  );

  useEffect(() => {
    let active = true;
    void Promise.all([api.listAccounts(), api.listGroups()])
      .then(([nextAccounts, nextGroups]) => {
        if (!active) return;
        const visibleAccounts = nextAccounts.filter((account) => !account.archived);
        setAccounts(visibleAccounts);
        setGroups(nextGroups.filter((group) => !group.archived));
        if (visibleAccounts[0]) setScope(`accounts:${visibleAccounts[0].id}`);
        else setLoading(false);
      })
      .catch((value) => {
        if (active) {
          fail(value);
          setLoading(false);
        }
      });
    return () => {
      active = false;
    };
  }, [fail]);

  const [type, id] = scope.split(':') as [api.ReportScope, string];
  useEffect(() => {
    if (!scope) return;
    let active = true;
    setLoading(true);
    setError('');
    void api
      .getReport(type, id, new URLSearchParams(query))
      .then((value) => {
        if (!active) return;
        setReport(value);
        setFrom(value.from);
        setTo(value.to);
      })
      .catch((value) => {
        if (active) fail(value);
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [scope, type, id, query, fail]);

  function chooseScope(value: string) {
    setScope(value);
    setDrill(null);
  }
  function chooseMode(value: Mode) {
    setMode(value);
    setDrill(null);
    if (!report) return;
    if (value === 'month') {
      const month = shiftMonth(report.to, 0);
      if (month) setQuery({ ...month, dateKind: report.dateKind });
    } else if (value === 'year') setQuery({ ...yearRange(Number(report.to.slice(0, 4))), dateKind: report.dateKind });
  }
  function move(offset: number) {
    if (!report) return;
    setDrill(null);
    if (mode === 'year') {
      const year = Number(report.from.slice(0, 4)) + offset;
      if (year >= 1 && year <= 9999) setQuery({ ...yearRange(year), dateKind: report.dateKind });
    } else {
      const month = shiftMonth(report.from, offset);
      if (month) setQuery({ ...month, dateKind: report.dateKind });
    }
  }
  function apply(event: FormEvent) {
    event.preventDefault();
    if (!from || !to || from > to) {
      setError('Scegli un intervallo valido: Dal deve precedere Al.');
      return;
    }
    setDrill(null);
    setQuery({ from, to, dateKind: report?.dateKind });
  }
  function chooseMonth(month: string) {
    const range = shiftMonth(`${month}-01`, 0);
    if (!range) return;
    setMode('month');
    setDrill(null);
    setQuery({ ...range, dateKind: report?.dateKind });
  }

  const periodLabel = report
    ? mode === 'year'
      ? report.from.slice(0, 4)
      : mode === 'month'
        ? monthTitle(report.from)
        : `${day(report.from)} – ${day(report.to)}`
    : '';
  const open = (title: string, filter: Record<string, string>) => setDrill({ title, filter });
  const openLine = (item: api.ReportLine) =>
    open(item.label, item.categoryId ? { categoryId: item.categoryId } : { uncategorized: 'true' });
  const line = (item: api.ReportLine) => (
    <li key={`${item.nature}-${item.categoryId ?? 'none'}`}>
      <button
        type="button"
        className="report-row"
        aria-label={`Movimenti di ${item.label}`}
        onClick={() => openLine(item)}
      >
        <span className="report-row-label">{item.label}</span>
        <strong>{euro(item.amount)}</strong>
      </button>
    </li>
  );

  return (
    <div className="reports-workspace">
      <div className="report-toolbar">
        <UiSelect
          id="report-scope"
          label="Conto o gruppo"
          value={scope}
          disabled={!accounts.length && !groups.length}
          onChange={(event) => chooseScope(event.target.value)}
        >
          {!scope && <option value="">Nessun conto disponibile</option>}
          <optgroup label="Conti">
            {accounts.map((account) => (
              <option key={account.id} value={`accounts:${account.id}`}>
                {account.name}
              </option>
            ))}
          </optgroup>
          {groups.length > 0 && (
            <optgroup label="Gruppi">
              {groups.map((group) => (
                <option key={group.id} value={`groups:${group.id}`}>
                  {group.name}
                </option>
              ))}
            </optgroup>
          )}
        </UiSelect>
        <UiSelect
          id="report-mode"
          label="Periodo"
          value={mode}
          onChange={(event) => chooseMode(event.target.value as Mode)}
        >
          <option value="month">Mese</option>
          <option value="year">Anno</option>
          <option value="custom">Intervallo</option>
        </UiSelect>
        {report && mode !== 'custom' && (
          <div className="month-navigation">
            <UiButton className="icon-button" aria-label="Periodo precedente" onClick={() => move(-1)}>
              <Icon name="chevronLeft" />
            </UiButton>
            <h3 aria-live="polite">{periodLabel}</h3>
            <UiButton className="icon-button" aria-label="Periodo successivo" onClick={() => move(1)}>
              <Icon name="chevronRight" />
            </UiButton>
          </div>
        )}
        {report && (
          <UiSelect
            id="report-date-kind"
            label="Data di riferimento"
            value={report.dateKind}
            onChange={(event) =>
              setQuery({ from: report.from, to: report.to, dateKind: event.target.value as api.DateKind })
            }
          >
            {Object.entries(dateLabels).map(([key, label]) => (
              <option key={key} value={key}>
                {label}
                {!report.availableDateKinds.includes(key as api.DateKind) ? ' · Non disponibile' : ''}
              </option>
            ))}
          </UiSelect>
        )}
      </div>
      {mode === 'custom' && (
        <form className="summary-filters report-custom-period" onSubmit={apply} aria-label="Periodo del report">
          <TextField
            label="Dal"
            type="date"
            value={from}
            onChange={(event) => setFrom(event.target.value)}
            slotProps={{ inputLabel: { shrink: true }, htmlInput: { required: true } }}
          />
          <TextField
            label="Al"
            type="date"
            value={to}
            onChange={(event) => setTo(event.target.value)}
            slotProps={{ inputLabel: { shrink: true }, htmlInput: { required: true } }}
          />
          <UiButton type="submit">Applica periodo</UiButton>
        </form>
      )}
      {loading && <LinearProgress aria-label="Caricamento report" />}
      {error && <Alert severity="error">{error}</Alert>}
      {!loading && !scope && <p className="hint">Crea un conto e importa un estratto per vedere il report.</p>}
      {report && (
        <>
          <Paper component="section" variant="outlined" className="directory report-summary" aria-label="Riepilogo">
            <dl className="summary-totals">
              <div>
                <dt>Entrate</dt>
                <dd className={signClass(report.income)}>{euro(report.income)}</dd>
                <p className="report-detail">
                  redditi {euro(report.earnings)} · altre entrate {euro(report.otherIncome)}
                </p>
              </div>
              <div>
                <dt>Uscite</dt>
                <dd className="cash-negative">{euro(report.expenses)}</dd>
                <p className="report-detail">
                  consumi {euro(report.consumption)} · mutuo e investimenti {euro(report.otherOutflow)}
                </p>
              </div>
              <div>
                <dt>Differenza</dt>
                <dd className={signClass(report.difference)}>{signed(report.difference)}</dd>
                <p className="report-detail">non è il saldo del conto né il patrimonio</p>
              </div>
            </dl>
            <p className={`report-check${report.balanced ? '' : ' report-check-error'}`}>
              Variazione di cassa {signed(report.cashNet)} = differenza {signed(report.difference)} + trasferimenti{' '}
              {signed(report.transfers.net)} + da chiarire {signed(report.unclear.net)}
              {report.balanced ? '' : ' · i conti non tornano: segnalalo'}
            </p>
            {report.missingDate > 0 && (
              <Alert severity="warning">
                {report.missingDate} movimenti senza data {dateLabels[report.dateKind].toLowerCase()}: esclusi dal
                report, nessuna data sostituita.
              </Alert>
            )}
          </Paper>
          <div className="report-grid">
            <Paper component="section" variant="outlined" className="directory" aria-labelledby="report-detail-title">
              <h3 id="report-detail-title">Dettaglio</h3>
              <h4>Entrate</h4>
              <ul className="report-list">
                {report.incomeLines.length ? (
                  report.incomeLines.map((item) => line(item))
                ) : (
                  <li className="hint">Nessuna entrata.</li>
                )}
              </ul>
              <h4>Uscite</h4>
              <ul className="report-list">
                <li>
                  <button
                    type="button"
                    className="report-row"
                    aria-label="Movimenti di Consumi"
                    onClick={() => open('Consumi', { nature: 'CONSUMPTION' })}
                  >
                    <span className="report-row-label">Consumi</span>
                    <strong>{euro(report.consumption)}</strong>
                  </button>
                </li>
                {report.otherOutflowLines.map((item) => line(item))}
              </ul>
              <h4>Fuori dal confronto</h4>
              <ul className="report-list">
                <li>
                  <button
                    type="button"
                    className="report-row"
                    aria-label="Movimenti di Trasferimenti da verificare"
                    title={`Entrate ${euro(report.transfers.inflow)} · uscite ${euro(report.transfers.outflow)}`}
                    onClick={() => open('Trasferimenti da verificare', { nature: 'TRANSFER' })}
                  >
                    <span className="report-row-label">Trasferimenti da verificare</span>
                    <span className="report-row-previous">{report.transfers.count} mov.</span>
                    <strong>{signed(report.transfers.net)}</strong>
                  </button>
                </li>
                <li>
                  <button
                    type="button"
                    className="report-row"
                    aria-label="Movimenti di Da chiarire"
                    onClick={() => open('Da chiarire', { nature: 'UNCLEAR' })}
                  >
                    <span className="report-row-label">Da chiarire</span>
                    <span className="report-row-previous">{report.unclear.count} mov.</span>
                    <strong>{signed(report.unclear.net)}</strong>
                  </button>
                </li>
              </ul>
            </Paper>
            <div className="report-charts">
              <CategoryChart
                id="expenses"
                title="Uscite per categoria"
                caption="uscite"
                note={`Consumi al netto dei rimborsi, mutuo e investimenti · periodo precedente (${day(report.previousFrom)} – ${day(report.previousTo)}): ${euro(report.previousExpenses)}`}
                lines={report.expenseLines}
                total={report.expenses}
                empty="Nessuna uscita nel periodo."
                onOpen={openLine}
              />
              <CategoryChart
                id="income"
                title="Entrate per categoria"
                caption="entrate"
                note={`Redditi e altre entrate · periodo precedente: ${euro(report.previousIncome)}`}
                lines={report.incomeLines}
                total={report.income}
                empty="Nessuna entrata nel periodo."
                onOpen={openLine}
              />
            </div>
          </div>
          <Paper component="section" variant="outlined" className="directory" aria-labelledby="report-trend-title">
            <h3 id="report-trend-title">Andamento degli ultimi 12 mesi</h3>
            <h4>Uscite</h4>
            <ReportTrendChart
              months={report.trend}
              series="expenses"
              selected={mode === 'month' ? report.from.slice(0, 7) : undefined}
              onSelect={chooseMonth}
            />
            <h4>Entrate</h4>
            <ReportTrendChart
              months={report.trend}
              series="income"
              selected={mode === 'month' ? report.from.slice(0, 7) : undefined}
              onSelect={chooseMonth}
            />
          </Paper>
          {drill && (
            <ReportDrillDown
              key={`${scope}-${report.from}-${report.to}-${report.dateKind}-${JSON.stringify(drill.filter)}`}
              type={type}
              id={id}
              report={report}
              drill={drill}
              onClose={() => setDrill(null)}
              onFail={fail}
            />
          )}
        </>
      )}
    </div>
  );
}

/**
 * Ciambella e righe di una direzione. Solo le categorie con importo netto positivo entrano nel grafico; quelle
 * negative (rimborsi oltre la spesa) restano nell'elenco con il loro segno.
 */
function CategoryChart({
  id,
  title,
  caption,
  note,
  lines,
  total,
  empty,
  onOpen,
}: {
  id: string;
  title: string;
  caption: string;
  note: string;
  lines: api.ReportLine[];
  total: string;
  empty: string;
  onOpen: (line: api.ReportLine) => void;
}) {
  const donut = useMemo(
    () =>
      donutSegments(
        lines
          .filter((line) => line.weight > 0)
          .map((line) => ({
            categoryId: line.categoryId,
            label: line.label,
            amount: line.amount,
            weight: line.weight,
          })),
      ),
    [lines],
  );
  const colorOf = (categoryId: string | null) =>
    donut.legend.find((item) => item.slice.categoryId === categoryId)?.color;
  return (
    <Paper component="section" variant="outlined" className="directory" aria-labelledby={`report-chart-${id}`}>
      <h3 id={`report-chart-${id}`}>{title}</h3>
      <p className="report-detail">{note}</p>
      {lines.length ? (
        <div className="summary-chart-layout">
          {donut.segments.length > 0 && (
            <CategoryDonut
              segments={donut.segments}
              total={euro(total)}
              caption={caption}
              patternId={`report-hatch-${id}`}
              onSelect={(segment) => {
                const selected = lines.find((line) => line.categoryId === segment.categoryId);
                if (selected) onOpen(selected);
              }}
            />
          )}
          <ul className="report-list">
            {lines.map((item) => (
              <li key={`${item.nature}-${item.categoryId ?? 'none'}`}>
                <button
                  type="button"
                  className="report-row"
                  aria-label={`${title}: movimenti di ${item.label}`}
                  title={`${item.label}: periodo precedente ${euro(item.previous)}`}
                  onClick={() => onOpen(item)}
                >
                  <span className="report-row-label">
                    {colorOf(item.categoryId) && (
                      <svg className="summary-swatch" viewBox="0 0 12 12" aria-hidden="true" focusable="false">
                        <rect width="12" height="12" rx="3" fill={colorOf(item.categoryId)} />
                      </svg>
                    )}
                    {item.label}
                  </span>
                  <span className="report-row-share">{item.weight > 0 ? share(item.weight) : ''}</span>
                  <strong>{euro(item.amount)}</strong>
                </button>
              </li>
            ))}
          </ul>
        </div>
      ) : (
        <p className="hint">{empty}</p>
      )}
    </Paper>
  );
}

function ReportDrillDown({
  type,
  id,
  report,
  drill,
  onClose,
  onFail,
}: {
  type: api.ReportScope;
  id: string;
  report: api.Report;
  drill: Drill;
  onClose: () => void;
  onFail: (error: unknown) => void;
}) {
  const [items, setItems] = useState<api.ReportMovement[]>([]);
  const [total, setTotal] = useState<number | null>(null);
  const [page, setPage] = useState(0);
  useEffect(() => {
    let active = true;
    const params = new URLSearchParams({
      from: report.from,
      to: report.to,
      dateKind: report.dateKind,
      page: String(page),
      size: '50',
      ...drill.filter,
    });
    void api
      .listReportMovements(type, id, params)
      .then((value) => {
        if (!active) return;
        setItems((previous) => (page === 0 ? value.items : [...previous, ...value.items]));
        setTotal(value.total);
      })
      .catch((value) => {
        if (active) onFail(value);
      });
    return () => {
      active = false;
    };
  }, [type, id, report, drill, page, onFail]);
  return (
    <Paper
      component="section"
      variant="outlined"
      className="directory report-drill"
      aria-label={`Movimenti di ${drill.title}`}
    >
      <header className="activity-heading">
        <div>
          <h3>{drill.title}</h3>
          <p className="activity-count">
            {total === null ? 'Caricamento movimenti…' : `${items.length} di ${total} movimenti`}
          </p>
        </div>
        <UiButton className="text-button" onClick={onClose}>
          Chiudi
        </UiButton>
      </header>
      <ul className="activity-list">
        {items.map((item) => (
          <li key={item.id} className="activity-row">
            <p className="activity-description" title={item.description}>
              {item.description}
            </p>
            <strong
              className={`activity-amount ${item.amount.startsWith('-') ? 'activity-outgoing' : 'activity-incoming'}`}
            >
              {signed(item.amount)}
            </strong>
            <p className="activity-meta">
              <time dateTime={item.date}>{day(item.date)}</time>
              {type === 'groups' && <span>{item.accountName}</span>}
              <span>{item.categoryName ?? 'Da categorizzare'}</span>
            </p>
          </li>
        ))}
      </ul>
      {total !== null && items.length < total && (
        <div className="activity-next">
          <UiButton className="secondary" onClick={() => setPage((value) => value + 1)}>
            Carica altri movimenti
          </UiButton>
        </div>
      )}
    </Paper>
  );
}
