import React, {useEffect, useRef, useState} from 'react';
import {ActivityIndicator, FlatList, Keyboard, Modal, Pressable, ScrollView, StyleSheet, Text, TVFocusGuideView, View} from 'react-native';
import {identity, request} from './client';
import type {Video, Detail, Search} from './client';
import {Action, Fade, Field, Icon, Note, Poster, styles as s, Title, useDesign} from './ui';
import {errorText} from './Browse';

const pageSize=50;
const keyboard=['ABCDEF','GHIJKL','MNOPQR','STUVWX','YZ0123','456789'];

function Sheet({title,close,children}:{title:string;close:()=>void;children:React.ReactNode}) {
  const {c,reduce}=useDesign();
  return <Modal transparent animationType={reduce?'none':'slide'} onRequestClose={close}>
    <View style={[s.grow,{justifyContent:'flex-end'}]}>
      <Pressable accessibilityLabel="关闭面板" accessibilityRole="button" onPress={close}
        style={[StyleSheet.absoluteFill,{backgroundColor:'#18131650'}]}/>
      <View accessibilityViewIsModal style={{maxHeight:'55%',backgroundColor:c.paper,borderTopLeftRadius:22,
        borderTopRightRadius:22,paddingHorizontal:16,paddingTop:8}}>
        <View style={s.row}>
          <View style={s.grow}><Title small>{title}</Title></View>
          <Action plain label="关闭" onPress={close}><Text style={{color:c.ink,fontSize:26}}>×</Text></Action>
        </View>
        <ScrollView contentContainerStyle={s.page}>{children}</ScrollView>
      </View>
    </View>
  </Modal>;
}

function sameVideo(a:Video,b:Video) {
  return a.siteKey===b.siteKey && a.vodId===b.vodId && a.cid===b.cid;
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
  onSaved?:()=>void;
  reload?:number;
};

export function SearchPage({open,external,results,onBackRequest,onSaved,reload}:SearchProps) {
  const {c,tv,wide}=useDesign();
  const [word,setWord]=useState(external);
  const [recent,setRecent]=useState<string[]>([]);
  const [snapshot,setSnapshot]=useState<Search|null>(null);
  const [selected,setSelected]=useState('');
  const [sourcesFor,setSourcesFor]=useState('');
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
    setSelected('');setSnapshot(null);setSourcesFor('');
  }
  function submit(term:string) {
    const keyword=term.trim();
    if(!keyword||keyword===submitting.current)return;
    Keyboard.dismiss();
    cancel();
    const current=sequence.current;
    submitting.current=keyword;
    setWord(keyword);setEditing(false);setBusy(true);setError('');
    setSelected('');setSnapshot(null);setSourcesFor('');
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

  const items=snapshot?.items??[];
  const preview=items.find(v=>v.id===selected)??items[0];
  const sheet=items.find(v=>v.id===sourcesFor);
  const pending=busy||!!(snapshot&&!snapshot.completed);
  const canSubmit=!!word.trim()&&(!pending||word.trim()!==snapshot?.keyword);
  const recentSearches=!!recent.length&&<View style={s.stack}>
    <View style={[s.row,{justifyContent:'space-between'}]}>
      <Title small>最近搜索</Title>
      <Action plain label="清空记录" onPress={()=>request('search.history.clear').then(()=>setRecent([])).catch(e=>setError(errorText(e)))}/>
    </View>
    <View style={s.flow}>{recent.slice(0,12).map(item=><Action key={item} label={item} onPress={()=>submit(item)}/>)}</View>
  </View>;
  const keys=tv&&<TVFocusGuideView autoFocus style={{width:'100%',maxWidth:350,gap:5}}>
    {keyboard.map(row=><View key={row} style={{flexDirection:'row',gap:5}}>
      {[...row].map(ch=><Action key={ch} style={s.grow} label={ch} preferred={ch==='A'} onPress={()=>change(word+ch)}/>)}
    </View>)}
    <View style={s.row}>
      <Action style={s.grow} label="删除" disabled={!word} onPress={()=>change(Array.from(word).slice(0,-1).join(''))}/>
      <Action style={s.grow} label="清空" disabled={!word} onPress={()=>change('')}/>
      <Action style={s.grow} label="搜索" primary disabled={!canSubmit} onPress={()=>submit(word)}/>
    </View>
  </TVFocusGuideView>;
  return <View style={[s.grow,s.stack]}>
    <View style={s.row}>
      {tv&&!editing?<View style={[s.grow,s.row]}>
        <Icon name="search" color={c.accent}/>
        <Text numberOfLines={1} style={[s.grow,s.label,{color:c.ink}]}>{word}</Text>
        <Action label="修改关键词" onPress={()=>change(word)}/>
      </View>:<>
        <View style={s.grow}>
          <Field accessibilityLabel="搜索片名" placeholder="电影、剧集、动漫" maxLength={128}
            value={word} onChangeText={change} autoFocus={!tv} returnKeyType="search"
            onSubmitEditing={()=>submit(word)} style={{paddingRight:!tv&&word?48:16}}/>
          {!tv&&!!word&&<Action label="清空" plain style={{position:'absolute',right:2,top:1}} onPress={()=>change('')}>
            <Text style={{fontSize:22,color:c.faint}}>×</Text>
          </Action>}
        </View>
        {!tv&&<Action label="搜索" primary disabled={!canSubmit} onPress={()=>submit(word)}/>}
      </>}
    </View>
    {!!error&&<View style={s.flow}><Note error>{error}</Note>
      {!editing&&<Action label="重新搜索" onPress={()=>submit(word)}/>}</View>}
    {editing?<ScrollView contentContainerStyle={[s.page,tv&&wide&&{flexDirection:'row',gap:36}]} keyboardShouldPersistTaps="handled">
      {keys}
      <View style={tv&&wide?s.grow:undefined}>{recentSearches}</View>
    </ScrollView>:<View style={[s.grow,{gap:24,flexDirection:wide?'row':'column'}]}>
      <TVFocusGuideView autoFocus={tv} style={[s.grow,s.stack,wide&&{flex:0.78}]}>
        <View style={[s.row,{minHeight:24}]}>
          {pending&&<ActivityIndicator color={c.accent}/>}
          <Note>{pending?'正在搜索':'共 '+items.length+' 部'}{pending&&snapshot?' · '+snapshot.progress.finished+' / '+snapshot.progress.total:''}</Note>
        </View>
        {snapshot?.completed&&!items.length&&<Note>没有找到相关影片，请换个关键词或检查订阅。</Note>}
        <FlatList style={s.grow} keyboardShouldPersistTaps="handled" data={items} keyExtractor={item=>item.id}
          contentContainerStyle={{paddingBottom:28,gap:6}} renderItem={({item,index})=>{
            const count=item.searchSources?.length||1;
            return <View style={[s.row,{gap:4}]}>
              <Action label={item.title} style={s.grow} preferred={tv&&index===0&&!selected}
                onFocus={tv?()=>setSelected(item.id):undefined} selected={wide&&item.id===preview?.id}
                onPress={()=>wide&&!tv?setSelected(item.id):open(item)}>
                <View style={[s.row,{width:'100%',padding:6}]}>
                  <Poster video={item} width={tv?70:56}/>
                  <View style={[s.grow,{gap:6}]}>
                    <Text style={[s.label,{color:c.ink,fontSize:tv?19:16}]} numberOfLines={2}>{item.title}</Text>
                    <Text style={[s.caption,{color:c.faint}]} numberOfLines={1}>
                      {[item.remark,wide||count===1?count+' 个来源':''].filter(Boolean).join(' · ')}
                    </Text>
                  </View>
                </View>
              </Action>
              {!tv&&!wide&&count>1&&<Action label={count+' 个来源'} onPress={()=>setSourcesFor(item.id)}/>}
            </View>;
          }}/>
      </TVFocusGuideView>
      {wide&&preview&&<View style={[s.grow,{borderLeftWidth:1,borderColor:c.line,paddingLeft:24}]}>
        {tv?<ScrollView contentContainerStyle={s.page}>
          <Poster video={preview} width={134} badge/>
          <Title>{preview.title}</Title>
          {!!preview.content&&<Text style={{fontSize:17,lineHeight:26,color:c.faint}} numberOfLines={5}>{preview.content}</Text>}
          <Action primary label="查看详情" onPress={()=>open(preview)}/>
        </ScrollView>:<Watch key={preview.id} video={preview} preview={open} onSaved={onSaved} reload={reload}/>}
      </View>}
    </View>}
    {sheet&&<Sheet title={sheet.title} close={()=>setSourcesFor('')}>
      {sheet.searchSources?.map((v,i)=><Action key={v.id} label={v.subtitle||'来源 '+(i+1)} onPress={()=>{
        setSourcesFor('');open({...v,searchSources:sheet.searchSources});
      }}>
        <View style={[s.row,{width:'100%',paddingVertical:10}]}>
          <Text style={[s.grow,s.label,{color:c.ink}]}>{v.subtitle||'来源 '+(i+1)}</Text>
          <Note>{v.remark}</Note><Icon name="chevron" color={c.faint} size={18}/>
        </View>
      </Action>)}
    </Sheet>}
  </View>;
}

function Cover({video,label,play,disabled}:{video:Video;label:string;play:()=>void;disabled:boolean}) {
  const {c,height}=useDesign();
  const [width,setWidth]=useState(0);
  return <View style={s.center} onLayout={e=>setWidth(Math.min(e.nativeEvent.layout.width-4,height*.4*16/9))}>
    {width>0&&<Action label={label} disabled={disabled} onPress={play}>
      <Poster video={video} width={width} landscape/>
      <View style={[s.center,StyleSheet.absoluteFill,{backgroundColor:'#19151845',borderRadius:8}]}>
        <View style={[s.row,{paddingVertical:12,paddingHorizontal:22,borderRadius:30,backgroundColor:c.accent}]}>
          <Icon name="play" color={c.onAccent} size={21}/>
          <Text style={[s.label,{color:c.onAccent}]}>{label}</Text>
        </View>
      </View>
    </Action>}
  </View>;
}

type WatchProps={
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

export function Watch({video,onSaved,preview,reload}:WatchProps) {
  const {c,tv,wide,width}=useDesign();
  const [candidate,setCandidate]=useState(video);
  const [detail,setDetail]=useState<Detail>();
  const [source,setSource]=useState(0);
  const [reversed,setReversed]=useState(false);
  const [part,setPart]=useState(0);
  const [chosen,setChosen]=useState<{sourceId:string;episodeId:string}>();
  const [error,setError]=useState('');
  const [loading,setLoading]=useState(true);
  const [saving,setSaving]=useState(false);
  const [playing,setPlaying]=useState(false);
  const [expanded,setExpanded]=useState(false);
  const [showAll,setShowAll]=useState(false);
  const [tab,setTab]=useState('选集');
  const [attempt,retry]=useState(0);
  const inFlight=useRef({play:false,save:false});
  const lastReload=useRef(reload);
  const current=detail?.video??candidate;
  const line=detail?.sources[source];
  const all=line?.episodes??[];
  const groups=Math.ceil(all.length/pageSize);
  const page=all.slice(part*pageSize,(part+1)*pageSize);
  if(reversed)page.reverse();
  const choices=video.searchSources??[];
  const split=wide||(tv&&width>=680);
  const phone=!split&&!tv&&!preview;
  const position=detail?.progress?.positionMs??current.positionMs??candidate.positionMs??0;
  const resume=position>0||!!chosen;
  const playLabel=playing?'正在打开':resume?'继续观看':'播放';
  const canPlay=!loading&&!playing&&!!(detail||choices.length>1);

  useEffect(()=>{
    let live=true;
    setError('');setLoading(true);setDetail(undefined);setExpanded(false);
    setSource(0);setPart(0);setReversed(false);setChosen(undefined);
    request('detail.load',identity(candidate)).then(value=>{if(live)setDetail(value);})
      .catch(e=>{if(live)setError(errorText(e));})
      .finally(()=>{if(live)setLoading(false);});
    return ()=>{live=false;};
  },[candidate,attempt]);
  useEffect(()=>{
    if(lastReload.current===reload)return;
    lastReload.current=reload;
    let live=true;
    request('detail.state',identity(candidate)).then(({favorite,progress})=>{
      if(live)setDetail(prev=>prev&&{...prev,favorite,progress});
    }).catch(e=>{if(live)setError(errorText(e));});
    return ()=>{live=false;};
  },[candidate,reload]);
  // A favorite change or another position update must not move a manually opened line or page.
  useEffect(()=>{
    const match=detail?.progress&&lastEpisode(detail.sources,detail.progress);
    if(!detail||!match){setChosen(undefined);return;}
    const target=detail.sources[match.index];
    setSource(match.index);
    setPart(Math.floor(match.episode/pageSize));
    setChosen({sourceId:target.id,episodeId:target.episodes[match.episode].id});
  },[detail?.sources,detail?.progress?.episodeId]);
  useEffect(()=>{if(!phone)setShowAll(false);},[phone]);

  function play(episodeId?:string) {
    if(!canPlay||inFlight.current.play)return;
    inFlight.current.play=true;
    setPlaying(true);setError('');setShowAll(false);
    // Omit both IDs on resume so the native player can restore the saved line and episode.
    const explicit=episodeId!==undefined&&line?{sourceId:line.id,episodeId}:undefined;
    const params={...identity(current),...explicit};
    const searchSources=choices.length?playbackChoices(current,choices,params):undefined;
    request('playback.open',{...params,searchSources})
      .then(()=>{if(explicit)setChosen(explicit);})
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
  function chosenPart(index:number) {
    const target=detail?.sources[index];
    if(!chosen||!target||target.id!==chosen.sourceId)return;
    const ep=target.episodes.findIndex(v=>v.id===chosen.episodeId);
    if(ep>=0)return Math.floor(ep/pageSize);
  }
  function selectLine(index:number) {
    setSource(index);
    const count=detail?.sources[index]?.episodes.length??0;
    setPart(chosenPart(index)??(reversed&&count?Math.ceil(count/pageSize)-1:0));
  }
  function reverse() {
    setReversed(!reversed);
    setPart(chosenPart(source)??(reversed?0:groups-1));
  }

  const metadata=[current.subtitle,current.remark].filter(Boolean).join(' · ');
  const favoriteLabel=saving?'保存中':detail?.favorite?'已收藏':'收藏';
  const heading=<View style={{gap:6}}>
    <Title>{current.title}</Title>
    {!!metadata&&<Note>{metadata}</Note>}
  </View>;
  const favorite=detail&&<Action label={favoriteLabel} selected={detail.favorite} disabled={saving} onPress={save}>
    <View style={[s.row,{gap:6,paddingHorizontal:10}]}>
      <Icon name={detail.favorite?'favoriteFilled':'favorite'} size={20} color={detail.favorite?c.accent:c.ink}/>
      <Text style={{fontSize:16,color:detail.favorite?c.accent:c.ink}}>{favoriteLabel}</Text>
    </View>
  </Action>;
  const actions=<View style={s.flow}>
    <Action primary preferred={tv} label={playLabel} disabled={!canPlay} onPress={()=>play()}>
      <View style={[s.row,{paddingHorizontal:18}]}>
        <Icon name="play" color={c.onAccent} size={20}/>
        <Text style={[s.label,{color:c.onAccent}]}>{playLabel}</Text>
      </View>
    </Action>
    {favorite}
    {preview&&<Action label="查看详情" onPress={()=>preview({...candidate,searchSources:choices})}/>}
  </View>;
  const description=!!current.content&&<View>
    <Text style={{color:c.faint,lineHeight:25,fontSize:tv?17:16}} numberOfLines={expanded?undefined:4}>{current.content}</Text>
    {current.content.length>80&&<Action plain label={expanded?'收起':'展开简介'} onPress={()=>setExpanded(!expanded)}/>}
  </View>;
  const alternate=choices.length>1&&<View style={s.stack}>
    <Title small>来源 · {choices.length}</Title>
    <View style={s.flow}>{choices.map((v,i)=><Action key={v.id} label={v.subtitle||'来源 '+(i+1)}
      selected={sameVideo(candidate,v)} disabled={playing||saving} onPress={()=>{
        if(!sameVideo(candidate,v)){setCandidate(v);setTab('选集');}
      }}/>)}</View>
  </View>;
  const lines=detail&&detail.sources.length>1&&<View style={s.flow}>
    {detail.sources.map((item,i)=><Action key={item.id+'-'+i} label={item.name||'线路 '+(i+1)}
      selected={source===i} onPress={()=>selectLine(i)}/>)}
  </View>;
  const order=all.length>1&&<Action label={reversed?'正序':'倒序'} plain onPress={reverse}/>;
  const episodeTitle='选集'+(all.length?' · 共 '+all.length+' 集':'');
  function grid(limit?:number) {
    const selected=chosen&&chosen.sourceId===line?.id?page.findIndex(ep=>ep.id===chosen.episodeId):-1;
    const start=limit?Math.max(0,Math.min(selected-2,page.length-limit)):0;
    return <View style={s.flow}>{page.slice(start,limit?start+limit:undefined).map((ep,i)=>{
      const index=part*pageSize+(reversed?page.length-1-start-i:start+i);
      const active=chosen?.sourceId===line?.id&&chosen?.episodeId===ep.id;
      return <Action key={ep.id+'-'+index} disabled={playing} selected={active} label={ep.name||'第 '+(index+1)+' 集'}
        onPress={()=>play(ep.id)} style={{minWidth:60,maxWidth:'100%'}}/>;
    })}</View>;
  }
  function episodes(full=!phone) {
    return detail&&<View style={s.stack}>
      <View style={[s.row,{justifyContent:'space-between'}]}>
        <View style={s.grow}><Title small>{episodeTitle}</Title></View>
        {order}
        {!full&&all.length>6&&<Action plain label="全部" onPress={()=>{
          setPart(chosenPart(source)??part);setShowAll(true);
        }}/>}
      </View>
      {lines}
      {!all.length&&<Note>当前线路没有可选剧集</Note>}
      {full&&groups>1&&<View style={s.flow}>{Array.from({length:groups},(_,i)=>{
        const n=reversed?groups-1-i:i;
        return <Action key={n} label={(n*pageSize+1)+'–'+Math.min(all.length,(n+1)*pageSize)}
          selected={n===part} onPress={()=>setPart(n)}/>;
      })}</View>}
      {grid(full?undefined:6)}
    </View>;
  }
  const status=<>
    {loading&&<ActivityIndicator color={c.accent}/>}
    {!!error&&<View style={s.flow}><Note error>{error}</Note>
      {!detail&&<Action label="重试" onPress={()=>retry(n=>n+1)}/>}</View>}
  </>;
  const info=<View style={[s.row,{alignItems:'flex-start',gap:18}]}>
    <Poster video={current} width={tv?Math.min(160,width*.16):92} badge/>
    <View style={[s.grow,s.stack]}>{heading}{actions}</View>
  </View>;

  if(preview)return <ScrollView contentContainerStyle={s.page}>
    {info}{status}{description}{alternate}{episodes()}
  </ScrollView>;
  if(tv)return <TVFocusGuideView autoFocus style={[s.grow,split&&{flexDirection:'row',gap:28}]}>
    <ScrollView style={s.grow} contentContainerStyle={s.page}>
      {info}{status}{description}{alternate}{!split&&episodes()}
    </ScrollView>
    {split&&<TVFocusGuideView autoFocus style={{flex:0.8}}>
      <ScrollView contentContainerStyle={s.page}>{episodes()}</ScrollView>
    </TVFocusGuideView>}
  </TVFocusGuideView>;

  const tabs=['选集',...(current.content?['简介']:[]),...(alternate?['来源']:[])];
  const selectedTab=tabs.includes(tab)?tab:'选集';
  return <View style={[s.grow,split&&{flexDirection:'row',gap:26}]}>
    <View style={[s.grow,s.stack]}>
      <Cover video={{...current,positionMs:position,durationMs:detail?.progress?.durationMs??current.durationMs??candidate.durationMs}}
        label={playLabel} disabled={!canPlay} play={()=>play()}/>
      <ScrollView contentContainerStyle={s.page}>
        <View style={s.row}><View style={s.grow}>{heading}</View>{favorite}</View>
        {status}
        {phone&&<>{alternate}{episodes()}{description}</>}
      </ScrollView>
    </View>
    {split&&<View style={{width:Math.min(460,width*.4),borderLeftWidth:1,borderColor:c.line,paddingLeft:20}}>
      {tabs.length>1&&<View style={[s.flow,{paddingBottom:12}]}>
        {tabs.map(t=><Action key={t} label={t} plain selected={t===selectedTab} onPress={()=>setTab(t)}/>)}
      </View>}
      <ScrollView key={selectedTab} contentContainerStyle={s.page}>
        <Fade>{selectedTab==='简介'?description:selectedTab==='来源'?alternate:episodes()}</Fade>
      </ScrollView>
    </View>}
    {showAll&&phone&&<Sheet title={current.title} close={()=>setShowAll(false)}>{episodes(true)}</Sheet>}
  </View>;
}
