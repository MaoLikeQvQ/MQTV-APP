import { test, expect } from '@playwright/test';

const fixture = {
  currentVersion: '6.0.1',
  targetVersion: '6.0.2',
  notes: '修复播放稳定性\n优化搜索体验',
  downloading: false,
  progress: 0,
};

for (const viewport of [
  { name: 'phone-portrait', width: 390, height: 844 },
  { name: 'tablet-landscape', width: 1280, height: 800 },
]) {
  test(`${viewport.name}: shows update details and forwards each action once`, async ({ page }) => {
    await page.setViewportSize({ width: viewport.width, height: viewport.height });
    await page.addInitScript(state => {
      const host = window as unknown as {
        NativeUpdatePrompt?: { getState: () => string; postMessage: (action: 'confirm' | 'cancel') => void };
        updatePromptActions: string[];
      };
      host.updatePromptActions = [];
      host.NativeUpdatePrompt = {
        getState: () => JSON.stringify(state),
        postMessage: action => host.updatePromptActions.push(action),
      };
    }, fixture);
    await page.goto('/?nativeUpdate=1');

    const dialog = page.getByRole('dialog');
    await expect(dialog).toBeVisible();
    await expect(dialog.getByRole('heading', { name: '发现新版本' })).toBeVisible();
    await expect(dialog).toContainText('6.0.1');
    await expect(dialog).toContainText('6.0.2');
    await expect(dialog).toContainText('修复播放稳定性');
    await expect(dialog).toContainText('优化搜索体验');
    await expect(dialog.getByRole('button', { name: '稍后', exact: true })).toBeVisible();
    await expect(dialog.getByRole('button', { name: '立即更新', exact: true })).toBeVisible();
    const bounds = await dialog.boundingBox();
    expect(bounds!.width).toBeLessThanOrEqual(480);
    expect(bounds!.x).toBeGreaterThanOrEqual(16);

    await dialog.getByRole('button', { name: '稍后', exact: true }).click();
    await expect.poll(() => page.evaluate(() => (window as unknown as { updatePromptActions: string[] }).updatePromptActions)).toEqual(['cancel']);
    await dialog.getByRole('button', { name: '立即更新', exact: true }).click();
    await expect.poll(() => page.evaluate(() => (window as unknown as { updatePromptActions: string[] }).updatePromptActions)).toEqual(['cancel', 'confirm']);
    await dialog.getByRole('button', { name: '关闭', exact: true }).click();
    await expect.poll(() => page.evaluate(() => (window as unknown as { updatePromptActions: string[] }).updatePromptActions)).toEqual(['cancel', 'confirm', 'dismiss']);
  });

  test(`${viewport.name}: handles empty notes and download progress states`, async ({ page }) => {
    await page.setViewportSize({ width: viewport.width, height: viewport.height });
    await page.addInitScript(state => {
      const host = window as unknown as {
        NativeUpdatePrompt?: { getState: () => string; postMessage: (action: 'confirm' | 'cancel') => void };
      };
      host.NativeUpdatePrompt = { getState: () => JSON.stringify({ ...state, notes: '' }), postMessage: () => {} };
    }, fixture);
    await page.goto('/?nativeUpdate=1');

    const dialog = page.getByRole('dialog');
    await expect(dialog.getByText('暂无更新说明', { exact: true })).toBeVisible();
    await page.evaluate(() => window.dispatchEvent(new CustomEvent('native-update-state', {
      detail: JSON.stringify({ ...{
        currentVersion: '6.0.1', targetVersion: '6.0.2', notes: '', downloading: true, progress: 45,
      } }),
    })));
    await expect(dialog.getByRole('progressbar')).toHaveAttribute('aria-valuenow', '45');
    await expect(dialog.getByText('45%', { exact: true })).toBeVisible();
    await expect(dialog).toContainText('正在下载更新，关闭弹窗后仍会继续');
    await expect(dialog.getByRole('button', { name: '立即更新', exact: true })).toHaveCount(0);

    await page.evaluate(() => window.dispatchEvent(new CustomEvent('native-update-state', {
      detail: { currentVersion: '6.0.1', targetVersion: '6.0.2', notes: '', downloading: true, progress: -1 },
    })));
    await expect(dialog.getByRole('progressbar')).not.toHaveAttribute('aria-valuenow', /.+/);
    await expect(dialog.getByText('45%', { exact: true })).toHaveCount(0);
  });
}
