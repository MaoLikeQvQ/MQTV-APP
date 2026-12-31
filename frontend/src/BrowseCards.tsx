import React, {useEffect, useRef} from 'react';
import {ActivityIndicator, ScrollView, StyleSheet, View, useWindowDimensions, Text} from 'react-native';
import type {Video} from './client';
import {Action, Icon, Poster, Shade, styles as s, Title, useDesign} from './ui';

export const phoneHomeRowHeight=40;
export const phoneHomeHeaderHeight=2*phoneHomeRowHeight;

export function usePageInset() {
  const {tv,rail,wide,width}=useDesign();
  return tv?Math.round(width*0.044):wide?34:rail?24:16;
}

function percent(video:Video) {
  if(!video.durationMs||!video.positionMs)return '';
  return Math.min(100,Math.floor(100*video.positionMs/video.durationMs))+'%';
}

export function elapsed(ms:number) {
  const seconds=Math.max(0,Math.floor(ms/1000));
  return Math.floor(seconds/60)+':'+String(seconds%60).padStart(2,'0');
}

function resumeLabel(video:Video) {
  const progress=[video.remark,video.positionMs?elapsed(video.positionMs):''].filter(Boolean).join(' · ');
  return progress?'续播 '+progress:'继续观看';
}

export function Progress({video,resume=false}:{video:Video;resume?:boolean}) {
  const {c,tv}=useDesign();
  const minutes=Math.floor((video.positionMs??0)/60000);
  const watched=percent(video)||(minutes>0?'已看 '+minutes+' 分钟':'');
  const text=resume?resumeLabel(video):[video.remark,watched].filter(Boolean).join('  ·  ')||video.subtitle;
  return text?<Text numberOfLines={1} style={{color:c.faint,fontSize:tv?16:13}}>{text}</Text>:null;
}

export function Section({title,label,more,onPress}:{
  title:string;label?:string;more?:string;onPress?:()=>void;
}) {
  const {c,tv}=useDesign();
  return <View style={[s.row,{justifyContent:'space-between',minHeight:tv?52:48}]}>
    <View style={s.grow}><Title small>{title}</Title></View>
    {onPress&&<Action plain label={label??'全部'} onPress={onPress}>
      <View style={[s.row,{gap:1}]}>
        <Text style={{color:c.faint,fontSize:tv?16:13}}>{more??'全部'}</Text>
        <Icon name="chevron" size={16} color={c.faint}/>
      </View>
    </Action>}
  </View>;
}

type PlayProps={videos:Video[];width:number;pending?:string;start:(video:Video)=>void};

export function Hero({videos,width,open,start,pending}:PlayProps & {open:(video:Video)=>void}) {
  const {c,tv,rail,wide,height}=useDesign();
  const inset=usePageInset();
  const horizontal=tv||rail||width>=600;
  const compactTV=tv&&height<590;
  const {fontScale}=useWindowDimensions();
  const carousel=useRef<ScrollView>(null);
  const index=useRef(0);
  // Only switch films on a deliberate swipe. The TV grid is navigated with the D-pad.
  const slides=videos.slice(0,tv?1:4);
  useEffect(()=>{
    index.current=Math.min(index.current,slides.length-1);
    carousel.current?.scrollTo({x:width*index.current,animated:false});
  },[width,slides.length]);
  const frameHeight=Math.round(Math.max(
    tv?84+184*Math.max(1,fontScale):(rail?0:phoneHomeHeaderHeight)+156*Math.max(1,fontScale),
    tv?height*0.55:rail?Math.min(width/2.4,height*0.54):Math.min(width*0.82,height*0.7)
  ));
  const slide=(v:Video,i:number)=>{
    const meta=[v.year,v.typeName,v.area,v.remark].filter(Boolean).join('   /   ')||v.subtitle;
    return <View key={v.id} style={{width,height:frameHeight,justifyContent:'flex-end',backgroundColor:c.surface}}>
      <View pointerEvents="none" style={StyleSheet.absoluteFill}>
        {!!v.pic&&<Poster video={v} width="100%" aspectRatio={width/frameHeight} progress={false}/>}
        {horizontal&&<Shade direction="right" style={StyleSheet.absoluteFill}/>}
        {!rail&&<Shade direction="up" style={{...StyleSheet.absoluteFill,top:'35%'}}/>}
      </View>
      <View style={{paddingHorizontal:inset,paddingBottom:compactTV?12:tv?24:wide?32:rail?16:0,gap:compactTV?5:tv||rail?11:5}}>
        <Text numberOfLines={1} style={{fontSize:compactTV?34:tv?42:wide?38:30,color:c.onMedia,fontWeight:'700'}}>{v.title}</Text>
        {!!meta&&<Text numberOfLines={1} style={{fontSize:tv?17:14,color:c.onMedia,opacity:0.84}}>{meta}</Text>}
        <View style={[s.row,{marginTop:horizontal?8:3}]}>
          <Action primary preferred={tv} label="播放" disabled={pending===v.id} onPress={()=>start(v)}
            minHeight={horizontal?48:34} style={!horizontal&&{paddingVertical:7}}>
            <View style={[s.row,s.center,{gap:horizontal?6:4,minWidth:horizontal?112:70,paddingHorizontal:horizontal?10:8}]}>
              {pending===v.id?<ActivityIndicator color={c.onAccent}/>:<Icon name="play" color={c.onAccent} size={horizontal?18:15}/>}
              <Text style={{fontSize:tv?18:horizontal?16:14,color:c.onAccent,fontWeight:'700'}}>播放</Text>
            </View>
          </Action>
          <Action plain label="影片详情" onPress={()=>open(v)}>
            <View style={[s.row,{gap:1}]}>
              <Text style={{fontSize:tv?16:14,color:c.onMedia}}>{tv?'影片详情':'详情'}</Text>
              {!tv&&<Icon name="chevron" color={c.onMedia} size={15}/>}
            </View>
          </Action>
          {slides.length>1&&<View style={[s.grow,s.row,{justifyContent:'flex-end',gap:4}]}>
            {slides.map((item,n)=><View key={item.id} style={{width:i===n?15:5,height:4,
              backgroundColor:i===n?c.accent:c.onMedia,opacity:i===n?1:0.48}}/>)}
          </View>}
        </View>
      </View>
    </View>;
  };
  return slides.length===1?slide(slides[0],0):<ScrollView ref={carousel} horizontal pagingEnabled
    onMomentumScrollEnd={e=>{index.current=Math.round(e.nativeEvent.contentOffset.x/width);}}
    showsHorizontalScrollIndicator={false}>{slides.map(slide)}</ScrollView>;
}

export function ResumeStrip({videos,width,start,pending,all,open}:PlayProps & {all:()=>void;open:(video:Video)=>void}) {
  const {c,rail,tv}=useDesign();
  const horizontal=rail||tv||width>=600;
  const count=tv&&width>=1150?3:horizontal&&width<620?1:2;
  const gap=horizontal?18:6;
  const card=Math.floor((width-gap*(count-1))/count);
  const thumbnail=Math.min(220,Math.round(card*0.42));
  return <View style={{marginTop:horizontal?10:0}}>
    <Section title="继续观看" label="更多记录" more={horizontal?'全部记录':'全部'} onPress={all}/>
    <ScrollView horizontal contentContainerStyle={{gap}} showsHorizontalScrollIndicator={false}>
      {videos.map(v=><View key={v.key??v.id} style={{width:card}}>
        <Action label={'继续观看 '+v.title} onPress={()=>start(v)}>
          {horizontal?<View style={[s.row,{width:'100%',gap:12,paddingRight:48}]}>
            <Poster video={v} width={thumbnail} landscape progress/>
            <View style={[s.grow,{gap:7}]}>
              <Text style={{color:c.ink,fontSize:tv?18:16,fontWeight:'600'}} numberOfLines={2}>{v.title}</Text>
              {pending===v.id?<ActivityIndicator color={c.accent}/>:<Progress video={v} resume/>}
            </View>
          </View>:<View style={{width:'100%'}}>
            <Poster video={v} width="100%" aspectRatio={1.85} progress/>
            <Shade direction="up" color={c.overlay} style={{...StyleSheet.absoluteFill,top:'48%',bottom:4}}/>
            <View style={[s.row,{position:'absolute',left:7,right:7,bottom:9,gap:4}]}>
              {pending===v.id?<ActivityIndicator color={c.accent}/>:<Icon name="play" size={15} color={c.onMedia}/>}
              <Text style={[s.grow,{color:c.onMedia,fontSize:12}]} numberOfLines={1}>{resumeLabel(v)}</Text>
            </View>
          </View>}
        </Action>
        <View style={horizontal?{position:'absolute',right:0,top:0,bottom:0,justifyContent:'center'}:s.row}>
          {!horizontal&&<Action plain style={s.grow} label={'续播 '+v.title} onPress={()=>start(v)}>
            <Text style={{width:'100%',color:c.ink,fontSize:14,fontWeight:'500'}} numberOfLines={1}>{v.title}</Text>
          </Action>}
          <Action plain label={'查看详情 '+v.title} onPress={()=>open(v)}>
            <Text style={{color:c.faint,fontSize:tv?16:13}}>详情</Text>
          </Action>
        </View>
      </View>)}
    </ScrollView>
  </View>;
}
