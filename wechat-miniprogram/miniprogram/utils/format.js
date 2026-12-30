const CATEGORIES = [
  '高血压', '糖尿病', '心脏病', '高血脂', '胃肠消化', '维生素',
  '心脑血管', '类风湿性关节炎', '甲状腺疾病', '痛风及高尿酸',
  '骨骼关节', '慢性支气管炎', '哮喘与呼吸', '慢性肾病',
  '肝胆护肝', '神经与睡眠', '皮肤过敏', '眼科用药',
  '妇科内分泌', '感冒发烧', '止痛消炎', '基础疾病'
];

const DOSAGE_UNITS = ['片', '粒', '颗', '袋', '瓶', '支', '毫升', '包', '克', '丸', '滴', '喷', 'mg'];

const WEEKDAY_ITEMS = [
  { day: 1, label: '一' },
  { day: 2, label: '二' },
  { day: 3, label: '三' },
  { day: 4, label: '四' },
  { day: 5, label: '五' },
  { day: 6, label: '六' },
  { day: 7, label: '日' }
];

function svgDataUri(svg) {
  return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`;
}

function slotSun(gray) {
  return svgDataUri(
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 44 34" fill="none" stroke-linecap="round">' +
      '<path d="M5 18l-2-1m8-6L9 8m13-1V4m11 7 2-3m4 10 2-1" stroke="' + (gray ? '#9CA4B0' : '#EEA83A') + '" stroke-width="1.8"/>' +
      '<path d="M8 29v-4a14 14 0 1 1 28 0v4z" fill="' + (gray ? '#D3D8DF' : '#FFD571') + '" stroke="' + (gray ? '#ABB4C0' : '#FFBD43') + '" stroke-width=".9"/>' +
      '<path d="M11 21q2-6 8-7" stroke="' + (gray ? '#F5F6F8' : '#FFF1C3') + '" stroke-width="2"/>' +
      '<path d="M14 21q1.8-3.6 3.6 0M26.4 21q1.8-3.6 3.6 0M18.8 23.9q3.2 4 6.4 0" stroke="' + (gray ? '#515B6A' : '#754922') + '" stroke-width="1.85"/>' +
      '<path d="M12 23.7h2m16 0h2" stroke="' + (gray ? '#A5ACB7' : '#FA9874') + '" stroke-width="2.5"/>' +
      '<path d="M6 29h32" stroke="' + (gray ? '#9CA4B0' : '#EFB246') + '" stroke-width="1.3"/>' +
    '</svg>'
  );
}

// 与 Android App ic_launcher_foreground 同款 3D 斜向双色胶囊
const ICONS = {
  capsuleLogo: svgDataUri(
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">' +
      '<defs>' +
        '<linearGradient id="r" x1="0" y1="0" x2="0" y2="1">' +
          '<stop offset="0" stop-color="#FF8585"/><stop offset="0.35" stop-color="#F44343"/><stop offset="1" stop-color="#B91C1C"/>' +
        '</linearGradient>' +
        '<linearGradient id="b" x1="0" y1="0" x2="0" y2="1">' +
          '<stop offset="0" stop-color="#7CC2FF"/><stop offset="0.35" stop-color="#2E93FF"/><stop offset="1" stop-color="#0B4DB5"/>' +
        '</linearGradient>' +
      '</defs>' +
      '<g transform="translate(54 54) scale(1.48) translate(-54 -54)">' +
        '<g transform="translate(2 5) rotate(-42 54 54)">' +
          '<rect x="28" y="40" width="52" height="28" rx="14" fill="#0F172A" fill-opacity="0.10"/>' +
        '</g>' +
        '<g transform="rotate(-42 54 54)">' +
          '<path fill="url(#r)" d="M54,41.5 L40.5,41.5 A12.5,12.5 0 0 0 40.5,66.5 L54,66.5 Z"/>' +
          '<path fill="url(#b)" d="M53.5,41 L67.5,41 A13,13 0 0 1 67.5,67 L53.5,67 Z"/>' +
          '<rect x="38" y="44" width="30" height="3.2" rx="1.6" fill="#FFFFFF" fill-opacity="0.45"/>' +
          '<circle cx="71.5" cy="47.5" r="1.8" fill="#FFFFFF" fill-opacity="0.58"/>' +
        '</g>' +
      '</g>' +
    '</svg>'
  ),
  bell: svgDataUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="#1677FF"><path d="M5 10a7 7 0 0 1 14 0v5l2 3H3l2-3zM9 19h6a3 3 0 0 1-6 0"/></svg>'),
  edit: svgDataUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="#1E222A"><path d="M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04a1 1 0 0 0 0-1.41l-2.34-2.34a1 1 0 0 0-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z"/></svg>'),
  remove: svgDataUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="#1E222A"><path d="M6 19a2 2 0 0 0 2 2h8a2 2 0 0 0 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14z"/></svg>'),
  forward: svgDataUri('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#FFF" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 12h16m-8-8 8 8-8 8"/></svg>'),
  refresh: svgDataUri(
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#4B5563" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">' +
      '<path d="M21 12a9 9 0 1 1-2.64-6.36"/><polyline points="21 3 21 9 15 9"/>' +
    '</svg>'
  ),
  calendar: svgDataUri(
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#4B5563" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">' +
      '<rect x="3" y="4" width="18" height="18" rx="3"/><line x1="16" y1="2" x2="16" y2="6"/><line x1="8" y1="2" x2="8" y2="6"/><line x1="3" y1="10" x2="21" y2="10"/>' +
    '</svg>'
  ),
  link: svgDataUri(
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#4B5563" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">' +
      '<path d="M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71"/>' +
      '<path d="M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71"/>' +
    '</svg>'
  ),
  checkGreen: svgDataUri(
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24">' +
      '<circle cx="12" cy="12" r="12" fill="#168060"/>' +
      '<path d="M6 12l4 4 8-8" fill="none" stroke="#FFF" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>' +
    '</svg>'
  ),
  slotSun: slotSun(false),
  slotSunGray: slotSun(true),
  planBlue: svgDataUri(
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#1677FF" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">' +
      '<line x1="8" y1="6" x2="21" y2="6"/><line x1="8" y1="12" x2="21" y2="12"/><line x1="8" y1="18" x2="21" y2="18"/>' +
      '<circle cx="4" cy="6" r="1" fill="#1677FF"/><circle cx="4" cy="12" r="1" fill="#1677FF"/><circle cx="4" cy="18" r="1" fill="#1677FF"/>' +
    '</svg>'
  ),
  syncBlue: svgDataUri(
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#1677FF" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">' +
      '<path d="M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71"/>' +
      '<path d="M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71"/>' +
    '</svg>'
  )
};

const getPackageIcon = require('./packages').icon;

function getTodayIso(nowMs) {
  const d = nowMs ? new Date(nowMs) : new Date();
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

function getClockNow(nowMs) {
  const d = nowMs ? new Date(nowMs) : new Date();
  const hh = String(d.getHours()).padStart(2, '0');
  const mm = String(d.getMinutes()).padStart(2, '0');
  const weekNames = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'];
  return {
    timeStr: `${hh}:${mm}`,
    dateStr: `${d.getMonth() + 1}月${d.getDate()}日 ${weekNames[d.getDay()]}`
  };
}

function formatSlotTime(slot) {
  const h = String(slot.hour || 0).padStart(2, '0');
  const m = String(slot.minute || 0).padStart(2, '0');
  return `${h}:${m}`;
}

function formatDosage(med) {
  const v = Number(med.dosageValue) || 1;
  return `${v}${med.dosageUnit || '片'}`;
}

function formatRelativeTime(ts) {
  const num = Number(ts) || 0;
  if (num <= 0) return '尚未同步';
  const diffSec = Math.floor((Date.now() - num) / 1000);
  if (diffSec < 60) return '刚刚';
  if (diffSec < 3600) return `${Math.floor(diffSec / 60)} 分钟前`;
  if (diffSec < 86400) return `${Math.floor(diffSec / 3600)} 小时前`;
  const d = new Date(num);
  const mm = String(d.getMonth() + 1).padStart(2, '0');
  const dd = String(d.getDate()).padStart(2, '0');
  const hh = String(d.getHours()).padStart(2, '0');
  const mi = String(d.getMinutes()).padStart(2, '0');
  return `${mm}-${dd} ${hh}:${mi}`;
}

function extractSixDigitCode(text) {
  // 只接受六位数字或 App 的分享文案，避免把电话、日期等数字误当成绑定码。
  const match = String(text || '').trim().match(/^(?:(?:用药提醒)?绑定码\s*[：:]\s*)?(\d{3})\s?(\d{3})(?:[（(][^）)]*[）)].*)?$/);
  return match ? match[1] + match[2] : '';
}

function isMedDueOn(med, dateIso) {
  if (!med || med.enabled === false) return false;
  const days = Array.isArray(med.weekdays)
    ? med.weekdays.map(Number).filter((n) => n >= 1 && n <= 7)
    : [];
  if (days.length === 0) return true;
  const parts = String(dateIso || '').split('-').map(Number);
  if (parts.length !== 3) return false;
  const dt = new Date(parts[0], parts[1] - 1, parts[2]);
  const jsDay = dt.getDay();
  const isoDay = ((jsDay + 6) % 7) + 1;
  return days.indexOf(isoDay) >= 0;
}

function formatWeekdays(weekdays) {
  const days = Array.isArray(weekdays)
    ? weekdays.map(Number).filter((n) => n >= 1 && n <= 7)
    : [];
  if (days.length === 0 || days.length === 7) return '每天';
  const map = { 1: '周一', 2: '周二', 3: '周三', 4: '周四', 5: '周五', 6: '周六', 7: '周日' };
  return days.sort((a, b) => a - b).map((d) => map[d]).join('、');
}

/**
 * 与 Android HistoryScreen.parseMedicationSummaryItems 保持一致：
 * 剥离重复时段前缀，拆分为清晰的药品名数组。
 */
function parseMedicationSummaryItems(summary) {
  const raw = String(summary || '').trim();
  if (!raw) return [];
  const stripped = raw
    .replace(/^[^·]+\(\d{2}:\d{2}\)\s*·\s*/, '')
    .replace(/^[^·]+按情况加服\s*·\s*/, '')
    .trim();
  if (!stripped) return [];
  const parts = stripped
    .split(/[→·、\n]+/)
    .map((s) => s.trim())
    .filter(Boolean);
  return parts.length > 0 ? parts : [stripped];
}

/**
 * 与 Android CalendarMonthCanvas 一致：周日为首列（日 一 二 三 四 五 六）
 */
function buildMonthCalendar(year, month, logDateSet, todayIso, selectedIso) {
  const first = new Date(year, month - 1, 1);
  const startOffset = first.getDay(); // 0=周日 .. 6=周六
  const daysInMonth = new Date(year, month, 0).getDate();
  const cells = [];

  for (let i = 0; i < startOffset; i += 1) {
    cells.push({ key: `e_${i}`, empty: true });
  }
  for (let d = 1; d <= daysInMonth; d += 1) {
    const iso = `${year}-${String(month).padStart(2, '0')}-${String(d).padStart(2, '0')}`;
    cells.push({
      key: iso,
      empty: false,
      day: d,
      iso,
      hasLog: logDateSet.has(iso),
      isToday: iso === todayIso,
      isSelected: iso === selectedIso
    });
  }

  const completedCount = cells.filter(cell => cell.hasLog).length;
  return { cells, daysInMonth, completedCount };
}

const AVATAR_TONES = ['tone-blue', 'tone-teal', 'tone-amber', 'tone-violet'];

function avatarCharOf(name) {
  const text = String(name || '').trim() || '家';
  return text.charAt(0);
}

function formatFamilyList(list, activeCode, fallbackName) {
  const source = Array.isArray(list) && list.length
    ? list
    : (activeCode ? [{ familyCode: activeCode, familyName: fallbackName || '家庭用药' }] : []);
  return source.map((item, idx) => {
    const name = String(item && item.familyName || '').trim() || '家庭用药';
    const syncAt = Number(item && item.lastAppSyncAt) || 0;
    return {
      familyCode: item.familyCode,
      familyName: name,
      avatarChar: avatarCharOf(name),
      avatarTone: AVATAR_TONES[idx % AVATAR_TONES.length],
      active: item.familyCode === activeCode,
      syncMeta: syncAt > 0
        ? formatRelativeTime(syncAt) + (item.lastAppDeviceName ? ' · ' + item.lastAppDeviceName : '')
        : '等待 App 同步'
    };
  });
}

function generateId(prefix) {
  return `${prefix}_${Date.now()}_${Math.floor(Math.random() * 1000)}`;
}

module.exports = {
  CATEGORIES,
  DOSAGE_UNITS,
  WEEKDAY_ITEMS,
  ICONS,
  AVATAR_TONES,
  avatarCharOf,
  formatFamilyList,
  getPackageIcon,
  getTodayIso,
  getClockNow,
  formatSlotTime,
  formatDosage,
  formatRelativeTime,
  extractSixDigitCode,
  isMedDueOn,
  formatWeekdays,
  parseMedicationSummaryItems,
  buildMonthCalendar,
  generateId
};
