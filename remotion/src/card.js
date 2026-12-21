// Kartu profil (bentuk tetap) + hiasan per title. cardSvg(index, detik) -> SVG.
import {BADGES, badgeSvg} from './badge';

const f = (v) => +v.toFixed(2);
const star = (x, y, r, c, o = 1) => `<path d="M${x} ${y-r}Q${x} ${y} ${x+r} ${y}Q${x} ${y} ${x} ${y+r}Q${x} ${y} ${x-r} ${y}Q${x} ${y} ${x} ${y-r}Z" fill="${c}" opacity="${f(o)}"/>`;
const gem = (x, y, r, c) => `<path d="M${x} ${y-r}L${x+r*.7} ${y}L${x} ${y+r}L${x-r*.7} ${y}Z" fill="${c}" stroke="#fff" stroke-width="1"/>`;
const corners = (fn) => [[40,50,1,1],[380,50,-1,1],[40,270,1,-1],[380,270,-1,-1]].map(([x,y,sx,sy]) => `<g transform="translate(${x} ${y}) scale(${sx} ${sy})">${fn}</g>`).join('');
const sides = (fn) => `<g transform="translate(40 160)">${fn}</g><g transform="translate(380 160) scale(-1 1)">${fn}</g>`;
const crown = (c, t) => `<g transform="translate(210 ${f(44 + Math.sin(t*2)*2)})"><path d="M-30 4L-36 -26L-15 -10L0 -36L15 -10L36 -26L30 4Z" fill="#ffd45a" stroke="#fff3c0" stroke-width="2"/><rect x="-30" y="5" width="60" height="8" rx="3" fill="#e59a00"/>${gem(0,-8,9,c)}</g>`;
const wing = (c, t, n) => sides(Array.from({length: n}, (_, k) => `<path d="M2 ${-18+k*12}Q-22 ${-30+k*11} ${-38+k*5} ${-48+k*17}Q-24 ${-12+k*11} 2 ${-6+k*12}Z" fill="${c}" opacity="${f(.95-k*.13)}" transform="rotate(${f(Math.sin(t*2.5-k*.5)*4)})"/>`).join(''));
const runner = (c, w, dash, speed, t, inset = 0) => `<rect x="${40+inset}" y="${50+inset}" width="${340-inset*2}" height="${220-inset*2}" rx="${36-inset}" fill="none" stroke="${c}" stroke-width="${w}" stroke-linecap="round" pathLength="1000" stroke-dasharray="${dash}" stroke-dashoffset="${f(-t*speed % 1000)}"/>`;

function decor(i, c, t) {
  const s = Math.sin;
  switch (i) {
    case 0: return runner('#fff', 2, '60 940', 120, t);
    case 1: return [0,1,2,3].map((k) => { const p = (t*.35 + k*.25) % 1; return `<text x="${60+k*95}" y="${f(62 - p*34)}" font-size="20" fill="${c}" opacity="${f(s(p*Math.PI))}">♪</text>`; }).join('');
    case 2: return Array.from({length: 22}, (_, k) => { const h = 6 + Math.abs(s(t*5 + k*.8))*18; return `<rect x="${78+k*12}" y="272" width="7" height="${f(h)}" rx="3" fill="${c}" opacity=".85"/>`; }).join('');
    case 3: return corners(`<path d="M-8 40V16Q-8 -8 16 -8H40" fill="none" stroke="${c}" stroke-width="${f(3+s(t*4))}" stroke-linecap="round"/><circle cx="4" cy="4" r="4" fill="${c}"/>`);
    case 4: return [44, 276].map((y, k) => `<path d="M70 ${y}${Array.from({length: 28}, (_, j) => `L${70+j*10.4} ${f(y + s(t*6 + j*.9 + k*3)*(j%7<3?9:3))}`).join('')}" fill="none" stroke="${c}" stroke-width="3" stroke-linejoin="round"/>`).join('');
    case 5: return [6,12].map((o, k) => `<rect x="${40-o}" y="${50-o}" width="${340+o*2}" height="${220+o*2}" rx="${36+o}" fill="none" stroke="${c}" stroke-width="${3-k}" opacity="${f(.5+.5*s(t*3-k*1.5))}"/>`).join('') + corners(gem(2,2,11,c));
    case 6: return Array.from({length: 24}, (_, k) => `<path d="M${70+k*12.2} 45v${k%4?-6:-12}" stroke="${c}" stroke-width="3" opacity="${Math.floor(t*8)%24===k?1:.35}"/>`).join('') + sides(`<path d="M-10 26L-2 -30H6L14 26Z" fill="#1a0b16" stroke="${c}" stroke-width="3"/><path d="M2 20V-22" stroke="#fff" stroke-width="2" transform="rotate(${f(s(t*5)*22)} 2 20)"/>`);
    case 7: return corners(`<path d="M-10 56Q-14 -14 56 -10Q22 2 12 12Q2 22 -10 56Z" fill="${c}"/>${gem(10,10,9,'#e59a00')}`) + gem(210,50,16,c) + runner('#fff', 4, '40 460', 200, t);
    case 8: return corners(`<g transform="rotate(${f(t*120%360)} 2 2)"><circle cx="2" cy="2" r="22" fill="#17070b" stroke="${c}" stroke-width="3"/><path d="M-14 2A16 16 0 0 1 2 -14M18 2A16 16 0 0 1 2 18" fill="none" stroke="${c}" stroke-width="2"/><circle cx="2" cy="2" r="7" fill="${c}"/></g>`) + runner(c, 5, '120 380', 260, t);
    case 9: return sides([-22,0,22].map((y, k) => `<circle cx="${f(-6-(k%2)*10+s(t*2+k)*3)}" cy="${y}" r="17" fill="none" stroke="${c}" stroke-width="3"/>`).join('')) + corners(gem(2,2,12,c)) + runner('#fff', 2, '30 220', 100, t);
    case 10: return wing(c, t, 3) + sides([0,1,2].map((k) => { const p = (t*.8 + k/3) % 1; return `<path d="M${f(-8-p*30)} -26Q${f(-20-p*34)} 0 ${f(-8-p*30)} 26" fill="none" stroke="#fff" stroke-width="2" opacity="${f(1-p)}"/>`; }).join('')) + runner(c, 5, '90 410', 300, t);
    case 11: return wing(c, t, 4) + corners(gem(0,0,16,c)) + gem(210,48,20,c) + runner('#fff', 4, '14 111', 160, t);
    case 12: return wing(c, t, 4) + crown(c, t) + corners(gem(0,0,13,'#ffd45a')) + Array.from({length: 26}, (_, k) => { const p = (t*.3 + k*.137) % 1; return `<circle cx="${f(50+(k*83)%320)}" cy="${f(46+p*240)}" r="1.8" fill="${c}" opacity="${f(s(p*Math.PI))}"/>`; }).join('') + runner(c, 5, '200 300', 180, t);
    case 13: return [-13, 11].map((a, k) => `<g transform="translate(210 160) rotate(${a})"><ellipse rx="205" ry="${52+k*14}" fill="none" stroke="${c}" opacity=".55" stroke-width="2" pathLength="1000" stroke-dasharray="380 120" stroke-dashoffset="${f(-t*(120+k*70)%1000)}"/><circle cx="${f(205*Math.cos(t*(1.4+k*.5)))}" cy="${f((52+k*14)*s(t*(1.4+k*.5)))}" r="7" fill="#fff"/></g>`).join('') + wing(c, t, 4) + crown(c, t);
    default: return wing('#ffd45a', t, 5) + wing('#fffbe6', t + .7, 3) + crown('#e879f9', t) + corners(gem(0,0,16,'#ffd45a')) + ['#22d3ee','#e879f9','#fde68a'].map((col, k) => runner(col, 6, '180 820', 220, t + k*1.515)).join('') + `<text x="210" y="290" text-anchor="middle" font-size="44" fill="#ffd45a" stroke="#fff" stroke-width="1">∞</text>`;
  }
}

export function cardSvg(i, t) {
  const [, label, c] = BADGES[i];
  const badge = badgeSvg(i, t).replace('width="200" height="200"', 'x="137" y="103" width="50" height="50"');
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="-10 0 440 320" font-family="sans-serif">
<defs><clipPath id="cc${i}"><rect x="40" y="50" width="340" height="220" rx="36"/></clipPath></defs>
<g clip-path="url(#cc${i})"><rect x="40" y="50" width="340" height="220" fill="#1b191c"/><rect x="40" y="50" width="340" height="220" fill="${c}" opacity=".1"/>
${[40,54,68,82,96,110,124].map((r) => `<circle cx="392" cy="150" r="${r}" fill="none" stroke="#fff" opacity=".1"/>`).join('')}<circle cx="392" cy="150" r="30" fill="${c}"/></g>
<rect x="40" y="50" width="340" height="220" rx="36" fill="none" stroke="${c}" stroke-width="2"/>
<text x="62" y="88" font-size="16" font-weight="700" fill="#fff">MusicVerse</text>
<rect x="250" y="70" width="112" height="26" rx="13" fill="${c}" opacity=".3"/><text x="306" y="87" text-anchor="middle" font-size="11" font-weight="700" fill="#fff">${label}</text>
<rect x="62" y="114" width="100" height="100" rx="18" fill="#6b7280" stroke="${c}" stroke-width="2"/>${badge}
<text x="190" y="150" font-size="26" font-weight="700" fill="#fff">アジズ</text>
<text x="190" y="180" font-size="15" font-weight="700" fill="#fff">978     8     5</text><text x="190" y="196" font-size="10" fill="#aaa">Songs  Playlists  Likes</text>
<text x="62" y="238" font-size="10" fill="#aaa">Top artist</text><text x="62" y="254" font-size="14" font-weight="700" fill="#fff">RADWIMPS</text>
${Array.from({length: 20}, (_, k) => { const h = 6 + Math.abs(Math.sin(t*4 + k))*24; return `<rect x="${250+k*5.5}" y="${f(242-h/2)}" width="3" height="${f(h)}" rx="1.5" fill="${c}"/>`; }).join('')}
${decor(i, c, t)}
${[[30,100],[396,120],[120,296],[330,30]].map(([x,y],k) => i > 2 ? star(x, y, 9, c, Math.max(0, Math.sin(t*3+k*1.8))) : '').join('')}</svg>`;
}
