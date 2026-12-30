const fmt = require('./format');
const packages = require('./packages');
const schedule = require('./schedule');

function describe(m, slots) {
  const enabled = m.enabled !== false;
  const ordered = schedule.sorted(slots);
  const codes = m.slots && m.slots.length ? m.slots : ordered.slice(0, 1).map((s) => s.code);
  const times = ordered
    .filter((s) => codes.includes(s.code))
    .map((s) => ({
      code: s.code,
      time: fmt.formatSlotTime(s),
      label: s.label || '自定义'
    }));
  const freqText = fmt.formatWeekdays(m.weekdays);
  const color = enabled ? packages.safeColor(m.color) : '#7A7D86';
  return {
    ...m,
    enabled,
    group: !enabled ? 'paused' : m.isConditional ? 'optional' : 'regular',
    iconSrc: packages.icon(m.packageType, color),
    tint: color + '19',
    dosageText: fmt.formatDosage(m),
    freqText,
    times,
    weekly: freqText === '每天' ? '' : '每周' + freqText.replace(/周/g, '') + '服用',
    slotLabels: times.map((s) => s.time).join('  ·  ') || '未分配时段'
  };
}

// pinyin-pro 3.29.5 (MIT)，来自 npm 分发包 dist/index.js，许可见 vendor/pinyin-pro.LICENSE。
// 仅在拼音搜索时载入本地拼音词典，避免首页启动时初始化。
function spelling(m) {
  const { pinyin } = require('./vendor/pinyin-pro');
  const parts = pinyin(m.name, { toneType: 'none', type: 'array' });
  return {
    full: parts.join('').toLowerCase(),
    initials: parts
      .map((s) => s[0])
      .join('')
      .toLowerCase()
  };
}

function move(items, from, to) {
  const next = items.slice();
  next.splice(to, 0, next.splice(from, 1)[0]);
  return next;
}

module.exports = { describe, spelling, move };
