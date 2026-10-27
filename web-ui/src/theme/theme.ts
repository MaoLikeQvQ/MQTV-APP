import { createTheme } from '@mui/material/styles';

// Match the current mobile Cinema theme; visible dimensions are owned by each screen.
export const theme = createTheme({
  palette: {
    primary: { main: '#775c63' },
    background: { default: '#fcfcfb', paper: '#ffffff' },
    text: { primary: '#373534', secondary: '#6f6c6b' },
    divider: '#e8e6e4',
  },
  shape: { borderRadius: 4 },
  typography: {
    fontFamily: 'Roboto, "Noto Sans", "Noto Sans CJK SC", "PingFang SC", "Microsoft YaHei", sans-serif',
    button: { textTransform: 'none', fontWeight: 500 },
    h1: { fontSize: 20, fontWeight: 500 },
    h2: { fontSize: 18, fontWeight: 500 },
    body1: { fontSize: 14, lineHeight: 1.6 },
  },
  components: {
    MuiButton: { defaultProps: { disableElevation: true }, styleOverrides: { root: { minHeight: 36 } } },
    MuiIconButton: { styleOverrides: { root: { width: 48, height: 48, borderRadius: 4 } } },
    MuiTab: { styleOverrides: { root: { minHeight: 28, padding: '4px 16px', fontSize: 14 } } },
    MuiTabs: { styleOverrides: { root: { minHeight: 28 } } },
    MuiDialog: { styleOverrides: { paper: { borderRadius: 4, maxHeight: 'calc(100% - 32px)', margin: 16 } } },
    MuiDialogTitle: { styleOverrides: { root: { fontSize: 16, fontWeight: 500 } } },
    MuiButtonBase: { styleOverrides: { root: { borderRadius: 4 } } },
  },
});
