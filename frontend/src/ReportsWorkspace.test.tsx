import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import { ReportsWorkspace } from './ReportsWorkspace';
import * as api from './api';

vi.mock('./api', async (original) => ({
  ...(await original<typeof api>()),
  listAccounts: vi.fn(),
  listGroups: vi.fn(),
  getReport: vi.fn(),
  listReportMovements: vi.fn(),
}));
const line = (label: string, nature: api.CategoryNature, amount: string, weight = 0): api.ReportLine => ({
  categoryId: `cat-${label}`,
  label,
  nature,
  amount,
  previous: '0.00',
  weight,
  count: 1,
});
const report: api.Report = {
  from: '2025-02-01',
  to: '2025-02-28',
  dateKind: 'OPERATION',
  availableDateKinds: ['OPERATION'],
  accounts: [],
  movementCount: 8,
  missingDate: 0,
  income: '3500.00',
  earnings: '3000.00',
  otherIncome: '500.00',
  expenses: '1970.00',
  consumption: '970.00',
  otherOutflow: '1000.00',
  difference: '1530.00',
  cashIn: '3530.00',
  cashOut: '2190.00',
  cashNet: '1340.00',
  transfers: { inflow: '0.00', outflow: '150.00', net: '-150.00', count: 1 },
  unclear: { inflow: '0.00', outflow: '40.00', net: '-40.00', count: 1 },
  balanced: true,
  incomeLines: [line('Stipendi', 'INCOME', '3000.00'), line('Altre entrate', 'OTHER_INFLOW', '500.00')],
  consumptionLines: [line('Alimentari', 'CONSUMPTION', '970.00', 1_000_000)],
  otherOutflowLines: [line('Rate e finanziamenti', 'OTHER_OUTFLOW', '800.00')],
  expenseLines: [
    line('Alimentari', 'CONSUMPTION', '970.00', 492_386),
    line('Rate e finanziamenti', 'OTHER_OUTFLOW', '800.00', 507_614),
  ],
  previousFrom: '2025-01-01',
  previousTo: '2025-01-31',
  previousConsumption: '0.00',
  previousIncome: '0.00',
  previousExpenses: '0.00',
  trend: [
    { month: '2025-01', income: '0.00', expenses: '0.00', difference: '0.00', movements: 0 },
    { month: '2025-02', income: '3500.00', expenses: '1970.00', difference: '1530.00', movements: 8 },
  ],
};
beforeEach(() => {
  vi.resetAllMocks();
  vi.mocked(api.listAccounts).mockResolvedValue([
    { id: 'conto', name: 'Conto sintetico', ownershipType: 'PERSONAL', ownerIds: [], currency: 'EUR', archived: false },
  ]);
  vi.mocked(api.listGroups).mockResolvedValue([]);
  vi.mocked(api.getReport).mockResolvedValue(report);
  vi.mocked(api.listReportMovements).mockResolvedValue({ items: [], total: 0, page: 0, size: 50 });
});

it('mostra entrate, uscite, differenza e il controllo con la variazione di cassa', async () => {
  render(<ReportsWorkspace onSessionExpired={vi.fn()} />);
  const summary = within(await screen.findByRole('region', { name: 'Riepilogo' }));
  expect(summary.getByText('3.500,00 €')).toBeVisible();
  expect(summary.getByText('1.970,00 €')).toBeVisible();
  expect(summary.getByText('+1.530,00 €')).toHaveClass('cash-positive');
  expect(summary.getByText(/Variazione di cassa \+1\.340,00 €/)).toBeVisible();
  expect(screen.getByRole('img', { name: 'Andamento mensile delle uscite' })).toBeInTheDocument();
  expect(screen.getByRole('img', { name: 'Andamento mensile delle entrate' })).toBeInTheDocument();
  expect(screen.getByRole('heading', { name: 'Uscite per categoria' })).toBeVisible();
  expect(screen.getByRole('heading', { name: 'Entrate per categoria' })).toBeVisible();
  expect(api.getReport).toHaveBeenCalledWith('accounts', 'conto', new URLSearchParams());
});

it('passa all anno e apre i movimenti di una voce con lo stesso periodo', async () => {
  const user = userEvent.setup();
  render(<ReportsWorkspace onSessionExpired={vi.fn()} />);
  await screen.findByRole('region', { name: 'Riepilogo' });
  await user.selectOptions(screen.getByLabelText('Periodo'), 'year');
  await waitFor(() =>
    expect(api.getReport).toHaveBeenLastCalledWith(
      'accounts',
      'conto',
      new URLSearchParams({ from: '2025-01-01', to: '2025-12-31', dateKind: 'OPERATION' }),
    ),
  );
  await user.click(await screen.findByRole('button', { name: 'Movimenti di Trasferimenti da verificare' }));
  await waitFor(() => expect(api.listReportMovements).toHaveBeenCalled());
  const params = vi.mocked(api.listReportMovements).mock.calls.at(-1)![2];
  expect(params.get('nature')).toBe('TRANSFER');
  expect(params.get('dateKind')).toBe('OPERATION');
});
