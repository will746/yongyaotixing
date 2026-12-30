'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const api = require('../miniprogram/utils/api');
const schedule = require('../miniprogram/utils/schedule');
const { describe, spelling, move } = require('../miniprogram/utils/plan');
const pkg = require('../miniprogram/utils/packages');
const pages = {};
for (const name of ['medEdit', 'plan', 'today', 'history', 'slotEdit', 'settings']) {
  global.Page = (p) => {
    pages[name] = p;
  };
  require('../miniprogram/pages/' + name + '/' + name);
}
delete global.Page;
function page(name) {
  return {
    ...pages[name],
    data: { ...pages[name].data },
    setData(patch) {
      Object.assign(this.data, patch);
    }
  };
}
const event = (dataset) => ({ currentTarget: { dataset } });
function slot(hour, minute, lead = 30, label = '时段') {
  return {
    code: hour + '-' + minute,
    hour,
    minute,
    label,
    earlyReminderMinutes: lead,
    earlyReminderEnabled: true,
    reminderType: 'ALARM'
  };
}
const morning = slot(8, 30),
  noon = slot(13, 0),
  evening = slot(20, 30);
const slots = [evening, noon, morning];
test('closed reminder intervals, midnight wrap, disabled lead, and self edits', () => {
  assert.equal(schedule.conflict(slot(9, 0), slots), morning);
  assert.equal(schedule.conflict(slot(9, 1), slots), undefined);
  assert.equal(schedule.conflict({ ...morning, minute: 31 }, slots), undefined);
  assert.equal(schedule.conflict({ ...slot(9, 0), earlyReminderEnabled: false }, slots), undefined);
  const late = slot(23, 50),
    early = slot(0, 15, 25);
  assert.equal(schedule.startLabel(early), '前一天 23:50');
  assert.equal(schedule.conflict(late, [early]), early);
  assert.equal(schedule.conflict(early, [late]), late);
  assert.equal(schedule.conflict(slot(0, 15, 24), [late]), undefined);
  assert.equal(schedule.conflict(slot(0, 15, 60), [late]), late);
});
test('frequency presets reuse nearby slots without changing existing alarms', () => {
  const r = schedule.recommend(2, slots);
  assert.deepEqual(r.selected, [morning.code, evening.code]);
  assert.equal(r.slots.length, 3);
  assert.equal(r.slots[0].reminderType, 'ALARM');
  const preset = schedule.recommend(3, []);
  assert.deepEqual(preset.slots.map(schedule.minutes), [540, 810, 1230]);
  assert.equal(schedule.recommend(1, [slot(7, 0, 30, '空腹')]).slots.length, 2);
  assert.match(schedule.recommend(1, [slot(8, 59, 30, '起床')]).error, /重叠/);
});
test('removing a slot keeps other selections and falls back to earliest time', () => {
  const meds = [{ slots: [noon.code] }, { slots: [evening.code, noon.code] }];
  const next = schedule.removeSlot(noon.code, slots, meds);
  assert.deepEqual(
    next.medications.map((m) => m.slots),
    [[morning.code], [evening.code]]
  );
  assert.deepEqual(schedule.removeSlot(noon.code, [noon], meds.slice(0, 1)).medications[0].slots, []);
});
test('editor saves only selected draft slots with the new package and multiple categories', async (t) => {
  global.wx = { showToast() {}, navigateBack() {} };
  t.after(() => {
    delete global.wx;
  });
  const editor = page('medEdit');
  const saved = [];
  t.mock.method(api, 'getDashboard', async () => ({
    slotConfigs: [morning],
    medications: [],
    configVersion: 42
  }));
  t.mock.method(api, 'updateConfig', async (arg) => saved.push(arg));
  await editor.loadData();
  editor.setData({ name: '示例' });
  editor.choosePreset(event({ count: 3 }));
  editor.choosePreset(event({ count: 2 }));
  editor.chooseShape(event({ shape: 'sachet_bag' }));
  editor.chooseColor(event({ color: '#EF4444' }));
  editor.chooseMode(event({ mode: 'optional' }));
  editor.toggleCategory(event({ value: '糖尿病' }));
  editor.chooseCycle(event({ mode: 'custom' }));
  editor.toggleDay(event({ day: 1 }));
  assert.equal(saved.length, 0);
  await editor.onSave();
  const payload = saved[0],
    m = payload.medications[0];
  assert.equal(payload.expectedVersion, 42);
  assert.deepEqual(payload.slotConfigs.map(schedule.minutes), [510, 1230]);
  assert.equal(m.packageType, 'sachet_bag');
  assert.equal(m.isConditional, true);
  assert.equal(m.color, '#EF4444');
  assert.equal(m.category, '高血压、糖尿病');
  assert.deepEqual(m.weekdays, [2, 3, 4, 5, 6, 7]);
});
test('list searches Chinese, initials, or full spelling and keeps global counts', () => {
  const p = page('plan');
  p.applyData({
    medications: [
      { id: 'a', name: '维生素' },
      { id: 'b', name: '其他', enabled: false }
    ],
    slotConfigs: slots
  });
  for (const value of ['维生', 'WSS', 'weishengsu']) {
    p.onSearch({ detail: { value } });
    assert.deepEqual(
      p.data.results.map((m) => m.id),
      ['a']
    );
    assert.equal(p.data.filters[0].count, 2);
  }
  assert.equal(spelling({ name: '维生素' }).initials, 'wss');
  assert.deepEqual(move([1, 2, 3], 0, 2), [2, 3, 1]);
  assert.equal(new Set(pkg.types.map((t) => pkg.icon(t[0]))).size, 6);
  assert.equal(describe({ name: '示例', slots: [] }, slots).slotLabels, '08:30');
});
test('home opens calendar in history page', () => {
  const home = page('today');
  let url;
  global.wx = {
    navigateTo(req) {
      url = req.url;
    }
  };
  try {
    home.goHistory();
    assert.equal(url, '/pages/history/history');
    assert.equal(page('history').data.completedCount, 0);
  } finally {
    delete global.wx;
  }
});

test('reminder dialog rejects a touching window and emits a conflict-free custom lead', () => {
  let component;
  global.Component = (c) => {
    component = c;
  };
  require('../miniprogram/components/slot-dialog/index');
  delete global.Component;
  const events = [];
  const d = {
    ...component.methods,
    data: { ...component.data, slots: [morning] },
    setData(fields) {
      Object.assign(this.data, fields);
    },
    triggerEvent(name, payload) {
      events.push({ name, payload });
    }
  };
  d.reset(slot(9, 0));
  d.save();
  assert.match(d.data.warning, /重叠/);
  assert.equal(events.length, 0);
  d.openCustom();
  d.previewLead({ detail: { value: [28] } });
  assert.equal(d.data.customStart, '08:31');
  assert.equal(d.data.draft.earlyReminderMinutes, 30);
  d.cancelCustom();
  assert.equal(d.data.draft.earlyReminderMinutes, 30);
  d.openCustom();
  d.beginRoll();
  d.previewLead({ detail: { value: [28] } });
  d.confirmCustom();
  assert.equal(d.data.customOpen, true);
  d.endRoll();
  d.confirmCustom();
  assert.equal(d.data.start, '08:31');
  d.save();
  assert.equal(events[0].payload.earlyReminderMinutes, 29);
  assert.equal(events[0].name, 'save');
  d.reset(slot(0, 10, 15, '睡前'));
  d.openCustom();
  d.previewLead({ detail: { value: [59] } });
  assert.equal(d.data.customStart, '前一天 23:10');
  d.confirmCustom();
  assert.equal(d.data.leadText, '1 小时');
  d.time({ detail: { value: [13, 25] } });
  assert.equal(d.data.preview, '13:25 中午');
  d.rename({detail: {value: '饭后'}});
  d.time({detail: {value: [18, 2]}});
  assert.equal(d.data.preview, '18:02 饭后');
});

test('list change actions preserve IDs and use version checks without writing on cancel', async (t) => {
  const list = page('plan');
  const meds = [
    { id: 'a', name: '甲', sortOrder: 1 },
    { id: 'b', name: '乙', sortOrder: 2 }
  ];
  list.applyData({ medications: meds, configVersion: 7, slotConfigs: slots }, 'demo');
  const writes = [];
  t.mock.method(api, 'updateConfig', async (req) => {
    writes.push(req);
    return { medications: req.medications, slotConfigs: slots, configVersion: req.expectedVersion + 1 };
  });
  global.wx = {
    showModal({ success }) {
      success({ confirm: false });
    }
  };
  t.after(() => {
    delete global.wx;
  });
  list.remove(event({ id: 'a' }));
  list.onToggleMed(event({ id: 'b' }));
  assert.equal(writes.length, 0);
  await list.saveOrder(move(meds, 0, 1));
  assert.deepEqual(
    writes[0].medications.map((m) => [m.id, m.sortOrder]),
    [
      ['b', 1],
      ['a', 2]
    ]
  );
  assert.equal(writes[0].expectedVersion, 7);
  assert.equal(list.data.configVersion, 8);
});

test('a completed day defaults to its last scheduled dose', () => {
  const home = page('today');
  assert.equal(
    home.pickInitialSlotCode(
      ['am', 'noon', 'pm'].map((code) => ({
        code,
        rowsCount: 1,
        done: true
      })),
      ['am', 'noon', 'pm'].map((code) => ({ code, hour: 8, minute: 0 }))
    ),
    'pm'
  );
});

test('reminder rows use Android day phases and pick the next preferred conflict-free slot', () => {
  const editor = page('slotEdit');
  const planned = [slot(8, 30, 30, '早晨'), slot(13, 30, 30, '中午'),
    slot(20, 30, 30, '晚上'), slot(22, 0, 15, '睡前')];
  editor.apply({ slotConfigs: planned.slice().reverse() });
  assert.equal(new Set(editor.data.slots.map(s => s.icon)).size, 4);
  assert.deepEqual(editor.data.slots.map(s => s.timeText), ['08:30','13:30','20:30','22:00']);
  editor.edit(event({code:planned[0].code}));
  assert.deepEqual(editor.data.draft, planned[0]);
  editor.close();
  assert.equal(schedule.suggestSlot([]).hour, 9);
  assert.equal(schedule.minutes(schedule.suggestSlot([planned[0]])), 810);
  editor.add();
  assert.equal(editor.data.draft.hour, 7);
  assert.equal(schedule.conflict(editor.data.draft, planned), undefined);
});

test('the settings calendar shortcut and alphabetical sort action are gone, manual order and unbind remain', () => {
  const plan = page('plan'), settings = page('settings');
  assert.equal(plan.sortByName, undefined);
  assert.equal(typeof plan.saveOrder, 'function');
  assert.equal(settings.goHistory, undefined);
  assert.equal(typeof settings.unbindFamily, 'function');
});

test('medication editor keeps one sorted row per time and counts custom times in the frequency selection', async t => {
  const editor = page('medEdit');
  const late = slot(22, 15, 15, '睡前加服');
  const planned = [late, ...slots];
  t.mock.method(api, 'getDashboard', async () => ({
    slotConfigs: planned, configVersion: 8,
    medications: [{id: 'demo', name: '示例', slots: [late.code]}]
  }));
  editor.setData({ medId: 'demo', isEdit: true });
  await editor.loadData();
  assert.equal(editor.data.preset, 1);
  assert.deepEqual(editor.data.slotChoices.map(s => s.timeText), ['08:30','13:00','20:30','22:15']);
  assert.ok(editor.data.slotChoices.every(s => s.icon.startsWith('data:image/svg+xml')));
  assert.equal(editor.data.slotChoices[3].label, '睡前加服');
  for (const s of [morning, noon, evening]) editor.toggleSlot(event({code: s.code}));
  assert.equal(editor.data.preset, 0);
  assert.equal(editor.data.slotChoices.filter(s => s.checked).length, 4);
  editor.addSlot();
  assert.equal(schedule.conflict(editor.data.dialog, planned), undefined);
  editor.closeDialog();
  editor.choosePreset(event({count: 2}));
  assert.equal(editor.data.preset, 2);
  assert.deepEqual(editor.data.selectedSlots, [morning.code, evening.code]);
});
