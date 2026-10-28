import { describe, expect, it } from 'vitest';
import { isSearchSnapshot, newerSearch, type SearchSnapshot } from './types';
const snapshot = (sessionId = 's', keyword = '新词', revision = 1): SearchSnapshot => ({ sessionId, keyword, revision,
  completed: false, items: [], progress: { finished: 1, total: 3, failed: 0, discovering: false } });
describe('production search snapshots', () => {
  it('rejects old sessions and keywords instead of overwriting a current search', () => {
    const current = snapshot();
    expect(newerSearch(current, snapshot('old'), 's', '新词')).toBe(current);
    expect(newerSearch(current, snapshot('s', '旧词'), 's', '新词')).toBe(current);
  });
  it('keeps newer streaming results when the initial request reply arrives later', () => {
    const current = snapshot('s', '新词', 3);
    expect(newerSearch(current, snapshot('s', '新词', 1), 's', '新词')).toBe(current);
    expect(newerSearch(current, snapshot('s', '新词', 4), 's', '新词')?.revision).toBe(4);
  });
  it('rejects malformed events', () => {
    expect(isSearchSnapshot(null)).toBe(false);
    expect(isSearchSnapshot({ items: [] })).toBe(false);
    expect(isSearchSnapshot(snapshot())).toBe(true);
  });
});
