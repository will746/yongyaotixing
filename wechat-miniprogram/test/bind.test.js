'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const api = require('../miniprogram/utils/api');

let definition;
global.Page = (page) => { definition = page; };
require('../miniprogram/pages/bind/bind');
delete global.Page;

function setup(t) {
  const calls = [];
  const visits = [];
  const families = [];
  const page = { ...definition, data: { ...definition.data }, setData(patch) { Object.assign(this.data, patch); } };
  const input = (value) => page.onPairInput({ detail: { value } });
  let clipboard;
  global.wx = {
    getClipboardData(options) { clipboard = options; },
    switchTab(options) { visits.push(options.url); options.success(); },
    showTabBar() {},
    showToast() {}
  };
  global.getApp = () => ({ setFamily: (...args) => families.push(args) });
  t.after(() => { delete global.wx; delete global.getApp; });
  t.mock.method(api, 'redeemPairCode', async (code) => {
    calls.push(code);
    return { familyCode: 'internal', familyName: '家庭用药' };
  });
  return { page, input, calls, visits, families, paste: data => clipboard.success({ data }) };
}

test('pasting shared text submits once and opens Today without confirmation', async (t) => {
  const { page, calls, visits, families, paste } = setup(t);
  page.onPrimaryTap();
  page.onPrimaryTap();
  paste('用药提醒绑定码：123456（08:35:00 前有效），请在微信小程序中输入。');
  page.onRedeemPairCode();
  page.onPasteClipboard();
  await Promise.resolve();
  assert.deepEqual(calls, ['123456']);
  assert.deepEqual(families, [['internal', '家庭用药']]);
  assert.deepEqual(visits, ['/pages/today/today']);
});

test('pasting in the input preserves leading zeroes and rejects long numbers', async (t) => {
  const { input, calls, page } = setup(t);
  input('13812345678');
  assert.deepEqual(calls, []);
  input('012345');
  await Promise.resolve();
  assert.equal(page.data.pairDigits.join(''), '012345');
  assert.deepEqual(calls, ['012345']);
});

test('typing one digit at a time still allows confirmation', async (t) => {
  const { input, calls, page } = setup(t);
  for (let i = 1; i <= 6; i++) input('123456'.slice(0, i));
  assert.deepEqual(calls, []);
  await page.onPrimaryTap();
  assert.deepEqual(calls, ['123456']);
});

test('invalid clipboard and expired codes allow another paste', async (t) => {
  const { page, paste, calls, visits } = setup(t);
  page.onPasteClipboard();
  paste('AB123456');
  assert.deepEqual(calls, []);
  api.redeemPairCode.mock.mockImplementationOnce(async () => { throw new Error('绑定码已过期'); });
  page.onPasteClipboard();
  paste('123456');
  await Promise.resolve();
  assert.equal(page.data.submitting, false);
  assert.equal(page.data.errorMsg, '绑定码已过期');
  assert.deepEqual(visits, []);
  page.onPasteClipboard();
  paste('987 654');
  await Promise.resolve();
  assert.deepEqual(calls, ['987654']);
  assert.deepEqual(visits, ['/pages/today/today']);
});

test('binding a second family prefers authoritative server families list', async (t) => {
  const { page, calls, visits, paste } = setup(t);
  let applied;
  global.getApp = () => ({
    setFamily() {},
    setFamilies(list, selected) { applied = { list, selected }; }
  });
  api.redeemPairCode.mock.mockImplementationOnce(async (code) => {
    calls.push(code);
    return {
      familyCode: 'FAM2',
      familyName: '妈妈',
      families: [
        { familyCode: 'FAM1', familyName: '爸爸' },
        { familyCode: 'FAM2', familyName: '妈妈' }
      ]
    };
  });
  page.onLoad({ mode: 'add' });
  assert.equal(page.data.stage, 'input');
  assert.equal(page.data.isAddMode, true);
  page.onPasteClipboard();
  paste('222333');
  await Promise.resolve();
  assert.deepEqual(applied, {
    list: [
      { familyCode: 'FAM1', familyName: '爸爸' },
      { familyCode: 'FAM2', familyName: '妈妈' }
    ],
    selected: 'FAM2'
  });
  assert.deepEqual(visits, ['/pages/today/today']);
});
