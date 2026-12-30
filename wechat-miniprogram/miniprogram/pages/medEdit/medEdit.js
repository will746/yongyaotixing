const api = require('../../utils/api');
const fmt = require('../../utils/format');
const pkg = require('../../utils/packages');
const schedule = require('../../utils/schedule');
const slotIcon = require('../../utils/slotIcon');

const defaults = [
  '高血压',
  '糖尿病',
  '心脏病',
  '心脑血管',
  '基础疾病',
  '胃肠消化',
  '骨骼关节',
  '呼吸系统',
  '维生素'
];
const splitCategories = (text) =>
  (text || '')
    .split(/[、，,]/)
    .map((s) => s.trim())
    .filter(Boolean);
const unique = (list) => Array.from(new Set(list));
const toggle = (values, v) => (values.includes(v) ? values.filter((k) => k !== v) : values.concat(v));
const choices = (list, selected) => list.map((value) => ({ value, checked: selected.includes(value) }));
function artwork(packageType, color) {
  return {
    packageType,
    color,
    preview: pkg.icon(packageType, color),
    packages: pkg.types.map(([key, label]) => ({
      key,
      label,
      icon: pkg.icon(key, color),
      selected: key === pkg.key(packageType)
    }))
  };
}
function timing(slots, selected) {
  const slotChoices = schedule
    .sorted(slots)
    .map((s) => ({
      code: s.code,
      label: s.label || schedule.labelAt(s.hour),
      icon: slotIcon(s),
      timeText: fmt.formatSlotTime(s),
      checked: selected.includes(s.code)
    }));
  const chosen = slotChoices.filter((s) => s.checked);
  return {
    selectedSlots: chosen.map((s) => s.code),
    slotChoices,
    previewTimes: chosen.map((s) => s.label + '(' + s.timeText + ')').join(' · '),
    // 与 Android 一致，自定义时段也按实际选中数高亮频次。
    preset: chosen.length <= 3 ? chosen.length : 0
  };
}

Page({
  data: {
    ready: false,
    error: '',
    saving: false,
    showCategories: false,
    medId: '',
    isEdit: false,
    familyCode: '',
    configVersion: null,
    weekLabels: fmt.WEEKDAY_ITEMS.map((w) => w.label),
    units: fmt.DOSAGE_UNITS,
    unitIndex: 0,
    colors: pkg.colors,
    frequencies: ['一天一次', '一天两次', '一天三次'],
    selectedSlots: [],
    slotChoices: [],
    dialog: null,
    customDays: false,
    selectedWeekdays: [],
    weekdayChoices: [],
    categories: [],
    categoryChoices: [],
    name: '',
    purpose: '',
    manufacturer: '',
    notes: '',
    pauseReason: '',
    dosageValue: '1',
    isConditional: false,
    enabled: true
  },
  async onLoad(options) {
    const family = await getApp().requireFamily();
    if (!family || this.closed) return;
    const medId = options && options.id ? decodeURIComponent(options.id) : '';
    wx.setNavigationBarTitle({ title: medId ? '编辑服药方案' : '添加新药品' });
    this.setData({ familyCode: family.familyCode, medId, isEdit: !!medId });
    await this.loadData();
  },
  onUnload() {
    this.closed = true;
  },
  async loadData() {
    if (this.data.error) this.setData({ error: '' });
    try {
      const res = await api.getDashboard(this.data.familyCode, fmt.getTodayIso());
      if (this.closed) return;
      this.savedSlots = schedule.sorted(res.slotConfigs || []);
      this.pool = this.savedSlots;
      this.allMeds = res.medications || [];
      const m = this.allMeds.find((item) => item.id === this.data.medId) || {};
      if (this.data.isEdit && !m.id) throw new Error('未找到该药品，请返回刷新');
      const units = unique(fmt.DOSAGE_UNITS.concat(m.dosageUnit || '片'));
      const selected = unique(splitCategories(m.category || defaults[0]));
      const categories = unique(defaults.concat(...this.allMeds.map((m) => splitCategories(m.category))));
      const days = m.weekdays && m.weekdays.length ? m.weekdays.map(Number) : [1, 2, 3, 4, 5, 6, 7];
      let codes = (m.slots || []).filter((code) => this.pool.some((s) => s.code === code));
      if (!codes.length && m.id && this.pool.length) codes = [this.pool[0].code];
      if (!codes.length) {
        const result = schedule.recommend(1, this.pool);
        if (result.error) wx.showToast({ title: result.error, icon: 'none' });
        else {
          this.pool = result.slots;
          codes = result.selected;
        }
      }
      this.setData({
        ready: true,
        configVersion: res.configVersion || 0,
        name: m.name || '',
        purpose: m.purpose || '',
        notes: m.notes || '',
        manufacturer: m.manufacturer || '',
        dosageValue: String(m.dosageValue || 1),
        units,
        unitIndex: units.indexOf(m.dosageUnit || '片'),
        isConditional: !!m.isConditional,
        enabled: m.enabled !== false,
        pauseReason: m.pauseReason || '',
        ...artwork(m.packageType || 'large_box', pkg.safeColor(m.color)),
        ...timing(this.pool, codes),
        customDays: days.length < 7,
        selectedWeekdays: days,
        weekdayChoices: choices([1, 2, 3, 4, 5, 6, 7], days),
        categories,
        categoryChoices: choices(categories, selected)
      });
    } catch (err) {
      if (!this.closed) this.setData({ error: err.message || '加载失败' });
    }
  },
  onFieldInput(e) {
    this.setData({ [e.currentTarget.dataset.field]: e.detail.value });
  },
  stepDose(e) {
    const current = Number(this.data.dosageValue) || 1;
    const next = Number(e.currentTarget.dataset.step) > 0 ? current + 1 : current > 1 ? current - 1 : 0.5;
    this.setData({ dosageValue: String(Number(next.toFixed(6))) });
  },
  chooseUnit(e) {
    this.setData({ unitIndex: Number(e.currentTarget.dataset.index) });
  },
  chooseMode(e) {
    this.setData({ isConditional: e.currentTarget.dataset.mode === 'optional' });
  },
  choosePreset(e) {
    const result = schedule.recommend(Number(e.currentTarget.dataset.count), this.pool);
    if (result.error) return wx.showToast({ title: result.error, icon: 'none' });
    this.pool = result.slots;
    this.setData(timing(this.pool, result.selected));
  },
  toggleSlot(e) {
    this.setData(timing(this.pool, toggle(this.data.selectedSlots, e.currentTarget.dataset.code)));
  },
  addSlot() {
    this.setData({ dialog: schedule.suggestSlot(this.pool), otherSlots: this.pool });
  },
  closeDialog() {
    this.setData({ dialog: null });
  },
  saveSlot(e) {
    const slot = e.detail;
    const other = schedule.conflict(slot, this.pool);
    if (other) return wx.showToast({ title: schedule.conflictText(slot, other), icon: 'none' });
    this.pool = schedule.sorted(this.pool.concat(slot));
    this.setData({ dialog: null, ...timing(this.pool, this.data.selectedSlots.concat(slot.code)) });
  },
  chooseCycle(e) {
    const customDays = e.currentTarget.dataset.mode === 'custom';
    const days = customDays ? this.data.selectedWeekdays : [1, 2, 3, 4, 5, 6, 7];
    this.setData({
      customDays,
      selectedWeekdays: days,
      weekdayChoices: choices([1, 2, 3, 4, 5, 6, 7], days)
    });
  },
  toggleDay(e) {
    const days = toggle(this.data.selectedWeekdays, Number(e.currentTarget.dataset.day)).sort();
    this.setData({ selectedWeekdays: days, weekdayChoices: choices([1, 2, 3, 4, 5, 6, 7], days) });
  },
  chooseColor(e) {
    this.setData(artwork(this.data.packageType, e.currentTarget.dataset.color));
  },
  chooseShape(e) {
    this.setData(artwork(e.currentTarget.dataset.shape, this.data.color));
  },
  toggleCategory(e) {
    const list = this.data.categoryChoices.map((c) =>
      c.value === e.currentTarget.dataset.value ? { ...c, checked: !c.checked } : c
    );
    if (list.some((c) => c.checked)) this.setData({ categoryChoices: list });
    else wx.showToast({ title: '请保留一个分类', icon: 'none' });
  },
  moreCategories() {
    this.setData({
      showCategories: true,
      more: unique(this.data.categories.concat(fmt.CATEGORIES)),
      newCategory: ''
    });
  },
  closeCategories() {
    this.setData({ showCategories: false });
  },
  addCategory(e) {
    const extra = splitCategories(e.currentTarget.dataset.value || this.data.newCategory);
    if (!extra.length) return;
    const selected = this.data.categoryChoices.filter((c) => c.checked).map((c) => c.value);
    const categories = unique(this.data.categories.concat(extra));
    this.setData({
      categories,
      categoryChoices: choices(categories, selected.concat(extra)),
      showCategories: false
    });
  },
  restore() {
    this.setData({ enabled: true, pauseReason: '' });
  },
  noop() {},
  async onSave() {
    const d = this.data;
    if (d.saving || !d.ready) return;
    const name = d.name.trim();
    const dose = Number(d.dosageValue);
    const error = !name
      ? '请填写药品名称'
      : !Number.isFinite(dose) || dose <= 0
        ? '请输入正确的每次剂量'
        : !d.selectedSlots.length
          ? '请至少选择一个服药时段'
          : !d.selectedWeekdays.length
            ? '请至少选择一个服药日'
            : '';
    if (error) return wx.showToast({ title: error, icon: 'none' });
    const existing = this.allMeds.find((m) => m.id === d.medId);
    const medication = {
      ...existing,
      id: existing ? existing.id : fmt.generateId('med'),
      name,
      category: d.categoryChoices
        .filter((c) => c.checked)
        .map((c) => c.value)
        .join('、'),
      dosageValue: dose,
      dosageUnit: d.units[d.unitIndex],
      packageType: d.packageType,
      color: d.color,
      isConditional: d.isConditional,
      enabled: d.enabled,
      pauseReason: d.enabled ? '' : d.pauseReason.trim(),
      slots: d.selectedSlots,
      weekdays: d.selectedWeekdays.length === 7 ? null : d.selectedWeekdays,
      purpose: d.purpose.trim(),
      manufacturer: d.manufacturer.trim(),
      notes: d.notes.trim(),
      sortOrder: existing
        ? existing.sortOrder
        : 1 + Math.max(0, ...this.allMeds.map((m) => Number(m.sortOrder) || 0))
    };
    const medications = existing
      ? this.allMeds.map((m) => (m.id === existing.id ? medication : m))
      : this.allMeds.concat(medication);
    const slotConfigs = this.pool.filter(
      (s) => this.savedSlots.some((saved) => saved.code === s.code) || d.selectedSlots.includes(s.code)
    );
    this.setData({ saving: true });
    try {
      const res = await api.updateConfig({
        familyCode: d.familyCode,
        expectedVersion: d.configVersion,
        slotConfigs,
        medications
      });
      if (this.closed) return;
      wx.showToast({ title: res && res.unchanged ? '方案未变化' : '已保存，待 App 同步', icon: 'none' });
      wx.navigateBack({ fail: () => this.setData({ saving: false }) });
    } catch (err) {
      if (this.closed) return;
      this.setData({ saving: false });
      wx.showToast({ title: err.message || '保存失败', icon: 'none' });
    }
  }
});
