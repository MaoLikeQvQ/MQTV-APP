export interface NativePlayerState {
  revision: number;
  title: string;
  episodeTitle: string;
  playing: boolean;
  playWhenReady: boolean;
  positionMs: number;
  durationMs: number;
  speed: number;
  fullscreen: boolean;
  buffering: boolean;
  networkSpeed: string;
  gestureFeedback?: string;
  gestureSpeedActive?: boolean;
  error: string;
  canSeek: boolean;
  canPrevious: boolean;
  canNext: boolean;
  episodes: { id: string; name: string; selected: boolean }[];
  sources: { id: string; name: string; selected: boolean; enabled: boolean }[];
}

export type NativePlayerCommand =
  | { action: 'ready' | 'play' | 'pause' | 'previous' | 'next' | 'fullscreen' | 'exitFullscreen' | 'settings' }
  | { action: 'seek' | 'speed'; value: number }
  | { action: 'episode' | 'source'; id: string; revision: number }
  | { action: 'panel'; open: boolean }
  | { action: 'gestureSpeedStart' | 'gestureEnd' }
  | { action: 'gestureAdjust'; kind: 'volume' | 'brightness'; delta: number };

declare global {
  interface Window { NativePlayer?: { postMessage(message: string): void } }
}

function record(value: unknown): value is Record<string, unknown> {
  return Boolean(value) && typeof value === 'object';
}

/** Native values are authoritative. Invalid timing never reaches the slider. */
export function readNativePlayerState(value: unknown): NativePlayerState | null {
  if (!record(value) || !Number.isSafeInteger(value.revision) || Number(value.revision) < 0
    || typeof value.title !== 'string' || typeof value.episodeTitle !== 'string' || typeof value.error !== 'string'
    || !['playing', 'fullscreen', 'buffering', 'canSeek', 'canPrevious', 'canNext'].every(key => typeof value[key] === 'boolean')
    || !Array.isArray(value.episodes) || !Array.isArray(value.sources)) return null;
  if (!value.episodes.every(item => record(item) && typeof item.id === 'string' && typeof item.name === 'string' && typeof item.selected === 'boolean')
    || !value.sources.every(item => record(item) && typeof item.id === 'string' && typeof item.name === 'string' && typeof item.selected === 'boolean' && typeof item.enabled === 'boolean')) return null;
  const state = value as unknown as NativePlayerState;
  const durationMs = Number.isFinite(state.durationMs) && state.durationMs > 0 ? state.durationMs : 0;
  const positionMs = Number.isFinite(state.positionMs) ? Math.max(0, Math.min(state.positionMs, durationMs)) : 0;
  return { ...state, durationMs, positionMs, playWhenReady: typeof state.playWhenReady === 'boolean' ? state.playWhenReady : state.playing,
    networkSpeed: typeof state.networkSpeed === 'string' ? state.networkSpeed : '',
    speed: Number.isFinite(state.speed) && state.speed > 0 ? state.speed : 1,
    canSeek: state.canSeek && durationMs > 0 };
}

export function timeLabelMs(value: number) {
  const seconds = Math.floor(Math.max(0, Number.isFinite(value) ? value : 0) / 1000);
  const minutes = Math.floor(seconds / 60);
  return `${minutes.toString().padStart(2, '0')}:${(seconds % 60).toString().padStart(2, '0')}`;
}
