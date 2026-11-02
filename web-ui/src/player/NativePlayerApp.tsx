import { useEffect, useRef, useState } from 'react';
import { Button, CircularProgress, ClickAwayListener, Drawer, GlobalStyles, IconButton, MenuItem, MenuList, Paper, Slider, TextField } from '@mui/material';
import { Icon } from '../components/Icon';
import { EpisodeLabel, episodeFileName } from '../components/EpisodeLabel';
import { PlayerIcon, PlayerSurface } from './PlayerChrome';
import { readNativePlayerState, timeLabelMs, type NativePlayerCommand, type NativePlayerState } from './nativePlayer';
import { usePlayerGestures } from './usePlayerGestures';
import { usePlayerVisibility } from './usePlayerVisibility';

/** Transparent controls only; Android owns video, source resolution, orientation and system bars. */
export function NativePlayerApp() {
  const [state, setState] = useState<NativePlayerState | null>(null);
  const [connectionError, setConnectionError] = useState('');
  const [episodesOpen, setEpisodesOpen] = useState(false);
  const [speedOpen, setSpeedOpen] = useState(false);
  const [searchKeyword, setSearchKeyword] = useState('');
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [dragPosition, setDragPosition] = useState<number | null>(null);
  const speedButton = useRef<HTMLButtonElement>(null);
  const hasPanel = episodesOpen || speedOpen || settingsOpen;
  const chrome = usePlayerVisibility(Boolean(state?.playWhenReady), hasPanel || dragPosition !== null);

  function send(command: NativePlayerCommand) {
    try {
      if (!window.NativePlayer) { setConnectionError('播放器连接不可用'); return; }
      window.NativePlayer.postMessage(JSON.stringify(command));
    } catch { setConnectionError('播放器连接失败'); }
  }

  const gestures = usePlayerGestures(send, hasPanel || !state);

  useEffect(() => {
    const receive = (event: Event) => {
      const next = readNativePlayerState((event as CustomEvent<unknown>).detail);
      if (!next) { setConnectionError('播放器状态不可用'); return; }
      setState(next);
      setConnectionError('');
    };
    const back = () => { setEpisodesOpen(false); setSpeedOpen(false); setSettingsOpen(false); chrome.show(); };
    const show = () => chrome.show();
    const hide = () => chrome.hide();
    window.addEventListener('native-player-state', receive);
    window.addEventListener('native-player-back', back);
    window.addEventListener('native-player-show', show);
    window.addEventListener('native-player-hide', hide);
    send({ action: 'ready' });
    return () => {
      window.removeEventListener('native-player-state', receive);
      window.removeEventListener('native-player-back', back);
      window.removeEventListener('native-player-show', show);
      window.removeEventListener('native-player-hide', hide);
    };
  }, []);

  useEffect(() => { send({ action: 'panel', open: hasPanel }); }, [hasPanel]);
  useEffect(() => {
    const navigate = (event: KeyboardEvent) => {
      if (!event.key.startsWith('Arrow')) return;
      chrome.show();
      const root = document.querySelector('[role="dialog"]') ?? document.querySelector('[data-testid="native-player-controls"]');
      if (!root) return;
      const controls = [...root.querySelectorAll<HTMLElement>('button, [role="menuitem"], input')]
        .filter(node => node.getClientRects().length > 0 && !node.matches(':disabled') && !node.closest('[inert]'));
      const current = document.activeElement as HTMLElement;
      if (current?.matches('input[type="range"]')) return;
      event.preventDefault();
      if (!controls.includes(current)) { controls[0]?.focus(); return; }
      const from = current.getBoundingClientRect();
      const horizontal = event.key === 'ArrowLeft' || event.key === 'ArrowRight';
      const sign = event.key === 'ArrowLeft' || event.key === 'ArrowUp' ? -1 : 1;
      const next = controls.filter(node => node !== current).map(node => {
        const to = node.getBoundingClientRect();
        const dx = to.left + to.width / 2 - from.left - from.width / 2;
        const dy = to.top + to.height / 2 - from.top - from.height / 2;
        return { node, forward: (horizontal ? dx : dy) * sign, score: Math.abs(horizontal ? dx : dy) + 2 * Math.abs(horizontal ? dy : dx) };
      }).filter(item => item.forward > 2).sort((a, b) => a.score - b.score)[0];
      next?.node.focus();
    };
    window.addEventListener('keydown', navigate);
    return () => window.removeEventListener('keydown', navigate);
  }, []);

  useEffect(() => { setDragPosition(null); }, [state?.revision]);

  function closeSpeed() { speedButton.current?.focus(); setSpeedOpen(false); }
  const position = dragPosition ?? state?.positionMs ?? 0;
  const error = connectionError || state?.error;
  const status = state && (error || state.buffering) ? <div className="player-status" role={error ? 'alert' : 'status'}>
    {error ? <span>{error}</span> : <><CircularProgress size={16} color="inherit" /><span>缓冲中…</span>
      <span className="player-network-speed">{state.networkSpeed || '测速中…'}</span></>}
  </div> : null;
  const selectionStyle = (selected: boolean) => ({ '&&': { minWidth: 0, padding: '4px', border: '1px solid',
    borderColor: selected ? '#b49ba3' : 'rgba(255,255,255,.14)', background: selected ? '#57434b' : 'rgba(255,255,255,.04)',
    '&:hover': { background: selected ? '#65505a' : 'rgba(255,255,255,.10)' } } });

  return <>
    <GlobalStyles styles={{ 'html, body, #root': { width: '100%', height: '100%', background: 'transparent', overflow: 'hidden' } }} />
    <PlayerSurface data-testid="native-player-controls" data-controls-visible={chrome.visible} data-buffering={Boolean(state?.buffering && !error)} {...chrome.surfaceEvents} {...gestures}
      onPointerDown={event => { chrome.surfaceEvents.onPointerDown(); gestures.onPointerDown(event); }}
      onPointerUp={event => { chrome.surfaceEvents.onPointerUp(); gestures.onPointerUp(event); }}
      onPointerCancel={event => { chrome.surfaceEvents.onPointerCancel(); gestures.onPointerCancel(event); }} style={{ height: '100dvh', minHeight: 0, background: 'transparent', touchAction: hasPanel ? 'auto' : 'none', containerType: 'inline-size', containerName: 'player' }}>
      {!state ? <div role="status" style={{ height: '100%', display: 'grid', placeItems: 'center', fontSize: 13 }}>{connectionError || '正在连接播放器…'}</div>
        : <div className="player-controls" role="group" aria-label="播放器控件" inert={!chrome.visible} aria-hidden={!chrome.visible}>
          <div className="player-top"><span className="player-title">{state.title}{state.episodeTitle ? ` · ${state.episodeTitle}` : ''}</span>
            <IconButton aria-label="播放设置" onClick={() => { setSettingsOpen(value => !value); setSpeedOpen(false); setEpisodesOpen(false); }}><PlayerIcon name="settings" /></IconButton></div>
          <div className="player-center" style={{ position: 'relative' }}>
            {!error && <>
              <IconButton disableRipple aria-label={state.live ? '上一个频道' : '上一集'} disabled={!state.canPrevious} onClick={() => send({ action: 'previous' })}><PlayerIcon name="previous" /></IconButton>
              <IconButton disableRipple className="player-main-button" aria-label={state.playWhenReady ? '暂停' : '播放'} onClick={() => send({ action: state.playWhenReady ? 'pause' : 'play' })}><PlayerIcon name={state.playWhenReady ? 'pause' : 'play'} size={28} /></IconButton>
              <IconButton disableRipple aria-label={state.live ? '下一个频道' : '下一集'} disabled={!state.canNext} onClick={() => send({ action: 'next' })}><PlayerIcon name="next" /></IconButton>
            </>}
          </div>
          <div className="player-bottom">
            <div className="player-timeline"><span className="player-time">{timeLabelMs(position)}</span>
              <Slider aria-label="播放进度" min={0} max={Math.max(1, state.durationMs)} step={1000} value={Math.min(position, Math.max(1, state.durationMs))} disabled={!state.canSeek}
                onChange={(_, value) => setDragPosition(value as number)}
                onChangeCommitted={(_, value) => { send({ action: 'seek', value: value as number }); setDragPosition(null); }} getAriaValueText={timeLabelMs} />
              <span className="player-time player-duration">{timeLabelMs(state.durationMs)}</span></div>
            <div className="player-actions">
              <Button ref={speedButton} className="player-speed-button" variant="text" disableRipple aria-label="播放倍速" aria-haspopup="menu" aria-expanded={speedOpen} onClick={() => { setEpisodesOpen(false); setSpeedOpen(value => !value); }}>{state.speed}× 倍速</Button>
              <span className="player-action-space" />
              {!state.externalPlayback && <Button aria-label={state.live ? '频道' : '选集'} startIcon={<PlayerIcon name="episodes" size={18} />} onClick={() => { setSpeedOpen(false); setEpisodesOpen(true); }}>{state?.live ? '频道' : '选集'}</Button>}
              <IconButton aria-label={state.fullscreen ? '退出全屏' : '全屏'} onClick={() => { setSpeedOpen(false); setEpisodesOpen(false); send({ action: state.fullscreen ? 'exitFullscreen' : 'fullscreen' }); }}><PlayerIcon name={state.fullscreen ? 'collapse' : 'expand'} /></IconButton>
            </div>
          </div>
        </div>}
      {status && <div className="player-status-overlay">{status}</div>}
      {state?.gestureFeedback && <div role="status" style={{ position: 'absolute', top: '15%', left: '50%', transform: 'translateX(-50%)', padding: '6px 12px', borderRadius: 6, background: state.gestureSpeedActive ? 'transparent' : 'rgba(0,0,0,.7)', color: 'white', fontSize: 13, pointerEvents: 'none' }}>{state.gestureFeedback}</div>}
      {state && settingsOpen && <Paper role="dialog" aria-label="播放设置" sx={{ position: 'absolute', right: 12, top: 44, zIndex: 3, background: '#24272b', color: '#fff', maxHeight: '75%', overflow: 'auto' }}>
        {!state.live && !state.externalPlayback && <TextField size="small" value={searchKeyword} onChange={event => setSearchKeyword(event.target.value)} placeholder={state.title} label="字幕/弹幕搜索词" sx={{ m: 1, input: { color: '#fff' }, label: { color: '#bbb' } }} />}
        <MenuList autoFocusItem>
          {!state.live && !state.externalPlayback && <><MenuItem onClick={() => send({ action: 'subtitleSearch', keyword: searchKeyword.trim() || state.title })}>搜索字幕</MenuItem>
          <MenuItem onClick={() => send({ action: 'danmakuSearch', keyword: searchKeyword.trim() || state.title })}>搜索弹幕</MenuItem>
          {state.search?.status && <MenuItem disabled>{state.search.status}</MenuItem>}
          {state.search?.items.map(item => <MenuItem key={item.id} onClick={() => send({ action: 'searchSelect', id: item.id })}>{item.name}</MenuItem>)}</>}
          {state.rotateSupported && <MenuItem onClick={() => send({ action: 'rotate' })}>旋转屏幕</MenuItem>}
          <MenuItem onClick={() => send({ action: 'scale' })}>画面比例：{state.scaleName ?? '默认'}</MenuItem>
          {!state.live && !state.externalPlayback && <><MenuItem onClick={() => send({ action: 'opening' })}>在当前位置设置片头（{Math.floor((state.openingMs ?? 0) / 1000)} 秒）</MenuItem>
          <MenuItem onClick={() => send({ action: 'resetOpening' })}>取消跳过片头</MenuItem>
          <MenuItem onClick={() => send({ action: 'ending' })}>在当前位置设置片尾（{Math.floor((state.endingMs ?? 0) / 1000)} 秒）</MenuItem>
          <MenuItem onClick={() => send({ action: 'resetEnding' })}>取消跳过片尾</MenuItem>
          <MenuItem onClick={() => send({ action: 'chooseSubtitle' })}>加载本地字幕</MenuItem>
          <MenuItem onClick={() => send({ action: 'chooseDanmaku' })}>加载本地弹幕</MenuItem>
          <MenuItem onClick={() => send({ action: 'danmakuVisible', enabled: !state.options?.danmakuVisible })}>弹幕：{state.options?.danmakuVisible ? '显示' : '隐藏'}</MenuItem></>}
          {state.live && <>
            {state.liveGroups?.map(item => <MenuItem key={item.id} selected={item.selected} disabled={!item.enabled} onClick={() => send({ action: 'liveGroup', id: item.id, revision: state.revision })}>频道分组：{item.name}</MenuItem>)}
            <MenuItem onClick={() => send({ action: 'liveFavorite' })}>{state.favorite ? '取消收藏频道' : '收藏频道'}</MenuItem>
            <MenuItem onClick={() => send({ action: 'liveInvert' })}>反向换台：{state.invert ? '开' : '关'}</MenuItem>
            <MenuItem onClick={() => send({ action: 'liveAcross' })}>跨分组换台：{state.across ? '开' : '关'}</MenuItem>
            <MenuItem onClick={() => send({ action: 'liveAutoChange' })}>失败自动换线：{state.autoChange ? '开' : '关'}</MenuItem>
            {state.epg?.map(item => <MenuItem key={item.id} selected={item.selected} disabled={!item.enabled} onClick={() => send({ action: 'liveEpg', id: item.id, revision: state.revision })}>节目回看：{item.name}</MenuItem>)}
          </>}
          {state.castSupported && <MenuItem onClick={() => send({ action: 'castDiscover' })}>发现投屏设备</MenuItem>}
          {state.castStatus && <MenuItem disabled>{state.castStatus}</MenuItem>}
          {state.castDevices?.map(item => <MenuItem key={item.id} onClick={() => send({ action: 'cast', id: item.id })}>投屏到：{item.name}</MenuItem>)}
          <MenuItem onClick={() => send({ action: 'engine', value: state.options?.engine === 1 ? 0 : 1 })}>播放器内核：{state.options?.engine === 1 ? 'MPV' : 'ExoPlayer'}</MenuItem>
          <MenuItem onClick={() => send({ action: 'decode' })}>切换软硬解码</MenuItem>
          <MenuItem onClick={() => send({ action: 'replay' })}>重新播放</MenuItem>
          <MenuItem onClick={() => send({ action: 'refresh' })}>重新加载</MenuItem>
          {(['chapters', 'editions', 'parses', 'qualities', 'danmakus'] as const).map(kind => (kind === 'parses' && state.fullscreen ? [] : state.options?.[kind])?.map(option => <MenuItem key={option.id} selected={option.selected} disabled={!option.enabled} onClick={() => send({ action: kind === 'chapters' ? 'chapter' : kind === 'editions' ? 'edition' : kind === 'parses' ? 'parse' : kind === 'danmakus' ? 'danmaku' : 'quality', id: option.id })}>
            {{chapters: '章节', editions: '版本', parses: '解析', qualities: '画质', danmakus: '弹幕'}[kind]}：{option.name}
          </MenuItem>))}
          {state.tracks?.map(track => <MenuItem key={track.id} disabled={!track.enabled} selected={track.selected} onClick={() => send({ action: 'track', id: track.id })}>
            {track.type === 1 ? '音轨' : track.type === 2 ? '视频' : track.type === 3 ? '字幕' : '轨道'}：{track.name}{track.selected ? ' ✓' : ''}
          </MenuItem>)}
          <MenuItem onClick={() => setSettingsOpen(false)}>关闭</MenuItem>
        </MenuList>
      </Paper>}
      {state && speedOpen && <ClickAwayListener onClickAway={closeSpeed}><Paper sx={{ position: 'absolute', left: 12, bottom: 48, maxHeight: 'calc(100% - 60px)', overflowY: 'auto', background: '#24272b', color: '#fff', zIndex: 2,
        '& .MuiMenuItem-root': { minHeight: 40, fontSize: 13 }, '& .Mui-selected': { background: '#4c4246' } }}>
        <MenuList autoFocusItem aria-label="倍速选项" onKeyDown={event => { if (event.key === 'Escape') { event.stopPropagation(); closeSpeed(); } }}>
          {[0.5, 0.75, 1, 1.25, 1.5, 2].map(value => <MenuItem key={value} selected={state.speed === value} onClick={() => { send({ action: 'speed', value }); closeSpeed(); }}>{value}×{value === 1 ? ' 正常' : ''}</MenuItem>)}
        </MenuList>
      </Paper></ClickAwayListener>}
      {/* Focusing the off-screen paper scrolls the clipped video host during Slide's first frame. */}
      <Drawer anchor="right" open={episodesOpen} onClose={() => setEpisodesOpen(false)} ModalProps={{ disablePortal: true, disableScrollLock: true, disableAutoFocus: true }}
        slotProps={{ transition: { onEntered: node => node.focus({ preventScroll: true }) },
          paper: { role: 'dialog', 'aria-label': '播放线路与选集', 'aria-modal': true }, backdrop: { sx: { position: 'absolute', background: 'rgba(0,0,0,.22)' } } }}
        sx={{ position: 'absolute', inset: 0, '& .MuiDrawer-paper': { position: 'absolute', width: 'min(100%, clamp(264px, 36%, 380px))', height: '100%', borderRadius: 0,
          borderLeft: '1px solid rgba(255,255,255,.12)', color: '#fff', background: 'rgba(22,25,29,.96)', boxShadow: '-12px 0 36px rgba(0,0,0,.25)' } }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexShrink: 0, padding: '12px 12px 8px 20px', borderBottom: '1px solid rgba(255,255,255,.10)' }}>
          <div><div style={{ fontSize: 16, fontWeight: 500 }}>{state?.live ? '频道' : '选集'}{state?.detail?.scanning && <span className="episode-scan-status" role="status">正在扫描…</span>}</div><div style={{ fontSize: 12, color: '#b9bdc3', marginTop: 4 }}>{state?.episodeTitle ? state.live ? state.episodeTitle : episodeFileName(state.episodeTitle) : (state?.live ? '尚未选择频道' : '尚未选择集数')} · 共{state?.episodes.length ?? 0}{state?.live ? '个频道' : '集'}</div></div>
          <IconButton aria-label="关闭选集" onClick={() => setEpisodesOpen(false)}><PlayerIcon name="close" size={20} /></IconButton>
        </div>
        <div data-testid="native-source-header" style={{ flexShrink: 0, padding: '12px 16px 14px', borderBottom: '1px solid rgba(255,255,255,.10)', maxHeight: '42%', overflowY: 'auto' }}>
          <div style={{ fontSize: 12, color: '#b9bdc3', marginBottom: 8 }}>播放线路</div>
          <div role="group" aria-label="播放线路" style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 8 }}>
            {state?.sources.map(item => <Button startIcon={item.netdisk ? <Icon name="netdisk" size={16} /> : undefined} key={item.id} aria-label={`切换到${item.name}`} aria-pressed={item.selected} disabled={!item.enabled}
              onClick={() => send({ action: 'source', id: item.id, revision: state.revision })}
              sx={{ ...selectionStyle(item.selected), '&&': { ...selectionStyle(item.selected)['&&'], minHeight: 36, fontSize: 11, whiteSpace: 'normal', lineHeight: '16px', overflowWrap: 'anywhere' } }}>{item.name}</Button>)}
          </div>
          {state?.sources.length === 0 && <div role="status" style={{ fontSize: 12, color: '#b9bdc3' }}>暂无可用线路</div>}
        </div>
        <div data-testid="native-episode-scroll" style={{ overflowY: 'auto', padding: 16, minHeight: 0, flex: 1 }}>
          <div style={{ fontSize: 12, color: '#b9bdc3', marginBottom: 12 }}>{state?.live ? '当前分组频道' : '全部选集'}</div>
          {state?.detail?.scanError && <p className="episode-scan-error" role="status">扫描未完成：{state.detail.scanError}</p>}
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, minmax(0, 1fr))', gap: 8 }}>
            {state?.episodes.map((item, index) => <Button key={item.id} className={state.live ? undefined : 'episode-tile'} title={state.live ? item.name : episodeFileName(item.name)} aria-label={state.live ? item.name : episodeFileName(item.name)} aria-pressed={item.selected}
              onClick={() => { send({ action: 'episode', id: item.id, revision: state.revision }); setEpisodesOpen(false); }}
              sx={{ ...selectionStyle(item.selected), '&&': { ...selectionStyle(item.selected)['&&'], minHeight: 44, fontSize: 12, overflowWrap: 'anywhere' } }}>{state.live ? item.name : <EpisodeLabel name={item.name} number={index + 1} />}</Button>)}
          </div>
          {state?.episodes.length === 0 && <div role="status" style={{ fontSize: 12, color: '#b9bdc3' }}>暂无可用选集</div>}
        </div>
      </Drawer>
    </PlayerSurface>
  </>;
}
