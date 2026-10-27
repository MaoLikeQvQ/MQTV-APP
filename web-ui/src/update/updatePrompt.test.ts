import { describe, expect, it } from 'vitest';
import { readUpdatePromptState } from './updatePrompt';

describe('update prompt native state', () => {
  const valid = {
    currentVersion: '6.0.1',
    targetVersion: '6.0.2',
    notes: '修复若干问题',
    downloading: false,
    progress: 0,
  };

  it('preserves valid version and release-note fields', () => {
    expect(readUpdatePromptState(valid)).toEqual(valid);
  });

  it('rejects a missing or blank version field', () => {
    expect(readUpdatePromptState({ ...valid, currentVersion: '' })).toBeNull();
    expect(readUpdatePromptState({ targetVersion: '6.0.2' })).toBeNull();
  });

  it('normalizes absent or non-string notes to an empty string', () => {
    expect(readUpdatePromptState({ ...valid, notes: undefined })?.notes).toBe('');
    expect(readUpdatePromptState({ ...valid, notes: { unsafe: true } })?.notes).toBe('');
  });

  it('rejects malformed progress and download state', () => {
    expect(readUpdatePromptState({ ...valid, progress: Number.NaN })).toBeNull();
    expect(readUpdatePromptState({ ...valid, progress: '50' })).toBeNull();
    expect(readUpdatePromptState({ ...valid, downloading: 'true' })).toBeNull();
  });

  it('clamps determinate progress to the visible 0–100 range', () => {
    expect(readUpdatePromptState({ ...valid, downloading: true, progress: -8 })?.progress).toBe(0);
    expect(readUpdatePromptState({ ...valid, downloading: true, progress: 130 })?.progress).toBe(100);
  });

  it('preserves -1 for an indeterminate download', () => {
    expect(readUpdatePromptState({ ...valid, downloading: true, progress: -1 })?.progress).toBe(-1);
  });
});
