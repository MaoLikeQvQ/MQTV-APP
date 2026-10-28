import { useEffect, useRef, useState } from 'react';
import { Button, Dialog, DialogActions, DialogContent, DialogTitle, TextField } from '@mui/material';
import { useNativeBack } from './nativeBack';
import type { NativeAppModel } from './useNativeApp';

interface Group { id: string; name: string; locked: boolean; count: number }
interface LiveChannel { id: string; name: string; number: string; lineCount: number }
interface Backup { id: string; name: string; size: number; modifiedAt: number }
export function NativeTools({ model, kind, tv, onClose }: { model: NativeAppModel; kind: 'live' | 'backup' | 'restore'; tv: boolean; onClose: () => void }) {
  const [groups, setGroups] = useState<Group[]>([]);
  const [channels, setChannels] = useState<LiveChannel[]>([]);
  const [backups, setBackups] = useState<Backup[]>([]);
  const [selectedGroup, setSelectedGroup] = useState<Group | null>(null);
  const [lockedGroup, setLockedGroup] = useState<Group | null>(null);
  const [password, setPassword] = useState('');
  const [restore, setRestore] = useState<Backup | null>(null);
  const [url, setUrl] = useState('');
  const [loading, setLoading] = useState(false);
  const sequence = useRef(0);
  const rowClass = tv ? 'tv-setting-row' : 'native-setting-row';
  useEffect(() => {
    let live = true;
    setLoading(true);
    const load = kind === 'live' ? model.operation<{ items: Group[] }>('live.groups') : model.operation<{ items: Backup[] }>('backup.list');
    void load.then(result => { if (live && result) { if (kind === 'live') setGroups(result.items as Group[]); else setBackups(result.items as Backup[]); } }).finally(() => { if (live) setLoading(false); });
    return () => { live = false; ++sequence.current; };
  }, [kind]);
  useNativeBack(() => {
    if (lockedGroup) { setLockedGroup(null); setPassword(''); }
    else if (restore) { if (!loading) setRestore(null); }
    else if (selectedGroup) { ++sequence.current; setSelectedGroup(null); setChannels([]); setLoading(false); }
    else onClose();
  }, 10);
  async function openGroup(group: Group, secret?: string) {
    if (group.locked && secret === undefined) { setPassword(''); setLockedGroup(group); return; }
    const token = ++sequence.current;
    setLoading(true); setSelectedGroup(group); setChannels([]);
    const result = await model.operation<{ items: LiveChannel[] }>(secret === undefined ? 'live.channels' : 'live.unlock', { groupId: group.id, ...(secret === undefined ? {} : { password: secret }) });
    if (token === sequence.current) { if (result) setChannels(result.items); setLoading(false); setPassword(''); setLockedGroup(null); }
  }
  return <section className={tv ? 'tv-page native-tools' : 'native-tools preferences-content'} aria-label={kind === 'live' ? '直播' : kind === 'backup' ? '备份设置' : '恢复备份'}>
    <div className="library-toolbar"><Button data-tv-focus="tools-back" onClick={onClose}>返回</Button><h2>{kind === 'live' ? '直播' : kind === 'backup' ? '备份设置' : '恢复备份'}</h2></div>
    {loading && <p role="status">正在加载…</p>}
    {kind === 'live' ? <>
      {selectedGroup ? <><Button data-tv-focus="groups-back" onClick={() => { ++sequence.current; setSelectedGroup(null); setChannels([]); }}>返回分组</Button><h3>{selectedGroup.name}</h3>{channels.map(channel => <button key={channel.id} className={rowClass} data-tv-focus={'channel-' + channel.id} onClick={() => void model.operation('playback.live.open', { channelId: channel.id })}><span>{channel.number} {channel.name}</span><span>{channel.lineCount} 条线路</span></button>)}{!loading && !channels.length && <p>此分组暂无频道</p>}</>
        : <>{groups.map(group => <button key={group.id} className={rowClass} data-tv-focus={'group-' + group.id} onClick={() => void openGroup(group)}><span>{group.name}{group.locked ? ' · 需要密码' : ''}</span><span>{group.count} 个频道</span></button>)}{!loading && !groups.length && <p>暂无直播配置，请输入直播配置地址。</p>}
          <form className="native-tool-form" onSubmit={async event => { event.preventDefault(); setLoading(true); const result = await model.operation<{ items: Group[] }>('live.configure', { url: url.trim() }); if (result) { setGroups(result.items); setUrl(''); } setLoading(false); }}><TextField size="small" fullWidth label="新的直播配置地址" value={url} onChange={event => setUrl(event.target.value)} slotProps={{ htmlInput: { 'data-tv-focus': 'live-config' } }} /><Button data-tv-focus="live-save" type="submit" disabled={loading || !url.trim()}>保存并加载</Button></form>
        </>}
    </> : <>
      {kind === 'backup' && <Button data-tv-focus="create-backup" disabled={loading} onClick={async () => { setLoading(true); const result = await model.operation<{ items: Backup[] }>('backup.create'); if (result) setBackups(result.items); setLoading(false); }}>创建备份</Button>}
      {backups.map(file => <button key={file.id} className={rowClass} data-tv-focus={'backup-' + file.id} onClick={() => setRestore(file)}><span>{file.name}</span><span>{(file.size / 1024).toFixed(1)} KiB · {new Date(file.modifiedAt).toLocaleDateString()}</span></button>)}
      {!loading && !backups.length && <p>没有可用备份</p>}
    </>}
    <Dialog open={Boolean(lockedGroup)} onClose={() => { setLockedGroup(null); setPassword(''); }} fullWidth maxWidth="xs"><DialogTitle>分组密码</DialogTitle><DialogContent><TextField autoFocus fullWidth type="password" label="密码" value={password} onChange={event => setPassword(event.target.value)} /></DialogContent><DialogActions><Button onClick={() => { setLockedGroup(null); setPassword(''); }}>取消</Button><Button disabled={loading || !password} onClick={() => lockedGroup && void openGroup(lockedGroup, password)}>确认</Button></DialogActions></Dialog>
    <Dialog open={Boolean(restore)} onClose={() => !loading && setRestore(null)} fullWidth maxWidth="xs"><DialogTitle>恢复备份</DialogTitle><DialogContent><p>确认从“{restore?.name}”恢复？现有应用数据将按备份恢复流程更新，请先备份当前数据。</p></DialogContent><DialogActions><Button disabled={loading} onClick={() => setRestore(null)}>取消</Button><Button disabled={loading} onClick={async () => { if (!restore) return; setLoading(true); const result = await model.operation<{ restored: boolean }>('backup.restore', { id: restore.id, confirmed: true }); setLoading(false); if (result?.restored) location.reload(); }}>确认恢复</Button></DialogActions></Dialog>
  </section>;
}
