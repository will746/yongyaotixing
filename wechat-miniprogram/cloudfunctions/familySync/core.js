'use strict';

const crypto = require('crypto');
const reset = require('./recordReset');

const SPACES_COLLECTION = 'family_spaces';
const DAILY_COLLECTION = 'family_daily_status';
const MAX_LOGS = 150;
const FAMILY_CODE_CHARS = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
const FAMILY_CODE_LEN = 8;
const PAIR_CODE_TTL_MS = 5 * 60 * 1000;
const DEFAULT_FAMILY_NAME = '家庭用药';

function normalizeFamilyCode(raw) {
  return String(raw || '')
    .trim()
    .toUpperCase()
    .replace(/[\s-]/g, '');
}

function normalizePairCode(raw) {
  const digits = String(raw || '').trim();
  return /^\d{6}$/.test(digits) ? digits : '';
}

function generatePairCode(randomFn = Math.random) {
  const num = 100000 + Math.floor(randomFn() * 900000);
  return String(Math.min(999999, Math.max(100000, num)));
}

function addOpenId(existingList, openId) {
  const set = new Set(Array.isArray(existingList) ? existingList.map(String).filter(Boolean) : []);
  const clean = String(openId || '').trim();
  if (clean) set.add(clean);
  return Array.from(set);
}

function removeOpenId(existingList, openId) {
  const clean = String(openId || '').trim();
  if (!clean) return Array.isArray(existingList) ? existingList : [];
  return (Array.isArray(existingList) ? existingList : []).map(String).filter((id) => id && id !== clean);
}

async function listSpacesByOpenId(store, openId) {
  const clean = String(openId || '').trim();
  if (!clean) return [];
  let list = [];
  if (typeof store.findSpacesByOpenId === 'function') {
    const res = await store.findSpacesByOpenId(clean);
    list = Array.isArray(res) ? res : [];
  } else if (typeof store.findSpaceByOpenId === 'function') {
    const found = await store.findSpaceByOpenId(clean);
    if (found && !found.ambiguous && found.familyCode) list = [found];
  }
  const seen = new Set();
  return list
    .filter((s) => s && s.familyCode && !seen.has(s.familyCode) && (seen.add(s.familyCode), true))
    .sort((a, b) => {
      const diff = (Number(a.createdAt) || 0) - (Number(b.createdAt) || 0);
      return diff !== 0 ? diff : String(a.familyCode).localeCompare(String(b.familyCode));
    });
}

function summarizeSpace(space) {
  return {
    familyCode: space.familyCode,
    familyName: space.familyName || DEFAULT_FAMILY_NAME,
    configVersion: Number(space.configVersion) || 0,
    lastAppSyncAt: Number(space.lastAppSyncAt) || 0,
    lastAppDeviceName: space.lastAppDeviceName || '',
  };
}

function generateFamilyCode(randomFn = Math.random) {
  let code = '';
  for (let i = 0; i < FAMILY_CODE_LEN; i += 1) {
    const idx = Math.floor(randomFn() * FAMILY_CODE_CHARS.length);
    code += FAMILY_CODE_CHARS[idx];
  }
  return code;
}

function formatTodayIso(nowMs) {
  const date = new Date(nowMs);
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, '0');
  const d = String(date.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

function sanitizeSlots(slots) {
  if (!Array.isArray(slots)) return [];
  return slots
    .filter((s) => s && typeof s === 'object' && String(s.code || '').trim())
    .map((s) => {
      const hour = Math.max(0, Math.min(23, Number(s.hour) || 0));
      const minute = Math.max(0, Math.min(59, Number(s.minute) || 0));
      const earlyRaw = Number(s.earlyReminderMinutes);
      const earlyMinutes = earlyRaw >= 1 && earlyRaw <= 60 ? Math.round(earlyRaw) : 30;
      const reminderType = s.reminderType === 'ALARM' ? 'ALARM' : 'FULL_SCREEN';
      return {
        code: String(s.code).trim(),
        label: String(s.label || '自定义').trim() || '自定义',
        hour,
        minute,
        reminderType,
        earlyReminderEnabled: s.earlyReminderEnabled !== false,
        earlyReminderMinutes: earlyMinutes,
      };
    })
    .sort((a, b) => a.hour * 60 + a.minute - (b.hour * 60 + b.minute));
}

function sanitizeMedications(medications) {
  if (!Array.isArray(medications)) return [];
  return medications
    .filter((m) => m && typeof m === 'object' && String(m.id || '').trim() && String(m.name || '').trim())
    .map((m, idx) => {
      const slots = Array.isArray(m.slots)
        ? m.slots.map((c) => String(c || '').trim()).filter(Boolean)
        : [];
      const weekdays = Array.isArray(m.weekdays)
        ? m.weekdays
            .map((d) => Number(d))
            .filter((d) => Number.isInteger(d) && d >= 1 && d <= 7)
            .filter((v, i, arr) => arr.indexOf(v) === i)
            .sort((a, b) => a - b)
        : null;
      const dosageValue = Number(m.dosageValue);
      const med = {
        id: String(m.id).trim(),
        name: String(m.name).trim(),
        category: String(m.category || '基础疾病').trim() || '基础疾病',
        packageType: String(m.packageType || 'small_box').trim() || 'small_box',
        dosageValue: Number.isFinite(dosageValue) && dosageValue > 0 ? dosageValue : 1,
        dosageUnit: String(m.dosageUnit || '片').trim() || '片',
        isConditional: Boolean(m.isConditional),
        slots,
        enabled: m.enabled !== false,
        sortOrder: Number(m.sortOrder) > 0 ? Math.round(Number(m.sortOrder)) : idx + 1,
        color: String(m.color || '#1677FF').trim() || '#1677FF',
      };
      if (m.purpose && String(m.purpose).trim()) med.purpose = String(m.purpose).trim();
      if (!med.enabled && m.pauseReason && String(m.pauseReason).trim()) {
        med.pauseReason = String(m.pauseReason).trim();
      }
      if (m.notes && String(m.notes).trim()) med.notes = String(m.notes).trim();
      if (m.manufacturer && String(m.manufacturer).trim()) {
        med.manufacturer = String(m.manufacturer).trim();
      }
      if (weekdays && weekdays.length > 0 && weekdays.length < 7) {
        med.weekdays = weekdays;
      }
      return med;
    })
    .sort((a, b) => a.sortOrder - b.sortOrder);
}

function computeConfigMd5(slots, medications) {
  return hashPlan(sanitizeSlots(slots), sanitizeMedications(medications));
}

function hashPlan(slots, medications) {
  const canonical = JSON.stringify({ slots, medications });
  return crypto.createHash('md5').update(canonical, 'utf8').digest('hex');
}

// 和两端编辑器保持同一规则。先校验原值，避免归一化时把错误剂量替换成 1。
function planError(slots, meds) {
  if (!Array.isArray(slots) || !Array.isArray(meds)) return '方案不完整，请刷新后重试';
  const codes = new Set();
  const windows = [];
  for (const slot of slots) {
    const code = String(slot && slot.code || '').trim();
    if (!code || codes.has(code)) return '服药时段缺失或重复';
    codes.add(code);
    const { hour, minute = 0, earlyReminderMinutes: lead = 30 } = slot;
    if (!Number.isInteger(hour) || hour < 0 || hour > 23 ||
        !Number.isInteger(minute) || minute < 0 || minute > 59 ||
        !Number.isInteger(lead) || lead < 1 || lead > 60) return '请检查服药时间和提前提醒分钟数';
    const end = hour * 60 + minute;
    windows.push({ start: end - (slot.earlyReminderEnabled === false ? 0 : lead), end });
  }
  windows.sort((a,b) => a.end - b.end);
  for (let i = 0; i < windows.length; i++) {
    const previous = i ? windows[i-1].end : windows[windows.length-1].end - 1440;
    if (windows[i].start <= previous) return '提醒时间重叠，请调整服药时间或提前提醒';
  }
  const ids = new Set();
  for (const med of meds) {
    const id = String(med && med.id || '').trim();
    if (!id || !String(med.name || '').trim() || ids.has(id)) return '药品信息缺失或重复';
    ids.add(id);
    if (med.dosageValue !== undefined && (!Number.isFinite(med.dosageValue) || med.dosageValue <= 0)) {
      return '请检查每次服用剂量';
    }
    if (med.slots !== undefined && (!Array.isArray(med.slots) ||
        new Set(med.slots).size !== med.slots.length || med.slots.some(code => !codes.has(code)))) {
      return '药品关联的服药时段无效，请刷新后重试';
    }
    if (med.weekdays != null && (!Array.isArray(med.weekdays) || !med.weekdays.length ||
        med.weekdays.some(d => !Number.isInteger(d) || d < 1 || d > 7))) return '请检查服药日期';
  }
  return '';
}

function mergeLogs(existingLogs, incomingLogs) {
  const byId = new Map();
  const listA = Array.isArray(existingLogs) ? existingLogs : [];
  const listB = Array.isArray(incomingLogs) ? incomingLogs : [];
  const completed = new Map(listA.filter(l => l && l.dayComplete).map(l => [l.id, l.timestamp]));
  for (const log of [...listA, ...listB]) {
    if (!log || typeof log !== 'object') continue;
    const id = String(log.id || '').trim();
    if (!id) continue;
    const ts = Number(log.timestamp) || 0;
    const prev = byId.get(id);
    if (!prev || ts >= (Number(prev.timestamp) || 0)) {
      byId.set(id, {
        id,
        dateIso: String(log.dateIso || '').trim(),
        timeStr: String(log.timeStr || '').trim(),
        slotCode: String(log.slotCode || '').trim(),
        slotLabel: String(log.slotLabel || '').trim(),
        totalCount: Number(log.totalCount) || 0,
        ...(log.hasPrnTaken ? { hasPrnTaken: true } : {}),
        ...(completed.get(id) === ts ? { dayComplete: true } : {}),
        summary: String(log.summary || '').trim(),
        timestamp: ts,
      });
    }
  }
  return Array.from(byId.values())
    .sort((a, b) => b.timestamp - a.timestamp)
    .slice(0, MAX_LOGS);
}

function mergeTodayDoses(existingDoses, incomingDoses, nowMs) {
  const merged = {};
  if (existingDoses && typeof existingDoses === 'object') {
    for (const [code, val] of Object.entries(existingDoses)) {
      if (val && typeof val === 'object') {
        merged[code] = {
          taken: Array.isArray(val.taken) ? val.taken.map(String) : [],
          skipped: Array.isArray(val.skipped) ? val.skipped.map(String) : [],
          updatedAt: Number(val.updatedAt) || 0,
        };
      }
    }
  }
  if (incomingDoses && typeof incomingDoses === 'object') {
    for (const [code, val] of Object.entries(incomingDoses)) {
      if (!val || typeof val !== 'object') continue;
      const updatedAt = Number(val.updatedAt) || nowMs;
      if (merged[code] && updatedAt < merged[code].updatedAt) continue;
      const taken = new Set(Array.isArray(val.taken) ? val.taken.map(String) : []);
      const skipped = new Set(Array.isArray(val.skipped) ? val.skipped.map(String) : []);
      merged[code] = {
        taken: [...taken].sort(),
        skipped: [...skipped].filter(id => !taken.has(id)).sort(),
        updatedAt,
      };
    }
  }
  return merged;
}

// Android 只上报打卡 ID 和本次同步的方案。保留首次同步到已服状态时的剂量，
// 之后改名、调量、停药或删除药品，均不回写已经打卡的明细。
function snapshotDay(payload, previous, doses, dateIso, paused) {
  if (!Array.isArray(payload.slotConfigs) || !Array.isArray(payload.medications)) return previous;
  const slots = sanitizeSlots(payload.slotConfigs);
  const meds = sanitizeMedications(payload.medications);
  const raw = new Map(payload.medications.filter(Boolean).map(m => [String(m.id), m]));
  const day = new Date(dateIso + 'T00:00:00Z').getUTCDay() || 7;
  const old = new Map((previous || []).map(slot => [slot.code, slot]));
  const result = [];
  for (const slot of slots.concat((previous || []).filter(s => !slots.some(next => next.code === s.code)))) {
    const dose = doses[slot.code] || {};
    const taken = new Set(dose.taken || []);
    const skipped = new Set(dose.skipped || []);
    const earlier = old.get(slot.code);
    const saved = new Map((earlier ? earlier.rows : []).filter(r => r.status === 'taken').map(r => [r.id, r]));
    const rows = [];
    const activeSlot = slots.includes(slot);
    for (const med of meds) {
      const linked = med.slots.length ? med.slots.includes(slot.code) : slot === slots[0];
      if (!activeSlot || !linked || !med.enabled || paused.has(med.id) || (med.weekdays && !med.weekdays.includes(day))) continue;
      const status = taken.has(med.id) ? 'taken' : skipped.has(med.id) ? 'skipped' : 'pending';
      const original = raw.get(med.id);
      const doseText = original && Number(original.dosageValue) > 0 && original.dosageUnit
        ? String(med.dosageValue) + med.dosageUnit : '';
      rows.push(status === 'taken' && saved.has(med.id) ? saved.get(med.id) : {
        id: med.id, name: med.name, conditional: med.isConditional, doseText, status
      });
      taken.delete(med.id);
    }
    for (const id of taken) {
      rows.push(saved.get(id) || { id, name: '未匹配的药品', status: 'taken', doseText: '', unmatched: true });
    }
    if (rows.length) result.push({ code: slot.code, label: slot.label, hour: slot.hour, minute: slot.minute, rows });
  }
  return result;
}

async function recordDay(store, familyCode, payload, logs, now, version) {
  if (!payload.todayDoses || typeof payload.todayDoses !== 'object') return logs;
  const dateIso = String(payload.todayIso || '').trim() || formatTodayIso(now);
  const key = reset.dayKey(familyCode, dateIso, version);
  const existing = await store.getDocOrNull(DAILY_COLLECTION, key);
  const doses = mergeTodayDoses(existing && existing.doses, payload.todayDoses, now);
  // 今日暂停属于打卡日，不能写成长期停药，也不能沿用到下一天。
  const todayPausedIds = Array.isArray(payload.todayPausedIds)
    ? [...new Set(payload.todayPausedIds.map(String))] : (existing && existing.todayPausedIds || []);
  const review = snapshotDay(payload, existing && existing.review, doses, dateIso, new Set(todayPausedIds));
  const complete = Boolean(review && review.length &&
    review.every(slot => slot.rows.some(r => r.status === 'taken') && slot.rows.every(r => !r.unmatched &&
      (r.status === 'taken' || r.status === 'skipped'))));
  await store.putDoc(DAILY_COLLECTION, key, {
    familyCode, dateIso, doses, todayPausedIds, ...(review ? { review, complete } : {}), updatedAt: now
  });
  return logs.filter(log => {
    if (log.dateIso !== dateIso || log.id !== 'dose_' + dateIso + '_' + log.slotCode) return true;
    const dose = doses[log.slotCode];
    return !dose || !Array.isArray(dose.taken) || dose.taken.length > 0;
  }).map(log => log.dateIso === dateIso && review ? { ...log, dayComplete: complete } : log);
}

function validDate(iso) {
  return typeof iso === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(iso) && Number.isFinite(Date.parse(iso)) &&
    new Date(iso).toISOString().slice(0, 10) === iso;
}

function getHeaderIgnoreCase(headers, name) {
  if (!headers || typeof headers !== 'object') return '';
  const target = name.toLowerCase();
  for (const [k, v] of Object.entries(headers)) {
    if (String(k).toLowerCase() === target) return String(v || '');
  }
  return '';
}

async function dispatchAction(payload, deps) {
  const action = String(payload && payload.action || '').trim();
  const transactional = [reset.memberAction, reset.appAction, 'appSync', 'createPairCode', 'redeemPairCode', 'updateConfig', 'unbindMember', 'getDashboard'];
  if (deps.store.transaction && transactional.includes(action)) {
    return deps.store.transaction(store => runAction(payload, { ...deps, store }));
  }
  return runAction(payload, deps);
}

async function runAction(
  payload,
  { store, nowProvider = () => Date.now(), randomFn = () => crypto.randomInt(1000000000) / 1000000000, openId = '', viaGateway = false }
) {
  const action = String(payload && payload.action ? payload.action : '').trim();
  const now = nowProvider();
  const appAction = action === 'createPairCode' || action === 'appSync' || action === reset.appAction || action === reset.statusAction;

  // 网关只处理 App 动作，不继承运行环境中的微信成员身份。
  if (viaGateway && !appAction) {
    return { ok: false, error: 'WECHAT_REQUIRED', message: '请在微信小程序中操作' };
  }
  if (!viaGateway && appAction) {
    return { ok: false, error: 'APP_ONLY', message: '请在用药提醒 App 中操作' };
  }
  const iso = appAction ? payload.todayIso : payload && payload.dateIso;
  if (iso && !validDate(iso)) {
    return { ok: false, error: 'INVALID_DATE', message: '日期无效，请重新选择' };
  }
  const cleanOpenId = viaGateway ? '' : String(openId || '').trim();

  if (action === 'autoResolveFamily') {
    if (!cleanOpenId || (typeof store.findSpacesByOpenId !== 'function' && typeof store.findSpaceByOpenId !== 'function')) {
      return { ok: false, error: 'WECHAT_REQUIRED', message: '未能确认微信身份，请重试' };
    }
    const spaces = await listSpacesByOpenId(store, cleanOpenId);
    if (!spaces.length) {
      return { ok: true, bound: false, families: [], serverTime: now };
    }
    const families = spaces.map(summarizeSpace);
    const preferredCode = normalizeFamilyCode(payload && payload.preferredFamilyCode);
    const chosen = spaces.find((s) => s.familyCode === preferredCode) || spaces[0];
    return {
      ok: true,
      bound: true,
      familyCode: chosen.familyCode,
      familyName: chosen.familyName || DEFAULT_FAMILY_NAME,
      configVersion: Number(chosen.configVersion) || 0,
      configMd5: chosen.configMd5 || computeConfigMd5(chosen.slotConfigs, chosen.medications),
      lastAppSyncAt: Number(chosen.lastAppSyncAt) || 0,
      families,
      serverTime: now,
    };
  }

  if (action === 'createPairCode') {
    const requestedFamilyCode = normalizeFamilyCode(payload && payload.familyCode);
    if (requestedFamilyCode && !/^[A-Z0-9]{4,32}$/.test(requestedFamilyCode)) {
      return { ok: false, error: 'INVALID_SPACE', message: '无法确认绑定信息，请重试' };
    }
    const requestedName = String((payload && payload.familyName) || '').trim() || DEFAULT_FAMILY_NAME;
    let targetCode = '';
    let space = null;

    if (requestedFamilyCode && requestedFamilyCode.length >= 4) {
      targetCode = requestedFamilyCode;
      space = await store.getDocOrNull(SPACES_COLLECTION, requestedFamilyCode);
    }

    if (space && !reset.accepts(space, payload)) return reset.stale();
    let isNewSpace = false;
    if (!space) {
      isNewSpace = true;
      if (!targetCode) {
        for (let attempt = 0; attempt < 10; attempt += 1) {
          const candidate = generateFamilyCode(randomFn);
          const exists = await store.getDocOrNull(SPACES_COLLECTION, candidate);
          if (!exists) {
            targetCode = candidate;
            break;
          }
        }
      }
      if (!targetCode) {
        return { ok: false, error: 'CODE_GENERATION_FAILED', message: '创建用药空间失败，请重试' };
      }
      space = {
        familyName: requestedName,
        configVersion: 0,
        configMd5: '',
        configUpdatedAt: now,
        configUpdatedBy: 'app',
        slotConfigs: [],
        medications: [],
        reminderLogs: [],
        memberOpenIds: [],
        lastAppSyncAt: 0,
        lastAppDeviceName: '',
        createdAt: now,
      };
    }

    // 生成 6 位纯数字、5 分钟有效动态绑定码（尽量避免与其他空间冲突）
    let pairCode = '';
    for (let attempt = 0; attempt < 12; attempt += 1) {
      const candidate = generatePairCode(randomFn);
      if (typeof store.findSpaceByPairCode === 'function') {
        const conflict = await store.findSpaceByPairCode(candidate);
        // 过期码仍可能留在别的文档中，不能让同一个号码指向两份药单。
        if (conflict) continue;
      }
      pairCode = candidate;
      break;
    }
    if (!pairCode) {
      return { ok: false, error: 'PAIR_CODE_GENERATION_FAILED', message: '生成绑定码失败，请重试' };
    }

    const hasIncomingConfig =
      (Array.isArray(payload.medications) && payload.medications.length > 0) ||
      (Array.isArray(payload.slotConfigs) && payload.slotConfigs.length > 0);
    if (hasIncomingConfig) {
      const invalid = planError(payload.slotConfigs, payload.medications);
      if (invalid) return { ok: false, error: 'INVALID_PLAN', message: invalid };
    }
    const shouldSeedConfig = (isNewSpace || Number(space.configVersion) === 0) && hasIncomingConfig;

    const nextVersion = shouldSeedConfig
      ? Math.max(1, (Number(space.configVersion) || 0) + 1)
      : (Number(space.configVersion) || 0);
    const nextSlots = shouldSeedConfig
      ? sanitizeSlots(payload.slotConfigs)
      : (Array.isArray(space.slotConfigs) ? space.slotConfigs : []);
    const nextMeds = shouldSeedConfig
      ? sanitizeMedications(payload.medications)
      : (Array.isArray(space.medications) ? space.medications : []);
    const nextConfigMd5 = shouldSeedConfig ? hashPlan(nextSlots, nextMeds)
      : space.configMd5 || computeConfigMd5(nextSlots, nextMeds);
    const nextLogs = payload.reminderLogs && payload.reminderLogs.length
      ? mergeLogs(space.reminderLogs, payload.reminderLogs)
      : (Array.isArray(space.reminderLogs) ? space.reminderLogs : []);
    const expiresAt = now + PAIR_CODE_TTL_MS;
    const isFromApp = Boolean(payload && (payload.deviceName || payload.todayIso || hasIncomingConfig));
    const resolvedFamilyName = (payload && payload.familyName && String(payload.familyName).trim())
      ? String(payload.familyName).trim()
      : (space.familyName || requestedName);

    const updatedSpace = {
      ...space,
      familyName: resolvedFamilyName,
      configVersion: nextVersion,
      configMd5: nextConfigMd5,
      configUpdatedAt: shouldSeedConfig ? now : (Number(space.configUpdatedAt) || now),
      configUpdatedBy: shouldSeedConfig ? 'app' : (space.configUpdatedBy || 'family'),
      slotConfigs: nextSlots,
      medications: nextMeds,
      reminderLogs: nextLogs,
      pairCode,
      pairCodeExpiresAt: expiresAt,
      lastAppSyncAt: isFromApp ? now : (Number(space.lastAppSyncAt) || 0),
      lastAppDeviceName: String((payload && payload.deviceName) || '').trim() || space.lastAppDeviceName || '',
    };
    if (shouldSeedConfig) updatedSpace.appConfirmedVersion = nextVersion;
    updatedSpace.reminderLogs = await recordDay(store, targetCode, payload, nextLogs, now, space.recordVersion);
    delete updatedSpace.reviews;
    await store.putDoc(SPACES_COLLECTION, targetCode, updatedSpace);

    return {
      ok: true,
      familyCode: targetCode,
      familyName: resolvedFamilyName,
      pairCode,
      expiresAt,
      ttlSeconds: Math.floor(PAIR_CODE_TTL_MS / 1000),
      configVersion: nextVersion,
      configMd5: nextConfigMd5,
      serverTime: now,
    };
  }

  if (action === 'redeemPairCode') {
    if (!cleanOpenId) {
      return { ok: false, error: 'WECHAT_REQUIRED', message: '请在微信小程序中绑定' };
    }
    const pairCode = normalizePairCode(payload && payload.pairCode);
    if (!pairCode) {
      return { ok: false, error: 'PAIR_CODE_INVALID', message: '请输入 6 位数字绑定码' };
    }
    if (typeof store.findSpaceByPairCode !== 'function') {
      return { ok: false, error: 'NOT_SUPPORTED', message: '云端暂未启用绑定码查询' };
    }
    const found = await store.findSpaceByPairCode(pairCode);
    if (!found || !found.familyCode) {
      return { ok: false, error: 'PAIR_CODE_INVALID', message: '未找到该绑定码，请核对或重新生成' };
    }
    const familyCode = found.familyCode;
    const spaceDoc = await store.getDocOrNull(SPACES_COLLECTION, familyCode);
    if (!spaceDoc || spaceDoc.pairCode !== pairCode) {
      return { ok: false, error: 'PAIR_CODE_INVALID', message: '绑定码已更新，请使用最新绑定码' };
    }
    const expiresAt = Number(spaceDoc.pairCodeExpiresAt) || 0;
    if (!Number.isFinite(expiresAt) || now >= expiresAt) {
      return {
        ok: false,
        error: 'PAIR_CODE_EXPIRED',
        message: '绑定码已过期，请在 App 重新生成',
      };
    }

    const nextMembers = addOpenId(spaceDoc.memberOpenIds, cleanOpenId);
    const updatedDoc = {
      ...spaceDoc,
      memberOpenIds: nextMembers,
    };
    await store.putDoc(SPACES_COLLECTION, familyCode, updatedDoc);

    const existingSpaces = await listSpacesByOpenId(store, cleanOpenId);
    const mergedMap = new Map(existingSpaces.map((s) => [s.familyCode, s]));
    mergedMap.set(familyCode, { ...updatedDoc, familyCode });
    const families = Array.from(mergedMap.values())
      .sort((a, b) => {
        const diff = (Number(a.createdAt) || 0) - (Number(b.createdAt) || 0);
        return diff !== 0 ? diff : String(a.familyCode).localeCompare(String(b.familyCode));
      })
      .map(summarizeSpace);

    return {
      ok: true,
      familyCode,
      familyName: spaceDoc.familyName || DEFAULT_FAMILY_NAME,
      configVersion: Number(spaceDoc.configVersion) || 0,
      families,
      serverTime: now,
    };
  }

  const memberAction = [reset.memberAction, 'unbindMember', 'getDashboard', 'updateConfig'].includes(action);
  if (!memberAction && !appAction) {
    return { ok: false, error: 'UNKNOWN_ACTION', message: '不支持的操作' };
  }
  const familyCode = normalizeFamilyCode(payload && payload.familyCode);
  if (!/^[A-Z0-9]{4,32}$/.test(familyCode)) {
    return { ok: false, error: 'INVALID_SPACE', message: '无法找到用药记录，请重新绑定' };
  }

  let space = await store.getDocOrNull(SPACES_COLLECTION, familyCode);
  const members = space && Array.isArray(space.memberOpenIds) ? space.memberOpenIds : [];
  if (memberAction && (!cleanOpenId || !members.includes(cleanOpenId))) {
    return { ok: false, error: 'NOT_BOUND', message: '当前微信未绑定，请使用 App 中的绑定码' };
  }

  if (action === reset.statusAction) {
    const recordControl = reset.control(space, payload);
    return recordControl ? { ok: true, familyCode, recordControl }
      : { ok: false, error: 'DEVICE_REQUIRED', message: '请先打开 App 同步' };
  }
  if (action === reset.memberAction || action === reset.appAction) {
    return reset.change(space, familyCode, { ...payload, action }, now,
      data => store.putDoc(SPACES_COLLECTION, familyCode, data));
  }

  if (action === 'unbindMember') {
    await store.putDoc(SPACES_COLLECTION, familyCode, {
      ...space,
      memberOpenIds: removeOpenId(space.memberOpenIds, cleanOpenId),
    });
    const allSpaces = await listSpacesByOpenId(store, cleanOpenId);
    const remainingFamilies = allSpaces
      .filter((s) => s.familyCode !== familyCode)
      .map(summarizeSpace);
    return { ok: true, remainingFamilies, serverTime: now };
  }

  if (action === 'getDashboard') {
    const dateIso = String(payload.dateIso || '').trim() || formatTodayIso(now);
    const daily = await store.getDocOrNull(DAILY_COLLECTION, reset.dayKey(familyCode, dateIso, space.recordVersion));
    return {
      ok: true,
      familyCode,
      familyName: space.familyName || DEFAULT_FAMILY_NAME,
      configVersion: Number(space.configVersion) || 0,
      configUpdatedAt: Number(space.configUpdatedAt) || 0,
      configUpdatedBy: space.configUpdatedBy || '',
      appConfirmedVersion: Number(space.appConfirmedVersion) || 0,
      ...(space.confirmedPlan ? { confirmedPlan: space.confirmedPlan } : {}),
      recordVersion: space.recordVersion || '',
      lastRecordResetAt: space.lastRecordResetAt || 0,
      todayPausedIds: daily && daily.todayPausedIds || [],
      dayReview: daily && daily.review || null,
      dayUpdatedAt: daily && daily.updatedAt || 0,
      slotConfigs: Array.isArray(space.slotConfigs) ? space.slotConfigs : [],
      medications: Array.isArray(space.medications) ? space.medications : [],
      // 日历只需要往日日期与完成标记，旧版摘要只在查询该日且没有快照时使用。
      reminderLogs: (space.reminderLogs || []).map(log => {
        if (log.dateIso !== dateIso) return { dateIso: log.dateIso, dayComplete: !!log.dayComplete };
        if (!daily || !daily.review) return log;
        const { summary, ...entry } = log;
        return entry;
      }),
      lastAppSyncAt: Number(space.lastAppSyncAt) || 0,
      lastAppDeviceName: space.lastAppDeviceName || '',
      dateIso,
      doses: daily && daily.doses && typeof daily.doses === 'object' ? daily.doses : {},
      serverTime: now,
    };
  }

  if (action === 'updateConfig') {
    if (payload.expectedVersion !== (Number(space.configVersion) || 0)) {
      return { ok: false, error: 'CONFIG_CHANGED', message: '方案有更新，请返回刷新后再编辑' };
    }
    const slots = payload.slotConfigs === undefined ? space.slotConfigs : payload.slotConfigs;
    const meds = payload.medications === undefined ? space.medications : payload.medications;
    const invalid = planError(slots, meds);
    if (invalid) return { ok: false, error: 'INVALID_PLAN', message: invalid };
    const nextSlots = sanitizeSlots(slots);
    const nextMeds = sanitizeMedications(meds);
    const nextVersion = (Number(space.configVersion) || 0) + 1;
    const nextConfigMd5 = hashPlan(nextSlots, nextMeds);
    const nextFamilyName = payload.familyName !== undefined && String(payload.familyName).trim()
      ? String(payload.familyName).trim()
      : (space.familyName || DEFAULT_FAMILY_NAME);

    if (nextConfigMd5 === space.configMd5 && nextFamilyName === space.familyName) {
      return {
        ok: true, familyCode, familyName: nextFamilyName, configVersion: space.configVersion,
        appConfirmedVersion: space.appConfirmedVersion || 0, configUpdatedBy: space.configUpdatedBy,
        configMd5: nextConfigMd5, slotConfigs: nextSlots, medications: nextMeds,
        unchanged: true, message: '方案未变化', serverTime: now
      };
    }

    // 连续编辑时只保留最后一次 App 已确认的方案。用药首页不能混用待下发剂量和旧打卡。
    const updated = {
      ...space,
      confirmedPlan: space.confirmedPlan || {
        slotConfigs: space.slotConfigs || [],
        medications: space.medications || []
      },
      familyName: nextFamilyName,
      configVersion: nextVersion,
      configMd5: nextConfigMd5,
      configUpdatedAt: now,
      configUpdatedBy: 'family',
      slotConfigs: nextSlots,
      medications: nextMeds,
    };
    await store.putDoc(SPACES_COLLECTION, familyCode, updated);
    return {
      ok: true,
      familyCode,
      familyName: nextFamilyName,
      configVersion: nextVersion,
      configMd5: nextConfigMd5,
      appConfirmedVersion: Number(space.appConfirmedVersion) || 0,
      configUpdatedBy: 'family',
      slotConfigs: nextSlots,
      medications: nextMeds,
      message: '方案已保存，等待 App 同步',
      serverTime: now,
    };
  }

  if (action === 'appSync') {
    if (space && !reset.accepts(space, payload)) return reset.stale(space, familyCode, payload);
    const incomingFamilyName = String(payload.familyName || '').trim();
    if (!space) {
      space = {
        familyName: incomingFamilyName || DEFAULT_FAMILY_NAME,
        configVersion: 0,
        configMd5: '',
        configUpdatedAt: now,
        configUpdatedBy: 'app',
        slotConfigs: [],
        medications: [],
        reminderLogs: [],
        memberOpenIds: [],
        lastAppSyncAt: 0,
        lastAppDeviceName: '',
        createdAt: now,
      };
    }

    const remoteVersion = Number(space.configVersion) || 0;
    const localVersion = Number(payload.localConfigVersion) || 0;
    const localDirty = Boolean(payload.localConfigDirty);
    const remoteSlots = Array.isArray(space.slotConfigs) ? space.slotConfigs : [];
    const remoteMeds = Array.isArray(space.medications) ? space.medications : [];
    const remoteConfigMd5 = space.configMd5 || computeConfigMd5(remoteSlots, remoteMeds);

    const hasConfigPayload = Array.isArray(payload.slotConfigs) && Array.isArray(payload.medications);
    if (!Number.isSafeInteger(localVersion) || localVersion < 0) {
      return { ok: false, error: 'INVALID_VERSION', message: '方案版本无效，请重新同步' };
    }
    if (!hasConfigPayload && (localDirty || payload.slotConfigs !== undefined || payload.medications !== undefined)) {
      return { ok: false, error: 'INCOMPLETE_PLAN', message: '方案不完整，请重新同步' };
    }
    const sanitizedLocalSlots = sanitizeSlots(payload.slotConfigs);
    const sanitizedLocalMeds = sanitizeMedications(payload.medications);
    const incomingConfigMd5 = hasConfigPayload
      ? hashPlan(sanitizedLocalSlots, sanitizedLocalMeds)
      : remoteConfigMd5;

    const remoteHasConfig = remoteMeds.length > 0 || remoteSlots.length > 0;
    const localHasConfig = sanitizedLocalMeds.length > 0 || sanitizedLocalSlots.length > 0;
    const md5ChangedOnApp =
      Boolean(payload.configMd5) &&
      localVersion >= remoteVersion &&
      incomingConfigMd5 !== remoteConfigMd5;

    let configAction = 'UP_TO_DATE';
    let finalVersion = remoteVersion;
    let finalSlots = remoteSlots;
    let finalMeds = remoteMeds;
    let finalConfigMd5 = remoteConfigMd5;
    let configUpdatedAt = Number(space.configUpdatedAt) || 0;
    let configUpdatedBy = space.configUpdatedBy || '';

    const shouldAcceptLocal =
      (remoteVersion === 0 && !remoteHasConfig && localHasConfig) ||
      (hasConfigPayload && (localDirty || md5ChangedOnApp) && localVersion >= remoteVersion &&
        (incomingConfigMd5 !== remoteConfigMd5 || localVersion > remoteVersion));

    if (shouldAcceptLocal) {
      const invalid = planError(payload.slotConfigs, payload.medications);
      if (invalid) return { ok: false, error: 'INVALID_PLAN', message: invalid };
      finalSlots = sanitizedLocalSlots;
      finalMeds = sanitizedLocalMeds;
      finalConfigMd5 = incomingConfigMd5;
      finalVersion = Math.max(remoteVersion, localVersion) + 1;
      configUpdatedAt = now;
      configUpdatedBy = 'app';
      configAction = 'ACCEPTED_LOCAL';
    } else if (remoteVersion > localVersion) {
      configAction = 'APPLY_REMOTE';
    }

    const resolvedFamilyName =
      (Boolean(payload.familyNameUpdated) && incomingFamilyName)
        ? incomingFamilyName
        : (space.familyName || incomingFamilyName || DEFAULT_FAMILY_NAME);

    // 只处理早于本次计划日的离线快照。旧方案只用于历史剂量展示，不参与方案版本比较。
    const previousDays = payload.previousDays || [];
    if (!Array.isArray(previousDays) || previousDays.length > 3 ||
        previousDays.some(day => !day || !validDate(day.todayIso) || !(day.todayIso < payload.todayIso) ||
          !day.todayDoses || !Array.isArray(day.reminderLogs) || !Array.isArray(day.slotConfigs) ||
          !Array.isArray(day.medications) || day.reminderLogs.some(log => log.dateIso !== day.todayIso))) {
      return { ok: false, error: 'INVALID_HISTORY', message: '历史记录不完整，请重新同步' };
    }
    let mergedLogs = payload.reminderLogs && payload.reminderLogs.length
      ? mergeLogs(space.reminderLogs, payload.reminderLogs) : (space.reminderLogs || []);
    for (const day of previousDays) {
      mergedLogs = await recordDay(store, familyCode, day, mergeLogs(mergedLogs, day.reminderLogs), now, space.recordVersion);
    }
    const deviceName = String(payload.deviceName || '').trim() || space.lastAppDeviceName || 'Android';

    const updatedSpace = {
      ...space,
      familyName: resolvedFamilyName,
      configVersion: finalVersion,
      configMd5: finalConfigMd5,
      configUpdatedAt,
      configUpdatedBy,
      slotConfigs: finalSlots,
      medications: finalMeds,
      reminderLogs: mergedLogs,
      lastAppSyncAt: now,
      lastAppDeviceName: deviceName,
    };
    if (shouldAcceptLocal || (configAction === 'UP_TO_DATE' && hasConfigPayload && incomingConfigMd5 === finalConfigMd5)) {
      updatedSpace.appConfirmedVersion = finalVersion;
      delete updatedSpace.confirmedPlan;
    }
    updatedSpace.reminderLogs = await recordDay(store, familyCode, payload, mergedLogs, now, space.recordVersion);
    const recordControl = reset.registerDevice(updatedSpace, payload);
    delete updatedSpace.reviews;
    await store.putDoc(SPACES_COLLECTION, familyCode, updatedSpace);

    const response = {
      ok: true,
      familyCode,
      configAction,
      recordControl,
      receivedDays: previousDays.map(day => day.todayIso),
      configVersion: finalVersion,
      configMd5: finalConfigMd5,
      familyName: resolvedFamilyName,
      serverTime: now,
    };
    if (configAction === 'APPLY_REMOTE') {
      response.slotConfigs = finalSlots;
      response.medications = finalMeds;
    }
    return response;
  }
}

function httpJson(statusCode, bodyObj) {
  return {
    isBase64Encoded: false,
    statusCode,
    headers: {
      'Content-Type': 'application/json; charset=utf-8',
      'Access-Control-Allow-Origin': '*',
      'Access-Control-Allow-Methods': 'POST, OPTIONS',
      'Access-Control-Allow-Headers': 'Content-Type, X-Sync-Secret',
    },
    body: JSON.stringify(bodyObj),
  };
}

async function handleInvocation(event, deps) {
  const isHttp = Boolean(event && typeof event.httpMethod === 'string');
  // 小程序直调时 event 由调用方提供，不能仅凭其中的 httpMethod 切换权限。
  const fromWechat = String(deps.source || '').split(',').some(s => s.trim() === 'wx_client');
  if (isHttp && fromWechat) {
    return { ok: false, error: 'APP_ONLY', message: '请在用药提醒 App 中操作' };
  }
  if (!isHttp) {
    return dispatchAction(event || {}, { ...deps, viaGateway: false });
  }

  const method = String(event.httpMethod).toUpperCase();
  if (method === 'OPTIONS') {
    return httpJson(204, { ok: true });
  }
  if (method !== 'POST') {
    return httpJson(405, { ok: false, error: 'METHOD_NOT_ALLOWED', message: '请使用 POST 请求' });
  }

  const expectedSecret = String((deps && deps.syncSecret) || '').trim();
  if (expectedSecret) {
    const provided = getHeaderIgnoreCase(event.headers, 'x-sync-secret').trim();
    if (provided !== expectedSecret) {
      return httpJson(403, { ok: false, error: 'FORBIDDEN', message: '同步密钥错误' });
    }
  }

  let parsed = {};
  try {
    let rawBody = event.body || '{}';
    if (event.isBase64Encoded && typeof rawBody === 'string') {
      rawBody = Buffer.from(rawBody, 'base64').toString('utf8');
    }
    parsed = typeof rawBody === 'string' ? JSON.parse(rawBody || '{}') : rawBody;
  } catch (err) {
    return httpJson(400, { ok: false, error: 'INVALID_JSON', message: '请求体 JSON 格式无效' });
  }

  const result = await dispatchAction(parsed, { ...deps, viaGateway: true });
  const statusCode = result.ok ? 200 : 400;
  return httpJson(statusCode, result);
}

module.exports = {
  SPACES_COLLECTION,
  DAILY_COLLECTION,
  PAIR_CODE_TTL_MS,
  DEFAULT_FAMILY_NAME,
  normalizeFamilyCode,
  normalizePairCode,
  generateFamilyCode,
  generatePairCode,
  computeConfigMd5,
  mergeLogs,
  dispatchAction,
  handleInvocation,
};
