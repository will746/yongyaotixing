const api = require('../../utils/api');
const fmt = require('../../utils/format');
const { describe } = require('../../utils/plan');
Page({
  data: { med: null, error: '' },
  async onLoad(options) {
    this.id = decodeURIComponent(options.id || '');
    const channel = this.getOpenerEventChannel();
    if (channel && channel.on)
      channel.on('med', (med) => {
        if (med.id === this.id) this.setData({ med });
      });
    const family = await getApp().requireFamily();
    if (!family || this.data.med) return;
    try {
      const data = await api.getDashboard(family.familyCode, fmt.getTodayIso());
      const m = data.medications.find((item) => item.id === this.id);
      if (!m) throw new Error('未找到该药品');
      this.setData({ med: describe(m, data.slotConfigs) });
    } catch (err) {
      this.setData({ error: err.message || '加载失败' });
    }
  }
});
