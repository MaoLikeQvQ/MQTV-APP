import { describe, expect, it } from 'vitest';
import { resolveLayout, type EnvironmentSnapshot } from './layout';

function environment(patch: Partial<EnvironmentSnapshot> = {}): EnvironmentSnapshot {
  return {
    revision: 1, deviceProfile: 'phone', displayOverride: 'auto',
    windowWidthDp: 390, windowHeightDp: 844,
    contentWidthCssPx: 390, contentHeightCssPx: 844,
    orientation: 'portrait', insetsCssPx: { top: 0, right: 0, bottom: 0, left: 0 },
    inputs: ['touch'], activeInput: 'touch', fontScale: 1, reducedMotion: false,
    ...patch,
  };
}

describe('resolveLayout', () => {
  it('keeps a landscape phone in phone mode, including with a keyboard', () => {
    expect(resolveLayout(environment({ contentWidthCssPx: 960, contentHeightCssPx: 540,
      orientation: 'landscape', inputs: ['touch', 'keyboard'], activeInput: 'keyboard' }))).toBe('phone');
  });
  it.each([
    [599, 900, 'tablet-compact'], [600, 900, 'tablet-compact'],
    [839, 900, 'tablet-compact'], [840, 480, 'tablet-wide'],
    [840, 479, 'tablet-compact'], [1200, 800, 'tablet-wide'],
  ] as const)('resolves tablet content %s × %s to %s', (width, height, expected) => {
    expect(resolveLayout(environment({ deviceProfile: 'tablet',
      contentWidthCssPx: width, contentHeightCssPx: height }))).toBe(expected);
  });
  it('uses measured CSS dimensions rather than physical window dp', () => {
    expect(resolveLayout(environment({ deviceProfile: 'tablet', windowWidthDp: 1200,
      contentWidthCssPx: 550 }))).toBe('tablet-compact');
  });
  it('honors a phone override on a tablet', () => {
    expect(resolveLayout(environment({ deviceProfile: 'tablet', displayOverride: 'phone',
      contentWidthCssPx: 1200, contentHeightCssPx: 800 }))).toBe('phone');
  });
  it('allows a tablet override on a phone', () => {
    expect(resolveLayout(environment({ displayOverride: 'tablet',
      contentWidthCssPx: 1000, contentHeightCssPx: 700 }))).toBe('tablet-wide');
  });
  it('honors an explicit mobile override on a TV', () => {
    expect(resolveLayout(environment({ deviceProfile: 'tv', displayOverride: 'phone' }))).toBe('phone');
  });
  it('supports an explicit TV display override', () => {
    expect(resolveLayout(environment({ displayOverride: 'tv' }))).toBe('legacy-tv');
  });
});
