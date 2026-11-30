import type { ReactElement } from 'react';
import { UiPreferencesProvider } from './uiPreferences';
import { render as renderView, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { Directory } from './Directory';
import * as api from './api';

vi.mock('./api', async (original) => ({
  ...(await original<typeof api>()),
  listPersons: vi.fn(),
  listAccounts: vi.fn(),
  listGroups: vi.fn(),
  savePerson: vi.fn(),
  saveAccount: vi.fn(),
  saveGroup: vi.fn(),
  previewGroup: vi.fn(),
  deleteDirectoryItem: vi.fn(),
}));
const person: api.Person = { id: 'p1', name: 'Persona sintetica', archived: false };
const account: api.Account = {
  id: 'a1',
  name: 'Conto sintetico',
  ownershipType: 'PERSONAL',
  ownerIds: ['p1'],
  currency: 'EUR',
  archived: false,
};
const joint: api.Account = {
  ...account,
  id: 'a2',
  name: 'Conto comune',
  ownershipType: 'JOINT',
  ownerIds: ['p1', 'p2'],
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
  vi.mocked(api.listPersons).mockResolvedValue([person, { ...person, id: 'p2', name: 'Altra persona' }]);
  vi.mocked(api.listAccounts).mockResolvedValue([account, joint]);
  vi.mocked(api.listGroups).mockResolvedValue([]);
  vi.mocked(api.previewGroup).mockResolvedValue([]);
});
describe('Anagrafiche', () => {
  it('crea persone distinte dagli utenti e permette di modificare e archiviare', async () => {
    const user = userEvent.setup();
    render(<Directory onSessionExpired={vi.fn()} />);
    await screen.findByText('Conto sintetico');
    await user.click(screen.getByRole('button', { name: 'Persone' }));
    await user.click(screen.getByRole('button', { name: 'Modifica Persona sintetica' }));
    await user.clear(screen.getByLabelText('Nome'));
    await user.type(screen.getByLabelText('Nome'), 'Nome modificato');
    await user.click(screen.getByLabelText('Archiviato'));
    await user.click(screen.getByRole('button', { name: 'Salva' }));
    await waitFor(() => expect(api.savePerson).toHaveBeenCalledWith('p1', { name: 'Nome modificato', archived: true }));
    expect(api.saveAccount).not.toHaveBeenCalled();
  });
  it('valida la titolarità e salva tipo e titolari insieme', async () => {
    const user = userEvent.setup();
    render(<Directory onSessionExpired={vi.fn()} />);
    await screen.findByText('Conto sintetico');
    await user.click(screen.getByRole('button', { name: 'Nuovo conto' }));
    await user.type(screen.getByLabelText('Nome'), 'Nuovo comune');
    await user.selectOptions(screen.getByLabelText('Titolarità'), 'JOINT');
    await user.click(screen.getByLabelText('Persona sintetica'));
    await user.click(screen.getByRole('button', { name: 'Salva' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('almeno due');
    expect(api.saveAccount).not.toHaveBeenCalled();
    await user.click(screen.getByLabelText('Altra persona'));
    await user.click(screen.getByRole('button', { name: 'Salva' }));
    await waitFor(() =>
      expect(api.saveAccount).toHaveBeenCalledWith(undefined, {
        name: 'Nuovo comune',
        archived: false,
        ownershipType: 'JOINT',
        ownerIds: ['p1', 'p2'],
      }),
    );
  });
  it('separa persone e conti espliciti e usa esclusivamente l’anteprima restituita dal backend', async () => {
    const user = userEvent.setup();
    render(<Directory onSessionExpired={vi.fn()} />);
    await screen.findByText('Conto sintetico');
    await user.click(screen.getByRole('button', { name: 'Gruppi' }));
    await user.click(screen.getByRole('button', { name: 'Nuovo gruppo' }));
    await user.type(screen.getByLabelText('Nome'), 'Famiglia');
    vi.mocked(api.previewGroup).mockResolvedValue([account]);
    await user.click(
      within(screen.getByRole('group', { name: 'Persone incluse' })).getByLabelText('Persona sintetica'),
    );
    const preview = screen.getByRole('region', { name: 'Anteprima conti effettivi' });
    expect(await within(preview).findByText('Conto sintetico')).toBeInTheDocument();
    expect(within(preview).queryByText('Conto comune')).not.toBeInTheDocument();
    vi.mocked(api.previewGroup).mockResolvedValue([account, joint]);
    const explicit = screen.getByRole('group', { name: 'Conti espliciti' });
    await user.click(within(explicit).getByLabelText(/Conto comune/));
    await user.click(within(explicit).getByLabelText(/Conto sintetico/));
    await waitFor(() => expect(api.previewGroup).toHaveBeenLastCalledWith(['p1'], ['a2', 'a1']));
    expect(await within(preview).findByText('Conto comune')).toBeInTheDocument();
    expect(within(preview).getAllByText('Conto sintetico')).toHaveLength(1);
    await user.click(screen.getByRole('button', { name: 'Salva' }));
    await waitFor(() =>
      expect(api.saveGroup).toHaveBeenCalledWith(undefined, {
        name: 'Famiglia',
        archived: false,
        personIds: ['p1'],
        accountIds: ['a2', 'a1'],
      }),
    );
  });
  it('mostra gli archiviati, gli errori di salvataggio e la scadenza sessione', async () => {
    vi.mocked(api.listPersons).mockResolvedValue([{ ...person, archived: true }]);
    vi.mocked(api.savePerson).mockRejectedValue(new api.ApiError(404, 'Risorsa non trovata nella famiglia'));
    const expired = vi.fn();
    const user = userEvent.setup();
    render(<Directory onSessionExpired={expired} />);
    await screen.findByText('Conto sintetico');
    await user.click(screen.getByRole('button', { name: 'Persone' }));
    expect(within(screen.getByRole('main')).getByText(/Archiviato/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Modifica Persona sintetica' }));
    await user.click(screen.getByRole('button', { name: 'Salva' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Risorsa non trovata nella famiglia');
    vi.mocked(api.savePerson).mockRejectedValue(new api.ApiError(401, 'Sessione scaduta'));
    await user.click(screen.getByRole('button', { name: 'Salva' }));
    await waitFor(() => expect(expired).toHaveBeenCalled());
  });
  it('espande le tre anagrafiche e apre la creazione o la persona senza cancellare', async () => {
    const user = userEvent.setup();
    render(<Directory onSessionExpired={vi.fn()} />);
    await screen.findByText('Conto sintetico');
    const nav = within(screen.getByRole('navigation', { name: 'Anagrafiche' }));
    for (const label of ['Conti', 'Persone', 'Gruppi']) {
      const toggle = nav.getByRole('button', { name: label });
      await user.click(toggle);
      expect(toggle).toHaveAttribute('aria-expanded', 'true');
      const list = within(nav.getByRole('list', { name: label }));
      await user.click(list.getByRole('button', { name: 'Aggiungi nuovo...' }));
      expect(screen.getByLabelText('Nome')).toHaveValue('');
      await user.click(toggle);
      expect(toggle).toHaveAttribute('aria-expanded', 'false');
    }
    await user.click(nav.getByRole('button', { name: 'Persone' }));
    await user.click(nav.getByRole('button', { name: 'Apri persona Persona sintetica' }));
    expect(screen.getByLabelText('Nome')).toHaveValue('Persona sintetica');
    expect(api.deleteDirectoryItem).not.toHaveBeenCalled();
  });
  it('conferma solo nella modale e aggiorna elenco e gruppi dopo la cancellazione', async () => {
    const user = userEvent.setup();
    render(<Directory onSessionExpired={vi.fn()} />);
    await screen.findByText('Conto sintetico');
    await user.click(screen.getByRole('button', { name: 'Conti' }));
    await user.click(screen.getByRole('button', { name: 'Elimina conto Conto sintetico' }));
    let dialog = within(await screen.findByRole('dialog', { name: 'Elimina conto' }));
    expect(dialog.getByText(/file originali/)).toBeInTheDocument();
    expect(api.deleteDirectoryItem).not.toHaveBeenCalled();
    await user.click(dialog.getByRole('button', { name: 'Annulla' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(api.deleteDirectoryItem).not.toHaveBeenCalled();
    vi.mocked(api.listAccounts).mockResolvedValue([joint]);
    await user.click(screen.getByRole('button', { name: 'Elimina conto Conto sintetico' }));
    dialog = within(await screen.findByRole('dialog', { name: 'Elimina conto' }));
    await user.click(dialog.getByRole('button', { name: 'Elimina definitivamente' }));
    await waitFor(() => expect(api.deleteDirectoryItem).toHaveBeenCalledExactlyOnceWith('accounts', 'a1'));
    await waitFor(() =>
      expect(screen.queryByRole('button', { name: 'Elimina conto Conto sintetico' })).not.toBeInTheDocument(),
    );
    expect(api.listGroups).toHaveBeenCalledTimes(2);
  });
  it('mantiene la persona quando il backend blocca la cancellazione e gestisce la sessione scaduta', async () => {
    vi.mocked(api.deleteDirectoryItem).mockRejectedValue(new api.ApiError(409, 'Elimina prima i suoi conti.'));
    const expired = vi.fn(),
      user = userEvent.setup();
    render(<Directory onSessionExpired={expired} />);
    await screen.findByText('Conto sintetico');
    await user.click(screen.getByRole('button', { name: 'Persone' }));
    await user.click(screen.getByRole('button', { name: 'Elimina persona Persona sintetica' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'Elimina persona' }));
    await user.click(dialog.getByRole('button', { name: 'Elimina definitivamente' }));
    expect(await dialog.findByRole('alert')).toHaveTextContent('Elimina prima i suoi conti.');
    expect(api.listPersons).toHaveBeenCalledTimes(1);
    vi.mocked(api.deleteDirectoryItem).mockRejectedValue(new api.ApiError(401, 'Sessione scaduta'));
    await user.click(dialog.getByRole('button', { name: 'Elimina definitivamente' }));
    await waitFor(() => expect(expired).toHaveBeenCalled());
  });
});
