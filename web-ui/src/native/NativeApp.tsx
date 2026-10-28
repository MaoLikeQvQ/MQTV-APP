import { useRef, useState, type CSSProperties } from 'react';
import { Button, ButtonBase, IconButton, InputBase, LinearProgress, List, Toolbar, Typography } from '@mui/material';
import { Icon } from '../components/Icon';
import { PosterCard } from '../components/PosterCard';
import { MainNavigation, type MainRoute } from '../components/MainNavigation';
import { HomePage } from '../preview/HomePage';
import { PreferenceRow, PreferencesPage } from '../preview/PreferencesPages';
import { legacyPresentation } from '../environment/legacyPresentation';
import { resolveLayout } from '../environment/layout';
import { TvApp } from '../tv/TvApp';
import { useNativeApp, type NativeAppModel } from './useNativeApp';
import { useNativeBack } from './nativeBack';
import { NativeTools } from './NativeTools';
import { NativeSettings } from './NativeSettings';
import './native.css';

export function NativeApp() {
  const model = useNativeApp();
  if (!model.bootstrap) return <main className="native-startup" aria-label="应用初始化">
    <img src="./brand.svg" alt="晴雨影视" width="48" height="48" />
    <p role={model.error ? 'alert' : 'status'}>{model.error || '正在加载应用…'}</p>
    {model.error && <Button onClick={() => location.reload()}>重试</Button>}
  </main>;
  const profile = model.settings.displayMode && model.settings.displayMode !== 'auto' ? model.settings.displayMode : model.bootstrap.environment.deviceProfile;
  return profile === 'tv'
    ? <TvApp model={model} /> : <NativeMobileApp model={model} />;
}

function NativeMobileApp({ model }: { model: NativeAppModel }) {
  const [deleteRecords, setDeleteRecords] = useState(false);
  const [sourceId, setSourceId] = useState('');
  const [expanded, setExpanded] = useState(false);
  const [reverse, setReverse] = useState(false);
  const [panel, setPanel] = useState<'sources' | 'episodes' | null>(null);
  const backRef = useRef<() => void>(() => {});
  backRef.current = () => { if (deleteRecords && model.route === 'recent') setDeleteRecords(false); else if (panel) setPanel(null); else model.back(); };
  useNativeBack(() => backRef.current());
  const original = model.bootstrap!.environment;
  const profile = model.settings.displayMode === 'phone' || model.settings.displayMode === 'tablet' ? model.settings.displayMode : original.deviceProfile;
  const environment = { ...original, deviceProfile: profile };
  const presentation = legacyPresentation(environment);
  const rail = presentation.rail && model.route !== 'detail';
  const mainRoute: MainRoute = model.route === 'home' || model.route === 'recent' || model.route === 'favorites' ? model.route : 'my';
  const bottom = !rail && model.route !== 'detail';
  const detail = model.detail;
  const source = detail?.sources.find(item => item.id === sourceId) ?? detail?.sources[0];
  const episodes = reverse ? [...(source?.episodes ?? [])].reverse() : source?.episodes ?? [];
  const progress = model.search && model.search.progress.total > 0 ? Math.min(100, model.search.progress.finished * 100 / model.search.progress.total) : 0;
  async function play(episodeId?: string) {
    if (!detail || !source) return;
    await model.operation('playback.open', { siteKey: detail.video.siteKey, vodId: detail.video.vodId, sourceId: source.id,
      episodeId: episodeId ?? source.episodes[0]?.id, cid: detail.video.cid });
  }
  function sourceButtons() {
    return detail?.sources.map(item => <ButtonBase key={item.id} className={`source-button${source?.id === item.id ? ' selected' : ''}`} aria-pressed={source?.id === item.id} onClick={() => { setSourceId(item.id); setPanel(null); }}>{item.name}</ButtonBase>);
  }
  function episodeButtons() {
    return episodes.map(item => <ButtonBase key={item.id} className="episode-button" aria-label={item.name} onClick={() => { setPanel(null); void play(item.id); }}>{item.name}</ButtonBase>);
  }
  return <div className={`app-shell native-app${rail ? ' has-rail' : ''}${bottom ? ' has-bottom-nav' : ''}`}
    data-layout={resolveLayout(environment)} data-device-profile={environment.deviceProfile} data-route={model.route} data-orientation={environment.orientation} data-detail-split={presentation.detailSplit}
    style={{ '--poster-columns': presentation.posterColumns, '--search-columns': presentation.searchColumns } as CSSProperties}>
    {rail && <MainNavigation wide selected={mainRoute} onNavigate={model.navigate} />}
    <div className="page-container">
      {(model.error || model.bootstrap?.ready === false) && <div className="native-message" role="alert"><span>{model.error || model.bootstrap?.error || '资源初始化失败，可在设置中修改资源配置'}</span><Button onClick={() => model.setError('')}>关闭</Button></div>}
      {model.busy && <><LinearProgress aria-label="正在加载" />{model.initialization && <p className="native-initialization" role="status">正在初始化 {model.initialization.completed} / {model.initialization.total} {model.initialization.name}</p>}</>}
      {(model.route === 'search' || model.route === 'detail') && <header className={`app-header ${model.route}-header`}>
        <IconButton aria-label="返回" onClick={model.back}><Icon name="back" size={20} /></IconButton>
        {model.route === 'search' ? <form className="search-input" onSubmit={event => { event.preventDefault(); void model.startSearch(); }}><Icon name="search" size={20} /><InputBase autoFocus type="search" placeholder="搜索片名、演员…" value={model.keyword} onChange={event => model.setKeyword(event.target.value)} slotProps={{ input: { 'aria-label': '搜索影片', enterKeyHint: 'search' } }} />{model.keyword && <IconButton aria-label="清空搜索" onClick={() => model.setKeyword('')}><Icon name="close" size={16} /></IconButton>}</form> : <span className="header-title">影片详情</span>}
      </header>}
      {model.route === 'home' && <><HomePage channel={model.channel} channelItems={model.bootstrap!.channels.map(item => ({ key: item.id, label: item.name }))}
        videos={model.home.items} onChannelChange={model.setChannel} onSearch={() => model.navigate('search')} onOpen={video => void model.open(video)} />
        {!model.busy && !model.home.items.length && <div className="empty-state"><p>暂无影片</p><Button onClick={() => model.navigate('settings')}>检查资源配置</Button></div>}
        {model.home.hasMore && <Button disabled={model.busy} onClick={() => void model.loadMore()}>加载更多</Button>}</>}
      {model.route === 'search' && <main className={`search-page${model.search ? ' search-results' : ''}`} aria-label="搜索">
        <div className="search-progress-slot">{model.search && !model.search.completed && <LinearProgress aria-label="搜索进度" variant={model.search.progress.total ? 'determinate' : 'indeterminate'} value={progress} />}</div>
        {!model.search ? <div className="empty-state"><p>输入片名或演员，搜索当前配置中的资源</p><Button disabled={!model.keyword.trim()} onClick={() => void model.startSearch()}>搜索</Button></div> : <><div className="poster-grid">{model.search.items.map(video => <PosterCard key={video.id} video={video} search onOpen={() => void model.open(video)} />)}</div>{model.search.completed && !model.search.items.length && <div className="empty-state"><p>没有找到相关影片</p><span className="muted">试试更短的片名</span></div>}</>}
      </main>}
      {(model.route === 'recent' || model.route === 'favorites') && <main className="library-page" aria-label={model.route === 'recent' ? '最近播放' : '我的收藏'}><div className="library-toolbar"><h1>{model.route === 'recent' ? '最近播放' : '我的收藏'}</h1>{model.route === 'recent' && <IconButton aria-label={deleteRecords ? '完成删除' : '删除记录'} aria-pressed={deleteRecords} onClick={() => setDeleteRecords(value => !value)}><Icon name={deleteRecords ? 'close' : 'delete'} size={24} /></IconButton>}</div><div className="poster-grid">{model.library.map(video => <PosterCard key={video.id} video={video} label={deleteRecords && model.route === 'recent' ? `删除记录 ${video.title}` : undefined}
        progress={video.durationMs && video.positionMs ? Math.min(100, video.positionMs / video.durationMs * 100) : undefined} onOpen={() => void (deleteRecords && model.route === 'recent' ? model.deleteHistory(video) : model.open(video))} />)}</div>{!model.busy && !model.library.length && <div className="empty-state">暂无记录</div>}</main>}
      {model.route === 'my' && <PreferencesPage className="preferences-page my-page" aria-label="我的"><div className="preferences-content"><List disablePadding aria-label="应用入口"><PreferenceRow label="设置" icon="settings" onClick={() => model.navigate('settings')} /><PreferenceRow label="版本更新" icon="info" value={model.bootstrap!.version} onClick={() => void model.operation('update.check')} /><PreferenceRow label="资源更新" icon="network" onClick={() => void model.operation('resources.update')} /></List></div></PreferencesPage>}
      {model.route === 'live' && <NativeTools model={model} kind="live" tv={false} onClose={model.back} />}
      {model.route === 'settings' && <PreferencesPage className="preferences-page" aria-label="设置"><Toolbar className="preferences-toolbar" disableGutters><div className="preferences-toolbar-inner"><IconButton className="preferences-back" aria-label="返回" onClick={model.back}><Icon name="back" size={20} /></IconButton><Typography component="h1" className="preferences-title">设置</Typography></div></Toolbar><NativeSettings model={model} /></PreferencesPage>}
      {model.route === 'detail' && detail && <main className="detail-content"><section className="video-column"><div className="native-video-poster"><img src={detail.video.pic || undefined} alt="" /><Button disabled={!source?.episodes.length} onClick={() => void play()} startIcon={<Icon name="play" />}>播放</Button></div></section>
        <section className="detail-info"><h1>{detail.video.title}</h1><p className="detail-remark">{detail.video.remark}</p><ButtonBase className="synopsis-toggle" onClick={() => setExpanded(value => !value)}>简介 · {expanded ? '收起' : '展开'}</ButtonBase>{expanded && <p className="synopsis">{detail.video.content || detail.video.subtitle}</p>}
          <Button aria-pressed={detail.favorite} onClick={() => void model.favorite()} startIcon={<Icon name="favorite" />}>{detail.favorite ? '取消收藏' : '收藏'}</Button>
          <div className="source-heading"><h2>播放来源</h2><IconButton aria-label="选择播放来源" onClick={() => setPanel('sources')}><Icon name="more" size={20} /></IconButton></div><div className="source-strip">{sourceButtons()}</div>
          <div className="episode-heading"><h2>选集 · {episodes.length}</h2><IconButton aria-label="倒序" aria-pressed={reverse} onClick={() => setReverse(value => !value)}><Icon name="reverse" size={20} /></IconButton><IconButton aria-label="选择全部选集" onClick={() => setPanel('episodes')}><Icon name="more" size={20} /></IconButton></div><div className="episode-grid">{episodeButtons()}</div>
        </section></main>}
      {bottom && <MainNavigation wide={false} selected={mainRoute} onNavigate={model.navigate} />}
    </div>
    {panel && <div className="native-selection-backdrop" role="presentation" onClick={() => setPanel(null)}><section className="native-selection-panel selection-dialog" role="dialog" aria-modal="true" aria-label={panel === 'sources' ? '播放来源' : '选集'} onClick={event => event.stopPropagation()}><h2>{panel === 'sources' ? '播放来源' : '选集'}</h2><div className={panel === 'sources' ? 'source-grid' : 'episode-grid'}>{panel === 'sources' ? sourceButtons() : episodeButtons()}</div><Button onClick={() => setPanel(null)}>取消</Button></section></div>}
  </div>;
}
