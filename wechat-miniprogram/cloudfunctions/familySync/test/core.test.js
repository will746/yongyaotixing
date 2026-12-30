'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const { dispatchAction, handleInvocation } = require('../core');

function createMemoryStore() {
  const tables = new Map();
  return {
    async getDocOrNull(collection, id) {
      const col = tables.get(collection);
      if (!col || !col.has(id)) return null;
      return JSON.parse(JSON.stringify(col.get(id)));
    },
    async putDoc(collection, id, data) {
      if (!tables.has(collection)) tables.set(collection, new Map());
      tables.get(collection).set(id, JSON.parse(JSON.stringify(data)));
    },
    async findSpacesByOpenId(openid) {
      const col = tables.get('family_spaces');
      if (!col) return [];
      const list = [];
      for (const [id, doc] of col.entries()) {
        if (Array.isArray(doc.memberOpenIds) && doc.memberOpenIds.includes(openid)) {
          list.push({ ...JSON.parse(JSON.stringify(doc)), familyCode: id });
        }
      }
      return list;
    },
    async findSpaceByOpenId(openid) {
      const col = tables.get('family_spaces');
      if (!col) return null;
      for (const [id, doc] of col.entries()) {
        if (Array.isArray(doc.memberOpenIds) && doc.memberOpenIds.includes(openid)) {
          return { ...JSON.parse(JSON.stringify(doc)), familyCode: id };
        }
      }
      return null;
    },
    async findSpaceByPairCode(pairCode) {
      const col = tables.get('family_spaces');
      if (!col) return null;
      for (const [id, doc] of col.entries()) {
        if (doc.pairCode === pairCode) {
          return { ...JSON.parse(JSON.stringify(doc)), familyCode: id };
        }
      }
      return null;
    },
  };
}

test('a space identifier cannot bind, read or change a family without a valid pair code', async () => {
  const store = createMemoryStore();
  const familyCode = 'TEST0001';
  const member = { store, openId: 'unbound' };
  const issued = await dispatchAction({ action: 'createPairCode', familyCode }, { store, viaGateway: true });
  for (const action of ['createFamily', 'joinFamily']) {
    const result = await dispatchAction({ action, familyCode }, member);
    assert.equal(result.error, 'UNKNOWN_ACTION');
  }
  for (const action of ['getDashboard', 'updateConfig', 'unbindMember']) {
    const result = await dispatchAction({ action, familyCode }, member);
    assert.equal(result.error, 'NOT_BOUND');
  }
  const forbidden = await dispatchAction({ action: 'createPairCode', familyCode }, member);
  assert.equal(forbidden.error, 'APP_ONLY');
  const anonymous = await dispatchAction({ action: 'redeemPairCode', pairCode: issued.pairCode }, { store });
  assert.equal(anonymous.error, 'WECHAT_REQUIRED');
  const invalid = await dispatchAction({ action: 'redeemPairCode', pairCode: 'AB123456' }, member);
  assert.equal(invalid.error, 'PAIR_CODE_INVALID');
  assert.equal((await dispatchAction({ action: 'autoResolveFamily' }, member)).bound, false);
});

test('a replacement invalidates the old code, and the new one expires exactly at five minutes', async () => {
  const store = createMemoryStore();
  const issue = { action: 'createPairCode', familyCode: 'TEST0001' };
  const first = await dispatchAction(issue, { store, viaGateway: true, nowProvider: () => 1000, randomFn: () => 0.1 });
  const next = await dispatchAction(issue, { store, viaGateway: true, nowProvider: () => 2000, randomFn: () => 0.2 });
  assert.equal(next.expiresAt, 302000);
  const redeem = (pairCode, at) => dispatchAction({ action: 'redeemPairCode', pairCode },
    { store, openId: 'wx_user', nowProvider: () => at });
  assert.equal((await redeem(first.pairCode, 3000)).error, 'PAIR_CODE_INVALID');
  assert.equal((await redeem(next.pairCode, next.expiresAt - 1)).ok, true);
  assert.equal((await redeem(next.pairCode, next.expiresAt)).error, 'PAIR_CODE_EXPIRED');
});

test('appSync uploads initial config, family updates, and app receives APPLY_REMOTE', async () => {
  const store = createMemoryStore();
  let now = 1700000000000;
  const code = 'TEST0002';
  const member = { store, openId: 'wx_family', nowProvider: () => now };

  // 1) App 首次上传本地药单与今日打卡
  now += 5000;
  const firstSync = await dispatchAction(
    {
      action: 'appSync',
      familyCode: code,
      localConfigVersion: 0,
      localConfigDirty: false,
      slotConfigs: [{ code: 'morning', label: '早晨', hour: 9, minute: 0 }],
      medications: [{ id: 'm1', name: '氨氯地平片', category: '高血压', dosageValue: 1, dosageUnit: '片', slots: ['morning'] }],
      reminderLogs: [{ id: 'dose_2026-12-24_morning', dateIso: '2026-12-24', timeStr: '09:05', slotCode: 'morning', slotLabel: '早晨服药', totalCount: 1, summary: '早晨 · 氨氯地平片', timestamp: now }],
      todayIso: '2026-12-24',
      todayDoses: { morning: { taken: ['m1'], skipped: [], updatedAt: now } },
      deviceName: 'Xiaomi 14',
    },
    { store, viaGateway: true, nowProvider: () => now }
  );
  assert.equal(firstSync.ok, true);
  assert.equal(firstSync.configAction, 'ACCEPTED_LOCAL');
  assert.equal(firstSync.configVersion, 1);

  const issued = await dispatchAction({ action: 'createPairCode', familyCode: code }, { store, viaGateway: true, nowProvider: () => now });
  const bound = await dispatchAction({ action: 'redeemPairCode', pairCode: issued.pairCode }, member);
  assert.equal(bound.ok, true);

  // 2) 小程序读取看板
  const dash = await dispatchAction(
    { action: 'getDashboard', familyCode: code, dateIso: '2026-12-24' },
    member
  );
  assert.equal(dash.ok, true);
  assert.equal(dash.medications.length, 1);
  assert.deepEqual(dash.doses.morning.taken, ['m1']);
  assert.equal(dash.reminderLogs.length, 1);
  assert.equal(dash.lastAppDeviceName, 'Xiaomi 14');

  // 3) 家属在小程序新增药品并下发
  now += 5000;
  const updated = await dispatchAction(
    {
      action: 'updateConfig',
      expectedVersion: 1,
      familyCode: code,
      medications: [
        { id: 'm1', name: '氨氯地平片', category: '高血压', dosageValue: 1, dosageUnit: '片', slots: ['morning'] },
        { id: 'm2', name: '阿司匹林', category: '心脑血管', dosageValue: 1, dosageUnit: '片', slots: ['morning'] },
      ],
    },
    member
  );
  assert.equal(updated.ok, true);
  assert.equal(updated.configVersion, 2);

  // 4) App 下次同步收到 APPLY_REMOTE
  now += 5000;
  const pullSync = await dispatchAction(
    {
      action: 'appSync',
      familyCode: code,
      localConfigVersion: 1,
      localConfigDirty: false,
      slotConfigs: [],
      medications: [],
      reminderLogs: [{ id: 'dose_2026-12-24_morning', dateIso: '2026-12-24', timeStr: '09:05', slotCode: 'morning', slotLabel: '早晨服药', totalCount: 1, summary: '早晨 · 氨氯地平片', timestamp: now - 10000 }],
      todayIso: '2026-12-24',
      todayDoses: {},
    },
    { store, viaGateway: true, nowProvider: () => now }
  );
  assert.equal(pullSync.ok, true);
  assert.equal(pullSync.configAction, 'APPLY_REMOTE');
  assert.equal(pullSync.configVersion, 2);
  assert.equal(pullSync.medications.length, 2);

  // 5) 重复同步保持 UP_TO_DATE 且日志去重
  const steady = await dispatchAction(
    {
      action: 'appSync',
      familyCode: code,
      localConfigVersion: 2,
      localConfigDirty: false,
      todayIso: '2026-12-24',
      reminderLogs: [{ id: 'dose_2026-12-24_morning', dateIso: '2026-12-24', timeStr: '09:06', slotCode: 'morning', slotLabel: '早晨服药', totalCount: 2, summary: '早晨 · 氨氯地平片 → 阿司匹林', timestamp: now }],
    },
    { store, viaGateway: true, nowProvider: () => now + 1000 }
  );
  assert.equal(steady.configAction, 'UP_TO_DATE');
  const dashAfter = await dispatchAction(
    { action: 'getDashboard', familyCode: code, dateIso: '2026-12-24' },
    member
  );
  assert.equal(dashAfter.reminderLogs.length, 1);
  assert.equal(dashAfter.reminderLogs[0].totalCount, 2);
});

test('HTTP gateway handles OPTIONS, secret validation, and base64 body', async () => {
  const store = createMemoryStore();
  const optsRes = await handleInvocation({ httpMethod: 'OPTIONS' }, { store, syncSecret: 'topsecret' });
  assert.equal(optsRes.statusCode, 204);

  const denied = await handleInvocation(
    {
      httpMethod: 'POST',
      headers: { 'x-sync-secret': 'wrong' },
      body: JSON.stringify({ action: 'createPairCode', familyName: 'x' }),
    },
    { store, syncSecret: 'topsecret' }
  );
  assert.equal(denied.statusCode, 403);

  const rawBody = Buffer.from(JSON.stringify({ action: 'createPairCode', familyName: 'HTTP家' }), 'utf8').toString('base64');
  const okRes = await handleInvocation(
    {
      httpMethod: 'POST',
      isBase64Encoded: true,
      headers: { 'X-Sync-Secret': 'topsecret' },
      body: rawBody,
    },
    { store, syncSecret: 'topsecret' }
  );
  assert.equal(okRes.statusCode, 200);
  const parsed = JSON.parse(okRes.body);
  assert.equal(parsed.ok, true);
  assert.equal(parsed.familyName, 'HTTP家');
});

test('5-min pair code creation, redemption, OpenID auto-resolve, expiry, and unbind', async () => {
  const store = createMemoryStore();
  let now = 1700000000000;

  // 1) App 首次一键生成绑定码并上传初始药单
  const issued = await dispatchAction(
    {
      action: 'createPairCode',
      familyName: '爸妈的药箱',
      slotConfigs: [{ code: 'morning', label: '早晨', hour: 9, minute: 0 }],
      medications: [{ id: 'm1', name: '氨氯地平片', category: '高血压', dosageValue: 1, dosageUnit: '片', slots: ['morning'] }],
      todayIso: '2026-12-24',
      todayDoses: { morning: { taken: ['m1'], skipped: [], updatedAt: now } },
      deviceName: 'Xiaomi 14',
    },
    { store, viaGateway: true, nowProvider: () => now, randomFn: () => 0.42 }
  );
  assert.equal(issued.ok, true);
  assert.match(issued.pairCode, /^\d{6}$/);
  assert.equal(issued.familyCode.length, 8);
  assert.equal(issued.configVersion, 1);
  assert.equal(issued.ttlSeconds, 300);

  // 2) 未绑定微信 autoResolveFamily 返回 bound: false
  const beforeBind = await dispatchAction(
    { action: 'autoResolveFamily' },
    { store, nowProvider: () => now + 1000, openId: 'wx_openid_son' }
  );
  assert.equal(beforeBind.bound, false);

  // 3) 有效期内（1 分钟后）兑换绑定码，写入 OpenID
  const redeemed = await dispatchAction(
    { action: 'redeemPairCode', pairCode: issued.pairCode },
    { store, nowProvider: () => now + 60_000, openId: 'wx_openid_son' }
  );
  assert.equal(redeemed.ok, true);
  assert.equal(redeemed.familyCode, issued.familyCode);

  // 4) 下次打开免输入自动识别
  const autoBound = await dispatchAction(
    { action: 'autoResolveFamily' },
    { store, nowProvider: () => now + 120_000, openId: 'wx_openid_son' }
  );
  assert.equal(autoBound.bound, true);
  assert.equal(autoBound.familyCode, issued.familyCode);

  // 5) 超过 5 分钟后绑定码失效
  const expired = await dispatchAction(
    { action: 'redeemPairCode', pairCode: issued.pairCode },
    { store, nowProvider: () => now + 5 * 60 * 1000 + 1, openId: 'wx_openid_daughter' }
  );
  assert.equal(expired.ok, false);
  assert.equal(expired.error, 'PAIR_CODE_EXPIRED');

  // 6) 解绑后不再自动恢复
  const unbound = await dispatchAction(
    { action: 'unbindMember', familyCode: issued.familyCode },
    { store, nowProvider: () => now + 6 * 60 * 1000, openId: 'wx_openid_son' }
  );
  assert.equal(unbound.ok, true);
  const afterUnbind = await dispatchAction(
    { action: 'autoResolveFamily' },
    { store, nowProvider: () => now + 6 * 60 * 1000 + 100, openId: 'wx_openid_son' }
  );
  assert.equal(afterUnbind.bound, false);
});

test('appSync auto-creates default family space, detects MD5 config change, and renames familyName', async () => {
  const store = createMemoryStore();
  let now = 1700001000000;

  // 1) App 首次同步自动建档
  const autoCreated = await dispatchAction(
    {
      action: 'appSync',
      familyCode: 'HOME8899',
      familyName: '家庭用药',
      localConfigVersion: 0,
      localConfigDirty: false,
      configMd5: 'client_md5_v1',
      slotConfigs: [{ code: 'morning', label: '早晨', hour: 9, minute: 0 }],
      medications: [{ id: 'm1', name: '二甲双胍', category: '糖尿病', dosageValue: 1, dosageUnit: '片', slots: ['morning'], enabled: true }],
      todayIso: '2026-12-25',
      todayDoses: {},
    },
    { store, viaGateway: true, nowProvider: () => now }
  );
  assert.equal(autoCreated.ok, true);
  assert.equal(autoCreated.configAction, 'ACCEPTED_LOCAL');
  assert.equal(autoCreated.configVersion, 1);
  assert.equal(autoCreated.familyName, '家庭用药');
  assert.equal(typeof autoCreated.configMd5, 'string');
  assert.equal(autoCreated.configMd5.length, 32);

  // 2) 配置未变且仅打卡同步时保持 UP_TO_DATE
  now += 2000;
  const doseOnly = await dispatchAction(
    {
      action: 'appSync',
      familyCode: 'HOME8899',
      familyName: '家庭用药',
      localConfigVersion: 1,
      localConfigDirty: false,
      configMd5: 'client_md5_v1',
      slotConfigs: [{ code: 'morning', label: '早晨', hour: 9, minute: 0 }],
      medications: [{ id: 'm1', name: '二甲双胍', category: '糖尿病', dosageValue: 1, dosageUnit: '片', slots: ['morning'], enabled: true }],
      todayIso: '2026-12-25',
      todayDoses: { morning: { taken: ['m1'], skipped: [], updatedAt: now } },
    },
    { store, viaGateway: true, nowProvider: () => now }
  );
  assert.equal(doseOnly.configAction, 'UP_TO_DATE');
  assert.equal(doseOnly.configVersion, 1);

  // 3) 药品停用导致 MD5 变化 + 自定义重命名家庭名称，无需显式 dirty 也自动 ACCEPTED_LOCAL
  now += 2000;
  const pausedAndRenamed = await dispatchAction(
    {
      action: 'appSync',
      familyCode: 'HOME8899',
      familyName: '爸妈专属药箱',
      familyNameUpdated: true,
      localConfigVersion: 1,
      localConfigDirty: false,
      configMd5: 'client_md5_v2',
      slotConfigs: [{ code: 'morning', label: '早晨', hour: 9, minute: 0 }],
      medications: [{ id: 'm1', name: '二甲双胍', category: '糖尿病', dosageValue: 1, dosageUnit: '片', slots: ['morning'], enabled: false, pauseReason: '已停用' }],
      todayIso: '2026-12-25',
      todayDoses: { morning: { taken: ['m1'], skipped: [], updatedAt: now } },
    },
    { store, viaGateway: true, nowProvider: () => now }
  );
  assert.equal(pausedAndRenamed.configAction, 'ACCEPTED_LOCAL');
  assert.equal(pausedAndRenamed.configVersion, 2);
  assert.equal(pausedAndRenamed.familyName, '爸妈专属药箱');
  assert.notEqual(pausedAndRenamed.configMd5, autoCreated.configMd5);

  // 4) 在已有空间生成 5 分钟绑定码，不另建药单
  const pairRes = await dispatchAction(
    {
      action: 'createPairCode',
      familyCode: 'HOME8899',
      familyName: '爸妈专属药箱',
    },
    { store, viaGateway: true, nowProvider: () => now + 1000, randomFn: () => 0.33 }
  );
  assert.equal(pairRes.ok, true);
  assert.equal(pairRes.familyCode, 'HOME8899');
  assert.equal(pairRes.familyName, '爸妈专属药箱');
});

test('Android HTTP pairing and sync ignore incidental OpenID, WeChat still redeems the code', async () => {
  const store = createMemoryStore();
  const post = async payload => {
    const res = await handleInvocation(
      { httpMethod: 'POST', headers: { 'Content-Type': 'application/json; charset=utf-8' },
        body: JSON.stringify(payload) },
      { store, openId: 'incidental', nowProvider: () => 1000 }
    );
    const body = JSON.parse(res.body);
    assert.equal(res.statusCode, 200, body.error);
    return body;
  };
  const issued = await post({ action: 'createPairCode', deviceName: 'Android', todayDoses: {} });
  assert.match(issued.pairCode, /^\d{6}$/);
  assert.equal(issued.expiresAt - issued.serverTime, 300000);
  const wechat = { store, source: 'wx_client', openId: 'relative', nowProvider: () => 2000 };
  const member = await handleInvocation({ action: 'redeemPairCode', pairCode: issued.pairCode }, wechat);
  assert.equal(member.familyCode, issued.familyCode);
  const sync = await post({ action: 'appSync', familyCode: issued.familyCode, todayIso: '2026-12-25',
    todayDoses: { morning: { taken: ['m1'], skipped: [], updatedAt: 1000 } } });
  assert.equal(sync.ok, true);
  const dashboard = await handleInvocation(
    { action: 'getDashboard', familyCode: issued.familyCode, dateIso: '2026-12-25' }, wechat);
  assert.deepEqual(dashboard.doses.morning.taken, ['m1']);
  assert.equal((await handleInvocation({ action: 'autoResolveFamily' }, { store, openId: 'incidental' })).bound, false);
});

test('only gateway calls may issue and sync, regardless of client-supplied fields', async () => {
  const store = createMemoryStore();
  for (const action of ['appSync', 'createPairCode']) {
    const payload = { action, familyCode: 'TEST1234', deviceName: 'Android', source: 'http' };
    for (const openId of ['', 'wx_member']) {
      const result = await handleInvocation(payload, { store, openId });
      assert.equal(result.error, 'APP_ONLY');
    }
    const disguised = await handleInvocation(
      { httpMethod: 'POST', body: JSON.stringify(payload) },
      { store, source: 'wx_client,scf', openId: 'wx_member' });
    assert.equal(disguised.ok, false);
  }
  assert.equal(await store.getDocOrNull('family_spaces', 'TEST1234'), null);
});

test('gateway cannot use an incidental WeChat identity for member operations', async () => {
  const store = createMemoryStore();
  for (const action of ['redeemPairCode', 'autoResolveFamily', 'getDashboard', 'updateConfig', 'unbindMember']) {
    const response = await handleInvocation(
      { httpMethod: 'POST', body: JSON.stringify({ action, familyCode: 'TEST1234', pairCode: '123456' }) },
      { store, openId: 'wx_member' });
    assert.equal(JSON.parse(response.body).error, 'WECHAT_REQUIRED');
  }
});

test('a WeChat account can bind multiple families, switch cleanly, and unbind independently', async () => {
  const store = createMemoryStore();
  let tick = 1000;
  const issue = (familyCode, familyName, random) => dispatchAction({
    action: 'createPairCode', familyCode, familyName, slotConfigs: [{ code: 'am', hour: 8 }],
    medications: [{ id: 'sameId', name: familyCode, slots: ['am'] }]
  }, { store, viaGateway: true, nowProvider: () => (tick += 1000), randomFn: () => random });
  const a = await issue('HOME1111', '爸爸', 0.1);
  const b = await issue('HOME2222', '妈妈', 0.2);
  const c = await issue('HOME3333', '外婆', 0.3);
  const wx = (openId, action, data) => dispatchAction({ action, ...data }, { store, openId, nowProvider: () => (tick += 100) });

  assert.equal((await wx('son', 'redeemPairCode', a)).familyCode, a.familyCode);
  assert.equal((await wx('son', 'redeemPairCode', b)).familyCode, b.familyCode);
  // 重复绑定同一家庭幂等成功
  assert.equal((await wx('son', 'redeemPairCode', a)).ok, true);
  // 未绑定的第三个家庭仍拒绝访问
  assert.equal((await wx('son', 'getDashboard', c)).error, 'NOT_BOUND');
  assert.equal((await wx('son', 'updateConfig', { ...c, expectedVersion: 1, medications: [] })).error, 'NOT_BOUND');

  const resolved = await wx('son', 'autoResolveFamily', { preferredFamilyCode: b.familyCode });
  assert.equal(resolved.bound, true);
  assert.equal(resolved.familyCode, b.familyCode);
  assert.deepEqual(resolved.families.map(f => f.familyCode), ['HOME1111', 'HOME2222']);
  assert.deepEqual(resolved.families.map(f => f.familyName), ['爸爸', '妈妈']);

  assert.equal((await wx('daughter', 'redeemPairCode', a)).ok, true);
  assert.equal((await wx('son', 'getDashboard', a)).medications[0].name, a.familyCode);
  assert.equal((await wx('son', 'getDashboard', b)).medications[0].name, b.familyCode);

  const unbound = await wx('son', 'unbindMember', a);
  assert.equal(unbound.ok, true);
  assert.deepEqual(unbound.remainingFamilies.map(f => f.familyCode), ['HOME2222']);
  assert.equal((await wx('son', 'getDashboard', a)).error, 'NOT_BOUND');
  assert.equal((await wx('son', 'getDashboard', b)).medications[0].name, b.familyCode);
  assert.equal((await wx('daughter', 'getDashboard', a)).medications[0].name, a.familyCode);
  assert.equal((await wx('son', 'getDashboard', { ...b, dateIso: '2026-02-30' })).error, 'INVALID_DATE');
});

test('regular medication marked skipped (not needed) syncs to dayReview and completes slot with taken sibling', async () => {
  const store = createMemoryStore();
  const familyCode = 'SKIP0001';
  const todayIso = '2026-12-28';
  const slotConfigs = [{ code: 'am', label: '早晨', hour: 8, minute: 30 }];
  const medications = [
    { id: 'r1', name: '氨氯地平片', dosageValue: 1, dosageUnit: '片', slots: ['am'], isConditional: false },
    { id: 'r2', name: '二甲双胍', dosageValue: 1, dosageUnit: '片', slots: ['am'], isConditional: false }
  ];
  const issued = await dispatchAction({
    action: 'createPairCode', familyCode, slotConfigs, medications, todayIso,
    todayDoses: { am: { taken: ['r1'], skipped: ['r2'], updatedAt: 1000 } },
    reminderLogs: [{ id: 'dose_' + todayIso + '_am', dateIso: todayIso, slotCode: 'am', totalCount: 1, timestamp: 1000 }]
  }, { store, viaGateway: true });
  await dispatchAction({ action: 'redeemPairCode', pairCode: issued.pairCode }, { store, openId: 'wx_u' });

  const dash = await dispatchAction({ action: 'getDashboard', familyCode, dateIso: todayIso }, { store, openId: 'wx_u' });
  const rows = dash.dayReview[0].rows;
  assert.equal(rows.find(r => r.id === 'r1').status, 'taken');
  assert.equal(rows.find(r => r.id === 'r2').status, 'skipped');
  assert.equal(dash.reminderLogs[0].dayComplete, true);
});

test('a changed binding code cannot be redeemed from a stale query result', async () => {
  const store = createMemoryStore();
  const args = { action: 'createPairCode', familyCode: 'HOME1234' };
  const a = await dispatchAction(args, { store, viaGateway: true, randomFn: () => 0.1 });
  const stale = await store.findSpaceByPairCode(a.pairCode);
  await dispatchAction(args, { store, viaGateway: true, randomFn: () => 0.2 });
  store.findSpaceByPairCode = async () => stale;
  const result = await dispatchAction({ action:'redeemPairCode', pairCode: a.pairCode }, {store, openId:'other'});
  assert.equal(result.error, 'PAIR_CODE_INVALID');
  assert.equal(await store.findSpaceByOpenId('other'), null);
});

async function resetFixture(bind = true) {
  const store = createMemoryStore();
  const familyCode = 'TEST1234', dateIso = '2026-12-25', recordKey = 'a'.repeat(32);
  let now = Date.parse(dateIso);
  const deps = { store, nowProvider: () => now };
  const app = (payload = {}) => dispatchAction({ action:'appSync', familyCode, recordKey, ...payload },
    { ...deps, viaGateway:true });
  const member = (action, payload = {}, openId = 'member') =>
    dispatchAction({ action, familyCode, dateIso, ...payload }, { ...deps, openId });
  const day = {
    todayIso:dateIso, todayDoses:{ morning:{ taken:['a'] } },
    slotConfigs:[{ code:'morning', hour:8, minute:30 }],
    medications:[{ id:'a', name:'模拟药品', dosageValue:1, dosageUnit:'片', slots:['morning'] }],
    reminderLogs:[{ id:'dose_' + dateIso + '_morning', dateIso, slotCode:'morning', totalCount:1, timestamp:now }]
  };
  assert.equal((await app({ ...day, localConfigDirty:true })).recordControl.bound, false);
  if (bind) {
    const { pairCode } = await app({ action:'createPairCode' });
    assert.equal((await member('redeemPairCode', { pairCode })).ok, true);
  }
  const reset = (recordVersion = '') => member('resetFamilyRecords', { recordVersion });
  return { app, member, reset, day, advance: () => { now += 3 * 86400000; } };
}

test('only a bound member can reset a family and the device can read its binding without uploading', async () => {
  const { app, member, reset } = await resetFixture();
  const status = () => app({ action:'getBindingStatus' });
  assert.deepEqual((await status()).recordControl, { bound:true });
  assert.equal((await app({ action:'getBindingStatus', recordKey:'b'.repeat(32) })).error, 'DEVICE_REQUIRED');
  assert.equal((await app({ action:'resetFamilyRecords', recordVersion:'' })).error, 'WECHAT_REQUIRED');
  assert.equal((await member('resetFamilyRecords', {recordVersion:''}, 'other')).error, 'NOT_BOUND');
  assert.equal((await app({ action:'resetAppRecords', recordVersion:'' })).error, 'RESET_REQUIRED');
  assert.equal((await member('resetAppRecords')).error, 'APP_ONLY');
  assert.equal((await member('getDashboard')).reminderLogs.length, 1);
  assert.equal((await member('unbindMember')).ok, true);
  assert.deepEqual((await status()).recordControl, { bound:false });
  assert.equal((await reset()).error, 'NOT_BOUND');
});

test('reset is immediate, survives offline days and never restores stale doses', async () => {
  const { app, member, reset, day, advance } = await resetFixture();
  const before = await member('getDashboard');
  assert.ok(before.dayReview);
  assert.equal(before.recordVersion, '');
  const { recordVersion } = await reset(before.recordVersion);
  assert.match(recordVersion, /^[0-9a-f]{32}$/);
  const after = await member('getDashboard');
  assert.equal(after.recordVersion, recordVersion);
  assert.deepEqual(after.medications, before.medications);
  assert.deepEqual(after.slotConfigs, before.slotConfigs);
  assert.deepEqual(after.reminderLogs, []);
  assert.equal(after.dayReview, null);
  assert.equal(after.recordReset, undefined);
  assert.deepEqual(after.doses, {});
  advance();
  for (const payload of [day, { previousDays:[day] }]) {
    const result = await app(payload);
    assert.equal(result.error, 'RECORDS_CHANGED');
    assert.equal(result.recordVersion, recordVersion);
    assert.equal(result.recordControl.bound, true);
  }
  assert.equal((await app({recordKey:'b'.repeat(32)})).recordVersion, undefined);
  assert.equal((await app({ ...day, action:'createPairCode' })).error, 'RECORDS_CHANGED');
  assert.equal((await app({ ...day, recordVersion })).ok, true);
  assert.equal((await reset(before.recordVersion)).error, 'RECORDS_CHANGED');
  assert.equal((await member('getDashboard')).reminderLogs.length, 1);
});

test('only the original unbound device can reset once per version and recover lost replies', async () => {
  const { app } = await resetFixture(false);
  const reset = more => app({ action:'resetAppRecords', recordVersion:'', ...more });
  assert.equal((await reset({recordKey:null})).error, 'DEVICE_REQUIRED');
  const { recordVersion } = await reset();
  assert.match(recordVersion, /^[0-9a-f]{32}$/);
  assert.equal((await reset()).error, 'RECORDS_CHANGED');
  assert.equal((await app()).recordVersion, recordVersion);
  assert.equal((await app({recordVersion})).recordControl.bound, false);
  const next = await reset({recordVersion});
  assert.ok(next.ok);
  assert.notEqual(next.recordVersion, recordVersion);
});
