import { test, expect } from '@playwright/test';

for (const device of [
  { profile: 'phone', width: 390, height: 844 },
  { profile: 'tablet', width: 800, height: 1100 },
]) {
  test(`${device.profile}: source dialog retains its content throughout the exit animation`, async ({ page }) => {
    await page.setViewportSize({ width: device.width, height: device.height });
    await page.goto(`/?device=${device.profile}`);
    await page.getByRole('button', { name: '查看 夏目友人帐' }).click();

    for (const dismissal of ['cancel', 'escape', 'select']) {
      await page.getByRole('button', { name: '选择播放来源' }).click();
      const dialog = page.getByRole('dialog', { name: '播放来源', exact: true });
      await expect(dialog).toBeVisible();
      await page.evaluate(() => {
        const root = document.querySelector('.selection-dialog')!;
        const samples: string[] = [];
        (window as Window & { selectionExitSamples?: string[] }).selectionExitSamples = samples;
        const sample = () => samples.push(`${root.querySelector('#panel-title')?.textContent}:${root.querySelectorAll('.episode-grid').length}`);
        const observer = new MutationObserver(() => {
          if (!root.isConnected) observer.disconnect();
          else sample();
        });
        observer.observe(document.body, { subtree: true, childList: true, characterData: true, attributes: true });
        sample();
      });
      if (dismissal === 'cancel') await dialog.getByRole('button', { name: '关闭', exact: true }).click();
      else if (dismissal === 'escape') await page.keyboard.press('Escape');
      else await dialog.getByRole('button', { name: /量子资源/ }).click();
      await expect(page.locator('.selection-dialog')).toHaveCount(0);
      const samples = await page.evaluate(() => (window as Window & { selectionExitSamples?: string[] }).selectionExitSamples!);
      expect(samples.length).toBeGreaterThan(0);
      expect([...new Set(samples)], dismissal).toEqual(['播放来源:0']);
    }
    await expect(page.locator('.source-strip .source-button').filter({ hasText: '量子资源' })).toHaveAttribute('aria-pressed', 'true');
    await page.getByRole('button', { name: '选择全部选集' }).click();
    const episodes = page.getByRole('dialog', { name: '选集', exact: true });
    await expect(episodes).toBeVisible();
    await episodes.getByRole('button', { name: '第 3 集', exact: true }).click();
    await expect(page.locator('.selection-dialog')).toHaveCount(0);
    await expect(page.getByRole('button', { name: '第 3 集', exact: true })).toHaveAttribute('aria-pressed', 'true');
  });
}
