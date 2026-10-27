import { ButtonBase } from '@mui/material';
import type { PreviewVideo } from '../preview/catalog';

export function PosterCard({ video, onOpen, label, progress, remark, search = false }: {
  video: PreviewVideo; onOpen: () => void; label?: string; progress?: number; remark?: string; search?: boolean;
}) {
  const displayRemark = remark ?? video.remark;
  return <ButtonBase className={`poster-card${search ? ' search-card' : ''}`} aria-label={label ?? `查看 ${video.title}`} onClick={onOpen}>
    <span className={`poster-surface${progress !== undefined ? ' has-progress' : ''}`}><img src={`./posters/${video.image}.jpg`} alt="" loading="lazy" onError={event => { event.currentTarget.style.visibility = 'hidden'; }} />
      {!search && displayRemark && <span className="poster-remark">{displayRemark}</span>}
      {progress !== undefined && <span className="poster-progress"><span style={{ width: `${progress}%` }} /></span>}
    </span>
    <span className="poster-copy"><span className="poster-title">{video.title}</span>{search && <span className="poster-caption">{displayRemark ?? '高清'}</span>}</span>
  </ButtonBase>;
}
