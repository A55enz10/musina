import { createTheme } from '@mui/material/styles';
import { itIT } from '@mui/material/locale';
import { palette } from './palette';

export const theme = createTheme({
  palette: {
    primary: { main: palette.primary, contrastText: palette.background },
    secondary: { main: palette.secondary, contrastText: palette.text },
    background: { default: palette.background, paper: '#ffffff' },
    text: { primary: palette.text, secondary: palette.muted },
    divider: palette.line,
    error: { main: palette.error },
    success: { main: palette.primary },
    info: { main: palette.primary },
    warning: { main: palette.accent, contrastText: palette.text },
  },
  typography: { fontFamily: 'system-ui, -apple-system, "Segoe UI", sans-serif', button: { textTransform: 'none', fontWeight: 650 } },
  shape: { borderRadius: 10 },
  components: { MuiButton: { defaultProps: { disableElevation: true, disableRipple: true }, styleOverrides: { root: { minHeight: 44 } } }, MuiTextField: { defaultProps: { size: 'small', variant: 'outlined' } } },
}, itIT);
