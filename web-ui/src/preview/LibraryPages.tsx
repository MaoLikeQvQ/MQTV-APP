import { useState } from 'react';
import { Button, Dialog, DialogActions, DialogContent, DialogTitle, IconButton } from '@mui/material';
import { Icon } from '../components/Icon';
import { PosterCard } from '../components/PosterCard';
import { catalog, type PreviewVideo } from './catalog';

// Visual fixtures only. Room remains the authority for real history and favorites.
const recentRecords = [
  { video: catalog[0], episode: 3, progress: 46 },
  { video: catalog[1], episode: 1, progress: 32 },
  { video: catalog[3], episode: 1, progress: 68 },
];
const favorites = catalog.filter(video => ['natsume', 'spirited-away', 'your-name', 'totoro'].includes(video.id));
type Notice = { title: string; description: string } | null;

function PreviewNotice({ notice, onClose }: { notice: Notice; onClose: () => void }) {
  return <Dialog open={notice !== null} onClose={onClose} fullWidth maxWidth="xs" aria-labelledby="notice-title">
    <DialogTitle id="notice-title">{notice?.title}</DialogTitle>
    <DialogContent><p className="my-action-description">{notice?.description}</p></DialogContent>
    <DialogActions><Button aria-label="关闭" onClick={onClose}>确定</Button></DialogActions>
  </Dialog>;
}

function LibraryToolbar({ title, onAction }: { title: string; onAction: (action: string) => void }) {
  return <div className="library-toolbar"><h1>{title}</h1>
    <IconButton aria-label="同步" onClick={() => onAction('同步')}><Icon name="sync" size={24} /></IconButton>
    <IconButton aria-label="删除" onClick={() => onAction('删除')}><Icon name="delete" size={24} /></IconButton>
  </div>;
}

export function RecentPage({ onOpen }: { onOpen: (video: PreviewVideo, episode: number) => void }) {
  const [notice, setNotice] = useState<Notice>(null);
  return <main className="library-page" aria-label="最近播放">
    <LibraryToolbar title="最近播放" onAction={title => setNotice({ title, description: '当前为界面预览，最近播放记录尚未接入原生数据库。' })} />
    <div className="poster-grid">{recentRecords.map(record => <PosterCard key={record.video.id} video={record.video}
      label={`继续观看 ${record.video.title}`} progress={record.progress} remark={`第${record.episode}集`}
      onOpen={() => onOpen(record.video, record.episode)} />)}</div>
    <PreviewNotice notice={notice} onClose={() => setNotice(null)} />
  </main>;
}

export function FavoritesPage({ onOpen }: { onOpen: (video: PreviewVideo) => void }) {
  const [notice, setNotice] = useState<Notice>(null);
  return <main className="library-page" aria-label="我的收藏">
    <LibraryToolbar title="我的收藏" onAction={title => setNotice({ title, description: '当前为界面预览，收藏记录尚未接入原生数据库。' })} />
    <div className="poster-grid">{favorites.map(video => <PosterCard key={video.id} video={video} onOpen={() => onOpen(video)} />)}</div>
    <PreviewNotice notice={notice} onClose={() => setNotice(null)} />
  </main>;
}
