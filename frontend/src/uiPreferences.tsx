import { createContext, useContext, useState, type ReactNode } from 'react';
import { useStore } from 'zustand';
import { createStore } from 'zustand/vanilla';
import { createJSONStorage, persist, type StateStorage } from 'zustand/middleware';
import type { DateKind } from './api';

export type Section = 'accounts' | 'persons' | 'groups' | 'imports' | 'movements' | 'reports';
export type MovementFilters = { kind: DateKind; from: string; to: string };
type Preferences = { section: Section; accountId: string; filters: Record<string, MovementFilters> };
type Store = Preferences & {
  setSection: (section: Section) => void;
  setAccount: (accountId: string) => void;
  setFilters: (accountId: string, filters: MovementFilters) => void;
  forgetAccount: (accountId: string) => void;
};
const defaults = (): Preferences => ({ section: 'accounts', accountId: '', filters: {} });
const identifier = (value: unknown): value is string =>
  typeof value === 'string' && /^[a-zA-Z0-9_-]{1,80}$/.test(value);
function date(value: unknown): value is string {
  if (value === '') return true;
  if (typeof value !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const parsed = new Date(`${value}T00:00:00Z`);
  return Number.isFinite(parsed.getTime()) && parsed.toISOString().slice(0, 10) === value;
}
function validate(value: unknown): Preferences {
  const result = defaults();
  if (!value || typeof value !== 'object') return result;
  const input = value as Record<string, unknown>;
  if (['accounts', 'persons', 'groups', 'imports', 'movements', 'reports'].includes(String(input.section)))
    result.section = input.section as Section;
  if (identifier(input.accountId)) result.accountId = input.accountId;
  if (input.filters && typeof input.filters === 'object') {
    for (const [id, candidate] of Object.entries(input.filters).slice(-50)) {
      if (
        !identifier(id) ||
        ['__proto__', 'constructor', 'prototype'].includes(id) ||
        !candidate ||
        typeof candidate !== 'object'
      )
        continue;
      const f = candidate as Record<string, unknown>;
      if (['BOOKING', 'VALUE', 'OPERATION'].includes(String(f.kind)) && date(f.from) && date(f.to)) {
        result.filters[id] = { kind: f.kind as DateKind, from: f.from, to: f.to };
      }
    }
  }
  return result;
}

// Browser storage is optional and untrusted. Neither auth nor API objects belong here.
const browserStorage: StateStorage = {
  getItem: (name) => {
    try {
      const raw = localStorage.getItem(name);
      JSON.parse(raw ?? 'null');
      return raw;
    } catch {
      return null;
    }
  },
  setItem: (name, value) => {
    try {
      localStorage.setItem(name, value);
    } catch {
      /* Continue in memory. */
    }
  },
  removeItem: (name) => {
    try {
      localStorage.removeItem(name);
    } catch {
      /* Storage may be disabled. */
    }
  },
};
export function createUiPreferences(familyId: string, username: string, storage: StateStorage = browserStorage) {
  return createStore<Store>()(
    persist(
      (set) => ({
        ...defaults(),
        setSection: (section) => set({ section }),
        setAccount: (accountId) => set({ accountId }),
        forgetAccount: (accountId) =>
          set((state) => {
            const filters = { ...state.filters };
            delete filters[accountId];
            return { filters, accountId: state.accountId === accountId ? '' : state.accountId };
          }),
        setFilters: (accountId, filters) =>
          set((state) => ({ filters: validate({ filters: { ...state.filters, [accountId]: filters } }).filters })),
      }),
      {
        name: `musina-ui:v1:${encodeURIComponent(familyId)}:${encodeURIComponent(username)}`,
        version: 1,
        storage: createJSONStorage(() => storage),
        partialize: ({ section, accountId, filters }) => ({ section, accountId, filters }),
        migrate: () => defaults(),
        merge: (saved, current) => ({ ...current, ...validate(saved) }),
      },
    ),
  );
}
const Context = createContext<ReturnType<typeof createUiPreferences> | null>(null);
export function UiPreferencesProvider({
  familyId,
  username,
  children,
}: {
  familyId: string;
  username: string;
  children: ReactNode;
}) {
  const [store] = useState(() => createUiPreferences(familyId, username));
  return <Context.Provider value={store}>{children}</Context.Provider>;
}
export function useUiPreferences<T>(selector: (state: Store) => T): T {
  const store = useContext(Context);
  if (!store) throw new Error('Provider preferenze UI mancante');
  return useStore(store, selector);
}
