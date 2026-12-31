import React, {useEffect, useRef, useState} from 'react';
import {ActivityIndicator, FlatList, Modal, Pressable, ScrollView, StyleSheet, View, useWindowDimensions, Text} from 'react-native';
import {cancelPlayback, identity, request} from './client';
import type {Bootstrap, Item, Listing, Video} from './client';
import {Action, Fade, FocusPage, Icon, Mark, Note, Poster, Shade, styles as s, Title, useDesign} from './ui';
import {Hero, phoneHomeHeaderHeight, phoneHomeRowHeight, Progress, ResumeStrip, Section, usePageInset} from './BrowseCards';

export type Page = 'home'|'recent'|'favorites'|'my'|'search'|'subscriptions'|'preferences'|'live';
export type Navigate = (page:Page)=>void;
type Open = (video:Video)=>void;
export const errorText=(error:unknown)=>error instanceof Error ? error.message : '暂时无法加载，请重试';

export function useResume(onError:(error:string)=>void,open:Open) {
  const {tv}=useDesign();
  const [pending,setPending]=useState<string>();
  const opening=useRef<Video|undefined>(undefined);
  const start=(video:Video)=>{
    if(!tv){open({...video,autoPlay:true});return;}
    if(opening.current?.id===video.id)return;
    opening.current=video;
    onError('');setPending(video.id);
    // An omitted source and episode lets the player restore both from the saved history.
    request('playback.open',{...identity(video),resume:true}).catch(e=>{
      if(opening.current===video)onError(errorText(e));
    }).finally(()=>{
      if(opening.current!==video)return;
      opening.current=undefined;
      setPending(undefined);
    });
  };
  return {pending,start};
}

export function Grid({videos,open,more,header,sections,empty,onEnd,onRefresh,refreshing=false,scrollTop=0,channel='',offsets,pageError,
  selection,search,onScrolled,topInset=0}:{
  videos:Video[]; open:Open; more?:boolean; sections?:Listing['sections']; header?:(width:number,showGrid:()=>void)=>React.ReactElement;
  empty?:string; onEnd?:()=>void; selection?:Set<string>; onScrolled?:(value:boolean)=>void; topInset?:number; pageError?:string;
  onRefresh?:()=>void; refreshing?:boolean; scrollTop?:number; channel?:string; offsets?:Map<string,number>;
  search?:{selectedId?:string;onFocus:(id:string)=>void};
}) {
  const {c,tv,rail,reduce}=useDesign();
  const [inner,setInner]=useState(0);
  const pageInset=usePageInset();
  const inset=search?0:pageInset;
  const width=inner-inset*2;
  const {fontScale}=useWindowDimensions();
  const gap=tv?14:rail?10:5;
  const limit=tv?5:!rail&&width<560?3:width<720?4:width<1080?5:6;
  const cols=Math.max(1,Math.min(limit,Math.floor((width+gap)/((tv?126:92)*Math.max(1,fontScale)+gap))));
  const card=Math.max(40,Math.floor((width-gap*(cols-1))/cols));
  const grid=useRef<FlatList<Video>>(null);
  const top=useRef(scrollTop);
  const headerHeight=useRef(0);
  const showGrid=()=>grid.current?.scrollToOffset({
    offset:Math.max(0,headerHeight.current-topInset-48),animated:!reduce
  });
  const restore=useRef(offsets?.get(channel)??0);
  useEffect(()=>{
    if(top.current===scrollTop)return;
    top.current=scrollTop;restore.current=0;
    grid.current?.scrollToOffset({offset:0,animated:!reduce});
  },[scrollTop,reduce]);
  const renderCard=({item,index}:{item:Video;index:number})=><Action key={item.id} label={item.title} onPress={()=>open(item)}
        preferred={tv&&!!search&&index===0&&!search.selectedId}
        onFocus={tv&&search?()=>search.onFocus(item.id):undefined}
        selected={selection?.has(item.id)??(!tv&&search?.selectedId===item.id)}
        style={{width:card,marginLeft:index%cols===0?inset:gap,marginBottom:tv?14:11}}>
        <View style={{width:'100%',gap:6,paddingBottom:4}}>
          <Poster video={item} width="100%" aspectRatio={tv&&!search?1.3:0.74} badge progress={false}/>
          {selection&&<View style={{position:'absolute',right:7,top:7}}><Check active={selection.has(item.id)}/></View>}
          <Text numberOfLines={2} ellipsizeMode="tail" style={{textAlign:'center',fontSize:tv?16:14,fontWeight:'500',color:c.ink}}>
            {item.title}
          </Text>
        </View>
      </Action>;
  return <View style={[s.grow,{width:'100%',maxWidth:1440,alignSelf:'center'}]}
    onLayout={e=>{if(e.nativeEvent.layout.width>0)setInner(e.nativeEvent.layout.width);}}>
    {width>0&&<FlatList key={cols} ref={grid} data={videos} numColumns={cols} extraData={selection??search?.selectedId}
      keyboardShouldPersistTaps="handled" keyExtractor={item=>item.id}
      ListHeaderComponent={header?<View onLayout={e=>{headerHeight.current=e.nativeEvent.layout.height;}}>
        {header(inner,showGrid)}</View>:null}
      ListEmptyComponent={empty?<View style={{paddingHorizontal:inset}}><Note>{empty}</Note></View>:null}
      onScroll={e=>{
        const offset=Math.max(0,e.nativeEvent.contentOffset.y);
        offsets?.set(channel,offset);
        onScrolled?.(offset>20);
      }} scrollEventThrottle={64}
      onContentSizeChange={(_,height)=>{
        if(restore.current>0 && videos.length && height>restore.current) {
          grid.current?.scrollToOffset({offset:restore.current,animated:false});restore.current=0;
        }
      }}
      refreshing={refreshing} onRefresh={!tv?onRefresh:undefined} progressViewOffset={topInset}
      onEndReached={!tv&&more?onEnd:undefined} onEndReachedThreshold={0.4}
      ListFooterComponent={sections?.length?<View>
        {sections.map(section=><View key={section.title}>
          <View style={{paddingHorizontal:inset}}><Section title={section.title}/></View>
          <View style={{flexDirection:'row',flexWrap:'wrap'}}>
            {section.items.slice(0,cols*2).map((item,index)=>renderCard({item,index}))}
          </View>
        </View>)}
      </View>:pageError&&onEnd?<View style={{marginHorizontal:inset}}>
        <Note error>{pageError}</Note><Action plain label="重试" onPress={onEnd}/>
      </View>:more&&onEnd?<Action plain label="加载更多" onPress={onEnd}/>:null}
      contentContainerStyle={{paddingBottom:30}} showsVerticalScrollIndicator={false}
      renderItem={renderCard}/>}
  </View>;
}

function Check({active}:{active:boolean}) {
  const {c}=useDesign();
  return <View style={[s.center,{width:23,height:23,borderColor:active?c.accent:c.onMedia,
    borderWidth:1.5,backgroundColor:active?c.accent:c.overlay}]}>
    {active&&<Icon name="check" size={17} color={c.onAccent}/>}
  </View>;
}

function Tabs({items,selected,onSelect,search,filter}:{
  items:Item[];selected:string;onSelect:(id:string)=>void;search:()=>void;filter:()=>void;
}) {
  const {c,rail,wide}=useDesign();
  const inset=usePageInset();
  const tabHeight=rail?48:phoneHomeRowHeight;
  const bar=useRef<ScrollView>(null);
  const positions=useRef(new Map<string,number>());
  useEffect(()=>{
    bar.current?.scrollTo({x:Math.max(0,(positions.current.get(selected)??0)-40),animated:false});
  },[selected]);
  return <View style={[s.row,{paddingHorizontal:inset-6,gap:4,paddingVertical:wide?14:0}]}>
    <ScrollView ref={bar} horizontal showsHorizontalScrollIndicator={false} style={s.grow}
      contentContainerStyle={{gap:rail?22:4,flexGrow:1,justifyContent:rail?'space-between':'flex-start'}}>
      {items.map(item=>{
        const active=item.id===selected;
        return <View key={item.id} onLayout={e=>{positions.current.set(item.id,e.nativeEvent.layout.x);}}>
          <Action plain minHeight={tabHeight} selected={active} label={item.name} onPress={()=>onSelect(item.id)}>
            <View style={[s.center,{paddingHorizontal:rail?4:2,height:tabHeight-4}]}>
              <Text style={{color:active&&rail?c.accent:c.ink,fontSize:rail||active?18:16,
                opacity:active?1:0.84,fontWeight:active?'700':'400'}}>{item.name}</Text>
              {active&&!rail&&<View style={{position:'absolute',bottom:3,height:2,width:20,backgroundColor:c.accent}}/>}
            </View>
          </Action>
        </View>;
      })}
    </ScrollView>
    <Action plain minHeight={tabHeight} label="分类筛选" onPress={filter}><Icon name="tune" size={20}/></Action>
    {rail&&<Action plain label="搜索" onPress={search} style={{width:wide?'26%':54}}>
      <View style={[s.row,{width:'100%',borderBottomWidth:1,borderColor:c.line,paddingVertical:8,paddingLeft:8}]}>
        <Icon name="search" size={19}/>{wide&&<Text style={{color:c.faint,fontSize:15}}>搜索影视</Text>}
      </View>
    </Action>}
  </View>;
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
          支持 TVBox 和 tvadmin 订阅地址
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

function Panel({close,children}:{close:()=>void;children:React.ReactNode}) {
  const {tv,c,reduce}=useDesign();
  return <Modal transparent animationType={reduce?'none':'fade'} onRequestClose={close}>
    <FocusPage visible>
      <View style={[s.grow,{justifyContent:tv?'center':'flex-end',backgroundColor:c.overlay}]}>
        <Pressable accessible={false} focusable={false} onPress={close} style={StyleSheet.absoluteFill}/>
        <View accessibilityViewIsModal style={{alignSelf:'center',maxWidth:660,width:'100%',maxHeight:'78%',
          backgroundColor:c.paper,padding:22}}>
          <ScrollView contentContainerStyle={s.stack}>{children}</ScrollView>
        </View>
      </View>
    </FocusPage>
  </Modal>;
}

export function Home({app,open,reload,go,scrollTop,visible,categoryRequest=0}:{
  app:Bootstrap;open:Open;reload:number;go:Navigate;scrollTop:number;visible:boolean;categoryRequest?:number;
}) {
  const {c,tv,rail}=useDesign();
  const inset=usePageInset();
  const [scrolled,setScrolled]=useState(false);
  const [choosing,setChoosing]=useState(false);
  const lastRequest=useRef(categoryRequest);
  useEffect(()=>{
    if(categoryRequest>lastRequest.current)setChoosing(true);
    lastRequest.current=categoryRequest;
  },[categoryRequest]);
  const [channels,setChannels]=useState(app.channels);
  const [channel,setChannel]=useState('recommend');
  const [content,setContent]=useState<Listing>({items:[]});
  const [resume,setResume]=useState<Video[]>([]);
  const [error,setError]=useState('');
  const [pageError,setPageError]=useState('');
  const [playError,setPlayError]=useState('');
  const [busy,setBusy]=useState(false);
  const loading=useRef(false);
  const [refreshing,setRefreshing]=useState(false);
  const generation=useRef(0);
  const offsets=useRef(new Map<string,number>());
  // Keep a small per-subscription working set so changing categories can restore scroll offsets.
  const pages=useRef(new Map<string,Listing>());
  const homeSite=useRef(app.config.currentHomeKey);
  const configured=app.configured && !!app.config.sites.length;
  const load=(page:number,refresh=false)=>{
    if(loading.current)return;
    const id=++generation.current;
    loading.current=true;setRefreshing(refresh);
    setError('');setPageError('');setBusy(true);
    request('home.load',{channel,page,refresh}).then(value=>{
      if(id!==generation.current)return;
      if(value.homeSiteKey && value.homeSiteKey!==homeSite.current){
        pages.current.clear();
        offsets.current.clear();
        homeSite.current=value.homeSiteKey;
      }
      if(value.channels)setChannels(value.channels);
      const previous=pages.current.get(channel);
      const merged=page===1||!previous?value:
        {...value,expiresAt:previous.expiresAt,items:[...new Map([...previous.items,...value.items].map(item=>[item.id,item])).values()]};
      if(!pages.current.has(channel)&&pages.current.size>=5){
        const first=pages.current.keys().next().value;
        if(first){pages.current.delete(first);offsets.current.delete(first);}
      }
      pages.current.set(channel,merged);setContent(merged);
    }).catch(e=>{
      if(id!==generation.current)return;
      if(page>1)setPageError(errorText(e));
      else setError(errorText(e));
    })
      .finally(()=>{if(id===generation.current){loading.current=false;setBusy(false);setRefreshing(false);}});
  };
  useEffect(()=>{
    return ()=>{generation.current++;loading.current=false;};
  },[channel,configured]);
  useEffect(()=>{
    const page=pages.current.get(channel);
    if(configured&&visible&&(!page||!page.items.length||(page.expiresAt??0)<=Date.now()))load(1);
  },[channel,configured,visible,reload]);
  useEffect(()=>{
    let live=true;
    if(configured&&visible) request('history.list').then(value=>{
      if(live)setResume(value.items.filter(v=>!!v.positionMs).slice(0,6));
    }).catch(()=>{if(live)setResume([]);});
    return ()=>{live=false;};
  },[reload,configured,visible]);
  const {start,pending}=useResume(setPlayError,open);
  const select=(id:string)=>{
    setChoosing(false);
    if(id===channel)return;
    cancelPlayback();
    setError('');setPageError('');setPlayError('');setBusy(false);setRefreshing(false);setChannel(id);
    setScrolled((offsets.current.get(id)??0)>20);
    setContent(pages.current.get(id)??{items:[]});
  };
  const recommended=channel==='recommend';
  const featured=recommended&&content.items.length>0;
  const gridItems=featured?content.items.slice(1):content.items;
  const tablet=rail&&!tv;
  const navHeight=tv?66:rail?0:phoneHomeRowHeight;
  const topInset=tv||rail?navHeight:phoneHomeHeaderHeight;
  const tabs=<Tabs items={channels} selected={channel} onSelect={select}
    search={()=>go('search')} filter={()=>setChoosing(true)}/>;
  const panel=choosing&&visible?<Panel close={()=>setChoosing(false)}>
    <View style={[s.row,{justifyContent:'space-between'}]}>
      <Title>分类</Title>
      <Action plain label="关闭" onPress={()=>setChoosing(false)}><Icon name="close"/></Action>
    </View>
    {!!channels.length&&<View style={s.flow}>
      {channels.map(item=><Action key={item.id} label={item.name} selected={channel===item.id}
        preferred={channel===item.id} onPress={()=>select(item.id)}/>)}
    </View>}
    <Action plain label="切换站点" onPress={()=>{setChoosing(false);go('subscriptions');}}>
      <View style={[s.row,{width:'100%'}]}>
        <Icon name="layers" color={c.accent}/>
        <Text style={[s.label,{color:c.ink}]}>切换站点</Text>
        <Text numberOfLines={1} style={[s.grow,{color:c.faint,textAlign:'right'}]}>
          {homeSite.current!==app.config.currentHomeKey?'临时使用 · ':''}
          {app.config.sites.find(site=>site.key===homeSite.current)?.name}
        </Text>
        <Icon name="chevron" size={17} color={c.faint}/>
      </View>
    </Action>
  </Panel>:null;
  if(!configured)return <View style={[s.grow,{paddingHorizontal:inset,paddingTop:navHeight}]}>
    {!app.configured?<Welcome go={go}/>:<View style={[s.grow,s.center,s.stack]}>
      <Note>{app.error||'当前订阅暂无可用站点'}</Note>
      <Action label="管理订阅" onPress={()=>go('subscriptions')}/>
    </View>}
    {panel}
  </View>;
  return <View style={s.grow}>
    {tablet&&tabs}
    <Fade key={channel} style={s.grow}>
      <Grid videos={gridItems} sections={recommended?content.sections:undefined} open={open} pageError={pageError}
        more={!busy&&!error&&!pageError&&(content.page??1)<(content.pageCount??1)}
        channel={channel} offsets={offsets.current} scrollTop={scrollTop} topInset={topInset}
        onScrolled={setScrolled} onEnd={()=>{if(visible)load((content.page??1)+1);}} onRefresh={()=>load(1,true)}
        refreshing={refreshing} empty={!featured&&!busy&&!error?'暂无影片，可以切换分类或站点。':''}
        header={(width,showGrid)=><View style={{paddingTop:featured?0:topInset}}>
          {featured&&<View style={{paddingHorizontal:tablet?inset:0}}>
            <Hero videos={content.items} width={tablet?width-2*inset:width} open={open} start={start} pending={pending}/>
          </View>}
          <View style={{paddingHorizontal:inset}}>
            {busy&&!content.items.length&&<ActivityIndicator style={{margin:12}} color={c.accent}/>}
            {content.stale&&!busy&&!error&&<Note>暂时无法更新，已显示上次加载的内容</Note>}
            {!!playError&&<Note error>{playError}</Note>}
            {!!error&&<View style={s.stack}><Note error>{error}</Note><View style={s.flow}>
              <Action label="重试" onPress={()=>load(1,true)}/><Action label="切换站点" onPress={()=>go('subscriptions')}/></View></View>}
            {recommended&&resume.length>0&&<ResumeStrip videos={resume} width={width-2*inset}
              all={()=>go('recent')} open={open} start={start} pending={pending}/>}
            {featured&&gridItems.length>0?<Section title="精选推荐" label="全部推荐" onPress={tv?undefined:showGrid}/>:
              !recommended&&tv?<Section title={channels.find(item=>item.id===channel)?.name??'分类'}/>:null}
          </View>
        </View>}/>
    </Fade>
    {!tablet&&<View pointerEvents="box-none" style={{position:'absolute',left:0,right:0,top:0,height:topInset,
      paddingTop:navHeight,backgroundColor:scrolled||!featured?c.paper:c.transparent}}>
      {!scrolled&&featured&&<View pointerEvents="none" style={{...StyleSheet.absoluteFill,bottom:tv?-8:-48}}>
        <Shade direction="down" style={StyleSheet.absoluteFill}/>
      </View>}
      {!tv&&tabs}
    </View>}
    {panel}
  </View>;
}

function dayGroup(stamp?:number) {
  if(!stamp)return '';
  const date=new Date();
  date.setHours(0,0,0,0);
  if(stamp>=date.getTime())return '今天';
  date.setDate(date.getDate()-1);
  return stamp>=date.getTime()?'昨天':'更早';
}

export function Library({kind,open,reload,go,onBackRequest}:{
  kind:'favorites'|'recent';open:Open;reload:number;go:Navigate;onBackRequest?:React.MutableRefObject<(()=>boolean)|null>;
}) {
  const {c,tv,wide,rail}=useDesign();
  const inset=usePageInset();
  const [videos,setVideos]=useState<Video[]>([]);
  const [selected,setSelected]=useState<Set<string>>();
  const [confirm,setConfirm]=useState(false);
  const [removing,setRemoving]=useState(false);
  const [preview,setPreview]=useState<Video>();
  const [error,setError]=useState('');
  const [busy,setBusy]=useState(true);
  const {pending,start}=useResume(setError,open);
  const recent=kind==='recent';
  const split=recent&&wide&&!tv&&!selected;
  useEffect(()=>{
    if(!onBackRequest)return;
    onBackRequest.current=()=>{
      if(removing)return true;
      if(confirm){setConfirm(false);return true;}
      if(!selected)return false;
      setSelected(undefined);
      return true;
    };
    return ()=>{onBackRequest.current=null;};
  },[onBackRequest,selected,confirm,removing]);
  useEffect(()=>{
    let live=true;
    request(recent?'history.list':'favorites.list').then(data=>{
      if(!live)return;
      setVideos(data.items);
      setPreview(old=>data.items.find(v=>v.id===old?.id)??data.items[0]);
    }).catch(e=>{if(live)setError(errorText(e));}).finally(()=>{if(live)setBusy(false);});
    return ()=>{live=false;};
  },[recent,reload]);
  const toggle=(v:Video)=>setSelected(old=>{
    const next=new Set(old);
    if(!next.delete(v.id))next.add(v.id);
    return next;
  });
  const remove=async()=>{
    if(removing||!selected?.size)return;
    setRemoving(true);setError('');
    let remaining=videos;
    const unremoved=new Set(selected);
    try {
      // Both services accept a single item. Keep successful removals if a later request fails.
      for(const item of videos.filter(v=>selected.has(v.id))){
        if(recent){
          remaining=(await request('history.delete',{key:item.key,cid:item.cid})).items;
        }else{
          await request('favorites.set',{...identity(item),selected:false});
          remaining=remaining.filter(v=>v.id!==item.id);
        }
        unremoved.delete(item.id);
      }
    }catch(e){
      setError(errorText(e));
    }finally{
      setVideos(remaining);
      setSelected(unremoved.size?unremoved:undefined);
      setPreview(old=>remaining.find(v=>v.id===old?.id)??remaining[0]);
      setRemoving(false);setConfirm(false);
    }
  };
  const title=<View style={[s.row,{marginHorizontal:inset,marginTop:rail||tv?16:8,marginBottom:12}]}>
    <View style={s.grow}><Title>{recent?'最近':'收藏'}</Title></View>
    {!!videos.length&&<Action plain label={selected?'取消':'管理'}
      onPress={()=>{cancelPlayback();setSelected(selected?undefined:new Set());}}>
      <Text style={{fontSize:tv?17:14,color:selected?c.accent:c.faint}}>{selected?'取消':'管理'}</Text>
    </Action>}
  </View>;
  const thumbnail=rail||tv?154:122;
  const itemRow=(item:Video)=>{
    const active=selected?.has(item.id);
    const resume=()=>{
      if(split)setPreview(item);
      start(item);
    };
    return <View style={[s.row,{gap:4}]}>
      <Action style={s.grow} selected={selected?active:split&&preview?.id===item.id}
        label={recent&&!selected?'继续观看 '+item.title:item.title}
        onFocus={split?()=>setPreview(item):undefined}
        onPress={()=>selected?toggle(item):recent?resume():open(item)}>
        <View style={[s.row,{width:'100%',padding:split?6:0}]}>
          <Poster video={item} width={thumbnail} aspectRatio={1.62} progress={recent}/>
          <View style={[s.grow,{gap:7}]}>
            <Text style={[s.label,{color:c.ink,fontSize:tv?18:16}]} numberOfLines={2}>{item.title}</Text>
            <Progress video={item} resume={recent&&!selected}/>
          </View>
          {selected?<Check active={!!active}/>:!recent?<Icon name="favorite" color={c.accent}/>:null}
          {recent&&!selected&&pending===item.id&&<ActivityIndicator color={c.accent}/>}
        </View>
      </Action>
      {recent&&!selected&&<Action label={'查看详情 '+item.title} plain onPress={()=>open(item)}>
        <Text style={{color:c.faint,fontSize:tv?16:14}}>详情</Text>
      </Action>}
    </View>;
  };
  if(busy)return <ActivityIndicator color={c.accent}/>;
  if(!videos.length)return <View style={s.grow}>
    {title}
    <View style={[s.grow,s.center,s.stack,{paddingHorizontal:inset}]}>
      <Icon name={recent?'history':'favorite'} size={54} color={c.faint}/>
      <Note error={!!error}>{error||(recent?'暂无观看记录':'还没有收藏影片')}</Note>
      <Action primary preferred={tv} label="去首页" onPress={()=>go('home')}/>
    </View>
  </View>;
  return <View style={s.grow}>
    {title}
    {!!error&&<View style={{marginHorizontal:inset}}><Note error>{error}</Note></View>}
    {recent?<View style={[s.grow,{gap:24,flexDirection:'row',paddingHorizontal:inset}]}>
      <FlatList data={videos} keyExtractor={v=>v.key??v.id} contentContainerStyle={[s.page,{gap:14}]}
        style={s.grow} showsVerticalScrollIndicator={false} renderItem={({item,index})=>{
          const group=dayGroup(item.watchedAt);
          return <View style={{gap:9}}>
            {!!group&&group!==dayGroup(videos[index-1]?.watchedAt)&&<Title small>{group}</Title>}
            {itemRow(item)}
          </View>;
        }}/>
      {split&&preview&&<ScrollView style={{flexGrow:0,width:248}} contentContainerStyle={s.stack}>
        <Poster video={preview} width={240} landscape progress/>
        <Title small>{preview.title}</Title>
        <Progress video={preview} resume/>
        {!!preview.content&&<Note>{preview.content}</Note>}
        <Action primary label="继续观看" onPress={()=>start(preview)}/>
        <Action label="查看详情" onPress={()=>open(preview)}/>
      </ScrollView>}
    </View>:<Grid videos={videos.slice(1)} open={selected?toggle:open} selection={selected}
      header={()=><View style={{marginHorizontal:inset,marginBottom:18}}>{itemRow(videos[0])}</View>}/>}
    {selected&&<View style={[s.row,{paddingHorizontal:inset,paddingVertical:10,borderTopWidth:1,borderColor:c.line}]}>
      <Text style={[s.grow,{color:c.ink,fontSize:15}]}>已选 {selected.size} 项</Text>
      <Action danger label="移除" disabled={!selected.size} onPress={()=>setConfirm(true)}/>
    </View>}
    {confirm&&<Panel close={()=>{if(!removing)setConfirm(false);}}>
      <Title small>移除选中的 {selected?.size} 项{recent?'观看记录':'收藏'}？</Title>
      <View style={[s.flow,{justifyContent:'flex-end'}]}>
        <Action preferred={tv} label="取消" disabled={removing} onPress={()=>setConfirm(false)}/>
        <Action danger label={removing?'移除中':'确认移除'} disabled={removing} onPress={remove}/>
      </View>
    </Panel>}
  </View>;
}
