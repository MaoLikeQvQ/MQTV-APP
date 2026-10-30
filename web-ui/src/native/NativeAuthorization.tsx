import { useEffect, useRef, useState } from 'react';
import { Button, IconButton, CircularProgress, Dialog, DialogActions, DialogContent, DialogTitle, TextField } from '@mui/material';
import { Icon } from '../components/Icon';
import { useNativeBack } from './nativeBack';
import type { NativeAppModel } from './useNativeApp';

type Account = { cached: boolean; local: boolean; name?: string };
type Login = { id: string; qr: string };

/** 授权保存在原生层，内测码或扫码成功后才替换旧账号。 */
export function NativeAuthorization({ model, tv, onClose }: { model: NativeAppModel; tv: boolean; onClose: () => void }) {
  const [account, setAccount] = useState<Account>();
  const [code, setCode] = useState('');
  const [codeBusy, setCodeBusy] = useState(false);
  const [qrOpen, setQrOpen] = useState(false);
  const [login, setLogin] = useState<Login>();
  const [attempt, setAttempt] = useState(0);
  const [qrBusy, setQrBusy] = useState(false);
  const [state, setState] = useState('waiting');
  const codeLock = useRef(false);
  const qrLock = useRef(false);
  const operation = useRef(model.operation);
  operation.current = model.operation;
  useEffect(() => { void operation.current<Account>('authorization.get').then(setAccount); }, []);
  useNativeBack(() => { if (qrOpen) setQrOpen(false); else if (!codeBusy) onClose(); }, 30, true);
  useEffect(() => {
    if (!qrOpen) return;
    let disposed = false;
    let timer: ReturnType<typeof setTimeout>;
    let id: string | undefined;
    setLogin(undefined); setQrBusy(true); setState('waiting'); qrLock.current = true;
    async function poll() {
      const result = await operation.current<{ state: string }>('authorization.qr.poll', { id });
      if (disposed) return;
      if (!result) { setState('failed'); return; }
      setState(result.state);
      if (result.state === 'verified') {
        const value = await operation.current<Account>('authorization.get');
        if (!disposed) setAccount(value);
      } else if (result.state === 'waiting') timer = setTimeout(() => void poll(), 3000);
    }
    void operation.current<Login>('authorization.qr.create').then(value => {
      id = value?.id;
      if (disposed) { if (id) void operation.current('authorization.qr.cancel', { id }); return; }
      setLogin(value);
      if (value) timer = setTimeout(() => void poll(), 3000);
      else setState('failed');
    }).finally(() => { if (!disposed) { setQrBusy(false); qrLock.current = false; } });
    return () => { disposed = true; clearTimeout(timer); if (id) void operation.current('authorization.qr.cancel', { id }); };
  }, [qrOpen, attempt]);
  async function submitCode() {
    if (codeLock.current || !code.trim()) return;
    codeLock.current = true; setCodeBusy(true); model.setError('');
    try {
      const value = await operation.current<Account>('authorization.code', { code: code.trim() });
      if (value) { setAccount(value); setCode(''); }
    } finally { codeLock.current = false; setCodeBusy(false); }
  }
  return <section className={(tv ? 'tv-settings' : 'native-settings preferences-content') + ' native-authorization'} aria-label="授权管理">
    <header className="authorization-header">
      <IconButton aria-label={tv ? '返回设置' : '返回我的'} data-tv-focus="authorization-back" onClick={onClose} disabled={codeBusy} color="inherit"><Icon name="back" size={24} /></IconButton>
      <h2>授权管理</h2>
    </header>
    <div className="authorization-options">
      <form className="authorization-code-row" aria-label="内测码验证" onSubmit={event => { event.preventDefault(); void submitCode(); }}>
        <TextField fullWidth size="small" type="password" placeholder="输入内测授权码" autoComplete="off" value={code} disabled={codeBusy} onChange={event => setCode(event.target.value)} slotProps={{ htmlInput: { maxLength: 128, 'aria-label': '内测授权码', 'data-tv-focus': 'authorization-code' } }} />
        <Button type="submit" variant="contained" disableElevation data-tv-focus="authorization-verify" disabled={codeBusy || !code.trim()}>{codeBusy ? '验证中…' : '验证'}</Button>
      </form>
      <button className="authorization-account-row" data-tv-focus="authorization-qr" disabled={codeBusy} onClick={() => { model.setError(''); setQrOpen(true); }}>
        <span>夸克授权</span>
        <span className="authorization-account-end"><span role="status" className={account?.cached ? 'authorization-status is-authorized' : 'authorization-status'}>{account ? account.cached ? '已授权' : '待授权' : '读取中…'}</span><Icon name="more" size={18} /></span>
      </button>
    </div>
    <Dialog open={qrOpen} onClose={() => setQrOpen(false)} fullWidth maxWidth="xs"><DialogTitle>夸克网盘授权</DialogTitle>
      <DialogContent>{model.error && <p role="alert">{model.error}</p>}<div style={{ textAlign: 'center' }}>{state === 'verified' ? <p>已授权</p> : state === 'expired' ? <p>二维码已过期</p> : state === 'failed' ? <p>授权请求失败，请重新生成</p> : login ? <img src={login.qr} width="220" height="220" style={{ maxWidth: '100%', height: 'auto' }} alt="夸克网盘登录二维码" /> : <CircularProgress />}</div>
        <p>{state === 'verified' ? '授权已保存，播放时将使用此账号。' : '使用夸克 App 扫码，并在手机上确认登录。'}</p>
        {account?.cached && state !== 'verified' && <p>扫码完成前继续保留原授权。</p>}
      </DialogContent><DialogActions>{state !== 'verified' && <Button disabled={qrBusy} onClick={() => { if (qrLock.current) return; qrLock.current = true; setQrBusy(true); setAttempt(value => value + 1); }}>重新生成</Button>}<Button onClick={() => setQrOpen(false)}>{state === 'verified' ? '完成' : '关闭'}</Button></DialogActions>
    </Dialog>
  </section>;
}
