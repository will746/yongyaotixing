const api = require('../../utils/api');
const fmt = require('../../utils/format');
const schedule = require('../../utils/schedule');
const { buildReview, checklistTables } = require('../../utils/review');
const { renderChanges } = require('../../utils/render');

function headerDate(now) {
  const [dateStr, weekday] = fmt.getClockNow(now).dateStr.split(' ');
  return { dateStr, weekday };
}

function formatShortDate(iso, todayIso) {
  if (!iso || !/^\d{4}-\d{2}-\d{2}$/.test(iso)) return headerDate().dateStr;
  const [y, m, d] = iso.split('-').map(Number);
  const todayYear = todayIso && /^\d{4}/.test(todayIso) ? Number(todayIso.slice(0, 4)) : y;
  return y !== todayYear ? `${y}年${m}月${d}日` : `${m}月${d}日`;
}

function familyHeaderState(list, activeCode, fallbackName) {
  const families = fmt.formatFamilyList(list, activeCode, fallbackName);
  const active = families.find(f => f.familyCode === activeCode);
  return {
    families,
    avatarChar: (active && active.avatarChar) || fmt.avatarCharOf(fallbackName),
    avatarTone: (active && active.avatarTone) || fmt.AVATAR_TONES[0]
  };
}

function findRowInPage(page, medId) {
  if (!page || !medId) return null;
  for (const table of page.tables || []) {
    const found = (table.rows || []).find(r => r.id === medId);
    if (found) return found;
  }
  return null;
}

function setTabBarVisible(visible) {
  if (typeof wx === 'undefined') return;
  const fn = visible ? wx.showTabBar : wx.hideTabBar;
  if (typeof fn === 'function') fn({ animation: false });
}

function buildDetailMap(res, todayIso) {
  const active = api.activePlan(res);
  const paused = new Set(res.todayPausedIds || []);
  const map = new Map();
  for (const med of active.medications || []) {
    const pausedToday = med.enabled !== false && paused.has(med.id);
    const enabled = med.enabled !== false && !pausedToday;
    map.set(med.id, {
      ...med,
      enabled,
      pausedToday,
      iconSrc: fmt.getPackageIcon(med.packageType, enabled ? med.color : '#7A7D86'),
      dosageText: fmt.formatDosage(med),
      freqText: fmt.formatWeekdays(med.weekdays),
      dueToday: enabled && fmt.isMedDueOn(med, todayIso)
    });
  }
  return map;
}

Page({
  data: {
    icons: fmt.ICONS,
    loading: false,
    refresherTriggered: false,
    dashboardReady: false,
    errorMsg: '',
    familyName: '家庭用药',
    familyCode: '',
    avatarChar: '家',
    avatarTone: fmt.AVATAR_TONES[0],
    families: [],
    todayIso: '',
    selectedDateIso: '',
    isHistoryDate: false,
    dateStr: '',
    weekday: '',
    lastSyncLabel: '尚未同步',
    hasSynced: false,
    pendingPlan: false,
    pages: [],
    slotIndex: 0,
    selectedSlotCode: '',
    kinds: 0,
    source: '',
    legacy: false,
    detailMed: null,
    hasAnyMeds: false,
    hasAnyRows: false
  },

  async onShow() {
    const app = getApp();
    const family = await app.requireFamily();
    if (!family || this.closed) return;
    const todayIso = fmt.getTodayIso();
    const appDate = (app.globalData && app.globalData.selectedDateIso) || '';
    const targetIso = appDate && appDate <= todayIso ? appDate : todayIso;
    if (appDate && targetIso === todayIso) {
      if (typeof app.setSelectedDate === 'function') app.setSelectedDate('');
      else if (app.globalData) app.globalData.selectedDateIso = '';
    }
    const isHistoryDate = targetIso !== todayIso;
    const rawFamilies = (app.globalData && app.globalData.families) || [];
    const familyMeta = familyHeaderState(rawFamilies, family.familyCode, family.familyName);

    if (this.data.familyCode !== family.familyCode || targetIso !== this.data.selectedDateIso ||
        todayIso !== this.data.todayIso || this.generation !== api.dashboardGeneration()) {
      if (this.data.detailMed) setTabBarVisible(true);
      this.medMap = new Map();
      this.setData({
        familyCode: family.familyCode,
        familyName: family.familyName || '家庭用药',
        ...familyMeta,
        todayIso,
        selectedDateIso: targetIso,
        isHistoryDate,
        ...headerDate(),
        dateStr: formatShortDate(targetIso, todayIso),
        dashboardReady: false,
        pages: [],
        slotIndex: 0,
        selectedSlotCode: '',
        kinds: 0,
        source: '',
        detailMed: null,
        hasAnyRows: false,
        hasAnyMeds: false
      });
    } else {
      renderChanges(this, familyMeta);
    }

    if (this.data.detailMed) setTabBarVisible(false);
    await this.loadDashboard(true);
  },

  onHide() {
    if (this.data.detailMed) {
      setTabBarVisible(true);
    }
  },

  onUnload() {
    this.closed = true;
    if (this.data.detailMed) {
      setTabBarVisible(true);
    }
  },

  async onScrollRefresh() {
    this.setData({ refresherTriggered: true });
    try {
      await this.loadDashboard(true);
    } finally {
      if (!this.closed) this.setData({ refresherTriggered: false });
    }
  },

  onRetryTap() {
    return this.loadDashboard(false);
  },

  async onPullDownRefresh() {
    try {
      await this.loadDashboard();
    } finally {
      wx.stopPullDownRefresh();
    }
  },

  async onRefreshTap() {
    if (await this.loadDashboard()) {
      wx.showToast({ title: '已刷新', icon: 'none' });
    }
  },

  goHistory() {
    wx.navigateTo({ url: '/pages/history/history' });
  },

  goPlan() {
    wx.navigateTo({ url: '/pages/plan/plan' });
  },

  async backToToday() {
    const app = getApp();
    if (typeof app.setSelectedDate === 'function') app.setSelectedDate('');
    else if (app && app.globalData) app.globalData.selectedDateIso = '';
    const todayIso = fmt.getTodayIso();
    const hadDetail = !!this.data.detailMed;
    this.medMap = new Map();
    this.setData({
      detailMed: null,
      todayIso,
      selectedDateIso: todayIso,
      isHistoryDate: false,
      ...headerDate(),
      dateStr: formatShortDate(todayIso, todayIso),
      dashboardReady: false,
      errorMsg: '',
      pages: [],
      slotIndex: 0,
      selectedSlotCode: '',
      kinds: 0,
      source: '',
      hasAnyRows: false,
      hasAnyMeds: false
    });
    if (hadDetail) setTabBarVisible(true);
    await this.loadDashboard(false);
  },

  async onSwitchFamily(e) {
    const code = e && e.currentTarget && e.currentTarget.dataset && e.currentTarget.dataset.code;
    if (!code || code === this.data.familyCode) return;
    const app = getApp();
    const switched = typeof app.switchFamily === 'function' ? app.switchFamily(code) : null;
    if (!switched) return;
    if (typeof app.setSelectedDate === 'function') app.setSelectedDate('');
    else if (app && app.globalData) app.globalData.selectedDateIso = '';
    const todayIso = fmt.getTodayIso();
    const hadDetail = !!this.data.detailMed;
    const rawFamilies = (app.globalData && app.globalData.families) || [];
    this.medMap = new Map();
    this.setData({
      detailMed: null,
      familyCode: switched.familyCode,
      familyName: switched.familyName || '家庭用药',
      ...familyHeaderState(rawFamilies, switched.familyCode, switched.familyName),
      todayIso,
      selectedDateIso: todayIso,
      isHistoryDate: false,
      ...headerDate(),
      dateStr: formatShortDate(todayIso, todayIso),
      dashboardReady: false,
      errorMsg: '',
      pages: [],
      slotIndex: 0,
      selectedSlotCode: '',
      kinds: 0,
      source: '',
      hasAnyRows: false,
      hasAnyMeds: false
    });
    if (hadDetail) setTabBarVisible(true);
    await this.loadDashboard(false);
  },

  selectSlot(index) {
    const target = this.data.pages[index];
    if (!target || this.data.slotIndex === index) return;
    this.setData({ slotIndex: index, selectedSlotCode: target.code });
  },

  tapSlot(e) {
    this.selectSlot(Number(e.currentTarget.dataset.index));
  },

  swipeSlot(e) {
    if (e.detail.source === 'touch') this.selectSlot(e.detail.current);
  },

  openMedDetail(e) {
    const { id, slot } = e.currentTarget.dataset;
    const page = this.data.pages.find(p => p.code === slot) || this.data.pages[this.data.slotIndex];
    if (!page) return;
    const row = findRowInPage(page, id);
    const base = this.medMap && this.medMap.get(id);
    if (!row && !base) return;
    const status = (row && row.status) || '';
    const detailMed = {
      ...(base || {}),
      id,
      slotCode: page.code,
      name: (row && row.name) || (base && base.name) || '',
      category: (base && base.category) || '用药',
      purpose: (base && base.purpose) || '',
      notes: (base && base.notes) || '',
      manufacturer: (base && base.manufacturer) || '',
      pauseReason: (base && base.pauseReason) || '',
      iconSrc: (base && base.iconSrc) || fmt.getPackageIcon(undefined, '#1677FF'),
      dosageText: (row && row.doseText) || (base && base.dosageText) || '未记录',
      freqText: (base && base.freqText) || '每天',
      status,
      isTaken: status === 'taken',
      isSkipped: status === 'skipped',
      statusLabel: (row && row.label) || '待服用'
    };
    this.setData({ detailMed });
    setTabBarVisible(false);
  },

  closeMedDetail() {
    this.setData({ detailMed: null });
    setTabBarVisible(true);
  },

  noop() {},

  pickInitialSlotCode(pages, rawSlots, isHistoryDate = false) {
    if (!pages.length) return '';
    const prevCode = this.data.selectedSlotCode;
    const keep = pages.find(p => p.code === prevCode);
    const prevPage = this.data.pages.find(p => p.code === prevCode);
    if (keep && (isHistoryDate || !(keep.handled && prevPage && !prevPage.handled))) return keep.code;
    if (isHistoryDate) return (pages.find(p => p.rowsCount > 0) || pages[0]).code;
    const now = new Date();
    const nowMins = now.getHours() * 60 + now.getMinutes();
    const startMap = new Map((rawSlots || []).map(s => [s.code, schedule.start(s)]));
    const active = pages.filter(p => p.rowsCount > 0);
    if (!active.length) return pages[0].code;
    let current = 0;
    active.forEach((p, idx) => {
      const s = startMap.has(p.code) ? startMap.get(p.code) : 0;
      if (s <= nowMins) current = idx;
    });
    const pending = active.slice(current).find(p => !p.handled) || active.find(p => !p.handled);
    return (pending || active[active.length - 1]).code;
  },

  async loadDashboard(silent = false) {
    const code = this.data.familyCode;
    if (!code) return false;
    const now = Date.now();
    const todayIso = fmt.getTodayIso(now);
    const targetIso = this.data.selectedDateIso && this.data.selectedDateIso <= todayIso
      ? this.data.selectedDateIso
      : todayIso;
    const isHistoryDate = targetIso !== todayIso;
    const request = this.request = (this.request || 0) + 1;
    if (silent !== true || this.data.errorMsg) {
      renderChanges(this, { loading: silent !== true, errorMsg: '' });
    }
    try {
      const res = await api.getDashboard(code, targetIso);
      const currentTarget = this.data.selectedDateIso && this.data.selectedDateIso <= todayIso
        ? this.data.selectedDateIso
        : todayIso;
      if (this.closed || request !== this.request || getApp().globalData.familyCode !== code ||
          currentTarget !== targetIso) return false;
      const app = getApp();
      app.setFamily(res.familyCode, res.familyName);
      if (typeof app.updateFamilyMeta === 'function') {
        app.updateFamilyMeta(res.familyCode, {
          familyName: res.familyName,
          configVersion: res.configVersion,
          lastAppSyncAt: res.lastAppSyncAt,
          lastAppDeviceName: res.lastAppDeviceName
        });
      }

      const active = api.activePlan(res);
      const rawSlots = schedule.sorted(active.slotConfigs || []);
      const review = buildReview(res, targetIso, todayIso);
      const pages = review.groups.map(group => {
        const tables = checklistTables(group, group.legacy);
        const handled = group.rows.length > 0 && group.rows.every(r => !r.unmatched && (r.status === 'taken' || r.status === 'skipped'));
        const allSkipped = handled && group.taken === 0;
        return {
          code: group.code,
          label: group.label,
          time: group.time,
          done: group.done,
          handled,
          allSkipped,
          taken: group.taken,
          partial: group.taken > 0 && !group.done,
          rowsCount: group.rows.length,
          clock: group.clock,
          tables
        };
      });
      const hasAnyRows = pages.some(p => p.tables.length > 0);

      const selectedCode = this.pickInitialSlotCode(pages, rawSlots, isHistoryDate);
      const slotIndex = Math.max(0, pages.findIndex(p => p.code === selectedCode));
      const syncAt = Number(res.lastAppSyncAt);
      const lastSync = syncAt > 0 ? fmt.getClockNow(syncAt) : null;
      const familyMeta = familyHeaderState((app.globalData && app.globalData.families) || [], res.familyCode, res.familyName);

      this.medMap = buildDetailMap(res, targetIso);
      this.generation = api.dashboardGeneration();

      let detailMed = this.data.detailMed;
      if (detailMed) {
        const targetPage = pages.find(p => p.code === detailMed.slotCode) || pages[slotIndex];
        const matchedRow = findRowInPage(targetPage, detailMed.id);
        const base = this.medMap.get(detailMed.id);
        if (!matchedRow && !base) {
          detailMed = null;
          setTabBarVisible(true);
        } else if (matchedRow) {
          const nextStatus = matchedRow.status || '';
          detailMed = {
            ...(base || detailMed),
            slotCode: targetPage.code,
            name: matchedRow.name,
            dosageText: matchedRow.doseText || (base && base.dosageText) || '未记录',
            status: nextStatus,
            isTaken: nextStatus === 'taken',
            isSkipped: nextStatus === 'skipped',
            statusLabel: matchedRow.label
          };
        }
      }

      renderChanges(this, {
        dashboardReady: true,
        loading: false,
        errorMsg: '',
        todayIso,
        selectedDateIso: targetIso,
        isHistoryDate,
        familyName: res.familyName || '家庭用药',
        ...familyMeta,
        ...headerDate(now),
        dateStr: formatShortDate(targetIso, todayIso),
        lastSyncLabel: lastSync && fmt.getTodayIso(syncAt) !== todayIso
          ? `${lastSync.dateStr.split(' ')[0]} ${lastSync.timeStr}`
          : (lastSync ? lastSync.timeStr : ''),
        pendingPlan: api.pendingPlan(res),
        hasSynced: !api.pendingPlan(res) && syncAt > 0,
        pages,
        slotIndex,
        selectedSlotCode: pages[slotIndex] ? pages[slotIndex].code : '',
        kinds: review.kinds,
        legacy: review.legacy,
        source: review.source,
        detailMed,
        hasAnyMeds: (active.medications || []).length > 0,
        hasAnyRows
      });
      return true;
    } catch (err) {
      if (this.closed || request !== this.request) return false;
      const app = getApp();
      const currentCode = app.globalData && app.globalData.familyCode;
      if (err && err.code === 'NOT_BOUND' && currentCode && currentCode !== code) {
        this.medMap = new Map();
        const rawFamilies = (app.globalData && app.globalData.families) || [];
        this.setData({
          familyCode: currentCode,
          familyName: app.globalData.familyName || '家庭用药',
          ...familyHeaderState(rawFamilies, currentCode, app.globalData.familyName),
          todayIso,
          selectedDateIso: todayIso,
          isHistoryDate: false,
          dateStr: formatShortDate(todayIso, todayIso),
          dashboardReady: false,
          errorMsg: '',
          pages: [],
          slotIndex: 0,
          selectedSlotCode: '',
          kinds: 0,
          source: '',
          detailMed: null,
          hasAnyRows: false
        });
        if (typeof wx !== 'undefined' && typeof wx.showToast === 'function') {
          wx.showToast({ title: '原家庭已解绑，已切换', icon: 'none' });
        }
        return this.loadDashboard(false);
      }
      if (currentCode !== code) return false;
      if (this.data.dashboardReady) {
        renderChanges(this, { loading: false });
        wx.showToast({ title: '刷新失败，仍显示上次记录', icon: 'none' });
      } else {
        this.setData({ loading: false, errorMsg: err.message || '加载失败' });
      }
      return false;
    }
  }
});
