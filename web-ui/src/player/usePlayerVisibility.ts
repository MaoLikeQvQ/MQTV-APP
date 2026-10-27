import { useEffect, useState, type MouseEvent } from 'react';

const INTERACTIVE = 'button, input, [role="slider"], [role="menu"], [role="dialog"], [data-player-interactive]';

/** Keep the video touch surface mounted when its controls disappear. */
export function usePlayerVisibility(playing: boolean, busy: boolean) {
  const [visible, setVisible] = useState(true);
  const [activity, setActivity] = useState(0);
  const [pressed, setPressed] = useState(false);
  function show() { setVisible(true); setActivity(value => value + 1); }
  function hide() { setVisible(false); }
  function toggle(event: MouseEvent<HTMLElement>) {
    if ((event.target as HTMLElement).closest(INTERACTIVE)) return;
    if (!busy) setVisible(value => !value);
    setActivity(value => value + 1);
  }
  useEffect(() => {
    if (!visible || !playing || busy || pressed) return;
    const timer = window.setTimeout(() => setVisible(false), 3000);
    return () => window.clearTimeout(timer);
  }, [visible, playing, busy, pressed, activity]);
  return {
    visible, show, hide,
    surfaceEvents: {
      onClick: toggle,
      onPointerDown: () => { setPressed(true); setActivity(value => value + 1); },
      onPointerUp: () => setPressed(false),
      onPointerCancel: () => setPressed(false),
      onKeyDown: show,
      onFocusCapture: show,
    },
  };
}
