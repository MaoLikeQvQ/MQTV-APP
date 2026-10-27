import { test, expect } from '@playwright/test';

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => {
    window.NativePlayer = { postMessage(message) {
      const command = JSON.parse(message);
      if (command.action === 'ready') window.dispatchEvent(new CustomEvent('native-player-state', { detail: {
        revision: 1, title: '播放测试', episodeTitle: '第1集', playing: true,
        positionMs: 10000, durationMs: 120000, speed: 1, fullscreen: false, buffering: false,
        error: '', canSeek: true, canPrevious: false, canNext: true,
        sources: [{ id: 'line:0', name: '测试线路', selected: true, enabled: true }],
        episodes: [{ id: 'episode:0', name: '第1集', selected: true }],
      } }));
    } };
  });
  await page.setViewportSize({ width: 900, height: 500 });
  await page.goto('/?nativePlayer=1');
});

test('tap toggles controls and idle hides without hiding buffering', async ({ page }) => {
  const controls = page.getByRole('group', { name: '播放器控件' });
  await expect(controls).toBeVisible();
  await page.locator('[data-testid="native-player-controls"]').click({ position: { x: 80, y: 110 } });
  await expect(controls).toBeHidden();
  await page.locator('[data-testid="native-player-controls"]').click({ position: { x: 80, y: 110 } });
  await expect(controls).toBeVisible();
  await page.getByRole('button', { name: '暂停', exact: true }).click();
  await expect(controls).toBeVisible();
  await expect(controls).toBeHidden({ timeout: 4500 });
  await page.evaluate(() => window.dispatchEvent(new CustomEvent('native-player-state', { detail: {
    revision: 1, title: '播放测试', episodeTitle: '第1集', playing: false, buffering: true,
    positionMs: 10000, durationMs: 120000, speed: 1, fullscreen: false, error: '',
    canSeek: true, canPrevious: false, canNext: true, sources: [], episodes: [],
  } })));
  await expect(page.getByText('缓冲中…', { exact: true })).toBeVisible();
  await expect(page.getByRole('progressbar')).toHaveCount(1);
  await expect(controls).toBeHidden();
});

test('panels suspend timeout, closing restarts it and native show restores controls', async ({ page }) => {
  const controls = page.getByRole('group', { name: '播放器控件' });
  await page.getByRole('button', { name: '选集', exact: true }).click();
  await page.waitForTimeout(3500);
  await expect(page.getByRole('dialog', { name: '播放线路与选集' })).toBeVisible();
  await page.getByRole('button', { name: '关闭选集' }).click();
  await expect(controls).toBeVisible();
  await expect(controls).toBeHidden({ timeout: 4500 });
  await page.evaluate(() => window.dispatchEvent(new Event('native-player-show')));
  await expect(controls).toBeVisible();
  await page.getByRole('button', { name: '播放倍速' }).click();
  await page.waitForTimeout(3500);
  await expect(page.getByRole('menu', { name: '倍速选项' })).toBeVisible();
  await page.getByRole('menuitem', { name: '1.5×', exact: true }).click();
  await expect(controls).toBeVisible();
  await expect(controls).toBeHidden({ timeout: 4500 });
});

for (const viewport of [{ width: 390, height: 220 }, { width: 915, height: 412 }]) {
  test(`buffering stays centered with controls shown or hidden at ${viewport.width}x${viewport.height}`, async ({ page }) => {
    await page.setViewportSize(viewport);
    await page.evaluate(() => {
      (window as unknown as { commands: unknown[] }).commands = [];
      window.NativePlayer = { postMessage: message => (window as unknown as { commands: unknown[] }).commands.push(JSON.parse(message)) };
    });
    await page.evaluate(() => window.dispatchEvent(new CustomEvent('native-player-state', { detail: {
      revision: 1, title: '播放测试', episodeTitle: '第1集', playing: false, playWhenReady: true, buffering: true,
      positionMs: 10000, durationMs: 120000, speed: 1, fullscreen: innerWidth > 600,
      networkSpeed: '512 KB/s', error: '', canSeek: true, canPrevious: true, canNext: true, sources: [], episodes: [],
    } })));
    await expect(page.getByText('512 KB/s', { exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: '暂停', exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: '上一集', exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: '下一集', exact: true })).toBeVisible();
    const status = await page.getByRole('status').boundingBox();
    expect(status!.x + status!.width / 2).toBeCloseTo(viewport.width / 2, 0);
    expect(status!.y + status!.height / 2).toBeCloseTo(viewport.height / 2, 0);
    await page.getByRole('button', { name: '暂停', exact: true }).click();
    expect(await page.evaluate(() => (window as unknown as { commands: unknown[] }).commands)).toContainEqual({ action: 'pause' });
    await page.evaluate(() => window.dispatchEvent(new Event('native-player-hide')));
    await expect(page.getByText('512 KB/s', { exact: true })).toBeVisible();
    await expect(page.getByRole('progressbar')).toHaveCount(1);
    await expect.poll(async () => {
      const rect = await page.getByRole('status').boundingBox();
      return Math.abs(rect!.y + rect!.height / 2 - viewport.height / 2);
    }).toBeLessThan(1);
    await page.evaluate(() => window.dispatchEvent(new Event('native-player-show')));
    await expect.poll(async () => {
      const status = await page.getByRole('status').boundingBox();
      return Math.abs(status!.y + status!.height / 2 - viewport.height / 2);
    }).toBeLessThan(1);
    await page.evaluate(() => window.dispatchEvent(new CustomEvent('native-player-state', { detail: {
      revision: 1, title: '播放测试', episodeTitle: '第1集', playing: false, buffering: false,
      positionMs: 10000, durationMs: 120000, speed: 1, fullscreen: false,
      networkSpeed: '', error: '', canSeek: true, canPrevious: true, canNext: true, sources: [], episodes: [],
    } })));
    await expect(page.getByRole('progressbar')).toHaveCount(0);
    await expect(page.getByText('512 KB/s', { exact: true })).toHaveCount(0);
    await page.evaluate(() => window.dispatchEvent(new Event('native-player-show')));
    await expect(page.getByRole('button', { name: '播放', exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: '上一集', exact: true })).toBeVisible();
  });
}

test('episode drawer enters from the right without crossing its settled position', async ({ page }) => {
  const frames = await page.evaluate(async () => {
    const frames: { x: number; right: number; width: number; scroll: number }[] = [];
    document.querySelector<HTMLButtonElement>('[aria-label="选集"]')!.click();
    await new Promise<void>(resolve => {
      const start = performance.now();
      function sample() {
        const rect = document.querySelector('[role="dialog"]')?.getBoundingClientRect();
        if (rect) frames.push({ x: rect.x, right: rect.right, width: rect.width,
          scroll: document.querySelector('[data-testid="native-player-controls"]')!.scrollLeft });
        if (performance.now() - start < 450) requestAnimationFrame(sample);
        else resolve();
      }
      requestAnimationFrame(sample);
    });
    return frames;
  });
  expect(frames.length).toBeGreaterThan(2);
  const final = frames.at(-1)!;
  expect(final.right).toBeCloseTo(900, 0);
  for (const frame of frames) {
    expect(frame.x).toBeGreaterThanOrEqual(final.x - 1);
    expect(frame.scroll).toBe(0);
  }
});

test('speed, transport and buffering use plain controls without filled backgrounds', async ({ page }) => {
  const backgrounds = await page.evaluate(() => [
    document.querySelector('.player-main-button')!, document.querySelector('[aria-label="播放倍速"]')!,
  ].map(node => getComputedStyle(node).backgroundColor));
  expect(backgrounds).toEqual(['rgba(0, 0, 0, 0)', 'rgba(0, 0, 0, 0)']);
  await page.getByRole('button', { name: '暂停', exact: true }).hover();
  expect(await page.locator('.player-main-button').evaluate(node => getComputedStyle(node).backgroundColor)).toBe('rgba(0, 0, 0, 0)');
  await page.getByRole('button', { name: '播放倍速' }).hover();
  expect(await page.getByRole('button', { name: '播放倍速' }).evaluate(node => getComputedStyle(node).backgroundColor)).toBe('rgba(0, 0, 0, 0)');
});

test('controls fade through intermediate opacity without scaling', async ({ page }) => {
  const samples = await page.evaluate(async () => {
    const control = document.querySelector<HTMLElement>('.player-controls')!;
    const sample = () => ({ opacity: Number(getComputedStyle(control).opacity), transform: getComputedStyle(control).transform });
    window.dispatchEvent(new Event('native-player-hide'));
    await new Promise(resolve => setTimeout(resolve, 240));
    const hidden = sample();
    window.dispatchEvent(new Event('native-player-show'));
    const entering = [];
    const start = performance.now();
    while (performance.now() - start < 240) {
      await new Promise(requestAnimationFrame);
      entering.push(sample());
    }
    return { hidden, entering, shown: sample() };
  });
  expect(samples.hidden.opacity).toBe(0);
  expect(samples.shown.opacity).toBe(1);
  expect(samples.entering.some(frame => frame.opacity > 0 && frame.opacity < 1)).toBe(true);
  expect(samples.entering.every(frame => frame.transform === 'none')).toBe(true);
});

test('player gestures send temporary speed and left brightness / right volume without toggling controls', async ({ page }) => {
  await page.evaluate(() => {
    (window as unknown as { commands: unknown[] }).commands = [];
    window.NativePlayer = { postMessage: message => (window as unknown as { commands: unknown[] }).commands.push(JSON.parse(message)) };
  });
  const surface = page.getByTestId('native-player-controls');
  await page.mouse.move(100, 120); await page.mouse.down(); await page.waitForTimeout(650);
  await expect.poll(() => page.evaluate(() => (window as unknown as { commands: unknown[] }).commands)).toContainEqual({ action: 'gestureSpeedStart' });
  await page.mouse.up();
  await expect.poll(() => page.evaluate(() => (window as unknown as { commands: unknown[] }).commands)).toContainEqual({ action: 'gestureEnd' });
  await page.mouse.move(100, 200); await page.mouse.down(); await page.mouse.move(100, 120); await page.mouse.up();
  await page.mouse.move(800, 200); await page.mouse.down(); await page.mouse.move(800, 120); await page.mouse.up();
  const commands = await page.evaluate(() => (window as unknown as { commands: { action: string; kind?: string }[] }).commands);
  expect(commands.filter(item => item.action === 'gestureAdjust').map(item => item.kind)).toEqual(['brightness', 'volume']);
  await expect(surface).toHaveAttribute('data-controls-visible', 'true');
});

test('long press speed feedback has no background while adjustment feedback keeps its background', async ({ page }) => {
  const state = {
    revision: 1, title: '播放测试', episodeTitle: '第1集', playing: true,
    positionMs: 10000, durationMs: 120000, speed: 2, fullscreen: false, buffering: false,
    error: '', canSeek: true, canPrevious: false, canNext: true, sources: [], episodes: [],
  };
  await page.evaluate(detail => window.dispatchEvent(new CustomEvent('native-player-state', { detail })),
    { ...state, gestureFeedback: '2× 倍速播放中', gestureSpeedActive: true });
  await expect(page.getByText('2× 倍速播放中')).toHaveCSS('background-color', 'rgba(0, 0, 0, 0)');
  await page.evaluate(detail => window.dispatchEvent(new CustomEvent('native-player-state', { detail })),
    { ...state, gestureFeedback: '亮度 50%', gestureSpeedActive: false });
  await expect(page.getByText('亮度 50%')).toHaveCSS('background-color', 'rgba(0, 0, 0, 0.7)');
});
