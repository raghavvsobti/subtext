/* The porcelain keyboard: Three.js, one mesh per key, each on its own spring. */
import * as THREE from 'three';
import { RoundedBoxGeometry } from './lib/RoundedBoxGeometry.js';
import { RoomEnvironment } from './lib/RoomEnvironment.js';

const cv = document.getElementById('kb'), calm = matchMedia('(prefers-reduced-motion:reduce)').matches;
const fail = () => document.documentElement.classList.add('no3d');
let gl;
try { gl = new THREE.WebGLRenderer({ canvas: cv, antialias: true, alpha: true }); } catch { fail(); }
if (gl) start();

async function start() {
  await document.fonts.load('600 80px Host').catch(() => {});
  gl.toneMapping = THREE.NeutralToneMapping; gl.toneMappingExposure = .92;
  gl.shadowMap.enabled = true; gl.shadowMap.type = THREE.PCFSoftShadowMap;
  const scene = new THREE.Scene(), cam = new THREE.PerspectiveCamera(26, 1, .1, 100);
  const pm = new THREE.PMREMGenerator(gl); scene.environment = pm.fromScene(new RoomEnvironment(), .04).texture; scene.environmentIntensity = .62;
  const sun = new THREE.DirectionalLight(0xfff4f6, 2.5); sun.position.set(-5, 9, -3.5); sun.castShadow = true;
  sun.shadow.mapSize.set(2048, 2048); Object.assign(sun.shadow.camera, { left: -8, right: 8, top: 6, bottom: -6, far: 24 }); sun.shadow.radius = 5; sun.shadow.bias = -.0004; sun.shadow.normalBias = .02;
  scene.add(sun);
  const rig = new THREE.Group(); scene.add(rig);

  function soft() { const c = document.createElement('canvas'); c.width = 512; c.height = 300; const x = c.getContext('2d'); x.filter = 'blur(26px)'; x.fillStyle = 'rgba(46,22,50,.5)'; x.beginPath(); x.roundRect(76, 70, 360, 160, 20); x.fill(); return new THREE.CanvasTexture(c); }
  const porcelain = new THREE.MeshPhysicalMaterial({ color: 0xffffff, roughness: .34, clearcoat: .7, clearcoatRoughness: .22 });
  const grey = new THREE.MeshPhysicalMaterial({ color: 0xcfc9d2, roughness: .4, clearcoat: .5, clearcoatRoughness: .3 });
  const rose = new THREE.MeshPhysicalMaterial({ color: 0xff5c8a, roughness: .3, clearcoat: .8, clearcoatRoughness: .18 });
  const deck = new THREE.Mesh(new RoundedBoxGeometry(11.2, .62, 5.2, 6, .3), new THREE.MeshPhysicalMaterial({ color: 0x241d28, roughness: .48, metalness: .1, clearcoat: .35 }));
  deck.position.y = -.33; deck.castShadow = deck.receiveShadow = true; rig.add(deck);
  const floor = new THREE.Mesh(new THREE.PlaneGeometry(15.4, 9), new THREE.MeshBasicMaterial({ map: soft(), transparent: true, depthWrite: false, toneMapped: false })); floor.rotation.x = -Math.PI / 2; floor.position.set(.25, -.75, .35); scene.add(floor);

  const label = (t, col, w) => {
    const c = document.createElement('canvas'); c.height = 160; c.width = Math.round(160 * w); const x = c.getContext('2d');
    x.fillStyle = col; x.textAlign = 'center'; x.textBaseline = 'middle'; x.font = `${t.length > 1 ? 500 : 600} ${t.length > 1 ? 44 : 78}px Host, Arial`; x.fillText(t, c.width / 2, 82);
    const tx = new THREE.CanvasTexture(c); tx.colorSpace = THREE.SRGBColorSpace; tx.anisotropy = 8; return tx;
  };
  const keys = {}, hits = [], geo = {};
  const add = (id, t, x, row, w = 1, mat = porcelain, ink = '#17131a') => {
    const g = new THREE.Group(), kw = w - .1;
    const cap = new THREE.Mesh(geo[w] ||= new RoundedBoxGeometry(kw, .46, .98, 5, .15), mat); cap.castShadow = cap.receiveShadow = true;
    const face = new THREE.Mesh(new THREE.PlaneGeometry(kw, .98), new THREE.MeshBasicMaterial({ map: label(t, ink, kw / .98), transparent: true, toneMapped: false })); face.rotation.x = -Math.PI / 2; face.position.y = .2315;
    g.add(cap, face); g.position.set(x, .2, (row - 1.5) * 1.16); g.scale.setScalar(1); rig.add(g);
    cap.userData.id = id; hits.push(cap); keys[id] = { g, y: 0, v: 0, hold: 0 };
  };
  [...'qwertyuiop'].forEach((c, i) => add(c, c, i * 1.05 - 4.725, 0));
  [...'asdfghjkl'].forEach((c, i) => add(c, c, i * 1.05 - 4.2, 1));
  [...'zxcvbnm'].forEach((c, i) => add(c, c, i * 1.05 - 3.15, 2));
  add('shift', '⇧', -4.46, 2, 1.55, grey); add('back', '⌫', 4.46, 2, 1.55, grey);
  add('sym', '?123', -4.46, 3, 1.55, grey); add(',', ',', -3.15, 3); add('space', 'Subtext', 0, 3, 5.2, porcelain, '#8b8490'); add('.', '.', 3.15, 3); add('enter', 'Send', 4.46, 3, 1.55, rose);

  const hit = (id) => { const k = keys[id?.toLowerCase?.()]; if (k) { k.hold = performance.now() + 85; wake(); } };
  addEventListener('key', (e) => hit(e.detail));

  const ray = new THREE.Raycaster(), pt = new THREE.Vector2(); let mx = 0, my = 0, down = null;
  const pick = (e) => { const r = cv.getBoundingClientRect(); pt.set((e.clientX - r.left) / r.width * 2 - 1, -(e.clientY - r.top) / r.height * 2 + 1); ray.setFromCamera(pt, cam); return ray.intersectObjects(hits)[0]?.object.userData.id; };
  cv.addEventListener('pointerdown', (e) => { down = [pick(e), e.clientX, e.clientY]; if (down[0]) hit(down[0]); });
  cv.addEventListener('pointerup', (e) => { if (down?.[0] && Math.hypot(e.clientX - down[1], e.clientY - down[2]) < 14 && !['shift', 'sym'].includes(down[0])) window.tapKey(down[0]); down = null; });
  cv.addEventListener('pointermove', (e) => { if (e.pointerType === 'mouse') cv.style.cursor = pick(e) ? 'pointer' : 'default'; });
  if (!calm) addEventListener('pointermove', (e) => { if (e.pointerType !== 'mouse') return; mx = e.clientX / innerWidth - .5; my = e.clientY / innerHeight - .5; wake(); });

  function size() {
    const w = cv.clientWidth, h = cv.clientHeight; if (!w || !h) return;
    gl.setPixelRatio(Math.min(devicePixelRatio, 2)); gl.setSize(w, h, false); cam.aspect = w / h;
    const small = w < 900, pitch = small ? 1.02 : .72;                 // phones look down on it, desktops look across it
    const half = Math.tan(cam.fov * Math.PI / 360), wide = small ? 12 : Math.max(12.6, Math.min(15, 11.6 * w / 1000));
    const d = Math.max(wide / 2 / (half * cam.aspect), (small ? 5.4 : 4.6) / 2 / half);
    cam.position.set(0, Math.sin(pitch) * d, Math.cos(pitch) * d); cam.lookAt(0, 0, small ? 0 : .1); cam.updateProjectionMatrix(); wake();
  }
  new ResizeObserver(size).observe(cv);
  let on = true, raf = 0, before = 0, until = 0;
  new IntersectionObserver((e) => { on = e[0].isIntersecting; if (on) wake(); }).observe(cv);
  function wake() { until = performance.now() + 1400; if (!raf && on) { before = performance.now(); raf = requestAnimationFrame(tick); } }
  function tick(t) {
    raf = 0; const dt = Math.min(.033, Math.max(.001, (t - before) / 1000)); before = t;
    for (const id in keys) { const k = keys[id], goal = t < k.hold ? -.2 : 0; if (calm) k.y = goal; else { k.v += ((goal - k.y) * 900 - k.v * 34) * dt; k.y += k.v * dt; } k.g.position.y = .2 + k.y; }
    rig.rotation.y += (mx * .22 - rig.rotation.y) * .07; rig.rotation.x += (my * .07 - rig.rotation.x) * .07;
    gl.render(scene, cam);
    if (on && t < until) raf = requestAnimationFrame(tick);
  }
  cv.addEventListener('webglcontextlost', fail);
  size();
}
