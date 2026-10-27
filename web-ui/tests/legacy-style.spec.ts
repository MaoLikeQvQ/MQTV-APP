import { test, expect } from '@playwright/test';

test('MUI home uses lightweight text tabs, a short underline and a small logo', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/?device=phone');
  await expect(page.getByRole('button', { name: '打开搜索' })).toHaveText('搜索电影、剧集、动漫…');
  const search = await page.getByRole('button', { name: '打开搜索' }).boundingBox();
  expect(search!.height).toBe(36);
  const tab = page.getByRole('tab', { name: '推荐', exact: true });
  expect((await tab.boundingBox())!.height).toBe(36);
  await expect(tab).toHaveCSS('background-color', 'rgba(0, 0, 0, 0)');
  await expect(tab).toHaveCSS('box-shadow', 'none');
  const underline = await page.locator('.home-tabs .MuiTabs-indicator > span').boundingBox();
  expect(underline!.width).toBe(18);
  expect(underline!.height).toBe(2);
  const logo = await page.locator('.home-logo').boundingBox();
  expect(logo!.width).toBe(22);
  expect(logo!.height).toBe(22);
  const tabs = await page.getByRole('tablist', { name: '影视分类' }).boundingBox();
  const firstPoster = await page.locator('.poster-surface').first().boundingBox();
  expect(firstPoster!.y - (tabs!.y + tabs!.height)).toBeGreaterThanOrEqual(12);
  await expect(page.getByRole('heading', { name: '继续观看', exact: true })).toHaveCount(0);
  const firstCard = page.getByRole('button', { name: '查看 夏目友人帐' });
  const poster = await firstCard.locator('img').boundingBox();
  expect(poster!.width / poster!.height).toBeCloseTo(.75, 2);
  expect((await page.getByRole('navigation', { name: '主导航' }).boundingBox())!.height).toBe(72);
  await page.screenshot({ path: 'test-results/previews/mui-phone-home.png' });
});

test('MUI my screen uses compact entries with a separate version value and no brand panel', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/?device=phone');
  await page.getByRole('navigation').getByRole('button', { name: '我的', exact: true }).click();
  await expect(page.getByRole('banner')).toHaveCount(0);
  await expect(page.getByRole('button', { name: '设置', exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: '版本更新 · 6.0.1', exact: true })).toBeVisible();
  const settings = await page.getByRole('button', { name: '设置', exact: true }).boundingBox();
  expect(settings!.y).toBe(8);
  expect(settings!.height).toBe(60);
  expect((await page.locator('.preference-icon').first().boundingBox())!.width).toBe(24);
  await expect(page.getByRole('main', { name: '我的', exact: true })).toBeVisible();
  await expect(page.locator('.preference-value')).toHaveText('6.0.1');
  await expect(page.getByText('尚未更新 · 每七天自动更新，也可点击手动更新')).toHaveCount(0);
  expect(await page.evaluate(() => document.documentElement.scrollHeight)).toBe(844);
  await page.screenshot({ path: 'test-results/previews/mui-phone-my.png' });
});

test('legacy history uses the poster grid and portrait playback keeps its original fixed height', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/?device=phone');
  await page.getByRole('navigation').getByRole('button', { name: '最近', exact: true }).click();
  await expect(page.getByRole('heading', { name: '最近播放', exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: '同步', exact: true })).toBeVisible();
  await page.getByRole('button', { name: '继续观看 夏目友人帐' }).click();
  expect((await page.getByTestId('video-viewport').boundingBox())!.height).toBe(220);
  await expect(page.getByText('正在播放', { exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: '简介 · 展开', exact: true })).toBeVisible();
  await page.screenshot({ path: 'test-results/previews/legacy-phone-detail.png', fullPage: true });
});

test('landscape phone uses the original 80px rail while keeping phone identity', async ({ page }) => {
  await page.setViewportSize({ width: 844, height: 390 });
  await page.goto('/?device=phone');
  await expect(page.locator('[data-layout]')).toHaveAttribute('data-layout', 'phone');
  const nav = await page.getByRole('navigation', { name: '主导航' }).boundingBox();
  expect(nav!.width).toBe(80);
  expect(nav!.height).toBe(390);
});

test('legacy search chips and detail choices retain compact sizes and neutral source backgrounds', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/?device=phone');
  await page.getByRole('button', { name: '打开搜索' }).click();
  await expect(page.getByRole('heading', { name: '历史', exact: true })).toBeVisible();
  await expect(page.getByRole('heading', { name: '热搜', exact: true })).toBeVisible();
  const term = page.getByRole('button', { name: '夏目', exact: true });
  expect((await term.boundingBox())!.height).toBe(32);
  await term.click();
  await page.getByRole('button', { name: '查看 夏目友人帐' }).click();
  const source = page.locator('.source-strip .source-button').first();
  expect((await source.boundingBox())!.height).toBe(36);
  await expect(source).toHaveCSS('background-color', 'rgb(255, 255, 255)');
  await expect(source).toHaveCSS('border-color', 'rgb(232, 230, 228)');
  await expect(source.locator('.latency')).toHaveCSS('color', 'rgb(23, 107, 53)');
  const episodes = page.locator('.detail-info .episode-button');
  const first = await episodes.nth(0).boundingBox();
  const fourth = await episodes.nth(3).boundingBox();
  const fifth = await episodes.nth(4).boundingBox();
  expect(first!.height).toBe(36);
  expect(fourth!.y).toBe(first!.y);
  expect(fifth!.y).toBe(first!.y + 44);
  await page.getByRole('button', { name: '选择全部选集' }).click();
  const dialog = page.getByRole('dialog', { name: '选集' });
  expect((await dialog.getByRole('button', { name: '第 1 集', exact: true }).boundingBox())!.height).toBe(36);
  await expect(dialog.getByRole('button', { name: '关闭', exact: true })).toBeVisible();
});

test('MUI home supports keyboard categories and keeps its compact header available while scrolling', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 500 });
  await page.goto('/?device=phone');
  const recommend = page.getByRole('tab', { name: '推荐', exact: true });
  await recommend.focus();
  await page.keyboard.press('ArrowRight');
  await expect(page.getByRole('tab', { name: '动漫', exact: true })).toHaveAttribute('aria-selected', 'true');
  await expect(page.getByRole('button', { name: '查看 星际穿越', exact: true })).toHaveCount(0);
  await recommend.click();
  await page.evaluate(() => window.scrollTo(0, 150));
  expect(await page.evaluate(() => scrollY)).toBeGreaterThan(0);
  expect((await page.getByRole('banner').boundingBox())!.y).toBe(0);
  await page.getByRole('button', { name: '打开搜索' }).click();
  await expect(page.getByRole('searchbox')).toBeVisible();
  await page.getByRole('button', { name: '返回', exact: true }).click();
  await expect(recommend).toHaveAttribute('aria-selected', 'true');
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});
