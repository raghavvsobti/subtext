/* Typing demo, reply modes, tap map and cost estimate. */
{
const $ = (s, r = document) => r.querySelector(s), $$ = (s, r = document) => [...r.querySelectorAll(s)];
const calm = matchMedia('(prefers-reduced-motion:reduce)').matches;
const el = (tag, text, cls) => { const e = document.createElement(tag); if (text != null) e.textContent = text; if (cls) e.className = cls; return e; };

/* ---------- a small copy of the app's autocorrect ---------- */
const ROWS = [['qwertyuiop', 0], ['asdfghjkl', .5], ['zxcvbnm', 1.5]], pos = {};
ROWS.forEach(([r, o], y) => [...r].forEach((c, x) => { pos[c] = [x + o + .5, y]; }));
const near = (a, b) => pos[a] && pos[b] && a !== b && Math.abs(pos[a][1] - pos[b][1]) <= 1 && Math.abs(pos[a][0] - pos[b][0]) <= 1.01;
const vowel = (c) => 'aeiou'.includes(c);
let freq = new Map(), byLen = [], fixed = new Map();
const loaded = fetch('lib/words.txt').then((r) => r.text()).then((t) => {
  const lines = t.split('\n');
  lines[0].slice(1).split(' ').forEach((p) => { const [a, b] = p.split('='); if (b) fixed.set(a, b.replaceAll('_', ' ')); });
  for (const l of lines.slice(1)) { const [w, f] = l.split(' '); freq.set(w, +f); (byLen[w.length] ||= []).push(w); }
}).catch(() => {});
function cost(a, b, max) {
  let p2 = [], p1 = Array.from({ length: b.length + 1 }, (_, i) => i), cur;
  for (let i = 1; i <= a.length; i++) {
    cur = [i]; let low = i; const x = a[i - 1];
    for (let j = 1; j <= b.length; j++) {
      const y = b[j - 1], sub = x === y ? 0 : near(x, y) ? .5 : vowel(x) && vowel(y) ? .7 : 1;
      let v = Math.min(p1[j] + (i > 1 && x === a[i - 2] ? .6 : 1), cur[j - 1] + (j > 1 && y === b[j - 2] ? .6 : 1), p1[j - 1] + sub);
      if (i > 1 && j > 1 && x === b[j - 2] && a[i - 2] === y && x !== y) v = Math.min(v, p2[j - 2] + .7);
      cur[j] = v; if (v < low) low = v;
    }
    if (low > max) return 99;
    p2 = p1; p1 = cur;
  }
  return p1[b.length];
}
function fix(word) {
  const w = word.toLowerCase(), cap = (s) => word[0] !== w[0] ? s[0].toUpperCase() + s.slice(1) : s;
  if (fixed.has(w)) { const f = fixed.get(w); return f === word ? null : cap(f); }
  if (w.length < 3 || !/^[a-z]+$/.test(w) || freq.has(w) || /(.)\1$/.test(w) && /(.)\1\1$/.test(w)) return null;
  const within = (c) => { const l = [...c]; return [...w].every((x) => { const i = l.indexOf(x); if (i < 0) return false; l.splice(i, 1); return true; }); };
  const max = w.length > 3 ? 2 : 1, floor = w.length > 5 ? 3 : w.length > 3 ? 4 : 5.2;
  let best = null, top = -99;
  for (let n = w.length - 2; n <= w.length + 2; n++) for (const c of byLen[n] || []) {
    const f = freq.get(c); if (f < floor) continue;
    if (f - 1.5 < top) break;                       // each list runs from common to rare
    const k = cost(w, c, max); if (k > max || (w.length < 6 && k > 1 && (f < 5 || !within(c)))) continue;
    const s = f - 3 * k; if (s > top) { top = s; best = c; }
  }
  return best && cap(best === 'i' ? 'I' : best);
}
const complete = (p) => { const out = []; if (p.length > 1) for (const w of freq.keys()) if (w.length > p.length && w.startsWith(p.toLowerCase())) { out.push(w); if (out.length > 2) break; } return out; };

/* ---------- the message box ---------- */
let text = '', marks = [], mine = false, plan = null;
const field = $('#field'), typed = $('#typed'), slots = $$('#strip button');
const last = () => (text.match(/[A-Za-z']+$/) || [''])[0];
function draw() {
  typed.textContent = '';
  if (marks.length) text.split(/(\s+)/).forEach((t) => typed.append(marks.includes(t.replace(/[.,!?]+$/, '')) ? el('mark', t) : t));
  else typed.append(text);
  typed.append(el('i'));
  const w = last(); plan = null;
  let s = ['', '', ''];
  if (w && !marks.length) { const f = w.length > 2 || fixed.has(w.toLowerCase()) ? fix(w) : null; if (f) { plan = f; s = ['“' + w + '”', f, '']; } else s = complete(w); }
  slots.forEach((b, i) => { b.textContent = s[i] || ''; b.className = plan && i === 1 ? 'fix' : ''; b.disabled = !s[i]; });
}
const swap = (to) => { const w = last(); text = text.slice(0, text.length - w.length) + to; };
function fixAll() {
  const body = text.replace(/\.+$/, ''), ch = [];
  const parts = body.split(/([A-Za-z']+)/); text = parts.map((p, i) => { const f = i % 2 ? fix(p) : null; if (f) { ch.push(...f.split(' ')); return f; } return p; }).join('');
  marks = ch; draw();
}
function press(k, quiet) {
  window.dispatchEvent(new CustomEvent('key', { detail: k }));
  marks = [];
  if (k === 'back') text = text.slice(0, -1);
  else if (k === 'enter') text = '';
  else if (k === 'space') { if (plan && !quiet) swap(plan); if (text) text += ' '; }
  else if (/^[a-z.,'!?0-9]$/i.test(k)) { if (text.length < 78) text += k; if (text.endsWith('....')) return fixAll(); }
  draw();
}
const take = () => { if (!mine) { mine = true; text = ''; marks = []; draw(); } };
slots.forEach((b, i) => b.addEventListener('click', () => {
  const t = b.textContent; if (!t) return; mine = true;
  if (plan && i === 0) { text += ' '; } else { swap(t); text += ' '; } draw();
}));
let seen = true; new IntersectionObserver((e) => { seen = e[0].isIntersecting; }).observe($('#bench'));
addEventListener('keydown', (e) => {
  if (!seen || e.ctrlKey || e.metaKey || e.altKey) return;
  const a = document.activeElement, here = a === field;
  if (!here && a && a !== document.body && a.matches('button,a,input')) return;
  let k = e.key.length === 1 ? e.key : { Backspace: 'back', Enter: 'enter' }[e.key]; if (e.key === ' ') k = 'space';
  if (!k || (!here && !(mine && text) && !/^[a-z]$/i.test(k))) return;
  e.preventDefault(); take(); press(k);
});
field.addEventListener('click', () => { take(); field.focus(); });
window.tapKey = (k) => { take(); press(k); };

/* the self-playing line, until the visitor types */
const LINE = 'i shlud definately come tommorow....', wait = (ms) => new Promise((r) => setTimeout(r, ms));
let run = 0;
async function play() {
  const id = ++run; mine = false; text = ''; marks = []; draw(); await loaded;
  for (const c of LINE) {
    while (!seen || document.hidden) await wait(300);
    if (mine || id !== run) return;
    press(c === ' ' ? 'space' : c, true); await wait(c === '.' ? 210 : 70 + Math.random() * 70);
  }
}
$('#dots').addEventListener('click', play);
(async () => {
  await loaded;
  if (calm) { text = LINE.slice(0, -4); fixAll(); return; }
  await wait(900);
  for (let i = 0; i < 3 && !mine; i++) { const id = run + 1; await play(); await wait(6500); if (run !== id) return; }
})();
/* plain keys for browsers without WebGL */
[...ROWS.map((r) => [...r[0]]), ['.', 'space', 'back']].forEach((r) => { const d = el('div'); r.forEach((c) => { const b = el('button', { back: '⌫', space: 'space' }[c] || c); b.type = 'button'; if (c === 'space') b.style.cssText = 'flex:5;max-width:none'; b.onclick = () => window.tapKey(c); d.append(b); }); $('#flat').append(d); });

/* ---------- reply modes ---------- */
const M = [
['Rizz', '#ff5c8a', 'Maya', ['ok but you still owe me that coffee', 'and I keep receipts'], [['Playful tease', 'receipts? bold of you to assume I wasn’t stalling to see you twice'], ['Real interest', 'I’ve been thinking about it since you said oat milk is a personality. thursday?'], ['Bold move', 'saturday, 11, your favourite place. I’m paying the debt with interest']]],
['Sincere', '#f0abfc', 'Leena', ['I got the job!!', 'still can’t believe it'], [['Warm', 'I can. You worked for this for months. So happy for you.'], ['Thoughtful', 'You nearly didn’t apply, remember? I’m glad you did. What are you most excited about?'], ['Light touch', 'Congratulations. I’d like to formally request a celebration dinner.']]],
['Friend', '#2dd4bf', 'Kabir', ['bro this week is finishing me', 'need to get out'], [['Joke', 'same, my laptop and I are in couples therapy'], ['Real talk', 'that bad? call me tonight if you want to vent'], ['Make a plan', 'friday, food, no phones. I’ll book']]],
['Work', '#60a5fa', 'Daniel', ['Any update on the draft?', 'Client is asking'], [['Direct', 'It’s nearly done. You’ll have it by 4 pm today.'], ['Diplomatic', 'Thanks for checking. I’m on the last section and will send it by 4 pm.'], ['Next step', 'By 4 pm. Could you confirm the client’s preferred format?']]],
['Family', '#fbbf24', 'Maa', ['Have you eaten?', 'You never call these days'], [['Warm', 'Just ate, Maa. I miss you too. Calling tonight.'], ['Reassuring', 'All good here, only busy. I’m eating properly, promise.'], ['Practical', 'Is 8 pm your time okay for a call?']]],
['Peace', '#4ade80', 'Sana', ['you always do this', 'I was waiting for an hour'], [['Hear them', 'An hour is a long time to wait. I get why you’re upset.'], ['Own it', 'You’re right, I should have told you I was late. I’m sorry.'], ['Reset', 'Can I make it up to you tomorrow? I’ll come to you.']]],
['Closer', '#a78bfa', 'Mr Rao', ['Your quote is higher than the others', 'Can you do better?'], [['Ask first', 'What matters most to you here, the price or the delivery date?'], ['Restate value', 'It includes setup and support, which are often billed separately.'], ['Next step', 'Shall we take 10 minutes tomorrow and fit the scope to your budget?']]],
['Revive', '#fb923c', 'Noor', ['haha will tell you after the trip!', '3 weeks ago'], [['Callback', 'okay the trip is long over and I was promised a story'], ['Fresh hook', 'just walked past that ramen place. it still smells like a good decision'], ['Easy question', 'mountains or beach, now that you’ve done both?']]],
['Roast', '#f87171', 'Zain', ['I’m basically a chef now', 'made toast without burning it'], [['Witty', 'michelin called, they want the butter ratio'], ['Deadpan', 'incredible. cereal next?'], ['Self-aware', 'says a lot that I’m impressed and also hungry']]],
];
const sec = $('.replies'), talk = $('#talk'), opts = $('#opts');
function mode(i) {
  const [, col, who, msgs, reps] = M[i];
  sec.style.setProperty('--mode', col); $$('#modes button').forEach((b, k) => b.setAttribute('aria-pressed', k === i));
  $('#who').textContent = who; $('#ava').textContent = who.replace('Mr ', '')[0]; talk.textContent = ''; opts.textContent = '';
  msgs.forEach((m) => talk.append(el('p', m)));
  reps.forEach(([tag, t]) => { const b = el('button'); b.type = 'button'; b.append(el('span', tag), t); b.onclick = () => { $('.me', talk)?.remove(); talk.append(el('p', t, 'me new')); }; opts.append(b); });
}
M.forEach(([n], i) => { const b = el('button', n); b.type = 'button'; b.onclick = () => mode(i); $('#modes').append(b); });
mode(0);

/* ---------- where the thumb landed ---------- */
const W = [['hrlli', 'hello', [1, 4]], ['sneyenxe', 'sentence', [1, 2, 3, 6]], ['fir', 'for', [1]], ['wxample', 'example', [0]]];
const NS = 'http://www.w3.org/2000/svg', svg = $('#taps'), K = 70;
const at = (c) => [pos[c][0] * K, pos[c][1] * 112 + 66];
const s = (n, a, t) => { const e = document.createElementNS(NS, n); for (const k in a) e.setAttribute(k, a[k]); if (t) e.textContent = t; svg.append(e); return e; };
function taps(i) {
  const [bad, good, miss] = W[i]; svg.textContent = ''; $$('#words button').forEach((b, k) => b.setAttribute('aria-pressed', k === i));
  // where the letters of the two words part ways
  const slip = miss.filter((k) => good[k]);
  for (const c in pos) { const [x, y] = at(c), hit = good.includes(c);
    s('rect', { x: x - 31, y: y - 50, width: 62, height: 100, rx: 14, fill: hit ? '#ffd9e4' : '#f3f2f4' });
    s('text', { x, y: y + 9, 'text-anchor': 'middle', 'font-size': 28, 'font-weight': hit ? 700 : 400, fill: hit ? '#17131a' : '#8b8490', 'font-family': 'Host,Arial' }, c); }
  [...bad].forEach((c, k) => {
    const g = good[k], [x, y] = at(c), wrong = slip.includes(k) && g !== c, [gx, gy] = wrong ? at(g) : [x, y];
    const px = wrong ? x * .56 + gx * .44 : x + 17, py = wrong ? y * .56 + gy * .44 : y + 26;
    if (wrong) s('path', { d: `M${px} ${py}L${gx + (x - gx) * .16} ${gy + (y - gy) * .16}`, stroke: '#b3164a', 'stroke-width': 4, 'stroke-linecap': 'round' });
    s('circle', { cx: px, cy: py, r: wrong ? 15 : 12, fill: wrong ? '#b3164a' : '#17131a' });
    s('text', { x: px, y: py + 5, 'text-anchor': 'middle', 'font-size': 14, 'font-weight': 700, fill: '#fff', 'font-family': 'Host,Arial' }, k + 1);
  });
}
W.forEach(([a, b], i) => { const x = el('button'); x.type = 'button'; x.append(el('s', a), el('b', b)); x.onclick = () => taps(i); $('#words').append(x); });
taps(0);

/* ---------- cost ---------- */
const P = [[.10, .50], [.10, .40]]; let model = 0; const n = $('#n');
function money() {
  const usd = n.value * 30 * (1100 * P[model][0] + 300 * P[model][1]) / 1e6;
  $('#sum').textContent = '$' + usd.toFixed(2); $('#aed').textContent = 'a month, about AED ' + (usd * 3.6725).toFixed(2); $('#nv').textContent = n.value; n.style.setProperty('--p', (n.value - 5) / 2.95 + '%');
}
n.addEventListener('input', money); $$('#seg button').forEach((b, i) => b.onclick = () => { model = i; $$('#seg button').forEach((c, k) => c.setAttribute('aria-pressed', k === i)); money(); }); money();
draw();
}
