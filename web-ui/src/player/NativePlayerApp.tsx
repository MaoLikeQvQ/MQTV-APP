import { useEffect, useRef, useState } from 'react';
import { Button, CircularProgress, ClickAwayListener, Drawer, GlobalStyles, IconButton, MenuItem, MenuList, Paper, Slider } from '@mui/material';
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
  const [dragPosition, setDragPosition] = useState<number | null>(null);
  const speedButton = useRef<HTMLButtonElement>(null);
  const hasPanel = episodesOpen || speedOpen;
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
    const back = () => { setEpisodesOpen(false); setSpeedOpen(false); chrome.show(); };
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
            <IconButton aria-label="播放设置" onClick={() => send({ action: 'settings' })}><PlayerIcon name="settings" /></IconButton></div>
          <div className="player-center" style={{ position: 'relative' }}>
            {!error && <>
              <IconButton disableRipple aria-label="上一集" disabled={!state.canPrevious} onClick={() => send({ action: 'previous' })}><PlayerIcon name="previous" /></IconButton>
              <IconButton disableRipple className="player-main-button" aria-label={state.playWhenReady ? '暂停' : '播放'} onClick={() => send({ action: state.playWhenReady ? 'pause' : 'play' })}><PlayerIcon name={state.playWhenReady ? 'pause' : 'play'} size={28} /></IconButton>
              <IconButton disableRipple aria-label="下一集" disabled={!state.canNext} onClick={() => send({ action: 'next' })}><PlayerIcon name="next" /></IconButton>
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
              <Button aria-label="选集" startIcon={<PlayerIcon name="episodes" size={18} />} onClick={() => { setSpeedOpen(false); setEpisodesOpen(true); }}>选集</Button>
              <IconButton aria-label={state.fullscreen ? '退出全屏' : '全屏'} onClick={() => { setSpeedOpen(false); setEpisodesOpen(false); send({ action: state.fullscreen ? 'exitFullscreen' : 'fullscreen' }); }}><PlayerIcon name={state.fullscreen ? 'collapse' : 'expand'} /></IconButton>
            </div>
          </div>
        </div>}
      {status && <div className="player-status-overlay">{status}</div>}
      {state?.gestureFeedback && <div role="status" style={{ position: 'absolute', top: '15%', left: '50%', transform: 'translateX(-50%)', padding: '6px 12px', borderRadius: 6, background: state.gestureSpeedActive ? 'transparent' : 'rgba(0,0,0,.7)', color: 'white', fontSize: 13, pointerEvents: 'none' }}>{state.gestureFeedback}</div>}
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
          <div><div style={{ fontSize: 16, fontWeight: 500 }}>选集</div><div style={{ fontSize: 12, color: '#b9bdc3', marginTop: 4 }}>{state?.episodeTitle || '尚未选择集数'} · 共{state?.episodes.length ?? 0}集</div></div>
          <IconButton aria-label="关闭选集" onClick={() => setEpisodesOpen(false)}><PlayerIcon name="close" size={20} /></IconButton>
        </div>
        <div data-testid="native-source-header" style={{ flexShrink: 0, padding: '12px 16px 14px', borderBottom: '1px solid rgba(255,255,255,.10)', maxHeight: '42%', overflowY: 'auto' }}>
          <div style={{ fontSize: 12, color: '#b9bdc3', marginBottom: 8 }}>播放线路</div>
          <div role="group" aria-label="播放线路" style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 8 }}>
            {state?.sources.map(item => <Button key={item.id} aria-label={`切换到${item.name}`} aria-pressed={item.selected} disabled={!item.enabled}
              onClick={() => send({ action: 'source', id: item.id, revision: state.revision })}
              sx={{ ...selectionStyle(item.selected), '&&': { ...selectionStyle(item.selected)['&&'], minHeight: 36, fontSize: 11, whiteSpace: 'normal', lineHeight: '16px', overflowWrap: 'anywhere' } }}>{item.name}</Button>)}
          </div>
          {state?.sources.length === 0 && <div role="status" style={{ fontSize: 12, color: '#b9bdc3' }}>暂无可用线路</div>}
        </div>
        <div data-testid="native-episode-scroll" style={{ overflowY: 'auto', padding: 16, minHeight: 0, flex: 1 }}>
          <div style={{ fontSize: 12, color: '#b9bdc3', marginBottom: 12 }}>全部选集</div>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, minmax(0, 1fr))', gap: 8 }}>
            {state?.episodes.map(item => <Button key={item.id} aria-label={item.name} aria-pressed={item.selected}
              onClick={() => { send({ action: 'episode', id: item.id, revision: state.revision }); setEpisodesOpen(false); }}
              sx={{ ...selectionStyle(item.selected), '&&': { ...selectionStyle(item.selected)['&&'], minHeight: 44, fontSize: 12, overflowWrap: 'anywhere' } }}>{item.name}</Button>)}
          </div>
          {state?.episodes.length === 0 && <div role="status" style={{ fontSize: 12, color: '#b9bdc3' }}>暂无可用选集</div>}
        </div>
      </Drawer>
    </PlayerSurface>
  </>;
}
