import React, {useEffect, useRef, useState} from 'react';
import {ActivityIndicator, AppState, Image, Modal, ScrollView, StyleSheet, Text, View} from 'react-native';
import {request} from './client';
import type {Account, Bootstrap, Settings} from './client';
import {Action, Fade, Field, Mark, Note, styles as s, Title, useDesign} from './ui';

type Props = {bootstrap:Bootstrap; onSettings:(settings:Settings)=>void};
type Provider = 'quark'|'uc';
const drives: Record<Provider,string> = {quark:'夸克网盘',uc:'UC 网盘'};
const providers: Provider[] = ['quark','uc'];
const sections = ['观看偏好','网盘授权','存储','关于'] as const;
const speeds = [0.5,0.8,1,1.2,1.5,2,3,5];
const ratios = ['原始','16:9','4:3','填充','裁剪'];
const message = (error:unknown) => error instanceof Error ? error.message : '操作失败，请重试';

export function Preferences({bootstrap,onSettings}:Props) {
  const {tv,wide} = useDesign();
  const [section,setSection] = useState<typeof sections[number]>('观看偏好');
  const [error,setError] = useState('');
  const saving = useRef(false);
  const settings = bootstrap.settings;
  const split = tv || wide;

  async function save(key:string, value:boolean|number) {
    if (saving.current || settings[key] === value) return;
    saving.current = true;
    setError('');
    try { onSettings(await request('settings.set',{key,value})); }
    catch (e) { setError(message(e)); }
    finally { saving.current = false; }
  }

  function toggle(key:string, label:string, hint?:string) {
    const enabled = settings[key] === true;
    return <Toggle label={label} hint={hint} enabled={enabled} change={()=>void save(key,!enabled)}/>;
  }
  function options(key:string, label:string, labels:string[], values?:number[]) {
    return <View style={{gap:10}}>
      <Title small>{label}</Title>
      <View style={s.flow}>{labels.map((text,index)=>{
        const value = values?.[index] ?? index;
        return <Action key={text} label={text} selected={(key==='speed'?currentSpeed:settings[key])===value} onPress={()=>void save(key,value)}/>;
      })}</View>
    </View>;
  }

  const currentSpeed = Number(Number(settings.speed).toFixed(2)) || 1;
  const choices = speeds.includes(currentSpeed) ? speeds : [...speeds,currentSpeed].sort((a,b)=>a-b);
  const groups = sections.filter(item=>item!=='网盘授权' || bootstrap.authorizationEnabled);
  const menu = groups.map(item=><Action key={item} label={item} selected={item===section}
    plain preferred={tv && item==='观看偏好'} onPress={()=>{setError(''); setSection(item);}}/>);

  return <View style={[s.grow, {flexDirection:split?'row':'column',gap:split?24:12}]}>
    {split ? <ScrollView style={{maxWidth:tv?190:150,flexShrink:0}} contentContainerStyle={{gap:6}}>{menu}</ScrollView>
      : <View style={s.flow}>{menu}</View>}
    <ScrollView key={section} style={s.grow} contentContainerStyle={local.content} keyboardShouldPersistTaps="handled">
      <Fade style={s.stack}>
        {!!error && <Note error>{error}</Note>}
        {section==='观看偏好' && <>
          {toggle('autoNext','自动连播','播完当前集后继续播放下一集')}
          {options('speed','播放倍速',choices.map(value=>value+'×'),choices)}
          {options('scale','画面比例',ratios)}
          {!tv && options('background','后台播放',['关闭','仅音频','画中画'])}
          {toggle('incognito','无痕观看','开启后不保存新的观看和搜索记录')}
          {toggle('adblock','广告过滤')}
          {toggle('danmakuLoad','加载弹幕')}
          {settings.danmakuLoad===true && <>
            {toggle('danmakuShow','显示弹幕')}
            {toggle('danmakuAuto','自动加载弹幕')}
          </>}
        </>}
        {section==='网盘授权' && bootstrap.authorizationEnabled && <Authorization/>}
        {section==='存储' && <Storage/>}
        {section==='关于' && <>
          <View style={s.row}>
            <Mark size={48}/>
            <View style={s.grow}><Title small>晴雨影视</Title><Note>版本 {bootstrap.version}</Note></View>
          </View>
          {bootstrap.updateEnabled
            ? <>{toggle('autoUpdate','自动检查更新')}<UpdateCheck/></>
            : <Note>此版本未配置在线更新服务。</Note>}
          <Title small>开源许可</Title>
          <Note>GNU General Public License v3.0</Note>
        </>}
      </Fade>
    </ScrollView>
  </View>;
}

function Toggle({label,hint,enabled,change}:{label:string;hint?:string;enabled:boolean;change:()=>void}) {
  const {c,tv} = useDesign();
  return <Action label={label+(enabled?'，已开启':'，已关闭')} selected={enabled} onPress={change}>
    <View style={[s.row,local.row,{backgroundColor:c.surface}]}>
      <View style={s.grow}>
        <Text style={[s.label,{color:c.ink,fontSize:tv?18:16}]}>{label}</Text>
        {hint && <Text style={[s.caption,{color:c.faint}]}>{hint}</Text>}
      </View>
      <View style={[local.track,{backgroundColor:enabled?c.accent:c.line,alignItems:enabled?'flex-end':'flex-start'}]}>
        <View style={[local.thumb,{backgroundColor:enabled?c.onAccent:c.faint}]}/>
      </View>
    </View>
  </Action>;
}

function UpdateCheck() {
  const [busy,setBusy] = useState(false);
  const [error,setError] = useState('');
  async function check() {
    if (busy) return;
    setBusy(true); setError('');
    try { await request('update.check'); }
    catch (e) { setError(message(e)); }
    finally { setBusy(false); }
  }
  return <>
    <Action label={busy?'正在检查…':'检查更新'} onPress={()=>void check()} disabled={busy}/>
    {!!error && <Note error>{error}</Note>}
  </>;
}

function bytes(value:number) {
  const units = ['B','KB','MB','GB','TB'];
  let index = 0;
  while (value>=1024 && index<units.length-1) {value/=1024; index++;}
  return value.toFixed(index && value<100 ? 1 : 0)+' '+units[index];
}

function Storage() {
  const {c} = useDesign();
  const [status,setStatus] = useState<Awaited<ReturnType<typeof request<'library.status'>>>>();
  const [error,setError] = useState('');
  const [revision,setRevision] = useState(0);
  useEffect(()=>{
    let current = true;
    setError('');
    request('library.status').then(result=>{if (current) setStatus(result);})
      .catch(e=>{if (current) setError(message(e));});
    const listener = AppState.addEventListener('change',state=>{
      if (state==='active') setRevision(value=>value+1);
    });
    return ()=>{current=false; listener.remove();};
  },[revision]);
  return <>
    <Title small>缓存占用</Title>
    {status ? <>
      <Text style={[s.heading,{color:c.accent}]}>{bytes(status.cacheBytes)}</Text>
      {!status.complete && <Note>部分目录无法读取，仅显示已统计的缓存。</Note>}
      <View style={[local.panel,{backgroundColor:c.surface}]}>
        <Note>播放缓存　{bytes(status.playbackCacheBytes)}</Note>
        <Note>其他缓存　{bytes(status.otherCacheBytes)}</Note>
        <Note>设备可用空间　{bytes(status.availableBytes)}</Note>
      </View>
      {status.systemStorage && <>
        <Note>在系统的应用信息中选择“清除缓存”。“清除数据”会同时移除订阅、授权和观看记录。</Note>
        <Action label="打开系统应用信息" onPress={()=>void request('platform.open',{target:'storage'}).catch(e=>setError(message(e)))}/>
      </>}
    </> : !error && <ActivityIndicator color={c.accent}/>}
    {!!error && <Note error>{error}</Note>}
    <Action label="重新统计" onPress={()=>setRevision(value=>value+1)}/>
  </>;
}

function Authorization() {
  const {c} = useDesign();
  const [provider,setProvider] = useState<Provider>('quark');
  const [accounts,setAccounts] = useState<Partial<Record<Provider,Account>>>({});
  const [qr,setQr] = useState(false);
  const [code,setCode] = useState('');
  const [busy,setBusy] = useState(false);
  const [error,setError] = useState('');
  const [notice,setNotice] = useState('');
  const [revision,setRevision] = useState(0);
  const account = accounts[provider];
  const canRefresh = providers.some(key=>accounts[key]?.cached && !accounts[key]?.local && accounts[key]?.codeEnabled);
  useEffect(()=>{
    let current = true;
    setError('');
    // Read both local account states. A code already verified for one drive may refresh the other.
    for (const key of providers) {
      request('authorization.get',{provider:key}).then(result=>{
        if (current) setAccounts(previous=>({...previous,[key]:result}));
      }).catch(e=>{if (current && key===provider) setError(message(e));});
    }
    return ()=>{current=false;};
  },[provider,revision]);

  async function apply(refresh:boolean) {
    if (busy || !account?.codeEnabled || account.local || (!refresh && !code.trim())) return;
    setBusy(true); setError(''); setNotice('');
    try {
      const result = refresh ? await request('authorization.refresh',{provider})
        : await request('authorization.code',{provider,code:code.trim()});
      setAccounts(previous=>({...previous,[provider]:result}));
      setCode(''); setNotice(refresh?'已刷新授权':'授权成功');
    } catch (e) { setError(message(e)); }
    finally { setBusy(false); }
  }
  return <>
    <View style={s.flow}>{providers.map(key=><Action key={key} label={drives[key]} selected={provider===key} disabled={busy}
      onPress={()=>{if (provider===key) return; setProvider(key); setCode(''); setError(''); setNotice('');}}/>)}</View>
    <View style={[local.panel,{backgroundColor:c.surface}]}>
      <Title small>{drives[provider]}</Title>
      {account ? <Note>{account.cached ? [account.name,account.local?'个人账号已登录':'已授权'].filter(Boolean).join(' · ') : '未授权'}</Note>
        : !error && <ActivityIndicator color={c.accent}/>}
      {account && <Action label={account.cached?'扫码更换账号':'扫码登录'} primary disabled={busy}
        onPress={()=>{setError(''); setNotice(''); setCode(''); setQr(true);}}/>}
      {account?.cached && <Note>登录成功后才会替换当前授权。</Note>}
      {!account && !!error && <Action label="重新读取" onPress={()=>setRevision(value=>value+1)}/>}
    </View>
    {account?.codeEnabled && !account.local && <>
      {!account.cached && <>
        <Field accessibilityLabel="授权码" secureTextEntry autoComplete="off" placeholder="输入授权码" maxLength={128}
          value={code} onChangeText={setCode} editable={!busy} onSubmitEditing={()=>void apply(false)}/>
        <Action disabled={busy || !code.trim()} label="验证授权码" onPress={()=>void apply(false)}/>
      </>}
      {canRefresh && <Action disabled={busy} label="刷新授权" onPress={()=>void apply(true)}/>}
    </>}
    {!!notice && <Note>{notice}</Note>}
    {!!error && <Note error>{error}</Note>}
    {qr && <Login provider={provider} close={verified=>{
      setQr(false);
      if (verified) {setRevision(value=>value+1); setNotice('扫码登录成功');}
    }}/>}
  </>;
}

function Login({provider,close}:{provider:Provider;close:(verified:boolean)=>void}) {
  const {c,tv,width,height} = useDesign();
  const [attempt,setAttempt] = useState(0);
  const [uri,setUri] = useState('');
  const [error,setError] = useState('');
  const size = Math.min(280,width-88,Math.max(128,height-250));
  useEffect(()=>{
    let current = true;
    let timer:ReturnType<typeof setTimeout>|undefined;
    let id = '';
    const cancel = ()=>void request('authorization.qr.cancel',{provider,id}).catch(()=>{});
    async function poll() {
      try {
        const result = await request('authorization.qr.poll',{provider,id});
        if (!current) return;
        if (result.state==='verified') {id=''; close(true);}
        else if (result.state==='expired') {id=''; setError('二维码已过期');}
        else timer = setTimeout(poll,3000);
      } catch (e) { if (current) setError(message(e)); }
    }
    setUri(''); setError('');
    request('authorization.qr.create',{provider}).then(session=>{
      id=session.id;
      if (!current) {cancel(); return;}
      setUri(session.qr);
      timer = setTimeout(poll,3000);
    }).catch(e=>{if (current) setError(message(e));});
    return ()=>{
      current=false;
      if (timer!==undefined) clearTimeout(timer);
      if (id) cancel();
    };
  },[provider,attempt]);

  return <Modal transparent visible onRequestClose={()=>close(false)}>
    <View style={[s.grow,s.center,local.scrim]}>
      <ScrollView style={[local.dialog,{backgroundColor:c.paper}]} contentContainerStyle={[s.center,s.stack,{padding:20}]}>
        <Title small>{drives[provider]}扫码登录</Title>
        {error ? <Note error>{error}</Note> : uri
          ? <Image accessibilityLabel={drives[provider]+'登录二维码'} source={{uri}} onError={()=>setError("二维码加载失败")} style={{width:size,height:size}}/>
          : <ActivityIndicator color={c.accent}/>}
        {!error && !!uri && <Note>请用手机上的{drives[provider]}扫码并确认。</Note>}
        <View style={s.flow}>
          <Action preferred={tv} label="取消" onPress={()=>close(false)}/>
          {!!error && <Action primary label="重新生成" onPress={()=>setAttempt(value=>value+1)}/>}
        </View>
      </ScrollView>
    </View>
  </Modal>;
}

const local = StyleSheet.create({
  content:{flexGrow:1,paddingBottom:44,width:'100%',maxWidth:640,alignSelf:'center'},
  row:{width:'100%',paddingVertical:13,paddingHorizontal:16,borderRadius:13},
  panel:{gap:12,padding:18,borderRadius:16},
  track:{width:46,height:28,padding:4,borderRadius:14},
  thumb:{width:20,height:20,borderRadius:10},
  scrim:{padding:18,backgroundColor:'#0009'},
  dialog:{width:'100%',maxWidth:420,maxHeight:'100%',flexGrow:0,borderRadius:20},
});
