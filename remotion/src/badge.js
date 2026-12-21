// Badge vektor per lapisan. badgeSvg(index, detik) -> string SVG.
export const BADGES = [
  ['new','New Listener','#f4f4ff','#8d8fb5'],['lover','Tune Lover','#7cc4ff','#1f4fe0'],['beat','Beat Seeker','#8dff9a','#12a83c'],
  ['hunter','Song Hunter','#ffe08a','#e08600'],['groove','Groove Finder','#9cf6ff','#0a8fd8'],['collector','Melody Collector','#c7a0ff','#5a1fe0'],
  ['rhythm','Rhythm Keeper','#ff9be0','#d0108f'],['legend','Playlist Legend','#fff0a0','#e59a00'],['vinyl','Vinyl Master','#ff8f94','#d3132f'],
  ['harmony','Harmony Sage','#a5ffdc','#0c9f70'],['maestro','Sonic Maestro','#96e6ff','#0b6fe0'],['virtuoso','Music Virtuoso','#ffa6f8','#c016c4'],
  ['echo','Eternal Echo','#ffecb0','#d18b10'],['cosmic','Cosmic Verse','#aaa4ff','#3a22d8'],['infinity','Infinity','#fffbe6','#e8b64a'],
];

const n = (v) => +v.toFixed(2);
const star = (x, y, r, fill, o = 1) => {
  const k = r * 0.22;
  return `<path d="M${x} ${n(y-r)}L${n(x+k)} ${n(y-k)}L${n(x+r)} ${y}L${n(x+k)} ${n(y+k)}L${x} ${n(y+r)}L${n(x-k)} ${n(y+k)}L${n(x-r)} ${y}L${n(x-k)} ${n(y-k)}Z" fill="${fill}" opacity="${n(o)}"/>`;
};
const note = (x, y, f) => `<g transform="translate(${x} ${y})" fill="${f}"><ellipse cx="-14" cy="20" rx="11" ry="9"/><ellipse cx="18" cy="14" rx="11" ry="9"/><path d="M-7 20V-20L29 -28V14H23V-14L-3 -8V20Z"/></g>`;

function symbol(id, t, f) {
  const s = Math.sin, line = (w) => `fill="none" stroke="${f}" stroke-width="${w}" stroke-linecap="round" stroke-linejoin="round"`;
  switch (id) {
    case 'new': return `<path d="M-30 10V0A30 30 0 0 1 30 0V10" ${line(7)}/><rect x="-37" y="4" width="17" height="30" rx="8" fill="${f}"/><rect x="20" y="4" width="17" height="30" rx="8" fill="${f}"/>`;
    case 'lover': return note(0, n(s(t*4)*3), f);
    case 'beat': return [0,1,2,3,4,5,6].map((i) => {
      const c = Math.max(1, Math.round([3,4,6,7,5,4,3][i] + s(t*7 + i*1.7)*1.4));
      return Array.from({length: c}, (_, j) => `<rect x="${-36+i*11}" y="${26-j*8}" width="8" height="6" fill="${f}"/>`).join('');
    }).join('');
    case 'hunter': return `<g transform="rotate(${n(t*30%360)})"><circle r="34" ${line(4)}/><path d="M0 -44V-28M0 44V28M-44 0H-28M44 0H28" ${line(4)}/></g><g transform="scale(.7)">${note(-2, 0, f)}</g>`;
    case 'groove': return `<path d="M-42 2H-28L-20 -14L-12 20L-3 -36L6 30L14 -16L22 10L28 2H42" ${line(6)} stroke-dasharray="70 14" stroke-dashoffset="${n(-t*120)}"/>`;
    case 'collector': return `<rect x="-32" y="-24" width="44" height="46" rx="7" fill="${f}" opacity=".45" transform="rotate(${n(-14+s(t*2)*4)})"/><rect x="-18" y="-24" width="46" height="50" rx="8" fill="${f}" transform="rotate(8)"/><g transform="translate(5 2) scale(.55)">${note(0, 0, '#3b0d8f')}</g>`;
    case 'rhythm': return `<path d="M-12 -38H12L28 34H-28Z" ${line(6)}/><path d="M-21 20H21" ${line(5)}/><path d="M0 14V-32" ${line(4)} transform="rotate(${n(s(t*5)*26)} 0 14)"/>`;
    case 'legend': return `<path d="M-36 -18L-17 2L0 -30L17 2L36 -18L28 20H-28Z" fill="${f}"/><rect x="-28" y="25" width="56" height="8" rx="3" fill="${f}"/>` + [[-36,-22],[0,-35],[36,-22]].map(([x,y],i) => star(x, y, n(7+s(t*5+i*2)*3), '#fff')).join('');
    case 'vinyl': return `<g transform="rotate(${n(t*140%360)})"><circle r="42" fill="#17070b" stroke="${f}" stroke-width="3"/><path d="M-32 0A32 32 0 0 1 0 -32M32 0A32 32 0 0 1 0 32M-24 0A24 24 0 0 1 0 -24M24 0A24 24 0 0 1 0 24" ${line(2)}/><circle r="14" fill="${f}"/><circle r="4" fill="#17070b"/></g>`;
    case 'harmony': return [[0,-16],[-18,14],[18,14]].map(([x,y],i) => `<circle cx="${x}" cy="${y}" r="${n(22+s(t*3+i*2.1)*2)}" ${line(5)}/>`).join('');
    case 'maestro': return `<path d="M-36 -13H-20L0 -32V32L-20 13H-36Z" fill="${f}"/>` + [0,1,2].map((i) => `<path d="M${10+i*11} ${-12-i*9}Q${22+i*13} 0 ${10+i*11} ${12+i*9}" ${line(6)} opacity="${n(.35+.65*Math.max(0, s(t*6-i*1.3)))}"/>`).join('');
    case 'virtuoso': return `<path d="M-24 -26H24L40 -6L0 36L-40 -6Z" fill="${f}"/><path d="M-40 -6H40M-24 -26L-14 -6L0 36L14 -6L24 -26M-14 -6L0 -26L14 -6" fill="none" stroke="#fff" stroke-opacity=".55" stroke-width="2"/>` + star(-14, -16, n(9*Math.abs(s(t*3))), '#fff');
    case 'echo': { const p = (t/3) % 1; return `<path d="M-24 -38H24M-24 38H24" ${line(7)}/><path d="M-18 -34C-18 -10 -4 -8 -4 0S-18 10 -18 34M18 -34C18 -10 4 -8 4 0S18 10 18 34" ${line(4)}/><path d="M${n(-13*(1-p))} ${n(-22+p*18)}H${n(13*(1-p))}L0 -2Z" fill="${f}"/><path d="M${n(-15*p-2)} 33L0 ${n(33-p*20)}L${n(15*p+2)} 33Z" fill="${f}"/><path d="M0 -2V30" ${line(2)} stroke-dasharray="3 5" stroke-dashoffset="${n(-t*30)}"/>`; }
    case 'cosmic': return `<circle r="26" fill="${f}"/><g transform="rotate(-18)"><ellipse rx="44" ry="11" ${line(5)} stroke-dasharray="90 12" stroke-dashoffset="${n(t*60)}"/></g>`;
    default: return `<path id="inf" d="M0 0C-12 -20 -40 -22 -40 0S-12 20 0 0S40 -22 40 0S12 20 0 0Z" ${line(9)}/><path d="M0 0C-12 -20 -40 -22 -40 0S-12 20 0 0S40 -22 40 0S12 20 0 0Z" fill="none" stroke="#fff" stroke-width="4" stroke-linecap="round" stroke-dasharray="30 210" stroke-dashoffset="${n(-t*100)}"/>`;
  }
}

export function badgeSvg(i, t) {
  const [id, , a, b] = BADGES[i];
  const g = `url(#g-${id})`;
  const p = (Math.sin(t*3 + i) + 1) / 2;
  // garis orbit: separuh belakang di balik piringan, separuh depan di atasnya, dengan kilatan berjalan
  const orbit = (rx, ry, rot, half, w, speed) => {
    const d = `M${-rx} 0A${rx} ${ry} 0 0 ${half} ${rx} 0`;
    return `<g transform="translate(100 100) rotate(${n(rot + Math.sin(t*1.3)*3)})" fill="none" stroke-linecap="round"><path d="${d}" stroke="${g}" stroke-width="${w}"/><path d="${d}" stroke="#fff" stroke-width="${w*.7}" stroke-dasharray="26 400" stroke-dashoffset="${n(-((t*speed + i*37) % 426))}"/></g>`;
  };
  const shards = Array.from({length: 7}, (_, k) =>
    `<path d="M64 -5L${n(78 + Math.sin(t*4 + k*2)*5)} 0L64 6Z" transform="translate(100 100) rotate(${n(k*51.4 + t*14)})" fill="${g}" opacity=".55"/>`).join('');
  const dots = [[24,44],[178,56],[38,164],[170,150]].map(([x,y],k) => star(x, y, 6, a, Math.max(0, Math.sin(t*4 + k*1.7 + i)))).join('');
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 200" width="200" height="200">
<defs><linearGradient id="g-${id}" gradientUnits="userSpaceOnUse" x1="-60" y1="-60" x2="140" y2="160"><stop offset="0" stop-color="${a}"/><stop offset="1" stop-color="${b}"/></linearGradient>
<radialGradient id="h-${id}"><stop offset=".55" stop-color="${b}" stop-opacity=".7"/><stop offset="1" stop-color="${b}" stop-opacity="0"/></radialGradient></defs>
<circle cx="100" cy="100" r="${n(86 + p*12)}" fill="url(#h-${id})" opacity="${n(.45 + p*.4)}"/>
${shards}${orbit(94, 28, -22, 1, 3, 190)}${orbit(88, 20, -10, 1, 1.5, 130)}
<circle cx="100" cy="100" r="64" fill="#0c0a18"/><circle cx="100" cy="100" r="60" fill="${b}" opacity=".22"/>
<circle cx="100" cy="100" r="65" fill="none" stroke="${a}" stroke-width="7"/><circle cx="100" cy="100" r="58" fill="none" stroke="${b}" stroke-width="2"/>
<circle cx="100" cy="100" r="65" fill="none" stroke="#fff" stroke-width="3" stroke-dasharray="44 365" stroke-dashoffset="${n(-((t*150) % 409))}"/>
<g transform="translate(100 100)">${symbol(id, t, a)}</g>
${orbit(94, 28, -22, 0, 4, 190)}${orbit(88, 20, -10, 0, 2, 130)}
${star(100, 35, n(10 + p*4), a)}${star(100, 165, n(14 - p*4), a)}${dots}</svg>`;
}
