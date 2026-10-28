import { useEffect, useRef } from 'react';

type Handler = { callback: () => void; priority: number };
const targets = new WeakMap<EventTarget, { handlers: Set<Handler>; receive: EventListener }>();
/** Android dispatches at window itself: listener registration order must not let a page consume a panel's back. */
export function registerNativeBack(target: EventTarget, callback: () => void, priority: number): () => void {
  let registry = targets.get(target);
  if (!registry) {
    const handlers = new Set<Handler>();
    const receive = () => [...handlers].sort((a, b) => b.priority - a.priority)[0]?.callback();
    registry = { handlers, receive };
    targets.set(target, registry);
    target.addEventListener('native-app-back', receive);
  }
  const handler = { callback, priority };
  registry.handlers.add(handler);
  return () => {
    registry.handlers.delete(handler);
    if (!registry.handlers.size) {
      target.removeEventListener('native-app-back', registry.receive);
      targets.delete(target);
    }
  };
}
export function useNativeBack(callback: () => void, priority = 0, enabled = true) {
  const latest = useRef(callback);
  latest.current = callback;
  useEffect(() => enabled ? registerNativeBack(window, () => latest.current(), priority) : undefined, [priority, enabled]);
}
