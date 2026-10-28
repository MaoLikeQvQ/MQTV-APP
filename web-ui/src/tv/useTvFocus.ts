import { useEffect, useRef } from 'react';

/** Preview D-pad navigation: choose visible controls geometrically within the active screen. */
export function useTvFocus(screen: string, back: () => void) {
  const backRef = useRef(back);
  backRef.current = back;
  const remembered = useRef<Record<string, string>>({});
  useEffect(() => {
    const root = document.querySelector<HTMLElement>('[data-tv-screen]');
    if (!root) return;
    const controls = () => [...root.querySelectorAll<HTMLElement>('[data-tv-focus]')]
      .filter(node => node.getClientRects().length && !node.matches(':disabled') && !node.closest('[inert]'));
    const previous = remembered.current[screen];
    const initial = controls().find(node => node.dataset.tvFocus === previous)
      ?? root.querySelector<HTMLElement>('[data-tv-default]') ?? controls()[0];
    initial?.focus({ preventScroll: true });
    const remember = (event: FocusEvent) => {
      const target = event.target as HTMLElement;
      if (target.dataset.tvFocus) remembered.current[screen] = target.dataset.tvFocus;
    };
    const keydown = (event: KeyboardEvent) => {
      if (event.defaultPrevented || (event.target instanceof Element && !root.contains(event.target) && event.target.closest('[role="dialog"], [role="listbox"], [role="menu"]'))) return;
      const input = event.target instanceof HTMLInputElement;
      if (event.key === 'Escape' || event.key === 'GoBack' || (event.key === 'Backspace' && !input)) {
        event.preventDefault(); backRef.current(); return;
      }
      if (!['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown'].includes(event.key)) return;
      if (input && (event.key === 'ArrowLeft' || event.key === 'ArrowRight')) return;
      event.preventDefault();
      const current = document.activeElement as HTMLElement;
      if (!root.contains(current)) { controls()[0]?.focus(); return; }
      const from = current.getBoundingClientRect();
      const horizontal = event.key === 'ArrowLeft' || event.key === 'ArrowRight';
      const sign = event.key === 'ArrowLeft' || event.key === 'ArrowUp' ? -1 : 1;
      const cx = from.left + from.width / 2, cy = from.top + from.height / 2;
      const next = controls().filter(node => node !== current).map(node => {
        const to = node.getBoundingClientRect();
        const dx = to.left + to.width / 2 - cx, dy = to.top + to.height / 2 - cy;
        const forward = (horizontal ? dx : dy) * sign;
        const overlap = horizontal ? to.bottom > from.top && to.top < from.bottom : to.right > from.left && to.left < from.right;
        return { node, forward, score: Math.abs(forward) + Math.abs(horizontal ? dy : dx) * 2 + (overlap ? 0 : 1000) };
      }).filter(item => item.forward > 2).sort((a, b) => a.score - b.score)[0];
      next?.node.focus({ preventScroll: true });
      next?.node.scrollIntoView({ block: 'nearest', inline: 'nearest', behavior: 'instant' });
    };
    root.addEventListener('focusin', remember);
    window.addEventListener('keydown', keydown);
    return () => { root.removeEventListener('focusin', remember); window.removeEventListener('keydown', keydown); };
  }, [screen]);
}
