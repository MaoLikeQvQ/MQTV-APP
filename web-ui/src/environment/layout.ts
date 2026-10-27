export type DeviceProfile = 'phone' | 'tablet' | 'tv';
export type InputKind = 'touch' | 'pointer' | 'keyboard' | 'dpad';
// TV overrides are deliberately unavailable until the TV phase.
export type DisplayOverride = 'auto' | 'phone' | 'tablet';
export interface EnvironmentSnapshot {
  revision: number;
  deviceProfile: DeviceProfile;
  displayOverride: DisplayOverride;
  windowWidthDp: number;
  windowHeightDp: number;
  contentWidthCssPx: number;
  contentHeightCssPx: number;
  orientation: 'portrait' | 'landscape';
  insetsCssPx: { top: number; right: number; bottom: number; left: number };
  inputs: InputKind[];
  activeInput: InputKind | null;
  fontScale: number;
  reducedMotion: boolean;
}
export type LayoutMode = 'phone' | 'tablet-compact' | 'tablet-wide' | 'legacy-tv';

export function resolveLayout(environment: EnvironmentSnapshot): LayoutMode {
  if (environment.deviceProfile === 'tv') return 'legacy-tv';
  const profile = environment.displayOverride === 'auto'
    ? environment.deviceProfile : environment.displayOverride;
  if (profile === 'phone') return 'phone';
  return environment.contentWidthCssPx >= 840 && environment.contentHeightCssPx >= 480
    ? 'tablet-wide' : 'tablet-compact';
}
