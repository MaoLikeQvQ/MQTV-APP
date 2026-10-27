import { useState } from 'react';
import { Icon } from '../components/Icon';
import { catalog, channels, sourceFixtures, type Channel, type PreviewVideo } from '../preview/catalog';
import { useTvFocus } from './useTvFocus';
import { usePlayerVisibility } from '../player/usePlayerVisibility';
import './tv.css';

type Page = 'home' | 'search' | 'recent' | 'favorites' | 'settings' | 'detail' | 'player';
const descriptions: Record<string, string> = {
  natsume: '少年夏目贵志继承了一本记录着妖怪名字的友人帐。在归还名字的旅途中，他与猫咪老师一起，遇见那些关于思念、陪伴与告别的故事。',
  interstellar: '当人类的家园面临危机，一支探险队穿越虫洞，驶向未知的星系。浩瀚宇宙之中，爱与时间牵引着回家的方向。',
};
const nav = [
  { page: 'home', label: '首页', icon: 'home' }, { page: 'search', label: '搜索', icon: 'search' },
  { page: 'recent', label: '最近', icon: 'history' }, { page: 'favorites', label: '收藏', icon: 'favorite' },
  { page: 'settings', label: '设置', icon: 'person' },
] as const;

export function TvApp() {
  const [page, setPage] = useState<Page>('home');
  const [origin, setOrigin] = useState<Page>('home');
  const [channel, setChannel] = useState<Channel>('recommend');
  const [video, setVideo] = useState(catalog[0]);
  const [episode, setEpisode] = useState(1);
  const [source, setSource] = useState('ff');
  const [favorites, setFavorites] = useState(['natsume', 'interstellar', 'your-name']);
  const [keyword, setKeyword] = useState('');
  const [drawer, setDrawer] = useState(false);
  const [paused, setPaused] = useState(true);
  const chrome = usePlayerVisibility(page === 'player' && !paused, drawer);
  const [notice, setNotice] = useState('');
  const [period, setPeriod] = useState('每周');
  const [skipIntro, setSkipIntro] = useState(false);
  const [skipOutro, setSkipOutro] = useState(false);
  const [history, setHistory] = useState([{ id: 'natsume', episode: 3 }, { id: 'interstellar', episode: 1 }]);
  const screen = notice ? 'notice' : drawer ? 'episodes' : page === 'home' ? 'home-' + channel : page;
  function back() {
    if (notice) setNotice('');
    else if (drawer) setDrawer(false);
    else if (page === 'player') setPage('detail');
    else if (page === 'detail') setPage(origin);
    else setPage('home');
  }
  useTvFocus(screen, back);
  function open(item: PreviewVideo, start = 1) { setOrigin(page); setVideo(item); setEpisode(start); setPage('detail'); }
  function play(value = episode) {
    chrome.show();
    setEpisode(value); setPaused(false); setDrawer(false); setPage('player');
    setHistory(items => [{ id: video.id, episode: value }, ...items.filter(item => item.id !== video.id)]);
  }
  function favorite() { setFavorites(items => items.includes(video.id) ? items.filter(id => id !== video.id) : [...items, video.id]); }
  const listing = catalog.filter(item => channel === 'recommend' || item.category === channel);
  const featured = channel === 'recommend' ? catalog[0] : listing[0];
  const focus = (id: string) => ({ 'data-tv-focus': id });
  function card(item: PreviewVideo, start?: number) {
    return <button className="tv-card" key={item.id} {...focus('card-' + item.id)} onClick={() => open(item, start)} aria-label={item.title}>
      <span className="tv-poster"><img src={'./posters/' + item.image + '.jpg'} alt="" /><span className="tv-remark">{start ? '看到第' + start + '集' : item.remark}</span>{start && <span className="tv-watch-progress" />}</span>
      <strong>{item.title}</strong><small>{item.subtitle}</small>
    </button>;
  }
  function sources() { return <div className="tv-sources">{sourceFixtures.map(item => <button key={item.key} {...focus('source-' + item.key)} aria-pressed={source === item.key} onClick={() => setSource(item.key)}>{item.name}</button>)}</div>; }
  function episodes() { return <div className="tv-episodes">{Array.from({ length: video.category === 'movie' ? 1 : 12 }, (_, i) => i + 1).map(value => <button key={value} {...focus('episode-' + value)} aria-pressed={episode === value} onClick={() => play(value)}>{video.category === 'movie' ? '正片' : '第' + value + '集'}</button>)}</div>; }
  return <div className="tv-app">
    <div {...(!notice && !drawer ? { 'data-tv-screen': true } : {})} inert={notice || drawer ? true : undefined}>
      {page !== 'player' && <aside className="tv-rail"><a className="tv-brand" href="?device=tv" aria-label="晴雨影视">晴<span>雨</span></a><nav aria-label="主导航">{nav.map(item => <button key={item.page} {...focus('nav-' + item.page)} className={page === item.page ? 'is-active' : ''} aria-current={page === item.page ? 'page' : undefined} onClick={() => setPage(item.page)}><Icon name={item.icon} size={25} /><span>{item.label}</span></button>)}</nav><span className="tv-edition">TV</span></aside>}
      <main className={page === 'player' ? 'tv-playback' : 'tv-main'} data-controls-visible={chrome.visible} {...(page === 'player' ? chrome.surfaceEvents : {})}>
        {page === 'home' && <>
          <header className="tv-header"><nav aria-label="内容分类">{channels.map(item => <button key={item.key} {...focus('channel-' + item.key)} data-tv-default={item.key === channel || undefined} aria-pressed={item.key === channel} onClick={() => setChannel(item.key)}>{item.label}</button>)}</nav><span className="tv-preview-mark">电视版 · 页面预览</span></header>
          <section className="tv-feature"><img className="tv-feature-art" src={'./posters/' + featured.image + '.jpg'} alt="" /><div className="tv-feature-copy"><span className="tv-eyebrow">{channel === 'recommend' ? '今日精选' : channels.find(item => item.key === channel)?.label}</span><h1>{featured.title}</h1><p className="tv-subtitle">{featured.subtitle}</p><p className="tv-description">{descriptions[featured.id] ?? '留一点时间，给一个好故事。选择影片，开始今天的大屏观影。'}</p><button className="tv-primary" {...focus('featured')} onClick={() => open(featured)}><Icon name="play" />查看影片</button></div></section>
          <section className="tv-section"><div className="tv-section-heading"><h2>{channel === 'recommend' ? '发现好故事' : channels.find(item => item.key === channel)?.label}</h2><span>{listing.length} 部影片</span></div><div className="tv-grid">{listing.map(item => card(item))}</div></section>
        </>}
        {page === 'search' && <section className="tv-page"><div className="tv-page-heading"><h1>搜索</h1><span>找一部想看的影片</span></div><form onSubmit={event => { event.preventDefault(); document.querySelector<HTMLElement>('.tv-card')?.focus(); }} className="tv-search"><Icon name="search" size={28} /><input {...focus('query')} data-tv-default aria-label="搜索影片" placeholder="输入影片名称" value={keyword} onChange={event => setKeyword(event.target.value)} /><button {...focus('clear')} type="button" onClick={() => setKeyword('')}>清空</button></form><h2>{keyword ? '搜索结果' : '试试这些影片'}</h2><div className="tv-grid">{catalog.filter(item => item.title.toLowerCase().includes(keyword.trim().toLowerCase())).map(item => card(item))}</div>{keyword && !catalog.some(item => item.title.toLowerCase().includes(keyword.trim().toLowerCase())) && <div className="tv-empty"><h2>没有找到相关影片</h2><p>试试更短的片名，或换一个关键词。</p></div>}</section>}
        {(page === 'recent' || page === 'favorites') && <section className="tv-page"><div className="tv-page-heading"><h1>{page === 'recent' ? '最近观看' : '我的收藏'}</h1><span>{page === 'recent' ? '接着上次的故事' : '把喜欢的故事留在这里'}</span></div><div className="tv-grid">{page === 'recent' ? history.map(item => card(catalog.find(v => v.id === item.id)!, item.episode)) : catalog.filter(item => favorites.includes(item.id)).map(item => card(item))}</div>{page === 'favorites' && !favorites.length && <div className="tv-empty"><h2>还没有收藏</h2><p>在影片详情页选择“收藏”，就能在这里找到。</p></div>}</section>}
        {page === 'settings' && <section className="tv-page tv-settings"><div className="tv-page-heading"><h1>设置</h1><span>让大屏更合你的习惯</span></div><h2>播放</h2><p className="tv-setting-help">设置跳过时长后，播放时可以自动跳过片头和片尾。</p>{[
          { title: '跳过片头', value: skipIntro ? '90 秒' : '关闭', action: () => setSkipIntro(v => !v) },
          { title: '跳过片尾', value: skipOutro ? '90 秒' : '关闭', action: () => setSkipOutro(v => !v) },
        ].map(item => <button className="tv-setting-row" key={item.title} {...focus(item.title)} onClick={item.action}><span>{item.title}</span><strong>{item.value}</strong></button>)}<h2>资源与应用</h2><button className="tv-setting-row" {...focus('period')} onClick={() => setPeriod(v => v === '每周' ? '每天' : v === '每天' ? '手动更新' : '每周')}><span>资源自动更新</span><strong>{period}</strong></button><button className="tv-setting-row" {...focus('update-resources')} onClick={() => setNotice('此页面为样式预览，资源更新将在连接原生服务后启用。')}><span>立即更新资源</span><Icon name="more" /></button><button className="tv-setting-row" {...focus('update-app')} onClick={() => setNotice('当前为电视页面预览，版本更新尚未接入。')}><span>版本更新</span><strong>6.0.1<Icon name="more" /></strong></button><p className="tv-setting-help">预览中的设置只在当前页面会话内生效。</p></section>}
        {page === 'detail' && <section className="tv-page tv-detail"><button className="tv-back" {...focus('back')} onClick={back}><Icon name="back" />返回</button><div className="tv-detail-top"><img className="tv-detail-poster" src={'./posters/' + video.image + '.jpg'} alt={video.title} /><div><span className="tv-eyebrow">{channels.find(item => item.key === video.category)?.label} · {video.remark}</span><h1>{video.title}</h1><p className="tv-subtitle">{video.subtitle}</p><p className="tv-description">{descriptions[video.id] ?? video.subtitle + '。选择播放线路与集数，在大屏上继续这段故事。'}</p><div className="tv-detail-actions"><button data-tv-default className="tv-primary" {...focus('play')} onClick={() => play()}><Icon name="play" />{video.category === 'movie' ? '播放正片' : '播放第' + episode + '集'}</button><button {...focus('favorite')} aria-pressed={favorites.includes(video.id)} onClick={favorite}><Icon name="favorite" />{favorites.includes(video.id) ? '已收藏' : '收藏'}</button></div></div></div><h2>播放线路</h2>{sources()}<div className="tv-section-heading"><h2>选集</h2><span>{video.category === 'movie' ? '共 1 部' : '共 12 集'}</span></div>{episodes()}</section>}
        {page === 'player' && <><img className="tv-player-art" src={'./posters/' + video.image + '.jpg'} alt="" /><div className="tv-player-shade" /><header className="tv-player-header"><button {...focus('exit-player')} onClick={back}><Icon name="back" />返回</button><h1>{video.title} · {video.category === 'movie' ? '正片' : '第' + episode + '集'}</h1><span>控件预览 · 未播放视频</span></header><div className="tv-player-center"><button data-tv-default {...focus('pause')} aria-label={paused ? '播放' : '暂停'} onClick={() => setPaused(v => !v)}>{paused ? <Icon name="play" size={58} /> : <span className="tv-pause">Ⅱ</span>}</button></div><footer className="tv-player-footer"><p>{paused ? '已暂停' : '播放状态预览'}</p><div className="tv-progress"><span /></div><div className="tv-player-actions"><span>08:32 / 24:18</span><button {...focus('next')} disabled={video.category === 'movie' || episode === 12} onClick={() => play(episode + 1)}>下一集</button><button {...focus('episodes')} onClick={() => setDrawer(true)}>线路与选集</button></div></footer></>}
      </main>
      {page !== 'player' && <footer className="tv-key-guide"><span>↑ ↓ ← → 移动</span><span>确认 选择</span><span>返回 上一页</span><small>示例内容 · 仅供页面预览</small></footer>}
    </div>
    {drawer && <div className="tv-drawer-backdrop" onClick={() => setDrawer(false)}><section className="tv-drawer" role="dialog" aria-modal="true" aria-label="线路与选集" data-tv-screen onClick={event => event.stopPropagation()}><header><div><h2>线路与选集</h2><p>正在播放 第{episode}集</p></div><button {...focus('close-drawer')} aria-label="关闭选集" onClick={() => setDrawer(false)}><Icon name="close" /></button></header><div className="tv-drawer-sources"><h3>播放线路</h3>{sources()}</div><div className="tv-drawer-scroll"><h3>全部选集</h3>{episodes()}</div></section></div>}
    {notice && <div className="tv-modal-backdrop"><section className="tv-notice" data-tv-screen role="dialog" aria-modal="true" aria-label="预览说明"><h2>预览说明</h2><p>{notice}</p><button className="tv-primary" {...focus('dismiss')} onClick={() => setNotice('')}>知道了</button></section></div>}
  </div>;
}
