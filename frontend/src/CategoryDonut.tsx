import type { KeyboardEvent } from 'react';
import type { MerchantSlice } from './api';

/**
 * Palette categoriale validata (skill dataviz, tutte le coppie, sfondo bianco): petrolio, ambra, indaco, terracotta.
 * Quattro è il massimo che supera i controlli di daltonismo e visione normale su ogni coppia; le altre categorie
 * confluiscono in «Altro». L'ambra ha contrasto < 3:1, per questo la legenda riporta sempre nome e percentuale.
 */
export const categoryColors = ['#008c82', '#c58f00', '#4a5fc1', '#b4572e'] as const;
export const otherColor = '#5a5754';
export const uncategorizedColor = '#d5dbd8';
const UNCATEGORIZED = '__none__';
const OTHER = '__other__';

export type DonutSegment = {
  key: string;
  label: string;
  weight: number;
  color: string;
  hatched: boolean;
  categoryId: string | null | undefined;
};

const safeWeight = (value: number) => (Number.isSafeInteger(value) && value >= 0 && value <= 1_000_000 ? value : 0);
const keyOf = (slice: MerchantSlice) => slice.categoryId ?? UNCATEGORIZED;

/** Posto di colore stabile per categoria: lo stesso id parte sempre dallo stesso colore, indipendentemente dal mese. */
function preferredSlot(id: string) {
  let hash = 0;
  for (const char of id) hash = (hash * 31 + char.charCodeAt(0)) >>> 0;
  return hash % categoryColors.length;
}

/** Percentuale di presentazione dai pesi interi del backend (somma 1.000.000), mai dagli importi. */
export function share(weight: number) {
  const value = safeWeight(weight);
  if (value === 0) return '0%';
  if (value < 5_000) return '<1%';
  return `${Math.round(value / 10_000)}%`;
}

/**
 * Prime quattro categorie per peso con colore proprio, poi «Altro» e «Da categorizzare». Restituisce anche il colore
 * di ogni categoria per la legenda.
 */
export function donutSegments(slices: MerchantSlice[]) {
  const categorized = slices
    .filter((slice) => slice.categoryId)
    .sort((a, b) => safeWeight(b.weight) - safeWeight(a.weight) || a.label.localeCompare(b.label, 'it'));
  const top = categorized.slice(0, categoryColors.length);
  const rest = categorized.slice(categoryColors.length);
  const used = new Set<number>();
  const colors = new Map<string, string>();
  for (const slice of top) {
    let slot = preferredSlot(slice.categoryId!);
    while (used.has(slot)) slot = (slot + 1) % categoryColors.length;
    used.add(slot);
    colors.set(keyOf(slice), categoryColors[slot]);
  }
  for (const slice of rest) colors.set(keyOf(slice), otherColor);
  const segments: DonutSegment[] = top.map((slice) => ({
    key: keyOf(slice),
    label: slice.label,
    weight: safeWeight(slice.weight),
    color: colors.get(keyOf(slice))!,
    hatched: false,
    categoryId: slice.categoryId,
  }));
  const otherWeight = rest.reduce((total, slice) => total + safeWeight(slice.weight), 0);
  if (rest.length)
    segments.push({
      key: OTHER,
      label: rest.length === 1 ? rest[0].label : `Altre ${rest.length} categorie`,
      weight: otherWeight,
      color: otherColor,
      hatched: false,
      categoryId: rest.length === 1 ? rest[0].categoryId : undefined,
    });
  const uncategorized = slices.find((slice) => !slice.categoryId);
  if (uncategorized) {
    colors.set(UNCATEGORIZED, uncategorizedColor);
    segments.push({
      key: UNCATEGORIZED,
      label: uncategorized.label,
      weight: safeWeight(uncategorized.weight),
      color: uncategorizedColor,
      hatched: true,
      categoryId: null,
    });
  }
  const legend = [...categorized, ...(uncategorized ? [uncategorized] : [])].map((slice) => ({
    slice,
    color: colors.get(keyOf(slice))!,
    hatched: !slice.categoryId,
  }));
  return { segments: segments.filter((segment) => segment.weight > 0), legend };
}

const SIZE = 200,
  CENTER = SIZE / 2,
  OUTER = 96,
  INNER = 64;

const f = (n: number) => n.toFixed(3);

function point(radius: number, angle: number) {
  return [CENTER + radius * Math.sin(angle), CENTER - radius * Math.cos(angle)];
}

/** Settore di corona circolare; un settore pieno è disegnato come due metà per evitare un arco degenere. */
function ringPath(start: number, end: number): string {
  if (end - start >= Math.PI * 2 - 1e-6) return ringPath(0, Math.PI) + ' ' + ringPath(Math.PI, Math.PI * 2);
  const large = end - start > Math.PI ? 1 : 0;
  const [x1, y1] = point(OUTER, start),
    [x2, y2] = point(OUTER, end),
    [x3, y3] = point(INNER, end),
    [x4, y4] = point(INNER, start);
  return `M${f(x1)} ${f(y1)}A${OUTER} ${OUTER} 0 ${large} 1 ${f(x2)} ${f(y2)}L${f(x3)} ${f(y3)}A${INNER} ${INNER} 0 ${large} 0 ${f(x4)} ${f(y4)}Z`;
}

/** Angoli cumulativi dei settori, calcolati senza stato mutabile durante il render. */
function donutArcs(segments: DonutSegment[]) {
  const sum = segments.reduce((value, segment) => value + segment.weight, 0);
  const turn = (weight: number) => (sum ? (weight / sum) * Math.PI * 2 : 0);
  return segments.map((segment, index) => {
    const start = segments.slice(0, index).reduce((value, previous) => value + turn(previous.weight), 0);
    return { segment, start, end: start + turn(segment.weight) };
  });
}

export function CategoryDonut({
  segments,
  total,
  selectedId,
  onSelect,
  patternId = 'donut-hatch',
  caption = 'uscite',
}: {
  segments: DonutSegment[];
  total: string;
  selectedId?: string | null;
  onSelect?: (segment: DonutSegment) => void;
  /** Id univoco nella pagina del tratteggio di «Da categorizzare», usato anche dalla legenda. */
  patternId?: string;
  caption?: string;
}) {
  const arcs = donutArcs(segments);
  const selectable = (segment: DonutSegment) => !!onSelect && segment.categoryId !== undefined;
  const activate = (segment: DonutSegment) => {
    if (selectable(segment)) onSelect!(segment);
  };
  return (
    <div
      className="category-donut"
      role={onSelect ? 'group' : 'img'}
      aria-label={`Ripartizione delle ${caption} del periodo`}
    >
      <svg viewBox={`0 0 ${SIZE} ${SIZE}`} aria-hidden={false} focusable="false">
        <defs>
          <pattern id={patternId} width="6" height="6" patternUnits="userSpaceOnUse" patternTransform="rotate(45)">
            <rect width="6" height="6" fill={uncategorizedColor} />
            <line x1="0" y1="0" x2="0" y2="6" stroke="#9aa5a1" strokeWidth="2" />
          </pattern>
        </defs>
        {arcs.map(({ segment, start, end }) => {
          const selected =
            segment.categoryId !== undefined && selectedId !== undefined && segment.categoryId === selectedId;
          const interactive = selectable(segment);
          return (
            <path
              key={segment.key}
              d={ringPath(start, end)}
              fill={segment.hatched ? `url(#${patternId})` : segment.color}
              className={`donut-segment${selected ? ' donut-segment-selected' : ''}${interactive ? ' donut-segment-interactive' : ''}`}
              role={interactive ? 'button' : undefined}
              tabIndex={interactive ? 0 : undefined}
              aria-label={interactive ? `Settore ${segment.label}, ${share(segment.weight)}` : undefined}
              aria-pressed={interactive ? selected : undefined}
              onClick={() => activate(segment)}
              onKeyDown={(event: KeyboardEvent<SVGPathElement>) => {
                if (event.key === 'Enter' || event.key === ' ') {
                  event.preventDefault();
                  activate(segment);
                }
              }}
            >
              <title>{`${segment.label}: ${share(segment.weight)}`}</title>
            </path>
          );
        })}
        <text x={CENTER} y={CENTER - 4} textAnchor="middle" className="donut-total">
          {total}
        </text>
        <text x={CENTER} y={CENTER + 18} textAnchor="middle" className="donut-caption">
          {caption}
        </text>
      </svg>
    </div>
  );
}
