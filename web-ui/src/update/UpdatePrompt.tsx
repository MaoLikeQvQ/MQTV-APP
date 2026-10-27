import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import IconButton from '@mui/material/IconButton';
import LinearProgress from '@mui/material/LinearProgress';
import Typography from '@mui/material/Typography';
import { alpha } from '@mui/material/styles';
import type { UpdatePromptState } from './updatePrompt';

export function UpdatePrompt({
  open = true,
  state,
  onConfirm,
  onCancel,
  onDismiss = onCancel,
}: {
  open?: boolean;
  state: UpdatePromptState | null;
  onConfirm: () => void;
  onCancel: () => void;
  onDismiss?: () => void;
}) {
  const downloading = state?.downloading ?? false;
  const progress = state?.progress ?? -1;
  const determinate = downloading && progress >= 0;
  const notes = state?.notes.trim() ?? '';

  return <Dialog open={open} onClose={onDismiss} fullWidth maxWidth={false} aria-labelledby="update-prompt-title"
    slotProps={{ paper: { sx: { width: 'calc(100% - 32px)', maxWidth: 480, m: 2, borderRadius: '4px' } } }}>
    <DialogTitle id="update-prompt-title" component="h2" sx={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 1, p: '18px 16px 12px 20px', fontSize: 18 }}>
      发现新版本
      <IconButton aria-label="关闭" onClick={onDismiss} sx={{ width: 32, height: 32, color: 'text.secondary' }}><svg width="18" height="18" viewBox="0 0 24 24" aria-hidden="true"><path d="M6 6l12 12M18 6L6 18" fill="none" stroke="currentColor" strokeWidth="2" /></svg></IconButton>
    </DialogTitle>
    <DialogContent sx={{ px: '20px', pt: '4px !important', pb: '16px' }}>
      {state ? <>
        <Box sx={{ display: 'grid', gridTemplateColumns: '1fr auto 1fr', alignItems: 'center', gap: 1.5, py: 1.5 }}>
          <Version label="当前版本" value={state.currentVersion} />
          <Typography aria-hidden="true" sx={{ color: 'text.secondary', fontSize: 18 }}>→</Typography>
          <Version label="新版本" value={state.targetVersion} emphasis />
        </Box>
        <Box component="section" aria-label="更新说明" sx={{ mt: 1.5 }}>
          <Typography component="h3" sx={{ mb: 1, fontSize: 13, lineHeight: '20px', fontWeight: 500, color: 'text.secondary' }}>
            更新说明
          </Typography>
          <Box sx={{ maxHeight: 240, overflowY: 'auto', overscrollBehavior: 'contain', px: 1.5, py: 1.25, borderRadius: '4px', backgroundColor: theme => alpha(theme.palette.divider, 0.28) }}>
            <Typography sx={{ fontSize: 14, lineHeight: 1.8, whiteSpace: 'pre-wrap', overflowWrap: 'anywhere', color: notes ? 'text.primary' : 'text.secondary' }}>
              {notes || '暂无更新说明'}
            </Typography>
          </Box>
        </Box>
        {downloading && <Box sx={{ mt: 2 }}>
          <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.5 }}>
            <LinearProgress aria-label="下载进度" variant={determinate ? 'determinate' : 'indeterminate'} value={determinate ? progress : undefined} sx={{ flex: 1, height: 6, borderRadius: 6 }} />
            {determinate && <Typography aria-live="polite" sx={{ width: 44, textAlign: 'right', color: 'text.secondary', fontSize: 12 }}>{progress}%</Typography>}
          </Box>
          <Typography sx={{ mt: 1, color: 'text.secondary', fontSize: 12, lineHeight: 1.6 }}>
            正在下载更新，关闭弹窗后仍会继续
          </Typography>
        </Box>}
      </> : <Typography role="alert" sx={{ py: 2, fontSize: 14, lineHeight: 1.8, color: 'text.secondary' }}>
        无法读取更新信息，请稍后重试。
      </Typography>}
    </DialogContent>
    {!downloading && <DialogActions sx={{ px: '16px', pb: '16px', pt: 0, gap: 1 }}>
      <Button onClick={onCancel} size="medium" sx={{ minWidth: 72, height: 40, color: 'text.secondary' }}>稍后</Button>
      {state && <Button onClick={onConfirm} variant="contained" size="medium" sx={{ minWidth: 96, height: 40 }}>立即更新</Button>}
    </DialogActions>}
  </Dialog>;
}

function Version({ label, value, emphasis = false }: { label: string; value: string; emphasis?: boolean }) {
  return <Box sx={{ minWidth: 0 }}>
    <Typography sx={{ mb: 0.5, color: 'text.secondary', fontSize: 12, lineHeight: '18px' }}>{label}</Typography>
    <Typography sx={{ color: emphasis ? 'primary.main' : 'text.primary', fontSize: 16, lineHeight: '24px', fontWeight: 500, overflowWrap: 'anywhere' }}>{value}</Typography>
  </Box>;
}
