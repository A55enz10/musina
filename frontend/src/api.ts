export type Connection = {
  message: string;
  username: string;
  familyId: string;
  familyName: string;
  role: 'MEMBER' | 'ADMIN';
};

export class ApiError extends Error {
  constructor(public readonly status: number, message: string) { super(message); }
}

async function ensureSuccess(response: Response): Promise<Response> {
  if (!response.ok) {
    let message = response.status === 401 ? 'Credenziali non valide o sessione scaduta.'
      : response.status === 429 ? 'Troppi tentativi. Riprova più tardi.'
      : 'Operazione non riuscita. Riprova.';
    if ([400, 404, 409, 413].includes(response.status)) {
      try {
        const body: unknown = await response.json();
        if (body && typeof body === 'object' && 'message' in body && typeof body.message === 'string')
          message = body.message.slice(0, 250);
      } catch { /* Mantiene il messaggio generico per risposte non JSON. */ }
    }
    throw new ApiError(response.status, message);
  }
  return response;
}

async function csrf(): Promise<{ token: string; headerName: string }> {
  return (await ensureSuccess(await fetch('/api/auth/csrf', { credentials: 'same-origin', cache: 'no-store' }))).json();
}

export async function connection(): Promise<Connection> {
  return (await ensureSuccess(await fetch('/api/connection', { credentials: 'same-origin', cache: 'no-store' }))).json();
}

export async function login(username: string, password: string): Promise<void> {
  const token = await csrf();
  await ensureSuccess(await fetch('/api/auth/login', {
    method: 'POST', credentials: 'same-origin',
    headers: { [token.headerName]: token.token, 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ username, password }),
  }));
}

export async function logout(): Promise<void> {
  const token = await csrf();
  await ensureSuccess(await fetch('/api/auth/logout', {
    method: 'POST', credentials: 'same-origin', headers: { [token.headerName]: token.token },
  }));
}

export type Person = { id: string; name: string; archived: boolean };
export type Account = { id: string; name: string; ownershipType: 'PERSONAL' | 'JOINT'; ownerIds: string[]; currency: 'EUR'; archived: boolean };
export type Group = { id: string; name: string; archived: boolean; personIds: string[]; accountIds: string[]; effectiveAccounts: Account[] };
export type PersonInput = Omit<Person, 'id'>;
export type AccountInput = Omit<Account, 'id' | 'currency'>;
export type GroupInput = Omit<Group, 'id' | 'effectiveAccounts'>;

async function read<T>(path: string): Promise<T> {
  return (await ensureSuccess(await fetch(`/api/${path}`, { credentials: 'same-origin', cache: 'no-store' }))).json();
}
async function write<T>(path: string, method: 'POST' | 'PUT', body: unknown): Promise<T> {
  const token = await csrf();
  return (await ensureSuccess(await fetch(`/api/${path}`, {
    method, credentials: 'same-origin',
    headers: { [token.headerName]: token.token, 'Content-Type': 'application/json' }, body: JSON.stringify(body),
  }))).json();
}
export const listPersons = () => read<Person[]>('persons');
export const listAccounts = () => read<Account[]>('accounts');
export const listGroups = () => read<Group[]>('groups');
export const savePerson = (id: string | undefined, input: PersonInput) => write<Person>(id ? `persons/${id}` : 'persons', id ? 'PUT' : 'POST', input);
export const saveAccount = (id: string | undefined, input: AccountInput) => write<Account>(id ? `accounts/${id}` : 'accounts', id ? 'PUT' : 'POST', input);
export const saveGroup = (id: string | undefined, input: GroupInput) => write<Group>(id ? `groups/${id}` : 'groups', id ? 'PUT' : 'POST', input);
export async function deleteDirectoryItem(type: 'accounts' | 'persons' | 'groups', id: string): Promise<void> {
  const token = await csrf();
  await ensureSuccess(await fetch(`/api/${type}/${encodeURIComponent(id)}`, {
    method: 'DELETE', credentials: 'same-origin', headers: { [token.headerName]: token.token },
  }));
}
export const previewGroup = (personIds: string[], accountIds: string[]) => write<Account[]>('groups/preview', 'POST', { personIds, accountIds });

export type DateKind = 'BOOKING' | 'VALUE' | 'OPERATION';
export type Importer = { id: string; name: string; version: string; extension: string; dateKinds: DateKind[] };
export type ImportRow = { position: number; location: string; status: 'VALID' | 'INFO' | 'ERROR'; bookingDate: string | null; valueDate: string | null; operationDate: string | null; description: string; amount: string | null; message: string; source: Record<string, string> };
export type ImportBatch = { id: string; accountId: string; importerId: string; status: 'PREVIEW' | 'CONFIRMED'; version: number; createdAt: string; validRows: number; infoRows: number; errorRows: number; rows: ImportRow[] };
export type Movement = { id: string; bookingDate: string | null; valueDate: string | null; operationDate: string | null; description: string; amount: string; currency: string; classification: string; importId: string };
export type MovementPage = { items: Movement[]; total: number; missingDate: number; page: number; size: number };
export const listImporters = () => read<Importer[]>('importers');
export const listImports = (accountId?: string) => read<ImportBatch[]>(`imports${accountId ? `?accountId=${encodeURIComponent(accountId)}` : ''}`);
export const getImport = (id: string) => read<ImportBatch>(`imports/${id}`);
export const confirmImport = (id: string, version: number) => write<ImportBatch>(`imports/${id}/confirm`, 'POST', { version, accountConfirmed: true, categoriesRequired: true });
export type RowCategory = { position: number; row: ImportRow; merchant: string | null; categoryId: string | null; categoryName: string | null; version: number; automatic: boolean; refinementRequired?: boolean };
export const listRowCategories = (id: string) => read<RowCategory[]>(`imports/${id}/categories`);
export const resolveRowCategories = (id: string) => write<RowCategory[]>(`imports/${id}/categories/resolve`, 'POST', {});
export type SimilarOccurrences = { count: number };
const keywordQuery = (keywords?: string) => keywords ? `?${new URLSearchParams({ keywords })}` : '';
export const similarRowOccurrences = (batch: string, position: number, keywords?: string) => read<SimilarOccurrences>(`imports/${encodeURIComponent(batch)}/rows/${position}/similar${keywordQuery(keywords)}`);
export const assignSimilarRowCategories = (batch: string, position: number, version: number, categoryId: string, expectedCount: number, keywords?: string) =>
  write<SimilarOccurrences>(`imports/${encodeURIComponent(batch)}/rows/${position}/category/similar`, 'POST', { version, categoryId, expectedCount, keywords });
export const similarMovementOccurrences = (account: string, movement: string, keywords?: string) => read<SimilarOccurrences>(`accounts/${encodeURIComponent(account)}/movements/${encodeURIComponent(movement)}/similar${keywordQuery(keywords)}`);
export const assignSimilarMovementCategories = (account: string, movement: string, version: number, categoryId: string, expectedCount: number, keywords?: string) =>
  write<SimilarOccurrences>(`accounts/${encodeURIComponent(account)}/movements/${encodeURIComponent(movement)}/merchant-category/similar`, 'POST', { version, categoryId, expectedCount, keywords });
export async function assignRowCategory(batch: string, position: number, version: number, categoryId: string | null, rememberMerchant: boolean) {
  const token = await csrf();
  await ensureSuccess(await fetch(`/api/imports/${encodeURIComponent(batch)}/rows/${position}/category`, {
    method: 'PUT', credentials: 'same-origin', headers: { [token.headerName]: token.token, 'Content-Type': 'application/json' }, body: JSON.stringify({ version, categoryId, rememberMerchant }),
  }));
}
export async function uploadImport(accountId: string, importerId: string, file: File): Promise<ImportBatch> {
  const token = await csrf(); const body = new FormData(); body.set('file', file); body.set('importerId', importerId);
  return (await ensureSuccess(await fetch(`/api/accounts/${accountId}/imports`, { method: 'POST', credentials: 'same-origin', headers: { [token.headerName]: token.token }, body }))).json();
}
export async function deleteImport(id: string): Promise<void> {
  const token = await csrf();
  await ensureSuccess(await fetch(`/api/imports/${id}`, { method: 'DELETE', credentials: 'same-origin', headers: { [token.headerName]: token.token } }));
}
export const listMovements = (accountId: string, params: URLSearchParams) => read<MovementPage>(`accounts/${accountId}/movements?${params}`);
export type MovementDirection = 'ALL' | 'INCOMING' | 'OUTGOING';
export type BankOperationType = 'POS' | 'SEPA' | 'WITHDRAWAL' | 'TRANSFER' | 'FEES' | 'CARD' | 'INTERNAL_TRANSFER' | 'TOP_UP' | 'TAX' | 'INSTALLMENT' | 'UNKNOWN';
export type AccountActivityItem = { id: string; date: string; dateKind: DateKind; amount: string; currency: string; cause: string | null; description: string; operationType?: BankOperationType;
  operationTypeSource?: 'AUTOMATIC' | 'MANUAL'; operationTypeVersion?: number; manualOperationType?: BankOperationType | null;
  merchantCategoryId?: string | null; merchantCategoryName?: string | null; merchantCategoryVersion?: number; sourceMerchantCategory?: string | null; merchant?: string | null; categoryAutomatic?: boolean; baseCategory?: string | null; refinementRequired?: boolean };
export type MerchantCategory = { id: string; name: string; macrocategory?: string | null; subcategory?: string | null; parentId?: string | null; archived?: boolean };
export type MerchantFilter = { id: string | null; name: string; baseCategory?: string | null };
export const listMerchantCategories = (includeArchived = false) => read<MerchantCategory[]>(`merchant-categories?includeArchived=${includeArchived}`);
export const createMerchantCategory = (name: string, parentId: string | null = null) => write<MerchantCategory>('merchant-categories', 'POST', { name, parentId });
export async function removeMerchantCategory(id: string) {
  const token = await csrf();
  await ensureSuccess(await fetch(`/api/merchant-categories/${encodeURIComponent(id)}`, { method: 'DELETE', credentials: 'same-origin', headers: { [token.headerName]: token.token } }));
}
export async function assignMerchantCategory(account: string, movement: string, version: number, categoryId: string | null, rememberMerchant = false) {
  const token = await csrf();
  await ensureSuccess(await fetch(`/api/accounts/${encodeURIComponent(account)}/movements/${encodeURIComponent(movement)}/merchant-category`, {
    method: 'PUT', credentials: 'same-origin', headers: { [token.headerName]: token.token, 'Content-Type': 'application/json' }, body: JSON.stringify({ version, categoryId, rememberMerchant }),
  }));
}
export async function classifyOperationType(accountId: string, movementId: string, version: number, operationType: BankOperationType | null): Promise<void> {
  const token = await csrf();
  await ensureSuccess(await fetch(`/api/accounts/${encodeURIComponent(accountId)}/movements/${encodeURIComponent(movementId)}/operation-type`, {
    method: 'PUT', credentials: 'same-origin', headers: { [token.headerName]: token.token, 'Content-Type': 'application/json' },
    body: JSON.stringify({ version, automatic: operationType === null, operationType }),
  }));
}
export type AccountActivityPage = { items: AccountActivityItem[]; total: number; page: number; size: number };
export type ActivityPeriod = { from: string; to: string; dateKind: DateKind };
export async function listAccountActivity(id: string, direction: MovementDirection, page: number, signal?: AbortSignal, period?: ActivityPeriod, operationType?: BankOperationType, merchant?: MerchantFilter): Promise<AccountActivityPage> {
  const params = new URLSearchParams({ direction, page: String(page), size: '50' });
  if (period) { params.set('from', period.from); params.set('to', period.to); params.set('dateKind', period.dateKind); }
  if (operationType) params.set('operationType', operationType);
  if (merchant?.baseCategory) params.set('baseCategory', merchant.baseCategory);
  else if (merchant) params.set(merchant.id === null ? 'uncategorized' : 'merchantCategoryId', merchant.id ?? 'true');
  return (await ensureSuccess(await fetch(`/api/accounts/${encodeURIComponent(id)}/activity?${params}`, {
    credentials: 'same-origin', cache: 'no-store', signal,
  }))).json();
}

export type SummarySlice = { type?: BankOperationType; label: string; amount: string; weight: number };
export type MerchantSlice = SummarySlice & { operationType: BankOperationType | null; categoryId: string | null; baseCategory?: string | null };
export type PeriodSummary = { from: string; to: string; dateKind: DateKind; availableDateKinds: DateKind[];
  accounts: { id: string; name: string; archived: boolean; missingDate: number }[]; movementCount: number; missingDate: number;
  incoming: string; outgoing: string; net: string; outgoingSlices: SummarySlice[]; merchantCategorySlices?: MerchantSlice[] };
export const getSummary = (type: 'accounts' | 'groups', id: string, params: URLSearchParams) => read<PeriodSummary>(`${type}/${id}/summary?${params}`);
