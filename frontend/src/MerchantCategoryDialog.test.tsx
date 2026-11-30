import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import { MerchantCategoryDialog } from './MerchantCategoryDialog';
import { MerchantCategoryDictionary } from './MerchantCategoryDictionary';
import * as api from './api';

vi.mock('./api', async (original) => ({
  ...(await original<typeof api>()),
  listMerchantCategories: vi.fn(),
  listKeywordRules: vi.fn(),
  similarMovementOccurrences: vi.fn(),
  assignSimilarMovementCategories: vi.fn(),
  assignMerchantCategory: vi.fn(),
  deleteKeywordRule: vi.fn(),
  reclassifyCategories: vi.fn(),
}));
const categories: api.MerchantCategory[] = [
  { id: 'food', name: 'Ristorazione' },
  { id: 'tax', name: 'Imposte e tributi', systemKey: 'TAX' },
];
const sepa: api.AccountActivityItem = {
  id: 'mov',
  date: '2025-02-03',
  dateKind: 'BOOKING',
  amount: '-3.00',
  currency: 'EUR',
  cause: null,
  description: 'ADDEBITO SEPA DOLCI SINTETICI',
  merchantCategoryId: 'tax',
  merchantCategoryVersion: 2,
  refinementRequired: false,
};
beforeEach(() => {
  vi.resetAllMocks();
  vi.mocked(api.listMerchantCategories).mockResolvedValue(categories);
  vi.mocked(api.listKeywordRules).mockResolvedValue([]);
  vi.mocked(api.similarMovementOccurrences).mockResolvedValue({ count: 4 });
  vi.mocked(api.assignSimilarMovementCategories).mockResolvedValue({ count: 4 });
});

it('con parole chiave salva una regola di famiglia anche per movimenti non POS', async () => {
  const user = userEvent.setup();
  const onSaved = vi.fn();
  render(
    <MerchantCategoryDialog
      account="conto"
      movement={sepa}
      onClose={vi.fn()}
      onSaved={onSaved}
      onSessionExpired={vi.fn()}
    />,
  );
  expect(await screen.findByRole('button', { name: 'Salva' })).toBeVisible();
  expect(screen.queryByRole('button', { name: /occorrenze simili/ })).toBeNull();
  await user.selectOptions(screen.getByLabelText('Categoria'), 'food');
  await user.type(screen.getByLabelText('Parole chiave'), 'Dolci sintetici');
  const apply = await screen.findByRole('button', { name: 'Salva e applica a tutte le corrispondenze (4)' });
  expect(screen.queryByRole('button', { name: 'Salva' })).toBeNull();
  expect(api.similarMovementOccurrences).toHaveBeenLastCalledWith('conto', 'mov', 'Dolci sintetici');
  await user.click(apply);
  await waitFor(() =>
    expect(api.assignSimilarMovementCategories).toHaveBeenCalledWith('conto', 'mov', 2, 'food', 4, 'Dolci sintetici'),
  );
  expect(api.assignMerchantCategory).not.toHaveBeenCalled();
  expect(onSaved).toHaveBeenCalled();
});

it('il dizionario protegge le categorie di sistema ed elimina le regole su conferma', async () => {
  const user = userEvent.setup();
  vi.mocked(api.listKeywordRules).mockResolvedValue([
    {
      keywords: 'DOLCI SINTETICI',
      categoryId: 'food',
      categoryName: 'Ristorazione',
      updatedAt: '2026-11-30T10:00:00Z',
    },
  ]);
  render(<MerchantCategoryDictionary onClose={vi.fn()} onSessionExpired={vi.fn()} />);
  expect(await screen.findByText('DOLCI SINTETICI')).toBeVisible();
  expect(screen.getByRole('button', { name: 'Rimuovi Ristorazione' })).toBeVisible();
  expect(screen.queryByRole('button', { name: 'Rimuovi Imposte e tributi' })).toBeNull();
  expect(screen.getByText('· di sistema', { exact: false })).toBeVisible();
  await user.click(screen.getByRole('button', { name: 'Elimina regola DOLCI SINTETICI' }));
  await user.click(await screen.findByRole('button', { name: 'Elimina' }));
  await waitFor(() => expect(api.deleteKeywordRule).toHaveBeenCalledWith('DOLCI SINTETICI'));
});

it('ricalcola la classificazione dal dizionario e lo conferma', async () => {
  const user = userEvent.setup();
  render(<MerchantCategoryDictionary onClose={vi.fn()} onSessionExpired={vi.fn()} />);
  await user.click(await screen.findByRole('button', { name: 'Ricalcola classificazione' }));
  expect(await screen.findByText(/Classificazione ricalcolata/)).toBeVisible();
  expect(api.reclassifyCategories).toHaveBeenCalledTimes(1);
  expect(api.listMerchantCategories).toHaveBeenCalledTimes(2);
});
