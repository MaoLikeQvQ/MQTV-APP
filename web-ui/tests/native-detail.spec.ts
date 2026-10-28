import { test, expect } from '@playwright/test';

for (const viewport of [{ width: 390, height: 844, profile: 'phone' }, { width: 1280, height: 800, profile: 'tablet' }] as const) {
  test(`native embedded ${viewport.profile} detail reports video placement and real commands`, async ({ page }) => {
    await page.setViewportSize(viewport);
    await page.addInitScript(({ profile }) => {
      const commands: Record<string, unknown>[] = [];
      (window as unknown as { detailCommands: typeof commands }).detailCommands = commands;
      const state = { revision: 7, title: '原生详情影片', episodeTitle: '第2集', playing: true, playWhenReady: true,
        positionMs: 10000, durationMs: 120000, speed: 1, fullscreen: false, buffering: false,
        error: '', canSeek: true, canPrevious: true, canNext: true,
        detail: { remark: '更新至第3集', content: '原生返回的影片简介', favorite: false, deviceProfile: profile },
        sources: [{ id: 'line:0', name: '真实线路', selected: true, enabled: true }],
        episodes: [{ id: 'episode:0', name: '第1集', selected: false }, { id: 'episode:1', name: '第2集', selected: true }] };
      (window as unknown as { detailState: typeof state }).detailState = state;
      window.NativePlayer = { postMessage(message) {
        const command = JSON.parse(message); commands.push(command);
        if (command.action === 'ready') window.dispatchEvent(new CustomEvent('native-player-state', { detail: state }));
        if (command.action === 'favorite') { state.detail.favorite = true; window.dispatchEvent(new CustomEvent('native-player-state', { detail: state })); }
      } };
    }, { profile: viewport.profile });
    await page.goto('/?nativeDetail=1');
    await expect(page.getByRole('heading', { name: '原生详情影片' })).toBeVisible();
    const video = page.locator('[data-native-video-viewport]');
    await expect(video).toBeVisible();
    const box = await video.boundingBox();
    await expect.poll(() => page.evaluate(() => (window as unknown as { detailCommands: Record<string, unknown>[] }).detailCommands.find(x => x.action === 'viewport'))).toMatchObject({ action: 'viewport', viewportWidth: viewport.width, viewportHeight: viewport.height });
    const rectangle = await page.evaluate(() => (window as unknown as { detailCommands: Record<string, unknown>[] }).detailCommands.find(x => x.action === 'viewport'));
    expect(Number(rectangle!.width)).toBeCloseTo(box!.width, 0);
    expect(Number(rectangle!.y)).toBeCloseTo(box!.y, 0);
    await page.getByRole('button', { name: '收藏', exact: true }).click();
    await expect(page.getByRole('button', { name: '取消收藏', exact: true })).toBeVisible();
    await page.getByRole('button', { name: '第1集', exact: true }).click();
    await expect.poll(() => page.evaluate(() => (window as unknown as { detailCommands: Record<string, unknown>[] }).detailCommands.find(x => x.action === 'episode'))).toMatchObject({ action: 'episode', id: 'episode:0', revision: 7 });
    await page.getByRole('button', { name: '选择播放来源' }).click();
    await expect(page.getByRole('dialog', { name: '播放来源' })).toBeVisible();
    await page.evaluate(() => window.dispatchEvent(new Event('native-player-back')));
    await expect(page.getByRole('dialog')).toHaveCount(0);
    expect(await page.evaluate(() => (window as unknown as { detailCommands: Record<string, unknown>[] }).detailCommands.some(x => x.action === 'detailBack'))).toBe(false);
    const placements = await page.evaluate(() => (window as unknown as { detailCommands: Record<string, unknown>[] }).detailCommands.filter(x => x.action === 'viewport').length);
    await page.evaluate(() => {
      const state = (window as unknown as { detailState: Record<string, unknown> }).detailState;
      state.fullscreen = true;
      window.dispatchEvent(new CustomEvent('native-player-state', { detail: state }));
    });
    await page.setViewportSize({ width: viewport.width + 20, height: viewport.height });
    await expect.poll(() => page.evaluate(() => innerWidth)).toBe(viewport.width + 20);
    expect(await page.evaluate(() => (window as unknown as { detailCommands: Record<string, unknown>[] }).detailCommands.filter(x => x.action === 'viewport').length)).toBe(placements);
    await page.evaluate(() => {
      const state = (window as unknown as { detailState: Record<string, unknown> }).detailState;
      state.fullscreen = false;
      window.dispatchEvent(new CustomEvent('native-player-state', { detail: state }));
    });
    await expect.poll(() => page.evaluate(() => (window as unknown as { detailCommands: Record<string, unknown>[] }).detailCommands.filter(x => x.action === 'viewport').at(-1)?.viewportWidth)).toBe(viewport.width + 20);
    await page.getByRole('button', { name: '返回', exact: true }).click();
    await expect.poll(() => page.evaluate(() => (window as unknown as { detailCommands: Record<string, unknown>[] }).detailCommands.some(x => x.action === 'detailBack'))).toBe(true);
  });
}
