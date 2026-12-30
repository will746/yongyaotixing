'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { buildReview, checklistTables } = require('../miniprogram/utils/review');
const { dispatchAction } = require('../cloudfunctions/familySync/core');
const api = require('../miniprogram/utils/api');
const iso = '2026-12-25';
const slotConfigs = [{ code: 'am', label: '早晨', hour: 8 }, { code: 'pm', label: '晚上', hour: 20 }];
const medications = [
  { id: 'a', name: '同名药', category: '自定义', dosageValue: 0.5, dosageUnit: '瓶', slots: ['am','pm'] },
  { id: 'b', name: '同名药', dosageValue: 1, dosageUnit: '颗', slots: [], isConditional: true },
  { id: 'c', name: '停用', enabled: false }, { id: 'd', name: '仅周一', weekdays: [1] }
];

async function session() {
  const db = new Map();
  const store = {
    async findSpaceByPairCode(code) {
      const doc = db.get('family_spaces'+familyCode);
      return doc && doc.pairCode === code ? {...doc, familyCode} : null;
    },
    async getDocOrNull(table,id) {return db.get(table + id);},
    async putDoc(table,id,data) {db.set(table + id, data);}
  };
  const familyCode = 'TEST0001';
  const app = payload => dispatchAction({ familyCode, todayIso:iso, action:'appSync', ...payload }, {store, viaGateway:true});
  const member = payload => dispatchAction({ familyCode, dateIso:iso, action:'getDashboard', ...payload }, {store, openId:'user'});
  const code = await app({action:'createPairCode', medications, slotConfigs});
  assert.equal((await member({action:'redeemPairCode', pairCode:code.pairCode})).ok,true);
  return { app, member };
}
const reminderLogs = slotConfigs.map(s => ({ id:'dose_'+iso+'_'+s.code, slotCode:s.code, dateIso:iso, timestamp:1234, timeStr:'08:22' }));

test('partial, optional, repeated doses, revoking the last dose and changing the plan', async () => {
  const { app, member } = await session();
  const todayDoses = {am:{taken:['a','a']},pm:{taken:[]}};
  const push = () => app({slotConfigs, medications, localConfigVersion:1, todayDoses, reminderLogs});
  await push();
  const partial = await member();
  const view = buildReview(partial,iso,iso);
  assert.equal(view.pending,2);
  assert.equal(view.taken,1);
  assert.equal(view.complete,false);
  assert.deepEqual(view.groups[0].rows.map(r => r.id), ['a','b']);
  assert.equal(partial.reminderLogs.length,1);
  assert.equal(partial.reminderLogs[0].dayComplete,false);
  todayDoses.am.skipped=['b'];
  todayDoses.pm.taken=['a'];
  await push();
  const done = await member();
  assert.ok(done.reminderLogs.every(l => l.dayComplete));
  const summary = buildReview(done,iso,iso);
  assert.deepEqual([summary.complete,summary.kinds,summary.taken,summary.skipped],[true,1,2,1]);
  const newMeds = medications.map(m => ({...m, dosageValue:9}));
  await app({slotConfigs, medications:newMeds, localConfigVersion:1, localConfigDirty:true, todayDoses, reminderLogs});
  assert.equal((await member()).dayReview[0].rows[0].doseText,'0.5瓶');
  todayDoses.pm.taken=[];
  await push();
  const undo = await member();
  assert.equal(undo.reminderLogs.length,1);
  assert.equal(undo.reminderLogs[0].dayComplete,false);
  assert.equal(buildReview(undo,iso,iso).complete,false);
});

test('saved cloud version is confirmed only by a matching App sync, stale edits rejected', async () => {
  const { app, member } = await session();
  const change = { action:'updateConfig',expectedVersion:1,medications:medications.slice(0,1) };
  const updated = await member(change);
  assert.equal(updated.configVersion,2);
  assert.equal((await member(change)).error,'CONFIG_CHANGED');
  await app({slotConfigs,medications,localConfigVersion:1});
  assert.equal((await member()).appConfirmedVersion,1);
  await app({slotConfigs,medications:change.medications,localConfigVersion:2});
  assert.equal((await member()).appConfirmedVersion,2);
});

test('new day does not erase a previously confirmed day, legacy logs never inherit current doses', async () => {
  const {app,member} = await session();
  await app({slotConfigs, medications, localConfigVersion:1, reminderLogs,
    todayDoses:{am:{taken:['a','b']},pm:{taken:['a']}}});
  await app({slotConfigs, medications, localConfigVersion:1, todayIso:'2026-12-26', todayDoses:{}, reminderLogs});
  const old=await member();
  assert.equal(old.reminderLogs.length,2);
  assert.ok(old.reminderLogs.every(log=>log.dayComplete));
  assert.equal(buildReview(old,iso,'2026-12-26').groups[0].rows[1].doseText,'1颗');
  const legacy=buildReview({medications,slotConfigs,reminderLogs:[{dateIso:iso,summary:'早晨 (08:00) · 同名药'}]},iso,'2026-12-26');
  assert.equal(legacy.groups[0].rows[0].doseText,undefined);
  assert.equal(legacy.complete,false);
  assert.equal(buildReview({},iso,'2026-12-26').groups.length,0);
});

const pages = {};
for (const name of ['today','plan','medEdit','history']) {
  global.Page = p => { pages[name]=p; };
  require('../miniprogram/pages/'+name+'/'+name);
}
delete global.Page;
function page(name) {
  return {...pages[name], data:{...pages[name].data}, setData(patch){Object.assign(this.data,patch);}};
}

test('plan filters and searching retain Android ordering, units and implicit first slot', () => {
  const plan=page('plan');
  plan.applyData({slotConfigs,medications,configVersion:5,configUpdatedBy:'family',appConfirmedVersion:4});
  assert.match(plan.data.syncLabel,/待 App/);
  plan.onSearch({detail:{value:'同名'}});
  assert.equal(plan.data.results.length,2);
  plan.selectFilter({currentTarget:{dataset:{key:'optional'}}});
  assert.equal(plan.data.results[0].dosageText,'1颗');
  assert.equal(plan.data.results[0].slotLabels,'08:00');
});

test('medication edit round trip preserves custom units, categories and version', async t => {
  global.wx={showLoading(){},hideLoading(){},showToast(){}};
  t.after(()=>{delete global.wx;});
  const edit=page('medEdit');
  edit.setData({isEdit:true,medId:'a',familyCode:'TEST0001'});
  t.mock.method(api,'getDashboard',async()=>({slotConfigs,medications:[{...medications[0],dosageUnit:'量杯'}],configVersion:7}));
  let saved;
  t.mock.method(api,'updateConfig', async payload=>{saved=payload;throw new Error('local test');});
  await edit.loadData();
  await edit.onSave();
  assert.equal(saved.expectedVersion,7);
  assert.equal(saved.medications[0].dosageUnit,'量杯');
  assert.equal(saved.medications[0].category,'自定义');
  assert.equal(saved.medications[0].dosageValue,0.5);
});

test('calendar distinguishes a partial log from a confirmed day', async t => {
  const h=page('history');
  t.mock.method(api,'getDashboard',async()=>({
    reminderLogs:[{dateIso:iso},{dateIso:'2026-12-24',dayComplete:true}],
    dayReview:[{...slotConfigs[0],rows:[{id:'a',status:'taken'},{id:'b',status:'pending'}]}]
  }));
  await h.readDay('TEST0001', iso);
  assert.equal(h.data.calendarCells.find(c=>c.iso===iso).partial,true);
  assert.equal(h.data.completedCount,1);
  assert.equal(h.data.calendarCells.find(c=>c.iso==='2026-12-24').hasLog,true);
  assert.equal(h.data.calendarCells.find(c=>c.iso===iso).hasLog,false);
  assert.equal(h.data.pages,undefined);
});

test('checklist separates medication types and preserves slot order, dose and status', () => {
  const view = buildReview({slotConfigs, medications, doses:{
    am:{taken:['a'],skipped:['b']},pm:{taken:['a']}
  }},iso,iso);
  assert.equal(view.complete,true);
  assert.equal(view.kinds,1);
  const tables=checklistTables(view.groups[0],false);
  assert.deepEqual(tables.map(t=>t.title),['长期服用','按需服用','已停用']);
  assert.deepEqual(tables.map(t=>t.rows[0].label),['已服用','无需服用','已停用']);
  assert.deepEqual(tables.map(t=>t.rows[0].doseText),['0.5瓶','1颗','']);
  assert.equal(checklistTables(view.groups[1],false).length,1);
  assert.equal(checklistTables(view.groups[0],true)[0].key,'legacy');
});

test('opening the checklist, swiping, and refreshing preserve the right checklist', async t => {
  const app = { globalData: { familyCode: 'TEST0001', familyName: '家庭用药', families: [] }, setFamily() {} };
  global.getApp = () => app;
  t.after(() => { delete global.getApp; });
  const home = page('today');
  const today = require('../miniprogram/utils/format').getTodayIso();
  t.mock.method(api, 'getDashboard', async () => ({
    slotConfigs, medications: medications.slice(0, 2),
    doses: { am: { taken: ['a', 'b'] }, pm: { taken: [] } }
  }));
  home.data.familyCode = 'TEST0001';
  home.data.selectedDateIso = today;
  await home.loadDashboard(false);
  assert.deepEqual(home.data.pages.map(s => s.done), [true, false]);
  home.tapSlot({ currentTarget: { dataset: { index: 1 } } });
  assert.equal(home.data.pages[home.data.slotIndex].code, 'pm');
  assert.equal(home.data.pages[home.data.slotIndex].taken, 0);
  home.swipeSlot({ detail: { source: 'touch', current: 0 } });
  assert.equal(home.data.pages[home.data.slotIndex].taken, 2);
  home.tapSlot({ currentTarget: { dataset: { index: 1 } } });
  await home.loadDashboard(false);
  assert.equal(home.data.pages[home.data.slotIndex].code, 'pm');
});

test('calendar keeps synced smiles and selecting a date renders it on Home with backToToday', async t => {
  const app = {
    globalData: { familyCode: 'TEST0001', familyName: '家庭用药', families: [], selectedDateIso: '' },
    requireFamily: async () => ({ familyCode: 'TEST0001', familyName: '家庭用药' }),
    setFamily(c, n) { app.globalData.familyCode = c; app.globalData.familyName = n; },
    setSelectedDate(iso) { app.globalData.selectedDateIso = iso; }
  };
  let backCalls = 0;
  global.getApp = () => app;
  global.wx = {
    navigateBack() { backCalls++; },
    showTabBar() {},
    hideTabBar() {}
  };
  t.after(() => { delete global.wx; delete global.getApp; });

  const h = page('history');
  const completed = '2024-01-02';
  const partial = '2024-01-03';
  const logs = [
    { dateIso: completed, dayComplete: true },
    { dateIso: partial, dayComplete: false }
  ];
  t.mock.method(api, 'getDashboard', async (_, date) => ({
    familyCode: 'TEST0001',
    familyName: '家庭用药',
    reminderLogs: logs,
    dayReview: [{ ...slotConfigs[0], rows: [
      { id: 'a', name: '测试药品', status: 'taken' },
      { id: 'b', name: '测试药品乙', status: date === completed ? 'taken' : 'pending' }
    ] }]
  }));
  await h.readDay('TEST0001', partial);
  const cell = date => h.data.calendarCells.find(c => c.iso === date);
  assert.equal(cell(completed).hasLog, true);
  assert.equal(cell(partial).partial, true);

  h.onSelectDate({ currentTarget: { dataset: { iso: completed } } });
  assert.equal(app.globalData.selectedDateIso, completed);
  assert.equal(backCalls, 1);

  const home = page('today');
  await home.onShow();
  assert.equal(home.data.selectedDateIso, completed);
  assert.equal(home.data.isHistoryDate, true);
  assert.equal(home.data.dateStr, '2024年1月2日');
  assert.equal(home.data.pages[0].tables[0].rows[0].label, '已服用');

  await home.backToToday();
  assert.equal(app.globalData.selectedDateIso, '');
  assert.equal(home.data.isHistoryDate, false);
});

test('invalid edits, incomplete pushes and duplicate saves do not replace a confirmed plan', async () => {
  const { member, app } = await session();
  const edit = changes => member({action:'updateConfig',expectedVersion:1,...changes});
  for (const change of [
    { medications: [medications[0], medications[0]] },
    { medications: [{ ...medications[0], slots:['missing'] }] },
    { medications: [{ ...medications[0], dosageValue:0 }] },
    { slotConfigs: [{ code:'am',hour:0,minute:5 }, { code:'pm',hour:23,minute:35 }] },
    { slotConfigs: [{ code:'am',hour:8 }, { code:'am',hour:18 }] }
  ]) assert.equal((await edit(change)).error, 'INVALID_PLAN');
  assert.equal((await edit({expectedVersion:undefined})).error, 'CONFIG_CHANGED');
  assert.equal((await app({localConfigVersion:1,localConfigDirty:true,medications:[]})).error, 'INCOMPLETE_PLAN');
  assert.equal((await edit({ medications })).unchanged, true);
  const unchanged = await app({slotConfigs,medications,localConfigVersion:1,localConfigDirty:true});
  assert.equal(unchanged.configVersion,1);
  assert.equal((await member()).medications.length,4);
});

test('several pending edits retain the last confirmed plan until receipt of the latest one', async () => {
  const {member,app} = await session();
  const update = (expectedVersion,dosageValue) => member({
    action:'updateConfig', expectedVersion, medications:[{...medications[0],dosageValue}]
  });
  await update(1,1);
  await update(2,2);
  const saved = await member();
  assert.equal(saved.medications[0].dosageValue,2);
  assert.equal(api.activePlan(saved).medications[0].dosageValue,0.5);
  const pull = await app({localConfigVersion:1,slotConfigs,medications});
  assert.equal(pull.familyCode, saved.familyCode);
  assert.equal(pull.configAction, 'APPLY_REMOTE');
  await app({localConfigVersion:3,slotConfigs:pull.slotConfigs,medications:pull.medications,todayDoses:{}});
  const confirmed = await member();
  assert.equal(confirmed.appConfirmedVersion,3);
  assert.equal(confirmed.confirmedPlan,undefined);
  assert.equal(api.activePlan(confirmed).medications[0].dosageValue,2);
});

test('late dose upload cannot restore an undone record, daily pause expires and logs stay compact', async () => {
  const {member,app} = await session();
  const push = (taken,updatedAt) => app({slotConfigs, medications, localConfigVersion:1, reminderLogs,
    todayPausedIds:['b'], todayDoses:{am:{taken, skipped:['a'],updatedAt}, pm:{taken:[],updatedAt}}});
  await push(['a'],100);
  const first = await member();
  assert.deepEqual(first.doses.am.skipped,[]);
  assert.equal(first.dayReview[0].rows.length,1);
  assert.equal(first.medications[1].enabled,true);
  assert.equal(first.reminderLogs[0].summary,undefined);
  await push([],300);
  await push(['a'],200);
  const latest = await member();
  assert.deepEqual(latest.doses.am.taken,[]);
  assert.deepEqual(latest.doses.am.skipped,['a']);
  assert.equal(latest.reminderLogs.length,0);
  const next = await member({dateIso:'2026-12-26'});
  assert.deepEqual(next.todayPausedIds,[]);
  assert.equal(buildReview(next,'2026-12-26','2026-12-26').groups[0].rows.length,2);
});

test('offline history uses its own date and dose, remains idempotent, and never overwrites the current plan', async () => {
  const { app, member } = await session();
  const offline = { todayIso: iso, slotConfigs, medications, todayPausedIds:['b'],
    todayDoses: { am:{taken:['a'], updatedAt:123}, pm:{taken:['a'], updatedAt:124} },
    reminderLogs };
  const sync = () => app({todayIso:'2026-12-26',localConfigVersion:1,localConfigDirty:true, slotConfigs,
    medications:[{...medications[0],dosageValue:2}],todayDoses:{},previousDays:[offline]});
  const response = await sync();
  assert.deepEqual(response.receivedDays,[iso]);
  await sync();
  const old = await member();
  const current = await member({ dateIso:'2026-12-26' });
  assert.equal(old.reminderLogs.length,2);
  assert.equal(old.dayReview[0].rows[0].doseText,'0.5瓶');
  assert.equal(current.dayReview[0].rows[0].doseText,'2瓶');
  assert.deepEqual(current.doses,{});
  assert.ok(current.reminderLogs.every(l => l.dayComplete && !l.summary && !l.slotCode));
});

test('one recorded slot still shows all scheduled tabs, original taken dose, and pending medications', async t => {
  const today = require('../miniprogram/utils/format').getTodayIso();
  const times = [slotConfigs[1], slotConfigs[0], { code:'noon', label:'中午', hour:13 }];
  const data = {
    slotConfigs:times,
    medications:[{ id:'a', name:'示例甲', slots:['am','noon','pm'], dosageValue:2, dosageUnit:'片' },
      { id:'b', name:'示例乙', slots:['noon'], isConditional:true, dosageValue:0.5, dosageUnit:'粒' }],
    doses:{ am:{ taken:['a'] } },
    dayReview:[{ ...slotConfigs[0], rows:[{ id:'a',name:'示例甲',doseText:'1片',status:'taken' }] }],
    reminderLogs:[{ dateIso:today, slotCode:'am', timeStr:'08:42',dayComplete:true }]
  };
  const app = { globalData: { familyCode: 'TEST0001', familyName: '家庭用药', families: [] }, setFamily() {} };
  global.getApp = () => app;
  t.after(() => { delete global.getApp; });
  const home = page('today');
  t.mock.method(api, 'getDashboard', async () => data);
  home.data.familyCode = 'TEST0001';
  home.data.selectedDateIso = today;
  await home.loadDashboard(false);
  assert.deepEqual(home.data.pages.map(s => s.time), ['08:00', '13:00', '20:00']);
  assert.deepEqual(home.data.pages.map(s => s.done), [true, false, false]);
  assert.deepEqual(home.data.pages.map(s => s.taken), [1, 0, 0]);
  assert.equal(home.data.pages[0].tables[0].rows[0].doseText, '1片');
  assert.equal(home.data.pages[0].clock, '08:42');
  assert.deepEqual(home.data.pages[1].tables.map(t => t.rows[0].doseText), ['2片', '0.5粒']);
  assert.equal(home.data.pages[2].tables[0].rows[0].label, '待服用');
  assert.equal(buildReview(data, '2020-01-01', today).groups.length, 1);
});

test('today fills empty or old snapshots without taking future edits or treating empty times as doses', () => {
  const data = { configVersion:2, configUpdatedBy:'family',appConfirmedVersion:1,
    medications:[], slotConfigs:[], confirmedPlan:{slotConfigs,medications:medications.slice(0,1)} };
  const empty = buildReview({...data,dayReview:[]},iso,iso);
  assert.deepEqual(empty.groups.map(g=>g.rows.length),[1,1]);
  const legacy = buildReview({...data,reminderLogs:[{id:'one',dateIso:iso,slotCode:'am',
    timeStr:'08:12',summary:'早晨 (08:00) · 原药名'}]},iso,iso);
  assert.deepEqual(legacy.groups.map(g=>g.time),['08:00','20:00']);
  assert.equal(legacy.groups[0].rows[0].name,'原药名');
  assert.equal(legacy.groups[0].rows[0].doseText,undefined);
  assert.equal(legacy.groups[1].rows[0].label,'待服用');
  const paused = buildReview({...data,todayPausedIds:['a']},iso,iso);
  assert.deepEqual(paused.groups.map(g=>g.rows.length),[0,0]);
  assert.equal(paused.complete,false);
});

test('only actual intake gives a calendar smile, and the last undo clears it', () => {
  const h = page('history');
  const fmt = require('../miniprogram/utils/format');
  assert.equal(h.data.slotSun, fmt.ICONS.slotSun);
  assert.notEqual(h.data.slotSunGray, h.data.slotSun);
  assert.equal(h.data.slotSunGray.replace(/%23[0-9A-F]{6}/g, ''), h.data.slotSun.replace(/%23[0-9A-F]{6}/g, ''));
  const state = { todayIso:iso, selectedDateIso:iso, calYear:2026, calMonth:12 };
  const cell = date => h.data.calendarCells.find(c => c.iso === date);
  const show = (am, pm) => h.showDay({
    slotConfigs, medications, doses:{am:{taken:am, skipped:['b']},pm:{taken:pm}},
    reminderLogs:[{dateIso:iso,dayComplete:true},{dateIso:'2026-12-22',totalCount:0},
      {dateIso:'2026-12-23',dayComplete:false},{dateIso:'2026-12-24',dayComplete:true},
      {dateIso:'2026-12-26',dayComplete:true}]
  },state);
  const status = date => [cell(date).hasLog, cell(date).partial];
  show(['a'], ['a']);
  assert.deepEqual(status(iso),[true,false]);
  assert.equal(h.data.completedCount,2);
  assert.deepEqual(status('2026-12-22'),[false,false]);
  assert.deepEqual(status('2026-12-23'),[false,true]);
  assert.deepEqual(status('2026-12-24'),[true,false]);
  assert.deepEqual(status('2026-12-26'),[false,false]);
  show(['a'], []);
  assert.deepEqual(status(iso),[false,true]);
  assert.equal(h.data.completedCount,1);
  show([], []);
  assert.deepEqual(status(iso),[false,false]);
});

test('today-only pauses and stopped plans never replace the recorded dose or leak into past plans', () => {
  const data = {slotConfigs, medications:[{...medications[0],enabled:false,dosageValue:3}, medications[1]],
    todayPausedIds:['b'], doses:{am:{taken:['a']}},
    dayReview:[{...slotConfigs[0], rows:[{id:'a',status:'taken',doseText:'0.5瓶',name:'旧药名'}]}]};
  const review = buildReview(data,iso,iso);
  assert.deepEqual([review.kinds,review.pending,review.taken],[1,0,1]);
  assert.equal(review.groups[0].rows[0].doseText,'0.5瓶');
  assert.deepEqual(review.groups[0].stopped.map(r=>[r.id,r.label]),
    [['a','已停用'],['b','今日暂停']]);
  assert.deepEqual(review.groups[1].stopped.map(r=>r.id),['a']);
  assert.equal(review.groups[1].done,false);
  assert.equal(buildReview(data,iso,'2026-12-26').groups[0].stopped.length,0);
});

test('the checklist is read-only for every status, including a stopped plan awaiting sync', async t => {
  const app = { globalData: { familyCode: 'TEST0001', familyName: '家庭用药', families: [] }, setFamily() {} };
  global.getApp = () => app;
  t.after(() => { delete global.getApp; });
  const home = page('today');
  const fmt = require('../miniprogram/utils/format');
  t.mock.method(fmt, 'getTodayIso', () => iso);
  const stopped = { ...medications[2], slots: ['am', 'pm'] };
  const data = {
    slotConfigs, configVersion: 4, appConfirmedVersion: 3, configUpdatedBy: 'family',
    medications: [medications[0], medications[1], { ...stopped, enabled: true }],
    confirmedPlan: { slotConfigs, medications: [medications[0], medications[1], stopped] },
    doses: { am: { taken: ['a'], skipped: ['b'] } }
  };
  t.mock.method(api, 'getDashboard', async () => data);
  const update = t.mock.method(api, 'updateConfig', async () => ({}));
  home.data.familyCode = 'TEST0001';
  home.data.selectedDateIso = iso;
  await home.loadDashboard(false);
  assert.deepEqual(home.data.pages[0].tables.map(table => table.rows[0].label),
    ['已服用', '无需服用', '恢复待同步']);
  home.selectSlot(1);
  assert.deepEqual(home.data.pages[1].tables.map(table => table.rows[0].label), ['待服用', '恢复待同步']);
  const markup = require('node:fs').readFileSync(require.resolve('../miniprogram/pages/today/today.wxml'), 'utf8');
  const tables = markup.slice(markup.indexOf('<swiper-item'), markup.indexOf('</swiper-item>'));
  assert.match(tables, /<view>状态<\/view>/);
  assert.doesNotMatch(tables, /恢复服用|恢复待服|<button/);
  assert.equal(home.restoreMed, undefined);
  assert.equal(update.mock.callCount(), 0);
  const syncedReview = buildReview({ ...data, appConfirmedVersion: 4 }, iso, iso);
  assert.deepEqual(syncedReview.groups.map(group => group.stopped.length), [0, 0]);
});

test('a pending stop stays in its original slot until acknowledged and does not modify the snapshot', () => {
  const row = { id:'a', status:'taken', name:'同名药', doseText:'0.5瓶' };
  const data = {configVersion:2, appConfirmedVersion:1, configUpdatedBy:'family',
    slotConfigs, medications:[{...medications[0],enabled:false}],
    confirmedPlan:{slotConfigs,medications:[medications[0]]},
    dayReview:[{...slotConfigs[0],rows:[row]}]};
  const before = buildReview(data,iso,iso);
  assert.deepEqual(before.groups.map(g=>g.rows[0].stopping),[true,true]);
  assert.equal(before.pending,1);
  assert.equal(row.stopping,undefined);
  const after = buildReview({...data,appConfirmedVersion:2},iso,iso);
  assert.equal(after.pending,0);
  assert.equal(after.groups[0].rows[0].stopping,undefined);
  assert.equal(after.groups[1].stopped[0].label,'已停用');
});

test('historical smiles use the saved time evidence without inferring a completed day from a partial list', () => {
  const logs = [{id:'one', slotCode:'am', dateIso:iso, summary:'早晨 (08:00) · 示例药', totalCount:1}];
  const review = extra => buildReview({reminderLogs:[{...logs[0], ...extra}]},iso,'2026-12-26');
  assert.equal(review({}).groups[0].done,false);
  assert.equal(review({slotComplete:true,dayComplete:false}).groups[0].done,true);
  assert.equal(review({slotComplete:true,dayComplete:false}).complete,false);
  assert.equal(review({dayComplete:true}).groups[0].done,true);
});

test('regular medication marked skipped displays as not needed and finishes slot when another med is taken', () => {
  const r1 = { id: 'r1', name: '甲药', slots: ['am'], isConditional: false, dosageValue: 1, dosageUnit: '片' };
  const r2 = { id: 'r2', name: '乙药', slots: ['am'], isConditional: false, dosageValue: 1, dosageUnit: '片' };
  const viewWithTaken = buildReview({
    slotConfigs: [slotConfigs[0]],
    medications: [r1, r2],
    doses: { am: { taken: ['r1'], skipped: ['r2'] } }
  }, iso, iso);
  assert.equal(viewWithTaken.groups[0].rows[1].status, 'skipped');
  assert.equal(viewWithTaken.groups[0].rows[1].label, '无需服用');
  assert.equal(viewWithTaken.groups[0].done, true);
  assert.equal(viewWithTaken.complete, true);

  const viewOnlySkipped = buildReview({
    slotConfigs: [slotConfigs[0]],
    medications: [r1, r2],
    doses: { am: { taken: [], skipped: ['r1', 'r2'] } }
  }, iso, iso);
  assert.equal(viewOnlySkipped.groups[0].done, false);
  assert.equal(viewOnlySkipped.complete, false);
});
