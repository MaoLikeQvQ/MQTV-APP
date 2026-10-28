import AppBar from '@mui/material/AppBar';
import Box from '@mui/material/Box';
import ButtonBase from '@mui/material/ButtonBase';
import Card from '@mui/material/Card';
import Paper from '@mui/material/Paper';
import Tab from '@mui/material/Tab';
import Tabs from '@mui/material/Tabs';
import Toolbar from '@mui/material/Toolbar';
import Typography from '@mui/material/Typography';
import { alpha, styled } from '@mui/material/styles';
import { Icon } from '../components/Icon';
import { PosterCard, type PosterVideo } from '../components/PosterCard';
import { channels } from './catalog';

const HomeBar = styled(AppBar)(({ theme }) => ({
  // A screen-local skin: legacy search, detail and library dimensions stay independent.
  color: theme.palette.text.primary,
  backgroundColor: theme.palette.background.default,
  borderBottom: `1px solid ${alpha(theme.palette.divider, .65)}`,
  boxShadow: 'none',
  zIndex: 2,
  '& .home-toolbar': { minHeight: 56, padding: '8px 16px', gap: 8 },
  '& .home-logo': { width: 22, height: 22, objectFit: 'contain', flexShrink: 0 },
  '& .home-search.MuiButtonBase-root': {
    display: 'flex', flex: 1, minWidth: 0, height: 36, borderRadius: 4,
    justifyContent: 'flex-start', padding: '0 12px', gap: 8,
    borderColor: theme.palette.divider, backgroundColor: theme.palette.background.paper,
    color: theme.palette.text.secondary, fontSize: 14,
    transition: theme.transitions.create(['background-color', 'box-shadow'], { duration: 140 }),
    '&:hover': { backgroundColor: alpha(theme.palette.primary.main, .035) },
    '&.Mui-focusVisible': { outline: `2px solid ${theme.palette.primary.main}`, outlineOffset: 2 },
  },
  '& .home-search-copy': { overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap', fontSize: 14 },
  '& .home-categories': { padding: '0 12px 8px' },
  '& .home-tabs': {
    minHeight: 36, backgroundColor: 'transparent',
    '& .MuiTabs-indicator': {
      display: 'flex', justifyContent: 'center', height: 2, bottom: 1, backgroundColor: 'transparent',
      '& > span': { width: 18, height: 2, borderRadius: 1, backgroundColor: theme.palette.primary.main },
    },
  },
  '& .home-category': {
    minWidth: 64, minHeight: 36, height: 36, padding: '0 16px', margin: 0,
    fontSize: 14, lineHeight: '20px', color: theme.palette.text.secondary, borderRadius: 4,
    transition: theme.transitions.create('color', { duration: 140 }),
    '&.Mui-selected': {
      color: theme.palette.primary.main, backgroundColor: 'transparent', fontWeight: 500,
    },
    '&.Mui-focusVisible': { outline: `2px solid ${theme.palette.primary.main}`, outlineOffset: -2 },
  },
  '[data-orientation="landscape"] & .home-toolbar': { minHeight: 48, paddingTop: 6, paddingBottom: 6 },
}));

const HomeGrid = styled(Box)(({ theme }) => ({
  display: 'grid',
  gridTemplateColumns: 'repeat(var(--poster-columns), minmax(0, 1fr))',
  gap: '8px', padding: '12px 16px 24px',
  '& .home-card': { minWidth: 0, border: 0, borderRadius: 4, background: 'transparent', overflow: 'visible', boxShadow: 'none' },
  '& .poster-card.MuiButtonBase-root': { width: '100%', margin: 0, borderRadius: 4 },
  '& .poster-surface': {
    width: '100%', borderRadius: 4, backgroundColor: theme.palette.action.hover,
    boxShadow: `inset 0 0 0 1px ${alpha(theme.palette.text.primary, .06)}`,
    transition: theme.transitions.create('box-shadow', { duration: 140 }),
  },
  '& .poster-title': { padding: '7px 0 3px', color: theme.palette.text.primary, fontSize: 14, lineHeight: '20px', fontWeight: 500 },
  '& .poster-card.Mui-focusVisible': { outline: `2px solid ${theme.palette.primary.main}`, outlineOffset: 3 },
  '@media (hover: hover)': {
    '& .poster-card:hover .poster-surface': { boxShadow: `0 2px 8px ${alpha(theme.palette.text.primary, .16)}` },
    '& .poster-card:hover .poster-title': { color: theme.palette.primary.main },
  },
  '& .poster-card:active .poster-surface': { opacity: .9 },
}));

export function HomePage<T extends PosterVideo, C extends string>({ channel, videos, onChannelChange, onSearch, onOpen, channelItems }: {
  channel: C;
  videos: T[];
  onChannelChange: (channel: C) => void;
  onSearch: () => void;
  onOpen: (video: T) => void;
  channelItems?: readonly { key: C; label: string }[];
}) {
  return <>
    <HomeBar position="sticky" elevation={0}>
      <Toolbar className="home-toolbar" disableGutters>
        <img className="home-logo" src="./brand.svg" alt="" />
        <Paper component={ButtonBase} className="home-search" variant="outlined" aria-label="打开搜索" onClick={onSearch}>
          <Icon name="search" size={20} /><Typography component="span" className="home-search-copy">搜索电影、剧集、动漫…</Typography>
        </Paper>
      </Toolbar>
      <Box className="home-categories">
        <Tabs className="home-tabs" value={channel} onChange={(_, value: C) => onChannelChange(value)}
          slotProps={{ indicator: { children: <span /> } }} selectionFollowsFocus aria-label="影视分类">
          {(channelItems ?? channels).map(item => <Tab className="home-category" key={item.key} label={item.label} value={item.key} />)}
        </Tabs>
      </Box>
    </HomeBar>
    <Box component="main" className="home-page" aria-label="首页">
      <HomeGrid className="home-poster-grid">
        {videos.map(video => <Card className="home-card" key={video.id} elevation={0}>
          <PosterCard video={video} onOpen={() => onOpen(video)} />
        </Card>)}
      </HomeGrid>
    </Box>
  </>;
}
