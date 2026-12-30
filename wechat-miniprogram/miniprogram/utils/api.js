// 只在当前家庭会话内复用首屏数据。进入页面仍向云端核对，不写入本地存储。
const snapshots = new Map();
let generation = 0;
const pending = new Map();
const MAX_AGE = 30000;
const MAX_DAYS = 6;

function clearDashboard() {
  generation += 1;
  snapshots.clear();
  pending.clear();
}

function peekDashboard(familyCode, dateIso) {
  const entry = snapshots.get(dateIso);
  if (entry && entry.familyCode === familyCode && Date.now() - entry.time < MAX_AGE) {
    return entry.data;
  }
  return null;
}

function getDashboard(familyCode, dateIso) {
  const key = familyCode + ':' + dateIso;
  if (pending.has(key)) return pending.get(key);
  const request = callFamilySync({ action: 'getDashboard', familyCode, dateIso }).then(data => {
    if (pending.get(key) !== request) throw new Error('数据已变更，请刷新');
    if (data.familyCode !== familyCode || data.dateIso !== dateIso ||
        !Array.isArray(data.medications) || !Array.isArray(data.slotConfigs)) {
      throw new Error('返回的用药信息不匹配，请刷新重试');
    }
    // 重置后不能再从缓存回显其他日期的旧清单。
    const previous = [...snapshots.values()].find(entry => entry.familyCode === familyCode);
    const lastReset = previous && previous.data.lastRecordResetAt || 0;
    if ((data.lastRecordResetAt || 0) < lastReset) throw new Error('记录已重置，请刷新');
    if (previous && (data.lastRecordResetAt || 0) > lastReset) {
      generation += 1;
      snapshots.clear();
      for (const k of pending.keys()) if (k !== key) pending.delete(k);
    }
    snapshots.delete(dateIso);
    snapshots.set(dateIso, { familyCode, data, time: Date.now() });
    if (snapshots.size > MAX_DAYS) snapshots.delete(snapshots.keys().next().value);
    return data;
  }).finally(() => {
    if (pending.get(key) === request) pending.delete(key);
  });
  pending.set(key, request);
  return request;
}

function callFamilySync(data) {
  return new Promise((resolve, reject) => {
    if (!wx.cloud) {
      reject(new Error('当前微信版本不支持同步，请升级微信'));
      return;
    }
    wx.cloud.callFunction({
      name: 'familySync',
      data,
      success(res) {
        const result = res && res.result ? res.result : null;
        if (!result) {
          reject(new Error('暂时无法获取数据，请重试'));
          return;
        }
        if (!result.ok) {
          const error = new Error(result.message || '操作失败，请重试');
          error.code = result.error;
          if (result.error === 'NOT_BOUND' && getApp().globalData.familyCode === data.familyCode) {
            const app = getApp();
            error.switchedFamily = typeof app.removeFamily === 'function'
              ? app.removeFamily(data.familyCode)
              : (app.openBinding(), null);
          }
          reject(error);
          return;
        }
        resolve(result);
      },
      fail() {
        reject(new Error('网络异常，请稍后重试'));
      }
    });
  });
}

function pendingPlan(data) {
  return data.configUpdatedBy === 'family' && (Number(data.appConfirmedVersion) || 0) < data.configVersion;
}

function activePlan(data) {
  return pendingPlan(data) && data.confirmedPlan ? data.confirmedPlan : data;
}

module.exports = {
  pendingPlan,
  activePlan,
  autoResolveFamily(preferredFamilyCode) {
    const payload = { action: 'autoResolveFamily' };
    if (preferredFamilyCode) payload.preferredFamilyCode = preferredFamilyCode;
    return callFamilySync(payload);
  },
  redeemPairCode(pairCode) {
    return callFamilySync({ action: 'redeemPairCode', pairCode });
  },
  unbindMember(familyCode) {
    return callFamilySync({ action: 'unbindMember', familyCode });
  },
  async resetRecords(familyCode, recordVersion) {
    const res = await callFamilySync({ action: 'resetFamilyRecords', familyCode, recordVersion });
    if (res.familyCode !== familyCode || !res.recordVersion) throw new Error('请刷新后重试');
    clearDashboard();
    return res.recordVersion;
  },
  getDashboard,
  peekDashboard,
  clearDashboard,
  dashboardGeneration: () => generation,
  updateConfig(payload) {
    return callFamilySync({ ...payload, action: 'updateConfig' }).then(data => {
      if (data.familyCode !== payload.familyCode || !Array.isArray(data.slotConfigs) ||
          !Array.isArray(data.medications) || !Number.isInteger(data.configVersion)) {
        throw new Error('未能确认保存结果，请刷新方案');
      }
      return data;
    }).finally(clearDashboard);
  }
};
