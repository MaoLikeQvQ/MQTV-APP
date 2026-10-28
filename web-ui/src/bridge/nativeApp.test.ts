import { describe, expect, it, vi } from 'vitest';
import { NativeAppClient } from './nativeApp';

function harness() {
  const events = new EventTarget();
  const sent: Record<string, unknown>[] = [];
  const client = new NativeAppClient({ postMessage: message => sent.push(JSON.parse(message)) }, events);
  const respond = (detail: unknown) => events.dispatchEvent(new CustomEvent('native-app-response', { detail }));
  return { client, events, sent, respond };
}

describe('native application bridge', () => {
  it('correlates out-of-order replies and does not accept an unknown request', async () => {
    const { client, sent, respond } = harness();
    const first = client.request('home.load', { channel: 'a' });
    const second = client.request('home.load', { channel: 'b' });
    respond({ requestId: 'unknown', result: { items: ['wrong'] } });
    respond({ requestId: sent[1].requestId, result: { items: ['b'] } });
    respond({ requestId: sent[0].requestId, result: { items: ['a'] } });
    await expect(second).resolves.toEqual({ items: ['b'] });
    await expect(first).resolves.toEqual({ items: ['a'] });
    expect(sent[0].protocolVersion).toBe(1);
    client.close();
  });
  it('cancels locally and ignores a late reply', async () => {
    const { client, sent, respond } = harness();
    const controller = new AbortController();
    const request = client.request('detail.load', {}, { signal: controller.signal });
    controller.abort();
    await expect(request).rejects.toThrow('已取消');
    respond({ requestId: sent[0].requestId, result: {} });
    client.close();
  });
  it('reports native errors and rejects all requests on disposal', async () => {
    const { client, sent, respond } = harness();
    const request = client.request('settings.set');
    respond({ requestId: sent[0].requestId, error: { code: 'INVALID', message: '设置值无效' } });
    await expect(request).rejects.toThrow('设置值无效');
    const pending = client.request('home.load');
    client.close();
    await expect(pending).rejects.toThrow('已关闭');
    await expect(client.request('bootstrap')).rejects.toThrow('已关闭');
  });
  it('times out rather than keeping a page indefinitely loading', async () => {
    vi.useFakeTimers();
    const { client } = harness();
    const request = client.request('bootstrap', {}, { timeoutMs: 20 });
    const assertion = expect(request).rejects.toThrow('超时');
    await vi.advanceTimersByTimeAsync(21);
    await assertion;
    client.close();
    vi.useRealTimers();
  });
  it('fails explicitly when opened as production without a native host', async () => {
    const client = new NativeAppClient(undefined, new EventTarget());
    await expect(client.request('bootstrap')).rejects.toThrow('原生应用连接不可用');
    client.close();
  });
  it('unsubscribes events and rejects malformed event payloads', () => {
    const { client, events } = harness();
    const receive = vi.fn();
    const stop = client.subscribe('search.changed', receive);
    events.dispatchEvent(new CustomEvent('native-app-event', { detail: { type: 'search.changed', payload: { completed: false } } }));
    events.dispatchEvent(new CustomEvent('native-app-event', { detail: null }));
    expect(receive).toHaveBeenCalledOnce();
    stop();
    events.dispatchEvent(new CustomEvent('native-app-event', { detail: { type: 'search.changed', payload: {} } }));
    expect(receive).toHaveBeenCalledOnce();
    client.close();
  });
});
