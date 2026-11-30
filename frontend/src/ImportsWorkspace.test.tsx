import type { ReactElement } from 'react';
import { UiPreferencesProvider } from './uiPreferences';
import { render as renderView, screen, waitFor, fireEvent } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import { ImportsWorkspace } from './ImportsWorkspace';
import * as api from './api';

vi.mock('./api', async (original) => ({
  ...(await original<typeof api>()),
  listAccounts: vi.fn(),
  listImporters: vi.fn(),
  listImports: vi.fn(),
  uploadImport: vi.fn(),
  confirmImport: vi.fn(),
  listMovements: vi.fn(),
  getImport: vi.fn(),
  deleteImport: vi.fn(),
  listRowCategories: vi.fn(),
  resolveRowCategories: vi.fn(),
}));
const batch: api.ImportBatch = {
  id: 'batch',
  accountId: 'account',
  importerId: 'mps-qif-bank-v1',
  status: 'PREVIEW',
  version: 1,
  createdAt: '2025-01-01T00:00:00Z',
  validRows: 1,
  infoRows: 0,
  errorRows: 0,
  rows: [
    {
      position: 1,
      location: 'Record 1',
      status: 'VALID',
      bookingDate: null,
      valueDate: null,
      operationDate: '2025-01-03',
      description: '<script>test sintetico</script>',
      amount: '-10.30',
      message: '',
      source: {},
    },
  ],
};
const render = (view: ReactElement) =>
  renderView(
    <UiPreferencesProvider familyId="test" username="test">
      {view}
    </UiPreferencesProvider>,
  );
beforeEach(() => {
  localStorage.clear();
  vi.resetAllMocks();
  vi.mocked(api.listRowCategories).mockResolvedValue([
    {
      position: 1,
      row: batch.rows[0],
      merchant: null,
      categoryId: 'category',
      categoryName: 'Altro',
      version: 0,
      automatic: true,
    },
  ]);
  vi.mocked(api.resolveRowCategories).mockResolvedValue([
    {
      position: 1,
      row: batch.rows[0],
      merchant: null,
      categoryId: 'category',
      categoryName: 'Altro',
      version: 0,
      automatic: true,
    },
  ]);
  vi.mocked(api.listAccounts).mockResolvedValue([
    {
      id: 'account',
      name: 'Conto sintetico',
      ownerIds: [],
      ownershipType: 'PERSONAL',
      currency: 'EUR',
      archived: false,
    },
  ]);
  vi.mocked(api.listImporters).mockResolvedValue([
    { id: 'mps-qif-bank-v1', name: 'MPS QIF', version: '1', extension: 'qif', dateKinds: ['OPERATION'] },
  ]);
  vi.mocked(api.listImports).mockResolvedValue([]);
});

it('richiede conferma conto, conserva gli importi come testo e apre i movimenti dopo conferma', async () => {
  const user = userEvent.setup(),
    show = vi.fn();
  vi.mocked(api.uploadImport).mockResolvedValue(batch);
  vi.mocked(api.confirmImport).mockResolvedValue({ ...batch, status: 'CONFIRMED', version: 2 });
  render(<ImportsWorkspace section="imports" onSessionExpired={vi.fn()} onShowMovements={show} />);
  await user.upload(
    await screen.findByLabelText('File estratto'),
    new File(['!Type:Bank'], 'sintetico.qif', { type: 'application/octet-stream' }),
  );
  fireEvent.submit(screen.getByRole('form', { name: 'Carica estratto' }));
  expect(await screen.findByText('-10.30')).toBeInTheDocument();
  expect(screen.getByText('<script>test sintetico</script>')).toBeInTheDocument();
  expect(screen.getByRole('button', { name: 'Conferma importazione' })).toBeDisabled();
  await user.click(screen.getByLabelText('Confermo che l’estratto appartiene al conto selezionato'));
  await user.click(screen.getByRole('button', { name: 'Conferma importazione' }));
  await user.click(await screen.findByRole('button', { name: 'Vedi movimenti importati' }));
  expect(api.confirmImport).toHaveBeenCalledWith('batch', 1);
  expect(show).toHaveBeenCalledWith('account', 'batch');
});

it('blocca tutto il batch con errori anche quando alcune righe sono valide', async () => {
  vi.mocked(api.uploadImport).mockResolvedValue({ ...batch, errorRows: 1 });
  const user = userEvent.setup();
  render(<ImportsWorkspace section="imports" onSessionExpired={vi.fn()} onShowMovements={vi.fn()} />);
  await user.upload(
    await screen.findByLabelText('File estratto'),
    new File(['synthetic'], 'sintetico.qif', { type: 'application/octet-stream' }),
  );
  fireEvent.submit(screen.getByRole('form', { name: 'Carica estratto' }));
  expect(await screen.findByText(/L’intero batch è bloccato/)).toBeInTheDocument();
  await user.click(screen.getByLabelText('Confermo che l’estratto appartiene al conto selezionato'));
  expect(screen.getByRole('button', { name: 'Conferma importazione' })).toBeDisabled();
  expect(api.confirmImport).not.toHaveBeenCalled();
});

it('segnala date mancanti e conserva filtri, valori esatti e sessione scaduta', async () => {
  vi.mocked(api.listMovements).mockResolvedValue({ items: [], total: 0, missingDate: 2, page: 0, size: 50 });
  const expired = vi.fn(),
    user = userEvent.setup();
  render(<ImportsWorkspace section="movements" onSessionExpired={expired} onShowMovements={vi.fn()} />);
  expect(await screen.findByText(/2 movimenti senza data operazione/)).toBeInTheDocument();
  vi.mocked(api.listMovements).mockRejectedValue(new api.ApiError(401, 'Sessione scaduta'));
  await user.selectOptions(screen.getByLabelText('Data di riferimento'), 'BOOKING');
  await waitFor(() => expect(expired).toHaveBeenCalled());
  const query = vi.mocked(api.listMovements).mock.calls.at(-1)![1];
  expect(query.get('dateKind')).toBe('BOOKING');
});
