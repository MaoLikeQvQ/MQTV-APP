import { expect, test } from '@playwright/test';

for (const surface of ['nativeDetail', 'nativePlayer'] as const) {
  test(`${surface} shows filenames and stable numbered episodes while scanning appends`, async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    await page.addInitScript(() => {
      const commands: Record<string, unknown>[] = [];
      const state = {
        revision: 1, title: '扫描中的影片', episodeTitle: '01 4K.mp4', playing: true, playWhenReady: true,
        positionMs: 10000, durationMs: 120000, speed: 1, fullscreen: false, buffering: false,
        error: '', canSeek: true, canPrevious: false, canNext: true,
        detail: { remark: '', content: '', favorite: false, deviceProfile: 'phone', scanning: true },
        sources: [{ id: 'line:0', name: '播放线路', selected: true, enabled: true }],
        episodes: [
          { id: 'file:one', name: '分享目录 / [01-73集][4K] / 01 4K.mp4', selected: true },
          { id: 'file:two', name: '目录\\另一个目录\\02 很长的原始视频文件名完整版.mkv', selected: false },
        ],
      };
      (window as unknown as { episodeCommands: typeof commands; episodeState: typeof state }).episodeCommands = commands;
      (window as unknown as { episodeState: typeof state }).episodeState = state;
      window.NativePlayer = { postMessage(message) {
        const command = JSON.parse(message); commands.push(command);
        if (command.action === 'ready') window.dispatchEvent(new CustomEvent('native-player-state', { detail: state }));
      } };
    });
    await page.goto(`/?${surface}=1`);
    if (surface === 'nativePlayer') await page.getByRole('button', { name: '选集', exact: true }).click();
    const first = page.getByRole('button', { name: '01 4K.mp4', exact: true });
    const second = page.getByRole('button', { name: '02 很长的原始视频文件名完整版.mkv', exact: true });
    await expect(first).toHaveAttribute('title', '01 4K.mp4');
    await expect(first.locator('.episode-number')).toHaveText('1');
    await expect(first.locator('.episode-name')).toHaveText('01 4K.mp4');
    await expect(first).toHaveAttribute('aria-pressed', 'true');
    await expect(second.locator('.episode-number')).toHaveText('2');
    await expect(second.locator('.episode-name')).toHaveCSS('white-space', 'nowrap');
    await expect(second.locator('.episode-name')).toHaveCSS('text-overflow', 'ellipsis');
    await expect(page.getByRole('status', { name: '' }).filter({ hasText: '正在扫描' })).toBeVisible();
    if (surface === 'nativeDetail') {
      await page.getByRole('button', { name: '倒序', exact: true }).click();
      await expect(page.locator('.episode-grid .episode-number')).toHaveText(['2', '1']);
    }
    await page.evaluate(() => {
      const state = (window as unknown as { episodeState: Record<string, unknown> }).episodeState;
      const detail = state.detail as Record<string, unknown>;
      const episodes = state.episodes as Record<string, unknown>[];
      state.revision = 2; detail.scanning = false; detail.scanError = '后续目录请求失败，已有选集仍可播放';
      episodes.push({ id: 'file:three', name: '新扫描目录 / 03.mp4', selected: false });
      window.dispatchEvent(new CustomEvent('native-player-state', { detail: state }));
    });
    await expect(page.getByRole('button', { name: '03.mp4', exact: true }).locator('.episode-number')).toHaveText('3');
    await expect(first.locator('.episode-number')).toHaveText('1');
    await expect(first).toHaveAttribute('aria-pressed', 'true');
    await expect(page.getByText('正在扫描…', { exact: true })).toHaveCount(0);
    await expect(page.getByRole('status').filter({ hasText: '扫描未完成：后续目录请求失败，已有选集仍可播放' })).toBeVisible();
    if (surface === 'nativeDetail') await expect(page.locator('.episode-grid .episode-number')).toHaveText(['3', '2', '1']);
    expect(await page.evaluate(() => (window as unknown as { episodeCommands: Record<string, unknown>[] }).episodeCommands.filter(command => command.action === 'episode'))).toEqual([]);
    await page.screenshot({ path: `test-results/previews/${surface}-episode-filenames.png`, animations: 'disabled' });
    await second.click();
    await expect.poll(() => page.evaluate(() => (window as unknown as { episodeCommands: Record<string, unknown>[] }).episodeCommands.find(command => command.action === 'episode'))).toMatchObject({ action: 'episode', id: 'file:two', revision: 2 });
  });
}
