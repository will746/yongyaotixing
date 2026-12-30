// 对齐 Android SlotColorfulSvgIcon。列表和弹层预览共用相同的时段判定。
function icon(body) {
  const svg = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32" fill="none" stroke-linecap="round" stroke-linejoin="round">' + body + '</svg>';
  return 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(svg);
}
const sunrise = icon(
  '<defs><linearGradient id="sun" x2="0" y2="1"><stop stop-color="#FFD84D"/><stop offset="1" stop-color="#FF8826"/></linearGradient></defs>' +
  '<path d="M8 20a8 8 0 0 1 16 0Z" fill="url(#sun)"/>' +
  '<path d="M3 16l3 1M7 9l2 3M16 5v4M25 9l-2 3M29 16l-3 1" stroke="#FFAC32" stroke-width="2.6"/>' +
  '<path stroke="#38BDF8" stroke-width="2.5" d="M2 22h28M8 27h16"/>'
);
const sun = icon(
  '<defs><radialGradient id="sun"><stop stop-color="#FFEE6B"/><stop offset="1" stop-color="#FF981B"/></radialGradient></defs>' +
  '<circle cx="16" cy="16" r="8" fill="url(#sun)"/>' +
  '<path stroke="#FF9500" stroke-width="3" d="M16 2v3M16 27v3M2 16h3M27 16h3"/>' +
  '<path stroke="#FFBC2E" stroke-width="3" d="M6 6l2.4 2.4M26 6l-2.4 2.4M6 26l2.4-2.4M26 26l-2.4-2.4"/>'
);
const evening = icon(
  '<defs><linearGradient id="moon" x2="1" y2="1"><stop stop-color="#FFC14D"/><stop offset="1" stop-color="#FF7D54"/></linearGradient></defs>' +
  '<path fill="url(#moon)" d="M15 3A11 11 0 1 0 26 17 11 11 0 0 1 15 3"/>' +
  '<path fill="#FFD34E" d="M24 2l1.6 4.4L30 8l-4.4 1.6L24 14l-1.6-4.4L18 8l4.4-1.6Z"/>' +
  '<path stroke="#F68273" stroke-width="2.4" d="M4 26q11 4 24 0"/>'
);
const bedtime = icon(
  '<path fill="#587AF1" d="M13 6A12 12 0 1 0 26 21 13 13 0 0 1 13 6"/>' +
  '<path stroke="#FFBA33" stroke-width="2.5" d="M17 10h5l-5 6h5M24 3h4l-4 5h4"/>'
);

function slotIcon({ code, label = '', hour }) {
  if (code === 'morning' || /早|晨/.test(label)) return sunrise;
  if (code === 'noon' || /午/.test(label)) return sun;
  if (code === 'evening' || (label.includes('晚') && !label.includes('睡'))) return evening;
  if (code === 'bedtime' || /睡|夜/.test(label)) return bedtime;
  if (hour < 5 || hour >= 20) return bedtime;
  return hour < 11 ? sunrise : hour < 15 ? sun : evening;
}

module.exports = slotIcon;
