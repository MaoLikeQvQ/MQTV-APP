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
  it('rejects malformed optional settings instead of crashing the React controls', () => {
    expect(readNativePlayerState({ ...state, tracks: [{ id: 'x' }] })).toBeNull();
    expect(readNativePlayerState({ ...state, options: { chapters: 'bad' } })).toBeNull();
    expect(readNativePlayerState({ ...state, options: { engine: 9 } })).toBeNull();
  });
  it('accepts real live channel/EPG state and rejects malformed programme choices', () => {
    const live = { ...state, live: true, canSeek: false, durationMs: 0, epg: [{id: 'epg:0', name: '新闻', enabled: true, selected: false}] };
    expect(readNativePlayerState(live)).toMatchObject({live: true, canSeek: false, epg: live.epg});
    expect(readNativePlayerState({...live, live: 'yes'})).toBeNull();
    expect(readNativePlayerState({...live, epg: [{id: 'epg:0', name: '新闻'}]})).toBeNull();
  });
  it('validates embedded detail metadata before rendering the native playback page', () => {
    const detail = {remark: '更新至2集', content: '简介', favorite: true, deviceProfile: 'tablet'};
    expect(readNativePlayerState({...state, detail})).toMatchObject({detail});
    expect(readNativePlayerState({...state, detail: {...detail, deviceProfile: 'bad'}})).toBeNull();
    expect(readNativePlayerState({...state, detail: {...detail, favorite: 'yes'}})).toBeNull();
  });
  it('formats native milliseconds without NaN, including durations over an hour', () => {
    expect(timeLabelMs(65_000)).toBe('01:05');
    expect(timeLabelMs(3_666_000)).toBe('61:06');
    expect(timeLabelMs(NaN)).toBe('00:00');
  });
});
