import type { EnvironmentSnapshot } from '../environment/layout';
export interface Video {
  id: string; siteKey: string; vodId: string; title: string; pic: string; remark: string; subtitle: string;
  searchSources?: Video[]; sourceCount?: number; netdisk?: boolean;
  content?: string; positionMs?: number; durationMs?: number; cid?: number; key?: string;
}
export interface Channel { id: string; name: string }
export interface Listing { items: Video[]; channels?: Channel[]; page?: number; pageCount?: number; hasMore?: boolean }
export interface SearchSnapshot extends Listing {
  sessionId: string; keyword: string; completed: boolean; revision?: number;
  progress: { finished: number; total: number; failed: number; discovering: boolean };
}
export interface Source { id: string; name: string; episodes: { id: string; name: string }[] }
export interface Detail { video: Video; sources: Source[]; favorite: boolean }
export interface Bootstrap {
  ready?: boolean; error?: string; environment: EnvironmentSnapshot; version: string; versionCode: number; channels: Channel[];
  settings: Record<string, unknown>; config: Record<string, unknown>;
}
export interface ResourceStatus { running: boolean; lastUpdated: number; lastResult: string; intervalDays: number; autoEnabled: boolean }
export function isSearchSnapshot(value: unknown): value is SearchSnapshot {
  if (!value || typeof value !== 'object') return false;
  const v = value as Partial<SearchSnapshot>;
  return typeof v.sessionId === 'string' && typeof v.keyword === 'string' && Array.isArray(v.items)
    && typeof v.completed === 'boolean' && Boolean(v.progress && typeof v.progress.finished === 'number' && typeof v.progress.total === 'number');
}
export function newerSearch(current: SearchSnapshot | null, incoming: SearchSnapshot, sessionId: string, keyword: string): SearchSnapshot | null {
  if (incoming.sessionId !== sessionId || incoming.keyword !== keyword) return current;
  if (current && current.sessionId === sessionId && (incoming.revision ?? 0) < (current.revision ?? 0)) return current;
  return incoming;
}
