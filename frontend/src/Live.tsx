import React, {useEffect, useRef, useState} from 'react';
import {ActivityIndicator, FlatList, Keyboard, ScrollView, View} from 'react-native';
import {Text} from './typography';
import {request, type Item} from './client';
import {Action, Field, Icon, Note, styles as s, Title, useDesign} from './ui';

type Group = Item & {locked: boolean; count?: number};
type Channel = Item & {number?: string; lineCount?: number};
type Work = 'groups' | 'configure' | 'channels' | 'unlock' | 'play';

export function Live({onBackRequest}: {onBackRequest?: React.MutableRefObject<(()=>boolean)|null>}) {
  const {tv, wide, c} = useDesign();
  const split = wide || tv;
  const [groups, setGroups] = useState<Group[]>([]);
  const [group, setGroup] = useState<Group>();
  const [channels, setChannels] = useState<Channel[]>([]);
  const [candidate, setCandidate] = useState('');
  const [lastOpened, setLastOpened] = useState('');
  const [address, setAddress] = useState('');
  const [editing, setEditing] = useState(false);
  const [password, setPassword] = useState('');
  const [work, setWork] = useState<Work>();
  const [error, setError] = useState('');
  const sequence = useRef(0);
  const opening = useRef(false);

  async function run(kind: Work, task: (current: () => boolean) => Promise<void>) {
    if (opening.current) return;
    const ticket = ++sequence.current;
    const current = () => ticket === sequence.current;
    opening.current = kind === 'play';
    setError('');
    setWork(kind);
    try {
      await task(current);
    } catch (problem) {
      if (current()) setError(problem instanceof Error ? problem.message : '直播加载失败，请重试');
    } finally {
      if (current()) {
        opening.current = false;
        setWork(undefined);
      }
    }
  }

  function select(item: Group) {
    setPassword('');
    setChannels([]);
    setCandidate('');
    setGroup(item);
    if (item.locked) {
      ++sequence.current;
      setError('');
      setWork(undefined);
      return;
    }
    void run('channels', async current => {
      const result = await request('live.channels', {groupId: item.id});
      if (current()) setChannels(result.items);
    });
  }

  function catalog(url?: string) {
    Keyboard.dismiss();
    void run(url ? 'configure' : 'groups', async current => {
      const result = url ? await request('live.configure', {url}) : await request('live.groups');
      if (!current()) return;
      const items: Group[] = result.items;
      setGroups(items);
      setGroup(undefined);
      setChannels([]);
      setPassword('');
      setAddress('');
      setEditing(!items.length);
      const first = items.find(item => !item.locked && item.count !== 0);
      if (first) select(first);
    });
  }

  useEffect(() => {
    catalog();
    return () => { ++sequence.current; };
  }, []);

  function closeEditor() {
    setAddress('');
    setEditing(false);
    setError('');
  }
  useEffect(() => {
    if (!onBackRequest) return;
    onBackRequest.current = () => {
      if (work === 'configure') return true;
      if (!editing || !groups.length) return false;
      closeEditor();
      return true;
    };
    return () => {onBackRequest.current = null;};
  }, [onBackRequest, work, editing, groups.length]);

  function unlock() {
    if (!group?.locked || !password || work) return;
    Keyboard.dismiss();
    void run('unlock', async current => {
      const result = await request('live.unlock', {groupId: group.id, password});
      if (!current()) return;
      const updated = {...group, locked: false};
      setGroups(items => items.map(item => item.id === group.id ? updated : item));
      setGroup(updated);
      setPassword('');
      setChannels(result.items);
    });
  }

  function play(item: Channel) {
    if (work || opening.current) return;
    setCandidate(item.id);
    void run('play', async current => {
      const result = await request('playback.live.open', {channelId: item.id});
      if (!result.handled) throw new Error('频道无法打开，请重试');
      if (current()) setLastOpened(item.id);
    });
  }

  const saving = work === 'configure' || work === 'groups';
  const save = () => {
    if (!work && address.trim()) catalog(address.trim());
  };
  const editor = (
    <View style={[s.stack, {maxWidth:620, width:'100%', alignSelf:'center', paddingTop:16}]}>
      <Title small>{groups.length ? '切换直播订阅' : '添加直播订阅'}</Title>
      <Field accessibilityLabel="直播订阅地址" placeholder="M3U、TXT 或 JSON 订阅地址"
        value={address} onChangeText={setAddress} maxLength={4096} editable={!saving}
        autoComplete="off" importantForAutofill="no" hasTVPreferredFocus={tv}
        keyboardType="url" returnKeyType="done" onSubmitEditing={save}/>
      <View style={s.flow}>
        <Action label={saving ? '正在加载…' : '保存并加载'} primary style={s.grow} disabled={!!work || !address.trim()} onPress={save}/>
        {!!groups.length && <Action label="取消" disabled={saving} onPress={closeEditor}/>}
      </View>
    </View>
  );

  if (!groups.length || editing) {
    return <ScrollView contentContainerStyle={s.page} keyboardShouldPersistTaps="handled">
      {work === 'groups' ? <ActivityIndicator color={c.accent} accessibilityLabel="加载直播分组"/> : editor}
      {!!error && <Note error>{error}</Note>}
      {!!error && !groups.length && <Action label="重新读取直播订阅" onPress={() => catalog()} disabled={!!work}/>}
    </ScrollView>;
  }

  const channel = channels.find(item => item.id === lastOpened);
  return <View style={[s.grow, {gap:8}]}>
    <View style={s.row}>
      <View style={s.grow}><Title small>{channel?.name || '频道分组'}</Title></View>
      <Action label="切换订阅" plain disabled={!!work} onPress={() => {
        setEditing(true); setPassword(''); setError('');
      }}>
        <View style={[s.row,{gap:4}]}><Note>直播订阅</Note><Icon name="chevron" size={16} color={c.faint}/></View>
      </Action>
    </View>
    <View style={[s.grow, {gap:split?32:10, flexDirection:split ? 'row' : 'column'}]}>
      <FlatList key={split ? 'column' : 'strip'} horizontal={!split} data={groups}
        style={split ? {width:'27%', maxWidth:280, flexGrow:0} : {flexGrow:0, flexShrink:0}}
        contentContainerStyle={{gap:split?0:10, paddingBottom:6}} keyExtractor={item => item.id}
        keyboardShouldPersistTaps="handled" showsHorizontalScrollIndicator={false}
        renderItem={({item, index}) => {
          const active = item.id === group?.id;
          const text = item.name + (item.locked ? ' · 需要密码' : '');
          return <Action label={text} plain preferred={tv && index === 0} selected={active}
            disabled={work === 'play' || work === 'unlock'} onPress={() => select(item)}>
            <View style={[s.row,{minHeight:split?56:44, borderBottomWidth:active?2:1,
              borderColor:active?c.accent:split?c.line:c.transparent},split&&{width:'100%'}]}>
              <Text style={{fontWeight:active?'700':'400',fontSize:tv?18:16,color:active?c.accent:c.faint,flexShrink:1}}>{text}</Text>
            </View>
          </Action>;
        }}/>
      <View style={[s.grow, {gap:10}]}>
        {!!error && <Note error>{error}</Note>}
        {!group ? <Note>选择一个分组查看频道</Note> : group.locked ?
          <ScrollView keyboardShouldPersistTaps="handled" contentContainerStyle={[s.page,{maxWidth:520}]}>
            <Title small>{group.name}</Title>
            <Field accessibilityLabel="分组密码" placeholder="分组密码" value={password} secureTextEntry
              maxLength={128} onChangeText={setPassword} editable={!work}
              returnKeyType="done" onSubmitEditing={unlock}/>
            <Action primary label="解锁分组" disabled={!!work || !password} onPress={unlock}/>
          </ScrollView>
          : work === 'channels' ? <ActivityIndicator color={c.accent} accessibilityLabel="加载频道"/> :
          <FlatList key={group.id} data={channels} keyExtractor={item => item.id}
            contentContainerStyle={{paddingBottom:32}}
            ListEmptyComponent={!error ? <Note>此分组暂无频道</Note> : null}
            renderItem={({item, index}) => {
              const active = lastOpened === item.id;
              const color = active ? c.accent : c.ink;
              return <Action label={item.name} plain selected={active} onPress={() => play(item)}>
                <View style={[s.row, {width:'100%', minHeight:56,paddingVertical:10,borderBottomWidth:1,borderColor:c.line}]}>
                  <Text style={{color, fontSize:tv?17:15,maxWidth:'25%',fontVariant:['tabular-nums']}}>
                    {item.number || String(index+1).padStart(2,'0')}
                  </Text>
                  <Text numberOfLines={2} style={[s.grow,{color,fontSize:tv?19:16}]}>{item.name}</Text>
                  {(item.lineCount ?? 0) > 1 && <Note>{item.lineCount} 条线路</Note>}
                  {candidate === item.id && work === 'play' ? <ActivityIndicator color={c.accent}/> :
                    active && <Icon name="check" color={color} size={17}/>}
                </View>
              </Action>;
            }}/>}
      </View>
    </View>
  </View>;
}
