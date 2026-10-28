import { useRef, useState } from 'react';
import { Icon } from '../components/Icon';
import { useTvFocus } from '../tv/useTvFocus';
import type { NativeAppModel } from './useNativeApp';
import type { Video } from './types';
import { useNativeBack } from './nativeBack';
import { NativeTvSearch } from './NativeTvSearch';
import { NativeTools } from './NativeTools';
import { NativeSettings } from './NativeSettings';
import '../tv/tv.css';

const nav = [
  { page: 'home', label: '首页', icon: 'home' }, { page: 'search', label: '搜索', icon: 'search' },
  { page: 'recent', label: '最近', icon: 'history' }, { page: 'favorites', label: '收藏', icon: 'favorite' },
  { page: 'settings', label: '设置', icon: 'person' },
] as const;

export function NativeTvApp({ model }: { model: NativeAppModel }) {
  const [deleteRecords, setDeleteRecords] = useState(false);
  const [sourceId, setSourceId] = useState('');
  const detail = model.detail;
  const source = detail?.sources.find(item => item.id === sourceId) ?? detail?.sources[0];
  const focus = (id: string) => ({ 'data-tv-focus': id });
  const backRef = useRef(model.back);
  backRef.current = () => { if (deleteRecords && model.route === 'recent') setDeleteRecords(false); else model.back(); };
  useNativeBack(() => backRef.current());
  useTvFocus(model.route + '-' + model.channel + '-' + (model.detail?.video.id ?? ''), () => window.dispatchEvent(new Event('native-app-back')));
  function card(item: Video) {
    return <button className="tv-card" key={item.id} {...focus('card-' + item.id)} onClick={() => void (deleteRecords && model.route === 'recent' ? model.deleteHistory(item) : model.open(item))} aria-label={deleteRecords && model.route === 'recent' ? `删除记录 ${item.title}` : item.title}>
      <span className="tv-poster"><img src={item.pic || undefined} alt="" loading="lazy" />{item.remark && <span className="tv-remark">{item.remark}</span>}</span>
      <strong>{item.title}</strong><small>{item.subtitle}</small>
    </button>;
  }
  async function play(episodeId?: string) {
    if (!detail || !source) return;
    await model.operation('playback.open', { siteKey: detail.video.siteKey, vodId: detail.video.vodId,
      sourceId: source.id, episodeId: episodeId ?? source.episodes[0]?.id, cid: detail.video.cid });
  }
  const featured = model.home.items[0];
  return <div className="tv-app native-app" data-device-profile="tv">
    <div data-tv-screen>
      <aside className="tv-rail"><button className="tv-brand" {...focus('brand')} onClick={() => model.navigate('home')} aria-label="晴雨影视"><img src="./brand.svg" alt="晴雨影视" /></button>
        <nav aria-label="主导航">{nav.map(item => <button key={item.page} {...focus('nav-' + item.page)} className={model.route === item.page ? 'is-active' : ''} aria-current={model.route === item.page ? 'page' : undefined} onClick={() => model.navigate(item.page)}><Icon name={item.icon} size={25} /><span>{item.label}</span></button>)}</nav><span className="tv-edition">TV</span>
      </aside>
      <main className="tv-main">
        {(model.error || model.bootstrap?.ready === false) && <div className="native-message" role="alert"><span>{model.error || model.bootstrap?.error || '资源初始化失败，可在设置中修改资源配置'}</span><button {...focus('dismiss-error')} onClick={() => model.setError('')}>关闭</button></div>}
        {model.busy && <div role="status" className="native-loading">正在加载…</div>}
        {model.route === 'home' && <>
          <header className="tv-header"><nav aria-label="内容分类">{model.bootstrap?.channels.map(item => <button key={item.id} {...focus('channel-' + item.id)} data-tv-default={item.id === model.channel || undefined} aria-pressed={item.id === model.channel} onClick={() => model.setChannel(item.id)}>{item.name}</button>)}</nav></header>
          {featured && <section className="tv-feature"><img className="tv-feature-art" src={featured.pic || undefined} alt="" /><div className="tv-feature-copy"><span className="tv-eyebrow">{model.bootstrap?.channels.find(item => item.id === model.channel)?.name}</span><h1>{featured.title}</h1><p className="tv-subtitle">{featured.subtitle}</p><p className="tv-description">{featured.content}</p><button className="tv-primary" {...focus('featured')} onClick={() => void model.open(featured)}><Icon name="play" />查看影片</button></div></section>}
          <section className="tv-section"><div className="tv-section-heading"><h2>影片列表</h2><span>{model.home.items.length} 部影片</span></div><div className="tv-grid">{model.home.items.map(card)}</div>
            {!model.busy && !model.home.items.length && <div className="tv-empty">暂无影片，可在设置中检查资源配置。</div>}
            {model.home.hasMore && <button {...focus('more')} disabled={model.busy} onClick={() => void model.loadMore()}>加载更多</button>}
          </section>
        </>}
        {model.route === 'search' && <NativeTvSearch model={model} renderCard={card} />}
        {(model.route === 'recent' || model.route === 'favorites') && <section className="tv-page"><div className="tv-page-heading"><h1>{model.route === 'recent' ? '最近观看' : '我的收藏'}</h1>{model.route === 'recent' && <button {...focus('delete-history')} aria-pressed={deleteRecords} onClick={() => setDeleteRecords(value => !value)}>{deleteRecords ? '完成删除' : '删除记录'}</button>}</div><div className="tv-grid">{model.library.map(card)}</div>{!model.busy && !model.library.length && <div className="tv-empty">暂无记录</div>}</section>}
        {model.route === 'live' && <NativeTools model={model} kind="live" tv onClose={model.back} />}
        {(model.route === 'settings' || model.route === 'my') && <section className="tv-page"><div className="tv-page-heading"><h1>设置</h1></div><NativeSettings model={model} tv /></section>}
        {model.route === 'detail' && detail && <section className="tv-page tv-detail"><button className="tv-back" {...focus('back')} onClick={model.back}><Icon name="back" />返回</button><div className="tv-detail-top"><img className="tv-detail-poster" src={detail.video.pic || undefined} alt={detail.video.title} /><div><span className="tv-eyebrow">{detail.video.remark}</span><h1>{detail.video.title}</h1><p className="tv-subtitle">{detail.video.subtitle}</p><p className="tv-description">{detail.video.content}</p><div className="tv-detail-actions"><button data-tv-default className="tv-primary" {...focus('play')} disabled={!source?.episodes.length} onClick={() => void play()}><Icon name="play" />播放</button><button {...focus('favorite')} aria-pressed={detail.favorite} onClick={() => void model.favorite()}><Icon name="favorite" />{detail.favorite ? '已收藏' : '收藏'}</button></div></div></div><h2>播放线路</h2><div className="tv-sources">{detail.sources.map(item => <button key={item.id} {...focus('source-' + item.id)} aria-pressed={source?.id === item.id} onClick={() => setSourceId(item.id)}>{item.name}</button>)}</div><div className="tv-section-heading"><h2>选集</h2><span>共 {source?.episodes.length ?? 0} 集</span></div><div className="tv-episodes">{source?.episodes.map(item => <button key={item.id} {...focus('episode-' + item.id)} onClick={() => void play(item.id)}>{item.name}</button>)}</div></section>}
      </main>
      <footer className="tv-key-guide"><span>↑ ↓ ← → 移动</span><span>确认 选择</span><span>返回 上一页</span><small>晴雨影视 {model.bootstrap?.version}</small></footer>
    </div>
  </div>;
}
