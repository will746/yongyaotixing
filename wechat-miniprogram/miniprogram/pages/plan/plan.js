const api = require('../../utils/api');
const fmt = require('../../utils/format');
const { renderChanges } = require('../../utils/render');
const { describe, spelling, move } = require('../../utils/plan');

Page({
  data: {
    icons: fmt.ICONS,
    ready: false,
    familyCode: '',
    configVersion: 0,
    query: '',
    category: 'all',
    filters: [],
    results: [],
    syncLabel: '',
    error: '',
    saving: false,
    dragId: '',
    dragY: 0
  },

  async onShow() {
    const family = await getApp().requireFamily();
    if (!family || this.closed) return;
    const cached = api.peekDashboard(family.familyCode, fmt.getTodayIso());
    if (cached) this.applyData(cached, family.familyCode);
    else if (this.data.familyCode !== family.familyCode) this.setData({ familyCode: family.familyCode, ready: false, results: [] });
    await this.loadPlan();
  },
  async onPullDownRefresh() {
    try {
      if (this.data.familyCode && !this.data.saving && !this.drag) await this.loadPlan();
    } finally {
      wx.stopPullDownRefresh();
    }
  },
  goAddMed() {
    wx.navigateTo({ url: '/pages/medEdit/medEdit' });
  },
  goEditMed(e) {
    wx.navigateTo({ url: '/pages/medEdit/medEdit?id=' + encodeURIComponent(e.currentTarget.dataset.id) });
  },
  showDetail(e) {
    if (this.drag || Date.now() < this.suppressTapUntil) return;
    const med = this.meds.find((m) => m.id === e.currentTarget.dataset.id);
    if (med)
      wx.navigateTo({
        url: '/pages/planDetail/planDetail?id=' + encodeURIComponent(med.id),
        success: (res) => res.eventChannel.emit('med', med)
      });
  },
  onSearch(e) {
    this.setData(this.filteredFields(e.detail.value, this.data.category));
  },
  clearSearch() {
    this.setData(this.filteredFields('', this.data.category));
  },
  selectFilter(e) {
    this.setData(this.filteredFields(this.data.query, e.currentTarget.dataset.key));
  },
  searchKey(m) {
    if (!this.spellings.has(m.name)) this.spellings.set(m.name, spelling(m));
    return this.spellings.get(m.name);
  },
  filteredFields(input, category) {
    const query = input.trim().toLowerCase();
    const filters = [
      ['all', '全部'],
      ['regular', '必吃'],
      ['optional', '按情况'],
      ['paused', '停用']
    ].map(([key, label]) => ({
      key,
      label,
      count: this.meds.filter((m) => key === 'all' || key === m.group).length
    }));
    const results = this.meds.filter((m) => {
      if (category !== 'all' && m.group !== category) return false;
      if (!query || m.name.toLowerCase().includes(query)) return true;
      if (!/[a-z]/.test(query)) return false;
      const key = this.searchKey(m);
      return key.full.includes(query) || key.initials.includes(query);
    });
    return {
      query: input,
      category,
      filters,
      results,
      filterIndex: filters.findIndex((f) => f.key === category)
    };
  },
  onToggleMed(e) {
    const med = this.meds.find((m) => m.id === e.currentTarget.dataset.id);
    if (!med || this.data.saving) return;
    const version = this.data.configVersion;
    const update = () =>
      this.persist(
        this.rawMeds.map((m) =>
          m.id !== med.id
            ? m
            : { ...m, enabled: !med.enabled, pauseReason: med.enabled ? '家属暂停使用' : '' }
        ),
        version
      );
    if (!med.enabled) return update();
    wx.showModal({
      title: '停止服用「' + med.name + '」？',
      content: 'App 同步后将停止提醒，可随时恢复服用。',
      confirmText: '确认停用',
      confirmColor: '#B33330',
      success: (res) => {
        if (res.confirm) update();
      }
    });
  },
  remove(e) {
    const med = this.meds.find((m) => m.id === e.currentTarget.dataset.id);
    if (!med || this.data.saving) return;
    const version = this.data.configVersion;
    wx.showModal({
      title: '移除药品？',
      content: '将「' + med.name + '」从用药方案中移除，App 同步后生效。',
      confirmText: '确认移除',
      confirmColor: '#B33330',
      success: (res) => {
        if (res.confirm)
          this.persist(
            this.rawMeds.filter((m) => m.id !== med.id),
            version
          );
      }
    });
  },
  saveOrder(meds) {
    if (meds.every((m, i) => m.id === this.rawMeds[i].id)) return;
    return this.persist(
      meds.map((m, i) => ({ ...m, sortOrder: i + 1 })),
      this.data.configVersion
    );
  },
  beginDrag(e) {
    if (this.data.saving || this.data.category !== 'all' || this.data.query.trim() || this.meds.length < 2)
      return;
    const id = e.currentTarget.dataset.id;
    const drag = (this.drag = {
      id,
      start: e.touches[0].clientY,
      from: this.meds.findIndex((m) => m.id === id)
    });
    wx.createSelectorQuery()
      .in(this)
      .selectAll('.medicine')
      .boundingClientRect((rects) => {
        if (this.drag !== drag || rects.length !== this.meds.length) return;
        drag.rects = rects;
        drag.to = drag.from;
        this.setData({ dragId: id, dragY: 0 });
        wx.vibrateShort({ type: 'light' });
      })
      .exec();
  },
  moveDrag(e) {
    const d = this.drag;
    if (!d || !d.rects) return;
    const dragY = e.touches[0].clientY - d.start;
    const center = d.rects[d.from].top + d.rects[d.from].height / 2 + dragY;
    const to = d.rects.findIndex((rect) => center < rect.bottom);
    d.to = to < 0 ? d.rects.length - 1 : to;
    this.setData({ dragY, dropIndex: d.to });
  },
  endDrag() {
    const d = this.drag;
    this.cancelDrag();
    if (d && d.rects && d.from !== d.to) return this.saveOrder(move(this.rawMeds, d.from, d.to));
  },
  cancelDrag() {
    if (!this.drag) return;
    this.drag = null;
    this.suppressTapUntil = Date.now() + 320;
    this.setData({ dragId: '', dragY: 0, dropIndex: -1 });
  },
  async persist(medications, expectedVersion) {
    if (this.data.saving) return;
    this.request = (this.request || 0) + 1;
    this.setData({ saving: true });
    try {
      const res = await api.updateConfig({ familyCode: this.data.familyCode, expectedVersion, medications });
      if (!this.closed) this.applyData({ configUpdatedBy: 'family', ...res });
    } catch (err) {
      if (this.closed) return;
      wx.showToast({ title: err.message || '保存失败', icon: 'none' });
      await this.loadPlan();
    } finally {
      if (!this.closed) this.setData({ saving: false });
    }
  },
  applyData(res, familyCode = this.data.familyCode) {
    this.cancelDrag();
    this.rawMeds = (res.medications || []).slice().sort((a, b) => a.sortOrder - b.sortOrder);
    this.meds = this.rawMeds.map((m) => describe(m, res.slotConfigs || []));
    this.spellings = new Map();
    const pending = api.pendingPlan(res);
    renderChanges(this, {
      ready: true,
      familyCode,
      configVersion: res.configVersion || 0,
      syncLabel: pending ? '已保存，待 App 同步' : '',
      error: '',
      ...this.filteredFields(this.data.query, this.data.category)
    });
  },
  async loadPlan() {
    const request = (this.request = (this.request || 0) + 1);
    if (this.data.error) this.setData({ error: '' });
    try {
      const res = await api.getDashboard(this.data.familyCode, fmt.getTodayIso());
      if (request === this.request && !this.closed && !this.drag) this.applyData(res);
    } catch (err) {
      if (request !== this.request || this.closed) return;
      if (this.data.ready) wx.showToast({ title: '刷新失败，仍显示上次方案', icon: 'none' });
      else this.setData({ error: err.message || '未能加载方案' });
    }
  },
  onUnload() {
    this.closed = true;
  }
});
