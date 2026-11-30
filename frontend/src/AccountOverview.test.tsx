import { render, screen, within, waitFor, fireEvent } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, it, vi } from 'vitest';
import { AccountOverview } from './AccountOverview';
import * as api from './api';

vi.mock('./api', async (original) => ({
  ...(await original<typeof api>()),
  getSummary: vi.fn(),
  listAccountActivity: vi.fn(),
}));
it('mostra le date sopra entrambe le colonne e applica periodo e tipo anche ai movimenti conservando il filtro per segno', async () => {
  const summary: api.PeriodSummary = {
    from: '2026-01-01',
    to: '2026-01-31',
    dateKind: 'OPERATION',
    availableDateKinds: ['OPERATION', 'VALUE'],
    accounts: [],
    movementCount: 0,
    missingDate: 0,
    incoming: '0.00',
    outgoing: '0.00',
    net: '0.00',
    outgoingSlices: [],
  };
  vi.mocked(api.getSummary)
    .mockResolvedValueOnce(summary)
    .mockResolvedValueOnce({ ...summary, from: '2026-02-01', to: '2026-02-28', dateKind: 'VALUE' });
  vi.mocked(api.listAccountActivity).mockResolvedValue({ items: [], total: 0, page: 0, size: 50 });
  const user = userEvent.setup();
  render(<AccountOverview id="conto" name="Conto sintetico" onSessionExpired={vi.fn()} />);
  await user.click(await screen.findByRole('button', { name: 'Intervallo personalizzato' }));
  const form = screen.getByRole('form', { name: 'Periodo di grafico e movimenti' });
  const graph = screen.getByRole('region', { name: 'Riepilogo Conto sintetico' });
  expect(form.closest('.account-period-controls')).not.toBeNull();
  expect(within(graph).queryByLabelText('Dal')).not.toBeInTheDocument();
  await user.selectOptions(await screen.findByLabelText('Tipo di movimento'), 'OUTGOING');
  fireEvent.change(within(form).getByLabelText('Dal'), { target: { value: '2026-02-01' } });
  fireEvent.change(within(form).getByLabelText('Al'), { target: { value: '2026-02-28' } });
  await user.selectOptions(screen.getByLabelText('Data di riferimento'), 'VALUE');
  await user.click(within(form).getByRole('button', { name: 'Applica periodo' }));
  await waitFor(() =>
    expect(api.listAccountActivity).toHaveBeenLastCalledWith(
      'conto',
      'OUTGOING',
      0,
      expect.any(AbortSignal),
      { from: '2026-02-01', to: '2026-02-28', dateKind: 'VALUE' },
      undefined,
      undefined,
    ),
  );
  expect(screen.getByLabelText('Tipo di movimento')).toHaveValue('OUTGOING');
});
