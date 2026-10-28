import { useRef, useState, type ReactNode } from 'react';
import { pinyin } from 'pinyin-pro';
import { catalog, type PreviewVideo } from '../preview/catalog';

const normalize = (text: string) => text.toLowerCase().replace(/[\s。·]/g, '');
const indexed = catalog.map(video => ({ video, names: [video.title, pinyin(video.title, { toneType: 'none' }), pinyin(video.title, { pattern: 'first', toneType: 'none' })].map(normalize) }));

export function TvSearch({ keyword, setKeyword, renderCard }: { keyword: string; setKeyword: (value: string) => void; renderCard: (video: PreviewVideo) => ReactNode }) {
  const [numbers, setNumbers] = useState(false);
  const input = useRef<HTMLInputElement>(null);
  const keyboard = useRef<HTMLDivElement>(null);
  const candidates = useRef<HTMLDivElement>(null);
  const results = indexed.filter(item => item.names.some(name => name.includes(normalize(keyword)))).map(item => item.video);
  function search() { (document.querySelector<HTMLElement>('.tv-card') ?? input.current)?.focus(); }
  const keys = (numbers ? '1234567890' : 'ABCDEFGHIJKLMNOPQRSTUVWXYZ').split('');
  return <section className="tv-page tv-search-page">
    <div className="tv-page-heading"><h1>搜索</h1><span>支持片名、全拼和首字母 · 左右切换区域</span></div>
    <div className="tv-search-columns"><div className="tv-search-input-column">
    <div className="tv-search-anchor">
      <form className="tv-search" onSubmit={event => { event.preventDefault(); search(); }}>
        <input ref={input} data-tv-focus="query" aria-label="搜索影片" placeholder="搜索片名 / 拼音 / 首字母" inputMode="none" autoComplete="off" value={keyword} onChange={event => setKeyword(event.target.value)} />
        <button data-tv-focus="clear" type="button" onClick={() => setKeyword('')}>清空</button>
      </form>
    </div>
    <div ref={keyboard} className="tv-keyboard" role="group" aria-label="虚拟键盘">
      <header><span>拼音 / 首字母输入</span><small>→ 片名候选</small></header>
      <div className="tv-keyboard-keys">{keys.map((key, i) => <button key={key} data-tv-focus={'key-' + key} data-tv-default={i === 0 || undefined} onClick={() => setKeyword(keyword + key.toLowerCase())}>{key}</button>)}</div>
      <div className="tv-keyboard-actions">
        <button data-tv-focus="key-mode" onClick={() => setNumbers(!numbers)}>{numbers ? 'ABC 字母' : '123 数字'}</button>
        <button data-tv-focus="key-delete" onClick={() => setKeyword(Array.from(keyword).slice(0, -1).join(''))}>删除</button>
        <button data-tv-focus="key-clear" onClick={() => setKeyword('')}>清空</button>

        <button data-tv-focus="key-search" className="tv-primary" onClick={search}>搜索</button>
      </div>
    </div></div>
    <div className="tv-search-suggestions" ref={candidates} role="group" aria-label="片名候选">
      <h2>片名候选</h2><small>{keyword ? '选择片名查看结果' : '试试这些影片'}</small>
      <div>{results.slice(0, 8).map(item => <button key={item.id} data-tv-focus={'suggest-' + item.id} onClick={() => { setKeyword(item.title); requestAnimationFrame(search); }}>{item.title}</button>)}</div>
      {!results.length && <p>没有匹配片名，试试更短的拼音或关键词</p>}
    </div>
    <div className="tv-search-results"><h2>{keyword ? '搜索结果' : '推荐影片'}<small>{results.length} 部</small></h2><div className="tv-grid">{results.map(renderCard)}</div>{!results.length && <div className="tv-empty">没有找到相关影片</div>}</div>
    </div>
  </section>;
}
