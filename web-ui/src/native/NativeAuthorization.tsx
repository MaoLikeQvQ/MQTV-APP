import { useEffect, useRef, useState } from 'react';
import { Button, IconButton, CircularProgress, Dialog, DialogActions, DialogContent, DialogTitle, TextField, Select, MenuItem } from '@mui/material';
import { Icon } from '../components/Icon';
import { useNativeBack } from './nativeBack';
import type { NativeAppModel } from './useNativeApp';

type Provider = 'quark' | 'uc';
const providers: Provider[] = ['quark', 'uc'];
const names: Record<Provider, string> = { quark: 'K-K', uc: 'U-C' };
type Account = { cached: boolean; local: boolean; name?: string };
type Login = { id: string; qr: string };

/** 授权保存在原生层，权限码或扫码成功后才替换旧账号。 */
export function NativeAuthorization({ model, tv, onClose }: { model: NativeAppModel; tv: boolean; onClose: () => void }) {
  const [accounts, setAccounts] = useState<Partial<Record<Provider, Account>>>({});
  const [provider, setProvider] = useState<Provider>('quark');
  const [qrProvider, setQrProvider] = useState<Provider>('quark');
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
  const [refreshing, setRefreshing] = useState(false);
  const refreshLock = useRef(false);
  const [refreshNote, setRefreshNote] = useState('');
  useEffect(() => {
    let disposed = false;
    setRefreshing(true);
    void Promise.all(providers.map(async provider => {
      const value = await operation.current<Account>('authorization.get', { provider });
      if (!disposed && value) setAccounts(previous => ({ ...previous, [provider]: value }));
    })).finally(() => { if (!disposed) setRefreshing(false); });
    return () => { disposed = true; };
  }, []);
  useNativeBack(() => { if (qrOpen) setQrOpen(false); else if (!codeBusy && !refreshing) onClose(); }, 30, true);
  useEffect(() => {
    if (!qrOpen) return;
    let disposed = false;
    let timer: ReturnType<typeof setTimeout>;
    let id: string | undefined;
    setLogin(undefined); setQrBusy(true); setState('waiting'); qrLock.current = true;
    async function poll() {
      const result = await operation.current<{ state: string }>('authorization.qr.poll', { id, provider: qrProvider });
      if (disposed) return;
      if (!result) { setState('failed'); return; }
      setState(result.state);
      if (result.state === 'verified') {
        const value = await operation.current<Account>('authorization.get', { provider: qrProvider });
        if (!disposed && value) setAccounts(previous => ({ ...previous, [qrProvider]: value }));
      } else if (result.state === 'waiting') timer = setTimeout(() => void poll(), 3000);
    }
    void operation.current<Login>('authorization.qr.create', { provider: qrProvider }).then(value => {
      id = value?.id;
      if (disposed) { if (id) void operation.current('authorization.qr.cancel', { id, provider: qrProvider }); return; }
      setLogin(value);
      if (value) timer = setTimeout(() => void poll(), 3000);
      else setState('failed');
    }).finally(() => { if (!disposed) { setQrBusy(false); qrLock.current = false; } });
    return () => { disposed = true; clearTimeout(timer); if (id) void operation.current('authorization.qr.cancel', { id, provider: qrProvider }); };
  }, [qrOpen, qrProvider, attempt]);
  /** 主动向后台重新领取两类授权；单类失败时保留该类原有状态。 */
  async function refreshAuthorizations() {
    if (refreshLock.current || refreshing || codeBusy || qrOpen) return;
    refreshLock.current = true; setRefreshing(true); setRefreshNote('');
    try {
      const results = await Promise.all(providers.map(async provider => {
        const value = await operation.current<Account>('authorization.refresh', { provider });
        if (value) setAccounts(previous => ({ ...previous, [provider]: value }));
        return value ? `${names[provider]}${value.local ? '个人授权已保留' : '授权已刷新'}` : `${names[provider]}刷新失败，原授权保留`;
      }));
      setRefreshNote(results.join('；'));
    } finally { refreshLock.current = false; setRefreshing(false); }
  }
  async function submitCode() {
    if (codeLock.current || refreshing || !code.trim()) return;
    codeLock.current = true; setCodeBusy(true); model.setError('');
    try {
      const value = await operation.current<Account>('authorization.code', { code: code.trim(), provider });
      if (value) { setAccounts(previous => ({ ...previous, [provider]: value })); setCode(''); }
    } finally { codeLock.current = false; setCodeBusy(false); }
  }
  const hasAuthorization = providers.some(value => accounts[value]?.cached);
  return <section className={(tv ? 'tv-settings' : 'native-settings preferences-content') + ' native-authorization'} aria-label="授权管理">
    <header className="authorization-header">
      <IconButton aria-label={tv ? '返回设置' : '返回我的'} data-tv-focus="authorization-back" onClick={onClose} disabled={codeBusy || refreshing} color="inherit"><Icon name="back" size={24} /></IconButton>
      <h2>授权管理</h2>
    </header>
    {refreshNote && <p role="status">{refreshNote}</p>}
    <div className="authorization-permission-heading"><h3>权限信息</h3><IconButton aria-label="刷新授权" title="刷新授权" disabled={refreshing || codeBusy || qrOpen} data-tv-focus="authorization-refresh" onClick={() => void refreshAuthorizations()}>{refreshing ? <CircularProgress size={20} color="inherit" /> : <Icon name="refresh" size={22} />}</IconButton></div>
    <div className="authorization-options">
      {providers.every(value => accounts[value]) && !hasAuthorization && <form className="authorization-code-row" aria-label="权限码验证" onSubmit={event => { event.preventDefault(); void submitCode(); }}>
        <Select size="small" className="authorization-provider" inputProps={{ 'aria-label': '权限码授权网盘', 'data-tv-focus': 'authorization-provider' }} value={provider} disabled={codeBusy || refreshing} onChange={event => setProvider(event.target.value as Provider)}>
          {providers.map(value => <MenuItem key={value} value={value}>{names[value]}授权</MenuItem>)}
        </Select>
        <TextField fullWidth size="small" type="password" placeholder="输入权限码" autoComplete="off" value={code} disabled={codeBusy || refreshing} onChange={event => setCode(event.target.value)} slotProps={{ htmlInput: { maxLength: 128, 'aria-label': '权限码', 'data-tv-focus': 'authorization-code' } }} />
        <Button type="submit" variant="contained" disableElevation data-tv-focus="authorization-verify" disabled={codeBusy || refreshing || !code.trim()}>{codeBusy ? '验证中…' : '验证'}</Button>
      </form>}
      {providers.map(value => <div key={value} className="authorization-account-row">
        <button className="authorization-account-info" data-tv-focus={`authorization-qr-${value}`} disabled={codeBusy || refreshing} onClick={() => { model.setError(''); setQrProvider(value); setQrOpen(true); }}>
          <span>{names[value]}授权</span>
          <span role="status" className={accounts[value]?.cached ? 'authorization-status is-authorized' : 'authorization-status'}>{accounts[value] ? accounts[value]?.cached ? '已授权' : '待授权' : '读取中…'}</span>
          {accounts[value]?.name && <small>{accounts[value]?.name}</small>}
        </button>
      </div>)}
    </div>
    <Dialog open={qrOpen} onClose={() => setQrOpen(false)} fullWidth maxWidth="xs"><DialogTitle>{names[qrProvider]}授权</DialogTitle>
      <DialogContent>{model.error && <p role="alert">{model.error}</p>}<div style={{ textAlign: 'center' }}>{state === 'verified' ? <p>已授权</p> : state === 'expired' ? <p>二维码已过期</p> : state === 'failed' ? <p>授权请求失败，请重新生成</p> : login ? <img src={login.qr} width="220" height="220" style={{ maxWidth: '100%', height: 'auto' }} alt={`${names[qrProvider]}网盘登录二维码`} /> : <CircularProgress />}</div>
      </DialogContent><DialogActions>{state !== 'verified' && <Button disabled={qrBusy} onClick={() => { if (qrLock.current) return; qrLock.current = true; setQrBusy(true); setAttempt(value => value + 1); }}>重新生成</Button>}<Button onClick={() => setQrOpen(false)}>{state === 'verified' ? '完成' : '关闭'}</Button></DialogActions>
    </Dialog>
  </section>;
}
