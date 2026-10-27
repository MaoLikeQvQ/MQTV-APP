import { useEffect, useRef, useState, type CSSProperties, type FormEvent } from 'react';
import { Button, ButtonBase, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, InputBase, LinearProgress } from '@mui/material';
import { resolveLayout, type DeviceProfile, type EnvironmentSnapshot } from '../environment/layout';
import { legacyPresentation } from '../environment/legacyPresentation';
import { catalog, sourceFixtures, type Channel, type PreviewVideo } from '../preview/catalog';
import { PosterCard } from '../components/PosterCard';
import { HomePage } from '../preview/HomePage';
import { PlayerControlsPreview } from '../preview/PlayerControlsPreview';
import { Icon } from '../components/Icon';
import { MainNavigation, type MainRoute } from '../components/MainNavigation';
import { RecentPage, FavoritesPage } from '../preview/LibraryPages';
import { MyPage, SettingsPage } from '../preview/PreferencesPages';

function previewEnvironment(): EnvironmentSnapshot {
  const device = new URLSearchParams(location.search).get('device');
  // Explicit preview fixture, never a production device detector.
  const deviceProfile: DeviceProfile = device === 'tablet' || device === 'tv' ? device : 'phone';
  return {
    revision: 1, deviceProfile, displayOverride: 'auto', windowWidthDp: 0, windowHeightDp: 0,
    contentWidthCssPx: innerWidth, contentHeightCssPx: innerHeight,
    orientation: innerWidth > innerHeight ? 'landscape' : 'portrait',
    insetsCssPx: { top: 0, right: 0, bottom: 0, left: 0 }, inputs: ['touch'], activeInput: null,
    fontScale: 1, reducedMotion: matchMedia('(prefers-reduced-motion: reduce)').matches,
  };
}

type Route = MainRoute | 'search' | 'detail' | 'settings';
export function PreviewApp() {
  const embedded = new URLSearchParams(location.search).get('embedded') === '1';
  const [environment, setEnvironment] = useState(previewEnvironment);
  const [route, setRoute] = useState<Route>(embedded ? 'detail' : 'home');
  const [returnRoute, setReturnRoute] = useState<Route>('home');
  const [mainRoute, setMainRoute] = useState<MainRoute>('home');
  const [channel, setChannel] = useState<Channel>('recommend');
  const [selected, setSelected] = useState(catalog[0]);
  // Retain the panel content until its exit animation has finished.
  const [panel, setPanel] = useState<'sources' | 'episodes'>('sources');
  const [panelOpen, setPanelOpen] = useState(false);
  const [episode, setEpisode] = useState(1);
  const [reverse, setReverse] = useState(false);
  const [expanded, setExpanded] = useState(false);
  const [source, setSource] = useState(sourceFixtures[0].key);
  const [keyword, setKeyword] = useState('');
  const [query, setQuery] = useState('');
  const [progress, setProgress] = useState(100);
  const scrollPositions = useRef<Partial<Record<Route, number>>>({});
  const layout = resolveLayout(environment);
  const presentation = legacyPresentation(environment);
  const rail = presentation.rail && route !== 'detail' && !embedded;
  const bottom = !embedded && !rail && (route === mainRoute || route === 'settings');

  useEffect(() => {
    const resize = () => setEnvironment(previous => ({ ...previous, revision: previous.revision + 1,
      contentWidthCssPx: innerWidth, contentHeightCssPx: innerHeight,
      orientation: innerWidth > innerHeight ? 'landscape' : 'portrait' }));
    window.addEventListener('resize', resize);
    return () => window.removeEventListener('resize', resize);
  }, []);
  useEffect(() => {
    if (progress >= 100) return;
    const timer = setTimeout(() => setProgress(value => Math.min(value + 17, 100)), 320);
    return () => clearTimeout(timer);
  }, [progress]);
  useEffect(() => { window.scrollTo(0, scrollPositions.current[route] ?? 0); }, [route]);

  function openPanel(next: 'sources' | 'episodes') {
    setPanel(next);
    setPanelOpen(true);
  }
  function navigate(next: Route) {
    scrollPositions.current[route] = window.scrollY;
    setRoute(next);
  }
  function open(video: PreviewVideo, startEpisode = 1) {
    setSelected(video); setReturnRoute(route); setEpisode(startEpisode); setExpanded(false); navigate('detail');
  }
  function search(event?: FormEvent) {
    event?.preventDefault();
    if (!keyword.trim()) return;
    setQuery(keyword.trim()); setProgress(15);
  }
  function searchTerm(term: string) { setKeyword(term); setQuery(term); setProgress(15); }
  function navigateMain(next: MainRoute) { setMainRoute(next); navigate(next); }
  const videos = route === 'search'
    ? catalog.filter(video => video.title.includes(query))
    : catalog.filter(video => channel === 'recommend' || video.category === channel);

  if (layout === 'legacy-tv') return <main className="legacy-notice">电视与盒子继续使用现有原生界面。</main>;
  return <div className={`app-shell${rail ? ' has-rail' : ''}${bottom ? ' has-bottom-nav' : ''}${embedded ? ' embedded' : ''}`}
    data-layout={layout} data-device-profile={environment.deviceProfile} data-route={route} data-orientation={environment.orientation} data-detail-split={presentation.detailSplit}
    style={{ '--poster-columns': presentation.posterColumns, '--search-columns': presentation.searchColumns } as CSSProperties}>
    {rail && <MainNavigation wide selected={mainRoute} onNavigate={navigateMain} />}
    <div className="page-container">
      {!embedded && (route === 'search' || route === 'detail') && <header className={`app-header ${route}-header`}>
        {route === 'detail' ? <><IconButton aria-label="返回" onClick={() => navigate(returnRoute)}><Icon name="back" size={20} /></IconButton><span className="header-title">正在播放</span></>
          : <><IconButton sx={{ color: 'primary.main', '&:hover': { backgroundColor: 'transparent' } }} aria-label={query ? '首页' : '返回'} onClick={() => query ? navigateMain('home') : navigate(mainRoute)}><Icon name={query ? 'home' : 'back'} size={20} /></IconButton>
            <form className="search-input" onSubmit={search}><Icon name="search" size={20} /><InputBase autoFocus type="search" placeholder="搜索片名、演员…" value={keyword} onChange={e => setKeyword(e.target.value)} slotProps={{ input: { 'aria-label': '搜索影片', enterKeyHint: 'search' } }} />
              {keyword && <IconButton aria-label="清空搜索" onClick={() => { setKeyword(''); setQuery(''); setProgress(100); }}><Icon name="close" size={16} /></IconButton>}</form>
            </>}
      </header>}

      {route === 'home' && <HomePage channel={channel} videos={videos} onChannelChange={setChannel}
        onSearch={() => navigate('search')} onOpen={open} />}

      {route === 'search' && <main className={`search-page${query ? ' search-results' : ''}`} aria-label="搜索">
        {!query ? <div className="search-suggestions"><section aria-label="搜索历史"><h2>历史</h2><div className="search-terms">{['夏目', '星际穿越', '千与千寻'].map(term => <ButtonBase key={term} onClick={() => searchTerm(term)}>{term}</ButtonBase>)}</div></section>
          <section aria-label="热门搜索"><h2>热搜</h2><div className="search-terms">{catalog.slice(0, 5).map(video => <ButtonBase key={video.id} onClick={() => searchTerm(video.title)}>{video.title}</ButtonBase>)}</div></section></div>
          : <><div className="search-progress-slot">{progress < 100 && <LinearProgress aria-label="搜索进度" variant="determinate" value={progress} />}</div><div className="poster-grid">{videos.map(video => <PosterCard key={video.id} video={video} search onOpen={() => open(video)} />)}</div>
          {!videos.length && <div className="empty-state"><Icon name="search" size={32} /><p>没有找到相关影片</p><span className="muted">试试更短的片名</span></div>}</>}
      </main>}

      {route === 'recent' && <RecentPage onOpen={open} />}
      {route === 'favorites' && <FavoritesPage onOpen={open} />}
      {route === 'my' && <MyPage onSettings={() => navigate('settings')} />}
      {route === 'settings' && <SettingsPage onBack={() => navigate('my')} />}

      {route === 'detail' && <main className="detail-content">
        {!embedded && <section className="video-column"><PlayerControlsPreview key={selected.id} video={selected} episode={episode}
          source={source} onSource={setSource} onEpisode={setEpisode} onEpisodes={() => openPanel('episodes')} /></section>}
        <section className="detail-info"><h1>{selected.title}</h1><p className="detail-remark">{selected.category === 'anime' ? '动漫' : selected.category === 'variety' ? '综艺' : '电影'} · 高清</p>
          <ButtonBase className="synopsis-toggle" onClick={() => setExpanded(value => !value)}>简介 · {expanded ? '收起' : '展开'}</ButtonBase>
          {expanded && <p className="synopsis">{selected.subtitle}</p>}
          <div className="source-heading"><h2>播放来源</h2><IconButton aria-label="选择播放来源" onClick={() => openPanel('sources')}><Icon name="more" size={20} /></IconButton></div>
          <div className="source-strip">{sourceFixtures.map(item => <SourceButton key={item.key} item={item} selected={source === item.key} onClick={() => setSource(item.key)} />)}</div>
          <div className="episode-heading"><h2>选集 · 12</h2><Button className="switch-play" onClick={() => openPanel('sources')}>切换播放</Button><IconButton aria-label="倒序" aria-pressed={reverse} onClick={() => setReverse(value => !value)}><Icon name="reverse" size={20} /></IconButton><IconButton aria-label="选择全部选集" onClick={() => openPanel('episodes')}><Icon name="more" size={20} /></IconButton></div>
          <EpisodeGrid selected={episode} reverse={reverse} onSelect={setEpisode} />
        </section>
      </main>}
      {bottom && <MainNavigation wide={false} selected={mainRoute} onNavigate={navigateMain} />}
    </div>
    <Dialog open={panelOpen} onClose={() => setPanelOpen(false)} fullWidth maxWidth="sm" className="selection-dialog" data-device-profile={environment.deviceProfile} aria-labelledby="panel-title">
      <DialogTitle id="panel-title">{panel === 'sources' ? '播放来源' : '选集'}</DialogTitle>
      <DialogContent>{panel === 'sources' ? <div className="source-grid">{sourceFixtures.map(item => <SourceButton key={item.key} item={item} selected={source === item.key} onClick={() => { setSource(item.key); setPanelOpen(false); }} />)}</div> : <><div className="episode-range">1 - 12</div><EpisodeGrid selected={episode} reverse={reverse} onSelect={value => { setEpisode(value); setPanelOpen(false); }} /></>}</DialogContent>
      <DialogActions><Button aria-label="关闭" onClick={() => setPanelOpen(false)}>取消</Button></DialogActions>
    </Dialog>
  </div>;
}

function SourceButton({ item, selected, onClick }: { item: typeof sourceFixtures[number]; selected: boolean; onClick: () => void }) {
  return <ButtonBase className={`source-button${selected ? ' selected' : ''}`} aria-pressed={selected} onClick={onClick}><span>{item.name.slice(0, 4)}· 线路1 · <span className={`latency ${item.latency <= 500 ? 'fast' : item.latency <= 1500 ? 'medium' : 'slow'}`}>{item.latency}</span> ms</span></ButtonBase>;
}
function EpisodeGrid({ selected, reverse, onSelect }: { selected: number; reverse: boolean; onSelect: (episode: number) => void }) {
  const episodes = Array.from({ length: 12 }, (_, index) => index + 1);
  if (reverse) episodes.reverse();
  return <div className="episode-grid">{episodes.map(episode => <ButtonBase key={episode} className={`episode-button${selected === episode ? ' selected' : ''}`} aria-pressed={selected === episode} aria-label={`第 ${episode} 集`} onClick={() => onSelect(episode)}>第{episode}集</ButtonBase>)}</div>;
}
