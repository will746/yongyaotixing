'use strict';

const crypto = require('crypto');

const memberAction = 'resetFamilyRecords';
const appAction = 'resetAppRecords';
const statusAction = 'getBindingStatus';
const failure = (error, message) => ({ ok: false, error, message });
const validId = value => typeof value === 'string' && /^[a-f0-9]{32}$/.test(value);

function deviceDigest(payload) {
  return validId(payload.recordKey)
    ? crypto.createHash('sha256').update(payload.recordKey).digest('hex') : '';
}

function accepts(space, payload) {
  return (space.recordVersion || '') === (payload.recordVersion || '');
}

function dayKey(familyCode, iso, version) {
  return version ? familyCode + '_' + version + '_' + iso : familyCode + '_' + iso;
}

function control(space, payload) {
  if (!space || !space.recordDevice || space.recordDevice !== deviceDigest(payload)) return null;
  return { bound: !!(space.memberOpenIds || []).length };
}

function registerDevice(space, payload) {
  if (!space.recordDevice && validId(payload.recordKey)) space.recordDevice = deviceDigest(payload);
  return control(space, payload);
}

// 拒绝旧打卡。仅原设备同步时可以接收新记录版本，不能借此恢复旧数据。
function stale(space, familyCode, payload) {
  const result = failure('RECORDS_CHANGED', '记录已更新，请重新同步');
  const recordControl = control(space, payload);
  if (recordControl && validId(space.recordVersion)) {
    return { ...result, familyCode, recordControl, recordVersion: space.recordVersion };
  }
  return result;
}

async function change(space, familyCode, payload, now, save) {
  if (!space || !space.recordDevice) return failure('UPDATE_APP', '请先打开 App 同步');
  if (payload.action === appAction) {
    const device = control(space, payload);
    if (!device) return failure('DEVICE_REQUIRED', '请使用原设备');
    if (device.bound) return failure('RESET_REQUIRED', '请在微信小程序中重置');
  }
  // 在事务内核对弹窗打开时的版本，避免重复提交清掉新打卡。
  if (typeof payload.recordVersion !== 'string' || !accepts(space, payload)) return stale();
  const recordVersion = crypto.randomBytes(16).toString('hex');
  const updated = { ...space, reminderLogs: [], recordVersion, lastRecordResetAt: now };
  delete updated.recordReset;
  await save(updated);
  return { ok: true, familyCode, recordVersion };
}

module.exports = { memberAction, appAction, statusAction, accepts, stale, dayKey, control, registerDevice, change };
