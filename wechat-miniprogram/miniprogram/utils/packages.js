// 与 Android PackageShape 的持久化键一致。历史别名仅在绘制时转换。
const types = [
  ['large_box', '长条药盒'],
  ['small_box', '方形药盒'],
  ['small_bottle', '小药瓶'],
  ['large_bottle', '硬塑翻盖盒'],
  ['sachet_bag', '冲剂袋'],
  ['single_pill', '单颗药丸']
];
const aliases = {
  bottle: 'small_bottle',
  liquid_bottle: 'large_bottle',
  strip_packet: 'sachet_bag',
  sachet: 'sachet_bag',
  packet: 'sachet_bag',
  bag: 'sachet_bag'
};
const colors = ['#1677FF', '#EF4444', '#0EA5E9', '#6366F1', '#10B981', '#F59E0B'];
function safeColor(value) {
  return /^#[0-9a-f]{6}$/i.test(value) ? value : colors[0];
}
function key(value) {
  return aliases[value] || value;
}
function box(w, h) {
  return `<g transform="translate(${(100 - w) / 2 - 4} ${(100 - h) / 2 + 3}) skewY(3)">
    <path fill="#F7FAFF" d="M0 0l10-9h${w}l-10 9z"/>
    <path fill="#CFDAE8" d="M${w} 0l10-9v${h}l-10 9z"/>
    <rect fill="white" width="${w}" height="${h}" rx="1"/>
    <path fill="currentColor" stroke="none" d="M${w * 0.77} 4h${w * 0.18}v${h - 8}h-${w * 0.18}z"/>
    <path stroke="#344155" stroke-width="3.5" d="M7 ${h * 0.4}h${w * 0.5}M7 ${h * 0.4 + 7}h${w * 0.36}"/>
    <path stroke="currentColor" stroke-width="3" d="M7 ${h - 7}h${w * 0.3}"/></g>`;
}
const art = {
  large_box: box(83, 44),
  small_box: box(62, 66),
  small_bottle:
    '<path fill="#fff" d="M32 26h36v8q13 6 13 16v28q0 15-31 15T19 78V50q0-10 13-16Z"/><path fill="currentColor" opacity=".24" d="M20 72h60v8q0 12-30 12T20 80Z"/><rect x="24" y="13" width="52" height="17" rx="5" fill="#E5EBF6"/><ellipse cx="50" cy="13" rx="26" ry="6" fill="white"/><path stroke="currentColor" stroke-width="5" d="M26 30q24 7 48 0M31 85l12-4M57 79l12 4"/><path fill="currentColor" d="M65 47h13v22H65z"/><path stroke="#39465B" stroke-width="3" d="M26 56h32m-32 7h21"/>',
  large_bottle:
    '<rect x="18" y="21" width="64" height="69" fill="white" rx="14"/><path fill="currentColor" d="M15 21q0-9 9-9h52q9 0 9 9v14H15Z"/><rect x="36" y="24" rx="3" width="28" height="14" fill="#F0F4FF"/><path stroke="#344155" stroke-width="4" d="M27 53h46M27 63h30"/><path stroke="currentColor" stroke-width="7" d="M19 77h62"/>',
  sachet_bag:
    '<g transform="rotate(-10 50 50)"><path fill="white" d="M22 7h56q-5 43 0 86H22q5-43 0-86Z"/><path stroke="currentColor" opacity=".6" stroke-width="7" d="M21 11h58M21 89h58"/><path stroke="#344155" stroke-width="4" d="M31 38h38M31 47h23"/><path fill="currentColor" d="M30 65l39-9v21H30Z"/></g>',
  single_pill:
    '<g transform="rotate(-39 50 50)"><rect x="6" y="30" width="88" height="40" rx="20" fill="white"/><path fill="currentColor" d="M50 30H26a20 20 0 0 0 0 40h24Z"/><path stroke="#fff" opacity=".65" stroke-width="5" stroke-linecap="round" d="M17 44q2-6 12-6h12"/></g>'
};
function icon(type, color) {
  const body = art[key(type)] || art.small_box;
  const svg =
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100" stroke="#CED9E8" stroke-width="1.3"><ellipse cx="50" cy="94" rx="33" ry="4" fill="#D5DEEB" opacity=".45"/>' +
    body.replace(/currentColor/g, safeColor(color)) +
    '</svg>';
  return 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(svg);
}
module.exports = { types, colors, safeColor, key, icon };
