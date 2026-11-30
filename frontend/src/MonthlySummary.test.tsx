import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import { MonthlySummary, shiftMonth, euro } from './MonthlySummary';
import * as api from './api';

vi.mock('./api', async (original) => ({ ...(await original<typeof api>()), getSummary: vi.fn() }));
const summary: api.PeriodSummary = {
  from: '2026-01-01',
  to: '2026-01-31',
  dateKind: 'OPERATION',
  availableDateKinds: ['OPERATION'],
  accounts: [],
  movementCount: 2,
  missingDate: 0,
  incoming: '20.00',
  outgoing: '10.30',
  net: '9.70',
  outgoingSlices: [{ label: 'Da classificare', amount: '10.30', weight: 1000000 }],
};
beforeEach(() => {
  vi.mocked(api.getSummary).mockResolvedValue(summary);
});
it('naviga mesi di calendario, anni e febbraio bisestile senza usare importi floating point', () => {
  expect(shiftMonth('2026-01-31', -1)).toEqual({ from: '2025-12-01', to: '2025-12-31' });
  expect(shiftMonth('2024-01-31', 1)).toEqual({ from: '2024-02-01', to: '2024-02-29' });
  expect(shiftMonth('2100-01-31', 1)?.to).toBe('2100-02-28');
  expect(shiftMonth('9999-12-01', 1)).toBeNull();
  expect(euro('99999999999999999.99')).toBe('99.999.999.999.999.999,99 €');
});
it('carica ultimo mese, applica le frecce e invia un intervallo personalizzato', async () => {
  const user = userEvent.setup();
  render(<MonthlySummary type="accounts" id="conto" name="Conto sintetico" onSessionExpired={vi.fn()} />);
  expect(await screen.findByText('gennaio 2026')).toBeVisible();
  expect(screen.getByText('+9,70 €')).toHaveClass('cash-positive');
  expect(screen.getByText('-10,30 €')).toHaveClass('cash-negative');
  expect(api.getSummary).toHaveBeenLastCalledWith('accounts', 'conto', new URLSearchParams());
  await user.click(screen.getByRole('button', { name: 'Mese precedente' }));
  await waitFor(() =>
    expect(api.getSummary).toHaveBeenLastCalledWith(
      'accounts',
      'conto',
      new URLSearchParams({ from: '2025-12-01', to: '2025-12-31', dateKind: 'OPERATION' }),
    ),
  );
  await screen.findByText('gennaio 2026');
  await user.click(screen.getByRole('button', { name: 'Intervallo personalizzato' }));
  fireEvent.change(screen.getByLabelText('Dal'), { target: { value: '2026-01-03' } });
  fireEvent.change(screen.getByLabelText('Al'), { target: { value: '2026-01-10' } });
  await user.click(screen.getByRole('button', { name: 'Applica periodo' }));
  await waitFor(() =>
    expect(api.getSummary).toHaveBeenLastCalledWith(
      'accounts',
      'conto',
      new URLSearchParams({ from: '2026-01-03', to: '2026-01-10', dateKind: 'OPERATION' }),
    ),
  );
});
it('mostra periodo senza uscite, conti effettivi e date mancanti senza inventare settori', async () => {
  vi.mocked(api.getSummary).mockResolvedValue({
    ...summary,
    outgoingSlices: [],
    outgoing: '0.00',
    missingDate: 3,
    accounts: [{ id: 'conto', name: 'Conto archiviato', archived: true, missingDate: 3 }],
  });
  render(<MonthlySummary type="groups" id="gruppo" name="Gruppo sintetico" onSessionExpired={vi.fn()} />);
  expect(await screen.findByText('Nessuna uscita nel periodo selezionato.')).toBeVisible();
  expect(screen.getByText(/3 movimenti nel perimetro/)).toBeVisible();
  expect(screen.getByText(/1 conto effettivo/)).toBeVisible();
  expect(screen.queryByRole('img')).not.toBeInTheDocument();
});
it('mostra uscite e, sotto, entrate per categoria e filtra i movimenti nella direzione giusta', async () => {
  const user = userEvent.setup();
  const onMerchantSelect = vi.fn();
  vi.mocked(api.getSummary).mockResolvedValue({
    ...summary,
    merchantCategorySlices: [{ categoryId: 'spesa', label: 'Alimentari', amount: '10.30', weight: 1_000_000 }],
    incomingCategorySlices: [{ categoryId: 'stipendio', label: 'Stipendi', amount: '20.00', weight: 1_000_000 }],
    transfers: { inflow: '100.00', outflow: '100.00', net: '0.00', count: 2 },
  });
  render(
    <MonthlySummary
      type="groups"
      id="gruppo"
      name="Gruppo sintetico"
      onSessionExpired={vi.fn()}
      onMerchantSelect={onMerchantSelect}
    />,
  );
  expect(await screen.findByRole('heading', { name: 'Uscite per categoria' })).toBeVisible();
  expect(screen.getByRole('heading', { name: 'Entrate per categoria' })).toBeVisible();
  expect(screen.getByRole('group', { name: 'Ripartizione delle entrate del periodo' })).toBeVisible();
  expect(screen.getByText(/trasferimenti esclusi da entrate e uscite: 2, netto \+0,00 €/)).toBeVisible();
  await user.click(screen.getByRole('button', { name: 'Filtra entrate Stipendi' }));
  expect(onMerchantSelect).toHaveBeenLastCalledWith({ id: 'stipendio', name: 'Stipendi' }, 'INCOMING');
  await user.click(screen.getByRole('button', { name: 'Filtra categoria Alimentari' }));
  expect(onMerchantSelect).toHaveBeenLastCalledWith({ id: 'spesa', name: 'Alimentari' }, 'OUTGOING');
});
