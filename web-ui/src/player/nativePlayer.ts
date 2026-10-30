export interface PlayerOption {id: string; name: string; selected: boolean; enabled: boolean}

export interface NativePlayerState {
  live?: boolean;
  externalPlayback?: boolean;
  detail?: {remark: string; content: string; favorite: boolean; deviceProfile: 'phone' | 'tablet'; scanning?: boolean; scanError?: string};
  rotateSupported?: boolean;
  favorite?: boolean;
  invert?: boolean;
  across?: boolean;
  autoChange?: boolean;
  epg?: PlayerOption[];
  liveGroups?: PlayerOption[];
  search?: {kind: string; status: string; items: {id: string; name: string}[]};
  castSupported?: boolean;
  castStatus?: string;
  castDevices?: PlayerOption[];
  options?: {danmakus?: PlayerOption[]; danmakuVisible?: boolean; chapters?: PlayerOption[]; editions?: PlayerOption[]; parses?: PlayerOption[]; qualities?: PlayerOption[]; engine?: number};
  tracks?: {id: string; name: string; type: number; selected: boolean; enabled: boolean}[];
  scaleName?: string;
  openingMs?: number;
  endingMs?: number;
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
  sources: { netdisk?: boolean; id: string; name: string; selected: boolean; enabled: boolean }[];
}

export type NativePlayerCommand =
  | { action: 'ready' | 'play' | 'pause' | 'previous' | 'next' | 'fullscreen' | 'exitFullscreen' | 'settings' | 'scale' | 'opening' | 'ending' | 'resetOpening' | 'resetEnding' }
  | { action: 'seek' | 'speed'; value: number }
  | { action: 'episode' | 'source'; id: string; revision: number }
  | { action: 'danmakuVisible'; enabled: boolean }
  | { action: 'subtitleSearch' | 'danmakuSearch'; keyword: string }
  | { action: 'searchSelect'; id: string }
  | { action: 'chooseSubtitle' | 'chooseDanmaku' }
  | { action: 'liveFavorite' | 'liveInvert' | 'liveAcross' | 'liveAutoChange' }
  | { action: 'liveEpg' | 'liveGroup'; id: string; revision: number }
  | { action: 'favorite' | 'detailBack' }
  | { action: 'detailPanel'; open: boolean }
  | { action: 'viewport'; x: number; y: number; width: number; height: number; viewportWidth: number; viewportHeight: number }
  | { action: 'rotate' }
  | { action: 'castDiscover' }
  | { action: 'cast'; id: string }
  | { action: 'track' | 'chapter' | 'edition' | 'parse' | 'quality' | 'danmaku'; id: string }
  | { action: 'engine'; value: number }
  | { action: 'decode' | 'replay' | 'refresh' }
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
  const option = (item: unknown) => record(item) && typeof item.id === 'string' && typeof item.name === 'string'
    && typeof item.selected === 'boolean' && typeof item.enabled === 'boolean';
  if (value.detail !== undefined && (!record(value.detail) || typeof value.detail.remark !== 'string' || typeof value.detail.content !== 'string'
    || typeof value.detail.favorite !== 'boolean' || !['phone', 'tablet'].includes(String(value.detail.deviceProfile))
    || (value.detail.scanning !== undefined && typeof value.detail.scanning !== 'boolean')
    || (value.detail.scanError !== undefined && typeof value.detail.scanError !== 'string'))) return null;
  if (value.externalPlayback !== undefined && typeof value.externalPlayback !== 'boolean') return null;
  if (value.live !== undefined && typeof value.live !== 'boolean') return null;
  if (value.liveGroups !== undefined && (!Array.isArray(value.liveGroups) || !value.liveGroups.every(option))) return null;
  if (value.epg !== undefined && (!Array.isArray(value.epg) || !value.epg.every(option))) return null;
  if (value.tracks !== undefined && (!Array.isArray(value.tracks) || !value.tracks.every(item => option(item) && record(item) && Number.isSafeInteger(item.type)))) return null;
  if (value.options !== undefined) {
    if (!record(value.options)) return null;
    for (const key of ['chapters', 'editions', 'parses', 'qualities', 'danmakus']) {
      const items = value.options[key];
      if (items !== undefined && (!Array.isArray(items) || !items.every(option))) return null;
    }
    if (value.options.engine !== undefined && value.options.engine !== 0 && value.options.engine !== 1) return null;
  }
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
