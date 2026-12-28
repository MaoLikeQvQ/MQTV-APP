import React, {useEffect, useRef, useState} from 'react';
import {ActivityIndicator, FlatList, ScrollView, Text, View, useWindowDimensions} from 'react-native';
import {identity, request} from './client';
import type {Bootstrap, Item, Listing, Video} from './client';
import {Action, Fade, Icon, Mark, Note, Poster, styles as s, Title, useDesign} from './ui';

export type Page = 'home'|'recent'|'favorites'|'my'|'search'|'subscriptions'|'preferences'|'live';
export type Navigate = (page:Page)=>void;
type Open = (video:Video)=>void;
export const errorText=(error:unknown)=>error instanceof Error ? error.message : '暂时无法加载，请重试';

function useResume(onError:(error:string)=>void) {
  const [pending,setPending]=useState<string>();
  const opening=useRef(false);
  const start=(video:Video)=>{
    if(opening.current)return;
    opening.current=true;
    onError('');setPending(video.id);
    // An omitted source and episode lets the player restore both from the saved history.
    request('playback.open',identity(video)).catch(e=>onError(errorText(e))).finally(()=>{
      opening.current=false;
      setPending(undefined);
    });
  };
  return {pending,start};
}

function Progress({video}:{video:Video}) {
  const minutes=Math.floor((video.positionMs??0)/60000);
  const {c}=useDesign();
  return <Text numberOfLines={1} style={{color:c.faint,fontSize:13}}>
    {[video.remark,minutes>0?'已看 '+minutes+' 分钟':video.subtitle].filter(Boolean).join(' · ')}
  </Text>;
}

function Grid({videos,open,more,header,empty,onEnd,onRefresh,refreshing=false,scrollTop=0,channel='',offsets}:{
  videos:Video[]; open:Open; more?:boolean; header?:React.ReactElement; empty?:string; onEnd?:()=>void;
  onRefresh?:()=>void; refreshing?:boolean; scrollTop?:number; channel?:string; offsets?:Map<string,number>;
}) {
  const {c,tv,width,reduce}=useDesign();
  const [inner,setInner]=useState(0);
  const {fontScale}=useWindowDimensions();
  const gap=tv?14:6;
  const limit=tv?6:width<600?3:width<840?4:width<1200?6:8;
  const cols=Math.max(1,Math.min(limit,Math.floor((inner+gap)/((tv?126:92)*Math.max(1,fontScale)+gap))));
  const card=Math.max(40,Math.floor((inner-gap*(cols-1))/cols));
  const grid=useRef<FlatList<Video>>(null);
  const top=useRef(scrollTop);
  const restore=useRef(offsets?.get(channel)??0);
  useEffect(()=>{
    if(top.current===scrollTop)return;
    top.current=scrollTop;restore.current=0;
    grid.current?.scrollToOffset({offset:0,animated:!reduce});
  },[scrollTop,reduce]);
  return <View style={[s.grow,{width:'100%',maxWidth:1440,alignSelf:'center'}]}
    onLayout={e=>{if(e.nativeEvent.layout.width>0)setInner(e.nativeEvent.layout.width);}}>
    {!!inner&&<FlatList key={cols} ref={grid} data={videos} numColumns={cols}
      keyboardShouldPersistTaps="handled" keyExtractor={item=>item.id}
      ListHeaderComponent={header} ListEmptyComponent={empty?<Note>{empty}</Note>:null}
      onScroll={e=>{if(offsets)offsets.set(channel,Math.max(0,e.nativeEvent.contentOffset.y));}} scrollEventThrottle={80}
      onContentSizeChange={(_,height)=>{
        if(restore.current>0 && videos.length && height>restore.current) {
          grid.current?.scrollToOffset({offset:restore.current,animated:false});restore.current=0;
        }
      }}
      refreshing={refreshing} onRefresh={!tv?onRefresh:undefined}
      onEndReached={!tv&&more?onEnd:undefined} onEndReachedThreshold={0.4}
      ListFooterComponent={more&&onEnd?<Action plain label="加载更多" onPress={onEnd}/>:null}
      contentContainerStyle={{paddingBottom:30}} showsVerticalScrollIndicator={false}
      renderItem={({item,index})=><Action label={item.title} onPress={()=>open(item)}
        style={{width:card,marginRight:(index+1)%cols===0?0:gap,marginBottom:tv?14:11}}>
        <View style={{width:card-4,gap:6,paddingBottom:4}}>
          <Poster video={item} width={card-4} badge/>
          <Text numberOfLines={1} style={{fontSize:tv?16:14,fontWeight:'500',color:c.ink}}>{item.title}</Text>
        </View>
      </Action>}/>}
  </View>;
}

function Tabs({items,selected,onSelect}:{items:Item[];selected:string;onSelect:(id:string)=>void}) {
  const {c,tv}=useDesign();
  return <ScrollView horizontal showsHorizontalScrollIndicator={false} style={{flexGrow:0}}
    contentContainerStyle={{gap:tv?14:6,paddingBottom:2}}>
    {items.map(item=>{
      const active=item.id===selected;
      return <Action key={item.id} plain label={item.name} onPress={()=>onSelect(item.id)}>
        <View style={[s.center,{paddingHorizontal:8,height:43}]}>
          <Text style={{color:active?c.accent:c.faint,fontSize:tv?18:16,fontWeight:active?'700':'400'}}>{item.name}</Text>
          {active&&<View style={{position:'absolute',bottom:0,borderRadius:2,height:3,width:24,backgroundColor:c.accent}}/>}
        </View>
      </Action>;
    })}
  </ScrollView>;
}

export function Welcome({go}:{go:Navigate}) {
  const {tv,wide,c}=useDesign();
  const [error,setError]=useState('');
  return <ScrollView contentContainerStyle={[s.page,s.center]}>
    <View style={[s.center,{width:'100%',flexDirection:wide?'row':'column',gap:wide?58:26}]}>
      <Mark size={wide?138:104}/>
      <View style={{gap:10,maxWidth:422,alignItems:wide?'flex-start':'center'}}>
        <Title>添加你的第一份订阅</Title>
        <Text style={[s.caption,{color:c.faint,fontSize:tv?17:15,textAlign:wide?'left':'center'}]}>
          粘贴 TVBox 或 tvadmin 订阅地址，开始浏览影片。
        </Text>
        <View style={[s.flow,{marginTop:14,justifyContent:wide?'flex-start':'center'}]}>
          <Action preferred={tv} primary label="添加订阅" onPress={()=>go('subscriptions')} style={{minWidth:125}}/>
          <Action label="本地播放" onPress={()=>request('platform.open',{target:'files'}).catch(e=>setError(errorText(e)))}/>
        </View>
        {!!error&&<Note error>{error}</Note>}
      </View>
    </View>
  </ScrollView>;
}

function ResumeStrip({videos,go,onError}:{videos:Video[];go:Navigate;onError:(value:string)=>void}) {
  const {c,rail,tv}=useDesign();
  const {start,pending}=useResume(onError);
  const card=(v:Video)=><Action key={v.key??v.id} label={'继续观看 '+v.title} onPress={()=>start(v)}
      style={rail?{width:tv?336:302}:undefined}>
    <View style={[s.row,{width:'100%',backgroundColor:c.surface,borderRadius:10,padding:10,gap:12}]}>
      <Poster video={v} landscape width={rail?100:92}/>
      <View style={[s.grow,{gap:5}]}>
        <Text style={{color:c.ink,fontSize:tv?17:15,fontWeight:'600'}} numberOfLines={1}>{v.title}</Text>
        <Progress video={v}/>
      </View>
      {pending===v.id?<ActivityIndicator color={c.accent}/>:<Icon name="play" color={c.accent}/>}
    </View>
  </Action>;
  return <View style={{marginBottom:14}}>
    <View style={[s.row,{justifyContent:'space-between'}]}>
      <Title small>继续观看</Title>
      <Action label="更多记录" plain onPress={()=>go('recent')}>
        <View style={[s.row,{gap:1}]}><Text style={{fontSize:14,color:c.faint}}>更多记录</Text><Icon name="chevron" color={c.faint} size={17}/></View>
      </Action>
    </View>
    {rail?<ScrollView horizontal contentContainerStyle={{gap:10}} showsHorizontalScrollIndicator={false}>{videos.map(card)}</ScrollView>:card(videos[0])}
  </View>;
}

export function Home({app,open,reload,go,scrollTop,visible}:{app:Bootstrap;open:Open;reload:number;go:Navigate;scrollTop:number;visible:boolean}) {
  const {c}=useDesign();
  const [channels,setChannels]=useState(app.channels);
  const [channel,setChannel]=useState('recommend');
  const [content,setContent]=useState<Listing>({items:[]});
  const [resume,setResume]=useState<Video[]>([]);
  const [error,setError]=useState('');
  const [playError,setPlayError]=useState('');
  const [busy,setBusy]=useState(false);
  const loading=useRef(false);
  const [refreshing,setRefreshing]=useState(false);
  const generation=useRef(0);
  const offsets=useRef(new Map<string,number>());
  // Keep a small per-subscription working set so changing categories can restore scroll offsets.
  const pages=useRef(new Map<string,Listing>());
  const configured=app.configured && !!app.config.sites.length;
  const load=(page:number,refresh=false)=>{
    if(loading.current)return;
    const id=++generation.current;
    loading.current=true;setRefreshing(refresh);
    setError('');setBusy(true);
    request('home.load',{channel,page,refresh}).then(value=>{
      if(id!==generation.current)return;
      if(value.channels)setChannels(value.channels);
      const previous=pages.current.get(channel);
      const merged=page===1||!previous?value:
        {...value,items:[...new Map([...previous.items,...value.items].map(item=>[item.id,item])).values()]};
      if(!pages.current.has(channel)&&pages.current.size>=5){
        const first=pages.current.keys().next().value;
        if(first){pages.current.delete(first);offsets.current.delete(first);}
      }
      pages.current.set(channel,merged);setContent(merged);
    }).catch(e=>{if(id===generation.current)setError(errorText(e));})
      .finally(()=>{if(id===generation.current){loading.current=false;setBusy(false);setRefreshing(false);}});
  };
  useEffect(()=>{
    if(configured&&!pages.current.has(channel))load(1);
    return ()=>{generation.current++;loading.current=false;};
  },[channel,configured]);
  useEffect(()=>{
    let live=true;
    if(configured&&visible) request('history.list').then(value=>{
      if(live)setResume(value.items.filter(v=>!!v.positionMs).slice(0,6));
    }).catch(()=>{if(live)setResume([]);});
    return ()=>{live=false;};
  },[reload,configured,visible]);
  if(!app.configured)return <Welcome go={go}/>;
  if(!configured)return <View style={[s.grow,s.center,s.stack]}><Note>{app.error||'当前订阅暂无可用站点'}</Note>
    <Action label="管理订阅" onPress={()=>go('subscriptions')}/></View>;
  return <View style={[s.grow,{gap:8}]}>
    <Tabs items={channels} selected={channel} onSelect={id=>{
      if(id===channel)return;
      setError('');setPlayError('');setBusy(false);setRefreshing(false);setChannel(id);
      setContent(pages.current.get(id)??{items:[]});
    }}/>
    <Fade key={channel} style={s.grow}>
      <Grid videos={content.items} open={open} more={!busy&&!error&&(content.page??1)<(content.pageCount??1)}
        channel={channel} offsets={offsets.current} scrollTop={scrollTop}
        onEnd={()=>{if(visible)load((content.page??1)+1);}} onRefresh={()=>load(1,true)}
        refreshing={refreshing}
        empty={!busy&&!error?'暂无影片，可以切换分类或站点。':''}
        header={<View>
          {channel==='recommend'&&resume.length>0&&<ResumeStrip videos={resume} go={go} onError={setPlayError}/>}
          {busy&&!content.items.length&&<ActivityIndicator style={{margin:12}} color={c.accent}/>}
          {!!playError&&<Note error>{playError}</Note>}
          {!!error&&<View style={s.stack}><Note error>{error}</Note><View style={s.flow}>
            <Action label="重试" onPress={()=>load(1,true)}/><Action label="切换站点" onPress={()=>go('subscriptions')}/></View></View>}
        </View>}/>
    </Fade>
  </View>;
}

export function Library({kind,open,reload,go}:{kind:'favorites'|'recent';open:Open;reload:number;go:Navigate}) {
  const {c,tv,wide}=useDesign();
  const [videos,setVideos]=useState<Video[]>([]);
  const [remove,setRemove]=useState<string>();
  const [preview,setPreview]=useState<Video>();
  const [error,setError]=useState('');
  const [busy,setBusy]=useState(true);
  const {pending,start}=useResume(setError);
  const split=wide&&!tv;
  useEffect(()=>{
    let live=true;
    request(kind==='recent'?'history.list':'favorites.list').then(data=>{
      if(!live)return;
      setVideos(data.items);
      setPreview(old=>data.items.find(v=>v.id===old?.id)??data.items[0]);
    }).catch(e=>{if(live)setError(errorText(e));}).finally(()=>{if(live)setBusy(false);});
    return ()=>{live=false;};
  },[kind,reload]);
  if(busy)return <ActivityIndicator color={c.accent}/>;
  if(!videos.length)return <View style={[s.grow,s.center,s.stack]}>
    <Icon name={kind==='recent'?'history':'favorite'} size={54} color={c.faint}/>
    <Note error={!!error}>{error||(kind==='recent'?'暂无观看记录':'还没有收藏影片')}</Note>
    <Action primary label="去首页" onPress={()=>go('home')}/></View>;
  return <View style={[s.grow,{gap:24,flexDirection:'row'}]}>
    <View style={s.grow}>
      {!!error&&<Note error>{error}</Note>}
      {kind==='favorites'?<Grid videos={videos} open={split?setPreview:open}/>:
        <FlatList data={videos} keyExtractor={v=>v.key??v.id} contentContainerStyle={[s.page,{gap:12}]}
          renderItem={({item})=><View style={[s.row,{gap:4}]}>
            <Action style={s.grow} selected={split&&preview?.id===item.id} label={tv?'续看 '+item.title:item.title}
              onPress={()=>tv?start(item):split?setPreview(item):open(item)}>
              <View style={[s.row,{width:'100%',padding:split?6:0}]}>
                <Poster video={item} width={split||tv?128:88} landscape/>
                <View style={[s.grow,{gap:5}]}><Text style={[s.label,{color:c.ink}]} numberOfLines={2}>{item.title}</Text>
                  <Progress video={item}/></View>
              </View>
            </Action>
            {!tv&&<Action label={'继续观看 '+item.title} plain onPress={()=>start(item)}>
              {pending===item.id?<ActivityIndicator color={c.accent}/>:<Icon name="play" color={c.accent}/>}
            </Action>}
            <Action label={remove===item.key?'确认移除':'移除'} plain danger={remove===item.key} onPress={()=>{
              if(remove!==item.key){setRemove(item.key);return;}
              request('history.delete',{key:item.key,cid:item.cid}).then(data=>{
                setVideos(data.items);setRemove(undefined);
                if(preview?.key===item.key)setPreview(data.items[0]);
              }).catch(e=>setError(errorText(e)));
            }}/>
          </View>}/>}
    </View>
    {split&&preview&&<ScrollView style={{flexGrow:0,width:248}} contentContainerStyle={s.stack}>
      <Poster video={preview} width={240} landscape/>
      <Title small>{preview.title}</Title>
      <Progress video={preview}/>
      {!!preview.content&&<Note>{preview.content}</Note>}
      {kind==='recent'&&<Action primary label="继续观看" onPress={()=>start(preview)}/>}
      <Action primary={kind==='favorites'} label="查看详情" onPress={()=>open(preview)}/>
    </ScrollView>}
  </View>;
}
