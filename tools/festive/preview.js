// node preview.js out.png   (needs @napi-rs/canvas) — draws the scenes side by side, to look at before converting.
const { createCanvas } = require(process.env.CANVAS || '@napi-rs/canvas'); const fs = require('fs'), path = require('path');
const { sin, cos, floor, min, max, abs } = Math, PI = Math.PI;
let g; const D = i => i, P = (...a) => a, mod = (a, b) => ((a % b) + b) % b;
const rndd = v => { const q = sin(v * 12.9898 + 78.233) * 43758.5453; return q - floor(q); }, rnd = i => rndd(i);
const PAL = [0xFF3B4E, 0xFFC83D, 0x35C46A, 0x3FA2FF, 0xB45CFF, 0xFF7BB0], PAL2 = [0xFFE08A, 0xFFD15C, 0xFFF2C2, 0x9AD8FF];
const pal = i => PAL[i % 6], pal2 = i => PAL2[i % 4];
const mixc = (a, b, f) => { f = max(0, min(1, f)); let r = 0; for (const k of [16, 8, 0]) { const x = (a >> k) & 255, y = (b >> k) & 255; r |= Math.round(x + (y - x) * f) << k; } return r; };
const css = (c, a) => `rgba(${(c >> 16) & 255},${(c >> 8) & 255},${c & 255},${max(0, min(1, a))})`;
const fill = (c, a) => { g.fillStyle = css(c, a); g.fill(); };
const oval = (c, a, x, y, rx, ry) => { g.beginPath(); g.ellipse(x, y, max(0, rx), max(0, ry), 0, 0, 2 * PI); fill(c, a); };
const ring = (c, a, x, y, rx, ry, lw) => { g.beginPath(); g.ellipse(x, y, rx, ry, 0, 0, 2 * PI); g.lineWidth = lw; g.strokeStyle = css(c, a); g.stroke(); };
const dome = (c, a, x, y, rx, ry) => { g.beginPath(); g.ellipse(x, y, rx, ry, 0, PI, 2 * PI); g.closePath(); fill(c, a); };
const rect = (c, a, x, y, w, h) => { g.fillStyle = css(c, a); g.fillRect(x, y, w, h); };
const rrect = (c, a, x, y, w, h, r) => { g.beginPath(); g.roundRect(x, y, w, h, r); fill(c, a); };
const poly = (c, a, p) => { g.beginPath(); for (let i = 0; i < p.length; i += 2) i ? g.lineTo(p[i], p[i + 1]) : g.moveTo(p[i], p[i + 1]); g.closePath(); fill(c, a); };
const tri = (c, a, ...p) => poly(c, a, p), quad = tri;
const line = (c, a, x1, y1, x2, y2, lw) => { g.beginPath(); g.moveTo(x1, y1); g.lineTo(x2, y2); g.lineCap = 'round'; g.lineWidth = lw; g.strokeStyle = css(c, a); g.stroke(); };
const arcline = (c, a, x1, y1, x, y, x2, y2, lw) => { g.beginPath(); g.moveTo(x1, y1); g.quadraticCurveTo(x, y, x2, y2); g.lineCap = 'round'; g.lineWidth = lw; g.strokeStyle = css(c, a); g.stroke(); };
const glow = (c, a, x, y, r) => { const q = g.createRadialGradient(x, y, 0, x, y, r); q.addColorStop(0, css(c, a)); q.addColorStop(1, css(c, 0)); g.fillStyle = q; g.beginPath(); g.arc(x, y, r, 0, 2 * PI); g.fill(); };
const grad3 = (a, b, c, x, y, w, h) => { const q = g.createLinearGradient(0, y, 0, y + h); q.addColorStop(0, css(a, 1)); q.addColorStop(.5, css(b, 1)); q.addColorStop(1, css(c, 1)); g.fillStyle = q; g.fillRect(x, y, w, h); };
const vfade = (c, a, x, y, w, h) => { const q = g.createLinearGradient(0, y, 0, y + h); q.addColorStop(0, css(c, 0)); q.addColorStop(.7, css(c, a)); q.addColorStop(1, css(c, 0)); g.fillStyle = q; g.fillRect(x, y, w, h); };
const starN = (n, k, c, a, x, y, r, rot) => { const p = []; for (let i = 0; i < n * 2; i++) { const q = i % 2 ? r * k : r, b = rot - PI / 2 + i * PI / n; p.push(x + cos(b) * q, y + sin(b) * q); } poly(c, a, p); };
const star4 = (c, a, x, y, r) => starN(4, .22, c, a, x, y, r, 0), star5 = (c, a, x, y, r, rot) => starN(5, .45, c, a, x, y, r, rot);
const hillY = (w, y, amp, f, ph, x) => y + amp * sin(x / w * 2 * PI * f + ph) + amp * .4 * sin(x / w * 2 * PI * f * 2.3 + ph * 1.7);
const hill = (c, a, w, h, y, amp, f, ph) => { g.beginPath(); g.moveTo(0, h); for (let i = 0; i <= 40; i++) g.lineTo(w * i / 40, hillY(w, y, amp, f, ph, w * i / 40)); g.lineTo(w, h); g.closePath(); fill(c, a); };
const at = (x, y, sx, sy, r) => { g.save(); g.translate(x, y); g.rotate(r); g.scale(sx, sy); }, end = () => g.restore();
const font = z => `800 ${z}px "DejaVu Sans"`;
const label = (s, c, a, x, y, z) => { g.font = font(z); g.textAlign = 'center'; g.textBaseline = 'middle'; g.fillStyle = css(c, a); g.fillText(s, x, y); };
let MSG = 'Believe in yourself. This is your year!'.split(' '); const words = () => MSG.length, word = i => MSG[i], wordw = (i, z) => { g.font = font(z); return g.measureText(MSG[i]).width; };
const count = () => '03:12:45', yearText = () => '2027', lastTen = () => '7';
eval(fs.readFileSync(path.join(__dirname, 'scene.js'), 'utf8') + ';globalThis.S={christmas,newYear,frontPass,midnight}');
const shots = eval(process.argv[3] || `[['c',390,844,8,7],['c',390,844,8,13],['c',390,844,8,18],['c',390,844,8,22],['e',390,844,8,22],['n',390,844,7,11],['n',390,844,7,22],['m',390,844,5,-4]]`);
const W = shots.reduce((a, s) => a + s[1] + 6, 0), H = Math.max(...shots.map(s => s[2])), cv = createCanvas(W, H); g = cv.getContext('2d'); let ox = 0;
for (const [k, w, h, t, hr] of shots) { g.save(); g.translate(ox, 0); g.beginPath(); g.rect(0, 0, w, h); g.clip();
  if (k == 'c') S.christmas(w, h, t, hr); if (k == 'e') S.newYear(w, h, t, hr, 1, 2027); if (k == 'n') S.newYear(w, h, t, hr, 0, 2027); if (k == 'm') { S.newYear(w, h, t, 0.1, 0, 2027); S.midnight(w, h, t, hr); }
  g.restore(); ox += w + 6; }
fs.writeFileSync(process.argv[2] || 'out.png', cv.toBuffer('image/png'));
