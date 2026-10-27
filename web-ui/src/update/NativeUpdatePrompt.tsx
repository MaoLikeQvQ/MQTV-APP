import { useEffect, useState } from 'react';
import { UpdatePrompt } from './UpdatePrompt.tsx';
import { readUpdatePromptState, type UpdatePromptState } from './updatePrompt';

type NativeAction = 'confirm' | 'cancel' | 'dismiss';

declare global {
  interface Window {
    NativeUpdatePrompt?: {
      getState: () => string;
      postMessage: (action: NativeAction) => void;
      ready?: () => void;
    };
  }
}

function parseState(value: unknown): UpdatePromptState | null {
  try {
    const decoded = typeof value === 'string' ? JSON.parse(value) as unknown : value;
    return readUpdatePromptState(decoded);
  } catch {
    return null;
  }
}

function readInitialState(): UpdatePromptState | null {
  try {
    return parseState(window.NativeUpdatePrompt?.getState());
  } catch {
    return null;
  }
}

export function NativeUpdatePrompt() {
  const [state, setState] = useState(readInitialState);

  useEffect(() => {
    const update = (event: Event) => {
      const detail = (event as CustomEvent<unknown>).detail;
      const next = parseState(detail);
      if (next) setState(next);
    };
    window.addEventListener('native-update-state', update);
    window.NativeUpdatePrompt?.ready?.();
    return () => window.removeEventListener('native-update-state', update);
  }, []);

  const postMessage = (action: NativeAction) => window.NativeUpdatePrompt?.postMessage(action);
  return <UpdatePrompt state={state} onConfirm={() => postMessage('confirm')} onCancel={() => postMessage('cancel')} onDismiss={() => postMessage('dismiss')} />;
}
