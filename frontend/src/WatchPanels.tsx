import React, {useEffect, useRef, useState} from 'react';
import {ActivityIndicator, Modal, Pressable, ScrollView, StyleSheet, TVFocusGuideView, View, Text} from 'react-native';
import {identity, request} from './client';
import type {Detail, Settings, Video} from './client';
import {Action, Icon, Note, styles as s, Title, useDesign} from './ui';
import type {SymbolName} from './ui';
import {errorText} from './Browse';

export function Sheet({title,close,children}:{title:string;close:()=>void;children:React.ReactNode}) {
  const {c,reduce,tv,wide,width,height}=useDesign();
  const side=tv||wide||width>height;
  // TV dialog metrics can lag behind a display mode change. Anchor to the measured app viewport.
  const viewport=tv?{width,height}:s.grow;
  return <Modal transparent animationType={reduce?'none':side?'fade':'slide'} onRequestClose={close}>
    <View style={[viewport,{justifyContent:'flex-end',alignItems:side?'flex-end':'stretch'}]}>
      <Pressable accessibilityLabel="关闭面板" accessibilityRole="button" onPress={close} focusable={false}
        style={[StyleSheet.absoluteFill,{backgroundColor:c.overlay}]}/>
      <TVFocusGuideView autoFocus={tv} trapFocusLeft trapFocusRight accessibilityViewIsModal
        style={[{backgroundColor:tv?c.surface:c.paper,borderColor:c.line,paddingHorizontal:tv?28:18,paddingTop:tv?24:10},
          side?{width:Math.min(width,tv?Math.max(360,width*.34):430),height:'100%',borderLeftWidth:1}:{maxHeight:'78%',borderTopWidth:1}]}>
        <View style={s.row}>
          <View style={s.grow}><Title small>{title}</Title></View>
          <Action plain label="关闭" onPress={close}><Icon name="close" color={c.faint} size={18}/></Action>
        </View>
        <ScrollView contentContainerStyle={[s.page,{gap:14,paddingTop:8}]}>{children}</ScrollView>
      </TVFocusGuideView>
    </View>
  </Modal>;
}

export function Line({label,value,icon,selected,disabled,onPress}:{
  label:string; value?:string;icon?:SymbolName;selected?:boolean;disabled?:boolean;onPress?:()=>void;
}) {
  const {c,tv}=useDesign();
  const color=selected?c.accent:c.ink;
  const divider={borderBottomWidth:1,borderBottomColor:c.line};
  const content=<View style={[s.row,{width:'100%',minHeight:54,paddingVertical:8}]}>
    {icon&&<Icon name={icon} color={c.accent} size={20}/>}
    <Text style={[s.grow,{color,fontSize:tv?18:16}]}>{label}</Text>
    {!!value&&<Text style={{color:selected?c.accent:c.faint,maxWidth:'52%',fontSize:tv?16:14}}>{value}</Text>}
    {onPress&&selected!==false&&<Icon name={selected?'check':'chevron'} color={selected?c.accent:c.faint} size={16}/>}
  </View>;
  if(!onPress)return <View style={divider}>{content}</View>;
  return <Action plain label={label} disabled={disabled} selected={selected} onPress={onPress} style={divider}>{content}</Action>;
}

export function Choice({label,selected,onPress,disabled=false}:{
  label:string;selected:boolean;onPress:()=>void;disabled?:boolean;
}) {
  const {c,tv}=useDesign();
  return <Action label={label} plain selected={selected} disabled={disabled} onPress={onPress} style={{maxWidth:'100%'}}>
    <View style={[s.center,{paddingHorizontal:10,minHeight:44,minWidth:48,borderBottomWidth:selected?2:1,borderBottomColor:selected?c.accent:c.line}]}>
      <Text style={{color:selected?c.accent:c.ink,fontWeight:selected?'700':'400',fontSize:tv?18:15}}>{label}</Text>
    </View>
  </Action>;
}

export type WatchOptions={
  settings:Settings;
  onSettings:(next:Settings)=>void;
  onDownloads:()=>void;
  onBack:()=>void;
};

export function PlaybackOptions({settings,onSettings,compact=false}:Pick<WatchOptions,'settings'|'onSettings'>&{compact?:boolean}) {
  const {c,tv}=useDesign();
  const [error,setError]=useState('');
  const [busy,setBusy]=useState(false);
  const saving=useRef(false);
  async function save(key:string,value:boolean|number) {
    if(saving.current||settings[key]===value)return;
    saving.current=true;
    setBusy(true);setError('');
    try {onSettings(await request('settings.set',{key,value}));}
    catch(e) {setError(errorText(e));}
    finally {saving.current=false;setBusy(false);}
  }
  function toggle(key:string,label:string) {
    const enabled=settings[key]===true;
    return <Action plain label={label+(enabled?'，已开启':'，已关闭')} selected={enabled} disabled={busy} onPress={()=>void save(key,!enabled)}>
      <View style={[s.row,{width:'100%',minHeight:56,borderBottomWidth:1,borderBottomColor:c.line}]}>
        <Text style={[s.grow,{color:c.ink,fontSize:tv?18:16}]}>{label}</Text>
        <View style={{width:40,height:24,borderRadius:12,padding:3,backgroundColor:enabled?c.accent:c.track,
          alignItems:enabled?'flex-end':'flex-start'}}>
          <View style={{width:18,height:18,borderRadius:9,backgroundColor:enabled?c.onAccent:c.ink}}/>
        </View>
      </View>
    </Action>;
  }
  const speed=Number(Number(settings.speed).toFixed(2))||1;
  const speeds=Array.from(new Set([.75,1,1.25,1.5,2,speed])).sort((a,b)=>a-b);
  return <View style={{gap:compact?0:12}}>
    {!compact&&<>
      <Note>播放倍速</Note>
      <View style={s.flow}>{speeds.map(n=><Choice key={n} label={(n===1?'1.0':n)+'×'}
        selected={n===speed} disabled={busy} onPress={()=>void save('speed',n)}/>)}</View>
      <Note>画面比例</Note>
      <View style={s.flow}>{['原始','16:9','4:3','填充','裁剪'].map((label,i)=>
        <Choice key={label} label={label} selected={settings.scale===i} disabled={busy} onPress={()=>void save('scale',i)}/>)}</View>
    </>}
    <View>
      {!compact&&toggle('danmakuLoad','加载弹幕')}
      {!compact&&settings.danmakuLoad===true&&<>
        {toggle('danmakuShow','显示弹幕')}
        {toggle('danmakuAuto','自动加载弹幕')}
      </>}
      {toggle('autoNext','自动连播')}
    </View>
    {!!error&&<Note error>{error}</Note>}
  </View>;
}

export function sameVideo(a:Video,b:Video) {
  return a.siteKey===b.siteKey && a.vodId===b.vodId && a.cid===b.cid;
}

// Preview a different site's lines without replacing the open detail until confirmed.
export function SourcePicker({video,choices,detail,index,apply}:{
  video:Video;choices:Video[];detail?:Detail;index:number;
  apply:(target:Video,data:Detail,lineIndex:number)=>void;
}) {
  const {c}=useDesign();
  const {tv}=useDesign();
  const [target,setTarget]=useState(video);
  const [draft,setDraft]=useState(detail);
  const [line,setLine]=useState(index);
  const [error,setError]=useState('');
  const [attempt,retry]=useState(0);
  const original=sameVideo(video,target);
  useEffect(()=>{
    if(original)return;
    let live=true;
    request('detail.load',identity(target)).then(data=>{
      if(!live)return;
      setDraft(data);
      const saved=data.sources.findIndex(l=>l.episodes.some(ep=>ep.id===data.progress?.episodeId));
      setLine(Math.max(0,saved));
    }).catch(e=>{if(live)setError(errorText(e));});
    return ()=>{live=false;};
  },[target,original,attempt]);
  function select(next:Video) {
    if(sameVideo(target,next))return;
    setTarget(next);setError('');
    const reset=sameVideo(video,next);
    setDraft(reset?detail:undefined);setLine(reset?index:0);
  }
  return <>
    {choices.length>1&&<View>{choices.map((item,i)=><Line key={item.id}
      label={item.subtitle||'来源 '+(i+1)} value={item.remark} selected={sameVideo(target,item)}
      onPress={()=>select(item)}/>)}</View>}
    {!!error?<View style={s.stack}><Note error>{error}</Note>
      <Action label="重试" onPress={()=>{setError('');retry(n=>n+1);}}/></View>
      :!draft&&!original&&<ActivityIndicator color={c.accent}/>}
    {draft&&draft.sources.length>(tv?1:0)&&<>
      <Note>播放线路</Note>
      <View style={s.flow}>{draft.sources.map((v,i)=><Choice key={v.id+i} label={tv||!v.name?'线路 '+(i+1):v.name}
        selected={line===i} onPress={()=>setLine(i)}/>)}</View>
    </>}
    <Action label="确认切换" primary disabled={!draft} onPress={()=>{if(draft)apply(target,draft,line);}}/>
  </>;
}
