import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { CssBaseline, ThemeProvider } from '@mui/material';
import { theme } from './theme/theme';
import { PreviewApp } from './app/PreviewApp';
import { NativePlayerApp } from './player/NativePlayerApp';
import { TvApp } from './tv/TvApp';
import { NativeUpdatePrompt } from './update/NativeUpdatePrompt';
import './theme/app.css';

const nativePlayer = new URLSearchParams(location.search).get('nativePlayer') === '1';
const nativeUpdate = new URLSearchParams(location.search).get('nativeUpdate') === '1';
const tvPreview = new URLSearchParams(location.search).get('device') === 'tv';
if (nativeUpdate) document.body.style.backgroundColor = 'transparent';
createRoot(document.getElementById('root')!).render(
  <StrictMode><ThemeProvider theme={theme}><CssBaseline />{nativePlayer ? <NativePlayerApp /> : nativeUpdate ? <NativeUpdatePrompt /> : tvPreview ? <TvApp /> : <PreviewApp />}</ThemeProvider></StrictMode>,
);
