import { describe, expect, it } from 'vitest';
import { registerNativeBack } from './nativeBack';

describe('native Android back dispatch', () => {
  it('consumes one back at the deepest active UI even when its listener registered before the page', () => {
    const events = new EventTarget();
    const calls: string[] = [];
    const panel = registerNativeBack(events, () => calls.push('panel'), 10);
    const page = registerNativeBack(events, () => calls.push('page'), 0);
    events.dispatchEvent(new Event('native-app-back'));
    expect(calls).toEqual(['panel']);
    panel();
    events.dispatchEvent(new Event('native-app-back'));
    expect(calls).toEqual(['panel', 'page']);
    page();
    events.dispatchEvent(new Event('native-app-back'));
    expect(calls).toEqual(['panel', 'page']);
  });
  it('prioritizes a modal over a tools panel and page', () => {
    const events = new EventTarget();
    const calls: string[] = [];
    const page = registerNativeBack(events, () => calls.push('page'), 0);
    const panel = registerNativeBack(events, () => calls.push('panel'), 10);
    const modal = registerNativeBack(events, () => calls.push('modal'), 20);
    events.dispatchEvent(new Event('native-app-back'));
    expect(calls).toEqual(['modal']);
    modal(); panel(); page();
  });
});
