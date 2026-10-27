import type { EnvironmentSnapshot } from './layout';

/** Keeps mobile grid/navigation rules; preview playback splits only in landscape. */
export function legacyPresentation(environment: EnvironmentSnapshot) {
  const landscape = environment.orientation === 'landscape';
  const tablet = environment.deviceProfile === 'tablet'
    && Math.min(environment.contentWidthCssPx, environment.contentHeightCssPx) >= 600;
  return {
    rail: landscape,
    posterColumns: (landscape ? 5 : 3) + (tablet ? 1 : 0),
    searchColumns: landscape ? (environment.contentWidthCssPx >= 1000 ? 3 : 2) : 3,
    detailSplit: landscape,
  };
}
