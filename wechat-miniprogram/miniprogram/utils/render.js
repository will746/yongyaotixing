// 仅用于整页数据到达时的扁平更新。相同的列表不再跨逻辑层、视图层重复传输。
function renderChanges(page, fields) {
  const patch = {};
  for (const key of Object.keys(fields)) {
    const value = fields[key];
    const previous = page.data[key];
    if (value === previous) continue;
    if (value && previous && typeof value === 'object' &&
        JSON.stringify(value) === JSON.stringify(previous)) continue;
    patch[key] = value;
  }
  if (Object.keys(patch).length) page.setData(patch);
}

module.exports = { renderChanges };
