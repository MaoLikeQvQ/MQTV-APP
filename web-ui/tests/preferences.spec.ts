import { test, expect } from '@playwright/test';

for (const viewport of [
  { name: 'phone-portrait', device: 'phone', width: 390, height: 844 },
  { name: 'phone-landscape', device: 'phone', width: 844, height: 390 },
  { name: 'tablet-portrait', device: 'tablet', width: 800, height: 1100 },
  { name: 'tablet-landscape', device: 'tablet', width: 1280, height: 800 },
  { name: 'tablet-split', device: 'tablet', width: 550, height: 900 },
]) {
  test(`${viewport.name}: MUI preferences keeps every entry and supports dialogs and return`, async ({ page }) => {
    const errors: string[] = [];
    page.on('pageerror', error => errors.push(error.message));
    await page.setViewportSize({ width: viewport.width, height: viewport.height });
    await page.goto(`/?device=${viewport.device}`);
    const checkContentBounds = async () => {
      const content = (await page.locator('.preferences-content').boundingBox())!;
      const container = (await page.locator('.page-container').boundingBox())!;
      if (viewport.device === 'tablet') {
        expect(content.x).toBe(container.x);
        expect(content.width).toBe(container.width);
      } else {
        expect(content.width).toBeLessThanOrEqual(760);
      }
    };
    const nav = page.getByRole('navigation', { name: '主导航' });
    await nav.getByRole('button', { name: '我的', exact: true }).click();
    await expect(page.getByRole('main', { name: '我的', exact: true })).toBeVisible();
    await expect(page.getByRole('heading', { name: '我的', exact: true })).toHaveCount(0);
    await checkContentBounds();
    for (const name of ['版本更新 · 6.0.1', '资源更新']) {
      await page.getByRole('button', { name, exact: true }).click();
      const dialog = page.getByRole('dialog');
      await expect(dialog).toBeVisible();
      const box = await dialog.boundingBox();
      expect(box!.width).toBeLessThanOrEqual(480);
      expect(box!.x).toBeGreaterThanOrEqual(16);
      await dialog.getByRole('button', { name: '关闭', exact: true }).click();
      await expect(dialog).toBeHidden();
    }
    await page.mouse.move(0, 0);
    await expect(page.locator('.MuiTouchRipple-ripple')).toHaveCount(0);
    await page.screenshot({ path: `test-results/previews/mui-${viewport.name}-my.png`, fullPage: true });
    await page.getByRole('button', { name: '设置', exact: true }).click();
    await expect(page.getByRole('heading', { name: '设置', exact: true })).toBeVisible();
    for (const title of ['播放与显示', '存储', '备份与恢复']) {
      await expect(page.getByRole('heading', { name: title, exact: true })).toHaveCount(1);
    }
    for (const label of ['播放设置', '弹幕设置', '不保存观看记录 关闭', '海报大小 大', '界面配色 默认配色', '清理缓存', '备份设置', '恢复备份']) {
      const row = page.getByRole('button', { name: label, exact: true });
      await row.click();
      await expect(page.getByRole('dialog')).toContainText('尚未连接原生设置');
      await page.getByRole('dialog').getByRole('button', { name: '知道了', exact: true }).click();
      await expect(page.getByRole('dialog')).toBeHidden();
    }
    await checkContentBounds();
    if (viewport.device === 'tablet') {
      const toolbar = (await page.locator('.preferences-toolbar-inner').boundingBox())!;
      const content = (await page.locator('.preferences-content').boundingBox())!;
      expect(toolbar.x).toBe(content.x);
      expect(toolbar.width).toBe(content.width);
    }
    await page.mouse.move(0, 0);
    await expect(page.locator('.MuiTouchRipple-ripple')).toHaveCount(0);
    await page.screenshot({ path: `test-results/previews/mui-${viewport.name}-settings.png`, fullPage: true });
    await page.getByRole('button', { name: '返回', exact: true }).click();
    await expect(page.getByRole('main', { name: '我的', exact: true })).toBeVisible();
    await expect(nav.getByRole('button', { name: '我的', exact: true })).toHaveAttribute('aria-current', 'page');
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    expect(errors).toEqual([]);
  });
}
