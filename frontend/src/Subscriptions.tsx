import React, {useEffect, useRef, useState} from 'react';
import {ActivityIndicator, Alert, Image, Keyboard, Modal, ScrollView, View, Text} from 'react-native';
import {request} from './client';
import type {Config, Item, Subscription} from './client';
import {Action, Field, Icon, Note, Title, styles, useDesign} from './ui';

type Change = 'subscription.add' | 'subscription.edit' | 'subscription.activate' | 'subscription.refresh' | 'subscription.remove' | 'subscription.trust';
type Props = {
  config: Config;
  onChange: (config: Config, channels: Item[], openHome: boolean) => void;
  onBackRequest?: React.MutableRefObject<(()=>boolean)|null>;
};
const PAGE_SIZE = 24;
let verificationSerial = 0;

type Operation = {label:string; token?:string};
function discard(token:string) {
  // Only commit can publish a verified subscription. Cancellation also releases the native snapshot.
  void request('subscription.cancel', {token}).catch(() => {});
}

type Draft = {url:string; name:string; host:string};
function PhoneInput({inline=false,close}: {inline?:boolean;close:(draft?:Draft)=>void}) {
  const {c,height,width} = useDesign();
  const [qr,setQr] = useState('');
  const [error,setError] = useState('');
  const [attempt,setAttempt] = useState(0);
  const onReceive = useRef(close);
  onReceive.current = close;
  const size = Math.min(230, height * 0.42, width * 0.28);

  useEffect(()=>{
    let active = true;
    let id = '';
    let timer:ReturnType<typeof setTimeout>;
    const cancel = () => void request('subscription.qr.cancel',{id}).catch(()=>{});
    async function poll() {
      try {
        const result = await request('subscription.qr.poll',{id});
        if (!active) return;
        if (result.state === 'received') onReceive.current(result);
        else if (result.state === 'expired') setError('二维码已失效，请重新生成');
        else timer = setTimeout(poll, 800);
      } catch {
        if (active) setError('连接中断，请重新生成二维码');
      }
    }
    setError('');
    setQr('');
    request('subscription.qr.create').then(session=>{
      id = session.id;
      if (!active) return cancel();
      setQr(session.qr);
      timer = setTimeout(poll, 800);
    }).catch(e=>{if (active) setError(e.message);});
    return ()=>{
      active = false;
      clearTimeout(timer);
      if (id) cancel();
    };
  },[attempt]);

  const code = <View style={[styles.center,{width:size,height:size}]}>
    {qr ? <Image accessibilityLabel="手机输入订阅二维码" source={{uri:qr}} style={{width:size,height:size}}
      onError={()=>setError('二维码加载失败')}/> : <ActivityIndicator color={c.accent}/>}
  </View>;
  const retry = <Action preferred label="重新生成" onPress={()=>setAttempt(n=>n+1)}/>;
  if (inline) return <View style={[styles.center,styles.stack,{width:'43%'}]}>
    <Title small>手机扫码添加</Title>
    {error ? <View style={[styles.center,styles.stack,{minHeight:size}]}>
      <Note error>{error}</Note>
      {retry}
    </View> : <>
      {code}
      <Text style={[styles.caption,{textAlign:'center',color:c.faint,fontSize:15}]}>手机与电视连接同一局域网{'\n'}扫码后粘贴订阅链接并发送</Text>
    </>}
  </View>;
  return <Modal transparent visible onRequestClose={()=>close()}>
    <View style={[styles.grow,styles.center,{backgroundColor:c.overlay}]}>
      <View style={[styles.row,{width:Math.min(width-48,650),gap:28,padding:28,borderRadius:14,backgroundColor:c.paper}]}>
        {!error && code}
        <View style={[styles.grow,styles.stack]}>
          <Title small>手机扫码输入</Title>
          {error ? <Note error>{error}</Note> : <>
            <Text style={{color:c.ink,fontSize:17,lineHeight:26}}>手机和电视连接同一局域网。用手机扫码，粘贴订阅链接并发送。</Text>
            <Note>请保持此页面打开，发送后二维码失效。</Note>
          </>}
          <View style={styles.flow}>
            {!!error && retry}
            <Action preferred={!error} label="取消" onPress={()=>close()}/>
          </View>
        </View>
      </View>
    </View>
  </Modal>;
}

export function Subscriptions({config, onChange, onBackRequest}: Props) {
  const {wide, tv, c} = useDesign();
  const [items, setItems] = useState<Subscription[]>([]);
  const [page, setPage] = useState<'sites'|'trust'|'edit'>();
  const [editing, setEditing] = useState<Subscription | null>(null);
  const [url, setUrl] = useState('');
  const [name, setName] = useState('');
  const [scanning, setScanning] = useState(false);
  const [draft, setDraft] = useState<Draft>();
  const [filter, setFilter] = useState('');
  const [limit, setLimit] = useState(PAGE_SIZE);
  const [pending, setPending] = useState<Operation>();
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [failedList, setFailedList] = useState(false);
  const busy = useRef<Operation | null>(null);
  const listToken = useRef(0);
  const split = wide || tv;
  const trust = config.pluginTrust;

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
    return () => {
      ++listToken.current;
      if (busy.current?.token) discard(busy.current.token);
      busy.current = null;
    };
  }, []);
  useEffect(() => {
    setLimit(PAGE_SIZE);
    setFilter('');
  }, [config.id, config.revision]);

  function edit(item: Subscription | null) {
    setDraft(undefined);
    setPage('edit');
    setEditing(item);
    setName(item?.name ?? '');
    // Saved addresses may contain tokens. The bridge only supplies IDs and labels.
    setUrl('');
    setNotice('');
    setError('');
  }

  function resetDraft() {
    setDraft(undefined);
    setNotice('');
    setError('');
  }

  function closePanel() {
    setDraft(undefined);
    setPage(undefined);
    setEditing(null);
    setName('');
    setUrl('');
    setFilter('');
    setLimit(PAGE_SIZE);
    setError('');
    setNotice('');
  }

  function cancelVerification() {
    const token = busy.current?.token;
    if (!token) return;
    busy.current = null;
    setPending(undefined);
    setNotice(config.configured ? '已取消，原订阅未变' : '已取消验证');
    discard(token);
  }

  useEffect(()=>{
    if (!onBackRequest) return;
    onBackRequest.current = () => {
      if (scanning) {
        setScanning(false);
        return true;
      }
      if (busy.current) {
        cancelVerification();
        return true;
      }
      if (draft) {
        resetDraft();
        return true;
      }
      if (!page) return false;
      closePanel();
      return true;
    };
    return () => {onBackRequest.current = null;};
  },[page,onBackRequest,config.configured,scanning,draft]);

  async function run(label: string, action: () => Promise<void>, token?:string) {
    if (busy.current) return;
    const operation = {label, token};
    busy.current = operation;
    Keyboard.dismiss();
    setPending({...operation});
    setError('');
    setNotice('');
    try {
      await action();
    } catch (reason) {
      if (busy.current !== operation) return;
      if (operation.token) discard(operation.token);
      setError(reason instanceof Error ? reason.message : '操作失败，请重试');
    } finally {
      if (busy.current === operation) {
        busy.current = null;
        setPending(undefined);
      }
    }
  }

  function change(action: Change, params: {id?: number; name?: string; url?: string; digest?: string; allow?: boolean}) {
    const refresh = action === 'subscription.refresh';
    const remove = action === 'subscription.remove';
    const token = remove || action === 'subscription.trust' ? undefined : Date.now() + '_' + (++verificationSerial);
    const label = refresh ? '正在刷新订阅…' : remove ? '正在移除…' : token ? '正在验证订阅…' : '正在保存…';
    void run(label, async () => {
      if (token) {
        await request('subscription.verify', {...params, action, token});
        if (busy.current?.token !== token) {
          discard(token);
          return;
        }
        busy.current.token = undefined;
        setPending({label:'正在保存…'});
      }
      const result = token ? await request('subscription.commit', {token}) : await request(action, params);
      if (!busy.current) return;
      ++listToken.current;
      setFailedList(false);
      setItems(result.items);
      if (refresh && editing) {
        setEditing(result.items.find(item=>item.id===editing.id) ?? null);
      } else {
        closePanel();
      }
      if (refresh) setNotice('订阅已刷新');
      if (remove) setNotice('订阅已移除');
      const openHome = !refresh && (!remove || params.id === config.id);
      onChange(result.config, result.channels ?? [], openHome);
    }, token);
  }

  function save() {
    const address = draft?.url ?? url.trim();
    if (!editing && !address) return;
    change(editing ? 'subscription.edit' : 'subscription.add', {
      ...(editing && {id: editing.id}), name: (draft?.name ?? name).trim(), ...(address && {url: address}),
    });
  }

  function remove(item: Subscription) {
    Alert.alert('移除“' + item.name + '”？', '历史记录和收藏会保留。', [
      {text: '取消', style: 'cancel'},
      {text: '移除', style: 'destructive', onPress: () => change('subscription.remove', {id: item.id})},
    ], {cancelable: true});
  }

  function selectSite(siteKey: string) {
    if (siteKey === config.currentHomeKey) return closePanel();
    void run('正在切换站点…', async () => {
      const next = await request('sites.select', {siteKey});
      onChange(next, [{id: 'recommend', name: '推荐'}], true);
    });
  }

  const disabled = !!pending;
  const home = config.sites.find(site => site.key === config.currentHomeKey);
  const homeName = home?.name || home?.key || '未选择';
  const rule = {borderBottomWidth:1, borderColor:c.line};
  const label = {color:c.ink,fontSize:tv?18:16};
  function receive(value?:Draft) {
    setScanning(false);
    if (!value || busy.current) return;
    Keyboard.dismiss();
    setError('');
    setNotice('');
    setDraft({...value,name:value.name || name});
  }

  const tvAdd = tv && !editing;
  const editor = <View style={[styles.stack,tvAdd && {width:'100%',maxWidth:420,alignSelf:'center'}]}>
    <View style={[styles.row,{justifyContent:'space-between'}]}>
      <Title small>{editing ? '修改订阅' : !tv ? '添加订阅' : draft ? '确认订阅' : '手动输入'}</Title>
      {tv && editing && <Action label="手机扫码输入" preferred={!draft} disabled={disabled}
        onPress={()=>{Keyboard.dismiss(); setScanning(true);}}/>}
    </View>
    {scanning && <PhoneInput close={receive}/>}
    {draft ? <View style={styles.stack}>
      <Note>已收到手机发送的订阅，请核对来源后保存</Note>
      <Text style={label}>{draft.host}</Text>
    </View> : <Field key={editing?.id ?? 'new'} accessibilityLabel="订阅地址" keyboardType="url" maxLength={4096}
      autoComplete="off" importantForAutofill="no" hasTVPreferredFocus={tvAdd}
      placeholder={editing ? '新地址，留空保留原地址' : '输入或粘贴完整订阅地址'}
      value={url} onChangeText={setUrl} editable={!disabled} />}
    <Field accessibilityLabel="订阅名称（可选）" placeholder="订阅名称（可选）" maxLength={100}
      value={draft?.name ?? name} onChangeText={text=>draft ? setDraft({...draft,name:text}) : setName(text)}
      returnKeyType="done" onSubmitEditing={save} editable={!disabled} />
    <Action primary preferred={!!draft} label="保存并使用" disabled={disabled || (!editing && !draft && !url.trim())} onPress={save} />
    {!!draft && <Action plain label={tvAdd?'重新扫码或输入':'重新输入地址'} disabled={disabled} onPress={resetDraft}/>}
    {editing && <>
      <Note>{editing.siteCount} 个站点{editing.lastUpdated > 0 ? ' · 上次更新 ' + new Date(editing.lastUpdated).toLocaleString() : ''}</Note>
      <View style={styles.flow}>
        <Action plain label="取消修改" disabled={disabled} onPress={closePanel}/>
        <Action plain label="刷新" disabled={disabled} onPress={()=>change('subscription.refresh',{id:editing.id})}/>
        <Action plain label="移除" danger disabled={disabled} onPress={()=>remove(editing)}/>
      </View>
    </>}
    {!editing && config.configured && !tv && <Action plain label="取消" disabled={disabled} onPress={closePanel}/>}
  </View>;

  const addSubscription = <Action plain label="添加订阅" preferred={tv&&!page} disabled={disabled} style={rule} onPress={()=>edit(null)}>
      <View style={[styles.row,{width:'100%',minHeight:54}]}>
        <Icon name="plus" size={20} color={c.accent}/>
        <Text style={[styles.grow,label]}>添加订阅</Text>
        <Icon name="chevron" size={16} color={c.faint}/>
      </View>
    </Action>;
  const list = <View>
    {config.configured && <View style={[rule,{paddingBottom:20,marginBottom:24,gap:6}]}>
      <Note>当前订阅</Note>
      <View style={styles.row}>
        <Text style={[styles.grow, label,{fontWeight:'700'}]}>{config.name}</Text>
        <Action plain label="刷新" disabled={disabled}
          onPress={()=>change('subscription.refresh',{id:config.id})}>
          <Icon name="refresh" size={20}/>
        </Action>
      </View>
      <Note>首页站点 · {homeName}</Note>
    </View>}
    {failedList && <Action label="重新读取订阅列表" disabled={disabled} onPress={() => void readList()} />}
    {tv && <View style={{marginBottom:16}}>{addSubscription}</View>}
    {!!items.length && <Note>全部订阅</Note>}
    {items.map(item => <View key={item.id} style={rule}>
      <View style={[styles.row,{minHeight:58}]}>
        {item.active ?
          <Text style={[label,styles.grow,{color:c.accent}]}>{item.name}</Text> :
          <Action label="使用" plain style={styles.grow} disabled={disabled}
            onPress={()=>change('subscription.activate',{id:item.id})}>
            <Text style={[label,{width:'100%'}]}>{item.name}</Text>
          </Action>}
        <Action label="修改" plain disabled={disabled} onPress={()=>edit(item)}>
          <Text style={{color:item.active?c.accent:c.faint,fontSize:tv?17:14}}>编辑</Text>
        </Action>
        {item.active && <Icon name="check" size={18} color={c.accent}/>}
      </View>
      {item.lastResult<0&&<Note error>上次刷新失败，已保留原有内容。</Note>}
    </View>)}
    {!tv && addSubscription}
  </View>;

  const query = filter.trim().toLowerCase();
  const sites = query ? config.sites.filter(site => (site.name || site.key).toLowerCase().includes(query)) : config.sites;
  const choices = page==='sites' && <View style={styles.stack}>
    <Title small>首页站点</Title>
    {config.sites.length > PAGE_SIZE && <Field accessibilityLabel="筛选站点" placeholder="输入站点名称"
      value={filter} onChangeText={text => { setFilter(text); setLimit(PAGE_SIZE); }} />}
    {!sites.length && <Note>{query ? '没有匹配的站点' : '当前订阅暂无可用站点'}</Note>}
    <View style={styles.flow}>
      {sites.slice(0, limit).map((site,i) => <Action key={site.key} label={site.name || site.key}
        style={{maxWidth:'100%'}} preferred={tv&&i===0&&!filter} selected={site.key === config.currentHomeKey}
        disabled={disabled} onPress={() => selectSite(site.key)} />)}
      {sites.length > limit && <Action label="更多站点" onPress={() => setLimit(limit + PAGE_SIZE)} />}
    </View>
    <Action plain label="取消" onPress={closePanel} disabled={disabled}/>
  </View>;

  const consent = trust && <View style={styles.stack}>
    <Title small>{trust.state === 'allowed' ? '已启用外部插件' : '外部插件已停用'}</Title>
    <Note>{config.name} · {trust.kinds.join('、')} · {trust.count} 项声明</Note>
    <Note>来源 {trust.sources.join('、') || '未知'} · 声明摘要 {trust.digest.slice(0, 12)}</Note>
    <Note>外部代码在应用内运行，可能访问应用数据。请只启用可信来源。停用后仍可使用普通站点。</Note>
    <View style={styles.flow}>
      <Action label={trust.state === 'allowed' ? '停用插件' : '信任并启用'} disabled={disabled}
        onPress={() => change('subscription.trust', {id:config.id, digest:trust.digest, allow:trust.state === 'denied'})} />
      <Action plain label="取消" onPress={closePanel} disabled={disabled}/>
    </View>
  </View>;

  function setting(key:'sites'|'trust', text:string, value:string) {
    return <Action plain label={text} disabled={disabled} style={rule}
      onPress={()=>{setPage(key);setError('');setNotice('');}}>
      <View style={[styles.row,{width:'100%',minHeight:54}]}>
        <Text style={label}>{text}</Text>
        <Text numberOfLines={1} style={[styles.grow,{textAlign:'right',color:c.faint,fontSize:tv?17:14}]}>{value}</Text>
        <Icon name="chevron" size={16} color={c.faint}/>
      </View>
    </Action>;
  }
  const preferences = config.configured && <View>
    <Note>订阅偏好</Note>
    {setting('sites','默认首页站点',homeName)}
    {trust && setting('trust','外部插件信任',trust.state==='allowed'?'已启用':'已停用')}
  </View>;
  const status = !!(error || pending || notice) && <View accessibilityLiveRegion="polite">
    <View style={styles.row}>
      <View style={styles.grow}><Note error={!!error}>{error || pending?.label || notice}</Note></View>
      {pending?.token && <Action plain label="取消验证" preferred={tv} onPress={cancelVerification}/>}
    </View>
  </View>;
  const detail = page==='edit' ? editor : page==='sites' ? choices : page==='trust' ? consent : preferences;
  const showEditor = (!config.configured && !items.length) || (tvAdd && page==='edit');
  return <View style={[styles.grow,{gap:14,paddingTop:12}]}>
    {status}
    {showEditor ? <ScrollView keyboardShouldPersistTaps="handled" contentContainerStyle={[styles.page,tv && {justifyContent:'center'}]}>
      {failedList && <Action label="重新读取订阅列表" disabled={disabled} onPress={() => void readList()} />}
      {tvAdd && !draft && !disabled ? <View style={[styles.row,{width:'100%',maxWidth:860,alignSelf:'center',gap:0}]}>
        <PhoneInput inline close={receive}/>
        <View style={{width:1,height:'78%',backgroundColor:c.line}}/>
        <View style={[styles.grow,{paddingHorizontal:'5%'}]}>{editor}</View>
      </View> : editor}
    </ScrollView> : split ? <View style={[styles.grow,{flexDirection:'row',gap:36}]}>
      <ScrollView style={styles.grow} contentContainerStyle={styles.page}>{list}</ScrollView>
      <ScrollView key={page} keyboardShouldPersistTaps="handled" style={styles.grow} contentContainerStyle={styles.page}>
        {detail}
      </ScrollView>
    </View> : <ScrollView key={page} keyboardShouldPersistTaps="handled" contentContainerStyle={[styles.page,{gap:26}]}>
      {!page && list}
      {detail}
    </ScrollView>}
  </View>;
}
