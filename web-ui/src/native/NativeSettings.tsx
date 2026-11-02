import { useState } from 'react';
import { Button, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Select, Switch, TextField } from '@mui/material';
import { useNativeBack } from './nativeBack';
import { NativeAuthorization } from './NativeAuthorization';
import { NativeTools } from './NativeTools';
import type { NativeAppModel } from './useNativeApp';

type SettingDefinition = { key: string; label: string } & ({ kind: 'boolean' } | { kind: 'number'; min: number; max: number; step?: number } | { options: readonly (readonly [string | number, string])[] });
const mobileSettingKeys = new Set(['audioPrefer', 'videoPrefer', 'preloadEnabled', 'preloadNextEpisode', 'preloadThreads', 'preloadSizeMb', 'preloadTimeSeconds', 'adblock']);
const settings: SettingDefinition[] = [
  { key: 'incognito', label: '不保存观看记录', kind: 'boolean' },
  { key: 'displayMode', label: '显示模式', options: [['auto', '自动'], ['phone', '手机'], ['tablet', '平板'], ['tv', '电视']] },
  { key: 'engine', label: '播放内核', options: [[0, 'ExoPlayer'], [1, 'MPV']] },
  { key: 'libass', label: 'Libass 字幕渲染', kind: 'boolean' },
  { key: 'mpvGpuNext', label: 'MPV GPU Next', kind: 'boolean' },
  { key: 'mpvVulkan', label: 'MPV Vulkan', kind: 'boolean' },
  { key: 'render', label: '渲染方式', options: [[0, 'SurfaceView'], [1, 'TextureView']] },
  { key: 'scale', label: '画面比例', options: [[0, '默认'], [1, '16:9'], [2, '4:3'], [3, '填充'], [4, '原始']] },
  { key: 'speed', label: '播放倍速', options: [[0.5, '0.5×'], [0.75, '0.75×'], [1, '1×'], [1.25, '1.25×'], [1.5, '1.5×'], [2, '2×']] },
  { key: 'background', label: '后台播放', options: [[0, '关闭'], [1, '开启'], [2, '画中画']] },
  { key: 'buffer', label: '缓冲大小', options: Array.from({ length: 10 }, (_, i) => [i + 1, String(i + 1)]) },
  { key: 'adblock', label: '广告过滤', kind: 'boolean' },
  { key: 'autoUpdate', label: '自动检查更新', kind: 'boolean' },
  { key: 'danmakuLoad', label: '加载弹幕', kind: 'boolean' },
  { key: 'danmakuShow', label: '显示弹幕', kind: 'boolean' },
  { key: 'danmakuAuto', label: '自动加载弹幕', kind: 'boolean' },
  { key: 'danmakuTextBold', label: '弹幕粗体', kind: 'boolean' },
  { key: 'danmakuTextScale', label: '弹幕字号比例', kind: 'number', min: 0.5, max: 3, step: 0.1 },
  { key: 'danmakuTransparency', label: '弹幕透明度', kind: 'number', min: 0, max: 0.9, step: 0.1 },
  { key: 'danmakuDurationMs', label: '滚动弹幕持续时间（毫秒）', kind: 'number', min: 3000, max: 15000, step: 500 },
  { key: 'danmakuFixedDurationMs', label: '固定弹幕持续时间（毫秒）', kind: 'number', min: 2000, max: 10000, step: 500 },
  { key: 'danmakuTimeOffsetMs', label: '弹幕时间偏移（毫秒）', kind: 'number', min: -300000, max: 300000, step: 100 },
  { key: 'danmakuMaxOnScreen', label: '屏幕最大弹幕数', kind: 'number', min: 10, max: 500 },
  { key: 'danmakuScrollAreaRatio', label: '滚动弹幕显示区域', kind: 'number', min: 0.1, max: 1, step: 0.1 },
  { key: 'danmakuMaxScrollLines', label: '滚动弹幕行数', kind: 'number', min: 0, max: 20 },
  { key: 'danmakuMaxTopLines', label: '顶部弹幕行数', kind: 'number', min: 0, max: 10 },
  { key: 'danmakuMaxBottomLines', label: '底部弹幕行数', kind: 'number', min: 0, max: 10 },
  { key: 'danmakuLineSpacing', label: '弹幕行间距', kind: 'number', min: 1, max: 2, step: 0.1 },
  { key: 'danmakuScrollGapRatio', label: '滚动弹幕间距', kind: 'number', min: 0, max: 5, step: 0.1 },
  { key: 'danmakuShowScroll', label: '显示滚动弹幕', kind: 'boolean' },
  { key: 'danmakuShowTop', label: '显示顶部弹幕', kind: 'boolean' },
  { key: 'danmakuShowBottom', label: '显示底部弹幕', kind: 'boolean' },
  { key: 'preloadEnabled', label: '启用预加载', kind: 'boolean' },
  { key: 'preloadNextEpisode', label: '预加载下一集', kind: 'boolean' },
  { key: 'preloadThreads', label: '预加载线程数', kind: 'number', min: 1, max: 10 },
  { key: 'preloadSizeMb', label: '预加载大小（MiB）', kind: 'number', min: 128, max: 4096 },
  { key: 'preloadTimeSeconds', label: '预加载时长（秒）', kind: 'number', min: 20, max: 120 },
  { key: 'audioPassThrough', label: '音频直通', kind: 'boolean' },
  { key: 'audioPrefer', label: '优先音频解码器', kind: 'boolean' },
  { key: 'videoPrefer', label: '优先视频解码器', kind: 'boolean' },
  { key: 'preferAAC', label: '优先 AAC', kind: 'boolean' },
  { key: 'tunnel', label: '隧道播放', kind: 'boolean' },
];

export function NativeSettings({ model, tv = false }: { model: NativeAppModel; tv?: boolean }) {
  const [tool, setTool] = useState<'live' | 'backup' | 'restore' | 'authorization' | null>(null);
  const [url, setUrl] = useState('');
  const [configurationOpen, setConfigurationOpen] = useState(false);
  const [openSelect, setOpenSelect] = useState('');
  const [saving, setSaving] = useState(false);
  const [editor, setEditor] = useState<'mpv' | 'userAgent' | null>(null);
  const [editorContent, setEditorContent] = useState('');
  const [editorError, setEditorError] = useState('');
  const [managedOptions, setManagedOptions] = useState<string[]>([]);
  const [originalContent, setOriginalContent] = useState('');
  const mpv = model.settings.engine === 1;
  const visibleSettings = settings.filter(item => tv ? (item.key === 'libass' ? !mpv : item.key === 'mpvGpuNext' || item.key === 'mpvVulkan' ? mpv : true) : mobileSettingKeys.has(item.key) && (item.key === 'preloadEnabled' || !item.key.startsWith('preload') || model.settings.preloadEnabled === true));
  useNativeBack(() => { if (openSelect) setOpenSelect(''); else if (!saving) { if (editor) setEditor(null); else setConfigurationOpen(false); } }, 20, configurationOpen || Boolean(openSelect) || Boolean(editor));
  const sites = Array.isArray(model.bootstrap?.config.sites) ? model.bootstrap.config.sites as { key: string; name: string }[] : [];
  async function saveConfiguration() {
    setSaving(true);
    const result = await model.operation('config.set', { url: url.trim() });
    setSaving(false);
    if (result) { setConfigurationOpen(false); location.reload(); }
  }
  async function openEditor(kind: 'mpv' | 'userAgent') {
    setEditor(kind); setEditorError(''); setManagedOptions([]); setEditorContent('');
    if (kind === 'userAgent') { setEditorContent(String(model.settings.userAgent ?? '')); return; }
    setSaving(true);
    const result = await model.operation<{ content: string; managedOptions: string[] }>('settings.mpv.get');
    setSaving(false);
    if (result) { setEditorContent(result.content); setOriginalContent(result.content); setManagedOptions(result.managedOptions); }
    else setEditor(null);
  }
  async function saveEditor() {
    setSaving(true); setEditorError('');
    const saved = editor === 'mpv' ? await model.operation('settings.mpv.set', { content: editorContent }) : await model.setting('userAgent', editorContent);
    setSaving(false);
    if (saved) setEditor(null);
    else setEditorError('保存失败，请检查输入后重试。');
  }
  if (tool === 'authorization') return <NativeAuthorization model={model} tv={tv} onClose={() => setTool(null)} />;
  if (tool) return <NativeTools model={model} kind={tool} tv={tv} onClose={() => setTool(null)} />;
  return <>
    <section className={tv ? 'tv-settings' : 'native-settings preferences-content'} aria-label="播放与显示设置">
      <h2>播放与显示</h2>
      {visibleSettings.map(item => <label className={tv ? 'tv-setting-row' : 'native-setting-row'} key={item.key}>
        <span>{item.label}</span>
        {'kind' in item && item.kind === 'boolean' ? <Switch disabled={item.key === 'mpvVulkan' && model.settings.mpvVulkanSupported === false} data-tv-focus={'setting-' + item.key} checked={model.settings[item.key] === true} onChange={(_, value) => void model.setting(item.key, value)} slotProps={{ input: { 'aria-label': item.label } }} />
          : 'kind' in item ? <TextField key={String(model.settings[item.key])} type="number" size="small" defaultValue={typeof model.settings[item.key] === 'number' ? model.settings[item.key] : ''} slotProps={{ htmlInput: { min: item.min, max: item.max, step: item.step ?? 1, 'aria-label': item.label, 'data-tv-focus': 'setting-' + item.key } }} onBlur={event => { const value = Number(event.target.value); if (event.target.value !== '' && value !== model.settings[item.key]) void model.setting(item.key, value); }} />
          : <Select size="small" open={openSelect === item.key} onOpen={() => setOpenSelect(item.key)} onClose={() => setOpenSelect('')} value={model.settings[item.key] === undefined ? '' : model.settings[item.key] as string | number} inputProps={{ 'aria-label': item.label, 'data-tv-focus': 'setting-' + item.key }}
            onChange={event => { const value = item.key === 'displayMode' ? event.target.value : Number(event.target.value); void model.setting(item.key, value); }}>
            {item.options.map(([value, label]) => <MenuItem key={value} value={value}>{label}</MenuItem>)}
          </Select>}
      </label>)}
      {tv && <>
      {mpv && <button className={tv ? 'tv-setting-row' : 'native-setting-row'} data-tv-focus="mpv-config" onClick={() => void openEditor('mpv')}><span>MPV 配置</span><span>编辑</span></button>}
      {mpv && model.settings.mpvVulkanSupported === false && <p className="muted">当前设备不支持 MPV Vulkan。</p>}
      <button className={tv ? 'tv-setting-row' : 'native-setting-row'} data-tv-focus="user-agent" onClick={() => void openEditor('userAgent')}><span>User-Agent</span><span>修改</span></button>
      <h2>资源与应用</h2>
      {tv && <button className="tv-setting-row" data-tv-focus="authorizations" onClick={() => setTool('authorization')}><span>授权管理</span><span>K-K授权 / U-C授权</span></button>}
      {sites.length > 0 && <label className={tv ? 'tv-setting-row' : 'native-setting-row'}><span>当前站点</span><Select size="small" value={String(model.bootstrap?.config.currentHomeKey ?? '')} open={openSelect === 'site'} onOpen={() => setOpenSelect('site')} onClose={() => setOpenSelect('')} inputProps={{ 'aria-label': '当前站点', 'data-tv-focus': 'setting-site' }} onChange={event => void model.selectSite(String(event.target.value))}>{sites.map(site => <MenuItem key={site.key} value={site.key}>{site.name}</MenuItem>)}</Select></label>}
      <button className={tv ? 'tv-setting-row' : 'native-setting-row'} data-tv-focus="config" onClick={() => { setUrl(''); setConfigurationOpen(true); }}><span>资源配置</span><span>修改配置地址</span></button>
      <button className={tv ? 'tv-setting-row' : 'native-setting-row'} data-tv-focus="resource-status" onClick={async () => { const value = await model.operation<{ lastResult?: string; running?: boolean }>('resources.status'); if (value) model.setError(value.running ? '资源正在更新' : value.lastResult || '资源状态已读取'); }}><span>资源更新状态</span><span>查看</span></button>
      <button className={tv ? 'tv-setting-row' : 'native-setting-row'} data-tv-focus="resource-update" onClick={() => void model.operation('resources.update')}><span>立即更新资源</span><span>更新</span></button>
      <button className={tv ? 'tv-setting-row' : 'native-setting-row'} data-tv-focus="app-update" onClick={() => void model.operation('update.check')}><span>版本更新</span><span>{model.bootstrap?.version}</span></button>
      <h2>其他功能</h2>
      {([['live', '直播'], ['backup', '备份设置'], ['restore', '恢复备份']] as const).map(([target, label]) => <button key={target} className={tv ? 'tv-setting-row' : 'native-setting-row'} data-tv-focus={'tool-' + target} onClick={() => setTool(target)}>{label}</button>)}
      <button className={tv ? 'tv-setting-row' : 'native-setting-row'} data-tv-focus="files" onClick={() => void model.operation('platform.open', { target: 'files' })}>本地文件</button>
      </>}
    </section>
    <Dialog open={Boolean(editor)} onClose={() => !saving && setEditor(null)} fullWidth maxWidth="sm" aria-labelledby="native-editor-title">
      <DialogTitle id="native-editor-title">{editor === 'mpv' ? 'MPV 配置' : 'User-Agent'}</DialogTitle>
      <DialogContent>
        {editor === 'mpv' ? <><p className="muted">界面设置优先，重进播放页生效。</p>{editorContent === originalContent && managedOptions.length > 0 && <p role="status">界面设置将覆盖：{managedOptions.join(', ')}</p>}</> : <p className="muted">留空恢复默认 User-Agent。</p>}
        <TextField autoFocus fullWidth multiline={editor === 'mpv'} minRows={editor === 'mpv' ? 10 : undefined} maxRows={editor === 'mpv' ? 16 : undefined} label={editor === 'mpv' ? '配置内容' : 'User-Agent'} value={editorContent} onChange={event => setEditorContent(event.target.value)} disabled={saving} slotProps={{ htmlInput: { maxLength: editor === 'mpv' ? 16000 : 2048, 'data-tv-focus': 'native-editor-content' } }} />
        {editorError && <p role="alert">{editorError}</p>}
      </DialogContent>
      <DialogActions><Button disabled={saving} onClick={() => setEditor(null)}>取消</Button><Button disabled={saving} onClick={() => void saveEditor()}>{saving ? '正在保存…' : '保存'}</Button></DialogActions>
    </Dialog>
    <Dialog open={configurationOpen} onClose={() => !saving && setConfigurationOpen(false)} fullWidth maxWidth="sm" aria-labelledby="resource-config-title">
      <DialogTitle id="resource-config-title">资源配置</DialogTitle>
      <DialogContent><TextField autoFocus fullWidth label="配置地址" placeholder="输入新配置地址" value={url} onChange={event => setUrl(event.target.value)} disabled={saving} /></DialogContent>
      <DialogActions><Button disabled={saving} onClick={() => setConfigurationOpen(false)}>取消</Button><Button disabled={saving || !url.trim()} onClick={() => void saveConfiguration()}>{saving ? '正在加载…' : '保存并加载'}</Button></DialogActions>
    </Dialog>
  </>;
}
