type Name =
  | 'accounts'
  | 'persons'
  | 'groups'
  | 'imports'
  | 'movements'
  | 'menu'
  | 'close'
  | 'refresh'
  | 'logout'
  | 'trash'
  | 'plus'
  | 'reports'
  | 'chevronLeft'
  | 'chevronRight';

const paths: Record<Name, string> = {
  trash: 'M3 6h18 M9 6V3h6v3 M5 6l1 15h12l1-15 M10 10v7 M14 10v7',
  plus: 'M12 5v14 M5 12h14',
  reports: 'M4 20V10 M10 20V4 M16 20v-7 M22 20H2',
  chevronLeft: 'M15 6l-6 6 6 6',
  chevronRight: 'M9 6l6 6-6 6',
  accounts: 'M3 7h18v13H3z M3 7V4h15v3 M16 12h5v4h-5z',
  persons:
    'M16 20v-2a4 4 0 0 0-4-4H7a4 4 0 0 0-4 4v2 M15 4a4 4 0 0 1 0 8 M21 20v-2a4 4 0 0 0-3-3.87 M13 7a4 4 0 1 1-8 0 4 4 0 0 1 8 0',
  groups: 'M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z',
  imports: 'M12 3v12 M7 10l5 5 5-5 M4 16v5h16v-5',
  movements: 'M4 7h16 M16 3l4 4-4 4 M20 17H4 M8 13l-4 4 4 4',
  menu: 'M4 6h16 M4 12h16 M4 18h16',
  close: 'M6 6l12 12 M6 18L18 6',
  refresh: 'M20 7v5h-5 M4 17v-5h5 M6.1 7a7 7 0 0 1 11.6-1L20 9 M4 15l2.3 3A7 7 0 0 0 18 17',
  logout: 'M9 4H4v16h5 M14 8l4 4-4 4 M8 12h12',
};

export function Icon({ name }: { name: Name }) {
  return (
    <svg
      className="icon"
      width="22"
      height="22"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.7"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      focusable="false"
    >
      <path d={paths[name]} />
    </svg>
  );
}
