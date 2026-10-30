import { useEffect, useRef, useState } from 'react';
import { NativeAppClient } from '../bridge/nativeApp';
import { isSearchSnapshot, newerSearch, type Bootstrap, type Detail, type Listing, type SearchSnapshot, type Video } from './types';

export type NativeRoute = 'home' | 'search' | 'recent' | 'favorites' | 'my' | 'settings' | 'authorization' | 'detail' | 'live';
const errorText = (error: unknown) => error instanceof Error ? error.message : '操作失败，请重试';
export function useNativeApp() {
  const clientRef = useRef<NativeAppClient | null>(null);
  const [bootstrap, setBootstrap] = useState<Bootstrap | null>(null);
  const [error, setError] = useState('');
  const [homeBusy, setHomeBusy] = useState(false);
  const [detailBusy, setDetailBusy] = useState(false);
  const [libraryBusy, setLibraryBusy] = useState(false);
  const [route, setRoute] = useState<NativeRoute>('home');
  const [origin, setOrigin] = useState<NativeRoute>('home');
  const [channel, setChannel] = useState('');
  const [home, setHome] = useState<Listing>({ items: [] });
  const [library, setLibrary] = useState<Video[]>([]);
  const [detail, setDetail] = useState<Detail | null>(null);
  const [keyword, setKeyword] = useState('');
  const [search, setSearch] = useState<SearchSnapshot | null>(null);
  const [resumeRevision, setResumeRevision] = useState(0);
  const [navigationReady, setNavigationReady] = useState(false);
  const [initialization, setInitialization] = useState<{ completed: number; total: number; name: string } | null>(null);
  const [settings, setSettings] = useState<Record<string, unknown>>({});
  const homeSequence = useRef(0), detailSequence = useRef(0), librarySequence = useRef(0), searchSequence = useRef(0);
  const activeSearch = useRef({ sessionId: '', keyword: '' });
  const externalNavigation = useRef(false);
  const launchingPlayer = useRef(false);
  const scroll = useRef<Record<string, number>>({});
  const navigationActions = useRef({ navigate, startSearch });
  navigationActions.current = { navigate, startSearch };

  function request<T = unknown>(action: string, params: Record<string, unknown> = {}): Promise<T> {
    const client = clientRef.current;
    return client ? client.request<T>(action, params, { timeoutMs: action === 'bootstrap' || action === 'home.load' || action === 'config.set' ? 180000 : 60000 }) : Promise.reject(new Error('原生应用连接不可用'));
  }
  async function operation<T = unknown>(action: string, params: Record<string, unknown> = {}): Promise<T | undefined> {
    setError('');
    try { return await request<T>(action, params); }
    catch (error) { setError(errorText(error)); return undefined; }
  }
  useEffect(() => {
    const client = new NativeAppClient(window.NativeApp, window);
    clientRef.current = client;
    let live = true;
    const unsubscribe = client.subscribe('search.changed', value => {
      if (!live || !isSearchSnapshot(value)) return;
      const active = activeSearch.current;
      if (active.keyword !== value.keyword) return;
      // Reconcile events that precede start's reply through search.snapshot below.
      // Never bind by keyword: a cancelled session may have the same keyword.
      if (!active.sessionId) return;
      setSearch(current => newerSearch(current, value, active.sessionId, active.keyword));
    });
    const env = client.subscribe('environment.changed', value => {
      if (live && value && typeof value === 'object') setBootstrap(previous => previous ? { ...previous, environment: value as Bootstrap['environment'] } : previous);
    });
    const externalSearch = client.subscribe('navigation.search', value => {
      if (!live || !value || typeof value !== 'object') return;
      const keyword = (value as { keyword?: unknown }).keyword;
      if (typeof keyword === 'string' && keyword.trim() && keyword.length <= 200) { externalNavigation.current = true; void navigationActions.current.startSearch(keyword); }
    });
    const routeIntent = client.subscribe('navigation.route', value => {
      const route = value && typeof value === 'object' ? (value as { route?: unknown }).route : null;
      if (live && typeof route === 'string' && ['home', 'recent', 'favorites', 'my'].includes(route)) { externalNavigation.current = true; navigationActions.current.navigate(route as NativeRoute); }
    });
    const liveIntent = client.subscribe('navigation.live', () => { if (live) { externalNavigation.current = true; navigationActions.current.navigate('live'); } });
    const appError = client.subscribe('app.error', value => {
      const message = value && typeof value === 'object' ? (value as { message?: unknown }).message : null;
      if (live && typeof message === 'string') setError(message);
    });
    const resume = client.subscribe('app.resume', () => { if (live) setResumeRevision(value => value + 1); });
    const init = client.subscribe('home.initialization', value => { if (live && value && typeof value === 'object') setInitialization(value as { completed: number; total: number; name: string }); });
    client.request<Bootstrap>('bootstrap', { contentWidthCssPx: innerWidth, contentHeightCssPx: innerHeight }, { timeoutMs: 180000 })
      .then(value => {
        if (!live) return;
        if (!value || !value.environment || !Array.isArray(value.channels)) throw new Error('应用初始化数据无效');
        setBootstrap(value); setSettings(value.settings ?? {});
        return client.request<{ route?: NativeRoute; channel?: string; keyword?: string; origin?: NativeRoute; detail?: { siteKey: string; vodId: string; cid?: number }; scroll?: Record<string, number> }>('navigation.get').then(saved => {
          if (!live) return;
          const routes = ['home', 'search', 'recent', 'favorites', 'my', 'settings', 'authorization', 'detail', 'live'];
          setChannel(value.channels.some(item => item.id === saved?.channel) ? saved.channel! : value.channels[0]?.id ?? '');
          if (externalNavigation.current) return;
          if (typeof saved?.keyword === 'string') setKeyword(saved.keyword);
          if (saved?.scroll && typeof saved.scroll === 'object') scroll.current = saved.scroll;
          if (saved?.origin && routes.includes(saved.origin)) setOrigin(saved.origin);
          if (saved?.route && routes.includes(saved.route) && saved.route !== 'detail') setRoute(saved.route);
          if (saved?.route === 'detail' && saved.detail) {
            setRoute('detail');
            void client.request<Detail>('detail.load', saved.detail).then(detail => { if (live) setDetail(detail); }).catch(error => { if (live) setError(errorText(error)); });
          }
        }).catch(error => { if (live) { setChannel(value.channels[0]?.id ?? ''); setError(errorText(error)); } }).finally(() => { if (live) setNavigationReady(true); });
      }).catch(error => { if (live) setError(errorText(error)); });
    return () => { live = false; unsubscribe(); env(); externalSearch(); routeIntent(); liveIntent(); appError(); resume(); init(); client.close(); if (clientRef.current === client) clientRef.current = null; };
  }, []);
  useEffect(() => {
    if (!bootstrap || !channel) return;
    const sequence = ++homeSequence.current;
    setHomeBusy(true); setInitialization(null);
    request<Listing>('home.load', { channel, page: 1 }).then(value => {
      if (sequence === homeSequence.current) setHome({ ...value, hasMore: value.hasMore ?? Boolean(value.pageCount && (value.page ?? 1) < value.pageCount) });
    }).catch(error => { if (sequence === homeSequence.current) setError(errorText(error)); })
      .finally(() => { if (sequence === homeSequence.current) { setHomeBusy(false); setInitialization(null); } });
    return () => { ++homeSequence.current; };
  }, [channel, Boolean(bootstrap)]);
  useEffect(() => {
    if (route !== 'recent' && route !== 'favorites') return;
    const sequence = ++librarySequence.current;
    setLibraryBusy(true); setLibrary([]);
    request<Listing>(route === 'recent' ? 'history.list' : 'favorites.list').then(value => {
      if (sequence === librarySequence.current) setLibrary(value.items);
    }).catch(error => { if (sequence === librarySequence.current) setError(errorText(error)); })
      .finally(() => { if (sequence === librarySequence.current) setLibraryBusy(false); });
    return () => { ++librarySequence.current; };
  }, [route, resumeRevision]);
  useEffect(() => {
    if (!bootstrap) return;
    function resize() {
      setBootstrap(previous => previous ? { ...previous, environment: { ...previous.environment,
        contentWidthCssPx: innerWidth, contentHeightCssPx: innerHeight, orientation: innerWidth > innerHeight ? 'landscape' : 'portrait' } } : previous);
      void request('environment.get', { contentWidthCssPx: innerWidth, contentHeightCssPx: innerHeight }).catch(error => setError(errorText(error)));
    }
    window.addEventListener('resize', resize);
    return () => window.removeEventListener('resize', resize);
  }, [Boolean(bootstrap)]);
  useEffect(() => { window.scrollTo(0, scroll.current[route] ?? 0); }, [route]);
  useEffect(() => {
    if (!navigationReady) return;
    const save = () => { scroll.current[route] = window.scrollY; void request('navigation.save', { route, channel, keyword, origin, detail: detail ? { siteKey: detail.video.siteKey, vodId: detail.video.vodId, cid: detail.video.cid } : null, scroll: scroll.current }).catch(error => setError(errorText(error))); };
    const timer = setTimeout(save, 150);
    window.addEventListener('pagehide', save);
    return () => { clearTimeout(timer); window.removeEventListener('pagehide', save); };
  }, [navigationReady, route, channel, keyword, detail?.video.id, origin]);
  function navigate(next: NativeRoute) {
    scroll.current[route] = window.scrollY;
    if (next !== 'search' && next !== 'detail') {
      ++searchSequence.current;
      const sessionId = activeSearch.current.sessionId;
      activeSearch.current = { sessionId: '', keyword: '' };
      setSearch(null); setKeyword(''); scroll.current.search = 0;
      if (sessionId) void operation('search.cancel', { sessionId });
    }
    setError(''); setRoute(next);
  }
  async function open(video: Video) {
    const profile = settings.displayMode && settings.displayMode !== 'auto' ? settings.displayMode : bootstrap?.environment.deviceProfile;
    if (profile !== 'tv') {
      if (launchingPlayer.current) return;
      launchingPlayer.current = true;
      setError('');
      scroll.current[route] = window.scrollY;
      try {
        // Keep the originating list and scroll position while Android owns the embedded React detail player.
        await request('navigation.save', { route, channel, keyword, origin, scroll: scroll.current });
        await request('playback.open', { siteKey: video.siteKey, vodId: video.vodId, cid: video.cid, searchSources: video.searchSources });
      } catch (error) { setError(errorText(error)); }
      finally { launchingPlayer.current = false; }
      return;
    }
    const sequence = ++detailSequence.current;
    setOrigin(route); setDetail(null); navigate('detail'); setDetailBusy(true);
    try { const value = await request<Detail>('detail.load', { siteKey: video.siteKey, vodId: video.vodId, cid: video.cid });
      if (sequence === detailSequence.current) setDetail(value);
    } catch (error) { if (sequence === detailSequence.current) setError(errorText(error)); }
    finally { if (sequence === detailSequence.current) setDetailBusy(false); }
  }
  async function startSearch(value = keyword) {
    const trimmed = value.trim();
    if (!trimmed) return;
    const sequence = ++searchSequence.current;
    const oldSession = activeSearch.current.sessionId;
    if (oldSession) void operation('search.cancel', { sessionId: oldSession });
    activeSearch.current = { sessionId: '', keyword: trimmed };
    setSearch(null); setKeyword(value); navigate('search'); setError('');
    try {
      const next = await request<SearchSnapshot>('search.start', { keyword: trimmed });
      if (sequence !== searchSequence.current) {
        if (isSearchSnapshot(next)) void operation('search.cancel', { sessionId: next.sessionId });
        return;
      }
      if (!isSearchSnapshot(next)) throw new Error('搜索结果数据无效');
      activeSearch.current.sessionId = next.sessionId;
      setSearch(current => newerSearch(current, next, next.sessionId, trimmed));
      // Reconcile the snapshot after listener registration/start response to avoid gaps.
      const latest = await request<SearchSnapshot>('search.snapshot', { sessionId: next.sessionId });
      if (sequence === searchSequence.current && isSearchSnapshot(latest)) setSearch(current => newerSearch(current, latest, next.sessionId, trimmed));
    } catch (error) { if (sequence === searchSequence.current) setError(errorText(error)); }
  }
  function back() {
    ++detailSequence.current;
    if (route === 'detail') navigate(origin);
    else if ((route === 'settings' || route === 'authorization')) navigate('my');
    else if (route !== 'home') navigate('home');
    else void operation('app.exit');
  }
  async function favorite() {
    if (!detail) return;
    const value = await operation<{ selected: boolean }>('favorites.set', { siteKey: detail.video.siteKey,
      vodId: detail.video.vodId, title: detail.video.title, pic: detail.video.pic, cid: detail.video.cid, selected: !detail.favorite });
    if (value) setDetail(current => current && current.video.id === detail.video.id ? { ...current, favorite: value.selected } : current);
  }
  async function setting(key: string, value: unknown) {
    const response = await operation<Record<string, unknown>>('settings.set', { key, value });
    if (response) {
      const next = await operation<Record<string, unknown>>('settings.get');
      if (next) { setSettings(next); if (key === 'displayMode') setBootstrap(previous => previous ? { ...previous, environment: { ...previous.environment, displayOverride: value as Bootstrap['environment']['displayOverride'] } } : previous); return true; }
    }
    return false;
  }
  async function loadMore() {
    const page = (home.page ?? 1) + 1;
    const sequence = homeSequence.current;
    setHomeBusy(true);
    const value = await operation<Listing>('home.load', { channel, page });
    if (value && sequence === homeSequence.current) setHome(current => ({ ...value, hasMore: value.hasMore ?? Boolean(value.pageCount && page < value.pageCount), items: [...new Map([...current.items, ...value.items].map(item => [item.id, item])).values()] }));
    if (sequence === homeSequence.current) setHomeBusy(false);
  }
  async function deleteHistory(video: Video) {
    const value = await operation<Listing>('history.delete', { key: video.key, cid: video.cid });
    if (value) setLibrary(value.items);
  }
  async function selectSite(siteKey: string) {
    const config = await operation<Record<string, unknown>>('sites.select', { siteKey });
    if (config) { setBootstrap(previous => previous ? { ...previous, config } : previous); const value = await operation<Listing>('home.load', { channel, page: 1 }); if (value) setHome(value); }
  }
  const busy = route === 'home' ? homeBusy : route === 'detail' ? detailBusy : route === 'recent' || route === 'favorites' ? libraryBusy : false;
  return { initialization, deleteHistory, selectSite, bootstrap, error, setError, busy, route, navigate, back, channel, setChannel, home, library, detail, open,
    keyword, setKeyword, search, startSearch, settings, setting, favorite, operation, loadMore };
}
export type NativeAppModel = ReturnType<typeof useNativeApp>;
