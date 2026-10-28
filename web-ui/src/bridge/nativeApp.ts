export interface NativeTransport { postMessage(message: string): void }
declare global { interface Window { NativeApp?: NativeTransport } }
interface Pending {
  resolve(value: unknown): void;
  reject(error: Error): void;
  cleanup(): void;
}
export class NativeAppError extends Error {
  constructor(message: string, readonly code: string) { super(message); this.name = 'NativeAppError'; }
}
/** Only the APK-owned origin receives this object; no network or fixture fallback. */
export class NativeAppClient {
  private pending = new Map<string, Pending>();
  private listeners = new Map<string, Set<(payload: unknown) => void>>();
  private serial = 0;
  private closed = false;
  private readonly prefix = `${Date.now().toString(36)}-${Math.random().toString(36).slice(2)}`;
  constructor(private transport: NativeTransport | undefined, private events: EventTarget) {
    events.addEventListener('native-app-response', this.receive);
    events.addEventListener('native-app-event', this.event);
  }
  request<T = unknown>(action: string, params: Record<string, unknown> = {}, options: { signal?: AbortSignal; timeoutMs?: number } = {}): Promise<T> {
    if (this.closed) return Promise.reject(new NativeAppError('应用连接已关闭', 'CLOSED'));
    if (!this.transport) return Promise.reject(new NativeAppError('原生应用连接不可用，请从正式应用打开', 'UNAVAILABLE'));
    if (options.signal?.aborted) return Promise.reject(new NativeAppError('请求已取消', 'CANCELLED'));
    const requestId = `${this.prefix}-${++this.serial}`;
    return new Promise<T>((resolve, reject) => {
      const settleError = (error: Error) => { this.pending.get(requestId)?.cleanup(); this.pending.delete(requestId); reject(error); };
      const abort = () => settleError(new NativeAppError('请求已取消', 'CANCELLED'));
      const timer = setTimeout(() => settleError(new NativeAppError('请求超时，请重试', 'TIMEOUT')), options.timeoutMs ?? 60000);
      this.pending.set(requestId, { resolve: value => resolve(value as T), reject,
        cleanup: () => { clearTimeout(timer); options.signal?.removeEventListener('abort', abort); } });
      options.signal?.addEventListener('abort', abort, { once: true });
      try { this.transport!.postMessage(JSON.stringify({ protocolVersion: 1, requestId, action, params })); }
      catch { settleError(new NativeAppError('原生应用连接失败', 'TRANSPORT')); }
    });
  }
  subscribe(type: string, receive: (payload: unknown) => void): () => void {
    if (!this.listeners.has(type)) this.listeners.set(type, new Set());
    this.listeners.get(type)!.add(receive);
    return () => { this.listeners.get(type)?.delete(receive); };
  }
  private receive = (event: Event) => {
    const value: unknown = (event as CustomEvent).detail;
    if (!value || typeof value !== 'object') return;
    const response = value as { requestId?: string; result?: unknown; error?: { code?: string; message?: string } };
    if (typeof response.requestId !== 'string') return;
    const pending = this.pending.get(response.requestId);
    if (!pending) return;
    pending.cleanup(); this.pending.delete(response.requestId);
    if (response.error) pending.reject(new NativeAppError(response.error.message || '原生操作失败', response.error.code || 'NATIVE'));
    else pending.resolve(response.result);
  };
  private event = (event: Event) => {
    const value: unknown = (event as CustomEvent).detail;
    if (!value || typeof value !== 'object') return;
    const message = value as { type?: string; payload?: unknown };
    if (typeof message.type === 'string') this.listeners.get(message.type)?.forEach(listener => listener(message.payload));
  };
  close() {
    if (this.closed) return;
    this.closed = true;
    this.events.removeEventListener('native-app-response', this.receive);
    this.events.removeEventListener('native-app-event', this.event);
    this.pending.forEach(pending => { pending.cleanup(); pending.reject(new NativeAppError('应用连接已关闭', 'CLOSED')); });
    this.pending.clear(); this.listeners.clear();
  }
}
