const api = require('./utils/api');

let localConfig = {};
try {
  localConfig = require('./config.local');
} catch (_) {
  localConfig = {};
}

const SELECTED_FAMILY_KEY = 'selected_family_code';

function readSelectedFamilyCode() {
  try {
    if (typeof wx !== 'undefined' && typeof wx.getStorageSync === 'function') {
      return String(wx.getStorageSync(SELECTED_FAMILY_KEY) || '').trim();
    }
  } catch (_) {}
  return '';
}

function saveSelectedFamilyCode(code) {
  try {
    if (typeof wx !== 'undefined' && typeof wx.setStorageSync === 'function') {
      wx.setStorageSync(SELECTED_FAMILY_KEY, String(code || ''));
    }
  } catch (_) {}
}

function normalizeFamilies(list) {
  if (!Array.isArray(list)) return [];
  const seen = new Set();
  const result = [];
  for (const item of list) {
    const code = String(item && item.familyCode || '').trim();
    if (!code || seen.has(code)) continue;
    seen.add(code);
    result.push({
      familyCode: code,
      familyName: String(item.familyName || '').trim() || '家庭用药',
      configVersion: Number(item.configVersion) || 0,
      lastAppSyncAt: Number(item.lastAppSyncAt) || 0,
      lastAppDeviceName: String(item.lastAppDeviceName || '')
    });
  }
  return result;
}

App({
  globalData: {
    familyCode: null, // null 表示尚未核对，空字符串表示已确认未绑定
    familyName: '',
    families: [],
    selectedDateIso: '',
    envId: String((localConfig && localConfig.envId) || '').trim(), // 从 git 忽略的 config.local.js 读取
  },

  onLaunch() {
    if (wx.cloud) {
      const initOpts = { traceUser: true };
      if (this.globalData.envId) {
        initOpts.env = this.globalData.envId;
      }
      wx.cloud.init(initOpts);
    }
  },

  setSelectedDate(iso) {
    this.globalData.selectedDateIso = String(iso || '').trim();
  },

  setFamily(familyCode, familyName) {
    const code = familyCode || '';
    const name = familyName || '';
    if (this.globalData.familyCode !== code) {
      api.clearDashboard();
      this.globalData.selectedDateIso = '';
    }
    this.globalData.familyCode = code;
    this.globalData.familyName = name;
    if (code) {
      saveSelectedFamilyCode(code);
      const list = Array.isArray(this.globalData.families) ? this.globalData.families.slice() : [];
      const idx = list.findIndex((f) => f.familyCode === code);
      if (idx >= 0) {
        list[idx] = { ...list[idx], familyName: name || list[idx].familyName || '家庭用药' };
      } else {
        list.push({
          familyCode: code,
          familyName: name || '家庭用药',
          configVersion: 0,
          lastAppSyncAt: 0,
          lastAppDeviceName: ''
        });
      }
      this.globalData.families = list;
    } else {
      saveSelectedFamilyCode('');
    }
  },

  setFamilies(families, preferredCode) {
    const list = normalizeFamilies(families);
    this.globalData.families = list;
    if (!list.length) {
      this.setFamily('', '');
      return null;
    }
    const candidates = [preferredCode, this.globalData.familyCode, readSelectedFamilyCode()];
    let chosen = null;
    for (const candidate of candidates) {
      if (!candidate) continue;
      chosen = list.find((f) => f.familyCode === candidate) || null;
      if (chosen) break;
    }
    if (!chosen) chosen = list[0];
    this.setFamily(chosen.familyCode, chosen.familyName);
    return { familyCode: chosen.familyCode, familyName: chosen.familyName, families: list };
  },

  switchFamily(familyCode) {
    const list = Array.isArray(this.globalData.families) ? this.globalData.families : [];
    const target = list.find((f) => f.familyCode === familyCode);
    if (!target) return null;
    this.setFamily(target.familyCode, target.familyName);
    return { familyCode: target.familyCode, familyName: target.familyName, families: list };
  },

  updateFamilyMeta(familyCode, patch) {
    const code = String(familyCode || '').trim();
    if (!code || !patch || typeof patch !== 'object') return;
    const list = Array.isArray(this.globalData.families) ? this.globalData.families.slice() : [];
    const idx = list.findIndex((f) => f.familyCode === code);
    if (idx < 0) return;
    const prev = list[idx];
    const nextName = patch.familyName !== undefined
      ? (String(patch.familyName || '').trim() || prev.familyName || '家庭用药')
      : prev.familyName;
    list[idx] = {
      ...prev,
      familyName: nextName,
      configVersion: patch.configVersion !== undefined ? (Number(patch.configVersion) || 0) : prev.configVersion,
      lastAppSyncAt: patch.lastAppSyncAt !== undefined ? (Number(patch.lastAppSyncAt) || 0) : prev.lastAppSyncAt,
      lastAppDeviceName: patch.lastAppDeviceName !== undefined ? String(patch.lastAppDeviceName || '') : prev.lastAppDeviceName
    };
    this.globalData.families = list;
    if (this.globalData.familyCode === code) {
      this.globalData.familyName = nextName;
    }
  },

  removeFamily(familyCode, serverRemainingFamilies) {
    const remaining = Array.isArray(serverRemainingFamilies)
      ? normalizeFamilies(serverRemainingFamilies)
      : (Array.isArray(this.globalData.families) ? this.globalData.families : [])
          .filter((f) => f.familyCode !== familyCode);
    this.globalData.families = remaining;
    if (!remaining.length) {
      this.openBinding();
      return null;
    }
    if (this.globalData.familyCode === familyCode) {
      const next = remaining[0];
      this.setFamily(next.familyCode, next.familyName);
      return { familyCode: next.familyCode, familyName: next.familyName, families: remaining };
    }
    return {
      familyCode: this.globalData.familyCode,
      familyName: this.globalData.familyName,
      families: remaining
    };
  },

  // 只复用本次会话的结果。查询失败不能当成未绑定。
  async ensureFamily(forceRefresh = false) {
    const { familyCode, familyName } = this.globalData;
    if (!forceRefresh && familyCode !== null) {
      return familyCode ? { familyCode, familyName, families: this.globalData.families || [] } : null;
    }
    const preferred = familyCode || readSelectedFamilyCode();
    const res = await api.autoResolveFamily(preferred);
    if (res.bound === false) {
      this.globalData.families = [];
      this.setFamily('', '');
      return null;
    }
    const rawFamilies = Array.isArray(res.families) && res.families.length
      ? res.families
      : (res.bound && res.familyCode ? [{
          familyCode: res.familyCode,
          familyName: res.familyName || '家庭用药',
          configVersion: res.configVersion || 0,
          lastAppSyncAt: res.lastAppSyncAt || 0,
          lastAppDeviceName: ''
        }] : []);
    if (!rawFamilies.length) throw new Error('无法确认绑定状态');
    return this.setFamilies(rawFamilies, preferred || res.familyCode);
  },

  // 从旧的页面链接直接进入时，也要等到身份确认后才能操作。
  async requireFamily() {
    let family;
    try {
      family = await this.ensureFamily();
    } catch (err) {
      wx.reLaunch({ url: '/pages/bind/bind?retry=1' });
      return null;
    }
    if (!family) {
      this.openBinding();
      return null;
    }
    return family;
  },

  openAddFamily() {
    wx.navigateTo({ url: '/pages/bind/bind?mode=add' });
  },

  openBinding() {
    this.globalData.families = [];
    this.globalData.selectedDateIso = '';
    this.setFamily('', '');
    wx.reLaunch({ url: '/pages/bind/bind' });
  }
});
