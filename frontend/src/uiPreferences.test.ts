import { beforeEach, expect, it, vi } from 'vitest';
import { createUiPreferences } from './uiPreferences';

beforeEach(() => localStorage.clear());
it('rimuove conto eliminato e relativi filtri anche dalle preferenze persistenti', () => {
  const store = createUiPreferences('famiglia', 'utente');
  store.getState().setAccount('eliminato');
  for (const id of ['eliminato', 'conservato']) store.getState().setFilters(id, { kind: 'BOOKING', from: '', to: '' });
  store.getState().forgetAccount('eliminato');
  const restored = createUiPreferences('famiglia', 'utente').getState();
  expect(restored.accountId).toBe('');
  expect(Object.keys(restored.filters)).toEqual(['conservato']);
});
it('ripristina preferenze e filtri per conto senza salvare dati API', () => {
  const store = createUiPreferences('famiglia', 'utente');
  store.getState().setSection('movements');
  store.getState().setAccount('conto-1');
  store.getState().setFilters('conto-1', { kind: 'VALUE', from: '2026-01-01', to: '2026-02-01' });
  const restored = createUiPreferences('famiglia', 'utente').getState();
  expect(restored.section).toBe('movements');
  expect(restored.accountId).toBe('conto-1');
  expect(restored.filters['conto-1']).toEqual({ kind: 'VALUE', from: '2026-01-01', to: '2026-02-01' });
  const saved = JSON.parse(localStorage.getItem(store.persist.getOptions().name!)!);
  expect(Object.keys(saved.state).sort()).toEqual(['accountId', 'filters', 'section']);
});
it('isola utenti e famiglie, anche con separatori nei nomi', () => {
  createUiPreferences('a:b', 'c').getState().setSection('groups');
  expect(createUiPreferences('a', 'b:c').getState().section).toBe('accounts');
  expect(createUiPreferences('a:b', 'altro').getState().section).toBe('accounts');
  expect(createUiPreferences('altra', 'c').getState().section).toBe('accounts');
});
it('scarta JSON corrotto, versioni sconosciute, azioni e date impossibili', () => {
  const name = createUiPreferences('f', 'u').persist.getOptions().name!;
  localStorage.setItem(name, '{');
  expect(createUiPreferences('f', 'u').getState().section).toBe('accounts');
  localStorage.setItem(name, JSON.stringify({ version: 999, state: { section: 'groups' } }));
  expect(createUiPreferences('f', 'u').getState().section).toBe('accounts');
  localStorage.setItem(
    name,
    JSON.stringify({
      version: 1,
      state: {
        section: 'unknown',
        accountId: '../foreign',
        setSection: 'bad',
        filters: {
          invalid: { kind: 'VALUE', from: '2026-02-30', to: '' },
          valid: { kind: 'BOOKING', from: '', to: '' },
        },
      },
    }),
  );
  const restored = createUiPreferences('f', 'u');
  expect(restored.getState().accountId).toBe('');
  expect(Object.keys(restored.getState().filters)).toEqual(['valid']);
  restored.getState().setSection('persons');
  expect(restored.getState().section).toBe('persons');
});
it('continua in memoria quando il browser impedisce accesso allo storage', () => {
  const get = vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
    throw new Error('disabled');
  });
  const set = vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
    throw new Error('quota');
  });
  try {
    const store = createUiPreferences('f', 'u');
    store.getState().setSection('imports');
    expect(store.getState().section).toBe('imports');
  } finally {
    get.mockRestore();
    set.mockRestore();
  }
});
