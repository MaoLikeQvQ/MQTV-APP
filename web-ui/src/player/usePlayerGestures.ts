import { useEffect, useRef, type PointerEvent, type MouseEvent } from 'react';
import type { NativePlayerCommand } from './nativePlayer';

const interactive = 'button, input, [role="slider"], [role="menu"], [role="dialog"], [data-player-interactive]';
type Gesture = { id: number; x: number; y: number; height: number; kind: 'volume' | 'brightness'; mode: 'pending' | 'speed' | 'adjust' | 'moved'; timer: number };

export function usePlayerGestures(send: (command: NativePlayerCommand) => void, disabled: boolean) {
  const current = useRef<Gesture | null>(null);
  const suppressClick = useRef(false);
  const sendRef = useRef(send);
  sendRef.current = send;
  function end() {
    const gesture = current.current;
    if (!gesture) return;
    window.clearTimeout(gesture.timer);
    if (gesture.mode === 'speed' || gesture.mode === 'adjust') sendRef.current({ action: 'gestureEnd' });
    suppressClick.current = gesture.mode !== 'pending';
    current.current = null;
  }
  useEffect(() => () => { end(); }, []);
  return {
    onPointerDown(event: PointerEvent<HTMLElement>) {
      if (current.current) { end(); return; }
      suppressClick.current = false;
      if (disabled || event.button !== 0 || (event.target as HTMLElement).closest(interactive)) return;
      const bounds = event.currentTarget.getBoundingClientRect();
      const gesture: Gesture = { id: event.pointerId, x: event.clientX, y: event.clientY, height: bounds.height,
        kind: event.clientX - bounds.left < bounds.width / 2 ? 'brightness' : 'volume', mode: 'pending', timer: 0 };
      gesture.timer = window.setTimeout(() => {
        if (current.current !== gesture) return;
        gesture.mode = 'speed';
        sendRef.current({ action: 'gestureSpeedStart' });
      }, 500);
      current.current = gesture;
      event.currentTarget.setPointerCapture(event.pointerId);
    },
    onPointerMove(event: PointerEvent<HTMLElement>) {
      const gesture = current.current;
      if (!gesture || gesture.id !== event.pointerId || gesture.mode === 'speed' || gesture.mode === 'moved') return;
      const dx = event.clientX - gesture.x, dy = event.clientY - gesture.y;
      if (gesture.mode === 'pending' && Math.hypot(dx, dy) >= 20) {
        window.clearTimeout(gesture.timer);
        gesture.mode = Math.abs(dy) > Math.abs(dx) ? 'adjust' : 'moved';
      }
      if (gesture.mode === 'adjust' && gesture.height > 0) sendRef.current({ action: 'gestureAdjust', kind: gesture.kind, delta: Math.max(-2, Math.min(2, -dy * 2 / gesture.height)) });
    },
    onPointerUp(event: PointerEvent<HTMLElement>) { if (current.current?.id === event.pointerId) end(); },
    onPointerCancel(event: PointerEvent<HTMLElement>) { if (current.current?.id === event.pointerId) end(); },
    onClickCapture(event: MouseEvent<HTMLElement>) {
      if (suppressClick.current) { event.preventDefault(); event.stopPropagation(); suppressClick.current = false; }
    },
    onContextMenu(event: MouseEvent<HTMLElement>) { if (!(event.target as HTMLElement).closest(interactive)) event.preventDefault(); },
  };
}
