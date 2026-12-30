const fmt = require('./format');
const presets = [
  { label: '早晨', hour: 9, minute: 0, from: 360, to: 659, exclude: /起床|空腹/ },
  { label: '中午', hour: 13, minute: 30, from: 660, to: 959 },
  { label: '晚上', hour: 20, minute: 30, from: 1020, to: 1305, exclude: /睡前/ }
];

function labelAt(hour) {
  return hour < 5 || hour > 20
    ? '睡前'
    : hour < 10
      ? '早晨'
      : hour < 14
        ? '中午'
        : hour < 17
          ? '下午'
          : '晚上';
}

function minutes(s) {
  return s.hour * 60 + (s.minute || 0);
}
function sorted(slots) {
  return slots.slice().sort((a, b) => minutes(a) - minutes(b));
}
function lead(s) {
  const n = Number(s.earlyReminderMinutes);
  return Number.isInteger(n) && n >= 1 && n <= 60 ? n : 30;
}
function start(s) {
  const early = s.earlyReminderEnabled !== false && s.reminderEnabled !== false && s.reminderType !== 'OFF';
  return minutes(s) - (early ? lead(s) : 0);
}
function startLabel(s) {
  const n = start(s);
  const time = (n + 1440) % 1440;
  return (n < 0 ? '前一天 ' : '') + fmt.formatSlotTime({ hour: Math.floor(time / 60), minute: time % 60 });
}

// Android SlotConfig 使用闭区间，前一天开始提醒时也要检查另一端的时段。
function conflict(slot, slots) {
  const from = start(slot),
    to = minutes(slot);
  return slots.find(
    (s) =>
      s.code !== slot.code &&
      [0, 1440, -1440].some((offset) => from <= minutes(s) + offset && start(s) + offset <= to)
  );
}
function conflictText(slot, other) {
  const range = (s) => (start(s) === minutes(s) ? '' : startLabel(s) + '–') + fmt.formatSlotTime(s);
  return range(slot) + ' 与「' + other.label + '」' + range(other) + ' 重叠，请调整时间或提前提醒';
}
function createSlot({ hour, minute, label }) {
  return {
    code: fmt.generateId('slot'),
    hour,
    minute,
    label: label || labelAt(hour),
    reminderType: 'FULL_SCREEN',
    earlyReminderEnabled: true,
    earlyReminderMinutes: 30
  };
}
// 与 SlotConfig.suggestInitialTime 的候选顺序及跨日冲突规则一致。
function suggestSlot(slots) {
  const slot = createSlot({ hour: 9, minute: 0 });
  const at = total => {
    const hour = Math.floor(total / 60);
    return { ...slot, hour, minute: total % 60, label: labelAt(hour) };
  };
  for (const total of [540, 810, 1230, 420, 660, 930, 1080, 1320, 600, 990, 1290, 360, 480, 720, 870, 1140, 1380]) {
    const candidate = at(total);
    if (!conflict(candidate, slots)) return candidate;
  }
  for (const step of [30, 15, 1]) {
    for (let total = 0; total < 1440; total += step) {
      const candidate = at(total);
      if (!conflict(candidate, slots)) return candidate;
    }
  }
  return slot;
}

function recommend(count, slots) {
  const wanted = count === 1 ? [0] : count === 2 ? [0, 2] : [0, 1, 2];
  const pool = sorted(slots),
    selected = [];
  for (const index of wanted) {
    const preset = presets[index];
    const distance = (s) => Math.abs(minutes(s) - minutes(preset));
    const candidates = pool.filter((s) => !selected.includes(s.code));
    let slot =
      candidates.find((s) => distance(s) === 0) ||
      candidates
        .filter(
          (s) =>
            minutes(s) >= preset.from &&
            minutes(s) <= preset.to &&
            !(preset.exclude && preset.exclude.test(s.label))
        )
        .sort((a, b) => distance(a) - distance(b))[0];
    if (!slot) {
      slot = createSlot(preset);
      const other = conflict(slot, pool);
      if (other) return { error: conflictText(slot, other) };
      pool.push(slot);
    }
    selected.push(slot.code);
  }
  return { slots: sorted(pool), selected };
}

function removeSlot(code, slots, meds) {
  const slotConfigs = sorted(slots.filter((s) => s.code !== code));
  const medications = meds.map((m) => {
    if (!m.slots || !m.slots.includes(code)) return m;
    const remaining = m.slots.filter((c) => c !== code);
    if (!remaining.length && slotConfigs.length) remaining.push(slotConfigs[0].code);
    return { ...m, slots: remaining };
  });
  return { slotConfigs, medications };
}

module.exports = {
  labelAt,
  minutes,
  sorted,
  lead,
  start,
  startLabel,
  conflict,
  conflictText,
  createSlot,
  suggestSlot,
  recommend,
  removeSlot
};
