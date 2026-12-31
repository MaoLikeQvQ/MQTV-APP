import React, {useEffect, useRef, useState} from 'react';
import {ActivityIndicator, Keyboard, Platform, ScrollView, StatusBar, View, useWindowDimensions, Text} from 'react-native';
import {cancelPlayback, connect, request} from './client';
import type {Bootstrap, Config, Item, Search, Settings, Video} from './client';
import {Action, Fade, FocusPage, Icon, Layout, Note, styles as s, Theme, Title, useDesign} from './ui';
import type {SymbolName, ThemeProps} from './ui';
import {Home, Library, errorText} from './Browse';
import type {Page, Navigate} from './Browse';
import {phoneHomeRowHeight, usePageInset} from './BrowseCards';
import {Watch, SearchPage} from './Watch';
import {Subscriptions} from './Subscriptions';
import {Preferences} from './Preferences';
import {UpdateBadge, useUpdate, UpdateProvider} from './UpdateStatus';
import {Live} from './Live';
import {Files} from './Files';

const titles:Record<Page,string>={
  home:'首页',recent:'最近',favorites:'收藏',my:'我的',subscriptions:'订阅管理',
  preferences:'设置',search:'搜索',live:'直播',
};
const tabs:Page[]=['home','recent','favorites','my'];
const icons:Partial<Record<Page,[SymbolName,SymbolName]>>={
  home:['home','homeFilled'], recent:['history','historyFilled'], favorites:['favorite','favoriteFilled'],
  my:['person','personFilled'], live:['live','live'], search:['search','search'],
};
type SettingsSection='drive'|'about'|'subscriptions'|'library';
type BackRequest=React.MutableRefObject<(()=>boolean)|null>;

function Brand(){
  const {tv,rail,c}=useDesign();
  return <Text accessibilityLabel="MQTV" style={{color:c.ink,fontWeight:'900',fontStyle:'italic',
    letterSpacing:-1.1,fontSize:tv?29:rail?25:23}}>MQTV</Text>;
}

function useMenuRow() {
  const {c,tv}=useDesign();
  return function row(label:string,icon:SymbolName,press:()=>void,description?:string,highlight=false) {
    return <Action plain label={description?label+'，'+description:label} onPress={press}>
      <View style={[s.row,{width:'100%',minHeight:60,gap:13,borderBottomWidth:1,borderColor:c.line}]}>
        <Icon name={icon} color={c.accent} size={20}/>
        <Text style={[s.grow,{color:c.ink,fontSize:tv?18:16}]}>{label}</Text>
        {!!description&&<Text style={{color:highlight?c.accent:c.faint,fontSize:13}}>{description}</Text>}
        <Icon name="chevron" color={c.faint} size={16}/>
      </View>
    </Action>;
  };
}

function PlaybackFiles({app,go,files}:{app:Bootstrap;go:Navigate;files:(offline:boolean)=>void}) {
  const {rail}=useDesign();
  const row=useMenuRow();
  const [error,setError]=useState('');
  const [features,setFeatures]=useState<Awaited<ReturnType<typeof request<'library.status'>>>>();
  const [downloads,setDownloads]=useState(0);
  useEffect(()=>{
    let active=true;
    request('library.status').then(async f=>{
      if(!active)return;
      setFeatures(f);
      if(f.offlineDownloads&&app.configured){
        const tasks=await request('offline.list',{cid:app.config.id});
        if(active)setDownloads(tasks.items.filter(t=>t.canCancel).length);
      }
    }).catch(e=>{if(active)setError(errorText(e));});
    return ()=>{active=false;};
  },[app.config.id,app.configured]);
  return <>
    {!rail&&row('电视直播','live',()=>go('live'))}
    {row('本地播放','folder',()=>files(false))}
    {features?.offlineDownloads&&row('离线任务','download',()=>files(true),downloads?downloads+' 项下载中':'')}
    {features?.systemDownloads&&row('系统下载文件','folder',()=>request('platform.open',{target:'downloads'}).catch(e=>setError(errorText(e))))}
    {features?.cast.receiver&&row('投屏接收','cast',()=>request('platform.open',{target:'receiver'})
      .catch(e=>setError(errorText(e))),features.cast.receiverName)}
    {!!error&&<Note error>{error}</Note>}
  </>;
}

function My({app,go,settings,library}:{app:Bootstrap;go:Navigate;settings:(key?:SettingsSection)=>void;library:React.ReactNode}) {
  const {c,wide,rail}=useDesign();
  const {status,percent}=useUpdate();
  const pad=usePageInset();
  const row=useMenuRow();
  return <ScrollView contentContainerStyle={[s.page,{paddingHorizontal:pad,paddingTop:rail?26:18,gap:30}]}>
    <Text style={{color:c.ink,fontWeight:'700',fontSize:30}}>我的</Text>
    <Action label="订阅管理" plain onPress={()=>go('subscriptions')}>
      <View style={{width:'100%',gap:9,borderBottomColor:c.line,borderBottomWidth:1,paddingBottom:18}}>
        <Note>当前订阅</Note>
        <Title>{app.config.name||'暂未添加订阅'}</Title>
        <View style={s.row}>
          <Text style={[s.grow,{color:c.accent,fontSize:15}]}>订阅管理</Text>
          <Icon name="chevron" size={20} color={c.accent}/>
        </View>
      </View>
    </Action>
    <View style={{flexDirection:wide?'row':'column',gap:wide?36:24}}>
      <View style={wide?s.grow:null}>
        <Note>播放与文件</Note>
        {library}
      </View>
      <View style={wide?s.grow:null}>
        <Note>服务与偏好</Note>
        {app.authorizationEnabled&&row('网盘授权','cloud',()=>settings('drive'))}
        {row('设置','settings',()=>settings(),percent?'更新下载中 '+percent:status,true)}
        {row('关于应用','info',()=>settings('about'))}
      </View>
    </View>
  </ScrollView>;
}

function Navigation({route,go,search,category}:{route:Page;go:Navigate;search:boolean;category:()=>void}) {
  const {rail,c,tv,width}=useDesign();
  const {status}=useUpdate();
  const updateLabel=status?'，应用更新，'+status:'';
  const inset=usePageInset();
  const find=search?<Action plain label="搜索" onPress={()=>go('search')}><Icon name="search" size={tv?26:22}/></Action>:null;
  if(tv){
    const small=width<900;
    const link=(key:Page|'category')=>
      <Action key={key} plain label={key==='category'?'分类':titles[key]+(key==='preferences'?updateLabel:'')} selected={key===route}
        onPress={key==='category'?category:()=>go(key)}>
        <View style={{flexDirection:'row',alignItems:'center',paddingHorizontal:small?2:6,gap:4}}>
          <Text style={{fontSize:small?16:19,color:route===key?c.accent:c.ink}}>
            {key==='category'?'分类':titles[key]}
          </Text>
          {key==='preferences'&&<UpdateBadge/>}
        </View>
      </Action>;
    return <View style={[s.row,{height:66,paddingHorizontal:inset,gap:small?8:16}]}>
      <Brand/>
      <ScrollView horizontal style={s.grow} showsHorizontalScrollIndicator={false}
        contentContainerStyle={{alignItems:'center',gap:small?3:7}}>
        {link('home')}{search&&link('category')}{link('live')}{link('recent')}{link('favorites')}{link('preferences')}
      </ScrollView>
      {find}
    </View>;
  }
  const items:Page[]=rail?['home',...(search?['search' as const]:[]),'recent','favorites','live','my']:tabs;
  const buttons=items.map(key=>{
    const selected=key===route;
    const color=selected?c.accent:c.faint;
    return <Action key={key} plain label={titles[key]+(key==='my'?updateLabel:'')} selected={selected} onPress={()=>go(key)} style={rail?undefined:s.grow}>
      <View style={[rail?s.row:s.center,{width:'100%',gap:rail?10:3,height:rail?54:53,paddingLeft:rail?14:0}]}>
        <View>
          <Icon name={icons[key]![selected?1:0]} color={color} size={rail?20:22}/>
          {key==='my'&&<UpdateBadge/>}
        </View>
        <Text style={{fontWeight:selected?'700':'500',fontSize:rail?16:11,color}}>{titles[key]}</Text>
      </View>
    </Action>;
  });
  if(!rail)return <View style={[s.row,{paddingVertical:4,borderTopWidth:1,borderColor:c.line}]}>{buttons}</View>;
  return <ScrollView style={{flexGrow:0,width:width>=900?146:116,borderRightWidth:1,borderColor:c.line}}
    showsVerticalScrollIndicator={false} contentContainerStyle={{paddingVertical:24,paddingHorizontal:8,gap:9}}>
    <View style={{marginLeft:14,marginBottom:24}}><Brand/></View>
    {buttons}
  </ScrollView>;
}

function Header({title,back}:{title:string;back:()=>void}){
  const {c}=useDesign();
  return <View style={[s.row,{height:58}]}>
    <Action plain label="返回" onPress={back}><Icon name="back" size={23}/></Action>
    <Text style={[s.grow,{textAlign:'center',color:c.ink,fontSize:18,fontWeight:'600'}]}>{title}</Text>
    <View style={{width:48}}/>
  </View>;
}

function Content({app,setApp,route,go,back,current,setCurrent,reload,refresh,external,search,childBack,initial,settings,onRestored}:{
  app:Bootstrap; setApp:React.Dispatch<React.SetStateAction<Bootstrap|undefined>>; route:Page;
  go:Navigate;back:()=>void;current?:Video;setCurrent:(value:Video)=>void;reload:number;refresh:()=>void;external:string;search:Search|null;
  childBack:BackRequest;initial?:SettingsSection;settings:(key?:SettingsSection)=>void;onRestored:()=>void;
}) {
  const {rail,c,tv}=useDesign();
  const inset=usePageInset();
  const home=route==='home'&&!current;
  const [scrollTop,setScrollTop]=useState(0);
  const [categoryRequest,showCategories]=useState(0);
  const [filePage,setFilePage]=useState<'offline'|'local'>();
  const searchEnabled=app.configured&&app.config.sites.length>0;
  const nav=<Navigation route={route} search={searchEnabled}
    category={()=>{if(!home)go('home');showCategories(n=>n+1);}}
    go={next=>next==='home'&&home?setScrollTop(n=>n+1):go(next)}/>;
  const changed=(config:Config,channels:Item[],openHome:boolean)=>{
    setApp(prev=>prev&&({...prev,config,configured:config.configured,channels,ready:true,error:''}));
    if(openHome)go('home');
  };
  const update=(settings:Settings)=>setApp(prev=>prev&&({...prev,settings}));
  const open=(video:Video)=>{cancelPlayback();setCurrent(video);};
  const watch={onBack:back,onDownloads:()=>{cancelPlayback();setFilePage('offline');},onSettings:update,settings:app.settings,onSaved:refresh,reload};
  const library=<PlaybackFiles app={app} go={go} files={offline=>setFilePage(offline?'offline':'local')}/>;
  function page(){
    switch(route){
      case 'recent':
      case 'favorites':return <Library key={route} kind={route} open={open} reload={reload} go={go} onBackRequest={childBack}/>;
      case 'my':return <My app={app} go={go} settings={settings} library={library}/>;
      case 'subscriptions':return <Subscriptions config={app.config} onChange={changed} onBackRequest={childBack}/>;
      case 'live':return <Live onBackRequest={childBack}/>;
      case 'preferences':return <Preferences key={initial||'menu'} initial={initial} bootstrap={app} onSettings={update}
        onBackRequest={childBack} onRestored={onRestored} library={library} onSubscriptions={()=>go('subscriptions')}/>;
      case 'search':return <SearchPage external={external} open={open} results={search} onBackRequest={childBack} onBack={back} reload={reload}/>;
    }
  }
  const source=[app.config.id,app.config.revision,app.config.currentHomeKey].join('-');
  const phone=!tv&&!rail;
  const standard=route==='subscriptions'||route==='preferences'||route==='live';
  const topNav=tv&&!current&&route!=='search'&&route!=='subscriptions';
  const title=initial==='drive'?'网盘授权':initial==='about'?'关于应用':titles[route];
  return <View style={[s.grow,{flexDirection:rail?'row':'column',backgroundColor:c.paper}]}>
    {rail&&!current&&route!=='subscriptions'&&route!=='preferences'&&nav}
    <View style={s.grow}>
      {topNav&&!home&&nav}
      <FocusPage visible={home} key={source}>
        <Home app={app} go={go} open={open} reload={reload} scrollTop={scrollTop} visible={home} categoryRequest={categoryRequest}/>
      </FocusPage>
      {home&&!rail&&<View pointerEvents="box-none" style={{position:'absolute',left:0,right:0,top:0}}>
        {tv?nav:<View pointerEvents="box-none" style={[s.row,{height:phoneHomeRowHeight,paddingLeft:inset,paddingRight:5,justifyContent:'space-between'}]}>
          <Brand/>{searchEnabled&&<Action plain minHeight={phoneHomeRowHeight} label="搜索" onPress={()=>go('search')}><Icon name="search"/></Action>}
        </View>}
      </View>}
      {route!=='home'&&<FocusPage visible={!current} key={route}>
        <Fade style={[s.grow,{paddingHorizontal:standard?inset:0}]}>
          {standard&&!(tv&&route==='preferences')&&<Header title={title} back={back}/>}
          {page()}
        </Fade>
      </FocusPage>}
      {current&&<Fade style={s.grow}><Watch video={current} {...watch}/></Fade>}
    </View>
    {phone&&!current&&tabs.includes(route)&&nav}
    {filePage&&<Files kind={filePage} app={app} close={()=>setFilePage(undefined)} reload={reload}/>}
  </View>;
}

export default function App({themeId,palettes}:ThemeProps) {
  const window=useWindowDimensions();
  const [size,setSize]=useState({width:window.width,height:window.height});
  const [appearance,changeTheme]=useState(themeId);
  const [saving,setSaving]=useState(false);
  const [app,setApp]=useState<Bootstrap>();
  const [error,setError]=useState('');
  const [route,setRoute]=useState<Page>('home');
  const [initial,setInitial]=useState<SettingsSection>();
  const [current,setCurrent]=useState<Video>();
  const [search,setSearch]=useState<Search|null>(null);
  const [external,setExternal]=useState('');
  const [reload,setReload]=useState(0);
  const [attempt,retry]=useState(0);
  const refresh=()=>setReload(n=>n+1);
  const childBack=useRef<(()=>boolean)|null>(null);
  const parent=useRef<Page>('home');
  const go:Navigate=(next)=>{
    cancelPlayback();
    Keyboard.dismiss();
    if(next!==route&&['preferences','live','subscriptions','search'].includes(next))
      parent.current=route==='my'?'my':route==='preferences'&&(next==='subscriptions'||next==='live')?'preferences':'home';
    if(next!=='search'){setSearch(null);setExternal('');}
    setInitial(undefined);setCurrent(undefined);setError('');setRoute(next);
  };
  function back() {
    cancelPlayback();
    if(current){setCurrent(undefined);return;}
    if(route==='home'){void request('app.exit').catch(e=>setError(errorText(e)));return;}
    if(childBack.current?.())return;
    if(tv && parent.current==='preferences' && (route==='live'||route==='subscriptions')){
      go('preferences');
      parent.current='home';
      setInitial(route==='live'?'library':'subscriptions');
      return;
    }
    go(tabs.includes(route)?'home':parent.current);
  }
  const latest=useRef({back,go});
  latest.current={back,go};
  useEffect(()=>{
    let active=true;
    const close=connect(({type,payload})=>{
      if(type==='back'||type==='playback.exit')latest.current.back();
      if(type==='search.changed')setSearch(payload as Search);
      if(type==='app.resume'||type==='history.changed')refresh();
      if(type==='app.resume')request('settings.get').then(settings=>{
        if(active)setApp(prev=>prev&&({...prev,settings}));
      }).catch(e=>{if(active)setError(errorText(e));});
      if(type==='app.error')setError((payload as {message:string}).message);
      if(type==='navigation.search'){setExternal((payload as {keyword:string}).keyword);latest.current.go('search');}
      if(type==='navigation.route'){
        const next=(payload as {route:Page}).route;
        if(Object.hasOwn(titles,next))latest.current.go(next);
      }
      if(type==='navigation.live')latest.current.go('live');
      if(type==='environment.changed')setApp(prev=>prev&&({...prev,environment:payload as Bootstrap['environment']}));
    });
    setError('');
    request('bootstrap').then(data=>{if(active)setApp(data);}).catch(e=>{if(active)setError(errorText(e));});
    return ()=>{active=false;close();};
  },[attempt]);
  const select=(id:string)=>{
    if(saving||!Object.hasOwn(palettes,id))return;
    setSaving(true);
    request('theme.set',{id}).then(result=>changeTheme(result.id)).catch(e=>setError(errorText(e))).finally(()=>setSaving(false));
  };
  const {width,height}=size;
  const tv=Platform.isTV||app?.environment.deviceProfile==='tv';
  const rail=!tv&&width>=600&&height>=480;
  const c=palettes[appearance];
  return <Theme.Provider value={{themeId:appearance,palettes,select,saving}}>
    <Layout.Provider value={{width,height,tv,wide:width>=840&&height>=480&&window.fontScale<=1.5,rail,reduce:app?.environment.reducedMotion??false}}>
      <View style={[s.grow,{backgroundColor:c.paper}]} onLayout={e=>{
        const {width:w,height:h}=e.nativeEvent.layout;
        if(w>0&&h>0&&!Keyboard.isVisible())setSize(prev=>prev.width===w&&prev.height===h?prev:{width:w,height:h});
      }}>
        <StatusBar hidden={tv} barStyle="light-content" backgroundColor={c.paper}/>
        {!!error&&<View style={[s.row,{padding:15}]}><View style={s.grow}><Note error>{error}</Note></View>
          <Action label={app?'关闭':'重试'} onPress={()=>app?setError(''):retry(n=>n+1)}/></View>}
        <UpdateProvider enabled={!!app?.updateEnabled}>
          {app?<Content {...{app,setApp,route,go,back,current,setCurrent,reload,refresh,external,search,childBack,initial}}
            settings={key=>{go('preferences');setInitial(key);}}
            onRestored={()=>{go('home');setApp(undefined);retry(n=>n+1);}}/>:
            !error&&<View style={[s.grow,s.center]}><Brand/><ActivityIndicator style={{marginTop:20}} color={c.accent}/></View>}
        </UpdateProvider>
      </View>
    </Layout.Provider>
  </Theme.Provider>;
}
