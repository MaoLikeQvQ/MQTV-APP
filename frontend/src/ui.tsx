import React, {createContext, useContext, useEffect, useRef, useState} from 'react';
import {Animated, Pressable, requireNativeComponent, StyleSheet, TextInput, TVFocusGuideView, View, Text} from 'react-native';
import type {ReactNode} from 'react';
import type {StyleProp, TextInputProps, ViewProps, ViewStyle} from 'react-native';
import type {Video} from './client';

// Opaque colors come from mqtv_themes.xml, also used by the Android player.
export type Palette = {
  name:string; paper:string; surface:string; ink:string; faint:string; accent:string;
  onAccent:string; soft:string; line:string; danger:string; focus:string; onMedia:string; shade:string;
};
export type ThemeProps = {themeId:string; palettes:Record<string,Palette>};
export const Theme = createContext<(ThemeProps & {select:(key:string)=>void; saving:boolean})|null>(null);
export const Layout = createContext({tv:false, rail:false, wide:false, reduce:false, width:390, height:844});
export function useDesign() {
  const layout = useContext(Layout);
  const theme = useContext(Theme)!;
  const palette=theme.palettes[theme.themeId];
  return {...layout, c:{...palette,overlay:palette.shade+'A6',track:palette.onMedia+'42',transparent:'transparent'}};
}

export function ThemePicker(){
  const {palettes,themeId,select,saving}=useContext(Theme)!;
  const {c}=useDesign();
  return <View style={{gap:8}}>
    <Title small>界面主题</Title>
    <View style={styles.flow}>
      {Object.entries(palettes).map(([id,palette])=>
        <Action label={palette.name} key={id} selected={themeId===id}
          onPress={()=>{if(!saving&&themeId!==id)select(id);}}>
          <View style={[styles.row,{paddingHorizontal:14}]}>
            <View style={{width:15,height:15,borderRadius:8,backgroundColor:palette.accent}}/>
            <Text style={{color:c.ink,fontSize:16}}>{palette.name}</Text>
            {themeId===id&&<Icon name="check" color={c.accent} size={18}/>}
          </View>
        </Action>)}
    </View>
  </View>;
}

export function Shade({direction,style,color}:{direction:'up'|'down'|'right'|'left';style?:StyleProp<ViewStyle>;color?:string}) {
  const {c}=useDesign();
  const end={up:'top',down:'bottom',right:'right',left:'left'}[direction];
  const tint=color??c.paper;
  return <View pointerEvents="none" style={[StyleSheet.absoluteFill,style,{
    experimental_backgroundImage:'linear-gradient(to '+end+', '+tint+', '+tint.slice(0,7)+'00)'
  }]}/>;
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
  // Browsers can still draw an automatic focus ring at zero outline width.
  input:{minHeight:50,borderRadius:4,paddingHorizontal:14,paddingVertical:12,fontSize:16,borderWidth:1,
    outlineStyle:'solid',outlineWidth:0},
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

export function Action({label, onPress, primary=false, selected=false, disabled=false, keepFocusWhenDisabled=false, danger=false, preferred=false, plain=false, compact=false, minHeight=compact?44:48, style, children, onFocus, onLongPress}:{
  label:string; onPress:()=>void; primary?:boolean; selected?:boolean; disabled?:boolean; keepFocusWhenDisabled?:boolean;
  danger?:boolean; preferred?:boolean; plain?:boolean; compact?:boolean; minHeight?:number; onFocus?:()=>void; onLongPress?:()=>void; style?:StyleProp<ViewStyle>; children?:ReactNode;
}) {
  const {tv,reduce,c}=useDesign();
  const lastFocus=useContext(LastFocus);
  const button=useRef<View>(null);
  const pointerDown=useRef(false);
  const [showFocus,setShowFocus]=useState(false);
  const endPointer=()=>{pointerDown.current=false;};
  const scale=useRef(new Animated.Value(1)).current;
  const press=(down:boolean)=>{
    if (!reduce) Animated.timing(scale,{toValue:down?0.97:1,duration:down?80:120,useNativeDriver:true}).start();
  };
  useEffect(()=>{if(reduce) scale.setValue(1);},[reduce,scale]);
  return <Pressable ref={button} accessibilityRole="button" accessibilityLabel={label} accessibilityState={{selected,disabled}}
    disabled={disabled} onPress={onPress} onLongPress={onLongPress} hasTVPreferredFocus={tv && preferred}
    focusable={!disabled||(keepFocusWhenDisabled&&showFocus)}
    onPointerDown={()=>{pointerDown.current=true;setShowFocus(false);}}
    onPointerUp={endPointer} onPointerCancel={endPointer} onPointerLeave={endPointer}
    onFocus={()=>{
      if(lastFocus)lastFocus.current=button;
      setShowFocus(!pointerDown.current);
      onFocus?.();
    }}
    onBlur={()=>setShowFocus(false)}
    onPressIn={()=>press(true)} onPressOut={()=>press(false)}
    style={[{borderRadius:3,opacity:disabled?0.54:1},style]}>
    <Animated.View style={{minHeight,minWidth:compact?40:48,alignItems:'center',justifyContent:'center',
      borderRadius:3,paddingHorizontal:children||compact?0:13,borderWidth:1,
      borderColor:showFocus?c.focus:c.transparent,transform:[{scale}],
      backgroundColor:primary?c.accent:plain?c.transparent:selected?c.soft:children?c.transparent:c.surface}}>
      {showFocus&&primary&&<View pointerEvents="none" style={[StyleSheet.absoluteFill,{borderWidth:tv?1:3,borderColor:c.paper}]}/>}
      {children ?? <Text style={{fontSize:tv?17:15,fontWeight:primary||selected?'700':'500',
        color:danger?c.danger:primary?c.onAccent:selected?c.accent:c.ink}}>{label}</Text>}
    </Animated.View>
  </Pressable>;
}

export function Field(props:TextInputProps) {
  const {c}=useDesign();
  return <TextInput placeholderTextColor={c.faint} selectionColor={c.accent} underlineColorAndroid={c.transparent}
    autoCorrect={false} autoCapitalize="none" {...props}
    style={[styles.input,{color:c.ink,backgroundColor:c.surface,borderColor:c.line},props.style]}/>;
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
export function Poster({video,width,landscape=false,badge=false,aspectRatio,progress=true}:{
  video:Video; width:number|'100%'; landscape?:boolean; badge?:boolean; aspectRatio?:number;progress?:boolean;
}) {
  const {c}=useDesign();
  const token=video.pic?.split('/native-image/')[1];
  return <View style={[styles.center,{width,aspectRatio:aspectRatio??(landscape?16/9:3/4),borderRadius:2,backgroundColor:c.surface,overflow:'hidden'}]}>
    <Text numberOfLines={3} style={{padding:8,fontSize:15,color:c.accent,fontWeight:'600'}}>{video.title}</Text>
    {token && <ImageToken accessible={false} token={token} style={StyleSheet.absoluteFill}/>}
    {badge && !!video.remark && <Text numberOfLines={1} style={{
      position:'absolute',maxWidth:'90%',bottom:6,right:5,color:c.onMedia,backgroundColor:c.overlay,
      fontSize:11,lineHeight:16,paddingVertical:2,paddingHorizontal:5,borderRadius:2
    }}>{video.remark}</Text>}
    {progress&&!!video.durationMs && !!video.positionMs && <View style={{position:'absolute',height:2,left:0,right:0,bottom:0,backgroundColor:c.track}}>
      <View style={{backgroundColor:c.accent,height:2,width:(Math.min(100,100*video.positionMs/video.durationMs)+'%') as `${number}%`}}/>
    </View>}
  </View>;
}

export type SymbolName = 'home'|'homeFilled'|'history'|'historyFilled'|'favorite'|'favoriteFilled'|
  'close'|'trash'|'layers'|'tune'|'check'|'cast'|'captions'|'fullscreen'|'sort'|'info'|'cloud'|'refresh'|'plus'|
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
