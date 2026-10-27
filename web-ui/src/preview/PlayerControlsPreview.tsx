import { useState } from 'react';
import { Button, ClickAwayListener, Dialog, Drawer, IconButton, Menu, MenuItem, MenuList, Paper, Slider } from '@mui/material';
import { styled } from '@mui/material/styles';
import { sourceFixtures, type PreviewVideo } from './catalog';
import { PlayerIcon, PlayerSurface } from '../player/PlayerChrome';
import { usePlayerVisibility } from '../player/usePlayerVisibility';


const DURATION = 24 * 60 + 18;
// Browser preview of a landscape player; Android will own orientation after bridging.
const FullscreenSurface = styled('div')({
  position: 'relative', width: '100%', height: '100%', overflow: 'hidden',
  '& > .video-viewport': { width: '100%', height: '100%' },
  '@media (orientation: portrait)': {
    '& > .video-viewport': {
      position: 'absolute', left: '50%', top: '50%', width: '100dvh', height: '100dvw',
      transform: 'translate(-50%, -50%) rotate(90deg)',
    },
  },
});

function timeLabel(seconds: number) {
  return `${Math.floor(seconds / 60).toString().padStart(2, '0')}:${Math.floor(seconds % 60).toString().padStart(2, '0')}`;
}

/** Visual fixture only. Native playback commands and progress are not connected. */
export function PlayerControlsPreview({ video, episode, source, onSource, onEpisode, onEpisodes }: {
  video: PreviewVideo; episode: number; source: string; onSource: (source: string) => void;
  onEpisode: (episode: number) => void; onEpisodes: () => void;
}) {
  const [paused, setPaused] = useState(true);
  const [position, setPosition] = useState(8 * 60 + 32);
  const [speed, setSpeed] = useState(1);
  const [menu, setMenu] = useState<HTMLElement | null>(null);
  const [fullscreen, setFullscreen] = useState(false);
  const [episodesOpen, setEpisodesOpen] = useState(false);
  const chrome = usePlayerVisibility(!paused, Boolean(menu) || episodesOpen);

  function changeEpisode(value: number) { onEpisode(value); setPosition(0); }
  function closeSpeedMenu() { menu?.focus(); setMenu(null); }
  function speedOptions() {
    return [0.5, 0.75, 1, 1.25, 1.5, 2].map(value => <MenuItem key={value} selected={speed === value} onClick={() => { setSpeed(value); closeSpeedMenu(); }}>{value}×{value === 1 ? ' 正常' : ''}</MenuItem>);
  }
  function surface() {
    return <div className="video-viewport" data-testid="video-viewport">
      <PlayerSurface data-controls-visible={chrome.visible} {...chrome.surfaceEvents} style={{ containerType: 'inline-size', containerName: 'player' }}>
        <img className="player-artwork" src={`./posters/${video.image}.jpg`} alt="" />
        <div className="player-controls" role="group" aria-label="播放器控件样式预览" style={{ visibility: chrome.visible ? 'visible' : 'hidden' }}>
          <div className="player-top"><span className="player-title">{video.title} · 第{episode}集</span><span className="player-preview-label">控件预览</span></div>
          <div className="player-center">
            <IconButton aria-label="预览上一集" disabled={episode === 1} onClick={() => changeEpisode(episode - 1)}><PlayerIcon name="previous" /></IconButton>
            <IconButton className="player-main-button" aria-label={paused ? '预览播放状态' : '预览暂停状态'} onClick={() => setPaused(value => !value)}><PlayerIcon name={paused ? 'play' : 'pause'} size={28} /></IconButton>
            <IconButton aria-label="预览下一集" disabled={episode === 12} onClick={() => changeEpisode(episode + 1)}><PlayerIcon name="next" /></IconButton>
          </div>
          <div className="player-bottom">
            <div className="player-timeline"><span className="player-time">{timeLabel(position)}</span>
              <Slider aria-label="预览播放进度" min={0} max={DURATION} value={position} onChange={(_, value) => setPosition(value as number)}
                getAriaValueText={timeLabel} />
              <span className="player-time player-duration">{timeLabel(DURATION)}</span></div>
            <div className="player-actions">
              <Button aria-label="预览播放倍速" aria-haspopup="menu" aria-expanded={Boolean(menu)} onClick={event => setMenu(event.currentTarget)}>{speed}× 倍速</Button>
              <span className="player-action-space" />
              <Button aria-label="预览选集" startIcon={<PlayerIcon name="episodes" size={18} />} onClick={() => { setMenu(null); if (fullscreen) setEpisodesOpen(true); else onEpisodes(); }}>选集</Button>
              <IconButton aria-label={fullscreen ? '退出全屏预览' : '全屏预览'} onClick={() => { setMenu(null); setEpisodesOpen(false); setFullscreen(value => !value); }}><PlayerIcon name={fullscreen ? 'collapse' : 'expand'} /></IconButton>
            </div>
          </div>
        </div>
        {fullscreen && menu && <ClickAwayListener onClickAway={() => setMenu(null)}><Paper sx={{ position: 'absolute', left: 12, bottom: 48, maxHeight: 'calc(100% - 64px)', overflowY: 'auto', background: '#24272b', color: '#fff', zIndex: 2,
          '& .MuiMenuItem-root': { minHeight: 40, fontSize: 13 }, '& .Mui-selected': { background: '#4c4246' } }}>
          <MenuList autoFocusItem aria-label="预览倍速选项" onKeyDown={event => { if (event.key === 'Escape') { event.stopPropagation(); closeSpeedMenu(); } }}>{speedOptions()}</MenuList>
        </Paper></ClickAwayListener>}
        {fullscreen && <Drawer anchor="right" open={episodesOpen} onClose={() => setEpisodesOpen(false)}
          ModalProps={{ disablePortal: true, disableScrollLock: true }}
          slotProps={{ paper: { role: 'dialog', 'aria-label': '全屏选集', 'aria-modal': true }, backdrop: { sx: { position: 'absolute', background: 'rgba(0,0,0,.22)' } } }}
          sx={{ position: 'absolute', inset: 0,
            '& .MuiDrawer-paper': { position: 'absolute', width: 'clamp(264px, 36%, 380px)', height: '100%', borderRadius: 0, borderLeft: '1px solid rgba(255,255,255,.12)', color: '#fff', background: 'rgba(22,25,29,.96)', boxShadow: '-12px 0 36px rgba(0,0,0,.25)' } }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexShrink: 0, padding: '12px 12px 8px 20px', borderBottom: '1px solid rgba(255,255,255,.10)' }}>
            <div><div style={{ fontSize: 16, fontWeight: 500 }}>选集</div><div style={{ fontSize: 12, color: '#b9bdc3', marginTop: 4 }}>正在播放 第{episode}集 · 共12集</div></div>
            <IconButton aria-label="关闭全屏选集" onClick={() => setEpisodesOpen(false)}><PlayerIcon name="close" size={20} /></IconButton>
          </div>
          <div data-testid="fullscreen-source-header" style={{ flexShrink: 0, padding: '12px 16px 14px', borderBottom: '1px solid rgba(255,255,255,.10)' }}>
            <div style={{ fontSize: 12, color: '#b9bdc3', marginBottom: 8 }}>播放线路</div>
            <div role="group" aria-label="全屏播放线路" style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 8 }}>
              {sourceFixtures.map(item => <Button key={item.key} aria-label={`切换到${item.name}线路1`} aria-pressed={source === item.key} onClick={() => onSource(item.key)}
                sx={{ '&&': { minWidth: 0, height: 32, minHeight: 32, padding: '4px', fontSize: 11, whiteSpace: 'nowrap', border: '1px solid', borderColor: source === item.key ? '#b49ba3' : 'rgba(255,255,255,.14)', background: source === item.key ? '#57434b' : 'rgba(255,255,255,.04)' } }}>{item.name} · 线路1</Button>)}
            </div>
          </div>
          <div data-testid="fullscreen-episode-scroll" style={{ overflowY: 'auto', padding: '16px', minHeight: 0, flex: 1 }}>
            <div style={{ fontSize: 12, color: '#b9bdc3', marginBottom: 12 }}>全部选集</div>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, minmax(0, 1fr))', gap: 8 }}>
              {Array.from({ length: 12 }, (_, index) => index + 1).map(value => <Button key={value} aria-label={`第${value}集`} aria-pressed={episode === value}
                onClick={() => { changeEpisode(value); setEpisodesOpen(false); }}
                sx={{ '&&': { minWidth: 0, height: 44, padding: '4px', border: '1px solid', borderColor: episode === value ? '#b49ba3' : 'rgba(255,255,255,.14)', background: episode === value ? '#57434b' : 'rgba(255,255,255,.04)', '&:hover': { background: episode === value ? '#65505a' : 'rgba(255,255,255,.10)' } } }}>第{value}集</Button>)}
            </div>
          </div>
        </Drawer>}
      </PlayerSurface>
    </div>;
  }

  return <>
    {fullscreen ? <Dialog fullScreen open onClose={() => { setMenu(null); setEpisodesOpen(false); setFullscreen(false); }}
      slotProps={{ paper: { 'aria-label': '播放器全屏样式预览', sx: { background: '#121416', margin: 0, maxHeight: '100%', borderRadius: 0 } } }}><FullscreenSurface>{surface()}</FullscreenSurface></Dialog> : surface()}
    <Menu anchorEl={menu} open={Boolean(menu) && !fullscreen} onClose={() => setMenu(null)}
      slotProps={{ paper: { sx: { background: '#24272b', color: '#fff', minWidth: 112, border: '1px solid #44474b',
        '& .MuiMenuItem-root': { minHeight: 44, fontSize: 13 }, '& .Mui-selected': { color: '#fff', background: '#4c4246' } } } }}>
      {speedOptions()}
    </Menu>
  </>;
}
