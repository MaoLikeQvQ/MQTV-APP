import React, {useEffect, useRef, useState} from 'react';
import {ActivityIndicator, Animated, Keyboard, ScrollView, StyleSheet, TVFocusGuideView, View, Text} from 'react-native';
import {cancelPlayback, identity, listenPlayback, request} from './client';
import type {Video, Detail, Search, OfflineTask, PlaybackRoute, PlaybackState} from './client';
import {Action, Fade, Field, Icon, Note, Poster, Shade, styles as s, Title, useDesign} from './ui';
import {Choice, PlaybackOptions, sameVideo, Sheet, SourcePicker} from './WatchPanels';
import type {WatchOptions} from './WatchPanels';
import {errorText, Grid, useResume} from './Browse';
import {elapsed, Progress} from './BrowseCards';

const pageSize=50;
const keyboard=['ABCDEF','GHIJKL','MNOPQR','STUVWX','YZ0123','456789'];

function category(video:Video) {
  const type=video.typeName?.trim();
  if(!type)return '';
  if(type.includes('动漫')||type.includes('动画'))return '动漫';
  if(type.includes('综艺'))return '综艺';
  if(type.includes('纪录片'))return '纪录片';
  if(type.includes('电影')||type.endsWith('片'))return '电影';
  if(type.includes('剧'))return '剧集';
  return type;
}

function summary(item:Video) {
  return [item.year,item.area,item.typeName,item.remark].filter(Boolean).join(' · ');
}

function playbackChoices(current:Video,choices:Video[],params:object) {
  // The Android bridge accepts at most 65,536 characters, including the request envelope.
  let remaining=65536-256-JSON.stringify(params).length;
  const result:Array<Pick<Video,'siteKey'|'vodId'|'title'>>=[];
  for(const {siteKey,vodId,title} of [current,...choices.filter(v=>!sameVideo(current,v))]) {
    const item={siteKey,vodId,title};
    const size=JSON.stringify(item).length+1;
    if(size>remaining)continue;
    result.push(item);
    remaining-=size;
    if(result.length===500)break;
  }
  return result;
}

type SearchProps={
  open:(video:Video)=>void;
  external:string;
  results:Search|null;
  onBackRequest?: React.MutableRefObject<(()=>boolean)|null>;
  onBack:()=>void;
  reload?:number;
};

export function SearchPage({open,external,results,onBackRequest,onBack,reload}:SearchProps) {
  const {c,tv,wide,width,height}=useDesign();
  const pad=!tv&&wide;
  const splitTV=tv&&width>=680;
  const [watching,setWatching]=useState<Video[]>([]);
  const [filter,setFilter]=useState('');
  const [word,setWord]=useState(external);
  const [suggestions,setSuggestions]=useState<{keyword:string;items:string[]} | null>(null);
  const [recent,setRecent]=useState<string[]>([]);
  const [snapshot,setSnapshot]=useState<Search|null>(null);
  const [selected,setSelected]=useState('');
  const [editing,setEditing]=useState(true);
  const [focusFirstKey,setFocusFirstKey]=useState(tv&&!external);
  const [busy,setBusy]=useState(false);
  const [error,setError]=useState('');
  const resume=useResume(setError,open);
  const suggestionKeyword=editing?word.trim():'';
  const sequence=useRef(0);
  const session=useRef('');
  const submitting=useRef('');
  function cancel() {
    sequence.current++;
    submitting.current='';
    if(session.current) request('search.cancel',{sessionId:session.current}).catch(()=>{});
    session.current='';
  }
  function accept(value:Search) {
    if(!session.current || value.sessionId!==session.current)return;
    setSnapshot(prev=>prev && prev.sessionId===value.sessionId && prev.revision>value.revision?prev:value);
  }
  function change(text:string) {
    cancelPlayback();
    cancel();
    if(text.trim()!==word.trim())setSuggestions(null);
    setWord(text.slice(0,128));setEditing(true);setBusy(false);setError('');
    setSelected('');setSnapshot(null);setFilter('');
  }
  function submit(term:string,refresh=false) {
    const keyword=term.trim();
    if(!keyword||keyword===submitting.current)return;
    Keyboard.dismiss();
    cancelPlayback();
    cancel();
    const current=sequence.current;
    submitting.current=keyword;
    setSuggestions(null);
    setWord(keyword);setEditing(false);setBusy(true);setError('');
    setSelected('');setSnapshot(null);setFilter('');
    request('search.start',{keyword,refresh}).then(first=>{
      if(current!==sequence.current) {
        request('search.cancel',{sessionId:first.sessionId}).catch(()=>{});
        return;
      }
      session.current=first.sessionId;
      accept(first);
      return request('search.snapshot',{sessionId:first.sessionId}).then(accept);
    }).catch(e=>{if(current===sequence.current)setError(errorText(e));})
      .finally(()=>{
        if(current!==sequence.current)return;
        submitting.current='';
        setBusy(false);
      });
  }
  useEffect(()=>{
    if(external)submit(external);
    return cancel;
  },[external]);
  useEffect(()=>{
    if(!editing)return;
    let mounted=true;
    request('search.history').then(r=>{if(mounted)setRecent(r.items);}).catch(()=>{});
    return ()=>{mounted=false;};
  },[editing]);
  useEffect(()=>{
    if(!suggestionKeyword)return;
    let active=true;
    const timer=setTimeout(()=>{
      request('search.terms',{keyword:suggestionKeyword}).then(({items})=>{
        if(active)setSuggestions({keyword:suggestionKeyword,items:[...new Set(items)].slice(0,8)});
      }).catch(()=>{});
    },250);
    return ()=>{active=false;clearTimeout(timer);};
  },[suggestionKeyword]);
  useEffect(()=>{if(results)accept(results);},[results]);
  useEffect(()=>{
    if(!onBackRequest)return;
    onBackRequest.current=()=>{
      if(!tv||editing)return false;
      change(word);
      return true;
    };
    return ()=>{onBackRequest.current=null;};
  },[tv,editing,word,onBackRequest]);

  useEffect(()=>{
    if(!pad||!editing)return;
    let active=true;
    request('history.list').then(data=>{if(active)setWatching(data.items.slice(0,8));})
      .catch(e=>{if(active)setError(errorText(e));});
    return ()=>{active=false;};
  },[editing,pad,reload]);

  const all=snapshot?.items??[];
  const categories=Array.from(new Set(all.map(category).filter(Boolean)));
  const selectedCategory=categories.includes(filter)?filter:'';
  const items=selectedCategory?all.filter(v=>category(v)===selectedCategory):all;
  const pending=!error&&(snapshot?!snapshot.completed:busy);
  const canSubmit=!!word.trim()&&(!pending||word.trim()!==snapshot?.keyword);
  const repeat=!!snapshot?.completed&&snapshot.keyword===word.trim();
  const searchLabel=repeat?'重新搜索':'搜索';
  const submitInput=()=>submit(word,repeat);
  const iconSize=tv?24:18;
  const loading=pending&&<ActivityIndicator size={iconSize} color={c.accent} accessibilityLabel="搜索中"/>;
  const input=<View style={[s.row,{flex:1,borderBottomWidth:1,borderBottomColor:c.line,gap:4}]}>
    {loading||<Icon name="search" size={iconSize}/>}
    <Field accessibilityLabel="搜索片名" placeholder="搜索影视名称" maxLength={128}
      value={word} onChangeText={change} autoFocus={!tv&&!external} returnKeyType="search"
      onSubmitEditing={submitInput}
      style={{flex:1,minWidth:0,paddingHorizontal:6,paddingVertical:6,fontSize:tv?21:16,
        borderWidth:0,backgroundColor:c.transparent}}/>
    {!tv&&!!word&&<Action label="清空" plain onPress={()=>change('')}><Icon name="close" size={15}/></Action>}
  </View>;
  const terms=suggestions?.keyword===suggestionKeyword?suggestions.items:[];
  const sectionTitle=[s.heading,{color:c.ink,fontSize:tv?18:15}];
  const suggested=!!terms.length&&<View style={{gap:4}}>
    <Text style={sectionTitle}>搜索联想</Text>
    {terms.map(term=><Action key={term} plain label={term} onPress={()=>submit(term)}>
      <View style={[s.row,{width:'100%',paddingHorizontal:12,minHeight:46,borderBottomWidth:1,borderBottomColor:c.line}]}>
        <Icon name="search" size={16} color={c.faint}/>
        <Text numberOfLines={2} style={[s.grow,{color:c.ink,fontSize:pad?17:15}]}>{term}</Text>
      </View>
    </Action>)}
  </View>;
  const history=<View style={{gap:8}}>
    <View style={[s.row,{justifyContent:'space-between',minHeight:48}]}>
      <Text style={sectionTitle}>搜索历史</Text>
      {!!recent.length&&<Action plain label="清空记录" onPress={()=>request('search.history.clear')
        .then(()=>setRecent([])).catch(e=>setError(errorText(e)))}><Icon name="trash" size={18} color={c.faint}/></Action>}
    </View>
    {!recent.length&&<Note>暂无搜索记录</Note>}
    <View style={pad?{alignItems:'flex-start'}:s.flow}>{recent.slice(0,12).map(item=>
      <Action key={item} plain label={item} style={{maxWidth:'100%'}} onPress={()=>submit(item)}>
        <Text numberOfLines={2} style={{fontSize:pad?17:15,padding:10,color:c.ink,borderBottomWidth:pad?0:1,borderBottomColor:c.line}}>{item}</Text>
      </Action>)}</View>
  </View>;
  const recentViewing=pad&&<ScrollView keyboardShouldPersistTaps="handled" style={[s.grow,{borderLeftWidth:1,borderLeftColor:c.line}]}
    contentContainerStyle={[s.page,{paddingLeft:24,paddingTop:12}]}>
    <Text style={sectionTitle}>最近观看</Text>
    {!watching.length&&<Note>暂无观看记录</Note>}
    {watching.map(item=><View key={item.key??item.id} style={s.row}>
      <Action style={s.grow} plain label={'继续观看 '+item.title} onPress={()=>resume.start(item)}>
        <View style={[s.row,{width:'100%',gap:12}]}>
          <Poster video={item} width={Math.min(150,width*.14)} aspectRatio={1.6} progress/>
          <View style={[s.grow,{gap:8}]}>
            <Text numberOfLines={2} style={[s.label,{color:c.ink}]}>{item.title}</Text>
            {resume.pending===item.id?<ActivityIndicator color={c.accent}/>:<Progress video={item} resume/>}
          </View>
        </View>
      </Action>
      <Action plain label={'查看详情 '+item.title} onPress={()=>open(item)}>
        <Text style={{color:c.faint,fontSize:14}}>详情</Text>
      </Action>
    </View>)}
  </ScrollView>;
  const keys=tv&&<ScrollView style={splitTV?{width:Math.max(272,width*.30),maxWidth:460,flexGrow:0}:s.grow}
    contentContainerStyle={{gap:height<570?8:16,paddingBottom:12}} keyboardShouldPersistTaps="handled">
    <View style={s.row}>
      <Action label="返回" plain onPress={onBack}><Icon name="back"/></Action>
      <Title>影片搜索</Title>
    </View>
    <View style={s.row}>{input}</View>
    <TVFocusGuideView autoFocus style={{gap:height<570?4:8}}>
      {keyboard.map(row=><View key={row} style={{flexDirection:'row',gap:splitTV?4:6}}>
        {[...row].map(ch=><Action key={ch} style={s.grow} label={ch} compact={splitTV}
          preferred={ch==='A'&&focusFirstKey} onFocus={()=>setFocusFirstKey(false)} onPress={()=>change(word+ch)}/>)}
      </View>)}
      <View style={s.row}>
        <Action plain label="删除" keepFocusWhenDisabled disabled={!word} onPress={()=>change(Array.from(word).slice(0,-1).join(''))}/>
        <Action plain label="清空" keepFocusWhenDisabled disabled={!word} onPress={()=>change('')}/>
        <Action plain label={searchLabel} disabled={!canSubmit} onPress={submitInput}/>
      </View>
    </TVFocusGuideView>
    {editing&&!splitTV&&history}
    {editing&&!splitTV&&suggested}
  </ScrollView>;
  const feedback=!!error&&<View style={s.flow}><Note error>{error}</Note>
    {!editing&&<Action label="重新搜索" onPress={()=>submit(word,true)}/>}</View>;
  const resultsView=<TVFocusGuideView autoFocus={tv} style={[s.grow,{gap:10}]}>
    {tv&&<View style={s.row}><Title>搜索结果</Title>{!splitTV&&loading}</View>}
    {feedback}
    {!tv&&categories.length>1&&<ScrollView horizontal style={{flexGrow:0}} showsHorizontalScrollIndicator={false}>
      {['',...categories].map(type=><Choice key={type} label={type||'全部'} selected={selectedCategory===type}
        onPress={()=>{setFilter(type);setSelected('');}}/>)}
    </ScrollView>}
    {all[0]?.similar&&<Note>相近片名</Note>}
    {snapshot?.completed&&!!snapshot.progress.failed&&<View style={s.flow}>
      <Note error={!items.length}>{snapshot.progress.failed===snapshot.progress.total
        ? '所有站点都未能响应，请检查网络或订阅'
        : `${items.length?'':'未找到相关影片，'}${snapshot.progress.failed} 个站点加载失败`}</Note>
      <Action plain label="重新搜索" onPress={()=>submit(word,true)}/>
    </View>}
    {snapshot?.completed&&!snapshot.progress.failed&&!items.length&&<Note>没有找到相关影片，请换个关键词或检查订阅。</Note>}
    <Grid key={selectedCategory} videos={items} open={open} search={{selectedId:selected,onFocus:setSelected}}/>
  </TVFocusGuideView>;
  const gutter=tv?width*.045:pad?26:16;
  return <View style={[s.grow,{paddingHorizontal:gutter,paddingTop:tv?height*.05:pad?20:6,
    flexDirection:splitTV?'row':'column',gap:splitTV?width*.03:pad?24:12}]}>
    {!tv&&<View style={s.row}>
      {input}
      {word.trim()||pad?<Action plain label={searchLabel} disabled={!canSubmit} onPress={submitInput}>
        <Text style={{color:pad?c.accent:c.ink,fontSize:pad?18:16}}>{searchLabel}</Text></Action>
        :<Action label="取消" plain onPress={onBack}/>}
    </View>}
    {tv&&(splitTV||editing)&&keys}
    {editing?(splitTV||!tv)&&<View style={[s.grow,{flexDirection:pad?'row':'column',gap:18}]}>
      <ScrollView keyboardShouldPersistTaps="handled" style={pad?{width:'28%',flexGrow:0}:s.grow} contentContainerStyle={s.page}>
        {feedback}{history}{suggested}
      </ScrollView>
      {recentViewing}
    </View>:resultsView}
  </View>;
}

function Cover({video,label,play,disabled,loading,playing,onBack,slot,inline}:{
  slot:string;inline:boolean;
  video:Video;label:string;play:()=>void;disabled:boolean;loading:boolean;playing:boolean;onBack:()=>void;
}) {
  const {c,tv,height,reduce}=useDesign();
  const [width,setWidth]=useState(0);
  const busy=loading||playing;
  const dim=loading?0.35:playing?0.7:0;
  const opacity=useRef(new Animated.Value(dim)).current;
  useEffect(()=>{
    if(reduce){opacity.setValue(dim);return;}
    const transition=Animated.timing(opacity,{toValue:dim,duration:160,useNativeDriver:true});
    transition.start();
    return ()=>transition.stop();
  },[opacity,dim,reduce]);
  const duration=video.durationMs??0;
  const position=video.positionMs??0;
  return <View nativeID={slot} collapsable={false} importantForAccessibility={inline?'no-hide-descendants':'auto'}
    pointerEvents={inline?'none':'auto'} onLayout={e=>setWidth(Math.max(0,e.nativeEvent.layout.width-2))}>
    <Action plain preferred={tv&&!disabled} label={label} disabled={disabled}
      style={busy?{opacity:1}:undefined} onPress={play}>
      <Poster video={video} width="100%" aspectRatio={Math.max(16/9,width/(height*.67))} progress={false}/>
      <Shade direction="down" color={c.overlay} style={{bottom:'64%'}}/>
      <Shade direction="up" color={c.overlay} style={{top:'64%'}}/>
      <Animated.View pointerEvents="none" style={[StyleSheet.absoluteFill,{backgroundColor:'#0F1419',opacity}]}/>
      <View style={[StyleSheet.absoluteFill,s.center]}>
        <View style={[s.row,{paddingVertical:10,paddingHorizontal:16,borderRadius:12,borderWidth:1,
          borderColor:'rgba(207,220,232,0.22)',backgroundColor:'rgba(26,32,38,0.91)'}]}>
          {busy?<ActivityIndicator size={18} color="#CFDCE8"/>:<Icon name="play" color="#CFDCE8" size={19}/>}
          <Text accessibilityLiveRegion={busy?'polite':'none'} style={[s.label,{color:'#F2F5F7'}]}>{label}</Text>
        </View>
        {position>0&&<Text style={{position:'absolute',left:18,bottom:14,color:c.onMedia}}>
          {elapsed(position)}{duration>0?'  /  '+elapsed(duration):''}
        </Text>}
        {position>0&&duration>0&&<View style={{position:'absolute',left:0,right:0,bottom:0,height:3,backgroundColor:c.track}}>
          <View style={{height:3,width:(Math.min(100,position/duration*100)+'%') as `${number}%`,backgroundColor:'#CFDCE8'}}/>
        </View>}
      </View>
    </Action>
    <Action label="返回" plain onPress={onBack} style={{position:'absolute',left:tv?18:4,top:tv?14:4}}>
      <Icon name="back" color={c.onMedia} size={24}/>
    </Action>
  </View>;
}

type WatchProps=WatchOptions & {
  video:Video;
  onSaved?:()=>void;
  reload?:number;
};

function lastEpisode(sources:Detail['sources'],progress:NonNullable<Detail['progress']>) {
  for(const [index,line] of sources.entries()) {
    const episode=line.episodes.findIndex(ep=>ep.id===progress.episodeId);
    if(episode>=0)return {index,episode};
  }
  // A refreshed signed link changes the stable ID. Never guess across lines or repeated names.
  if(!progress.episodeName||progress.sourceId===undefined)return;
  const index=sources.findIndex(line=>line.id===progress.sourceId);
  if(index<0||sources.some((line,i)=>i!==index&&line.id===progress.sourceId))return;
  const episodes=sources[index].episodes;
  const episode=episodes.findIndex(ep=>ep.name===progress.episodeName);
  if(episode>=0&&!episodes.some((ep,i)=>i!==episode&&ep.name===progress.episodeName))return {index,episode};
}


function EpisodeGrid({items,selected,disabled,choose,offset,reverse,limit}:{
  items:Detail['sources'][number]['episodes'];selected?:string;disabled:boolean;
  choose:(id:string)=>void;offset:number;reverse:boolean;limit?:number;
}) {
  const {c,tv,wide}=useDesign();
  const [width,setWidth]=useState(0);
  const ordered=reverse?items.slice().reverse():items;
  const center=ordered.findIndex(ep=>ep.id===selected);
  const start=limit?Math.max(0,Math.min(center-2,ordered.length-limit)):0;
  const gap=tv?12:6;
  const columns=Math.max(1,Math.min(tv?4:wide?5:6,Math.floor((width+gap)/((tv?64:48)+gap))));
  const cell=Math.floor((width+gap)/columns)-gap;
  return <View style={[s.flow,{gap}]} onLayout={e=>setWidth(e.nativeEvent.layout.width)}>
    {ordered.slice(start,limit?start+limit:undefined).map((ep,i)=>{
      const index=offset+(reverse?items.length-1-start-i:start+i);
      const label=ep.name||'第 '+(index+1)+' 集';
      const short=label.match(/^第?\s*0*(\d+)\s*[集话期]?$/)?.[1];
      const active=selected===ep.id;
      return <Action key={ep.id+'-'+index} plain label={label} selected={active} disabled={disabled} onPress={()=>choose(ep.id)}
        style={{width:short&&cell>0?cell:undefined,maxWidth:'100%'}}>
        <View style={[s.center,{width:short?'100%':undefined,minHeight:tv?56:44,paddingHorizontal:short?0:12,
          borderBottomWidth:active?2:1,borderBottomColor:active?c.accent:c.line}]}>
          <Text style={{color:active?c.accent:c.ink,fontSize:tv?20:16,fontWeight:active?'700':'400'}}>{short??label}</Text>
        </View>
      </Action>;
    })}
  </View>;
}

type Panel='影视详情'|'选集'|'切换来源'|'播放设置'|'下载选集';

function Synopsis({content}:{content:string}) {
  const {c,tv}=useDesign();
  const [expanded,setExpanded]=useState(false);
  const text=content.trim().replace(/\s+/g,' ');
  const excerpt=Array.from(text).slice(0,72).join('');
  const long=excerpt.length<text.length;
  if(!text)return null;
  return <View>
    <Text style={{fontSize:tv?18:16,lineHeight:tv?30:26,color:c.faint}}>
      {expanded||!long?text:excerpt+'…'}
    </Text>
    {long&&<Action plain label={expanded?'收起简介':'展开简介'} style={{alignSelf:'flex-end'}} onPress={()=>setExpanded(!expanded)}>
      <Text style={{color:c.accent,fontSize:tv?17:15}}>{expanded?'收起':'展开'}</Text>
    </Action>}
  </View>;
}

function RouteStrip({routes,selected,choose,disabled}:{
  routes:PlaybackRoute[];selected:number;choose:(route:PlaybackRoute,index:number)=>void;disabled:boolean;
}) {
  const {c,tv}=useDesign();
  const scroll=useRef<ScrollView>(null);
  const [width,setWidth]=useState(0);
  const gap=8;
  const cell=Math.max(1,Math.floor((width-gap)/2));
  function revealSelection() {
    if(width&&selected>=0)scroll.current?.scrollTo({x:Math.floor(selected/2)*2*(cell+gap),animated:false});
  }
  useEffect(revealSelection,[width,selected,cell]);
  return <ScrollView ref={scroll} horizontal showsHorizontalScrollIndicator={false} onContentSizeChange={revealSelection}
    onLayout={e=>setWidth(e.nativeEvent.layout.width)} contentContainerStyle={{gap}}>
    {routes.map((route,i)=>{
      const active=i===selected;
      const site=Array.from(route.site?.replace(/\s/g,'')||'当前来源').slice(0,4).join('');
      const status=route.status&&route.status!=='已就绪'?' · '+route.status:'';
      const label=site+' · 线路'+route.line+status;
      return <Action plain key={JSON.stringify([route.siteKey,route.vodId,route.flag,route.line])}
        label={label} selected={active} disabled={disabled} minHeight={tv?52:44}
        onPress={()=>{if(!active)choose(route,i);}} style={{width:cell}}>
        <View style={[s.center,{width:'100%',minHeight:tv?52:44,borderRadius:10,paddingHorizontal:6,
          backgroundColor:active?c.soft:c.surface,borderWidth:active?2:0,borderColor:c.accent}]}>
          <Text numberOfLines={1} adjustsFontSizeToFit minimumFontScale={0.8}
            style={{fontSize:tv?17:14,color:active?c.accent:c.ink}}>{label}</Text>
        </View>
      </Action>;
    })}
  </ScrollView>;
}

export function Watch({video,onSaved,reload,onBack,settings,onSettings,onDownloads}:WatchProps) {
  const {c,tv,wide,width,height}=useDesign();
  const [slot]=useState(()=>'mqtv-player-'+Date.now());
  const [inline,setInline]=useState(false);
  const [session,setSession]=useState<PlaybackState>();
  const autoStarted=useRef(false);
  const [candidate,setCandidate]=useState(video);
  const [detail,setDetail]=useState<Detail>();
  const [source,setSource]=useState(0);
  const [manualLine,setManualLine]=useState(false);
  const [reversed,setReversed]=useState(false);
  const [part,setPart]=useState(0);
  const [error,setError]=useState('');
  const [loading,setLoading]=useState(!video.autoPlay);
  const [saving,setSaving]=useState(false);
  const [playing,setPlaying]=useState(false);
  const [panel,setPanel]=useState<Panel>();
  const [attempt,retry]=useState(0);
  const [offline,setOffline]=useState(false);
  const [download,setDownload]=useState<OfflineTask>();
  const [downloadError,setDownloadError]=useState('');
  const [downloading,setDownloading]=useState(false);
  const inFlight=useRef({play:false,save:false,download:false});
  const lastReload=useRef(reload);
  const current=detail?.video??candidate;
  const line=detail?.sources[source];
  const all=line?.episodes??[];
  const groups=Math.ceil(all.length/pageSize);
  const page=all.slice(part*pageSize,(part+1)*pageSize);
  const choices=video.searchSources??[];
  const split=wide||(tv&&width>=680);
  const phone=!split&&!tv;
  const position=detail?.progress?.positionMs??current.positionMs??candidate.positionMs??0;
  const progress=session?.episodeId?{episodeId:session.episodeId,sourceId:session.flag,
    episodeName:session.episodeName,positionMs:0,durationMs:0}:detail?.progress;
  const chosen=detail&&progress&&lastEpisode(detail.sources,progress);
  const active=chosen&&chosen.index===source?all[chosen.episode]:undefined;
  const resume=position>0||!!chosen;
  const playLabel=loading?'正在加载详情':playing?'正在打开':resume?'继续观看':'播放';
  const canPlay=!loading&&!playing&&!inline&&!!(video.autoPlay||detail||choices.length>1);

  useEffect(()=>{
    const stop=listenPlayback(slot,state=>{
      setSession(state);
      if(state.episodeId)setDetail(prev=>prev&&prev.video.siteKey===state.siteKey&&prev.video.vodId===state.vodId
        &&prev.favorite!==state.favorite?{...prev,favorite:state.favorite}:prev);
    });
    return ()=>{
      stop();
      cancelPlayback();
      if(!tv)void request('playback.close',{slot}).catch(()=>{});
    };
  },[slot,tv]);

  useEffect(()=>{
    if(!session?.siteKey||!session.vodId||!session.episodeId)return;
    if(detail&&session.siteKey===current.siteKey&&session.vodId===current.vodId)return;
    let live=true;
    request('detail.load',{cid:video.cid,siteKey:session.siteKey,vodId:session.vodId}).then(data=>{
      if(!live)return;
      setError('');setCandidate(data.video);setDetail(data);setReversed(false);setPart(0);
    }).catch(e=>{if(live)setError(errorText(e));});
    return ()=>{live=false;};
  },[session?.siteKey,session?.vodId,session?.episodeId,current.siteKey,current.vodId,!!detail,video.cid]);

  useEffect(()=>{
    if(!session||!detail)return;
    const index=detail.sources.findIndex(item=>item.id===session.flag);
    if(index<0)return;
    setSource(index);
    setPart(chosen?Math.floor(chosen.episode/pageSize):0);
  },[session?.flag,session?.episodeId,detail?.sources]);

  useEffect(()=>{
    if(!video.autoPlay||!canPlay||autoStarted.current)return;
    autoStarted.current=true;
    play();
  },[video.autoPlay,canPlay]);

  useEffect(()=>{
    // A resume goes straight to the player. Read the selected detail after it resolves the episode.
    if(video.autoPlay&&attempt===0)return;
    let live=true;
    setError('');setLoading(true);
    request('detail.load',identity(video)).then(value=>{if(live)setDetail(value);})
      .catch(e=>{if(live)setError(errorText(e));})
      .finally(()=>{if(live)setLoading(false);});
    return ()=>{live=false;};
  },[attempt,video]);
  useEffect(()=>{
    let live=true;
    request('library.status').then(value=>{if(live)setOffline(value.offlineDownloads);})
      .catch(()=>{if(live)setOffline(false);});
    return ()=>{live=false;};
  },[]);
  useEffect(()=>{
    if(inline||lastReload.current===reload)return;
    lastReload.current=reload;
    let live=true;
    request('detail.state',identity(candidate)).then(state=>{
      if(!live)return;
      if(state.progress?.episodeId!==progress?.episodeId)setManualLine(false);
      setDetail(prev=>prev&&{...prev,...state,progress:state.progress});
    }).catch(e=>{if(live)setError(errorText(e));});
    return ()=>{live=false;};
  },[candidate,reload,inline]);
  // A favorite update must not reset a manually chosen line or page.
  useEffect(()=>{
    if(session||!chosen||manualLine)return;
    setSource(chosen.index);
    setPart(Math.floor(chosen.episode/pageSize));
  },[detail?.sources,progress?.episodeId,manualLine]);

  function select(mode:'choose'|'switch'|'episode'|'route',args:object={}) {
    setPanel(undefined);setError('');
    request('playback.select',{slot,mode,...args}).then(result=>{
      if(!result.handled){setSession(undefined);setInline(false);setError('播放已结束，请重新播放');}
    }).catch(e=>setError(errorText(e)));
  }

  function play(episodeId?:string) {
    if(inline&&episodeId){select('episode',{episodeId});return;}
    if(!canPlay||inFlight.current.play)return;
    inFlight.current.play=true;
    setPlaying(true);setError('');setPanel(undefined);
    // Normal resume omits both IDs. Explicit line or episode choices must reach the native player.
    const explicit=line&&(episodeId!==undefined||manualLine)?{sourceId:line.id,episodeId}:undefined;
    const params={...identity(current),...explicit,inlineSlot:tv?undefined:slot};
    const searchSources=choices.length?playbackChoices(current,choices,params):undefined;
    request('playback.open',{...params,searchSources,resume:!!video.autoPlay&&!explicit}).then(result=>setInline(result.inline))
      .catch(e=>setError(errorText(e)))
      .finally(()=>{inFlight.current.play=false;setPlaying(false);});
  }
  function save() {
    if(!detail||inFlight.current.save)return;
    inFlight.current.save=true;
    setSaving(true);setError('');
    request('favorites.set',{...identity(current),selected:!detail.favorite}).then(value=>{
      setDetail(prev=>prev&&sameVideo(prev.video,current)?{...prev,favorite:value.selected}:prev);
      onSaved?.();
    }).catch(e=>setError(errorText(e))).finally(()=>{inFlight.current.save=false;setSaving(false);});
  }

  function enqueue(episodeId:string) {
    if(!line||inFlight.current.download)return;
    inFlight.current.download=true;
    setDownloading(true);setDownload(undefined);setDownloadError('');
    request('offline.enqueue',{...identity(current),sourceId:line.id,episodeId})
      .then(setDownload).catch(e=>setDownloadError(errorText(e)))
      .finally(()=>{inFlight.current.download=false;setDownloading(false);});
  }
  function switchSource(next:Video,data:Detail,index:number) {
    const previous=data.progress&&lastEpisode(data.sources,data.progress);
    setCandidate(next);setDetail(data);setSource(index);
    setManualLine(index!==(previous?.index??0));
    setPart(previous?.index===index?Math.floor(previous.episode/pageSize):0);
    setReversed(false);setPanel(undefined);setError('');
  }
  function reverse() {
    setReversed(!reversed);
    setPart(active&&chosen?Math.floor(chosen.episode/pageSize):reversed?0:groups-1);
  }
  const metadata=summary(current)||summary(candidate);
  const hasInfo=!!(current.content||current.director||current.actor);
  const controlsDisabled=playing||saving||loading;
  const favoriteLabel=saving?'保存中':detail?.favorite?'已收藏':'收藏';
  const favoriteColor=detail?.favorite?c.accent:c.ink;
  const labels=<View style={{gap:6}}>
    <View style={s.row}>
      <View style={s.grow}><Title>{current.title}</Title></View>
      {hasInfo&&phone&&<Action label="详情" plain onPress={()=>setPanel('影视详情')}>
        <View style={[s.row,{gap:2}]}><Note>详情</Note><Icon name="chevron" color={c.faint} size={14}/></View>
      </Action>}
    </View>
    {!!metadata&&<Note>{metadata}</Note>}
  </View>;
  const actions=<View style={[s.flow,{gap:phone?4:12,paddingVertical:8,borderBottomWidth:phone?1:0,borderColor:c.line}]}>
    {detail&&<Action plain label={favoriteLabel} selected={detail.favorite} disabled={saving} onPress={save} style={phone?s.grow:undefined}>
      <View style={[s.center,{gap:6,paddingVertical:6,flexDirection:phone?'column':'row'}]}>
        <Icon name={detail.favorite?'favoriteFilled':'favorite'} color={favoriteColor}/>
        <Text style={{fontSize:phone?13:16,color:favoriteColor}}>{favoriteLabel}</Text>
      </View>
    </Action>}
    {offline&&all.length>0&&!line?.netdisk&&<Action plain label="下载" disabled={controlsDisabled||downloading} style={phone?s.grow:undefined}
      onPress={()=>{setDownload(undefined);setDownloadError('');setPanel('下载选集');}}>
      <View style={[s.center,{gap:6,flexDirection:phone?'column':'row'}]}>
        <Icon name="download"/><Text style={{fontSize:phone?13:16,color:c.ink}}>下载</Text>
      </View>
    </Action>}
    {!phone&&hasInfo&&<Action plain label="剧情简介" onPress={()=>setPanel('影视详情')}/>}
    <Action label="设置" plain onPress={()=>{
      if(inline)request('settings.get').then(onSettings).catch(e=>setError(errorText(e)));
      setPanel('播放设置');
    }} style={phone?s.grow:undefined}>
      <View style={[s.center,{gap:6,flexDirection:phone?'column':'row'}]}>
        <Icon name="tune"/><Text style={{fontSize:phone?13:16,color:c.ink}}>{phone?'设置':'播放设置'}</Text>
      </View>
    </Action>
  </View>;
  const status=!!error&&<View style={s.stack}><Note error>{error}</Note>
    {!detail&&<Action label="重试" onPress={()=>retry(n=>n+1)}/>}</View>;
  const routes=session?.routes.length?session.routes:(detail?.sources??[]).map((item,i)=>({
    siteKey:current.siteKey,vodId:current.vodId,flag:item.id,line:i+1,status:'',site:current.subtitle||candidate.subtitle||'',
  }));
  const selected=session?.routes.length?routes.findIndex(item=>item.siteKey===session.siteKey&&item.vodId===session.vodId&&item.flag===session.flag):source;
  function chooseRoute(route:PlaybackRoute,index:number) {
    if(inline){select('route',{siteKey:route.siteKey,vodId:route.vodId,flag:route.flag});return;}
    if(detail)switchSource(candidate,detail,index);
  }
  const options=(!tv||!detail)&&<View style={{gap:4}}>
    {(routes.length>0||choices.length>1)&&<View style={s.row}>
      <View style={s.grow}><Title small>播放来源</Title></View>
      {routes.length>1&&<Action plain label="切换播放" disabled={controlsDisabled}
        onPress={()=>inline?select('switch'):chooseRoute(routes[(source+1)%routes.length],(source+1)%routes.length)}>
        <Text style={{fontSize:tv?17:14,color:c.accent}}>切换播放</Text>
      </Action>}
      {(inline||choices.length>1||routes.length>1)&&<Action plain label="换源" disabled={controlsDisabled}
        onPress={()=>inline?select('choose'):setPanel('切换来源')}>
        <Text style={{fontSize:tv?17:14,color:c.accent}}>换源</Text>
      </Action>}
    </View>}
    {routes.length>0&&<RouteStrip routes={routes} selected={selected} disabled={controlsDisabled} choose={chooseRoute}/>}
    {split&&!tv&&<PlaybackOptions compact settings={settings} onSettings={onSettings}/>}
  </View>;
  function episodes(full:boolean,downloadMode=false) {
    if(!detail)return null;
    const watching=active?.name||progress?.episodeName;
    return <View style={{gap:6}}>
      <View style={s.row}>
        <View style={s.grow}>
          {full&&panel?<Note>{'共 '+all.length+' 集'+(watching?(inline?' · 正在播放 ':' · 上次观看 ')+watching:'')}</Note>:<Title small>选集</Title>}
        </View>
        {tv&&!downloadMode&&(choices.length>1||routes.length>1)&&<Action plain label="换源"
          disabled={controlsDisabled} onPress={()=>setPanel('切换来源')}>
          <Text style={{fontSize:16,color:c.accent}}>换源</Text>
        </Action>}
        {full&&all.length>1&&<Action plain label={reversed?'正序':'倒序'} onPress={reverse}>
          <View style={[s.row,{gap:4}]}><Text style={{fontSize:16,color:c.accent}}>{reversed?'倒序':'正序'}</Text>
            <Icon name="sort" color={c.accent} size={16}/></View>
        </Action>}
        {!full&&all.length>1&&<Action plain label="全部" style={{maxWidth:'60%'}} onPress={()=>{
          if(chosen&&active)setPart(Math.floor(chosen.episode/pageSize));
          setPanel('选集');
        }}>
          <View style={[s.row,{gap:3}]}><Text style={{color:c.faint,flexShrink:1}}>{watching||'共 '+all.length+' 集'}</Text>
            <Icon name="chevron" size={15} color={c.faint}/></View>
        </Action>}
      </View>
      {!all.length&&<Note>当前线路没有可选剧集</Note>}
      {full&&groups>1&&<View style={s.flow}>{Array.from({length:groups},(_,i)=>{
        const n=reversed?groups-1-i:i;
        return <Choice key={n} label={(n*pageSize+1)+'–'+Math.min(all.length,(n+1)*pageSize)}
          selected={n===part} onPress={()=>setPart(n)}/>;
      })}</View>}
      <EpisodeGrid items={page} selected={downloadMode?download?.episodeId:active?.id} disabled={downloadMode?downloading:playing}
        choose={downloadMode?enqueue:play} offset={part*pageSize} reverse={reversed} limit={full?undefined:12}/>
      {tv&&watching&&!panel&&<Note>上次观看 {watching}</Note>}
    </View>;
  }
  const overlays=panel&&<Sheet title={panel} close={()=>setPanel(undefined)}>
    {panel==='影视详情'&&<>
      <View style={s.row}>
        <Poster video={current} width={Math.min(width*.3,128)} aspectRatio={1.6} progress={false}/>
        <View style={[s.grow,{gap:6}]}><Title small>{current.title}</Title>{!!metadata&&<Note>{metadata}</Note>}</View>
      </View>
      {!!current.content&&<Synopsis content={current.content}/>}
      {(['director','actor'] as const).map(key=>!!current[key]&&<View key={key} style={[s.row,{paddingVertical:14,borderBottomWidth:1,borderColor:c.line}]}>
        <Text style={{color:c.ink,fontSize:16}}>{key==='director'?'导演':'主演'}</Text>
        <Text style={[s.grow,{color:c.faint,textAlign:'right'}]}>{current[key]}</Text>
      </View>)}
    </>}
    {panel==='选集'&&episodes(true)}
    {panel==='下载选集'&&<>
      <Note>选择剧集即可下载，仅支持无需授权的 MP4 直链。</Note>
      {downloading&&<ActivityIndicator color={c.accent}/>}
      {!!downloadError&&<Note error>{downloadError}</Note>}
      {download&&<Note>{download.episode} · {download.state==='completed'?'已下载':download.canRetry?'任务未完成，请在离线任务中重试':'已加入离线任务'}</Note>}
      <Action label="查看离线任务" onPress={()=>{setPanel(undefined);onDownloads();}}/>
      {episodes(true,true)}
    </>}
    {panel==='播放设置'&&<PlaybackOptions settings={settings} onSettings={onSettings}/>}
    {panel==='切换来源'&&<SourcePicker video={candidate} detail={detail} choices={choices} index={source} apply={switchSource}/>}
  </Sheet>;
  const controls=!loading&&<Fade style={{gap:split?20:14}}>{options}{episodes(!phone)}</Fade>;
  const info=<View style={{paddingHorizontal:tv?32:split?24:18,gap:14,paddingVertical:16}}>
    {labels}{status}{!loading&&<Fade>{actions}</Fade>}{!split&&controls}
  </View>;
  const cover=<Cover slot={slot} inline={inline} video={{...current,positionMs:position,durationMs:progress?.durationMs??current.durationMs??candidate.durationMs}}
    label={playLabel} disabled={!canPlay} loading={loading} playing={playing} play={()=>play()} onBack={onBack}/>;
  return <TVFocusGuideView autoFocus={tv} style={[s.grow,split&&{flexDirection:'row'}]}>
    <View style={s.grow}>
      {height<480?<ScrollView>{cover}{info}</ScrollView>:<>
        {cover}
        <ScrollView style={s.grow}>{info}</ScrollView>
      </>}
    </View>
    {split&&<TVFocusGuideView autoFocus={tv} style={{width:Math.min(tv?560:500,Math.max(tv?300:318,width*(tv ? .34 : .36))),
      backgroundColor:tv?c.surface:c.paper,borderLeftWidth:1,borderColor:c.line}}>
      <ScrollView contentContainerStyle={[s.page,{paddingTop:tv?32:22,paddingHorizontal:tv?24:20,gap:20}]}>
        {loading?<View style={s.stack} accessible={false}>
          <View style={{width:'28%',height:18,borderRadius:4,backgroundColor:c.line}}/>
          <View style={s.flow}>{Array.from({length:8},(_,i)=>
            <View key={i} style={{width:'22%',height:46,borderRadius:4,backgroundColor:c.line}}/>)}</View>
        </View>:controls}
      </ScrollView>
    </TVFocusGuideView>}
    {overlays}
  </TVFocusGuideView>;
}
