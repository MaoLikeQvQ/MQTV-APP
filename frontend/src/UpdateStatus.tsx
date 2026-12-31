import React, {createContext, useContext, useEffect, useState} from 'react';
import {Text, View} from 'react-native';
import {listenUpdates} from './client';
import type {UpdateState} from './client';
import {useDesign} from './ui';

const Updates = createContext<UpdateState|undefined>(undefined);

// Keep native progress while navigating, without redrawing playback or the home feed on every tick.
export function UpdateProvider({enabled,children}:{enabled:boolean;children:React.ReactNode}) {
  const [state,setState] = useState<UpdateState>();
  useEffect(()=>listenUpdates(setState),[]);
  return <Updates.Provider value={enabled?state:undefined}>{children}</Updates.Provider>;
}

export function useUpdate() {
  const state = useContext(Updates);
  const verifying = !!state?.downloading && state.progress>=100;
  const percent = state?.downloading && state.progress>=0 && !verifying ? state.progress+'%' : '';
  let status = '';
  if (state?.ready) status='可安装';
  else if (verifying) status='校验中';
  else if (state?.downloading) status=percent||'下载中';
  else if (state?.version) status='新版本';
  return {state,verifying,percent,status};
}

export function UpdateBadge() {
  const {c,tv,rail}=useDesign();
  const {status,percent}=useUpdate();
  if (!status) return null;
  if (!percent) return <View style={{position:'absolute',top:tv?5:-2,right:-4,
    width:8,height:8,borderRadius:4,backgroundColor:c.accent}}/>;
  return <Text numberOfLines={1} style={[{color:c.onAccent,backgroundColor:c.accent,fontWeight:'700',
    paddingHorizontal:4,borderRadius:8,fontSize:tv?13:10,fontVariant:['tabular-nums']},
    !tv&&{position:'absolute',top:rail?-12:-3,left:rail?-5:16,width:32,textAlign:'center'}]}>{percent}</Text>;
}
