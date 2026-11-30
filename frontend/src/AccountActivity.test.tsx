import { render, screen, within, waitFor, act } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import { AccountActivity, signedAmount } from './AccountActivity';
import * as api from './api';

vi.mock('./api', async (original) => ({ ...(await original<typeof api>()), listAccountActivity: vi.fn() }));
const outgoing: api.AccountActivityItem = {
  id: 'out',
  date: '2025-02-03',
  dateKind: 'BOOKING',
  amount: '-10.30',
  currency: 'EUR',
  cause: '<script>Causale sintetica</script>',
  description: 'Descrizione sintetica',
};
const incoming: api.AccountActivityItem = {
  ...outgoing,
  id: 'in',
  dateKind: 'OPERATION',
  amount: '99999999999999999.99',
  cause: null,
};
const page = (items: api.AccountActivityItem[], total = items.length): api.AccountActivityPage => ({
  items,
  total,
  page: 0,
  size: 50,
});
beforeEach(() => {
  vi.resetAllMocks();
  vi.mocked(api.listAccountActivity).mockResolvedValue(page([outgoing, incoming]));
});

it('mostra data, tipo, causale e descrizione come testo con importi esatti firmati e default Tutti', async () => {
  render(<AccountActivity id="conto" name="Sintetico" onSessionExpired={vi.fn()} />);
  expect(await screen.findByText('-10,30 EUR')).toBeVisible();
  expect(screen.getByText('+99.999.999.999.999.999,99 EUR')).toBeVisible();
  expect(screen.getByLabelText('Tipo di movimento')).toHaveValue('ALL');
  expect(screen.getByText('<script>Causale sintetica</script>')).toBeVisible();
  // Causale assente: nessun segnaposto, la riga resta compatta.
  expect(screen.queryByText('Non disponibile')).toBeNull();
  expect(screen.getAllByText('03/02/2025')).toHaveLength(2);
  expect(screen.getByText('Contabile')).toBeVisible();
  // Descrizione tagliata a due righe: il testo completo resta disponibile come tooltip.
  expect(screen.getAllByText('Descrizione sintetica')[0]).toHaveAttribute('title', 'Descrizione sintetica');
  expect(screen.getByText('Operazione')).toBeVisible();
  expect(screen.getByRole('region', { name: 'Elenco movimenti del conto' }).querySelector('script')).toBeNull();
  expect(signedAmount('0.00', 'EUR')).toBe('+0,00 EUR');
});
it('carica le pagine successive e azzera la lista quando cambia il filtro', async () => {
  const user = userEvent.setup();
  vi.mocked(api.listAccountActivity)
    .mockResolvedValueOnce(page([outgoing], 2))
    .mockResolvedValueOnce({ ...page([incoming], 2), page: 1 })
    .mockResolvedValueOnce(page([incoming]));
  render(<AccountActivity id="conto" name="Sintetico" onSessionExpired={vi.fn()} />);
  await user.click(await screen.findByRole('button', { name: 'Carica altri movimenti' }));
  expect(await screen.findByText('2 di 2 movimenti')).toBeVisible();
  await user.selectOptions(screen.getByLabelText('Tipo di movimento'), 'INCOMING');
  await waitFor(() =>
    expect(api.listAccountActivity).toHaveBeenLastCalledWith(
      'conto',
      'INCOMING',
      0,
      expect.any(AbortSignal),
      undefined,
      undefined,
      undefined,
    ),
  );
  expect(await screen.findByText('1 di 1 movimenti')).toBeVisible();
  expect(screen.queryByText('-10,30 EUR')).not.toBeInTheDocument();
});
it('ignora risposte obsolete dopo il cambio filtro e segnala uno storico vuoto', async () => {
  let resolveOld!: (value: api.AccountActivityPage) => void;
  vi.mocked(api.listAccountActivity)
    .mockReturnValueOnce(
      new Promise((resolve) => {
        resolveOld = resolve;
      }),
    )
    .mockResolvedValueOnce(page([]));
  const user = userEvent.setup();
  render(<AccountActivity id="conto" name="Sintetico" onSessionExpired={vi.fn()} />);
  await user.selectOptions(screen.getByLabelText('Tipo di movimento'), 'OUTGOING');
  expect(await screen.findByText('Nessun movimento in uscita.')).toBeVisible();
  await act(async () => resolveOld(page([incoming])));
  expect(screen.queryByText('+99.999.999.999.999.999,99 EUR')).not.toBeInTheDocument();
});
it('offre un retry senza perdere le righe e gestisce una sessione scaduta', async () => {
  vi.mocked(api.listAccountActivity)
    .mockResolvedValueOnce(page([outgoing], 2))
    .mockRejectedValueOnce(new api.ApiError(503, 'Temporaneamente non disponibile'))
    .mockRejectedValueOnce(new api.ApiError(401, 'Sessione scaduta'));
  const expired = vi.fn(),
    user = userEvent.setup();
  render(<AccountActivity id="conto" name="Sintetico" onSessionExpired={expired} />);
  await user.click(await screen.findByRole('button', { name: 'Carica altri movimenti' }));
  expect(await screen.findByRole('alert')).toHaveTextContent('Temporaneamente non disponibile');
  expect(within(screen.getByRole('list')).getByText('-10,30 EUR')).toBeVisible();
  await user.click(screen.getByRole('button', { name: 'Riprova movimenti' }));
  await waitFor(() => expect(expired).toHaveBeenCalled());
});
