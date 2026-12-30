const api = require('../../utils/api');
const fmt = require('../../utils/format');
const { renderChanges } = require('../../utils/render');
const { buildReview } = require('../../utils/review');

function dayFields(iso) {
  const [year, month, day] = iso.split('-').map(Number);
  return {
    selectedDateIso: iso,
    selectedDateLabel: year + ' 年 ' + month + ' 月 ' + day + ' 日',
    calYear: year,
    calMonth: month
  };
}

function calendarFields(state, logs, review) {
  const { calYear, calMonth, selectedDateIso, todayIso } = state;
  const dates = new Set();
  const completed = new Set();
  for (const log of logs) {
    if (!log.dateIso || log.dateIso > todayIso || log.totalCount === 0) continue;
    if (!dates.has(log.dateIso) && log.dayComplete === true) completed.add(log.dateIso);
    if (log.dayComplete !== true) completed.delete(log.dateIso);
    dates.add(log.dateIso);
  }
  // 当日明细优先于月历摘要，撤销最后一次打卡后不再保留灰色标记。
  if (review && !review.legacy && selectedDateIso <= todayIso) {
    if (review.taken > 0) dates.add(selectedDateIso);
    else dates.delete(selectedDateIso);
    if (review.taken > 0 && review.complete) completed.add(selectedDateIso);
    else completed.delete(selectedDateIso);
  }
  const cal = fmt.buildMonthCalendar(calYear, calMonth, completed, todayIso, selectedDateIso);
  return {
    calendarCells: cal.cells.map(c => ({ ...c, partial: !c.empty && dates.has(c.iso) && !c.hasLog })),
    completedCount: cal.completedCount
  };
}

Page({
  data: {
    slotSun: fmt.ICONS.slotSun,
    slotSunGray: fmt.ICONS.slotSunGray,
    familyCode: '',
    todayIso: '',
    selectedDateIso: '',
    calYear: 0,
    calMonth: 0,
    calendarCells: [],
    completedCount: 0,
    ready: false,
    error: ''
  },

  async onShow() {
    const family = await getApp().requireFamily();
    if (!family || this.closed) return;
    const todayIso = fmt.getTodayIso();
    const appDate = (getApp().globalData && getApp().globalData.selectedDateIso) || '';
    const iso = appDate && appDate <= todayIso ? appDate : todayIso;
    await this.readDay(family.familyCode, iso);
  },

  onUnload() {
    this.closed = true;
  },

  async onPullDownRefresh() {
    try { await this.loadData(); } finally { wx.stopPullDownRefresh(); }
  },

  changeMonth(e) {
    const month = new Date(this.data.calYear, this.data.calMonth - 1 + Number(e.currentTarget.dataset.step), 1);
    const patch = { calYear: month.getFullYear(), calMonth: month.getMonth() + 1 };
    this.setData({ ...patch, ...calendarFields({ ...this.data, ...patch }, this.logs || [], this.review) });
  },

  onSelectDate(e) {
    const { iso } = e.currentTarget.dataset;
    if (!iso || iso > this.data.todayIso) return;
    const app = getApp();
    const next = iso === this.data.todayIso ? '' : iso;
    if (typeof app.setSelectedDate === 'function') app.setSelectedDate(next);
    else if (app && app.globalData) app.globalData.selectedDateIso = next;

    if (typeof wx !== 'undefined') {
      if (typeof wx.navigateBack === 'function') {
        wx.navigateBack({
          fail: () => {
            if (typeof wx.switchTab === 'function') wx.switchTab({ url: '/pages/today/today' });
          }
        });
      } else if (typeof wx.switchTab === 'function') {
        wx.switchTab({ url: '/pages/today/today' });
      }
    }
  },

  loadData() {
    const { familyCode, selectedDateIso } = this.data;
    if (familyCode) return this.readDay(familyCode, selectedDateIso);
  },

  showDay(res, patch) {
    const state = { ...this.data, ...patch };
    const review = buildReview(res, state.selectedDateIso, state.todayIso);
    this.logs = res.reminderLogs || [];
    this.review = review;
    const calendar = calendarFields(state, this.logs, review);
    renderChanges(this, { ...patch, ready: true, error: '', ...calendar });
  },

  async readDay(familyCode, iso) {
    const request = this.request = (this.request || 0) + 1;
    const todayIso = fmt.getTodayIso();
    const changed = iso !== this.data.selectedDateIso || familyCode !== this.data.familyCode;
    const patch = { familyCode, todayIso, error: '' };
    if (changed) {
      if (familyCode !== this.data.familyCode) this.logs = [];
      this.review = null;
      Object.assign(patch, dayFields(iso), { ready: false });
    }
    const cached = !this.review && api.peekDashboard(familyCode, iso);
    if (cached) this.showDay(cached, patch);
    else if (changed || this.data.error) {
      this.setData({ ...patch, ...calendarFields({ ...this.data, ...patch }, this.logs || [], this.review) });
    }
    try {
      const res = await api.getDashboard(familyCode, iso);
      if (this.closed || request !== this.request) return;
      this.showDay(res, { todayIso });
    } catch (err) {
      if (this.closed || request !== this.request) return;
      if (this.review) wx.showToast({ title: '刷新失败，仍显示上次记录', icon: 'none' });
      else this.setData({ error: err.message || '加载失败' });
    }
  }
});
