import { test, expect } from '@playwright/test';

for (const device of [
  { profile: 'phone', width: 390, height: 844 },
  { profile: 'tablet', width: 1280, height: 800 },
]) {
  test(`${device.profile}: restores recent, favorites and my navigation and return paths`, async ({ page }) => {
    await page.setViewportSize({ width: device.width, height: device.height });
    await page.goto(`/?device=${device.profile}`);
    const nav = page.getByRole('navigation', { name: '主导航' });
    await expect(nav.getByRole('button')).toHaveText(['首页', '最近', '收藏', '我的']);
    await nav.getByRole('button', { name: '最近', exact: true }).click();
    await expect(page.getByRole('heading', { name: '最近播放', exact: true })).toBeVisible();
    await expect(nav.getByRole('button', { name: '最近', exact: true })).toHaveAttribute('aria-current', 'page');
    await page.getByRole('button', { name: '继续观看 夏目友人帐' }).click();
    await expect(page.getByRole('button', { name: '第 3 集', exact: true })).toHaveAttribute('aria-pressed', 'true');
    await page.getByRole('button', { name: '返回', exact: true }).click();
    await expect(page.getByRole('heading', { name: '最近播放', exact: true })).toBeVisible();
    await nav.getByRole('button', { name: '收藏', exact: true }).click();
    await expect(page.getByRole('heading', { name: '我的收藏', exact: true })).toBeVisible();
    await page.getByRole('button', { name: '查看 千与千寻' }).click();
    await page.getByRole('button', { name: '返回', exact: true }).click();
    await expect(page.getByRole('heading', { name: '我的收藏', exact: true })).toBeVisible();
    await nav.getByRole('button', { name: '我的', exact: true }).click();
    await expect(page.getByRole('main', { name: '我的', exact: true })).toBeVisible();
    await page.getByRole('button', { name: '版本更新', exact: false }).click();
    await expect(page.getByRole('dialog', { name: '版本更新' })).toBeVisible();
    await expect(page.getByRole('dialog')).toContainText('6.0.1');
    await page.getByRole('button', { name: '关闭', exact: true }).click();
    await page.getByRole('button', { name: '设置', exact: true }).click();
    await expect(page.getByRole('heading', { name: '设置', exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: '不保存观看记录 关闭', exact: true })).toBeVisible();
    await expect(nav.getByRole('button', { name: '我的', exact: true })).toHaveAttribute('aria-current', 'page');
    await page.screenshot({ path: `test-results/previews/${device.profile}-settings.png`, fullPage: true });
    await page.getByRole('button', { name: '返回', exact: true }).click();
    await expect(page.getByRole('main', { name: '我的', exact: true })).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    await page.screenshot({ path: `test-results/previews/${device.profile}-my.png`, fullPage: true });
  });
}

test('navigation keeps the selected page when a tablet enters a narrow split window', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 800 });
  await page.goto('/?device=tablet');
  await page.getByRole('navigation', { name: '主导航' }).getByRole('button', { name: '收藏', exact: true }).click();
  await page.setViewportSize({ width: 550, height: 900 });
  await expect(page.getByRole('heading', { name: '我的收藏', exact: true })).toBeVisible();
  await expect(page.getByRole('navigation', { name: '主导航' }).getByRole('button', { name: '收藏', exact: true })).toHaveAttribute('aria-current', 'page');
  await page.getByRole('navigation', { name: '主导航' }).getByRole('button', { name: '首页', exact: true }).click();
  await expect(page.getByRole('tab', { name: '推荐', exact: true })).toBeVisible();
});
