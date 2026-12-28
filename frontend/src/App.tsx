import React, {useEffect, useRef, useState} from 'react';
import {ActivityIndicator, Keyboard, Platform, ScrollView, StatusBar, Text, View, useWindowDimensions} from 'react-native';
import {connect, request} from './client';
import type {Bootstrap, Config, Item, Search, Video} from './client';
import {Action, Fade, FocusPage, Icon, Layout, Mark, Note, styles as s, Title, useDesign} from './ui';
import type {SymbolName} from './ui';
import {Home, Library, errorText} from './Browse';
import type {Page, Navigate} from './Browse';
import {Watch, SearchPage} from './Watch';
import {Subscriptions} from './Subscriptions';
import {Preferences} from './Preferences';
import {Live} from './Live';

const titles:Record<Page,string>={
  home:'晴雨影视',recent:'最近观看',favorites:'我的收藏',my:'我的',subscriptions:'订阅管理',
  preferences:'设置',search:'搜索',live:'直播',
};
const nav = [
  {id:'home', label:'首页', icon:'home', active:'homeFilled'},
  {id:'recent', label:'最近', icon:'history', active:'historyFilled'},
  {id:'favorites', label:'收藏', icon:'favorite', active:'favoriteFilled'},
  {id:'my', label:'我的', icon:'person', active:'personFilled'},
] as const;

function My({app,go}:{app:Bootstrap;go:Navigate}) {
  const {c,wide,tv}=useDesign();
  const [error,setError]=useState('');
  const [features,setFeatures]=useState<Awaited<ReturnType<typeof request<'library.status'>>>>();
  useEffect(()=>{
    let active=true;
    request('library.status').then(f=>{if(active)setFeatures(f);}).catch(e=>{if(active)setError(errorText(e));});
    return ()=>{active=false;};
  },[]);
  const system=(target:string)=>request('platform.open',{target}).catch(e=>setError(errorText(e)));
  function row(label:string,icon:SymbolName,press:()=>void,description?:string) {
    return <Action label={label} onPress={press}>
      <View style={[s.row,{width:'100%',minHeight:60,gap:14,paddingHorizontal:8,borderBottomWidth:1,borderColor:c.line}]}>
        <Icon name={icon} color={c.accent} size={24}/>
        <View style={[s.grow,{paddingVertical:12,gap:4}]}>
          <Text style={[s.label,{color:c.ink,fontSize:tv?18:16}]}>{label}</Text>
          {description&&<Text style={{color:c.faint,fontSize:14}} numberOfLines={1}>{description}</Text>}
        </View>
        <Icon name="chevron" color={c.faint} size={19}/>
      </View>
    </Action>;
  }
  return <ScrollView contentContainerStyle={[s.page,{maxWidth:900,width:'100%',alignSelf:'center',paddingTop:12}]}>
    <View style={[s.row,{padding:18,gap:16,backgroundColor:c.soft,borderRadius:16}]}>
      <Mark size={54}/>
      <View style={s.grow}>
        <Title small>晴雨影视</Title>
        <Note>{app.configured?app.config.sites.length+' 个站点':'添加订阅后即可浏览影片'}</Note>
      </View>
      <Text style={{color:c.faint}}>v{app.version}</Text>
    </View>
    <View style={{flexDirection:wide?'row':'column',gap:wide?36:16}}>
      <View style={wide?s.grow:null}>
        {row('订阅管理','network',()=>go('subscriptions'),app.config.name||'添加点播订阅')}
        {row('直播','live',()=>go('live'))}
        {row('本地播放','folder',()=>system('files'))}
      </View>
      <View style={wide?s.grow:null}>
        {features?.systemDownloads&&row('系统下载文件','download',()=>system('downloads'))}
        {row('设置','settings',()=>go('preferences'),'观看偏好、网盘授权与备份')}
        {features?.cast.receiver&&<Note>投屏接收 · {features.cast.receiverName}</Note>}
      </View>
    </View>
    {!!error&&<Note error>{error}</Note>}
  </ScrollView>;
}

function Navigation({route,go,search}:{route:Page;go:Navigate;search:boolean}) {
  const {rail,c,tv,height}=useDesign();
  const compact=tv&&height<500;
  const items: {id:Page;label:string;icon:SymbolName;active:SymbolName}[]=[...nav];
  if(tv&&search)items.splice(1,0,{id:'search',label:'搜索',icon:'search',active:'search'});
  const buttons=items.map(({id,label,icon,active})=>{
    const selected=id===route;
    const color=selected?c.accent:c.faint;
    return <Action key={id} plain label={label} selected={selected} onPress={()=>go(id)} style={rail?{width:tv?74:68}:s.grow}>
      <View style={[s.center,{gap:compact?1:4,height:compact?48:54}]}>
        <Icon name={selected?active:icon} color={color} size={compact?21:24}/>
        <Text style={{fontWeight:selected?'700':'500',fontSize:tv?14:12,color}}>{label}</Text>
      </View>
    </Action>;
  });
  if(!rail)return <View style={[s.row,{padding:6,borderTopWidth:1,borderColor:c.line,gap:6}]}>{buttons}</View>;
  return <ScrollView style={{flexGrow:0,width:tv?94:84,borderRightWidth:1,borderColor:c.line}}
    showsVerticalScrollIndicator={false} contentContainerStyle={{alignItems:'center',paddingVertical:compact?4:18,gap:compact?4:12}}>
    <View style={{marginBottom:compact?4:14}}><Mark size={compact?32:42}/></View>
    {buttons}
  </ScrollView>;
}

function Content({app,setApp,route,go,back,current,setCurrent,reload,refresh,external,search,searchBack}:{
  app:Bootstrap; setApp:React.Dispatch<React.SetStateAction<Bootstrap|undefined>>; route:Page;
  go:Navigate;back:()=>void;current?:Video;setCurrent:(value:Video)=>void;reload:number;refresh:()=>void;external:string;search:Search|null;
  searchBack: React.MutableRefObject<(()=>boolean)|null>;
}) {
  const {rail,c,tv,wide,width}=useDesign();
  const primary=nav.some(entry=>entry.id===route);
  const home=route==='home'&&!current;
  const [scrollTop,setScrollTop]=useState(0);
  const navigation=(!current && primary) ? <Navigation route={route} search={app.configured}
    go={next=>next==='home'&&home?setScrollTop(n=>n+1):go(next)}/> : null;
  const changed=(config:Config,channels:Item[],openHome:boolean)=>{
    setApp(prev=>prev&&({...prev,config,configured:config.configured,channels,ready:true,error:''}));
    if(openHome)go('home');
  };
  const header=<View style={[s.row,{minHeight:tv?66:60,gap:9,paddingVertical:4}]}>
    {(current||!primary)&&<Action plain label="返回" onPress={back} style={{marginLeft:-10}}><Icon name="back" size={24}/></Action>}
    {home&&!rail&&<Mark size={32}/>}
    <View style={s.grow}><Title>{current?'影片详情':titles[route]}</Title></View>
    {home&&app.configured&&!tv&&<Action plain label="搜索" onPress={()=>go('search')} style={{width:wide?258:96}}>
      <View style={[s.row,{width:'100%',height:38,backgroundColor:c.surface,paddingHorizontal:14,borderRadius:20,gap:7}]}>
        <Icon name="search" color={c.faint} size={20}/>
        <Text style={{color:c.faint,fontSize:14}}>{wide?'搜索电影、剧集、动漫':'搜索'}</Text>
      </View>
    </Action>}
    {home&&wide&&app.configured&&<Action plain label="订阅管理" onPress={()=>go('subscriptions')}>
      <View style={s.row}><Icon name="network" color={c.accent} size={18}/>
        <Text numberOfLines={1} style={{color:c.accent,maxWidth:142,fontSize:15}}>{app.config.name||'切换订阅'}</Text>
      </View>
    </Action>}
  </View>;
  function page(){
    switch (route) {
      case 'recent':
      case 'favorites': return <Library key={route} kind={route} open={setCurrent} reload={reload} go={go}/>;
      case 'my': return <My app={app} go={go}/>;
      case 'subscriptions': return <Subscriptions config={app.config} onChange={changed}/>;
      case 'live': return <Live/>;
      case 'preferences': return <Preferences bootstrap={app} onSettings={settings=>setApp(prev=>prev&&({...prev,settings}))}/>;
      case 'search': return <SearchPage external={external} open={setCurrent} results={search} onBackRequest={searchBack}
        onSaved={refresh} reload={reload}/>;
    }
  }
  const source=[app.config.id,app.config.revision,app.config.currentHomeKey].join('-');
  return <View style={[s.grow,{flexDirection:rail?'row':'column',backgroundColor:c.paper,
    paddingHorizontal:tv?Math.round(width*.025):0,paddingVertical:tv?12:0}]}>
    {rail&&navigation}
    <View style={[s.grow,{paddingHorizontal:width<600?14:24}]}>
      {header}
      <FocusPage visible={home} key={source}>
        <Home app={app} go={go} open={setCurrent} reload={reload} scrollTop={scrollTop} visible={home}/>
      </FocusPage>
      {route!=='home'&&<FocusPage visible={!current} key={route}>
        <Fade style={s.grow}>{page()}</Fade>
      </FocusPage>}
      {current&&<Fade style={s.grow}><Watch video={current} onSaved={refresh} reload={reload}/></Fade>}
    </View>
    {!rail&&navigation}
  </View>;
}
export default function App() {
  const window=useWindowDimensions();
  const [size,setSize]=useState({width:window.width,height:window.height});
  const [app,setApp]=useState<Bootstrap>();
  const [error,setError]=useState('');
  const [route,setRoute]=useState<Page>('home');
  const [current,setCurrent]=useState<Video>();
  const [search,setSearch]=useState<Search|null>(null);
  const [external,setExternal]=useState('');
  const [reload,setReload]=useState(0);
  const [attempt,retry]=useState(0);
  const refresh=()=>setReload(n=>n+1);
  const searchBack=useRef<(()=>boolean)|null>(null);
  const parent=useRef<Page>('home');
  const go:Navigate=(next)=>{
    Keyboard.dismiss();
    if(next!==route && ['preferences','live','subscriptions','search'].includes(next))parent.current=route==='my'?'my':'home';
    if(next!=='search'){setSearch(null);setExternal('');}
    setCurrent(undefined);setError('');setRoute(next);
  };
  function back() {
    if(current){setCurrent(undefined);return;}
    if(route==='home') {void request('app.exit').catch(e=>setError(errorText(e)));return;}
    if(route==='search'&&searchBack.current?.())return;
    go(nav.some(item=>item.id===route)?'home':parent.current);
  }
  const latest=useRef(back);
  latest.current=back;
  useEffect(()=>{
    let active=true;
    const close=connect(({type,payload})=>{
      if(type==='back')latest.current();
      if(type==='search.changed')setSearch(payload as Search);
      if(type==='app.resume'||type==='history.changed')refresh();
      if(type==='app.error')setError((payload as {message:string}).message);
      if(type==='navigation.search'){setExternal((payload as {keyword:string}).keyword);go('search');}
      if(type==='navigation.route'){
        const next=(payload as {route:Page}).route;
        if(Object.hasOwn(titles,next))go(next);
      }
      if(type==='navigation.live')go('live');
      if(type==='environment.changed')setApp(prev=>prev&&({...prev,environment:payload as Bootstrap['environment']}));
    });
    setError('');
    request('bootstrap').then(data=>{if(active)setApp(data);}).catch(e=>{if(active)setError(errorText(e));});
    return ()=>{active=false;close();};
  },[attempt]);
  const {width,height}=size;
  const tv=Platform.isTV||app?.environment.deviceProfile==='tv';
  return <Layout.Provider value={{width,height,tv,wide:width>=840&&height>=480&&window.fontScale<=1.5,rail:tv||width>=600,reduce:app?.environment.reducedMotion??false}}>
    <View style={[s.grow,{backgroundColor:tv?'#121114':'#FCFCFB'}]} onLayout={e=>{
      const {width:w,height:h}=e.nativeEvent.layout;
      if(w>0&&h>0&&!Keyboard.isVisible())setSize({width:w,height:h});
    }}>
      <StatusBar hidden={tv} barStyle={tv?'light-content':'dark-content'}/>
      {!!error&&<View style={[s.row,{padding:15}]}><View style={s.grow}><Note error>{error}</Note></View>
        <Action label={app?'关闭':'重试'} onPress={()=>app?setError(''):retry(n=>n+1)}/></View>}
      {app?<Content {...{app,setApp,route,go,back,current,setCurrent,reload,refresh,external,search,searchBack}}/>:
        !error&&<View style={[s.grow,s.center,s.stack]}><Mark size={64}/><ActivityIndicator color="#80525F"/></View>}
    </View>
  </Layout.Provider>;
}
