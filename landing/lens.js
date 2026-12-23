/* The glass: a Skia runtime shader (CanvasKit). Two pictures go in, what was written and what was meant, and the lens bends one into the other.
   Until Skia arrives, or if it cannot, a plain round window does the same job in CSS. */
{
const box = document.getElementById('glass'), over = box.querySelector('.over'), under = box.querySelector('.under'), btn = document.getElementById('all');
const calm = matchMedia('(prefers-reduced-motion:reduce)').matches;
let W = 0, H = 0, R = 150, x = 0, y = 0, tx = 0, ty = 0, vx = 0, vy = 0, held = 0, lines = [], on = false, raf = 0, paint = null;
const SKSL = `
uniform shader top; uniform shader low; uniform float2 p; uniform float2 v; uniform float r; uniform float t;
half4 main(float2 xy) {
  float2 q = xy - p;
  float sp = min(length(v) / 900.0, 0.32); float2 dir = length(v) > 1.0 ? normalize(v) : float2(1.0, 0.0);
  float along = dot(q, dir); float2 side = q - dir * along; q = dir * along / (1.0 + sp) + side * (1.0 + sp * 0.6);
  float a = atan(q.y, q.x);
  float rr = r * (1.0 + 0.012 * sin(a * 3.0 + t * 1.3) + 0.009 * sin(a * 5.0 - t * 1.7));
  float d = length(q) / rr;
  half4 base = top.eval(xy);
  float shade = smoothstep(1.28, 1.0, length(q - float2(0.0, r * 0.1)) / rr);
  base.rgb *= 1.0 - 0.55 * shade;
  if (d >= 1.0) return base;
  float bend = pow(d, 5.0);
  float2 n = q / max(length(q), 0.001);
  float2 s = xy - (xy - p) * 0.06 - n * bend * r * 0.24;
  float split = bend * r * 0.012;
  half4 c = low.eval(s);
  c.r = low.eval(s - n * split).r; c.b = low.eval(s + n * split).b;
  float light = dot(n, normalize(float2(-0.6, -0.8)));
  c.rgb += half(pow(d, 14.0) * max(light, 0.0) * 0.75);
  c.rgb -= half(pow(d, 9.0) * max(-light, 0.0) * 0.28);
  float glow = smoothstep(0.34, 0.0, length(q / rr - float2(-0.42, -0.58))); c.rgb += half(glow * 0.13);
  float edge = smoothstep(1.0, 1.0 - 2.2 / rr, d);
  return mix(base, half4(clamp(c.rgb, 0.0, 1.0), 1.0), half(edge));
}`;
function measure() { W = box.clientWidth; H = box.clientHeight; R = Math.max(132, Math.min(225, W * .17)); const b = box.getBoundingClientRect(), g = document.createRange(); lines = [...under.children].map((l) => { g.selectNodeContents(l); const r = g.getBoundingClientRect(); return [r.left - b.left, r.width, r.top - b.top + r.height / 2]; }); if (!tx) { tx = x = lines[0][0] + Math.min(R * .75, lines[0][1] / 2); ty = y = lines[0][2]; } css(); }
function css() { under.style.setProperty('--x', x + 'px'); under.style.setProperty('--y', y + 'px'); under.style.setProperty('--r', R + 'px'); }
const move = (e) => { const b = box.getBoundingClientRect(); tx = e.clientX - b.left; ty = e.clientY - b.top; held = performance.now() + 2600; wake(); };
box.addEventListener('pointermove', move); box.addEventListener('pointerdown', move);
function wake() { if (!raf && on) raf = requestAnimationFrame(tick); }
function tick(t) {
  raf = 0;
  if (t > held && !calm) { const k = t / 1000; const [l, w, cy] = lines[Math.floor(k / 4) % 4], a = l + Math.min(R * .75, w / 2), z = Math.max(a, l + w - R * .7); tx = a + (z - a) * Math.min(1, Math.max(0, (k % 4 - 1.2) / 2)); ty = cy; }   // drifts by itself when left alone
  const ox = x, oy = y, f = calm ? 1 : t > held ? .055 : .17; x += (tx - x) * f; y += (ty - y) * f; vx += ((x - ox) * 60 - vx) * .2; vy += ((y - oy) * 60 - vy) * .2;
  paint ? paint(t / 1000) : css();
  if (on && (!calm || Math.abs(x - tx) > .5)) raf = requestAnimationFrame(tick);
}
new IntersectionObserver((e) => { on = e[0].isIntersecting; wake(); }).observe(box);
btn.addEventListener('click', () => { const a = box.classList.toggle('all'); btn.setAttribute('aria-pressed', a); btn.textContent = a ? 'Back to the glass' : 'Show every meaning'; });

function skia() {
  const tag = document.createElement('script'); tag.src = 'lib/canvaskit.js';
  tag.onload = () => window.CanvasKitInit({ locateFile: (f) => 'lib/' + f }).then(async (CK) => {
    const fx = CK.RuntimeEffect.Make(SKSL, (m) => console.warn(m)); if (!fx) return;
    await document.fonts.load('600 60px Host');
    const cv = document.createElement('canvas'); cv.setAttribute('aria-hidden', 'true'); box.append(cv);
    let surf = null, imgs = [], sh = [], dpr = 1; const pen = new CK.Paint();
    const picture = (list, ground) => {
      const c = document.createElement('canvas'); c.width = cv.width; c.height = cv.height; const g = c.getContext('2d'); g.scale(dpr, dpr);
      const st = getComputedStyle(list); g.fillStyle = ground; g.fillRect(0, 0, W, H); g.fillStyle = st.color; g.font = `600 ${st.fontSize} Host, Arial`; g.letterSpacing = st.letterSpacing; g.textBaseline = 'middle';
      const b = box.getBoundingClientRect(); for (const li of list.children) { const r = li.getBoundingClientRect(); g.fillText(li.textContent, r.left - b.left, r.top - b.top + r.height / 2); }
      return CK.MakeImageFromCanvasImageSource(c);
    };
    const build = () => {
      measure(); dpr = Math.min(devicePixelRatio, 2); cv.width = W * dpr; cv.height = H * dpr;
      surf?.delete(); sh.forEach((s) => s.delete()); imgs.forEach((i) => i.delete());
      surf = CK.MakeWebGLCanvasSurface(cv) || CK.MakeSWCanvasSurface(cv); if (!surf) return false;
      imgs = [picture(over, '#17131a'), picture(under, '#ff5c8a')];
      sh = imgs.map((i) => i.makeShaderOptions(CK.TileMode.Clamp, CK.TileMode.Clamp, CK.FilterMode.Linear, CK.MipmapMode.None)); return true;
    };
    if (!build()) { cv.remove(); return; }
    paint = (t) => {
      const s = fx.makeShaderWithChildren([x * dpr, y * dpr, vx * dpr, vy * dpr, R * dpr, t], sh); pen.setShader(s);
      surf.getCanvas().drawPaint(pen); surf.flush(); s.delete();
    };
    paint(0); box.classList.add('sk'); wake(); if (calm) paint(0);
    let timer; addEventListener('resize', () => { clearTimeout(timer); timer = setTimeout(() => { if (build()) paint(0); }, 200); });
  }).catch((e) => console.warn('Skia unavailable', e));
  document.head.append(tag);
}
measure(); addEventListener('resize', measure);
const io = new IntersectionObserver((e) => { if (e[0].isIntersecting) { io.disconnect(); skia(); } }, { rootMargin: '900px' }); io.observe(box);
}
