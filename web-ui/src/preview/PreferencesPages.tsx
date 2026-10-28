import { useState, type ComponentProps } from 'react';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import IconButton from '@mui/material/IconButton';
import List from '@mui/material/List';
import ListItem from '@mui/material/ListItem';
import ListItemButton from '@mui/material/ListItemButton';
import ListItemIcon from '@mui/material/ListItemIcon';
import ListItemText from '@mui/material/ListItemText';
import Toolbar from '@mui/material/Toolbar';
import Typography from '@mui/material/Typography';
import { alpha, styled } from '@mui/material/styles';
import { Icon } from '../components/Icon';
import { UpdatePrompt } from '../update/UpdatePrompt.tsx';
import type { UpdatePromptState } from '../update/updatePrompt';

type IconName = ComponentProps<typeof Icon>['name'];
type Notice = { title: string; description: string } | null;

export const PreferencesPage = styled('main')(({ theme }) => ({
  minHeight: '100dvh', backgroundColor: theme.palette.background.default,
  '.has-bottom-nav &': { minHeight: 'calc(100dvh - 72px - env(safe-area-inset-bottom))' },
  '& .preferences-toolbar': {
    position: 'sticky', top: 0, zIndex: 2, minHeight: 56, padding: 0,
    backgroundColor: theme.palette.background.default,
    borderBottom: `1px solid ${alpha(theme.palette.divider, .65)}`,
  },
  '& .preferences-toolbar-inner': { display: 'flex', alignItems: 'center', gap: 8, maxWidth: 760, width: '100%', margin: '0 auto', padding: '4px 16px' },
  '& .preferences-title': { fontSize: 20, fontWeight: 500, lineHeight: '28px' },
  '& .preferences-back': { width: 36, height: 36, marginLeft: -8, color: theme.palette.text.primary },
  '& .preferences-content': { maxWidth: 760, margin: '0 auto', padding: 16 },
  '[data-device-profile="tablet"] &': {
    '& .preferences-toolbar-inner, & .preferences-content': { maxWidth: 'none' },
  },
  '& .preferences-section + .preferences-section': { marginTop: 20 },
  '& .preferences-section-title': { fontSize: 13, lineHeight: '20px', fontWeight: 500, color: theme.palette.text.secondary, margin: '0 0 8px 4px' },
  '& .preference-item': {
    position: 'relative',
    '&:not(:last-child)::after': { content: '""', position: 'absolute', left: 40, right: 4, bottom: 0, height: 1, backgroundColor: alpha(theme.palette.divider, .6), pointerEvents: 'none' },
  },
  '& .preference-button': {
    minHeight: 60, padding: '14px 4px', gap: 12, borderRadius: 4, color: theme.palette.text.primary,
    '&:hover': { backgroundColor: alpha(theme.palette.primary.main, .035) },
    '&.Mui-focusVisible': { backgroundColor: alpha(theme.palette.primary.main, .06), outline: `2px solid ${theme.palette.primary.main}`, outlineOffset: -2 },
  },
  '& .preference-leading': { minWidth: 24 },
  '& .preference-icon': { width: 24, height: 24, display: 'grid', placeItems: 'center', color: theme.palette.text.secondary },
  '& .preference-copy': { margin: 0, minWidth: 0 },
  '& .preference-label': { fontSize: 15, lineHeight: '22px', fontWeight: 500 },
  '& .preference-value': { fontSize: 13, lineHeight: '20px', color: theme.palette.text.secondary, textAlign: 'right', flexShrink: 0, marginLeft: 8 },
  '& .preference-chevron': { display: 'flex', color: theme.palette.text.secondary, flexShrink: 0 },
  '&.my-page': {
    '& .preferences-content': { paddingTop: 8 },
  },
}));

export function PreferenceRow({ label, icon, value, accessibleLabel, onClick }: {
  label: string; icon: IconName; value?: string; accessibleLabel?: string; onClick: () => void;
}) {
  return <ListItem className="preference-item" disablePadding>
    <ListItemButton component="button" type="button" className="preference-button" onClick={onClick}
      aria-label={accessibleLabel ?? [label, value].filter(Boolean).join(' ')}>
      <ListItemIcon className="preference-leading"><Box className="preference-icon"><Icon name={icon} size={20} /></Box></ListItemIcon>
      <ListItemText className="preference-copy" primary={<Typography component="span" className="preference-label">{label}</Typography>} />
      {value && <Typography component="span" className="preference-value">{value}</Typography>}
      <Box component="span" className="preference-chevron" aria-hidden="true"><Icon name="chevron" size={18} /></Box>
    </ListItemButton>
  </ListItem>;
}

function PreferencesNotice({ notice, onClose }: { notice: Notice; onClose: () => void }) {
  return <Dialog open={notice !== null} onClose={onClose} fullWidth maxWidth="xs" aria-labelledby="preferences-notice-title"
    slotProps={{ paper: { sx: { width: 'calc(100% - 32px)', maxWidth: 480, m: 2, borderRadius: '4px' } } }}>
    <DialogTitle id="preferences-notice-title" sx={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 1, p: '12px 12px 8px 20px', fontSize: 16 }}>
      {notice?.title}<IconButton aria-label="关闭" onClick={onClose} sx={{ width: 32, height: 32 }}><Icon name="close" size={18} /></IconButton>
    </DialogTitle>
    <DialogContent sx={{ px: '20px', pb: '12px' }}><Typography sx={{ fontSize: 14, lineHeight: 1.8, color: 'text.secondary' }}>{notice?.description}</Typography></DialogContent>
    <DialogActions sx={{ px: '16px', pb: '12px' }}><Button onClick={onClose} size="small" sx={{ minWidth: 64, height: 36 }}>知道了</Button></DialogActions>
  </Dialog>;
}

export function MyPage({ onSettings }: { onSettings: () => void }) {
  const [notice, setNotice] = useState<Notice>(null);
  const [updatePromptOpen, setUpdatePromptOpen] = useState(false);
  const updatePreview: UpdatePromptState = {
    currentVersion: '6.0.1', targetVersion: '6.0.2', notes: '修复播放稳定性\n优化搜索体验', downloading: false, progress: 0,
  };
  return <PreferencesPage className="preferences-page my-page" aria-label="我的">
    <Box className="preferences-content">
      <List disablePadding aria-label="应用入口">
        <PreferenceRow label="设置" icon="settings" onClick={onSettings} />
        <PreferenceRow label="版本更新" icon="info" value="6.0.1" accessibleLabel="版本更新 · 6.0.1"
          onClick={() => setUpdatePromptOpen(true)} />
        <PreferenceRow label="资源更新" icon="network" onClick={() => setNotice({ title: '资源更新', description: '界面预览不执行资源更新，现有应用的资源配置保持不变。' })} />
      </List>
    </Box>
    <PreferencesNotice notice={notice} onClose={() => setNotice(null)} />
    <UpdatePrompt state={updatePreview} open={updatePromptOpen} onConfirm={() => setUpdatePromptOpen(false)} onCancel={() => setUpdatePromptOpen(false)} />
  </PreferencesPage>;
}

const settingsGroups = [
  { title: '播放与显示', rows: [
    { label: '播放设置', icon: 'player' }, { label: '弹幕设置', icon: 'danmaku' },
    { label: '不保存观看记录', icon: 'privacy', value: '关闭' }, { label: '海报大小', icon: 'grid', value: '大' },
    { label: '界面配色', icon: 'palette', value: '默认配色' },
  ] },
  { title: '存储', rows: [{ label: '清理缓存', icon: 'delete' }] },
  { title: '备份与恢复', rows: [{ label: '备份设置', icon: 'sync' }, { label: '恢复备份', icon: 'reset' }] },
] as const;

export function SettingsPage({ onBack }: { onBack: () => void }) {
  const [notice, setNotice] = useState<Notice>(null);
  return <PreferencesPage className="preferences-page" aria-label="设置">
    <Toolbar className="preferences-toolbar" disableGutters><Box className="preferences-toolbar-inner">
      <IconButton className="preferences-back" aria-label="返回" onClick={onBack}><Icon name="back" size={20} /></IconButton>
      <Typography component="h1" className="preferences-title">设置</Typography>
    </Box></Toolbar>
    <Box className="preferences-content">{settingsGroups.map(group => <Box component="section" className="preferences-section" aria-label={group.title} key={group.title}>
      <Typography component="h2" className="preferences-section-title">{group.title}</Typography>
      <List disablePadding>
        {group.rows.map(item => <PreferenceRow key={item.label} label={item.label} icon={item.icon} value={'value' in item ? item.value : undefined}
          onClick={() => setNotice({ title: item.label, description: '当前为界面预览，此项尚未连接原生设置。' })} />)}
      </List>
    </Box>)}</Box>
    <PreferencesNotice notice={notice} onClose={() => setNotice(null)} />
  </PreferencesPage>;
}
