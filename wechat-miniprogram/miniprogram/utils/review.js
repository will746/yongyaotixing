const fmt = require('./format');
const { activePlan } = require('./api');

const schedule = require('./schedule');

// 首页与清单共用本时段的实际服用结果，不依赖其它时段或当前选中的标签。
function isSlotComplete(rows) {
  return rows.some(row => row.status === 'taken') && rows.every(row =>
    !row.unmatched && (row.status === 'taken' || row.status === 'skipped'));
}

function legacySlots(logs) {
  return logs.map(log => ({
    code: log.slotCode || log.id, label: log.slotLabel || '服药记录', timeStr: log.timeStr,
    legacy: true,
    confirmed: log.totalCount !== 0 && (log.slotComplete === true || log.dayComplete === true),
    rows: fmt.parseMedicationSummaryItems(log.summary).map((name, i) => ({
      name, id: log.id + '_' + i, status: 'taken'
    }))
  }));
}

function doseText(med) {
  return Number(med.dosageValue) > 0 && med.dosageUnit ? fmt.formatDosage(med) : '';
}

function inSlot(med, code, index) {
  return med.slots && med.slots.length ? med.slots.includes(code) : index === 0;
}

// 今天用已生效的时段作目录。记录可能只含已打卡的时段，甚至只含该时段的一部分药物。
function todaySlots(res, iso, records) {
  const plan = activePlan(res);
  const paused = new Set(res.todayPausedIds || []);
  const saved = new Map(records.map(slot => [slot.code, slot]));
  const slots = schedule.sorted(plan.slotConfigs || []);
  const latest = new Map((res.medications || []).map(m => [m.id, m]));
  const stopping = new Set();
  const meds = [], inactive = [];
  for (const med of plan.medications || []) {
    if (med.enabled === false || paused.has(med.id)) inactive.push(med);
    else if (fmt.isMedDueOn(med, iso)) {
      meds.push(med);
      const next = latest.get(med.id);
      if (next && next.enabled === false) stopping.add(med.id);
    }
  }
  const result = slots.map((slot, index) => {
    const record = saved.get(slot.code);
    saved.delete(slot.code);
    // 停用状态属于当前方案，单独展示，不参与打卡统计，也不覆盖停用之前的已服记录。
    const stopped = inactive.filter(m => inSlot(m, slot.code, index)).map(m => {
      const next = latest.get(m.id);
      const temporary = m.enabled !== false;
      return {
        id: m.id, name: m.name, doseText: doseText(m), temporary,
        label: temporary ? '今日暂停' : !next ? '删除待同步' : next.enabled === false ? '已停用' : '恢复待同步'
      };
    });
    // 旧版只有药名摘要，无法按 ID 确认剂量或同名药。仅保留这个时段的原记录。
    if (record && record.legacy) return { ...slot, ...record, label: slot.label, stopped };
    const oldRows = new Map((record ? record.rows : []).map(row => [row.id, row]));
    const dose = (res.doses || {})[slot.code];
    const taken = new Set(dose && dose.taken || []);
    const skipped = new Set(dose && dose.skipped || []);
    const rows = [];
    for (const med of meds) {
      if (!inSlot(med, slot.code, index)) continue;
      const old = oldRows.get(med.id);
      oldRows.delete(med.id);
      const wasTaken = taken.delete(med.id) || (!dose && old && old.status === 'taken');
      const notNeeded = skipped.has(med.id) || (!dose && old && old.status === 'skipped');
      if (wasTaken && old && old.status === 'taken') {
        rows.push(old);
      } else {
        rows.push({
          id: med.id, name: med.name, conditional: med.isConditional,
          status: wasTaken ? 'taken' : notNeeded ? 'skipped' : 'pending',
          doseText: doseText(med)
        });
      }
    }
    // 已打卡后被删除、调到其他时段的药品仍保留原始记录。
    for (const row of oldRows.values()) {
      if (row.status === 'taken' && (!dose || taken.delete(row.id))) rows.push(row);
    }
    taken.forEach(id => rows.push({ id, name: '未匹配的药品', status: 'taken', unmatched: true }));
    // 家属刚提交的停用尚未在 App 生效，此时仍按原始方案核对。
    return { ...slot, stopped, rows: stopping.size
      ? rows.map(row => stopping.has(row.id) ? { ...row, stopping: true } : row) : rows };
  });
  for (const extra of saved.values()) {
    if (extra.rows.length) result.push(extra);
  }
  return result;
}

function buildReview(res, iso, today) {
  const logs = (res.reminderLogs || []).filter(log => log.dateIso === iso);
  const snapshot = Array.isArray(res.dayReview);
  const legacy = !snapshot && logs.length > 0 && (iso !== today || !Object.keys(res.doses || {}).length);
  const records = legacy ? legacySlots(logs) : snapshot ? res.dayReview : [];
  const slots = iso === today ? todaySlots(res, iso, records) : records;
  const ids = new Set();
  let taken = 0, pending = 0, skipped = 0, unmatched = 0;
  const groups = slots.map(slot => {
    const log = logs.find(l => l.slotCode === slot.code);
    const rows = slot.rows.map(r => {
      if (r.status === 'taken') {
        ids.add(r.id);
        taken++;
      } else if (r.status === 'skipped') skipped++;
      else pending++;
      if (r.unmatched) unmatched++;
      return { ...r, label: r.status === 'taken' ? '已服用' : r.status === 'skipped'
        ? '无需服用' : iso !== today ? '未打卡' : (r.conditional ? '待确认' : '待服用') };
    });
    // 旧摘要只列出吃过的药，不能因为列表里全是已服就推断本顿完成。
    const done = slot.legacy ? slot.confirmed : isSlotComplete(rows);
    return {
      code: slot.code, label: slot.label, legacy: !!slot.legacy,
      time: slot.legacy && slot.hour == null ? slot.timeStr || slot.label : fmt.formatSlotTime(slot),
      clock: slot.timeStr || (log && log.timeStr) || '', rows, done,
      taken: rows.filter(r => r.status === 'taken').length, stopped: slot.stopped || []
    };
  });
  const finished = groups.filter(s => s.done).length;
  const due = groups.filter(s => s.rows.length).length;
  return {
    groups, kinds: ids.size, taken, pending, skipped, unmatched, finished, legacy,
    complete: !legacy && taken > 0 && finished === due,
    source: legacy ? '旧记录未保存剂量' : snapshot ? '已服剂量取自首次同步打卡时的方案' : '剂量来自当前方案'
  };
}

// 清单保留方案原顺序，状态变化不改变药品的位置。旧记录没有分组信息。
function checklistTables(group, legacy) {
  const tables = legacy ? [{ key: 'legacy', title: '已服用药品', rows: group.rows }] : [
    { key: 'regular', title: '长期服用', rows: group.rows.filter(r => !r.conditional && !r.unmatched) },
    { key: 'optional', title: '按需服用', rows: group.rows.filter(r => r.conditional && !r.unmatched) },
    { key: 'unknown', title: '未匹配药品', rows: group.rows.filter(r => r.unmatched) }
  ];
  if (group.stopped && group.stopped.length) {
    const title = group.stopped.some(m => m.temporary)
      ? group.stopped.every(m => m.temporary) ? '今日暂停' : '暂停与停用'
      : '已停用';
    tables.push({ key: 'stopped', title, rows: group.stopped });
  }
  return tables.filter(table => table.rows.length);
}

module.exports = { buildReview, checklistTables, isSlotComplete };
