const api = require('../../utils/api');
const fmt = require('../../utils/format');
const { renderChanges } = require('../../utils/render');

function refreshFamiliesList(activeCode, fallbackName) {
  const app = getApp();
  const raw = (app && app.globalData && app.globalData.families) || [];
  return fmt.formatFamilyList(raw, activeCode, fallbackName);
}

Page({
  data: {
    icons: fmt.ICONS,
    ready: false, error: '', recordVersion: '',
    familyCode: '',
    familyName: '',
    families: [],
    slotCount: 0,
    medCount: 0,
    hasSynced: false,
    lastSyncLabel: '尚未同步',
    lastAppDeviceName: ''
  },

  async onShow() {
    const family = await getApp().requireFamily();
    if (!family || this.closed) return;
    const todayIso = fmt.getTodayIso();
    const families = refreshFamiliesList(family.familyCode, family.familyName);
    const cached = api.peekDashboard(family.familyCode, todayIso);
    if (cached) this.applyInfo(cached, family.familyCode);
    else if (family.familyCode !== this.data.familyCode) {
      this.setData({
        familyCode: family.familyCode,
        familyName: family.familyName || '家庭用药',
        families,
        ready: false
      });
    } else {
      renderChanges(this, { families });
    }
    await this.loadInfo();
  },

  onUnload() {
    this.closed = true;
  },

  onPullDownRefresh() {
    if (!this.data.familyCode) {
      wx.stopPullDownRefresh();
      return;
    }
    this.loadInfo().finally(() => wx.stopPullDownRefresh());
  },

  goReminders() { wx.navigateTo({ url: '/pages/slotEdit/slotEdit' }); },

  goPlan() {
    wx.navigateTo({ url: '/pages/plan/plan' });
  },

  goBindFamily() {
    const app = getApp();
    if (typeof app.openAddFamily === 'function') app.openAddFamily();
    else wx.navigateTo({ url: '/pages/bind/bind?mode=add' });
  },

  async onSwitchFamily(e) {
    const code = e && e.currentTarget && e.currentTarget.dataset && e.currentTarget.dataset.code;
    if (!code || code === this.data.familyCode || this.unbinding || this.updatingReset) return;
    const app = getApp();
    const switched = typeof app.switchFamily === 'function' ? app.switchFamily(code) : null;
    if (!switched) return;
    this.setData({
      familyCode: switched.familyCode,
      familyName: switched.familyName || '家庭用药',
      families: refreshFamiliesList(switched.familyCode, switched.familyName),
      ready: false,
      error: ''
    });
    await this.loadInfo();
  },

  showSyncMenu() {
    const code = this.data.familyCode;
    wx.showActionSheet({
      itemList: ['解除绑定', '记录管理'],
      success: ({ tapIndex }) => {
        if (!code || code !== this.data.familyCode || code !== getApp().globalData.familyCode) return;
        if (tapIndex === 0) this.unbindFamily();
        if (tapIndex === 1) this.manageRecords();
      }
    });
  },

  manageRecords() {
    if (this.updatingReset || !this.data.ready) return;
    const { familyCode, recordVersion } = this.data;
    const current = () => familyCode && familyCode === getApp().globalData.familyCode &&
      familyCode === this.data.familyCode && recordVersion === this.data.recordVersion;
    wx.showModal({
      title: '重置服药记录？',
      content: '清空全部打卡记录，保留用药方案。',
      confirmText: '重置',
      cancelText: '取消',
      confirmColor: '#AE403B',
      success: async ({confirm}) => {
        if (!confirm || !current() || this.updatingReset) return;
        this.updatingReset = true;
        try {
          const next = await api.resetRecords(familyCode, recordVersion);
          if (!current()) return;
          this.setData({ recordVersion: next });
          wx.showToast({ title: '已重置', icon: 'success' });
        } catch (err) {
          if (current()) {
            wx.showToast({ title: err.message || '请重试', icon: 'none' });
            await this.loadInfo();
          }
        } finally {
          this.updatingReset = false;
        }
      }
    });
  },

  unbindFamily() {
    const code = this.data.familyCode;
    wx.showModal({
      title: '解除绑定？',
      content: '解除后，当前微信将无法查看和修改这份用药方案。云端记录会保留。',
      confirmText: '解除绑定',
      cancelText: '取消',
      confirmColor: '#D9534F',
      success: async (res) => {
        if (!res.confirm || !code || code !== getApp().globalData.familyCode || this.unbinding) return;
        this.unbinding = true;
        let result;
        try {
          result = await api.unbindMember(code);
        } catch (err) {
          wx.showToast({ title: err.message || '解除绑定失败，请重试', icon: 'none' });
          return;
        } finally {
          this.unbinding = false;
        }
        if (code !== getApp().globalData.familyCode) return;
        const app = getApp();
        const remaining = result && Array.isArray(result.remainingFamilies) ? result.remainingFamilies : undefined;
        const next = typeof app.removeFamily === 'function' ? app.removeFamily(code, remaining) : null;
        if (next) {
          this.setData({
            familyCode: next.familyCode,
            familyName: next.familyName,
            families: refreshFamiliesList(next.familyCode, next.familyName),
            ready: false
          });
          wx.showToast({ title: '已切换至 ' + next.familyName, icon: 'none' });
          await this.loadInfo();
        } else if (typeof app.removeFamily !== 'function') {
          app.openBinding();
        }
      }
    });
  },

  async loadInfo() {
    if (this.data.error) this.setData({ error: '' });
    const request = this.request = (this.request || 0) + 1;
    const code = this.data.familyCode;
    try {
      const todayIso = fmt.getTodayIso();
      const res = await api.getDashboard(code, todayIso);
      if (this.closed || request !== this.request) return;
      if (code === getApp().globalData.familyCode) this.applyInfo(res, code);
    } catch (err) {
      if (this.closed || request !== this.request) return;
      const app = getApp();
      const currentCode = app.globalData && app.globalData.familyCode;
      if (err && err.code === 'NOT_BOUND' && currentCode && currentCode !== code) {
        const nextName = app.globalData.familyName || '家庭用药';
        this.setData({
          familyCode: currentCode,
          familyName: nextName,
          families: refreshFamiliesList(currentCode, nextName),
          ready: false,
          error: ''
        });
        if (typeof wx !== 'undefined' && typeof wx.showToast === 'function') {
          wx.showToast({ title: '原家庭已解绑，已切换', icon: 'none' });
        }
        return this.loadInfo();
      }
      if (err && err.code === 'NOT_BOUND') return;
      if (this.data.ready) wx.showToast({ title: '刷新失败，仍显示上次信息', icon: 'none' });
      else this.setData({ error: err.message || '加载失败' });
    }
  },

  applyInfo(res, familyCode) {
    const app = getApp();
    if (typeof app.updateFamilyMeta === 'function') {
      app.updateFamilyMeta(familyCode, {
        familyName: res.familyName,
        configVersion: res.configVersion,
        lastAppSyncAt: res.lastAppSyncAt,
        lastAppDeviceName: res.lastAppDeviceName
      });
    }
    renderChanges(this, {
      familyCode, ready: true, error: '', recordVersion: res.recordVersion || '',
      familyName: res.familyName || '家庭用药',
      families: refreshFamiliesList(familyCode, res.familyName),
      slotCount: (res.slotConfigs || []).length,
      medCount: Array.isArray(res.medications) ? res.medications.length : 0,
      pendingPlan: api.pendingPlan(res),
      hasSynced: !api.pendingPlan(res) && Number(res.lastAppSyncAt) > 0,
      lastSyncLabel: fmt.formatRelativeTime(res.lastAppSyncAt),
      lastAppDeviceName: res.lastAppDeviceName || ''
    });
  }
});
