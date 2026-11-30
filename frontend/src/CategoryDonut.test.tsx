import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, it, vi } from 'vitest';
import { CategoryDonut, categoryColors, donutSegments, otherColor, share, uncategorizedColor } from './CategoryDonut';
import type { MerchantSlice } from './api';

const slice = (categoryId: string | null, label: string, weight: number): MerchantSlice => ({
  categoryId,
  label,
  amount: '1.00',
  weight,
});
const month = [
  slice('cat-casa', 'Casa', 300_000),
  slice('cat-spesa', 'Alimentari', 250_000),
  slice('cat-auto', 'Trasporti', 150_000),
  slice('cat-svago', 'Tempo libero', 100_000),
  slice('cat-salute', 'Salute', 60_000),
  slice('cat-regali', 'Regali', 40_000),
  slice(null, 'Da categorizzare', 100_000),
];

it('colora al massimo quattro categorie, raggruppa le altre e tratteggia quelle da categorizzare', () => {
  const { segments, legend } = donutSegments(month);
  expect(segments.map((segment) => segment.label)).toEqual([
    'Casa',
    'Alimentari',
    'Trasporti',
    'Tempo libero',
    'Altre 2 categorie',
    'Da categorizzare',
  ]);
  const colored = segments.slice(0, 4).map((segment) => segment.color);
  expect(new Set(colored).size).toBe(4);
  expect(colored.every((color) => (categoryColors as readonly string[]).includes(color))).toBe(true);
  expect(segments[4]).toMatchObject({ color: otherColor, weight: 100_000, categoryId: undefined });
  expect(segments[5]).toMatchObject({ color: uncategorizedColor, hatched: true, categoryId: null });
  expect(legend.map((item) => item.slice.label).at(-1)).toBe('Da categorizzare');
  expect(legend.find((item) => item.slice.label === 'Salute')?.color).toBe(otherColor);
});

it('mantiene il colore della categoria al cambiare del mese quando non ci sono collisioni', () => {
  const january = donutSegments(month).segments.find((segment) => segment.key === 'cat-casa')?.color;
  const february = donutSegments([
    slice('cat-casa', 'Casa', 900_000),
    slice('cat-spesa', 'Alimentari', 100_000),
  ]).segments.find((segment) => segment.key === 'cat-casa')?.color;
  expect(february).toBe(january);
});

it('calcola le percentuali dai pesi interi e ignora pesi non validi', () => {
  expect(share(1_000_000)).toBe('100%');
  expect(share(254_999)).toBe('25%');
  expect(share(4_000)).toBe('<1%');
  expect(share(0)).toBe('0%');
  expect(share(-5)).toBe('0%');
  expect(share(Number.NaN)).toBe('0%');
});

it('rende i settori selezionabili tranne il gruppo Altro', async () => {
  const user = userEvent.setup();
  const onSelect = vi.fn();
  render(<CategoryDonut segments={donutSegments(month).segments} total="1.000,00 €" onSelect={onSelect} />);
  expect(screen.getByRole('group', { name: 'Ripartizione delle uscite del periodo' })).toBeVisible();
  expect(screen.getByText('1.000,00 €')).toBeInTheDocument();
  expect(screen.getAllByRole('button')).toHaveLength(5);
  await user.click(screen.getByRole('button', { name: 'Settore Casa, 30%' }));
  expect(onSelect).toHaveBeenCalledWith(expect.objectContaining({ categoryId: 'cat-casa' }));
  await user.click(screen.getByRole('button', { name: 'Settore Da categorizzare, 10%' }));
  expect(onSelect).toHaveBeenLastCalledWith(expect.objectContaining({ categoryId: null }));
});
