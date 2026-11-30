import type { ReportMonth } from './api';
import { euro } from './MonthlySummary';

/** Coppia validata (skill dataviz): petrolio per le entrate, terracotta per le uscite. */
export const incomeColor = '#008c82';
export const expenseColor = '#b4572e';

const monthName = (key: string, style: 'short' | 'long') =>
  new Intl.DateTimeFormat('it', {
    month: style,
    year: style === 'long' ? 'numeric' : undefined,
    timeZone: 'UTC',
  }).format(new Date(`${key}-15T12:00:00Z`));

/** Solo per la geometria delle barre: gli importi mostrati restano le stringhe decimali del backend. */
const height = (amount: string) => {
  const value = Number(amount);
  return Number.isFinite(value) && value > 0 ? value : 0;
};

const WIDTH = 720,
  HEIGHT = 170,
  TOP = 10,
  BOTTOM = 26,
  PLOT = HEIGHT - TOP - BOTTOM;

/** Andamento mensile di una sola serie (uscite oppure entrate); il titolo della sezione ne dichiara il significato. */
export function ReportTrendChart({
  months,
  series,
  selected,
  onSelect,
}: {
  months: ReportMonth[];
  series: 'expenses' | 'income';
  selected?: string;
  onSelect?: (month: string) => void;
}) {
  const label = series === 'income' ? 'Entrate' : 'Uscite';
  const color = series === 'income' ? incomeColor : expenseColor;
  const value = (month: ReportMonth) => (series === 'income' ? month.income : month.expenses);
  const max = Math.max(1, ...months.map((month) => height(value(month))));
  const slot = WIDTH / Math.max(1, months.length);
  const bar = Math.min(28, slot - 14);
  return (
    <figure className="report-trend">
      <svg
        viewBox={`0 0 ${WIDTH} ${HEIGHT}`}
        className="report-trend-chart"
        role="img"
        aria-label={`Andamento mensile delle ${label.toLowerCase()}`}
      >
        <line x1="0" x2={WIDTH} y1={TOP + PLOT} y2={TOP + PLOT} className="report-trend-baseline" />
        {months.map((month, index) => {
          const x = index * slot + slot / 2;
          const empty = month.movements === 0;
          const barHeight = (height(value(month)) / max) * PLOT;
          const title = empty
            ? `${monthName(month.month, 'long')}: nessun movimento`
            : `${monthName(month.month, 'long')}: ${label.toLowerCase()} ${euro(value(month))}`;
          return (
            <g
              key={month.month}
              className={`report-trend-month${selected === month.month ? ' report-trend-month-selected' : ''}${onSelect ? ' report-trend-month-interactive' : ''}`}
              onClick={() => onSelect?.(month.month)}
            >
              <title>{title}</title>
              <rect x={index * slot} y={TOP} width={slot} height={PLOT + BOTTOM} className="report-trend-hit" />
              {!empty && barHeight > 0 && (
                <rect x={x - bar / 2} y={TOP + PLOT - barHeight} width={bar} height={barHeight} rx="3" fill={color} />
              )}
              <text x={x} y={HEIGHT - 8} textAnchor="middle" className="report-trend-label">
                {empty ? '–' : monthName(month.month, 'short')}
              </text>
            </g>
          );
        })}
      </svg>
      {/* Una tabella ignora larghezza e overflow: il contenitore nascosto evita lo scorrimento orizzontale. */}
      <div className="visually-hidden">
        <table>
          <caption>{`${label} per mese`}</caption>
          <thead>
            <tr>
              <th scope="col">Mese</th>
              <th scope="col">{label}</th>
            </tr>
          </thead>
          <tbody>
            {months.map((month) => (
              <tr key={month.month}>
                <th scope="row">{monthName(month.month, 'long')}</th>
                <td>{month.movements ? euro(value(month)) : 'Nessun movimento'}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </figure>
  );
}
