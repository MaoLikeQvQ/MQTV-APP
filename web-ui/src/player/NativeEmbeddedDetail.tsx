import { useEffect, useRef, useState } from 'react';
import { Button, ButtonBase, Dialog, DialogActions, DialogContent, DialogTitle, GlobalStyles, IconButton } from '@mui/material';
import { Icon } from '../components/Icon';
import { EpisodeLabel, episodeFileName, numberedEpisodes } from '../components/EpisodeLabel';
import { readNativePlayerState, type NativePlayerState } from './nativePlayer';

/** Android places its video and control WebView in this page's measured slot. */
export function NativeEmbeddedDetail() {
  const [state, setState] = useState<NativePlayerState | null>(null);
  const [error, setError] = useState('');
  const [expanded, setExpanded] = useState(false);
  const [reverse, setReverse] = useState(false);
  const [panel, setPanel] = useState<'sources' | 'episodes' | null>(null);
  const [size, setSize] = useState({ width: innerWidth, height: innerHeight });
  const video = useRef<HTMLDivElement>(null);
  const backRef = useRef<() => void>(() => {});
  const landscape = size.width > size.height;
  const profile = state?.detail?.deviceProfile === 'tablet' ? 'tablet' : 'phone';
  const episodes = numberedEpisodes(state?.episodes ?? []);
  if (reverse) episodes.reverse();
  function send(command: Record<string, unknown>) {
    try {
      if (!window.NativePlayer) { setError('原生播放器连接不可用'); return; }
      window.NativePlayer.postMessage(JSON.stringify(command));
    } catch { setError('原生播放器连接失败'); }
  }
  backRef.current = () => { if (panel) setPanel(null); else send({ action: 'detailBack' }); };
  useEffect(() => {
    const receive = (event: Event) => {
      const next = readNativePlayerState((event as CustomEvent).detail);
      if (!next) { setError('影片详情数据无效'); return; }
      setState(next); setError('');
    };
    const back = () => backRef.current();
    const resize = () => setSize({ width: innerWidth, height: innerHeight });
    window.addEventListener('native-player-state', receive);
    window.addEventListener('native-player-back', back);
    window.addEventListener('resize', resize);
    send({ action: 'ready' });
    return () => {
      window.removeEventListener('native-player-state', receive);
      window.removeEventListener('native-player-back', back);
      window.removeEventListener('resize', resize);
    };
  }, []);
  useEffect(() => {
    send({ action: 'detailPanel', open: Boolean(panel) });
    send({ action: 'panel', open: Boolean(panel) });
  }, [panel]);
  useEffect(() => {
    const element = video.current;
    if (!element || !state || state.fullscreen) return;
    let frame = 0, last = '';
    const report = () => {
      cancelAnimationFrame(frame);
      frame = requestAnimationFrame(() => {
        const rect = element.getBoundingClientRect();
        const command = { action: 'viewport', x: rect.x, y: rect.y, width: rect.width, height: rect.height,
          viewportWidth: innerWidth, viewportHeight: innerHeight };
        const serialized = JSON.stringify(command);
        if (rect.width > 0 && rect.height > 0 && serialized !== last) { last = serialized; send(command); }
      });
    };
    const observer = new ResizeObserver(report);
    observer.observe(element);
    window.addEventListener('resize', report);
    window.addEventListener('scroll', report, true);
    report();
    return () => { cancelAnimationFrame(frame); observer.disconnect(); window.removeEventListener('resize', report); window.removeEventListener('scroll', report, true); };
  }, [Boolean(state), state?.fullscreen, profile, landscape, error]);
  function sourceButtons() {
    return state?.sources.map(item => <ButtonBase key={item.id} disabled={!item.enabled} className={`source-button${item.selected ? ' selected' : ''}`} aria-pressed={item.selected} onClick={() => { send({ action: 'source', id: item.id, revision: state.revision }); setPanel(null); }}>{item.netdisk && <Icon name="netdisk" size={16} />}{item.name}</ButtonBase>);
  }
  function episodeButtons() {
    return episodes.map(({ episode: item, number }) => <ButtonBase key={item.id} className={`episode-button episode-tile${item.selected ? ' selected' : ''}`} title={episodeFileName(item.name)} aria-label={episodeFileName(item.name)} aria-pressed={item.selected} onClick={() => { send({ action: 'episode', id: item.id, revision: state!.revision }); setPanel(null); }}><EpisodeLabel name={item.name} number={number} /></ButtonBase>);
  }
  return <>
    <GlobalStyles styles={{ 'html, body, #root': { height: '100%', overflow: 'hidden' } }} />
    <div className="app-shell native-app" data-route="detail" data-device-profile={profile} data-orientation={landscape ? 'landscape' : 'portrait'} data-detail-split={landscape} style={{ height: '100dvh', overflow: 'hidden' }}>
      <header className="app-header detail-header"><IconButton aria-label="返回" onClick={() => backRef.current()}><Icon name="back" size={20} /></IconButton><span className="header-title">影片详情</span></header>
      {error && <div role="alert" className="native-message">{error}</div>}
      {!state ? <p role="status">正在连接原生影片详情…</p> : <main className="detail-content" style={landscape ? undefined : { height: 'calc(100dvh - 48px)', display: 'grid', gridTemplateRows: 'auto minmax(0, 1fr)', overflow: 'hidden' }}>
        <section className="video-column"><div ref={video} className="video-viewport" data-native-video-viewport aria-label="原生视频画面" /></section>
        <section className="detail-info" style={{ overflowY: 'auto' }}>
          <h1>{state.title}</h1><p className="detail-remark">{state.detail?.remark}</p>
          <ButtonBase className="synopsis-toggle" onClick={() => setExpanded(value => !value)}>简介 · {expanded ? '收起' : '展开'}</ButtonBase>
          {expanded && <p className="synopsis">{state.detail?.content || '暂无简介'}</p>}
          <Button aria-pressed={Boolean(state.detail?.favorite)} onClick={() => send({ action: 'favorite' })} startIcon={<Icon name="favorite" />}>{state.detail?.favorite ? '取消收藏' : '收藏'}</Button>
          <div className="source-heading"><h2>播放来源</h2><IconButton aria-label="选择播放来源" onClick={() => setPanel('sources')}><Icon name="more" size={20} /></IconButton></div>
          <div className="source-strip">{sourceButtons()}</div>
          <div className="episode-heading"><h2>选集 · {episodes.length}{state.detail?.scanning && <span className="episode-scan-status" role="status">正在扫描…</span>}</h2><IconButton aria-label="倒序" aria-pressed={reverse} onClick={() => setReverse(value => !value)}><Icon name="reverse" size={20} /></IconButton><IconButton aria-label="选择全部选集" onClick={() => setPanel('episodes')}><Icon name="more" size={20} /></IconButton></div>
          {state.detail?.scanError && <p className="episode-scan-error" role="status">扫描未完成：{state.detail.scanError}</p>}
          <div className="episode-grid">{episodeButtons()}</div>
        </section>
      </main>}
    </div>
    <Dialog className="selection-dialog" open={Boolean(panel)} onClose={() => setPanel(null)} fullWidth maxWidth="sm" aria-labelledby="embedded-selection-title">
      <DialogTitle id="embedded-selection-title">{panel === 'sources' ? '播放来源' : '选集'}</DialogTitle>
      <DialogContent><div className={panel === 'sources' ? 'source-grid' : 'episode-grid'}>{panel === 'sources' ? sourceButtons() : episodeButtons()}</div></DialogContent>
      <DialogActions><Button onClick={() => setPanel(null)}>取消</Button></DialogActions>
    </Dialog>
  </>;
}
