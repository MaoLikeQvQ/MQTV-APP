import React, {useEffect, useRef, useState} from 'react';
import {ActivityIndicator, FlatList, Keyboard, ScrollView, StyleSheet, TVFocusGuideView, View} from 'react-native';
import {Text} from './typography';
import {identity, request} from './client';
import type {Video, Detail, Search, OfflineTask} from './client';
import {Action, Field, Icon, Note, Poster, Shade, styles as s, Title, useDesign} from './ui';
import {Choice, Line, PlaybackOptions, sameVideo, Sheet, SourcePicker} from './WatchPanels';
import type {WatchOptions} from './WatchPanels';
import {errorText} from './Browse';

const pageSize=50;
const keyboard=['ABCDEF','GHIJKL','MNOPQR','STUVWX','YZ0123','456789'];

function category(video:Video) {
  const type=video.typeName?.trim();
  if(!type)return '';
  if(type.includes('动漫')||type.includes('动画'))return '动漫';
  if(type.includes('综艺'))return '综艺';
  if(type.includes('电影')||type.endsWith('片'))return '电影';
  if(type.includes('剧'))return '剧集';
  return type;
}

function summary(item:Video) {
  return [item.year,item.area,item.typeName,item.remark].filter(Boolean).join(' · ');
}

function elapsed(ms:number) {
  const seconds=Math.max(0,Math.floor(ms/1000));
  return Math.floor(seconds/60)+':'+String(seconds%60).padStart(2,'0');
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

type SearchProps=WatchOptions & {
  open:(video:Video)=>void;
  external:string;
  results:Search|null;
  onBackRequest?: React.MutableRefObject<(()=>boolean)|null>;
  onSaved?:()=>void;
  reload?:number;
};

export function SearchPage({open,external,results,onBackRequest,onSaved,reload,...options}:SearchProps) {
  const {c,tv,wide,width,height}=useDesign();
  const pad=!tv&&wide;
  const splitTV=tv&&width>=680;
  const [watching,setWatching]=useState<Video[]>([]);
  const [filter,setFilter]=useState('');
  const [word,setWord]=useState(external);
  const [recent,setRecent]=useState<string[]>([]);
  const [snapshot,setSnapshot]=useState<Search|null>(null);
  const [selected,setSelected]=useState('');
  const [sourcesFor,setSourcesFor]=useState<string>();
  const [editing,setEditing]=useState(true);
  const [busy,setBusy]=useState(false);
  const [error,setError]=useState('');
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
    cancel();
    setWord(text.slice(0,128));setEditing(true);setBusy(false);setError('');
    setSelected('');setSnapshot(null);setSourcesFor(undefined);setFilter('');
  }
  function submit(term:string) {
    const keyword=term.trim();
    if(!keyword||keyword===submitting.current)return;
    Keyboard.dismiss();
    cancel();
    const current=sequence.current;
    submitting.current=keyword;
    setWord(keyword);setEditing(false);setBusy(true);setError('');
    setSelected('');setSnapshot(null);setSourcesFor(undefined);setFilter('');
    request('search.start',{keyword}).then(first=>{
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
  const preview=items.find(v=>v.id===selected)??items[0];
  const pending=busy||!!(snapshot&&!snapshot.completed);
  const canSubmit=!!word.trim()&&(!pending||word.trim()!==snapshot?.keyword);
  const input=<View style={[s.row,{flex:1,borderBottomWidth:1,borderBottomColor:c.line,gap:4}]}>
    <Icon name="search" size={tv?24:18}/>
    <Field accessibilityLabel="搜索片名" placeholder="搜索影视名称" maxLength={128}
      value={word} onChangeText={change} autoFocus={!tv&&!external} returnKeyType="search"
      onSubmitEditing={()=>submit(word)} style={{flex:1,minWidth:0,paddingHorizontal:6,paddingVertical:6,
        fontSize:tv?21:16,borderWidth:tv?2:0,backgroundColor:c.transparent}}/>
    {!tv&&!!word&&<Action label="清空" plain onPress={()=>change('')}><Icon name="close" size={15}/></Action>}
  </View>;
  const history=<View style={{gap:8}}>
    <View style={[s.row,{justifyContent:'space-between',minHeight:48}]}>
      <Title small>搜索历史</Title>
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
    <Title small>最近观看</Title>
    {!watching.length&&<Note>暂无观看记录</Note>}
    {watching.map(item=><Action key={item.key??item.id} plain label={item.title} onPress={()=>open(item)}>
      <View style={[s.row,{width:'100%',gap:16}]}>
        <Poster video={item} width={Math.min(150,width*.14)} aspectRatio={1.6} progress={false}/>
        <View style={[s.grow,{gap:8}]}>
          <Text numberOfLines={2} style={[s.label,{color:c.ink}]}>{item.title}</Text>
          <Note>{[item.remark,item.positionMs?(item.durationMs?Math.min(100,Math.floor(100*item.positionMs/item.durationMs))+'%':'已看 '+elapsed(item.positionMs)):''].filter(Boolean).join(' · ')}</Note>
        </View>
      </View>
    </Action>)}
  </ScrollView>;
  const keys=tv&&<ScrollView style={splitTV?{width:Math.max(320,width*.35),maxWidth:540,flexGrow:0}:s.grow}
    contentContainerStyle={{gap:height<570?8:16,paddingBottom:12}} keyboardShouldPersistTaps="handled">
    <View style={s.row}>
      <Action label="返回" plain onPress={options.onBack}><Icon name="back"/></Action>
      <Title>影片搜索</Title>
    </View>
    <View style={s.row}>{input}</View>
    <TVFocusGuideView autoFocus style={{gap:height<570?4:8}}>
      {keyboard.map(row=><View key={row} style={{flexDirection:'row',gap:6}}>
        {[...row].map(ch=><Action key={ch} style={s.grow} label={ch} preferred={ch==='A'&&editing} onPress={()=>change(word+ch)}/>)}
      </View>)}
      <View style={s.row}>
        <Action plain label="删除" disabled={!word} onPress={()=>change(Array.from(word).slice(0,-1).join(''))}/>
        <Action plain label="清空" disabled={!word} onPress={()=>change('')}/>
        <Action label="搜索" primary disabled={!canSubmit} onPress={()=>submit(word)}/>
      </View>
    </TVFocusGuideView>
    {editing&&!!recent.length&&!splitTV&&history}
  </ScrollView>;
  const feedback=!!error&&<View style={s.flow}><Note error>{error}</Note>
    {!editing&&<Action label="重新搜索" onPress={()=>submit(word)}/>}</View>;
  const resultsView=<View style={[s.grow,{gap:20,flexDirection:pad?'row':'column'}]}>
    <TVFocusGuideView autoFocus={tv} style={[s.grow,{gap:10},pad&&{flex:0.85}]}>
      {tv&&<Title>搜索结果</Title>}
      {feedback}
      {!tv&&categories.length>1&&<ScrollView horizontal style={{flexGrow:0}} showsHorizontalScrollIndicator={false}>
        {['',...categories].map(type=><Choice key={type} label={type||'全部'} selected={selectedCategory===type}
          onPress={()=>{setFilter(type);setSelected('');setSourcesFor(undefined);}}/>)}
      </ScrollView>}
      {(pending||(!tv&&snapshot))&&<View style={s.row}>
        {pending&&<ActivityIndicator color={c.accent}/>}
        <Note>{pending?'正在搜索':'已搜索'}{snapshot?' '+snapshot.progress.finished+(pending?' / '+snapshot.progress.total:'')+' 个来源':''}
          {snapshot?.progress.failed?' · '+snapshot.progress.failed+' 个失败':''}</Note>
      </View>}
      {snapshot?.completed&&!items.length&&<Note>没有找到相关影片，请换个关键词或检查订阅。</Note>}
      <FlatList style={s.grow} keyboardShouldPersistTaps="handled" data={items} keyExtractor={item=>item.id}
        contentContainerStyle={{paddingBottom:28,gap:tv?18:12}} renderItem={({item,index})=>{
          const count=item.searchSources?.length||1;
          const expand=count>1&&!tv&&!pad;
          const expanded=expand&&(sourcesFor===undefined?items.length===1:sourcesFor===item.id);
          const thumb=tv?Math.min(204,width*.16):pad?Math.min(140,width*.12):Math.min(128,width*.29);
          return <View style={{gap:10}}>
            <View style={[s.row,{gap:2}]}>
              <Action label={item.title} plain={!pad} style={s.grow} preferred={tv&&index===0&&!selected}
                onFocus={tv?()=>setSelected(item.id):undefined} selected={pad&&item.id===preview?.id}
                onPress={()=>pad?setSelected(item.id):open(item)}>
                <View style={[s.row,{width:'100%',paddingVertical:4}]}>
                  <Poster video={item} width={thumb} aspectRatio={tv?1.72:1.6} progress={false}/>
                  <View style={[s.grow,{gap:6}]}>
                    <Text style={{fontSize:tv?21:17,fontWeight:'700',color:c.ink}} numberOfLines={2}>{item.title}</Text>
                    <Text style={[s.caption,{color:c.faint,fontSize:tv?16:14}]} numberOfLines={2}>
                      {[summary(item),!expand?count+' 个来源':''].filter(Boolean).join(' · ')}
                    </Text>
                  </View>
                </View>
              </Action>
              {expand&&<Action label={count+' 个来源'} plain style={{maxWidth:'30%'}} onPress={()=>setSourcesFor(expanded?'':item.id)}>
                <View style={[s.row,{gap:2}]}><Text style={{color:c.accent,flexShrink:1}}>{count} 个来源</Text>
                  <Icon name="chevron" size={12} color={c.accent}/></View>
              </Action>}
            </View>
            {expanded&&<View style={{paddingTop:6}}>
              <Note>可用来源</Note>
              {item.searchSources?.map((v,i)=><Line key={v.id} label={v.subtitle||'来源 '+(i+1)}
                value={v.remark} onPress={()=>open({...v,searchSources:item.searchSources})}/>)}
            </View>}
          </View>;
        }}/>
    </TVFocusGuideView>
    {pad&&preview&&<View style={[s.grow,{borderLeftWidth:1,borderColor:c.line,paddingLeft:20}]}>
      <Watch key={preview.id} video={preview} preview={open} onSaved={onSaved} reload={reload} {...options}/>
    </View>}
  </View>;
  const gutter=tv?width*.045:pad?26:16;
  return <View style={[s.grow,{paddingHorizontal:gutter,paddingTop:tv?height*.05:pad?20:6,
    flexDirection:splitTV?'row':'column',gap:splitTV?width*.045:pad?24:12}]}>
    {!tv&&<View style={s.row}>
      {input}
      {word.trim()||pad?<Action plain label="搜索" disabled={!canSubmit} onPress={()=>submit(word)}>
        <Text style={{color:pad?c.accent:c.ink,fontSize:pad?18:16}}>搜索</Text></Action>
        :<Action label="取消" plain onPress={options.onBack}/>}
    </View>}
    {tv&&(splitTV||editing)&&keys}
    {editing?(splitTV||!tv)&&<View style={[s.grow,{flexDirection:pad?'row':'column',gap:18}]}>
      <ScrollView keyboardShouldPersistTaps="handled" style={pad?{width:'28%',flexGrow:0}:s.grow} contentContainerStyle={s.page}>
        {feedback}{history}
      </ScrollView>
      {recentViewing}
    </View>:resultsView}
  </View>;
}

function Cover({video,label,play,disabled,opening,onBack}:{
  video:Video;label:string;play:()=>void;disabled:boolean;opening:boolean;onBack:()=>void;
}) {
  const {c,tv,height}=useDesign();
  const [width,setWidth]=useState(0);
  const duration=video.durationMs??0;
  const position=video.positionMs??0;
  return <View onLayout={e=>setWidth(Math.max(0,e.nativeEvent.layout.width-(tv?6:2)))}>
    {width>0&&<Action plain preferred={tv&&!disabled} label={label} disabled={disabled}
      style={opening?{opacity:1}:undefined} onPress={play}>
      <Poster video={video} width="100%" aspectRatio={Math.max(16/9,width/(height*.67))} progress={false}/>
      <Shade direction="down" color={c.overlay} style={{bottom:'64%'}}/>
      <Shade direction="up" color={c.overlay} style={{top:'64%'}}/>
      <View style={[StyleSheet.absoluteFill,s.center,opening&&{backgroundColor:'rgba(15,20,25,0.70)'}]}>
        <View style={[s.row,{paddingVertical:10,paddingHorizontal:16,borderRadius:12,borderWidth:1,
          borderColor:'rgba(207,220,232,0.22)',backgroundColor:'rgba(26,32,38,0.91)'}]}>
          {opening?<ActivityIndicator size={18} color="#CFDCE8"/>:<Icon name="play" color="#CFDCE8" size={19}/>}
          <Text accessibilityLiveRegion={opening?'polite':'none'} style={[s.label,{color:'#F2F5F7'}]}>{label}</Text>
        </View>
        {position>0&&<Text style={{position:'absolute',left:18,bottom:14,color:c.onMedia}}>
          {elapsed(position)}{duration>0?'  /  '+elapsed(duration):''}
        </Text>}
        {position>0&&duration>0&&<View style={{position:'absolute',left:0,right:0,bottom:0,height:3,backgroundColor:c.track}}>
          <View style={{height:3,width:(Math.min(100,position/duration*100)+'%') as `${number}%`,backgroundColor:'#CFDCE8'}}/>
        </View>}
      </View>
    </Action>}
    <Action label="返回" plain onPress={onBack} style={{position:'absolute',left:tv?18:4,top:tv?14:4}}>
      <Icon name="back" color={c.onMedia} size={24}/>
    </Action>
  </View>;
}

type WatchProps=WatchOptions & {
  video:Video;
  onSaved?:()=>void;
  reload?:number;
  preview?:(video:Video)=>void;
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

type Panel='影视详情'|'选集'|'切换来源'|'播放线路'|'播放设置'|'下载选集';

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

export function Watch({video,onSaved,preview,reload,onBack,settings,onSettings,onDownloads}:WatchProps) {
  const {c,tv,wide,width,height}=useDesign();
  const [candidate,setCandidate]=useState(video);
  const [detail,setDetail]=useState<Detail>();
  const [source,setSource]=useState(0);
  const [manualLine,setManualLine]=useState(false);
  const [reversed,setReversed]=useState(false);
  const [part,setPart]=useState(0);
  const [error,setError]=useState('');
  const [loading,setLoading]=useState(true);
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
  const split=!preview&&(wide||(tv&&width>=680));
  const phone=!split&&!tv&&!preview;
  const position=detail?.progress?.positionMs??current.positionMs??candidate.positionMs??0;
  const progress=detail?.progress;
  const chosen=detail&&progress&&lastEpisode(detail.sources,progress);
  const active=chosen&&chosen.index===source?all[chosen.episode]:undefined;
  const resume=position>0||!!chosen;
  const playLabel=playing?'正在打开':resume?'继续观看':'播放';
  const canPlay=!loading&&!playing&&!!(detail||choices.length>1);

  useEffect(()=>{
    if(preview)return;
    let live=true;
    request('library.status').then(value=>{if(live)setOffline(value.offlineDownloads);})
      .catch(()=>{if(live)setOffline(false);});
    return ()=>{live=false;};
  },[preview]);
  useEffect(()=>{
    let live=true;
    setError('');setLoading(true);
    request('detail.load',identity(video)).then(value=>{if(live)setDetail(value);})
      .catch(e=>{if(live)setError(errorText(e));})
      .finally(()=>{if(live)setLoading(false);});
    return ()=>{live=false;};
  },[attempt]);
  useEffect(()=>{
    if(lastReload.current===reload)return;
    lastReload.current=reload;
    let live=true;
    request('detail.state',identity(candidate)).then(state=>{
      if(!live)return;
      if(state.progress?.episodeId!==progress?.episodeId)setManualLine(false);
      setDetail(prev=>prev&&{...prev,...state,progress:state.progress});
    }).catch(e=>{if(live)setError(errorText(e));});
    return ()=>{live=false;};
  },[candidate,reload]);
  // A favorite update must not reset a manually chosen line or page.
  useEffect(()=>{
    if(!chosen||manualLine)return;
    setSource(chosen.index);
    setPart(Math.floor(chosen.episode/pageSize));
  },[detail?.sources,progress?.episodeId,manualLine]);

  function play(episodeId?:string) {
    if(!canPlay||inFlight.current.play)return;
    inFlight.current.play=true;
    setPlaying(true);setError('');setPanel(undefined);
    // Normal resume omits both IDs. Explicit line or episode choices must reach the native player.
    const explicit=line&&(episodeId!==undefined||manualLine)?{sourceId:line.id,episodeId}:undefined;
    const params={...identity(current),...explicit};
    const searchSources=choices.length?playbackChoices(current,choices,params):undefined;
    request('playback.open',{...params,searchSources})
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
    {preview&&<>
      <Action primary label={playLabel} disabled={!canPlay} onPress={()=>play()}/>
      <Action label="查看详情" onPress={()=>preview({...candidate,searchSources:choices})}/>
    </>}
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
    {!preview&&<Action label="设置" plain onPress={()=>setPanel('播放设置')} style={phone?s.grow:undefined}>
      <View style={[s.center,{gap:6,flexDirection:phone?'column':'row'}]}>
        <Icon name="tune"/><Text style={{fontSize:phone?13:16,color:c.ink}}>{phone?'设置':'播放设置'}</Text>
      </View>
    </Action>}
  </View>;
  const status=<>
    {loading&&<ActivityIndicator color={c.accent}/>}
    {!!error&&<View style={s.stack}><Note error>{error}</Note>
      {!detail&&<Action label="重试" onPress={()=>retry(n=>n+1)}/>}</View>}
  </>;
  const site=current.subtitle||candidate.subtitle;
  const options=<View>
    {(choices.length>1||!!site)&&<Line icon="layers" label={phone||choices.length<=1?'播放来源':'切换来源'} disabled={controlsDisabled}
      value={site} onPress={choices.length>1?()=>setPanel('切换来源'):undefined}/>}
    {line&&detail&&<Line icon="tune" label="播放线路" disabled={controlsDisabled}
      value={line.name||'线路 '+(source+1)} onPress={detail.sources.length>1?()=>setPanel('播放线路'):undefined}/>}
    {split&&!tv&&<PlaybackOptions compact settings={settings} onSettings={onSettings}/>}
  </View>;
  function episodes(full:boolean,downloadMode=false) {
    if(!detail)return null;
    const watching=active?.name||progress?.episodeName;
    return <View style={{gap:6}}>
      <View style={s.row}>
        <View style={s.grow}>
          {full&&panel?<Note>{'共 '+all.length+' 集'+(watching?' · 上次观看 '+watching:'')}</Note>:<Title small>选集</Title>}
        </View>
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
    {(panel==='切换来源'||panel==='播放线路')&&<SourcePicker video={candidate} detail={detail} choices={choices} index={source} apply={switchSource}/>}
  </Sheet>;
  if(preview)return <ScrollView contentContainerStyle={s.page}>
    {labels}{status}{actions}{options}{episodes(true)}{overlays}
  </ScrollView>;
  const controls=<>{episodes(!phone)}{options}</>;
  const info=<View style={{paddingHorizontal:tv?32:split?24:18,gap:14,paddingVertical:16}}>
    {labels}{status}{actions}{!split&&controls}
  </View>;
  const cover=<Cover video={{...current,positionMs:position,durationMs:progress?.durationMs??current.durationMs??candidate.durationMs}}
    label={playLabel} disabled={!canPlay} opening={playing} play={()=>play()} onBack={onBack}/>;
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
        {controls}
      </ScrollView>
    </TVFocusGuideView>}
    {overlays}
  </TVFocusGuideView>;
}
