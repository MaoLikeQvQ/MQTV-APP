import React, {useEffect, useRef, useState} from 'react';
import {Alert, Keyboard, ScrollView, Text, View} from 'react-native';
import {request} from './client';
import type {Config, Item, Subscription} from './client';
import {Action, Field, Note, Title, styles, useDesign} from './ui';

type Change = 'subscription.add' | 'subscription.edit' | 'subscription.activate' | 'subscription.refresh' | 'subscription.remove' | 'subscription.trust';
type Props = {config: Config; onChange: (config: Config, channels: Item[], openHome: boolean) => void};
const PAGE_SIZE = 24;

export function Subscriptions({config, onChange}: Props) {
  const {wide, tv, c} = useDesign();
  const [items, setItems] = useState<Subscription[]>([]);
  const [editing, setEditing] = useState<Subscription | null>(null);
  const [url, setUrl] = useState('');
  const [name, setName] = useState('');
  const [filter, setFilter] = useState('');
  const [limit, setLimit] = useState(PAGE_SIZE);
  const [pending, setPending] = useState('');
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [failedList, setFailedList] = useState(false);
  const busy = useRef(false);
  const listToken = useRef(0);
  const split = wide || tv;
  const trust = config.pluginTrust;
  const needsDecision = trust?.state === 'pending';

  async function readList() {
    const token = ++listToken.current;
    setFailedList(false);
    try {
      const data = await request('subscription.list');
      if (token !== listToken.current) return;
      setItems(data.items);
      if (data.config.revision !== config.revision || data.config.id !== config.id) {
        const channels = data.config.sites.length ? [{id:'recommend', name:'推荐'}] : [];
        onChange(data.config, data.channels ?? channels, false);
      }
    } catch {
      if (token === listToken.current) setFailedList(true);
    }
  }
  useEffect(() => {
    void readList();
    return () => { ++listToken.current; };
  }, []);
  useEffect(() => {
    setLimit(PAGE_SIZE);
    setFilter('');
  }, [config.id, config.revision]);

  function edit(item: Subscription | null) {
    setEditing(item);
    setName(item?.name ?? '');
    // Saved addresses may contain tokens. The bridge only supplies IDs and labels.
    setUrl('');
    setNotice('');
    setError('');
  }

  async function run(label: string, action: () => Promise<void>) {
    if (busy.current) return;
    busy.current = true;
    Keyboard.dismiss();
    setPending(label);
    setError('');
    setNotice('');
    try {
      await action();
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : '操作失败，请重试');
    } finally {
      busy.current = false;
      setPending('');
    }
  }

  function change(action: Change, params: {id?: number; name?: string; url?: string; digest?: string; allow?: boolean}) {
    const refresh = action === 'subscription.refresh';
    const remove = action === 'subscription.remove';
    void run(refresh ? '正在刷新订阅…' : remove ? '正在移除…' : '正在验证订阅…', async () => {
      const result = await request(action, params);
      ++listToken.current;
      setFailedList(false);
      setItems(result.items);
      if (remove && params.id === editing?.id) edit(null);
      if (refresh) setNotice('订阅已刷新');
      if (remove) setNotice('订阅已移除');
      if (action === 'subscription.add' || action === 'subscription.edit') edit(null);
      const openHome = result.config.pluginTrust?.state !== 'pending' && !refresh && (!remove || params.id === config.id);
      onChange(result.config, result.channels ?? [], openHome);
    });
  }

  function save() {
    const address = url.trim();
    if (!editing && !address) return;
    change(editing ? 'subscription.edit' : 'subscription.add', {
      ...(editing && {id: editing.id}), name: name.trim(), ...(address && {url: address}),
    });
  }

  function remove(item: Subscription) {
    Alert.alert('移除“' + item.name + '”？', '历史记录和收藏会保留。', [
      {text: '取消', style: 'cancel'},
      {text: '移除', style: 'destructive', onPress: () => change('subscription.remove', {id: item.id})},
    ], {cancelable: true});
  }

  function selectSite(siteKey: string) {
    if (siteKey === config.currentHomeKey) return;
    void run('正在切换站点…', async () => {
      const next = await request('sites.select', {siteKey});
      onChange(next, [{id: 'recommend', name: '推荐'}], true);
    });
  }

  const disabled = !!pending;
  const editor = <View style={styles.stack}>
    <Title small>{editing ? '修改订阅' : '添加订阅'}</Title>
    <Field key={editing?.id ?? 'new'} accessibilityLabel="订阅地址" keyboardType="url" maxLength={4096}
      autoComplete="off" importantForAutofill="no" hasTVPreferredFocus={tv && (!config.configured || !!editing)}
      placeholder={editing ? '新地址，留空保留原地址' : '输入或粘贴完整订阅地址'}
      value={url} onChangeText={setUrl} editable={!disabled} />
    <Field accessibilityLabel="订阅名称（可选）" placeholder="订阅名称（可选）" maxLength={100}
      value={name} onChangeText={setName} returnKeyType="done" onSubmitEditing={save} editable={!disabled} />
    <View style={styles.flow}>
      <Action primary label="保存并使用" disabled={disabled || (!editing && !url.trim())} onPress={save} />
      {editing && <Action label="取消修改" disabled={disabled} onPress={() => edit(null)} />}
    </View>
  </View>;

  const list = <View style={styles.stack}>
    {items.length > 0 && <Title small>点播订阅</Title>}
    {failedList && <Action label="重新读取订阅列表" disabled={disabled} onPress={() => void readList()} />}
    {items.map(item => <View key={item.id} style={{gap:8, paddingBottom:16, borderBottomColor:c.line, borderBottomWidth:1}}>
      <View style={styles.row}>
        <Text style={[styles.grow, styles.label, {color:c.ink, fontSize:tv?19:16}]}>{item.name}</Text>
        {item.active && <Text style={[styles.caption, {color:c.accent, fontWeight:'700'}]}>使用中</Text>}
      </View>
      <Note>{item.siteCount} 个站点{item.lastUpdated > 0 ? ' · 上次更新 ' + new Date(item.lastUpdated).toLocaleString() : ''}</Note>
      {item.lastResult < 0 && <Note error>上次刷新失败，已保留原有内容。</Note>}
      <View style={styles.flow}>
        {!item.active && <Action label="使用" disabled={disabled} onPress={() => change('subscription.activate', {id:item.id})} />}
        <Action label="刷新" disabled={disabled} preferred={tv && item.active && !editing && !needsDecision}
          onPress={() => change('subscription.refresh', {id:item.id})} />
        <Action label="修改" selected={editing?.id === item.id} disabled={disabled} onPress={() => edit(item)} />
        <Action label="移除" danger disabled={disabled} onPress={() => remove(item)} />
      </View>
    </View>)}
  </View>;

  const query = filter.trim().toLowerCase();
  const sites = config.sites.filter(site => (site.name || site.key).toLowerCase().includes(query));
  const choices = config.configured && <View style={styles.stack}>
    <Title small>首页站点</Title>
    {config.sites.length > PAGE_SIZE && <Field accessibilityLabel="筛选站点" placeholder="输入站点名称"
      value={filter} onChangeText={text => { setFilter(text); setLimit(PAGE_SIZE); }} />}
    {!sites.length && <Note>{query ? '没有匹配的站点' : '当前订阅暂无可用站点'}</Note>}
    <View style={styles.flow}>
      {sites.slice(0, limit).map(site => <Action key={site.key} label={site.name || site.key}
        style={{maxWidth:'100%'}} selected={site.key === config.currentHomeKey}
        disabled={disabled} onPress={() => selectSite(site.key)} />)}
      {sites.length > limit && <Action label="更多站点" onPress={() => setLimit(limit + PAGE_SIZE)} />}
    </View>
  </View>;

  return <ScrollView keyboardShouldPersistTaps="handled" contentContainerStyle={styles.page}>
    {!!(error || pending || notice) && <View accessibilityLiveRegion="polite"><Note error={!!error}>{error || pending || notice}</Note></View>}
    {trust && <View style={[styles.stack, {paddingBottom:16, borderBottomWidth:1, borderBottomColor:c.line}]}>
      <Title small>{needsDecision ? '是否信任并启用外部插件？' : trust.state === 'allowed' ? '已启用外部插件' : '外部插件已停用'}</Title>
      <Note>{config.name} · {trust.kinds.join('、')} · {trust.count} 项声明</Note>
      <Note>来源 {trust.sources.join('、') || '未知'} · 声明摘要 {trust.digest.slice(0, 12)}</Note>
      <Note>外部代码在应用内运行，可能访问应用数据。请只启用可信来源。停用后仍可使用普通站点。</Note>
      <View style={styles.flow}>
        {trust.state !== 'denied' && <Action label={needsDecision ? '不启用插件' : '停用插件'}
          disabled={disabled} preferred={tv && needsDecision} onPress={() => change('subscription.trust', {id:config.id, digest:trust.digest, allow:false})} />}
        {trust.state !== 'allowed' && <Action label="信任并启用" disabled={disabled}
          onPress={() => change('subscription.trust', {id:config.id, digest:trust.digest, allow:true})} />}
      </View>
    </View>}
    {split && (items.length > 0 || failedList) ? <View style={{flexDirection:'row', gap:24, alignItems:'flex-start'}}>
      <View style={styles.grow}>{list}</View>
      <View style={[styles.stack, {flex:1.15, minWidth:0}]}>{editor}{choices}</View>
    </View> : <>{editor}{list}{choices}</>}
  </ScrollView>;
}
