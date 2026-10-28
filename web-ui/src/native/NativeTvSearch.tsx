import { useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { pinyin } from 'pinyin-pro';
import type { NativeAppModel } from './useNativeApp';
import type { Video } from './types';

const normalize = (text: string) => text.toLowerCase().replace(/[\s。·]/g, '');
/** Same TV search layout; candidates come only from titles already returned by native services. */
export function NativeTvSearch({ model, renderCard }: { model: NativeAppModel; renderCard: (video: Video) => ReactNode }) {
  const [numbers, setNumbers] = useState(false);
  const awaitingResults = useRef(false);
  const index = useMemo(() => [...new Map([...model.home.items, ...model.library, ...(model.search?.items.slice(0, 64) ?? [])].map(video => [video.id, video])).values()]
    .map(video => ({ video, names: [video.title, pinyin(video.title, { toneType: 'none' }), pinyin(video.title, { pattern: 'first', toneType: 'none' })].map(normalize) })), [model.home.items, model.library, model.search?.items]);
  const keyword = normalize(model.keyword);
  const candidates = index.filter(item => !keyword || item.names.some(name => name.includes(keyword))).slice(0, 8);
  const search = model.search;
  async function submit(keyword = model.keyword) {
    awaitingResults.current = true;
    await model.startSearch(keyword);
  }
  useEffect(() => {
    if (!awaitingResults.current || !search?.items.length) return;
    const frame = requestAnimationFrame(() => { document.querySelector<HTMLElement>('.tv-search-results .tv-card')?.focus(); awaitingResults.current = false; });
    return () => cancelAnimationFrame(frame);
  }, [search?.sessionId, search?.items.length]);
  return <section className="tv-page tv-search-page">
    <div className="tv-page-heading"><h1>搜索</h1><span>支持片名、全拼和首字母 · 左右切换区域</span></div>
    <div className="tv-search-columns"><div className="tv-search-input-column"><div className="tv-search-anchor">
      <form className="tv-search" onSubmit={event => { event.preventDefault(); void submit(); }}>
        <input data-tv-focus="query" aria-label="搜索影片" placeholder="搜索片名 / 拼音 / 首字母" inputMode="none" autoComplete="off" value={model.keyword} onChange={event => model.setKeyword(event.target.value)} />
        <button data-tv-focus="clear" type="button" onClick={() => model.setKeyword('')}>清空</button>
      </form>
    </div><div className="tv-keyboard" role="group" aria-label="虚拟键盘"><header><span>拼音 / 首字母输入</span><small>→ 片名候选</small></header>
      <div className="tv-keyboard-keys">{(numbers ? '1234567890' : 'ABCDEFGHIJKLMNOPQRSTUVWXYZ').split('').map((key, i) => <button key={key} data-tv-focus={'key-' + key} data-tv-default={i === 0 || undefined} onClick={() => model.setKeyword(model.keyword + key.toLowerCase())}>{key}</button>)}</div>
      <div className="tv-keyboard-actions"><button data-tv-focus="key-mode" onClick={() => setNumbers(value => !value)}>{numbers ? 'ABC 字母' : '123 数字'}</button><button data-tv-focus="key-delete" onClick={() => model.setKeyword(Array.from(model.keyword).slice(0, -1).join(''))}>删除</button><button data-tv-focus="key-clear" onClick={() => model.setKeyword('')}>清空</button><button data-tv-focus="key-search" className="tv-primary" onClick={() => void submit()}>搜索</button></div>
    </div></div>
      <div className="tv-search-suggestions" role="group" aria-label="片名候选"><h2>片名候选</h2><small>来自已加载的真实影片</small><div>{candidates.map(({ video }) => <button key={video.id} data-tv-focus={'suggest-' + video.id} onClick={() => void submit(video.title)}>{video.title}</button>)}</div>{!candidates.length && <p>暂无匹配候选，可直接输入片名搜索全部资源。</p>}</div>
      <div className="tv-search-results"><h2>搜索结果<small>{search?.items.length ?? 0} 部</small></h2>{search && !search.completed && <p role="status">正在搜索 {search.progress.finished} / {search.progress.total}</p>}<div className="tv-grid">{search?.items.map(renderCard)}</div>{search?.completed && !search.items.length && <div className="tv-empty">没有找到相关影片</div>}</div>
    </div>
  </section>;
}
