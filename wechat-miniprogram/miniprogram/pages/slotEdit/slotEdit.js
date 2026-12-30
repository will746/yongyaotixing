const api = require('../../utils/api');
const fmt = require('../../utils/format');
const schedule = require('../../utils/schedule');
const slotIcon = require('../../utils/slotIcon');
Page({
  data: { ready: false, error: '', slots: [], draft: null, editing: false, saving: false },
  async onLoad() {
    const family = await getApp().requireFamily();
    if (!family) return;
    this.familyCode = family.familyCode;
    await this.loadData();
  },
  onUnload() {
    this.closed = true;
  },
  async loadData() {
    if (this.data.error) this.setData({ error: '' });
    try {
      const res = await api.getDashboard(this.familyCode || this.data.familyCode, fmt.getTodayIso());
      if (!this.closed) this.apply(res);
    } catch (err) {
      if (!this.closed) this.setData({ ready: false, error: err.message || '加载失败' });
    }
  },
  apply(res) {
    this.rawMeds = res.medications || [];
    this.rawSlots = schedule.sorted(res.slotConfigs || []);
    this.setData({
      ready: true,
      configVersion: res.configVersion || 0,
      draft: null,
      saving: false,
      slots: this.rawSlots.map((s) => ({
        ...s,
        icon: slotIcon(s),
        timeText: fmt.formatSlotTime(s),
        mode: s.reminderType === 'ALARM' ? '闹钟提醒' : '全屏提醒',
        lead: s.earlyReminderEnabled === false ? '' : ' · 提前 ' + schedule.lead(s) + ' 分钟'
      }))
    });
  },
  add() {
    this.setData({ draft: schedule.suggestSlot(this.rawSlots), editing: false });
  },
  edit(e) {
    const draft = this.rawSlots.find((s) => s.code === e.currentTarget.dataset.code);
    if (draft) this.setData({ draft, editing: true });
  },
  close() {
    this.setData({ draft: null });
  },
  save(e) {
    const slot = e.detail;
    const other = schedule.conflict(slot, this.rawSlots);
    if (other) return wx.showToast({ title: schedule.conflictText(slot, other), icon: 'none' });
    const slots = this.rawSlots.filter((s) => s.code !== slot.code).concat(slot);
    return this.persist({ slotConfigs: schedule.sorted(slots) });
  },
  remove() {
    const { code, label } = this.data.draft;
    const next = schedule.removeSlot(code, this.rawSlots, this.rawMeds);
    const linked = this.rawMeds.filter((m) => m.slots && m.slots.includes(code)).length;
    const first = next.slotConfigs[0];
    wx.showModal({
      title: '删除「' + label + '」？',
      content: !linked
        ? '确认删除该服药时段？'
        : '关联 ' +
          linked +
          ' 种药品。仅在该时段服用的药品' +
          (first ? '将移至 ' + fmt.formatSlotTime(first) + '。' : '将没有服药时段。'),
      confirmText: '删除',
      confirmColor: '#B33330',
      success: (res) => {
        if (res.confirm) this.persist(next);
      }
    });
  },
  async persist(fields) {
    if (this.data.saving) return;
    this.setData({ saving: true });
    try {
      const res = await api.updateConfig({
        familyCode: this.familyCode,
        expectedVersion: this.data.configVersion,
        ...fields
      });
      if (this.closed) return;
      this.apply(res);
      wx.showToast({ title: res && res.unchanged ? '方案未变化' : '已保存，待 App 同步', icon: 'none' });
    } catch (err) {
      if (this.closed) return;
      this.setData({ saving: false });
      if (err.code === 'CONFIG_CHANGED') await this.loadData();
      wx.showToast({ title: err.message || '保存失败', icon: 'none' });
    }
  }
});
