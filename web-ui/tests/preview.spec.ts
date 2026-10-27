import { test, expect } from '@playwright/test';

test('phone navigation keeps category selection when returning from detail', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/?device=phone');
  await page.getByRole('tab', { name: '动漫', exact: true }).click();
  await page.getByRole('button', { name: '查看 夏目友人帐' }).click();
  await expect(page.getByRole('heading', { name: '夏目友人帐' })).toBeVisible();
  await page.getByRole('button', { name: '返回' }).click();
  await expect(page.getByRole('tab', { name: '动漫', exact: true })).toHaveAttribute('aria-selected', 'true');
});

test('search progress changes without replacing visible poster elements', async ({ page }) => {
  await page.goto('/?device=phone');
  await page.getByRole('banner').getByRole('button', { name: '打开搜索' }).click();
  await page.getByRole('searchbox').fill('夏目');
  await page.getByRole('searchbox').press('Enter');
  await expect(page.getByRole('progressbar', { name: '搜索进度' })).toBeVisible();
  const card = page.getByRole('button', { name: '查看 夏目友人帐' });
  await expect(card).toBeVisible();
  await card.evaluate(el => { el.setAttribute('data-preserved', 'yes'); });
  await expect(page.getByRole('progressbar', { name: '搜索进度' })).toBeHidden();
  await expect(card).toHaveAttribute('data-preserved', 'yes');
  await expect(page.getByText('100%', { exact: true })).toHaveCount(0);
  await expect(card.locator('img')).toHaveAttribute('alt', '');
});

test('preview posters load locally and a missing cover never becomes title text', async ({ page }) => {
  await page.goto('/?device=phone');
  const images = page.locator('.poster-surface img');
  for (const image of await images.all()) {
    await image.scrollIntoViewIfNeeded();
    await expect.poll(() => image.evaluate(node => (node as HTMLImageElement).naturalWidth)).toBeGreaterThan(0);
  }
  await page.route('**/posters/natsume.jpg', route => route.fulfill({ status: 404, body: '' }));
  await page.reload();
  await expect(page.locator('.poster-surface').first()).not.toContainText('夏目友人帐');
  await expect(page.locator('.poster-surface').first().locator('.poster-remark')).toHaveText('全12集');
});

for (const device of [
  { name: 'phone portrait', profile: 'phone', width: 390, height: 844, mode: 'phone' },
  { name: 'phone landscape', profile: 'phone', width: 844, height: 390, mode: 'phone' },
  { name: 'tablet portrait', profile: 'tablet', width: 800, height: 1280, mode: 'tablet-compact' },
  { name: 'tablet wide portrait', profile: 'tablet', width: 1024, height: 1366, mode: 'tablet-wide' },
  { name: 'tablet wide', profile: 'tablet', width: 1280, height: 800, mode: 'tablet-wide' },
  { name: 'tablet short landscape', profile: 'tablet', width: 1280, height: 480, mode: 'tablet-wide' },
  { name: 'tablet split', profile: 'tablet', width: 550, height: 900, mode: 'tablet-compact' },
]) {
  test(`${device.name}: complete layout and legacy playback geometry`, async ({ page }) => {
    const errors: string[] = [];
    page.on('pageerror', error => errors.push(error.message));
    await page.setViewportSize({ width: device.width, height: device.height });
    await page.goto(`/?device=${device.profile}`);
    await expect(page.locator('[data-layout]')).toHaveAttribute('data-layout', device.mode);
    await page.screenshot({ path: `test-results/previews/${device.name.replaceAll(' ', '-')}-home.png`, fullPage: true });
    await page.getByRole('button', { name: '查看 夏目友人帐' }).click();
    const box = await page.getByTestId('video-viewport').boundingBox();
    expect(box).not.toBeNull();
    const info = await page.locator('.detail-info').boundingBox();
    if (device.width > device.height) {
      const column = await page.locator('.video-column').boundingBox();
      expect(column!.width / info!.width).toBeCloseTo(3 / 2, 2);
      expect(info!.y).toBe(box!.y);
      expect(info!.x).toBeGreaterThanOrEqual(box!.x + box!.width);
      expect(box!.width / box!.height).toBeCloseTo(16 / 9, 2);
      expect(box!.height).toBeLessThanOrEqual(device.height - 48 - 32);
      expect(box!.y).toBe(64);
      expect(box!.y + box!.height).toBeLessThanOrEqual(device.height - 16);
    } else {
      expect(box!.width).toBe(device.width);
      expect(box!.height).toBe(device.profile === 'tablet' ? device.width * 9 / 16 : 220);
      expect(info!.y).toBeGreaterThanOrEqual(box!.y + box!.height);
    }
    if (device.profile === 'tablet') {
      const sources = await page.locator('.source-strip').boundingBox();
      const sourceButtons = page.locator('.source-strip .source-button');
      for (const button of await sourceButtons.all()) {
        const bounds = await button.boundingBox();
        expect(bounds!.x).toBeGreaterThanOrEqual(sources!.x);
        expect(bounds!.x + bounds!.width).toBeLessThanOrEqual(sources!.x + sources!.width + 1);
      }
      const first = await sourceButtons.first().boundingBox();
      expect(first!.width).toBeLessThanOrEqual(260);
      if (device.width >= 800 && device.height > device.width) {
        const last = await sourceButtons.last().boundingBox();
        expect(last!.y).toBe(first!.y);
        const episodes = page.locator('.detail-info .episode-button');
        expect((await episodes.nth(4).boundingBox())!.y).toBe((await episodes.first().boundingBox())!.y);
      }
    }
    await page.screenshot({ path: `test-results/previews/${device.name.replaceAll(' ', '-')}-detail.png`, fullPage: true });
    if (device.width > device.height) {
      await page.locator('.detail-info .episode-button').last().scrollIntoViewIfNeeded();
      expect(await page.getByTestId('video-viewport').boundingBox()).toEqual(box);
    }
    await page.getByRole('button', { name: '选择播放来源' }).click();
    await expect(page.getByRole('dialog', { name: '播放来源' })).toBeVisible();
    const first = page.getByRole('dialog').getByRole('button', { name: /非凡资源/ });
    await first.click();
    await expect(page.getByRole('dialog')).toBeHidden();
    await page.getByRole('button', { name: '选择全部选集' }).click();
    await expect(page.getByRole('dialog', { name: '选集' })).toBeVisible();
    await page.getByRole('dialog').getByRole('button', { name: '第 12 集', exact: true }).click();
    await expect(page.getByRole('button', { name: '第 12 集', exact: true })).toHaveAttribute('aria-pressed', 'true');
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    expect(errors).toEqual([]);
  });
}

test('tablet resizes between split and compact without losing episode', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 800 });
  await page.goto('/?device=tablet');
  await page.getByRole('button', { name: '查看 夏目友人帐' }).click();
  await page.getByRole('button', { name: '第 3 集', exact: true }).click();
  await page.getByTestId('video-viewport').evaluate(node => node.setAttribute('data-preserved', 'yes'));
  await page.setViewportSize({ width: 800, height: 1100 });
  await expect(page.locator('[data-detail-split]')).toHaveAttribute('data-detail-split', 'false');
  expect((await page.getByTestId('video-viewport').boundingBox())!.height).toBe(450);
  await expect(page.getByRole('button', { name: '第 3 集', exact: true })).toHaveAttribute('aria-pressed', 'true');
  await page.setViewportSize({ width: 1280, height: 800 });
  await expect(page.locator('[data-detail-split]')).toHaveAttribute('data-detail-split', 'true');
  await expect(page.getByRole('button', { name: '第 3 集', exact: true })).toHaveAttribute('aria-pressed', 'true');
  await expect(page.getByTestId('video-viewport')).toHaveAttribute('data-preserved', 'yes');
  await page.setViewportSize({ width: 550, height: 900 });
  await expect(page.locator('[data-layout]')).toHaveAttribute('data-layout', 'tablet-compact');
  await expect(page.getByRole('button', { name: '第 3 集', exact: true })).toHaveAttribute('aria-pressed', 'true');
});

test('review device controls resize the same phone page without losing its route', async ({ page }) => {
  await page.goto('/review.html');
  const app = page.frameLocator('iframe');
  await app.getByRole('button', { name: '查看 夏目友人帐' }).click();
  await app.getByRole('button', { name: '第 3 集', exact: true }).click();
  await page.getByRole('button', { name: '手机横屏', exact: true }).click();
  await expect(app.locator('[data-layout]')).toHaveAttribute('data-layout', 'phone');
  await expect(app.getByRole('button', { name: '第 3 集', exact: true })).toHaveAttribute('aria-pressed', 'true');
});
