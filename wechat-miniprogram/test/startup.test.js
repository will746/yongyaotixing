'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const config = require('../miniprogram/app.json');
const api = require('../miniprogram/utils/api');

let application;
const pages = {};
global.App = app => { application = app; };
require('../miniprogram/app');
for (const name of ['bind', 'today', 'settings']) {
  global.Page = page => { pages[name] = page; };
  require(`../miniprogram/pages/${name}/${name}`);
}
delete global.App;
delete global.Page;

function setup(t) {
  const app = { ...application, globalData: { ...application.globalData } };
  const events = [];
  const page = name => ({
    ...pages[name],
    data: { ...pages[name].data },
    setData(patch) { Object.assign(this.data, patch); }
  });
  global.getApp = () => app;
  global.wx = {
    hideTabBar() { events.push('hide'); },
    showTabBar() { events.push('show'); },
    switchTab({ url, success }) { events.push(url); success(); },
    reLaunch({ url }) { events.push(url); },
    showModal({ success }) { return success({ confirm: true }); },
    showToast() {}
  };
  t.after(() => { delete global.wx; delete global.getApp; });
  return { app, events, page };
}

test('the first page has no tabs and never offers code entry while resolving', async t => {
  assert.equal(config.pages[0], 'pages/bind/bind');
  assert.ok(config.tabBar.list.every(tab => tab.pagePath !== config.pages[0]));
  const { page, events } = setup(t);
  const entry = page('bind');
  let finish;
  t.mock.method(api, 'autoResolveFamily', () => new Promise(resolve => { finish = resolve; }));
  const check = entry.onLoad();
  assert.equal(entry.data.stage, 'checking');
  assert.deepEqual(events, []);
  finish({ bound: false });
  await check;
  assert.equal(entry.data.stage, 'input');
  assert.deepEqual(events, []);
});

test('a bound launch opens Today once and reuses the session when switching tabs', async t => {
  const { page, events } = setup(t);
  const resolve = t.mock.method(api, 'autoResolveFamily', async () => ({ bound: true, familyCode: 'abc1' }));
  const dashboard = t.mock.method(api, 'getDashboard', async familyCode => ({ familyCode }));
  await page('bind').onLoad();
  assert.deepEqual(events, ['/pages/today/today']);
  const today = page('today');
  await today.onShow();
  assert.equal(today.data.dashboardReady, true);
  await page('settings').onShow();
  assert.equal(resolve.mock.callCount(), 1);
  assert.equal(dashboard.mock.callCount(), 2);
});

test('offline launch offers retry without claiming the account is unbound', async t => {
  const { page, events } = setup(t);
  const entry = page('bind');
  const resolve = t.mock.method(api, 'autoResolveFamily', async () => ({ bound: true, familyCode: 'abc1' }));
  resolve.mock.mockImplementationOnce(async () => { throw new Error('offline'); });
  await entry.onLoad();
  assert.equal(entry.data.stage, 'error');
  assert.deepEqual(events, []);
  await entry.checkBinding();
  assert.deepEqual(events, ['/pages/today/today']);
});

test('an old link to Settings redirects without showing navigation or reading medication data', async t => {
  const { page, events } = setup(t);
  const resolve = t.mock.method(api, 'autoResolveFamily', async () => ({ bound: false }));
  const dashboard = t.mock.method(api, 'getDashboard', async () => ({}));
  await page('settings').onShow();
  assert.deepEqual(events, ['/pages/bind/bind']);
  const entry = page('bind');
  await entry.onLoad();
  assert.equal(entry.data.stage, 'input');
  assert.equal(resolve.mock.callCount(), 1);
  assert.equal(dashboard.mock.callCount(), 0);
});

test('unbinding clears the stack and a late dashboard response cannot restore the old family', async t => {
  const { app, page, events } = setup(t);
  app.setFamily('abc1', 'A');
  const today = page('today');
  const settings = page('settings');
  today.data.familyCode = settings.data.familyCode = 'abc1';
  let finish;
  t.mock.method(api, 'getDashboard', () => new Promise(resolve => { finish = resolve; }));
  t.mock.method(api, 'unbindMember', async () => ({}));
  const pending = today.loadDashboard();
  settings.unbindFamily();
  await Promise.resolve();
  finish({ familyCode: 'abc1', familyName: 'A' });
  assert.equal(await pending, false);
  assert.equal(app.globalData.familyCode, '');
  assert.deepEqual(events, ['/pages/bind/bind']);
});

test('server revocation sends the active account back to binding', async t => {
  const { app, events } = setup(t);
  app.setFamily('abc1', 'A');
  wx.cloud = { callFunction({ success }) { success({ result: { ok: false, error: 'NOT_BOUND' } }); } };
  await assert.rejects(api.getDashboard('abc1', '2026-12-25'), { code: 'NOT_BOUND' });
  assert.equal(app.globalData.familyCode, '');
  assert.deepEqual(events, ['/pages/bind/bind']);
});

test('native navigation has exactly two tabs and stays hidden behind medication details', t => {
  const { page, events } = setup(t);
  assert.ok(!config.tabBar.custom);
  assert.deepEqual(config.tabBar.list.map(tab => tab.text), ['今日用药','设置']);
  for (const tab of config.tabBar.list) {
    for (const icon of [tab.iconPath,tab.selectedIconPath]) require.resolve('../miniprogram/' + icon);
  }
  const today = page('today');
  today.data.pages = [{ code: 'am', tables: [{ rows: [{ id: 'example', name: '示例', status: 'pending', label: '待服用', doseText: '1片' }] }] }];
  today.data.slotIndex = 0;
  today.openMedDetail({ currentTarget: { dataset: { id: 'example', slot: 'am' } } });
  today.closeMedDetail();
  assert.deepEqual(events, ['hide', 'show']);
});

test('the family menu requires both an explicit selection and a confirmation to unbind', async t => {
  const { app, page, events } = setup(t);
  app.setFamily('abc1', 'A');
  const settings = page('settings');
  settings.data.familyCode = 'abc1';
  let menu, confirm;
  global.wx.showActionSheet = options => { menu = options; };
  global.wx.showModal = options => { confirm = options; };
  const unbind = t.mock.method(api, 'unbindMember', async () => ({}));
  settings.showSyncMenu();
  assert.deepEqual(menu.itemList, ['解除绑定','记录管理']);
  assert.equal(confirm, undefined);
  assert.equal(unbind.mock.callCount(), 0);
  menu.success({tapIndex:0});
  await confirm.success({confirm:false});
  assert.equal(unbind.mock.callCount(), 0);
  settings.showSyncMenu();
  menu.success({tapIndex:0});
  app.setFamily('other', 'B');
  await confirm.success({confirm:true});
  assert.equal(unbind.mock.callCount(), 0);
  assert.equal(events.length, 0);
});

test('record management requires confirmation and ignores duplicate taps and family changes', async t => {
  const { app, page } = setup(t);
  app.setFamily('abc1','模拟');
  const settings = page('settings');
  Object.assign(settings.data, { familyCode:'abc1', ready:true });
  let modal;
  wx.showModal = options => { modal = options; };
  wx.showActionSheet = ({itemList, success}) => success({tapIndex:itemList.indexOf('记录管理')});
  const update = t.mock.method(api, 'resetRecords', async () => 'test-id');
  settings.showSyncMenu();
  await modal.success({confirm:false});
  assert.equal(update.mock.callCount(), 0);
  settings.showSyncMenu();
  app.setFamily('abc2','其他');
  await modal.success({confirm:true});
  assert.equal(update.mock.callCount(), 0);
  app.setFamily('abc1','模拟');
  settings.showSyncMenu();
  assert.equal(modal.confirmText, '重置');
  assert.equal(modal.content, '清空全部打卡记录，保留用药方案。');
  await Promise.all([modal.success({confirm:true}), modal.success({confirm:true})]);
  assert.equal(update.mock.callCount(), 1);
  assert.deepEqual(update.mock.calls[0].arguments, ['abc1','']);
  assert.equal(settings.data.recordVersion, 'test-id');
});

test('reset clears Today before refreshing, even if the next fetch fails', async t => {
  const { app, page } = setup(t);
  app.setFamily('abc1', '模拟');
  const today = page('today');
  const fmt = require('../miniprogram/utils/format');
  Object.assign(today.data, {
    familyCode: 'abc1', todayIso: fmt.getTodayIso(), dashboardReady: true,
    pages: [{ code: 'am', done: true }], kinds: 1, slotIndex: 0
  });
  today.generation = api.dashboardGeneration();
  wx.cloud = { callFunction({data, success}) {
    assert.equal(data.action, 'resetFamilyRecords');
    success({result:{ ok:true, familyCode:'abc1', recordVersion:'c'.repeat(32) }});
  } };
  await api.resetRecords('abc1', '');
  t.mock.method(api, 'getDashboard', async () => { throw Error('offline'); });
  await today.onShow();
  assert.equal(today.data.dashboardReady, false);
  assert.equal(today.data.kinds, 0);
  assert.deepEqual(today.data.pages, []);
});

test('unbinding one family when multiple are bound switches cleanly to remaining family', async t => {
  const { app, page, events } = setup(t);
  app.setFamilies([
    { familyCode: 'FAM1', familyName: '爸爸' },
    { familyCode: 'FAM2', familyName: '妈妈' }
  ], 'FAM1');
  const settings = page('settings');
  settings.data.familyCode = 'FAM1';
  t.mock.method(api, 'unbindMember', async () => ({ ok: true, remainingFamilies: [{ familyCode: 'FAM2', familyName: '妈妈' }] }));
  t.mock.method(api, 'getDashboard', async code => ({
    familyCode: code, familyName: '妈妈', slotConfigs: [], medications: []
  }));
  await settings.unbindFamily();
  assert.equal(app.globalData.familyCode, 'FAM2');
  assert.equal(settings.data.familyCode, 'FAM2');
  assert.equal(settings.data.familyName, '妈妈');
  assert.deepEqual(events, []);
});

test('server revocation with multiple families switches Today and Settings to remaining family', async t => {
  const { app, page } = setup(t);
  app.setFamilies([
    { familyCode: 'FAM1', familyName: '爸爸' },
    { familyCode: 'FAM2', familyName: '妈妈' }
  ], 'FAM1');
  const requested = [];
  wx.cloud = {
    callFunction({ data, success }) {
      requested.push(data.familyCode);
      if (data.familyCode === 'FAM1') {
        success({ result: { ok: false, error: 'NOT_BOUND', message: '已解绑' } });
      } else {
        success({
          result: {
            ok: true, familyCode: 'FAM2', familyName: '妈妈', dateIso: data.dateIso,
            slotConfigs: [{ code: 'am', hour: 8, minute: 0, label: '早晨' }],
            medications: [{ id: 'm2', name: '妈妈药', dosageValue: 1, dosageUnit: '片', slots: ['am'] }],
            doses: {}, reminderLogs: []
          }
        });
      }
    }
  };

  const today = page('today');
  today.data.familyCode = 'FAM1';
  assert.equal(await today.loadDashboard(false), true);
  assert.deepEqual(requested, ['FAM1', 'FAM2']);
  assert.equal(today.data.familyCode, 'FAM2');
  assert.equal(today.data.familyName, '妈妈');
  assert.equal(today.data.dashboardReady, true);

  app.setFamilies([
    { familyCode: 'FAM1', familyName: '爸爸' },
    { familyCode: 'FAM2', familyName: '妈妈' }
  ], 'FAM1');
  const settings = page('settings');
  settings.data.familyCode = 'FAM1';
  await settings.loadInfo();
  assert.equal(settings.data.familyCode, 'FAM2');
  assert.equal(settings.data.familyName, '妈妈');
  assert.equal(settings.data.ready, true);
});

test('settings opens add-family binding flow and switches isolated families cleanly', async t => {
  const { app, page, events } = setup(t);
  wx.navigateTo = ({ url }) => events.push(['navigateTo', url]);
  app.setFamilies([
    { familyCode: 'FAM1', familyName: '爸爸' },
    { familyCode: 'FAM2', familyName: '妈妈' }
  ], 'FAM1');
  const settings = page('settings');
  settings.data.familyCode = 'FAM1';
  settings.goBindFamily();
  assert.deepEqual(events, [['navigateTo', '/pages/bind/bind?mode=add']]);

  const requested = [];
  t.mock.method(api, 'getDashboard', async code => {
    requested.push(code);
    return {
      familyCode: code,
      familyName: code === 'FAM2' ? '妈妈' : '爸爸',
      slotConfigs: [{ code: 'am', hour: 8, minute: 0, label: '早晨' }],
      medications: code === 'FAM2'
        ? [{ id: 'm2', name: '妈妈药' }, { id: 'm3', name: '妈妈药2' }]
        : [{ id: 'm1', name: '爸爸药' }]
    };
  });
  await settings.onSwitchFamily({ currentTarget: { dataset: { code: 'FAM2' } } });
  assert.deepEqual(requested, ['FAM2']);
  assert.equal(app.globalData.familyCode, 'FAM2');
  assert.equal(settings.data.familyCode, 'FAM2');
  assert.equal(settings.data.familyName, '妈妈');
  assert.equal(settings.data.medCount, 2);
  assert.equal(settings.data.families.find(f => f.familyCode === 'FAM2').active, true);
  assert.equal(settings.data.families.find(f => f.familyCode === 'FAM1').active, false);
});
