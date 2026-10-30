import { useEffect, useState } from 'react';
import { createPortal } from 'react-dom';
import { IconButton } from '@mui/material';

/** Element Plus Message presentation for the React host. */
export function NativeMessage({ message, onClose }: { message: string; onClose: (value: string) => void }) {
  const [visible, setVisible] = useState(Boolean(message));
  useEffect(() => {
    setVisible(Boolean(message));
    if (!message) return;
    const timer = window.setTimeout(() => { setVisible(false); onClose(''); }, 3000);
    return () => window.clearTimeout(timer);
  }, [message, onClose]);
  if (!message || !visible) return null;
  return createPortal(<div className="native-message" role="alert">
    <span className="native-message-icon" aria-hidden="true"><svg viewBox="0 0 16 16" width="16" height="16"><circle cx="8" cy="8" r="8" fill="currentColor" /><path d="M8 4v5m0 2v1" stroke="white" strokeWidth="1.5" /></svg></span>
    <span className="native-message-content">{message}</span>
    <IconButton className="native-message-close" aria-label="关闭提示" onClick={() => { setVisible(false); onClose(''); }}><svg aria-hidden="true" viewBox="0 0 16 16" width="16" height="16"><path d="m4 4 8 8M12 4l-8 8" fill="none" stroke="currentColor" strokeWidth="1.5" /></svg></IconButton>
  </div>, document.body);
}
