import React, {useEffect, useRef, useState} from 'react';
import {ActivityIndicator, Alert, AppState, Modal, ScrollView, View} from 'react-native';
import {Text} from './typography';
import {request} from './client';
import type {Bootstrap, Item, OfflineTask} from './client';
import {Action, FocusPage, Icon, Note, styles as s, Title, useDesign} from './ui';
import {errorText} from './Browse';

const states:Record<OfflineTask['state'],string>={
  pending:'准备下载',downloading:'下载中',waiting:'等待网络',completed:'已完成',failed:'下载失败',cancelled:'已取消',missing:'文件已移除',
};
function bytes(value:number) {
  if(value<=0)return '';
  if(value>=1073741824)return (value/1073741824).toFixed(1)+' GB';
  return (value/1048576).toFixed(1)+' MB';
}

function Downloads({app,reload}:{app:Bootstrap;reload:number}){
  const {c,tv}=useDesign();
  const [tasks,setTasks]=useState<OfflineTask[]>();
  const [supported,setSupported]=useState(true);
  const [error,setError]=useState('');
  const [refresh,setRefresh]=useState(0);
  const [busy,setBusy]=useState('');
  const changing=useRef(false);
  const cid=app.config.id;
  useEffect(()=>{
    if(!app.configured||busy)return;
    let active=true,timer:ReturnType<typeof setTimeout>;
    const query=async()=>{
      try{
        const result=await request('offline.list',{cid});
        if(!active)return;
        setTasks(result.items.sort((a,b)=>b.createdAt-a.createdAt));
        setSupported(result.supported);
        if(result.items.some(t=>t.canCancel))timer=setTimeout(query,2500);
      }catch(e){if(active)setError(errorText(e));}
    };
    void query();
    const sub=AppState.addEventListener('change',state=>{
      if(state==='active')setRefresh(n=>n+1);
      else clearTimeout(timer);
    });
    return ()=>{active=false;clearTimeout(timer);sub.remove();};
  },[app.configured,cid,reload,refresh,busy]);
  function run(t:OfflineTask,op:'play'|'retry'|'cancel'|'delete'){
    const execute=async()=>{
      if(changing.current)return;
      changing.current=true;setBusy(t.taskId);setError('');
      const target={cid,taskId:t.taskId};
      try{
        if(op==='play')await request('offline.play',target);
        else await request(`offline.${op}` as const,{...target,confirm:true});
      }catch(e){setError(errorText(e));}
      finally{changing.current=false;setBusy('');}
    };
    if(op==='play'||op==='retry')return void execute();
    const verb=op==='cancel'?'取消下载':'删除任务及本地文件';
    Alert.alert(verb+'？',t.title+' · '+t.episode,[
      {text:'保留',style:'cancel'},{text:'确认'+(op==='cancel'?'取消':'删除'),style:'destructive',onPress:execute},
    ]);
  }
  if(!app.configured)return <Note>添加点播订阅后可以下载支持的影片。</Note>;
  if(!supported)return <Note>当前设备不支持离线下载。</Note>;
  function section(complete:boolean){
    const list=tasks?.filter(t=>(t.state==='completed')===complete);
    if(!list?.length)return null;
    return <View style={{gap:6}}>
      <Title small>{complete?'已完成':'下载任务'}</Title>
      {list.map(t=>{
        const percent=t.totalBytes>0?Math.min(100,Math.max(0,Math.floor(100*t.bytes/t.totalBytes))):0;
        const status=complete?bytes(t.bytes):[states[t.state],t.totalBytes>0&&t.canCancel?percent+'%':null,bytes(t.bytes)].filter(Boolean).join(' · ');
        const name=[t.title,t.episode].filter(Boolean).join(' · ');
        return <View key={t.taskId} style={{borderBottomWidth:1,borderColor:c.line,paddingVertical:12,gap:10}}>
          <View style={[s.row,{gap:4}]}>
            <View style={[s.grow,{gap:6}]}>
              <Text style={{color:c.ink,fontWeight:'600',fontSize:tv?18:16}} numberOfLines={2}>{name}</Text>
              <Note>{status}</Note>
            </View>
            {busy===t.taskId?<ActivityIndicator color={c.accent}/>:<>
              {complete&&<Action plain label={'播放 '+name} onPress={()=>run(t,'play')}><Icon name="play" color={c.accent}/></Action>}
              {t.canRetry&&<Action plain label="重试" onPress={()=>run(t,'retry')}><Text style={{color:c.accent}}>重试</Text></Action>}
              {t.canCancel&&<Action plain label="取消下载" onPress={()=>run(t,'cancel')}><Icon name="close"/></Action>}
              {t.canDelete&&!t.canCancel&&<Action plain label={'删除 '+name} onPress={()=>run(t,'delete')}><Icon name="trash"/></Action>}
            </>}
          </View>
          {t.canCancel&&t.totalBytes>0&&<View style={{backgroundColor:c.line,height:3}}>
            <View style={{width:`${percent}%`,height:3,backgroundColor:c.accent}}/>
          </View>}
        </View>;
      })}
    </View>;
  }
  return <>
    {!!error&&<View style={s.row}><View style={s.grow}><Note error>{error}</Note></View>
      <Action label="刷新" onPress={()=>{setError('');setRefresh(n=>n+1);}}/></View>}
    {!tasks&&!error&&<ActivityIndicator color={c.accent}/>}
    {tasks?.length===0&&<Note>暂无离线任务</Note>}
    {section(false)}{section(true)}
  </>;
}

function Local({reload}:{reload:number}){
  const {c,tv}=useDesign();
  const [items,setItems]=useState<Item[]>([]);
  const [error,setError]=useState('');
  useEffect(()=>{
    let active=true;
    request('local.list').then(data=>{if(active)setItems(data.items.reverse());})
      .catch(e=>{if(active)setError(errorText(e));});
    return ()=>{active=false;};
  },[reload]);
  return <>
    {items.length>0&&<Title small>最近打开</Title>}
    {items.map(item=><Action key={item.id} label={item.name} plain
      onPress={()=>request('local.play',{id:item.id}).catch(e=>setError(errorText(e)))}>
      <View style={[s.row,{width:'100%',minHeight:58,borderBottomWidth:1,borderColor:c.line}]}>
        <Icon name="folder" color={c.accent}/>
        <Text numberOfLines={2} style={[s.grow,{color:c.ink,fontSize:tv?18:16}]}>{item.name}</Text>
        <Icon name="play" size={18}/>
      </View>
    </Action>)}
    {!!error&&<Note error>{error}</Note>}
    <Action primary preferred={tv} label={items.length?'选择其他文件':'选择视频文件'}
      onPress={()=>{setError('');request('platform.open',{target:'files'}).catch(e=>setError(errorText(e)));}}/>
  </>;
}

export function Files({kind,app,reload,close}:{kind:'local'|'offline';app:Bootstrap;reload:number;close:()=>void}){
  const {c,reduce}=useDesign();
  return <Modal visible animationType={reduce?'none':'fade'} onRequestClose={close}>
    <FocusPage visible>
      <View style={[s.grow,{backgroundColor:c.paper}]}>
        <View style={[s.row,{paddingHorizontal:6,minHeight:60,justifyContent:'space-between'}]}>
          <Action plain label="返回" onPress={close}><Icon name="back"/></Action>
          <Title small>{kind==='local'?'本地播放':'离线任务'}</Title><View style={{width:48}}/>
        </View>
        <ScrollView contentContainerStyle={[s.page,{padding:20,maxWidth:820,width:'100%',alignSelf:'center'}]}>
          {kind==='local'?<Local reload={reload}/>:<Downloads app={app} reload={reload}/>}
        </ScrollView>
      </View>
    </FocusPage>
  </Modal>;
}
