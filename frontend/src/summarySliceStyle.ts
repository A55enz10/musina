import { palette } from './palette';
import type { BankOperationType, SummarySlice } from './api';

export const operationLabels: Record<BankOperationType, string> = {
  POS: 'Pagamenti POS', SEPA: 'Addebiti SEPA', WITHDRAWAL: 'Prelievi', TRANSFER: 'Bonifici', FEES: 'Commissioni e spese bancarie',
  CARD: 'Pagamenti con carta', INTERNAL_TRANSFER: 'Giroconti', TOP_UP: 'Ricariche', TAX: 'Imposte e tributi', INSTALLMENT: 'Rate e finanziamenti', UNKNOWN: 'Da classificare',
};
export function sliceOperationType(slice: SummarySlice): BankOperationType {
  return slice.type && Object.hasOwn(operationLabels, slice.type) ? slice.type : (Object.keys(operationLabels) as BankOperationType[]).find(type => operationLabels[type] === slice.label) ?? 'UNKNOWN';
}

const styles: Record<string, { color: string; className: string }> = {
  'Pagamenti POS': { color: palette.primary, className: 'summary-swatch-pos' },
  'Addebiti SEPA': { color: palette.secondary, className: 'summary-swatch-sepa' },
  'Prelievi': { color: palette.accent, className: 'summary-swatch-withdrawal' },
  'Bonifici': { color: '#4F8580', className: 'summary-swatch-transfer' },
  'Commissioni': { color: '#A36B18', className: 'summary-swatch-fees' },
  'Commissioni e spese bancarie': { color: '#A36B18', className: 'summary-swatch-fees' },
  'Pagamenti con carta': { color: '#55877B', className: 'summary-swatch-card' },
  'Giroconti': { color: '#5B747D', className: 'summary-swatch-internal-transfer' },
  'Ricariche': { color: '#91A36D', className: 'summary-swatch-top-up' },
  'Imposte e tributi': { color: '#B68545', className: 'summary-swatch-tax' },
  'Rate e finanziamenti': { color: '#416B63', className: 'summary-swatch-installment' },
};
export function summarySliceStyle(label: string) {
  return Object.hasOwn(styles, label) ? styles[label] : { color: '#748682', className: 'summary-swatch-unknown' };
}
