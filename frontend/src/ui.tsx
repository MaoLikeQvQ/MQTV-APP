import React, {createContext, useContext, useEffect, useRef, useState} from 'react';
import {Animated, Pressable, requireNativeComponent, StyleSheet, Text, TextInput, TVFocusGuideView, View} from 'react-native';
import type {ReactNode} from 'react';
import type {StyleProp, TextInputProps, ViewProps, ViewStyle} from 'react-native';
import type {Video} from './client';

const light = {
  paper:'#FCFCFB', surface:'#F3F1F0', ink:'#292525', faint:'#706968', accent:'#80525F',
  soft:'#F6E7EB', line:'#E9E4E3', onAccent:'#FFFFFF', danger:'#AB3539'
};
const dark = {
  paper:'#121114', surface:'#222126', ink:'#FAF8F7', faint:'#BDB7BB', accent:'#FFB6C3',
  soft:'#48303B', line:'#39383C', onAccent:'#351920', danger:'#FFABAA'
};
export const Layout = createContext({tv:false, rail:false, wide:false, reduce:false, width:390, height:844});
export function useDesign() {
  const layout = useContext(Layout);
  return {...layout, c:layout.tv ? dark : light};
}

export const styles = StyleSheet.create({
  grow:{flex:1, minWidth:0},
  row:{flexDirection:'row',alignItems:'center',gap:10},
  flow:{flexDirection:'row',alignItems:'center',flexWrap:'wrap',gap:8},
  stack:{gap:14},
  page:{flexGrow:1,paddingBottom:40,gap:18},
  label:{fontSize:16,lineHeight:23,fontWeight:'600'},
  heading:{fontSize:24,fontWeight:'700',letterSpacing:-0.4},
  caption:{fontSize:14,lineHeight:21},
  center:{alignItems:'center',justifyContent:'center'},
  input:{minHeight:50,borderRadius:10,paddingHorizontal:16,paddingVertical:12,fontSize:16,borderWidth:1},
});

export function Title({children, small=false}:{children:ReactNode; small?:boolean}) {
  const {c,tv}=useDesign();
  return <Text style={[styles.heading,{color:c.ink,fontSize:small ? (tv?20:17) : (tv?26:22)}]}>{children}</Text>;
}
export function Note({children, error=false}:{children:ReactNode; error?:boolean}) {
  const {c,tv}=useDesign();
  return <Text selectable={!tv} style={[styles.caption,{color:error?c.danger:c.faint,fontSize:tv?16:14}]}>{children}</Text>;
}

type Target = React.RefObject<View|null>;
const LastFocus = createContext<React.RefObject<Target|null>|null>(null);

// The native guide remembers focus within a visible page. When the page is hidden
// Android can focus the navigation rail instead, so restore the last mounted button.
export function FocusPage({visible,children}:{visible:boolean;children:ReactNode}) {
  const {tv}=useDesign();
  const target=useRef<Target|null>(null);
  useEffect(()=>{
    if(!tv||!visible||!target.current)return;
    const button=target.current;
    const frame=requestAnimationFrame(()=>button.current?.requestTVFocus());
    return ()=>cancelAnimationFrame(frame);
  },[tv,visible]);
  return <TVFocusGuideView autoFocus={tv} enabled={visible} style={styles.grow}>
    <LastFocus.Provider value={tv?target:null}>{children}</LastFocus.Provider>
  </TVFocusGuideView>;
}

export function Action({label, onPress, primary=false, selected=false, disabled=false, danger=false, preferred=false, plain=false, style, children, onFocus, onLongPress}:{
  label:string; onPress:()=>void; primary?:boolean; selected?:boolean; disabled?:boolean;
  danger?:boolean; preferred?:boolean; plain?:boolean; onFocus?:()=>void; onLongPress?:()=>void; style?:StyleProp<ViewStyle>; children?:ReactNode;
}) {
  const {tv,reduce,c}=useDesign();
  const lastFocus=useContext(LastFocus);
  const button=useRef<View>(null);
  const [focus,setFocus]=useState(false);
  const scale=useRef(new Animated.Value(1)).current;
  const press=(down:boolean)=>{
    if (!reduce) Animated.timing(scale,{toValue:down?0.97:1,duration:down?80:120,useNativeDriver:true}).start();
  };
  useEffect(()=>{if(reduce) scale.setValue(1);},[reduce,scale]);
  return <Pressable ref={button} accessibilityRole="button" accessibilityLabel={label} accessibilityState={{selected,disabled}}
    disabled={disabled} onPress={onPress} onLongPress={onLongPress} hasTVPreferredFocus={tv && preferred} focusable={!disabled}
    onFocus={()=>{if(lastFocus)lastFocus.current=button;setFocus(true);onFocus?.();}} onBlur={()=>setFocus(false)}
    onPressIn={()=>press(true)} onPressOut={()=>press(false)}
    style={[{borderRadius:11,opacity:disabled?0.54:1},style]}>
    <Animated.View style={{minHeight:48,minWidth:48,alignItems:'center',justifyContent:'center',
      borderRadius:10,paddingHorizontal:children?0:13,borderWidth:2,
      borderColor:focus? (tv?'#FFF1D8':c.accent):'transparent',transform:[{scale}],
      backgroundColor:primary?c.accent:selected?c.soft:plain||children?'transparent':c.surface}}>
      {children ?? <Text style={{fontSize:tv?17:15,fontWeight:primary||selected?'700':'500',
        color:danger?c.danger:primary?c.onAccent:selected?c.accent:c.ink}}>{label}</Text>}
    </Animated.View>
  </Pressable>;
}

export function Field(props:TextInputProps) {
  const {c}=useDesign();
  const [focus,setFocus]=useState(false);
  return <TextInput placeholderTextColor={c.faint} selectionColor={c.accent} autoCorrect={false} autoCapitalize="none"
    onFocus={()=>setFocus(true)} onBlur={()=>setFocus(false)} {...props}
    style={[styles.input,{color:c.ink,backgroundColor:c.surface,borderColor:focus?c.accent:c.line},props.style]}/>;
}

export function Fade({children,style}:{children:ReactNode;style?:StyleProp<ViewStyle>}) {
  const {reduce,tv}=useDesign();
  const progress=useRef(new Animated.Value(reduce?1:0)).current;
  useEffect(()=>{
    if(reduce) {progress.setValue(1);return;}
    const animation=Animated.timing(progress,{toValue:1,duration:tv?100:180,useNativeDriver:true});
    animation.start();
    return ()=>animation.stop();
  },[reduce,progress,tv]);
  return <Animated.View style={[style,{opacity:progress,transform:[{translateY:progress.interpolate({inputRange:[0,1],outputRange:[tv?0:5,0]})}]}]}>{children}</Animated.View>;
}

const ImageToken=requireNativeComponent<ViewProps & {token:string}>('QingyuPoster');
export function Poster({video, width, landscape=false,badge=false}:{video:Video; width:number; landscape?:boolean; badge?:boolean}) {
  const {c}=useDesign();
  const token=video.pic?.split('/native-image/')[1];
  return <View style={[styles.center,{width,aspectRatio:landscape?16/9:3/4,borderRadius:8,backgroundColor:c.soft,overflow:'hidden'}]}>
    <Text numberOfLines={3} style={{padding:8,fontSize:15,color:c.accent,fontWeight:'600'}}>{video.title}</Text>
    {token && <ImageToken accessible={false} token={token} style={StyleSheet.absoluteFill}/>}
    {badge && !!video.remark && <Text numberOfLines={1} style={{
      position:'absolute',maxWidth:'90%',bottom:8,left:6,color:'#FFFFFF',backgroundColor:'#171419B8',
      fontSize:11,lineHeight:16,paddingVertical:2,paddingHorizontal:6,borderRadius:4
    }}>{video.remark}</Text>}
    {!!video.durationMs && !!video.positionMs && <View style={{position:'absolute',height:4,left:0,right:0,bottom:0,backgroundColor:'#26343770'}}>
      <View style={{backgroundColor:'#FFADBC',height:4,width:(Math.min(100,100*video.positionMs/video.durationMs)+'%') as `${number}%`}}/>
    </View>}
  </View>;
}

export type SymbolName = 'home'|'homeFilled'|'history'|'historyFilled'|'favorite'|'favoriteFilled'|
  'person'|'personFilled'|'search'|'back'|'brand'|'play'|'live'|'folder'|'download'|'settings'|'network'|'chevron';
const NativeIcon=requireNativeComponent<ViewProps & {symbol:SymbolName; ink?:string}>('QingyuIcon');

export function Icon({name,size=22,color}:{name:SymbolName; size?:number; color?:string}) {
  const {c}=useDesign();
  return <NativeIcon accessible={false} importantForAccessibility="no" pointerEvents="none" symbol={name}
    ink={name==='brand'?undefined:color??c.ink} style={{width:size,height:size}}/>;
}

export function Mark({size=34}:{size?:number}) {
  return <Icon name="brand" size={size}/>;
}
