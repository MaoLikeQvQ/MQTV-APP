import React, {useEffect, useRef, useState} from 'react';
import {ActivityIndicator, Alert, AppState, Image, Modal, ScrollView, StyleSheet, TVFocusGuideView, View, Text} from 'react-native';
import {request} from './client';
import type {Account, Backup, Bootstrap, Settings} from './client';
import {Action, Fade, Field, Icon, Mark, Note, styles as s, ThemePicker, Title, useDesign} from './ui';
import type {SymbolName} from './ui';
import {useUpdate} from './UpdateStatus';

type Props = {
  bootstrap: Bootstrap;
  onSettings: (settings:Settings)=>void;
  initial?: Section;
  onSubscriptions?: ()=>void;
  library?: React.ReactNode;
  onRestored: ()=>void;
  onBackRequest?: React.MutableRefObject<(()=>boolean)|null>;
};
type Provider = 'quark'|'uc';
const drives: Record<Provider,string> = {quark:'夸克网盘',uc:'UC 网盘'};
const providers: Provider[] = ['quark','uc'];
const sections = {
  playback:'播放设置', danmaku:'弹幕设置', general:'通用设置', drive:'网盘授权',
  storage:'存储空间', backup:'备份与恢复', update:'版本更新', about:'关于应用',
  subscriptions:'订阅管理', library:'播放与文件',
};
type Section = keyof typeof sections;
const speeds = [0.5,0.75,0.8,1,1.2,1.25,1.5,2,3,5];
const ratios = ['原始','16:9','4:3','填充','裁剪'];
const message = (error:unknown) => error instanceof Error ? error.message : '操作失败，请重试';

type EntryProps = {
  title:string; icon?:SymbolName; value?:string; active?:boolean; preferred?:boolean;
  label?:string; onPress:()=>void; onFocus?:()=>void; disabled?:boolean; highlight?:boolean;
};
function Entry({title,icon,value,active,preferred,label,onPress,onFocus,disabled,highlight}:EntryProps) {
  const {c,tv} = useDesign();
  const menu=tv && active!==undefined;
  return <Action label={label??(highlight?title+'，'+value:title)} plain compact={menu} preferred={preferred} selected={active}
    disabled={disabled} keepFocusWhenDisabled={tv} onPress={onPress} onFocus={onFocus}>
    <View style={[s.row,local.row,{borderColor:c.line},tv && {paddingHorizontal:10},menu && local.menuRow]}>
      {icon && !tv && <Icon name={icon} color={c.accent} size={19}/>}
      <Text style={[s.grow,{color:active?c.accent:c.ink,fontSize:tv?18:16}]}>{title}</Text>
      {!!value && <Text numberOfLines={1} style={{maxWidth:'46%',fontSize:tv?16:14,color:highlight?c.accent:c.faint}}>{value}</Text>}
      <Icon name="chevron" size={16} color={c.faint}/>
    </View>
  </Action>;
}

export function Preferences({bootstrap,onSettings,initial,onSubscriptions,library,onRestored,onBackRequest}:Props) {
  const {tv,wide} = useDesign();
  const {status} = useUpdate();
  const split = tv || wide;
  const [section,setSection] = useState<Section|undefined>(initial);
  const [picker,setPicker] = useState('');
  const [restorePicker,setRestorePicker] = useState('');
  const [menuFocus,setMenuFocus] = useState<Section|undefined>(tv ? initial??'playback' : undefined);
  const menuGuide = useRef<React.ElementRef<typeof TVFocusGuideView>>(null);
  const detailGuide = useRef<React.ElementRef<typeof TVFocusGuideView>>(null);
  const inDetail = useRef(false);
  const [error,setError] = useState('');
  const saving = useRef(false);
  const restoring = useRef(false);
  const settings = bootstrap.settings;
  const selected = section ?? (split ? 'playback' : undefined);

  function select(item?:Section) {
    if (restoring.current) return;
    setSection(item);
    setPicker('');
    setRestorePicker('');
    setError('');
  }
  function closePicker() {
    if (tv) setRestorePicker(picker);
    setPicker('');
  }
  useEffect(()=>{
    if (!onBackRequest) return;
    onBackRequest.current = () => {
      if (restoring.current) return true;
      if (picker) {closePicker();return true;}
      if (tv && inDetail.current) {
        menuGuide.current?.requestTVFocus();
        return true;
      }
      if (!split && section && section!==initial) {select(initial);return true;}
      return false;
    };
    return ()=>{onBackRequest.current=null;};
  },[initial,section,split,tv,picker,onBackRequest]);

  async function save(key:string, value:boolean|number) {
    if (saving.current) return;
    if (settings[key] === value) {closePicker();return;}
    saving.current = true;
    setError('');
    try {
      onSettings(await request('settings.set',{key,value}));
      closePicker();
    } catch (e) { setError(message(e)); }
    finally { saving.current = false; }
  }
  function toggle(key:string, label:string, hint?:string) {
    const enabled = settings[key] === true;
    return <Toggle label={label} hint={hint} enabled={enabled} change={()=>void save(key,!enabled)}/>;
  }
  function options(key:string, title:string, labels:string[], values?:number[]) {
    const index = values ? values.indexOf(currentSpeed) : Number(settings[key]);
    return <>
      <Entry title={title} value={labels[index]} preferred={restorePicker===key}
        onFocus={()=>setRestorePicker('')} onPress={()=>setPicker(picker===key?'':key)}/>
      {picker===key && <View style={s.flow}>{labels.map((label,i)=>
        <Action key={label} plain label={label} selected={index===i} preferred={tv && index===i}
          onPress={()=>void save(key,values?.[i]??i)}/>
      )}</View>}
    </>;
  }
  const currentSpeed = Number(Number(settings.speed).toFixed(2)) || 1;
  const choices = speeds.includes(currentSpeed) ? speeds : [...speeds,currentSpeed].sort((a,b)=>a-b);
  function entry(item:Section, icon?:SymbolName, value?:string) {
    return <Entry title={sections[item]} icon={icon} value={value} active={item===selected}
      highlight={item==='update'&&!!status}
      preferred={menuFocus===item}
      onFocus={tv ? ()=>{
        inDetail.current=false;
        setMenuFocus(undefined);
        select(item);
      } : undefined}
      onPress={()=>{
        if (item==='subscriptions') return onSubscriptions?.();
        if (tv && item==='about' && !bootstrap.updateEnabled) return select(item);
        if (!tv) return select(item);
        if (item!==selected) select(item);
        requestAnimationFrame(()=>detailGuide.current?.requestTVFocus());
      }}/>;
  }
  const menu = <ScrollView style={tv?s.grow:split?{width:'28%',flexGrow:0}:s.grow} contentContainerStyle={tv?{paddingBottom:10}:local.content}>
    {tv ? <View style={{paddingBottom:8}}><Title>设置</Title></View> : <Note>观看</Note>}
    {entry('playback','play')}
    {!tv && entry('danmaku','captions')}
    {!tv && <View style={local.group}><Note>应用</Note></View>}
    {!tv && entry('general','tune',split?undefined:'主题与隐私')}
    {bootstrap.authorizationEnabled && entry('drive','cloud')}
    {tv && onSubscriptions && entry('subscriptions')}
    {tv && library && entry('library')}
    {tv && entry('general','tune')}
    {entry('storage','folder')}
    {entry('backup','layers')}
    {!tv && <View style={local.group}><Note>其他</Note></View>}
    {bootstrap.updateEnabled && entry('update','refresh',status||bootstrap.version)}
    {entry('about','info')}
  </ScrollView>;

  const detail = selected && <ScrollView key={selected} style={s.grow} contentContainerStyle={local.content} keyboardShouldPersistTaps="handled">
    <View style={local.title}><Title small={!tv}>{selected==='playback'&&tv?'播放偏好':sections[selected]}</Title></View>
    <Fade>
      {!!error && <Note error>{error}</Note>}
      {selected==='subscriptions' && onSubscriptions && <View style={s.stack}>
        <Note>{bootstrap.configured?'当前订阅':'暂未添加订阅'}</Note>
        {bootstrap.configured && <Title small>{bootstrap.config.name}</Title>}
        <Entry title={bootstrap.configured?'管理订阅':'添加订阅'} onPress={onSubscriptions}/>
      </View>}
      {selected==='library' && library}
      {selected==='playback' && <>
        {toggle('autoNext','自动连播')}
        {options('speed',tv?'默认倍速':'播放倍速',choices.map(value=>(value===1?'1.0':value)+'×'),choices)}
        {options('scale','画面比例',ratios)}
        {!tv && options('background','后台播放',['关闭','仅音频','画中画'])}
      </>}
      {(selected==='danmaku'||(tv&&selected==='playback')) && <>
        {toggle('danmakuLoad','加载弹幕')}
        {settings.danmakuLoad===true && <>
          {toggle('danmakuAuto','自动加载弹幕')}
          {toggle('danmakuShow','显示弹幕')}
        </>}
      </>}
      {selected==='general' && <>
        <ThemePicker/>
        {toggle('incognito','无痕观看','开启后不保存新的观看和搜索记录')}
        {toggle('adblock','广告过滤')}
      </>}
      {selected==='drive' && bootstrap.authorizationEnabled && <View style={s.stack}><Authorization/></View>}
      {selected==='storage' && <View style={s.stack}><Storage/></View>}
      {selected==='backup' && <Backups onRestored={onRestored} restoring={restoring}/>}
      {selected==='update' && bootstrap.updateEnabled && <View style={s.stack}>
        <Note>当前版本 {bootstrap.version}</Note>
        <UpdateCheck/>
        {toggle('autoUpdate','自动检查更新','启动应用时检查新版本')}
      </View>}
      {selected==='about' && <View style={s.stack}>
        <View style={s.row}>
          <Mark size={48}/>
          <View style={s.grow}><Title small>MQTV</Title><Note>版本 {bootstrap.version}</Note></View>
        </View>
        {bootstrap.updateEnabled && <UpdateCheck/>}
        <Title small>开源许可</Title>
        <Note>GNU General Public License v3.0</Note>
      </View>}
    </Fade>
  </ScrollView>;
  return <View style={[s.grow,{flexDirection:'row',gap:tv?'7%':28,paddingTop:tv?22:12}]}>
    {tv ? <>
      <TVFocusGuideView ref={menuGuide} autoFocus trapFocusRight={selected==='about'&&!bootstrap.updateEnabled} style={{width:'28%'}}>{menu}</TVFocusGuideView>
      <TVFocusGuideView ref={detailGuide} key={selected} autoFocus style={s.grow}
        onFocus={()=>{inDetail.current=true;}} onBlur={()=>{inDetail.current=false;}}>
        {detail}
      </TVFocusGuideView>
    </> : <>{(split||!selected)&&menu}{detail}</>}
  </View>;
}

function Toggle({label,hint,enabled,change}:{label:string;hint?:string;enabled:boolean;change:()=>void}) {
  const {c,tv} = useDesign();
  return <Action plain label={label+(enabled?'，已开启':'，已关闭')} onPress={change}>
    <View style={[s.row,local.row,{borderColor:c.line},tv && {paddingHorizontal:10}]}>
      <View style={s.grow}>
        <Text style={{color:c.ink,fontSize:tv?18:16}}>{label}</Text>
        {hint && <Text style={[s.caption,{color:c.faint}]}>{hint}</Text>}
      </View>
      <View style={[local.track,{backgroundColor:enabled?c.accent:c.track,alignItems:enabled?'flex-end':'flex-start'}]}>
        <View style={[local.thumb,{backgroundColor:enabled?c.onAccent:c.ink}]}/>
      </View>
    </View>
  </Action>;
}

function UpdateCheck() {
  const {c}=useDesign();
  const {state,verifying,percent}=useUpdate();
  const [busy,setBusy] = useState(false);
  const [error,setError] = useState('');
  const checking=busy||state?.checking;
  let title='检查更新';
  if (checking) title='正在检查…';
  else if (state?.ready) title='安装更新';
  else if (verifying) title='正在校验安装包…';
  else if (state?.downloading) title='查看下载进度';
  else if (state?.version) title='查看新版本';
  async function check() {
    if (checking||verifying) return;
    setBusy(true); setError('');
    try { await request('update.check'); }
    catch (e) { setError(message(e)); }
    finally { setBusy(false); }
  }
  return <>
    <Entry title={title} value={state?.version} highlight={!!state?.version} icon="refresh"
      onPress={()=>void check()} disabled={checking||verifying}/>
    {state?.downloading && !verifying && <View style={s.row}>
      {percent ? <>
        <View accessibilityRole="progressbar" accessibilityLabel="更新下载进度"
          accessibilityValue={{min:0,max:100,now:state.progress}}
          style={[s.grow,{height:5,borderRadius:3,backgroundColor:c.line,overflow:'hidden'}]}>
          <View style={{height:'100%',width:`${state.progress}%`,backgroundColor:c.accent}}/>
        </View>
        <Text style={{color:c.accent,fontVariant:['tabular-nums']}}>{percent}</Text>
      </> : <><ActivityIndicator color={c.accent}/><Note>正在下载更新…</Note></>}
    </View>}
    {!!error && <Note error>{error}</Note>}
  </>;
}

function bytes(value:number) {
  const units = ['B','KB','MB','GB','TB'];
  let index = 0;
  while (value>=1024 && index<units.length-1) {value/=1024; index++;}
  return value.toFixed(index && value<100 ? 1 : 0)+' '+units[index];
}

function Backups({onRestored,restoring}:{onRestored:()=>void;restoring:React.MutableRefObject<boolean>}) {
  const [items,setItems] = useState<Backup[]>();
  const [busy,setBusy] = useState('');
  const [error,setError] = useState('');
  const [notice,setNotice] = useState('');
  const pending = useRef(false);

  async function run(action:'list'|'create'|'restore', file?:Backup) {
    if (pending.current) return;
    pending.current = true;
    restoring.current = action==='restore';
    setBusy(action==='list'?'正在读取备份…':action==='create'?'正在备份…':'正在恢复…');
    setError('');
    setNotice('');
    try {
      if (action==='restore' && file) {
        const result = await request('backup.restore',{id:file.id,confirmed:true});
        if (!result.restored) throw new Error('恢复失败，请刷新列表后重试');
        onRestored();
      } else {
        const result = action==='create' ? await request('backup.create',{confirmed:true}) : await request('backup.list');
        setItems(result.items);
        if (action==='create') setNotice('备份已保存');
      }
    } catch (e) {
      setError(message(e));
    } finally {
      restoring.current=false;
      pending.current=false;
      setBusy('');
    }
  }
  function confirm(file?:Backup) {
    Alert.alert(file?'恢复“'+file.name+'”？':'创建本地备份？',
      file?'将替换现有订阅、直播、收藏和观看记录。恢复的订阅默认启用外部插件。':
        '备份含完整订阅地址，可能包含访问凭据，请妥善保管。同日备份将被覆盖，最多保留 7 份。',[
      {text:'取消',style:'cancel'},
      {text:file?'确认恢复':'确认备份',style:file?'destructive':'default',onPress:()=>void run(file?'restore':'create',file)},
    ],{cancelable:true});
  }
  return <View style={s.stack}>
    <View style={s.flow}>
      <Action label="创建备份" primary disabled={!!busy} onPress={()=>confirm()}/>
      <Action label={items?'刷新列表':'查看本地备份'} plain disabled={!!busy} onPress={()=>void run('list')}/>
    </View>
    {!!(busy||error||notice) && <View accessibilityLiveRegion="polite"><Note error={!!error}>{busy||error||notice}</Note></View>}
    {!busy && !error && !items?.length && <Note>{items?'暂无本地备份':'读取和保存备份需要访问本机文件。'}</Note>}
    <View>{items?.map(file=>
      <Entry key={file.id} title={file.name} label={'恢复 '+file.name} disabled={!!busy} value={bytes(file.size)+' · 恢复'} onPress={()=>confirm(file)}/>
    )}</View>
  </View>;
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
      <View style={[local.panel,{borderColor:c.line}]}>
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
  const {c,tv} = useDesign();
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
    <View style={[local.panel,{borderColor:c.line}]}>
      <Title small>{drives[provider]}</Title>
      {account ? <Note>{account.cached ? [account.name,account.local?'个人账号已登录':'已授权'].filter(Boolean).join(' · ') : '未授权'}</Note>
        : !error && <ActivityIndicator color={c.accent}/>}
      {account && <Action label={(tv?'扫码':'')+(account.cached?'更换账号':'登录')} primary disabled={busy}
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
      if (verified) {setRevision(value=>value+1); setNotice('登录成功');}
    }}/>}
  </>;
}

function Login({provider,close}:{provider:Provider;close:(verified:boolean)=>void}) {
  const {c,tv,width,height} = useDesign();
  const app = provider==='uc'?'UC 浏览器':'夸克';
  const [attempt,setAttempt] = useState(0);
  const [session,setSession] = useState<{id:string;qr:string;openAvailable:boolean}>();
  const [opening,setOpening] = useState(false);
  const [openFailed,setOpenFailed] = useState(false);
  const [error,setError] = useState('');
  const size = Math.min(280,width-88,Math.max(128,height-250));
  async function openApp() {
    if (!session?.openAvailable || opening) return;
    setOpening(true);
    try {
      const {handled} = await request('authorization.qr.open',{provider,id:session.id});
      setOpenFailed(!handled);
    } catch {
      setOpenFailed(true);
    } finally {
      setOpening(false);
    }
  }
  useEffect(()=>{
    let current = true;
    let timer:ReturnType<typeof setTimeout>|undefined;
    let id = '';
    const cancel = ()=>void request('authorization.qr.cancel',{provider,id}).catch(()=>{});
    async function poll() {
      timer=undefined;
      if (!current || !id) return;
      try {
        const result = await request('authorization.qr.poll',{provider,id});
        if (!current) return;
        if (result.state==='verified') {id=''; close(true);}
        else if (result.state==='expired') {id=''; setError('二维码已过期');}
        else timer = setTimeout(poll,3000);
      } catch (e) { if (current) setError(message(e)); }
    }
    // Coming back from the provider should verify the existing session, never create a second one.
    const resume = AppState.addEventListener('change',state=>{
      if (state!=='active' || timer===undefined) return;
      clearTimeout(timer);
      void poll();
    });
    setSession(undefined); setError(''); setOpenFailed(false);
    request('authorization.qr.create',{provider}).then(session=>{
      id=session.id;
      if (!current) {cancel(); return;}
      setSession(session);
      timer = setTimeout(poll,3000);
    }).catch(e=>{if (current) setError(message(e));});
    return ()=>{
      current=false;
      resume.remove();
      if (timer!==undefined) clearTimeout(timer);
      if (id) cancel();
    };
  },[provider,attempt]);

  return <Modal transparent visible onRequestClose={()=>close(false)}>
    <View style={[s.grow,s.center,local.scrim,{backgroundColor:c.overlay}]}>
      <ScrollView style={[local.dialog,{backgroundColor:c.paper}]} contentContainerStyle={[s.center,s.stack,{padding:20}]}>
        <Title small>{drives[provider]}登录</Title>
        {error ? <Note error>{error}</Note> : session
          ? <>
            {!tv && session.openAvailable && <Action primary label={opening?'正在打开…':'打开'+app+'授权'} disabled={opening} onPress={()=>void openApp()}/>}
            {openFailed && <Note error>无法打开{app}，请改用扫码登录。</Note>}
            <Image accessibilityLabel={drives[provider]+'登录二维码'} source={{uri:session.qr}} onError={()=>setError("二维码加载失败")} style={{width:size,height:size}}/>
            <Note>请用{app}扫码确认。{!tv && '如支持相册识别，可截图后在“扫一扫”中选取。请勿分享，用后删除截图。'}</Note>
          </>
          : <ActivityIndicator color={c.accent}/>}
        <View style={s.flow}>
          <Action preferred={tv} label="取消" onPress={()=>close(false)}/>
          {!!error && <Action primary label="重新生成" onPress={()=>setAttempt(value=>value+1)}/>}
        </View>
      </ScrollView>
    </View>
  </Modal>;
}

const local = StyleSheet.create({
  content:{flexGrow:1,paddingBottom:44},
  group:{marginTop:26},
  title:{paddingBottom:18},
  menuRow:{minHeight:42,paddingVertical:6},
  row:{width:'100%',minHeight:56,paddingVertical:10,borderBottomWidth:1},
  panel:{gap:12,paddingVertical:16,borderBottomWidth:1},
  track:{width:40,height:24,padding:3,borderRadius:12},
  thumb:{width:18,height:18,borderRadius:9},
  scrim:{padding:18},
  dialog:{width:'100%',maxWidth:420,maxHeight:'100%',flexGrow:0},
});
