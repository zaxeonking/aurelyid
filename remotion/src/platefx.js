// Plat title (bentuk tetap, sama dengan TitlePlate.kt) + hiasan per tingkat. plateSvg(index, detik) -> SVG.
import {BADGES, badgeSvg} from './badge';

const f = (v) => +v.toFixed(2);
const SHAPE = 'M52 30H278L300 56L278 82H52C22 82 22 30 52 30Z';
const gem = (x, y, r, c) => `<path d="M${x} ${y-r}L${x+r*.7} ${y}L${x} ${y+r}L${x-r*.7} ${y}Z" fill="${c}" stroke="#fff"/>`;

export function plateSvg(i, t) {
  const [, label, c] = BADGES[i];
  const s = Math.sin;
  const gold = '#ffd45a';
  const wing = (col, n) => Array.from({length: n}, (_, k) => `<path d="M44 ${40+k*10}Q22 ${30+k*9} ${6+k*5} ${14+k*17}Q18 ${44+k*10} 44 ${52+k*10}Z" fill="${col}" opacity="${f(1-k*.15)}" transform="rotate(${f(s(t*3-k*.6)*5)} 44 56)"/>`).join('');
  const has = (n) => i >= n;
  // lapisan belakang: ekor / ujung kanan / sayap
  let back = '';
  if (has(1)) back += `<path d="M286 34L${f(316+s(t*3)*3)} 56L286 78Z" fill="${c}" opacity=".5"/>`;
  if (has(3)) back += `<path d="M294 30L${f(328+s(t*3-.8)*4)} 56L294 82" fill="none" stroke="${c}" stroke-width="3"/>`;
  if (has(5)) back += [0,1,2].map((k) => `<rect x="${292+k*9}" y="${38+k*7}" width="14" height="${36-k*14}" rx="2" fill="${c}" opacity="${f(.5+.5*s(t*5-k))}"/>`).join('');
  if (has(8)) back += wing(i >= 12 ? gold : c, i >= 11 ? 4 : 3);
  if (has(14)) back += `<g transform="translate(352 0) scale(-1 1)">${wing(gold, 4)}</g>`;
  // lapisan depan: tepi, mahkota, permata
  let front = '';
  if (has(2)) front += Array.from({length: 12}, (_, k) => `<rect x="${92+k*14}" y="83" width="7" height="${f(3+Math.abs(s(t*6+k))*9)}" rx="2" fill="${c}"/>`).join('');
  if (has(4)) front += `<path d="M60 30${Array.from({length: 20}, (_, k) => `L${70+k*11} ${f(27+s(t*7+k)*3)}`).join('')}" fill="none" stroke="#fff" stroke-width="1.5"/>`;
  if (has(6)) front += gem(300, 56, f(10+s(t*4)*2), c);
  if (has(7)) front += `<path d="${SHAPE}" fill="none" stroke="${gold}" stroke-width="5" pathLength="1000" stroke-dasharray="70 430" stroke-dashoffset="${f(-t*260%1000)}"/>`;
  if (has(9)) front += [-9,0,9].map((d) => `<circle cx="${176+d*2}" cy="86" r="8" fill="none" stroke="${c}" stroke-width="2.5"/>`).join('');
  if (has(10)) front += [0,1].map((k) => { const p = (t + k*.5) % 1; return `<path d="M${f(306+p*26)} 34Q${f(322+p*30)} 56 ${f(306+p*26)} 78" fill="none" stroke="#fff" stroke-width="2" opacity="${f(1-p)}"/>`; }).join('');
  if (has(11)) front += gem(176, 28, 13, c) + gem(128, 30, 7, c) + gem(224, 30, 7, c);
  if (has(12)) front += `<g transform="translate(53 ${f(20+s(t*2.5)*2)})"><path d="M-22 6L-27 -16L-11 -5L0 -21L11 -5L27 -16L22 6Z" fill="${gold}" stroke="#fff3c0" stroke-width="1.5"/>${gem(0,-3,6,c)}</g>` + Array.from({length: 14}, (_, k) => { const p = (t*.5+k*.171)%1; return `<circle cx="${60+(k*67)%230}" cy="${f(100-p*80)}" r="1.8" fill="${gold}" opacity="${f(s(p*Math.PI))}"/>`; }).join('');
  if (has(13)) front += `<ellipse cx="176" cy="56" rx="160" ry="34" transform="rotate(-6 176 56)" fill="none" stroke="${c}" stroke-width="1.5" opacity=".7"/><circle cx="${f(176+160*Math.cos(t*2))}" cy="${f(56+34*s(t*2)-17*Math.cos(t*2))}" r="4" fill="#fff"/>`;
  if (has(14)) front += ['#22d3ee','#e879f9','#fde68a'].map((col, k) => `<path d="${SHAPE}" fill="none" stroke="${col}" stroke-width="4" pathLength="1000" stroke-dasharray="160 840" stroke-dashoffset="${f(-(t*300+k*333)%1000)}"/>`).join('');
  const x = ((t*.6 + i*.07) % 1.6)*300 - 40;
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 352 108" font-family="sans-serif">
<defs><clipPath id="pc${i}"><path d="${SHAPE}"/></clipPath><linearGradient id="pg${i}"><stop offset="0" stop-color="#0c0a18"/><stop offset="1" stop-color="${c}" stop-opacity=".75"/></linearGradient></defs>
${back}<path d="${SHAPE}" fill="#0c0a18"/><path d="${SHAPE}" fill="url(#pg${i})"/>
<g clip-path="url(#pc${i})"><path d="M${f(x)} 20h26l-30 80h-26Z" fill="#fff" opacity=".22"/></g>
<path d="${SHAPE}" fill="none" stroke="${c}" stroke-width="${has(5) ? 3.5 : 2.5}"/>
<text x="${f(184)}" y="61" text-anchor="middle" font-size="${label.length > 14 ? 15 : 17}" font-weight="700" fill="#fff">${label}</text>
${front}${badgeSvg(i, t).replace('width="200" height="200"', 'x="22" y="25" width="62" height="62"')}</svg>`;
}
