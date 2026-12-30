'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const { SPACES_COLLECTION, DAILY_COLLECTION } = require('../core');

// 运行真实入口，只替换 SDK，模拟数据库读取失败、事务回滚与并发重试。
function fixture() {
  const familyCode = 'TEST1234';
  const root = SPACES_COLLECTION + familyCode;
  const state = {
    data: new Map([[root, { memberOpenIds: ['owner'], configVersion: 1, slotConfigs: [], medications: [] }]]),
    context: { OPENID: 'owner', SOURCE: 'wx_client' },
    retries: 0
  };
  const db = {
    collection() {
      return {
        where(filter) {
          return {
            limit(count) {
              if (filter && filter.pairCode !== undefined) {
                assert.equal(count, 2);
              } else if (filter && filter.memberOpenIds !== undefined) {
                assert.ok(count >= 2 && count <= 20);
              } else {
                assert.equal(count, 2);
              }
              return { async get() {
                if (state.readFailure) throw Error('sensitive details');
                return { data: state.matches || [] };
              } };
            }
          };
        }
      };
    },
    async runTransaction(run) {
      const before = state.data;
      const writes = new Map(before);
      const result = await run({
        collection: collection => ({ doc: id => ({
          async get() { return { data: structuredClone(before.get(collection + id) || null) }; },
          async set({ data }) {
            if (state.failWrite === collection) throw Error('sensitive details');
            writes.set(collection + id, structuredClone(data));
          }
        }) })
      });
      if (state.data !== before) {
        state.retries++;
        return this.runTransaction(run);
      }
      state.data = writes;
      return result;
    }
  };
  const cloud = {
    init() {},
    getWXContext: () => state.context,
    database(options) { assert.equal(options.throwOnNotFound, false); return db; }
  };
  const exports = {};
  vm.runInNewContext(fs.readFileSync(require.resolve('../index'), 'utf8'), {
    exports, process: { env: {} }, console: { error() {} },
    require: name => name === 'wx-server-sdk' ? cloud : require('../core')
  });
  return { state, root, familyCode, call: exports.main };
}

test('database failure is not a successful unbound lookup, multiple bound families return all, and ambiguous pair codes fail', async () => {
  const { state, call } = fixture();
  state.readFailure = true;
  const failure = await call({ action: 'autoResolveFamily' });
  assert.equal(failure.error, 'INTERNAL_ERROR');
  assert.equal(failure.bound, undefined);
  assert.doesNotMatch(failure.message, /sensitive/);
  state.readFailure = false;
  state.matches = [{ _id: 'HOME1111', familyName: '爸爸' }, { _id: 'HOME2222', familyName: '妈妈' }];
  const resolved = await call({ action: 'autoResolveFamily' });
  assert.equal(resolved.ok, true);
  assert.equal(resolved.bound, true);
  assert.deepEqual(resolved.families.map(f => f.familyCode), ['HOME1111', 'HOME2222']);
  assert.equal((await call({ action: 'redeemPairCode', pairCode: '123456' })).error, 'PAIR_CODE_INVALID');
});

test('a failed space write also rolls back the daily snapshot', async () => {
  const { state, root, familyCode, call } = fixture();
  state.context = { SOURCE:'http' };
  state.failWrite = SPACES_COLLECTION;
  const result = await call({ httpMethod:'POST', body:JSON.stringify({
    action:'appSync',familyCode,localConfigVersion:1,todayIso:'2026-12-24',todayDoses:{}
  }) });
  assert.equal(result.statusCode,500);
  assert.equal(state.data.has(DAILY_COLLECTION + familyCode + '_2026-12-24'),false);
  assert.equal(state.data.get(root).lastAppSyncAt,undefined);
});

test('concurrent plan edits recheck the version inside the transaction', async () => {
  const { state, root, familyCode, call } = fixture();
  const save = hour => call({ action:'updateConfig',familyCode,expectedVersion:1,slotConfigs:[{code:'am',hour}] });
  const results = await Promise.all([save(8),save(9)]);
  assert.equal(state.retries,1);
  assert.equal(results.filter(r => r.ok).length,1);
  assert.equal(results.find(r => !r.ok).error,'CONFIG_CHANGED');
  assert.equal(state.data.get(root).configVersion,2);
});

test('failed reset leaves the family and records intact', async () => {
  const { state, root, familyCode, call } = fixture();
  const recordKey = 'a'.repeat(32);
  const post = data => call({ httpMethod:'POST', body:JSON.stringify({ familyCode, recordKey, ...data }) });
  const member = state.context;
  state.context = { SOURCE:'http' };
  await post({ action:'appSync', reminderLogs:[{ id:'mock' }] });
  state.context = member;
  state.failWrite = SPACES_COLLECTION;
  const result = await call({ action:'resetFamilyRecords', recordVersion:'', familyCode });
  assert.equal(result.error, 'INTERNAL_ERROR');
  assert.equal(state.data.get(root).recordVersion, undefined);
  assert.equal(state.data.get(root).reminderLogs.length, 1);
  assert.equal(state.data.size, 1);
});

test('concurrent reset confirmations can only clear the displayed version once', async () => {
  const { state, root, familyCode, call } = fixture();
  const family = state.data.get(root);
  family.recordDevice = 'registered';
  family.reminderLogs = [{ id: 'initial' }];
  const request = { action: 'resetFamilyRecords', recordVersion: '', familyCode };
  const results = await Promise.all([call(request), call(request)]);
  assert.equal(results.filter(r => r.ok).length, 1);
  assert.equal(results.find(r => !r.ok).error, 'RECORDS_CHANGED');
  const updated = state.data.get(root);
  assert.equal(updated.recordVersion, results.find(r => r.ok).recordVersion);
  updated.reminderLogs = [{ id: 'after' }];
  assert.equal((await call(request)).error, 'RECORDS_CHANGED');
  assert.equal(state.data.get(root).reminderLogs[0].id, 'after');
});
