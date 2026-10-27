import { describe, expect, it } from 'vitest';
import { readNativePlayerState, timeLabelMs, type NativePlayerState } from './nativePlayer';

const state: NativePlayerState = {
  revision: 3, title: '原生影片', episodeTitle: '第2集', playing: false, playWhenReady: false,
  positionMs: 2000, durationMs: 20000, speed: 1.5, fullscreen: true, buffering: false, networkSpeed: '', error: '',
  canSeek: true, canPrevious: true, canNext: false,
  episodes: [{ id: 'e2', name: '第2集', selected: true }],
  sources: [{ id: 's1', name: '真实线路', selected: true, enabled: true }],
};

describe('native playback state boundary', () => {
  it('preserves the native identities, lists and selected states', () => {
    expect(readNativePlayerState(state)).toEqual(state);
  });
  it('rejects malformed revisions and list records instead of supplying fixture data', () => {
    expect(readNativePlayerState(null)).toBeNull();
    expect(readNativePlayerState({ ...state, revision: -1 })).toBeNull();
    expect(readNativePlayerState({ ...state, episodes: [{ name: 'missing identity' }] })).toBeNull();
    expect(readNativePlayerState({ ...state, sources: [{ id: 's', name: 'x', selected: true }] })).toBeNull();
  });
  it('disables seeking with unknown duration and clamps invalid positions', () => {
    expect(readNativePlayerState({ ...state, durationMs: NaN, positionMs: Infinity })).toMatchObject({ durationMs: 0, positionMs: 0, canSeek: false });
    expect(readNativePlayerState({ ...state, durationMs: -1 })).toMatchObject({ durationMs: 0, positionMs: 0, canSeek: false });
    expect(readNativePlayerState({ ...state, positionMs: -900 })).toMatchObject({ positionMs: 0 });
    expect(readNativePlayerState({ ...state, positionMs: 30000 })).toMatchObject({ positionMs: 20000 });
  });
  it('preserves measured speed and accepts hosts without a speed sample', () => {
    expect(readNativePlayerState({ ...state, networkSpeed: '1.2 MB/s' })?.networkSpeed).toBe('1.2 MB/s');
    expect(readNativePlayerState({ ...state, networkSpeed: undefined })?.networkSpeed).toBe('');
  });
  it('keeps pause actionable while buffering with playback requested', () => {
    expect(readNativePlayerState({ ...state, buffering: true, playing: false, playWhenReady: true }))
      .toMatchObject({ playing: false, playWhenReady: true });
    expect(readNativePlayerState({ ...state, playWhenReady: undefined, playing: true })?.playWhenReady).toBe(true);
  });
  it('formats native milliseconds without NaN, including durations over an hour', () => {
    expect(timeLabelMs(65_000)).toBe('01:05');
    expect(timeLabelMs(3_666_000)).toBe('61:06');
    expect(timeLabelMs(NaN)).toBe('00:00');
  });
});
