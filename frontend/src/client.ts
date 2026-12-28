import {DeviceEventEmitter, NativeModules} from 'react-native';

export type Video = {
  id: string; siteKey: string; vodId: string; cid: number; title: string; pic?: string;
  remark?: string; subtitle?: string; content?: string; key?: string;
  typeName?: string; year?: string; area?: string; director?: string; actor?: string; watchedAt?: number;
  positionMs?: number; durationMs?: number; searchSources?: Video[];
};
export type Item = {id: string; name: string};
export type Listing = {items: Video[]; channels?: Item[]; page?: number; pageCount?: number};
export type Search = Listing & {
  sessionId: string; keyword: string; revision: number; completed: boolean;
  progress: {finished: number; total: number; failed: number};
};
export type DetailState = {
  favorite: boolean;
  progress?: {episodeId:string; sourceId?:string; episodeName?:string; positionMs:number; durationMs:number};
};
export type Detail = DetailState & {video: Video; sources: (Item & {episodes: Item[];netdisk?:boolean})[]};
export type Subscription = {
  id: number; name: string; active: boolean; siteCount: number; lastUpdated: number; lastResult: number;
};
export type Config = {
  id: number; configured: boolean; name: string; sites: {key: string; name: string}[];
  currentHomeKey: string; revision: number;
  pluginTrust?: {digest:string; state:'pending'|'denied'|'allowed'; sources:string[]; count:number; kinds:string[]};
};
export type Settings = Record<string, boolean | string | number>;
export type Backup = {id:string; name:string; size:number; modifiedAt:number};
export type Bootstrap = {
  ready: boolean; configured: boolean; config: Config; channels: Item[]; version: string;
  updateEnabled: boolean; authorizationEnabled: boolean; settings: Settings; error?: string;
  environment: {deviceProfile: 'phone' | 'tablet' | 'tv'; reducedMotion: boolean};
};
export type Account = {cached: boolean; local: boolean; codeEnabled?: boolean; name?: string; configured?: boolean};
type Subscriptions = {config: Config; items: Subscription[]; channels?: Item[]};
export type OfflineTask = {
  taskId: string; cid: number; siteKey: string; vodId: string; sourceId: string; episodeId: string;
  title: string; episode: string; bytes: number; totalBytes: number; createdAt: number;
  state: 'pending' | 'downloading' | 'waiting' | 'completed' | 'failed' | 'cancelled' | 'missing';
  canRetry: boolean; canCancel: boolean; canDelete: boolean;
};
type Results = {
  'theme.set': {id:string};
  'local.list': {items:Item[]};
  'local.play': {handled:boolean};
  'backup.list': {items:Backup[]};
  'backup.create': {items:Backup[]};
  'backup.restore': {restored:boolean};
  'offline.list': {supported: boolean; canPause: false; canResume: false; items: OfflineTask[]};
  'offline.enqueue': OfflineTask;
  'offline.status': OfflineTask;
  'offline.retry': OfflineTask;
  'offline.cancel': OfflineTask;
  'offline.delete': {deleted: boolean; taskId: string};
  'offline.play': {handled: boolean};
  bootstrap: Bootstrap;
  'library.status': {cacheBytes:number; playbackCacheBytes:number; otherCacheBytes:number; availableBytes:number; complete:boolean;
    offlineDownloads:boolean; systemDownloads:boolean; systemStorage:boolean; cast:{sender:boolean; receiver:boolean; receiverName:string}};
  'subscription.list': Subscriptions;
  'subscription.add': Subscriptions;
  'subscription.edit': Subscriptions;
  'subscription.trust': Subscriptions;
  'subscription.activate': Subscriptions;
  'subscription.refresh': Subscriptions;
  'subscription.remove': Subscriptions;
  'sites.select': Config;
  'home.load': Listing;
  'search.start': Search;
  'search.snapshot': Search;
  'search.cancel': Search;
  'search.history': {items: string[]};
  'search.history.clear': {items: string[]};
  'detail.load': Detail;
  'detail.state': DetailState;
  'favorites.set': {selected: boolean};
  'favorites.list': Listing;
  'history.list': Listing;
  'history.delete': Listing;
  'settings.set': Settings;
  'settings.get': Settings;
  'live.groups': {items: (Item & {locked: boolean})[]};
  'live.configure': {items: (Item & {locked: boolean})[]};
  'live.channels': {items: Item[]};
  'live.unlock': {items: Item[]};
  'playback.open': {handled: boolean};
  'playback.live.open': {handled: boolean};
  'platform.open': {handled: boolean};
  'update.check': {handled: boolean};
  'authorization.get': Account;
  'authorization.refresh': Account;
  'authorization.code': Account;
  'authorization.qr.create': {id: string; qr: string};
  'authorization.qr.poll': {state: 'waiting' | 'expired' | 'verified'};
  'authorization.qr.cancel': {cancelled: boolean};
  'app.exit': {handled: boolean};
};
type Pending = {resolve: (result: unknown) => void; reject: (reason: Error) => void; timer: ReturnType<typeof setTimeout>};
type Event = {type: string; payload: unknown};
const pending = new Map<string, Pending>();
const listeners = new Set<(value: Event) => void>();
let serial = 0;

export function connect(onEvent: (value: Event) => void) {
  listeners.add(onEvent);
  const replies = DeviceEventEmitter.addListener('native-app-response', (json: string) => {
    const {requestId, result, error} = JSON.parse(json);
    const entry = pending.get(requestId);
    if (!entry) return;
    pending.delete(requestId);
    clearTimeout(entry.timer);
    if (error) entry.reject(new Error(error.message || '操作失败，请重试'));
    else entry.resolve(result);
  });
  const events = DeviceEventEmitter.addListener('native-app-event', (json: string) => {
    const value = JSON.parse(json) as Event;
    for (const listener of listeners) listener(value);
  });
  const back = DeviceEventEmitter.addListener('native-app-back', () => onEvent({type: 'back', payload: null}));
  return () => {
    replies.remove();
    events.remove();
    back.remove();
    listeners.delete(onEvent);
    for (const entry of pending.values()) {
      clearTimeout(entry.timer);
      entry.reject(new Error('页面已关闭'));
    }
    pending.clear();
  };
}

export function request<K extends keyof Results>(action: K, params: object = {}): Promise<Results[K]> {
  const requestId = 'next_' + Date.now() + '_' + (++serial);
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => {
      pending.delete(requestId);
      reject(new Error('操作超时，请检查网络后重试'));
    }, action.startsWith('subscription.') || action.startsWith('backup.') || action === 'bootstrap' ? 180000 : 60000);
    pending.set(requestId, {resolve: value => resolve(value as Results[K]), reject, timer});
    try {
      NativeModules.QingyuApp.postMessage(JSON.stringify({protocolVersion: 1, requestId, action, params}));
    } catch (error) {
      pending.delete(requestId);
      clearTimeout(timer);
      reject(error);
    }
  });
}

export function identity(video: Video) {
  return {siteKey: video.siteKey, vodId: video.vodId, cid: video.cid};
}
