import { test, expect, type Page } from '@playwright/test';

async function nativeHost(page: Page, profile: 'phone' | 'tablet' | 'tv', ready = true) {
  await page.addInitScript(({ profile, ready }) => {
    const video = { id: 'site:real-id', siteKey: 'site', vodId: 'real-id', title: '接口返回影片', pic: '/posters/natsume.jpg', remark: '第2集', subtitle: '真实接口样例', content: '详情内容', cid: 7, key: 'site$$$real-id$$$7' };
    const requests: { action: string; params: Record<string, unknown> }[] = [];
    (window as unknown as { nativeRequests: typeof requests }).nativeRequests = requests;
    const authorizations: Record<string, { cached: boolean; local: boolean; name?: string }> = { quark: { cached: false, local: false }, uc: { cached: false, local: false } };
    let selected = false;
    let verifiedCode = false;
    let activeKeyword = '影片';
    let mpvContent = 'profile=fast\n';
    const settings: Record<string, unknown> = { displayMode: 'auto', incognito: false, engine: 0, render: 0, scale: 0, speed: 1, background: 0, buffer: 2, adblock: true, autoUpdate: true, libass: false, mpvGpuNext: false, mpvVulkan: false, mpvVulkanSupported: true, userAgent: 'Qingyu/6.0.2' };
    window.NativeApp = { postMessage(message) {
      const request = JSON.parse(message);
      requests.push(request);
      let result: unknown = {};
      if (request.action === 'bootstrap') result = { ready, error: ready ? '' : '资源初始化失败，可在设置中修复', environment: { revision: 1, deviceProfile: profile, displayOverride: 'auto', windowWidthDp: innerWidth, windowHeightDp: innerHeight, contentWidthCssPx: innerWidth, contentHeightCssPx: innerHeight, orientation: innerWidth > innerHeight ? 'landscape' : 'portrait', insetsCssPx: { top: 0, right: 0, bottom: 0, left: 0 }, inputs: profile === 'tv' ? ['dpad'] : ['touch'], activeInput: null, fontScale: 1, reducedMotion: false }, version: '6.0.2', versionCode: 602, channels: [{ id: 'recommend', name: '推荐' }, { id: 'anime', name: '动漫' }], settings, config: { configured: true, sites: [{ key: 'site', name: '测试站点' }], currentHomeKey: 'site' } };
      if (request.action === 'home.load') result = { items: [video], page: 1, pageCount: 1 };
      if (request.action === 'detail.load') result = { video, favorite: selected, sources: [{ id: '线路一', name: '线路一', episodes: [{ id: 'episode-real-url', name: '正片' }] }] };
      if (request.action === 'favorites.set') { selected = request.params.selected; result = { selected }; }
      if (request.action === 'history.list' || request.action === 'favorites.list') result = { items: [video] };
      if (request.action === 'history.delete') result = { items: [] };
      if (request.action === 'search.history') result = { items: settings.incognito ? [] : JSON.parse(localStorage.getItem('fixture-recent-searches') || '[]') };
      if (request.action === 'search.history.clear') { localStorage.removeItem('fixture-recent-searches'); result = { items: [] }; }
      if (request.action === 'search.start') {
        activeKeyword = request.params.keyword;
        if (!settings.incognito) {
          const previous: string[] = JSON.parse(localStorage.getItem('fixture-recent-searches') || '[]');
          localStorage.setItem('fixture-recent-searches', JSON.stringify([activeKeyword, ...previous.filter(item => item !== activeKeyword)].slice(0, 10)));
        }
      }
      if (request.action === 'search.start' || request.action === 'search.snapshot') result = { sessionId: 's1', keyword: activeKeyword, revision: 2, completed: true, items: [video], progress: { finished: 2, total: 2, failed: 0, discovering: false } };
      if (request.action === 'authorization.get') result = authorizations[request.params.provider || 'quark'];
      if (request.action === 'authorization.code') { verifiedCode = true; result = { cached: true, local: false, name: '测试账号' }; authorizations[request.params.provider || 'quark'] = result as { cached: boolean; local: boolean; name: string }; }
      if (request.action === 'authorization.refresh') {
        result = { cached: true, local: false, name: '刷新后的账号' };
        if (!verifiedCode) throw new Error('refresh requires previously verified code in fixture');
        authorizations[request.params.provider] = result as { cached: boolean; local: boolean; name: string };
      }
      if (request.action === 'authorization.qr.create') result = { id: 'qr-session', qr: 'data:image/png;base64,iVBORw0KGgo=' };
      if (request.action === 'authorization.qr.poll') result = { state: 'waiting' };
      if (request.action === 'settings.get') result = { ...settings };
      if (request.action === 'settings.mpv.get') result = { content: mpvContent, managedOptions: [] };
      if (request.action === 'settings.mpv.set') { mpvContent = request.params.content; result = { content: mpvContent, managedOptions: [] }; }
      if (request.action === 'settings.set') { settings[request.params.key] = request.params.value; result = settings; }
      if (request.action === 'live.groups') result = { name: '直播', items: [{ id: 'g1', name: '央视', locked: false, count: 1 }] };
      if (request.action === 'live.channels') result = { groupId: 'g1', items: [{ id: 'c1', name: '频道一', number: '1', lineCount: 1 }] };
      if (request.action === 'backup.list') result = { items: [{ id: 'b1', name: '备份1', size: 1024, modifiedAt: 1000 }] };
      if (request.action === 'backup.restore') result = { restored: true };
      queueMicrotask(() => window.dispatchEvent(new CustomEvent('native-app-response', { detail: { requestId: request.requestId, result } })));
    } };
  }, { profile, ready });
}

async function holdNativeAction(page: Page, action: string) {
  await page.addInitScript(action => {
    const held: unknown[] = [];
    const ids = new Set<string>();
    window.addEventListener('native-app-response', event => {
      const detail = (event as CustomEvent).detail;
      if (ids.has(detail.requestId)) { event.stopImmediatePropagation(); held.push(detail); }
    }, true);
    const state = window as unknown as { releaseNativeAction: () => void };
    state.releaseNativeAction = () => {
      ids.clear();
      held.splice(0).forEach(detail => window.dispatchEvent(new CustomEvent('native-app-response', { detail })));
    };
    window.addEventListener('DOMContentLoaded', () => {
      const host = window.NativeApp!;
      const post = host.postMessage.bind(host);
      host.postMessage = message => {
        const request = JSON.parse(message);
        if (request.action === action) ids.add(request.requestId);
        post(message);
      };
    });
  }, action);
}

test('startup brand keeps its square dimensions', async ({ page }, testInfo) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await nativeHost(page, 'phone');
  await holdNativeAction(page, 'bootstrap');
  await page.goto('/?nativeApp=1');
  const logo = page.getByRole('img', { name: '晴雨影视' });
  await expect(logo).toBeVisible();
  const box = await logo.boundingBox();
  expect(box!.width).toBe(48);
  expect(box!.height).toBe(48);
  await page.screenshot({ path: testInfo.outputPath('startup.png') });
});

test('home initialization has a dedicated screen and clears before channel loading', async ({ page }, testInfo) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await nativeHost(page, 'phone');
  await holdNativeAction(page, 'home.load');
  await page.goto('/?nativeApp=1');
  await expect.poll(() => page.evaluate(() => (window as unknown as { nativeRequests: { action: string }[] }).nativeRequests.some(x => x.action === 'home.load'))).toBe(true);
  await page.evaluate(() => window.dispatchEvent(new CustomEvent('native-app-event', { detail: { type: 'home.initialization', payload: { completed: 1, total: 4, name: '推荐' } } })));
  const startup = page.getByRole('main', { name: '应用初始化' });
  await expect(startup).toBeVisible();
  await expect(startup.getByRole('progressbar')).toHaveAttribute('aria-valuenow', '25');
  await expect(startup.locator('.native-startup-percent')).toHaveText('25%');
  await expect(startup).toContainText('推荐');
  await expect(page.getByRole('button', { name: '打开搜索' })).toHaveCount(0);
  await page.screenshot({ path: testInfo.outputPath('initialization.png') });
  for (const completed of [0, 2, 4]) {
    await page.evaluate(completed => window.dispatchEvent(new CustomEvent('native-app-event', { detail: { type: 'home.initialization', payload: { completed, total: 4, name: '推荐' } } })), completed);
    await expect(startup.locator('.native-startup-percent')).toHaveText(`${completed * 25}%`);
    await expect(startup.getByRole('progressbar')).toHaveAttribute('aria-valuenow', String(completed * 25));
  }
  await page.evaluate(() => (window as unknown as { releaseNativeAction: () => void }).releaseNativeAction());
  await expect(startup).toHaveCount(0);
  await expect(page.getByRole('button', { name: '查看 接口返回影片', exact: true })).toBeVisible();
  await page.getByRole('tab', { name: '动漫' }).click();
  await expect(page.getByText(/正在初始化/)).toHaveCount(0);
});

for (const delayed of [false, true]) {
  test(`reopening search starts empty after returning home (delayed reply: ${delayed})`, async ({ page }) => {
    await nativeHost(page, 'phone');
    if (delayed) await holdNativeAction(page, 'search.start');
    await page.goto('/?nativeApp=1');
    await page.getByRole('button', { name: '打开搜索' }).click();
    const input = page.getByRole('searchbox', { name: '搜索影片' });
    await input.fill('凡人修仙传');
    await input.press('Enter');
    await expect.poll(() => page.evaluate(() => (window as unknown as { nativeRequests: { action: string }[] }).nativeRequests.filter(item => item.action === 'search.start').length)).toBe(1);
    if (!delayed) await expect(page.locator('.search-results')).toBeVisible();
    await page.evaluate(() => window.dispatchEvent(new Event('native-app-back')));
    await page.getByRole('button', { name: '打开搜索' }).click();
    if (delayed) await page.evaluate(() => (window as unknown as { releaseNativeAction: () => void }).releaseNativeAction());
    await expect.poll(() => page.evaluate(() => (window as unknown as { nativeRequests: { action: string; params: Record<string, unknown> }[] }).nativeRequests.filter(item => item.action === 'search.cancel').at(-1)?.params.sessionId)).toBe('s1');
    await page.evaluate(() => window.dispatchEvent(new CustomEvent('native-app-event', { detail: { type: 'search.changed', payload: { sessionId: 's1', keyword: '凡人修仙传', revision: 3, completed: true, items: [], progress: { finished: 2, total: 2, failed: 0, discovering: false } } } })));
    await expect(input).toHaveValue('');
    await expect(page.locator('.search-results')).toHaveCount(0);
    await expect(page.getByRole('region', { name: '热门搜索' })).toBeVisible();
    await expect(page.getByRole('region', { name: '最近搜索' }).getByRole('button', { name: '凡人修仙传' })).toBeVisible();
  });
}

test('search input action submits without clearing the keyword', async ({ page }) => {
  await nativeHost(page, 'phone');
  await page.goto('/?nativeApp=1');
  await page.getByRole('button', { name: '打开搜索' }).click();
  const input = page.getByRole('searchbox', { name: '搜索影片' });
  await input.fill('凡人修仙传');
  await page.locator('.search-input button').click();
  await expect(input).toHaveValue('凡人修仙传');
  await expect.poll(() => page.evaluate(() => (window as unknown as { nativeRequests: { action: string; params: Record<string, unknown> }[] }).nativeRequests.filter(x => x.action === 'search.start').at(-1)?.params.keyword)).toBe('凡人修仙传');
});

for (const profile of ['phone', 'tablet', 'tv'] as const) {
  test(`production ${profile} uses native data and playback commands`, async ({ page }) => {
    await page.setViewportSize(profile === 'tv' ? { width: 1920, height: 1080 } : profile === 'tablet' ? { width: 1280, height: 800 } : { width: 390, height: 844 });
    const errors: string[] = [];
    page.on('pageerror', error => errors.push(error.message));
    await nativeHost(page, profile);
    await page.goto('/?nativeApp=1');
    await expect(page.locator('[data-device-profile]').first()).toHaveAttribute('data-device-profile', profile);
    await expect(page.getByRole('button', { name: profile === 'tv' ? '接口返回影片' : '查看 接口返回影片', exact: true })).toBeVisible();
    await expect(page.getByText('夏目友人帐', { exact: true })).toHaveCount(0);
    await page.getByRole('button', { name: profile === 'tv' ? '接口返回影片' : '查看 接口返回影片', exact: true }).click();
    if (profile !== 'tv') {
      await expect.poll(() => page.evaluate(() => (window as unknown as { nativeRequests: { action: string; params: Record<string, unknown> }[] }).nativeRequests.filter(x => x.action === 'playback.open').at(-1)?.params)).toMatchObject({ siteKey: 'site', vodId: 'real-id', cid: 7 });
      await expect(page.getByRole('heading', { name: '接口返回影片', exact: true })).toHaveCount(0);
      expect(errors).toEqual([]);
      return;
    }
    await expect(page.getByRole('heading', { name: '接口返回影片', exact: true })).toBeVisible();
    await page.getByRole('button', { name: '收藏', exact: true }).filter({ has: page.locator('svg') }).last().click();
    await expect(page.getByRole('button', { name: profile === 'tv' ? '已收藏' : '取消收藏', exact: true })).toBeVisible();
    await page.getByRole('button', { name: '正片', exact: true }).click();
    await expect.poll(() => page.evaluate(() => (window as unknown as { nativeRequests: { action: string; params: Record<string, unknown> }[] }).nativeRequests.filter(x => x.action === 'playback.open').at(-1)?.params)).toMatchObject({ siteKey: 'site', vodId: 'real-id', sourceId: '线路一', episodeId: 'episode-real-url' });
    await page.evaluate(() => window.dispatchEvent(new Event('native-app-back')));
    await expect(page.getByRole('button', { name: profile === 'tv' ? '接口返回影片' : '查看 接口返回影片', exact: true })).toBeVisible();
    expect(errors).toEqual([]);
  });
}

test('production without bridge is visibly unavailable and never shows fixtures', async ({ page }) => {
  await page.goto('/?nativeApp=1');
  await expect(page.getByRole('alert')).toContainText('原生应用连接不可用');
  await expect(page.getByText('夏目友人帐', { exact: true })).toHaveCount(0);
});

test('React settings live and restore flows use real actions and require restore confirmation', async ({ page }) => {
  await nativeHost(page, 'tv');
  await page.setViewportSize({ width: 1920, height: 1080 });
  await page.goto('/?nativeApp=1');
  await page.getByRole('navigation', { name: '主导航' }).getByRole('button', { name: '设置', exact: true }).click();
  await page.getByRole('button', { name: '直播', exact: true }).click();
  await page.getByRole('button', { name: '央视 1 个频道' }).click();
  await page.getByRole('button', { name: '1 频道一 1 条线路' }).click();
  await expect.poll(() => page.evaluate(() => (window as unknown as { nativeRequests: { action: string }[] }).nativeRequests.some(x => x.action === 'playback.live.open'))).toBe(true);
  await page.evaluate(() => window.dispatchEvent(new Event('native-app-back')));
  await expect(page.getByRole('button', { name: '央视 1 个频道' })).toBeVisible();
  await page.evaluate(() => window.dispatchEvent(new Event('native-app-back')));
  await page.getByRole('button', { name: '恢复备份', exact: true }).click();
  await page.getByRole('button', { name: /备份1/ }).click();
  await expect(page.getByRole('dialog')).toContainText('确认从');
  expect(await page.evaluate(() => (window as unknown as { nativeRequests: { action: string }[] }).nativeRequests.some(x => x.action === 'backup.restore'))).toBe(false);
  await page.getByRole('button', { name: '取消', exact: true }).click();
  expect(await page.evaluate(() => (window as unknown as { nativeRequests: { action: string }[] }).nativeRequests.some(x => x.action === 'backup.restore'))).toBe(false);
});


test('external Android search intent opens real search and resize uses the shared environment action', async ({ page }) => {
  await nativeHost(page, 'phone');
  await page.goto('/?nativeApp=1');
  await expect(page.getByRole('button', { name: '查看 接口返回影片', exact: true })).toBeVisible();
  await page.evaluate(() => window.dispatchEvent(new CustomEvent('native-app-event', { detail: { type: 'navigation.search', payload: { keyword: '影片' } } })));
  await expect(page.getByRole('searchbox', { name: '搜索影片' })).toHaveValue('影片');
  await expect.poll(() => page.evaluate(() => (window as unknown as { nativeRequests: { action: string }[] }).nativeRequests.some(x => x.action === 'search.start'))).toBe(true);
  await page.setViewportSize({ width: 400, height: 850 });
  await expect.poll(() => page.evaluate(() => (window as unknown as { nativeRequests: { action: string }[] }).nativeRequests.some(x => x.action === 'environment.get'))).toBe(true);
});


for (const profile of ['phone', 'tv'] as const) {
  test(`production ${profile} can delete an explicit history identity`, async ({ page }) => {
    await nativeHost(page, profile);
    await page.goto('/?nativeApp=1');
    await page.getByRole('navigation', { name: '主导航' }).getByRole('button', { name: '最近', exact: true }).click();
    await expect(page.getByRole('heading', { name: profile === 'tv' ? '最近观看' : '最近播放' })).toBeVisible();
    await page.getByRole('button', { name: '删除记录', exact: true }).click();
    await page.getByRole('button', { name: '删除记录 接口返回影片', exact: true }).click();
    await expect.poll(() => page.evaluate(() => (window as unknown as { nativeRequests: { action: string; params: Record<string, unknown> }[] }).nativeRequests.find(x => x.action === 'history.delete')?.params)).toEqual({ key: 'site$$$real-id$$$7', cid: 7 });
    await expect(page.getByText('暂无记录', { exact: true })).toBeVisible();
  });
}


test('failed native resource bootstrap keeps React settings accessible', async ({ page }) => {
  await nativeHost(page, 'phone', false);
  await page.goto('/?nativeApp=1');
  await expect(page.getByRole('alert')).toContainText('资源初始化失败');
  await page.getByRole('navigation', { name: '主导航' }).getByRole('button', { name: '我的', exact: true }).click();
  await page.getByRole('button', { name: '设置', exact: true }).click();
  await expect(page.getByRole('region', { name: '播放与显示设置' }).locator('.native-setting-row')).toHaveCount(4);
  await expect(page.getByRole('button', { name: '资源配置 修改配置地址' })).toHaveCount(0);
});

test('Android alias and live imports navigate React and expose import errors', async ({ page }) => {
  await nativeHost(page, 'tv');
  await page.goto('/?nativeApp=1');
  await expect(page.getByRole('button', { name: '接口返回影片', exact: true })).toBeVisible();
  await page.evaluate(() => window.dispatchEvent(new CustomEvent('native-app-event', { detail: { type: 'navigation.route', payload: { route: 'recent' } } })));
  await expect(page.getByRole('heading', { name: '最近观看' })).toBeVisible();
  await page.evaluate(() => window.dispatchEvent(new CustomEvent('native-app-event', { detail: { type: 'navigation.live', payload: {} } })));
  await expect(page.getByRole('button', { name: '央视 1 个频道' })).toBeVisible();
  await page.evaluate(() => window.dispatchEvent(new CustomEvent('native-app-event', { detail: { type: 'app.error', payload: { message: '导入失败，请检查文件' } } })));
  await expect(page.getByRole('alert')).toContainText('导入失败，请检查文件');
});


test('production TV preserves three-column pinyin candidates using only native titles', async ({ page }) => {
  await nativeHost(page, 'tv');
  await page.setViewportSize({ width: 1920, height: 1080 });
  await page.goto('/?nativeApp=1');
  await expect(page.getByRole('button', { name: '接口返回影片', exact: true })).toBeVisible();
  await page.getByRole('navigation', { name: '主导航' }).getByRole('button', { name: '搜索', exact: true }).click();
  await page.getByRole('textbox', { name: '搜索影片' }).fill('jkfhyp');
  const candidate = page.getByRole('group', { name: '片名候选' }).getByRole('button', { name: '接口返回影片', exact: true });
  await expect(candidate).toBeVisible();
  const keyboardBox = await page.getByRole('group', { name: '虚拟键盘' }).boundingBox();
  const candidateBox = await candidate.boundingBox();
  const resultBox = await page.locator('.tv-search-results').boundingBox();
  expect(keyboardBox!.x + keyboardBox!.width).toBeLessThan(candidateBox!.x);
  expect(candidateBox!.x).toBeLessThan(resultBox!.x);
  await candidate.click();
  await expect.poll(() => page.evaluate(() => (window as unknown as { nativeRequests: { action: string; params: Record<string, unknown> }[] }).nativeRequests.filter(x => x.action === 'search.start').at(-1)?.params.keyword)).toBe('接口返回影片');
  await expect(page.getByText('星际穿越', { exact: true })).toHaveCount(0);
});


for (const profile of ['tv'] as const) {
  test(`production ${profile} edits native advanced playback settings and MPV config`, async ({ page }) => {
    await nativeHost(page, profile);
    await page.goto('/?nativeApp=1');
    const nav = page.getByRole('navigation', { name: '主导航' });
    await nav.getByRole('button', { name: profile === 'tv' ? '设置' : '我的', exact: true }).click();
    await page.getByRole('switch', { name: 'Libass 字幕渲染' }).click();
    await expect(page.getByRole('switch', { name: 'Libass 字幕渲染' })).toBeChecked();
    await expect.poll(() => page.evaluate(() => (window as unknown as { nativeRequests: { action: string; params: Record<string, unknown> }[] }).nativeRequests.filter(x => x.action === 'settings.set').at(-1)?.params)).toEqual({ key: 'libass', value: true });
    await page.getByRole('combobox', { name: '播放内核' }).click();
    await page.getByRole('option', { name: 'MPV', exact: true }).click();
    await page.getByRole('switch', { name: 'MPV GPU Next' }).click();
    await expect(page.getByRole('switch', { name: 'MPV GPU Next' })).toBeChecked();
    await page.getByRole('switch', { name: 'MPV Vulkan' }).click();
    await expect(page.getByRole('switch', { name: 'MPV Vulkan' })).toBeChecked();
    await page.getByRole('button', { name: 'MPV 配置 编辑' }).click();
    const editor = page.getByRole('dialog', { name: 'MPV 配置' });
    await expect(editor.getByRole('textbox', { name: '配置内容' })).toHaveValue('profile=fast\n');
    await editor.getByRole('textbox', { name: '配置内容' }).fill('profile=gpu-hq\n# 保留换行\n');
    await editor.getByRole('button', { name: '保存', exact: true }).click();
    await expect(editor).toHaveCount(0);
    await expect.poll(() => page.evaluate(() => (window as unknown as { nativeRequests: { action: string; params: Record<string, unknown> }[] }).nativeRequests.filter(x => x.action === 'settings.mpv.set').at(-1)?.params.content)).toBe('profile=gpu-hq\n# 保留换行\n');
    await page.getByRole('button', { name: 'User-Agent 修改' }).click();
    const ua = page.getByRole('dialog', { name: 'User-Agent' });
    await expect(ua.getByRole('textbox', { name: 'User-Agent' })).toHaveValue('Qingyu/6.0.2');
    await ua.getByRole('textbox', { name: 'User-Agent' }).fill('');
    await ua.getByRole('button', { name: '保存', exact: true }).click();
    await expect(ua).toHaveCount(0);
    await expect.poll(() => page.evaluate(() => (window as unknown as { nativeRequests: { action: string; params: Record<string, unknown> }[] }).nativeRequests.filter(x => x.action === 'settings.set').at(-1)?.params)).toEqual({ key: 'userAgent', value: '' });
  });
}

test('mobile messages float without shifting content and support auto and manual close', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await nativeHost(page, 'phone');
  await page.goto('/?nativeApp=1');
  await page.getByRole('button', { name: '我的', exact: true }).click();
  await page.getByRole('button', { name: '授权管理', exact: true }).click();
  const header = page.getByRole('heading', { name: '授权管理', exact: true });
  const before = await header.boundingBox();
  await page.clock.install();
  const message = '授权服务 HTTPS 证书校验失败，请检查后台域名证书；当前授权保留';
  const show = () => page.evaluate(message => window.dispatchEvent(new CustomEvent('native-app-event', { detail: { type: 'app.error', payload: { message } } })), message);
  await show();
  await expect(page.getByRole('alert')).toHaveText(message);
  await expect(page.getByRole('alert')).toHaveCSS('position', 'fixed');
  expect((await header.boundingBox())?.y).toBe(before?.y);
  await page.screenshot({ path: 'test-results/previews/native-message.png', animations: 'disabled' });
  await page.clock.fastForward(3100);
  await expect(page.getByRole('alert')).toHaveCount(0);
  await show();
  await expect(page.getByRole('alert')).toBeVisible();
  await page.getByRole('button', { name: '关闭提示', exact: true }).click();
  await expect(page.getByRole('alert')).toHaveCount(0);
});

test('authorization management redeems code and cancels QR on close', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await nativeHost(page, 'phone');
  await page.goto('/?nativeApp=1');
  await page.getByRole('button', { name: '我的', exact: true }).click();
  await page.getByRole('button', { name: '授权管理', exact: true }).click();
  await expect(page.getByRole('button', { name: /^K-K授权/ }).getByRole('status')).toHaveText('待授权');
  await expect(page.getByRole('button', { name: /^U-C授权/ }).getByRole('status')).toHaveText('待授权');
  await expect(page.getByRole('button', { name: '验证', exact: true })).toBeDisabled();
  await page.getByLabel('权限码', { exact: true }).fill('test-code');
  await page.getByRole('button', { name: '验证', exact: true }).click();
  await expect(page.getByRole('button', { name: /^K-K授权/ }).getByRole('status')).toHaveText('已授权');
  await expect(page.getByLabel('权限码', { exact: true })).toHaveCount(0);
  await expect(page.getByRole('button', { name: /^U-C授权/ }).getByRole('status')).toHaveText('待授权');
  await page.getByRole('button', { name: /^K-K授权/ }).click();
  await expect(page.getByRole('img', { name: 'K-K网盘登录二维码' })).toBeVisible();
  await page.getByRole('button', { name: '关闭', exact: true }).click();
  await expect.poll(() => page.evaluate(() => (window as unknown as { nativeRequests: { action: string; params: Record<string, unknown> }[] }).nativeRequests.filter(r => r.action === 'authorization.qr.cancel').length)).toBe(1);
  await page.getByRole('button', { name: '返回我的' }).click();
  await expect(page.locator('[data-route="my"]')).toBeVisible();
  await page.getByRole('button', { name: '设置', exact: true }).click();
  await expect(page.getByRole('button', { name: /授权管理/ })).toHaveCount(0);
});


test('UC authorization keeps provider state and QR cancellation separate from Quark', async ({ page }) => {
  await nativeHost(page, 'phone');
  await page.goto('/?nativeApp=1');
  await page.getByRole('button', { name: '我的', exact: true }).click();
  await page.getByRole('button', { name: '授权管理', exact: true }).click();
  await page.getByRole('combobox', { name: '权限码授权网盘' }).click();
  await page.getByRole('option', { name: 'U-C授权', exact: true }).click();
  await page.getByLabel('权限码', { exact: true }).fill('uc-test-code');
  await page.getByRole('button', { name: '验证', exact: true }).click();
  await expect(page.getByRole('button', { name: /^U-C授权/ }).getByRole('status')).toHaveText('已授权');
  await expect(page.getByRole('button', { name: /^K-K授权/ }).getByRole('status')).toHaveText('待授权');
  await page.getByRole('button', { name: /^U-C授权/ }).click();
  await expect(page.getByRole('dialog')).toContainText('U-C授权');
  await expect(page.getByRole('img', { name: 'U-C网盘登录二维码' })).toBeVisible();
  await expect(page.getByRole('dialog')).not.toContainText('UC 浏览器');
  await expect(page.getByRole('dialog')).not.toContainText('扫码完成前继续保留原授权');
  await page.getByRole('button', { name: '关闭', exact: true }).click();
  await expect.poll(() => page.evaluate(() => (window as unknown as { nativeRequests: { action: string; params: Record<string, unknown> }[] }).nativeRequests.filter(r => r.action === 'authorization.qr.cancel' && r.params.provider === 'uc').length)).toBe(1);
  const requests = await page.evaluate(() => (window as unknown as { nativeRequests: { action: string; params: Record<string, unknown> }[] }).nativeRequests);
  expect(requests.find(r => r.action === 'authorization.code')?.params).toEqual({ code: 'uc-test-code', provider: 'uc' });
  expect(requests.find(r => r.action === 'authorization.qr.create')?.params).toEqual({ provider: 'uc' });
});


test('recent search terms survive reopening and can be searched again or cleared', async ({ page }) => {
  await nativeHost(page, 'phone');
  await page.goto('/?nativeApp=1');
  await page.getByRole('button', { name: '打开搜索' }).click();
  await expect(page.getByRole('region', { name: '最近搜索' })).toHaveCount(0);
  await page.getByRole('searchbox', { name: '搜索影片' }).fill('凡人修仙传');
  await page.getByRole('searchbox', { name: '搜索影片' }).press('Enter');
  await expect(page.locator('.search-results')).toBeVisible();
  await page.reload();
  await page.getByRole('button', { name: '打开搜索' }).click();
  const recent = page.getByRole('region', { name: '最近搜索' });
  await expect(recent.getByRole('button', { name: '凡人修仙传', exact: true })).toBeVisible();
  await recent.getByRole('button', { name: '凡人修仙传', exact: true }).click();
  await expect.poll(() => page.evaluate(() => (window as unknown as { nativeRequests: { action: string; params: { keyword?: string } }[] }).nativeRequests.filter(item => item.action === 'search.start').at(-1)?.params.keyword)).toBe('凡人修仙传');
  await page.reload();
  await page.getByRole('button', { name: '打开搜索' }).click();
  await recent.getByRole('button', { name: '清空', exact: true }).click();
  await expect(recent).toHaveCount(0);
  await page.reload();
  await page.getByRole('button', { name: '打开搜索' }).click();
  await expect(recent).toHaveCount(0);
});

test('mobile settings only show the eight requested playback controls', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await nativeHost(page, 'phone');
  await page.goto('/?nativeApp=1');
  await page.getByRole('button', { name: '我的', exact: true }).click();
  await page.getByRole('button', { name: '设置', exact: true }).click();
  const settings = page.getByRole('region', { name: '播放与显示设置' });
  await expect(settings.locator('.native-setting-row')).toHaveCount(4);
  await expect(settings.getByLabel('预加载下一集', { exact: true })).toHaveCount(0);
  await settings.getByLabel('启用预加载', { exact: true }).click();
  await expect(settings.locator('.native-setting-row')).toHaveCount(8);
  for (const label of ['优先音频解码器', '优先视频解码器', '启用预加载', '预加载下一集', '预加载线程数', '预加载大小（MiB）', '预加载时长（秒）', '广告过滤']) {
    await expect(settings.getByLabel(label, { exact: true })).toBeVisible();
  }
  await expect(settings.getByRole('button')).toHaveCount(0);
  await settings.getByLabel('优先音频解码器', { exact: true }).click();
  await expect(settings.getByLabel('优先音频解码器', { exact: true })).toBeChecked();
  await expect.poll(() => page.evaluate(() => (window as unknown as { nativeRequests: { action: string; params: { key?: string; value?: unknown } }[] }).nativeRequests.filter(item => item.action === 'settings.set').at(-1)?.params)).toEqual({ key: 'audioPrefer', value: true });
  await settings.getByLabel('预加载下一集', { exact: true }).click();
  await expect(settings.getByLabel('预加载下一集', { exact: true })).toBeChecked();
  await settings.getByLabel('启用预加载', { exact: true }).click();
  await expect(settings.locator('.native-setting-row')).toHaveCount(4);
  await settings.getByLabel('启用预加载', { exact: true }).click();
  await expect(settings.locator('.native-setting-row')).toHaveCount(8);
  await expect(settings.getByLabel('预加载下一集', { exact: true })).toBeChecked();
  await page.screenshot({ path: '/tmp/tv-mobile-settings-visible.png', fullPage: true });
});

test('authorization refresh claims newly added UC with an already verified K-K code', async ({ page }) => {
  await nativeHost(page, 'phone');
  await holdNativeAction(page, 'authorization.refresh');
  await page.clock.install();
  await page.goto('/?nativeApp=1');
  await page.getByRole('button', { name: '我的', exact: true }).click();
  await page.getByRole('button', { name: '授权管理', exact: true }).click();
  const refresh = page.getByRole('button', { name: '刷新授权', exact: true });
  await expect(refresh).toBeEnabled();
  await page.getByLabel('权限码', { exact: true }).fill('test-code');
  await page.getByRole('button', { name: '验证', exact: true }).click();
  await expect(page.getByRole('button', { name: /^K-K授权/ }).getByRole('status')).toHaveText('已授权');
  await expect(page.getByLabel('权限码', { exact: true })).toHaveCount(0);
  await expect(page.getByRole('button', { name: /^U-C授权/ }).getByRole('status')).toHaveText('待授权');
  await page.clock.fastForward(60_000);
  expect(await page.evaluate(() => (window as unknown as { nativeRequests: { action: string }[] }).nativeRequests.filter(r => r.action === 'authorization.refresh').length)).toBe(0);
  await refresh.click();
  await expect(page.getByRole('button', { name: '刷新授权', exact: true })).toBeDisabled();
  await expect(page.getByRole('button', { name: /^U-C授权/ }).getByRole('status')).toHaveText('待授权');
  await page.evaluate(() => (window as unknown as { releaseNativeAction: () => void }).releaseNativeAction());
  await expect(page.getByRole('button', { name: /^U-C授权/ }).getByRole('status')).toHaveText('已授权');
  await expect(refresh).toBeEnabled();
  const requests = await page.evaluate(() => (window as unknown as { nativeRequests: { action: string; params: Record<string, unknown> }[] }).nativeRequests.filter(r => r.action === 'authorization.refresh'));
  expect(requests.map(r => r.params)).toEqual([{ provider: 'quark' }, { provider: 'uc' }]);
});

test('authorization refresh keeps an existing provider when its refresh fails and updates the other', async ({ page }) => {
  await nativeHost(page, 'phone');
  await page.goto('/?nativeApp=1');
  await page.getByRole('button', { name: '我的', exact: true }).click();
  await page.getByRole('button', { name: '授权管理', exact: true }).click();
  await page.getByLabel('权限码', { exact: true }).fill('test-code');
  await page.getByRole('button', { name: '验证', exact: true }).click();
  await expect(page.getByRole('button', { name: /^K-K授权/ }).getByRole('status')).toHaveText('已授权');
  await expect(page.getByLabel('权限码', { exact: true })).toHaveCount(0);
  await page.evaluate(() => {
    const host = window.NativeApp!;
    const original = host.postMessage.bind(host);
    host.postMessage = message => {
      const request = JSON.parse(message);
      if (request.action === 'authorization.refresh' && request.params.provider === 'quark') {
        queueMicrotask(() => window.dispatchEvent(new CustomEvent('native-app-response', { detail: { requestId: request.requestId, error: { code: 'NETWORK', message: 'K-K授权服务连接失败' } } })));
      } else original(message);
    };
  });
  await page.getByRole('button', { name: '刷新授权', exact: true }).click();
  await expect(page.getByText('K-K刷新失败，原授权保留；U-C授权已刷新', { exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: /^K-K授权/ }).getByRole('status')).toHaveText('已授权');
  await expect(page.getByLabel('权限码', { exact: true })).toHaveCount(0);
  await expect(page.getByRole('button', { name: /^U-C授权/ }).getByRole('status')).toHaveText('已授权');
});

test('authorization uses one refresh icon beside permission information', async ({ page }) => {
  await nativeHost(page, 'phone');
  await page.goto('/?nativeApp=1');
  await page.getByRole('button', { name: '我的', exact: true }).click();
  await page.getByRole('button', { name: '授权管理', exact: true }).click();
  await page.getByLabel('权限码', { exact: true }).fill('test-code');
  await page.getByRole('button', { name: '验证', exact: true }).click();
  await expect(page.getByLabel('权限码', { exact: true })).toHaveCount(0);
  await expect(page.getByRole('heading', { name: '权限信息', exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: /刷新授权|更新.*授权/ })).toHaveCount(1);
  await page.getByRole('button', { name: '刷新授权', exact: true }).click();
  await expect(page.getByRole('button', { name: /^U-C授权/ }).getByRole('status')).toHaveText('已授权');
  const requests = await page.evaluate(() => (window as unknown as { nativeRequests: { action: string; params: Record<string, unknown> }[] }).nativeRequests.filter(request => request.action === 'authorization.refresh'));
  expect(requests.map(request => request.params)).toEqual([{ provider: 'quark' }, { provider: 'uc' }]);
  await page.getByRole('button', { name: '返回我的', exact: true }).click();
  await page.getByRole('button', { name: '授权管理', exact: true }).click();
  await expect(page.getByRole('button', { name: /^U-C授权/ }).getByRole('status')).toHaveText('已授权');
  await expect(page.getByLabel('权限码', { exact: true })).toHaveCount(0);
});
