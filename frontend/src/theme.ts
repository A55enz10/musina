import { createTheme } from '@mui/material/styles';
import { itIT } from '@mui/material/locale';
import { palette } from './palette';

export const theme = createTheme(
  {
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
    typography: {
      fontFamily: 'system-ui, -apple-system, "Segoe UI", sans-serif',
      button: { textTransform: 'none', fontWeight: 650 },
    },
    shape: { borderRadius: 8 },
    components: {
      MuiButton: {
        defaultProps: { disableElevation: true, disableRipple: true },
        styleOverrides: { root: { minHeight: 40, fontWeight: 600 } },
      },
      MuiTextField: { defaultProps: { size: 'small', variant: 'outlined' } },
      MuiDialog: { styleOverrides: { paper: { borderRadius: 14 } } },
      MuiDialogTitle: { styleOverrides: { root: { fontSize: 18, fontWeight: 650, paddingBottom: 8 } } },
      MuiDialogActions: { styleOverrides: { root: { padding: '12px 24px 20px' } } },
      MuiPaper: { styleOverrides: { outlined: { borderColor: '#e6ebe4' } } },
    },
  },
  itIT,
);
