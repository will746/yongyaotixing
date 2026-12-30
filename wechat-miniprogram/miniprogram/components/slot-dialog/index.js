const schedule = require('../../utils/schedule');
const fmt = require('../../utils/format');
const slotIcon = require('../../utils/slotIcon');
const pad = (value) => String(value).padStart(2, '0');
Component({
  properties: {
    config: { type: Object, value: null, observer: 'reset' },
    slots: Array,
    editing: Boolean,
    busy: Boolean
  },
  data: {
    hours: Array.from({ length: 24 }, (_, i) => pad(i)),
    minutes: Array.from({ length: 60 }, (_, i) => pad(i)),
    options: [15, 30, 60],
    leads: Array.from({ length: 60 }, (_, i) => i + 1 + ' 分钟'),
    modes: [
      { key: 'FULL_SCREEN', title: '全屏提醒', hint: '亮屏＋响铃' },
      { key: 'ALARM', title: '闹钟提醒', hint: '响铃和弹窗' }
    ],
    draft: null,
    warning: '',
    rolling: false,
    customOpen: false
  },
  methods: {
    reset(slot) {
      if (!slot) return;
      this.manual = !!slot.label && slot.label !== schedule.labelAt(slot.hour);
      this.update({
        ...slot,
        label: slot.label || schedule.labelAt(slot.hour),
        earlyReminderEnabled: slot.earlyReminderEnabled !== false,
        earlyReminderMinutes: schedule.lead(slot),
        reminderType: slot.reminderType === 'ALARM' ? 'ALARM' : 'FULL_SCREEN'
      });
    },
    update(fields) {
      const draft = { ...this.data.draft, ...fields };
      const autoLabel = schedule.labelAt(draft.hour);
      const label = (draft.label || '').trim() || autoLabel;
      this.setData({
        draft, autoLabel,
        preview: fmt.formatSlotTime(draft) + ' ' + label,
        icon: slotIcon({ ...draft, label }),
        leadText: draft.earlyReminderMinutes === 60 ? '1 小时' : draft.earlyReminderMinutes + ' 分钟',
        start: schedule.startLabel(draft), warning: ''
      });
    },
    beginRoll() {
      this.setData({ rolling: true });
    },
    endRoll() {
      this.setData({ rolling: false });
    },
    time(e) {
      const [hour, minute] = e.detail.value;
      this.update({ hour, minute, label: this.manual ? this.data.draft.label : schedule.labelAt(hour) });
    },
    rename(e) {
      this.manual = !!e.detail.value.trim();
      this.update({ label: e.detail.value });
    },
    mode(e) {
      this.update({ reminderType: e.currentTarget.dataset.mode });
    },
    early(e) {
      this.update({ earlyReminderEnabled: e.detail.value });
    },
    lead(e) {
      this.update({ earlyReminderMinutes: Number(e.currentTarget.dataset.value) });
    },
    openCustom() {
      const minutes = this.data.draft.earlyReminderMinutes;
      this.setData({ customOpen: true, customMinutes: minutes, customStart: this.data.start });
    },
    previewLead(e) {
      const minutes = e.detail.value[0] + 1;
      this.setData({
        customMinutes: minutes,
        customStart: schedule.startLabel({ ...this.data.draft, earlyReminderMinutes: minutes })
      });
    },
    cancelCustom() {
      this.setData({ customOpen: false, rolling: false });
    },
    confirmCustom() {
      if (this.data.rolling) return;
      this.update({ earlyReminderMinutes: this.data.customMinutes });
      this.cancelCustom();
    },
    close() {
      if (!this.data.busy) this.triggerEvent('close');
    },
    remove() {
      if (!this.data.busy) this.triggerEvent('remove');
    },
    save() {
      if (this.data.busy || this.data.rolling || this.data.customOpen) return;
      const slot = { ...this.data.draft };
      slot.label = (slot.label || '').trim() || schedule.labelAt(slot.hour);
      const other = schedule.conflict(slot, this.data.slots);
      if (other) return this.setData({ warning: schedule.conflictText(slot, other) });
      this.triggerEvent('save', slot);
    }
  }
});
