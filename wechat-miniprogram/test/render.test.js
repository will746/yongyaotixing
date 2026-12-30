'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const api = require('../miniprogram/utils/api');
const fmt = require('../miniprogram/utils/format');
const today = fmt.getTodayIso();
const familyCode = 'TEST0001';
const sample = {
  ok: true, familyCode, dateIso: today, configVersion: 1,
  slotConfigs: [{ code: 'am', label: '早晨', hour: 8, minute: 0 }],
  medications: [{ id: 'a', name: '示例', dosageValue: 1, dosageUnit: '片', slots: ['am'] }],
  doses: { am: { taken: ['a'] } }, reminderLogs: [{ dateIso: today, dayComplete: true }]
};

const pages = {};
for (const name of ['today', 'history', 'settings', 'plan', 'medEdit', 'slotEdit']) {
  global.Page = page => { pages[name] = page; };
  require('../miniprogram/pages/' + name + '/' + name);
}
delete global.Page;

function setup(t) {
  api.clearDashboard();
  const calls = [];
  const toasts = [];
  const family = { familyCode };
  global.getApp = () => ({ globalData: family, requireFamily: async () => family, setFamily() {} });
  global.wx = {
    cloud: { callFunction(params) { calls.push(params); } },
    showToast({ title }) { toasts.push(title); },
    pageScrollTo() {}
  };
  t.after(() => { api.clearDashboard(); delete global.wx; delete global.getApp; });
  function page(name) {
    return {
      ...pages[name], data: { ...pages[name].data }, frames: [],
      setData(fields) {
        Object.assign(this.data, fields);
        this.frames.push({ ...this.data });
      }
    };
  }
  function respond(result = sample, index = 0) {
    calls.splice(index, 1)[0].success({ result });
  }
  return { page, calls, respond, toasts };
}

test('home and calendar share an in-flight request and each renders a complete result', async t => {
  const { page, calls, respond } = setup(t);
  const home = page('today');
  const history = page('history');
  const requests = [home.onShow(), history.onShow()];
  await Promise.resolve();
  assert.equal(calls.length, 1);
  assert.equal(history.frames.length, 1);
  assert.ok(history.frames[0].calendarCells.length >= 28);
  assert.equal(history.frames[0].ready, false);
  respond();
  await Promise.all(requests);
  assert.equal(home.frames.length, 2);
  assert.equal(home.frames[1].pages[0].code, 'am');
  assert.equal(home.frames[1].pages[0].tables[0].rows[0].label, '已服用');
  assert.equal(history.frames.length, 2);
  assert.equal(history.frames[1].completedCount, 1);
  assert.equal(history.frames[1].pages, undefined);
});

test('warm visits render once, then identical server data does not redraw pages', async t => {
  const { page, respond } = setup(t);
  const seed = api.getDashboard(familyCode, today);
  respond();
  await seed;
  for (const name of ['history', 'plan', 'settings']) {
    const p = page(name);
    const loading = p.onShow();
    await Promise.resolve();
    assert.equal(p.frames.length, 1);
    assert.equal(p.data.ready, true);
    respond({ ...sample, serverTime: 123 });
    await loading;
    assert.equal(p.frames.length, 1);
  }
});

test('refresh changes only after the reply, keeps visible content on network errors', async t => {
  const { page, calls, respond, toasts } = setup(t);
  const h = page('history');
  const start = h.readDay(familyCode, today);
  respond();
  await start;
  const updated = h.loadData();
  assert.equal(h.data.completedCount, 1);
  respond({ ...sample, doses: {}, reminderLogs: [] });
  await updated;
  assert.equal(h.data.completedCount, 0);
  const frames = h.frames.length;
  const failed = h.loadData();
  calls.shift().fail({errMsg:'offline'});
  await failed;
  assert.equal(h.frames.length, frames);
  assert.equal(toasts.length, 1);
});

test('changing dates clears the previous rows in the same frame and ignores late results', async t => {
  const { page, respond } = setup(t);
  const home = page('today');
  home.data.familyCode = familyCode;
  const start = home.loadDashboard(false);
  respond();
  await start;
  assert.equal(home.data.pages.length, 1);

  const app = getApp();
  app.globalData.selectedDateIso = '2024-01-01';
  const first = home.onShow();
  await Promise.resolve();
  assert.equal(home.data.dashboardReady, false);
  assert.equal(home.data.pages.length, 0);
  assert.equal(home.data.isHistoryDate, true);

  app.globalData.selectedDateIso = '2024-01-02';
  const second = home.onShow();
  await Promise.resolve();
  assert.equal(home.data.selectedDateIso, '2024-01-02');
  respond({ ...sample, dateIso: '2024-01-02', dayReview: [] }, 1);
  await second;
  respond(sample);
  await first;
  assert.equal(home.data.selectedDateIso, '2024-01-02');
  assert.equal(home.data.dashboardReady, true);
  assert.equal(home.data.pages.length, 0);
});

test('snapshots expire, never cross families, and are invalidated on save or session change', async t => {
  const { respond } = setup(t);
  const now = Date.now();
  const clock = t.mock.method(Date, 'now', () => now);
  const first = api.getDashboard(familyCode, today);
  respond();
  await first;
  assert.equal(api.peekDashboard('TEST0002', today), null);
  assert.equal(api.peekDashboard(familyCode, today), sample);
  clock.mock.mockImplementation(() => now + 31000);
  assert.equal(api.peekDashboard(familyCode, today), null);
  const next = api.getDashboard(familyCode, today);
  respond();
  await next;
  const save = api.updateConfig({familyCode});
  respond();
  await save;
  assert.equal(api.peekDashboard(familyCode, today), null);
  const old = api.getDashboard(familyCode, today);
  api.clearDashboard();
  respond();
  await assert.rejects(old);
  assert.equal(api.peekDashboard(familyCode, today), null);
});

test('editors wait for live config before revealing editable fields', async t => {
  const { page, respond } = setup(t);
  for (const name of ['medEdit', 'slotEdit']) {
    const editor = page(name);
    editor.data.familyCode = familyCode;
    const loading = editor.loadData();
    assert.equal(editor.data.ready, false);
    respond();
    await loading;
    assert.equal(editor.frames.length, 1);
    assert.equal(editor.data.ready, true);
    assert.equal(editor.data.configVersion, 1);
  }
});

test('wrong family, day or incomplete plan never enters the dashboard cache', async t => {
  const { respond } = setup(t);
  for (const wrong of [{ familyCode: 'TEST0002' }, { dateIso: '2000-01-01' }, { medications: null }]) {
    const load = api.getDashboard(familyCode, today);
    respond({ ...sample, ...wrong });
    await assert.rejects(load, /不匹配/);
    assert.equal(api.peekDashboard(familyCode, today), null);
  }
});

test('pending edits stay in management until App confirmation; pause only affects today', async t => {
  const { respond, page } = setup(t);
  const home = page('today'), plan = page('plan'), settings = page('settings');
  const pending = [home.onShow(), plan.onShow(), settings.onShow()];
  await Promise.resolve();
  respond({ ...sample, configUpdatedBy: 'family', configVersion: 2, appConfirmedVersion: 1,
    medications: [{ ...sample.medications[0], dosageValue: 2 }],
    confirmedPlan: { slotConfigs: sample.slotConfigs, medications: sample.medications }, lastAppSyncAt: Date.now()
  });
  await Promise.all(pending);
  assert.equal(home.data.pages[0].tables[0].rows[0].doseText, '1片');
  assert.equal(plan.rawMeds[0].dosageValue, 2);
  assert.equal(home.data.pendingPlan, true);
  assert.equal(settings.data.hasSynced, false);
  const refresh = home.loadDashboard();
  respond({ ...sample, todayPausedIds: ['a'], doses: {}, configVersion: 2, appConfirmedVersion: 2 });
  await refresh;
  assert.equal(home.data.pendingPlan, false);
  assert.equal(home.data.pages[0].taken, 0);
  assert.equal(home.data.pages[0].tables[0].rows[0].label, '今日暂停');
});

test('home reserves smile space and checklist status stays independent of the calendar', async t => {
  const { page, respond } = setup(t);
  const home = page('today'), history = page('history');
  const day = {
    ...sample,
    slotConfigs: [...sample.slotConfigs, {code:'pm', label:'晚上', hour:20, minute:30}],
    medications: [
      {...sample.medications[0],slots:['am','pm']},
      {id:'b',name:'按需药',isConditional:true,slots:['am']}
    ],
    doses: {am:{taken:['a'], skipped:['b']}},
    reminderLogs: [{dateIso:today,slotCode:'am',dayComplete:false}]
  };
  const initial = home.onShow();
  await Promise.resolve();
  respond(day);
  await initial;
  const read = history.readDay(familyCode, today);
  respond(day);
  await read;
  const check = (states, complete) => {
    assert.deepEqual(home.data.pages.map(s=>s.done),states);
    assert.equal(history.data.calendarCells.find(c=>c.iso===today).hasLog,complete);
  };
  check([true,false],false);
  home.selectSlot(1);
  check([true,false],false);
  for (const [doses, states, complete] of [
    [{...day.doses, pm:{taken:['a']}}, [true,true], true],
    [{am:{taken:['a']}}, [false,false], false],
    [{}, [false,false], false]
  ]) {
    const refresh = [home.loadDashboard(),history.loadData()];
    respond({...day,doses,reminderLogs:[]});
    await Promise.all(refresh);
    check(states,complete);
  }
});

test('home displays checklist tables directly and switches families by tapping top-left avatars', async t => {
  const { page, respond } = setup(t);
  const app = {
    globalData: {
      familyCode: 'FAM1',
      familyName: '爸爸',
      families: [
        { familyCode: 'FAM1', familyName: '爸爸', lastAppSyncAt: 1000 },
        { familyCode: 'FAM2', familyName: '妈妈', lastAppSyncAt: 2000 }
      ]
    },
    requireFamily: async () => ({ familyCode: app.globalData.familyCode, familyName: app.globalData.familyName }),
    setFamily(c, n) { app.globalData.familyCode = c; app.globalData.familyName = n; api.clearDashboard(); },
    switchFamily(c) {
      const f = app.globalData.families.find(x => x.familyCode === c);
      if (!f) return null;
      this.setFamily(f.familyCode, f.familyName);
      return f;
    }
  };
  global.getApp = () => app;
  const home = page('today');
  const start = home.onShow();
  await Promise.resolve();
  respond({ ...sample, familyCode: 'FAM1', familyName: '爸爸' });
  await start;
  assert.equal(home.data.familyName, '爸爸');
  assert.equal(home.data.avatarChar, '爸');
  assert.equal(home.data.families.length, 2);
  assert.equal(home.data.families[0].active, true);
  assert.equal(home.data.families[1].active, false);
  assert.equal(home.data.pages[0].tables[0].title, '长期服用');

  const switching = home.onSwitchFamily({ currentTarget: { dataset: { code: 'FAM2' } } });
  assert.equal(home.data.familyCode, 'FAM2');
  assert.equal(home.data.families[0].active, false);
  assert.equal(home.data.families[1].active, true);
  assert.deepEqual(home.data.pages, []);
  await Promise.resolve();
  respond({ ...sample, familyCode: 'FAM2', familyName: '妈妈', medications: [{ id: 'm2', name: '妈妈药', dosageValue: 2, dosageUnit: '粒', slots: ['am'] }], doses: {} });
  await switching;
  assert.equal(home.data.familyName, '妈妈');
  assert.equal(home.data.avatarChar, '妈');
  assert.equal(home.data.pages[0].tables[0].rows[0].name, '妈妈药');
});

test('today reports hasAnyRows false when slots exist with zero meds and skips all-skipped slots', async t => {
  const { page, respond } = setup(t);
  const home = page('today');
  home.data.familyCode = familyCode;
  const emptyLoad = home.loadDashboard(false);
  respond({ ...sample, medications: [], doses: {}, reminderLogs: [] });
  await emptyLoad;
  assert.equal(home.data.pages.length, 1);
  assert.equal(home.data.hasAnyRows, false);

  const skipLoad = home.loadDashboard(false);
  respond({
    ...sample,
    slotConfigs: [
      { code: 'am', label: '早晨', hour: 8, minute: 0 },
      { code: 'pm', label: '晚上', hour: 20, minute: 0 }
    ],
    medications: [
      { id: 'r1', name: '早药', dosageValue: 1, dosageUnit: '片', slots: ['am'] },
      { id: 'r2', name: '晚药', dosageValue: 1, dosageUnit: '片', slots: ['pm'] }
    ],
    doses: { am: { taken: [], skipped: ['r1'] } },
    reminderLogs: []
  });
  await skipLoad;
  assert.equal(home.data.hasAnyRows, true);
  assert.equal(home.data.pages[0].allSkipped, true);
  assert.equal(home.data.pages[0].handled, true);
  assert.equal(home.data.selectedSlotCode, 'pm');
});

test('plan actions, family menu and full-width checklist pages keep controls in their proper context', () => {
  const fs = require('node:fs');
  const template = name => fs.readFileSync(require.resolve('../miniprogram/pages/'+name+'/'+name+'.wxml'),'utf8');
  const plan = template('plan');
  assert.doesNotMatch(plan, /goSlotEdit|服药时段/);
  assert.match(plan, /icons\.edit/);
  assert.match(plan, /icons\.remove/);
  const todayTpl = template('today');
  assert.match(todayTpl, /bindtap="onSwitchFamily"/);
  assert.match(todayTpl, /bindtap="backToToday"/);
  assert.doesNotMatch(todayTpl, /openFamilySwitcher|familySwitcherOpen/);
  const settings = template('settings');
  assert.match(settings, /bindtap="showSyncMenu"/);
  assert.doesNotMatch(settings, /bindtap="unbindFamily"|解除绑定/);
  assert.match(settings, /bindtap="goBindFamily"/);
  assert.match(settings, /bindtap="onSwitchFamily"/);
  const calendar = template('history');
  assert.match(calendar, /item\.hasLog \? slotSun : slotSunGray/);
  assert.doesNotMatch(calendar, /seg-track|swiper-item|activeTab/);
});

test('reset clears other dates from cache and a late old response cannot restore them', async t => {
  const { respond } = setup(t);
  const past = '2025-01-01';
  const seed = api.getDashboard(familyCode, past);
  respond({ ...sample, dateIso:past });
  await seed;
  const late = api.getDashboard(familyCode, past);
  const next = api.getDashboard(familyCode, today);
  respond({ ...sample, reminderLogs:[], doses:{}, lastRecordResetAt:123 }, 1);
  await next;
  assert.equal(api.peekDashboard(familyCode, past), null);
  respond({ ...sample, dateIso:past });
  await assert.rejects(late);
  assert.equal(api.peekDashboard(familyCode, past), null);
  assert.deepEqual(api.peekDashboard(familyCode, today).reminderLogs, []);
});
