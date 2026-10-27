export type UpdatePromptState = {
  currentVersion: string;
  targetVersion: string;
  notes: string;
  downloading: boolean;
  progress: number;
};

export function readUpdatePromptState(value: unknown): UpdatePromptState | null {
  if (!value || typeof value !== 'object' || Array.isArray(value)) return null;

  const state = value as Record<string, unknown>;
  if (typeof state.currentVersion !== 'string' || !state.currentVersion.trim()) return null;
  if (typeof state.targetVersion !== 'string' || !state.targetVersion.trim()) return null;
  if (typeof state.downloading !== 'boolean') return null;
  if (typeof state.progress !== 'number' || !Number.isFinite(state.progress)) return null;

  const progress = state.progress === -1 ? -1 : Math.max(0, Math.min(100, state.progress));
  return {
    currentVersion: state.currentVersion,
    targetVersion: state.targetVersion,
    notes: typeof state.notes === 'string' ? state.notes : '',
    downloading: state.downloading,
    progress,
  };
}
