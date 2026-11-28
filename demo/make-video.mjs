// Generates the demo scene (demo/video/compositions/demo.html) from the real
// screenshots and poster positions captured by demo/capture.mjs.
// Usage: node demo/make-video.mjs
import { readFileSync, writeFileSync, mkdirSync, copyFileSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = join(dirname(fileURLToPath(import.meta.url)), '..');
const VIDEO = join(ROOT, 'demo/video');
const data = JSON.parse(readFileSync(join(ROOT, 'demo/posters.json'), 'utf8'));

mkdirSync(join(VIDEO, 'assets'), { recursive: true });
mkdirSync(join(VIDEO, 'compositions'), { recursive: true });
for (const f of ['before.png', 'after-sorted.png']) copyFileSync(join(ROOT, 'docs/images', f), join(VIDEO, 'assets', f));

// Layout: the 1600x1000 screenshot shown at 0.78 inside a macOS-style window.
const S = 0.78, CW = data.width * S, CH = data.height * S;      // 1248 x 780
const BAR = 30, WX = (1920 - CW) / 2, WY = 52;
const PAD = 16, TITLE_H = 64;                                    // tile = poster + title underneath

const ratingOf = Object.fromEntries(data.after.map((p) => [p.id, p.rating]));
const sortedIndex = Object.fromEntries(data.sorted.map((p, i) => [p.id, i]));
const beforeIds = new Set(data.before.map((p) => p.id));

const tile = (p, img, id, badge) => `
          <div class="tile${img === 'before.png' ? '' : ' new'}" id="${id}" style="left:${p.x - PAD}px;top:${p.y}px;width:${p.w + 2 * PAD}px;height:${p.h + TITLE_H}px;background-image:url(assets/${img});background-position:${-(p.x - PAD)}px ${-p.y}px;">${
  badge ? `<span class="badge" data-layout-allow-occlusion style="right:${PAD + 6}px">★ ${badge}</span>` : ''}</div>`;

const beforeTiles = data.before.map((p, i) => tile(p, 'before.png', `demo-t${i}`, ratingOf[p.id]));
const newTiles = data.sorted.map((p, i) => (beforeIds.has(p.id) ? '' : tile(p, 'after-sorted.png', `demo-n${i}`, null))).filter(Boolean);

// Movement plan for the sort.
const moves = data.before.map((p, i) => {
  const s = data.sorted.find((q) => q.id === p.id);
  return s ? { sel: `#demo-t${i}`, x: s.x - p.x, y: s.y - p.y, order: sortedIndex[p.id] } : { sel: `#demo-t${i}`, leave: true, order: 99 + i };
});
const arrivals = data.sorted.map((p, i) => (beforeIds.has(p.id) ? null : { sel: `#demo-n${i}`, order: i })).filter(Boolean);
const b = data.button;
const BTN_ON = { x: b.x - 18, w: b.w + 18 };   // the "Sorted by IMDb" label is wider

const words = (text) => text.split(' ').map((w) => `<span class="w">${w}</span>`).join(' ');
const caption = (id, tag, text) =>
  `<div class="cap" id="${id}"><span class="tag tag-${tag.toLowerCase()}">${tag}</span><span class="line">${words(text)}</span></div>`;

const html = `<template>
  <style>
    #root { position: absolute; inset: 0; overflow: hidden; font-family: Inter, sans-serif; color: #fff; }
    #demo-wall { position: absolute; inset: 0;
      background: radial-gradient(circle at 18% 12%, #3a2a8c 0%, transparent 48%),
                  radial-gradient(circle at 86% 92%, #1c3787 0%, transparent 52%), #0b0a1a; }
    #demo-window { position: absolute; left: ${WX}px; top: ${WY}px; width: ${CW}px; height: ${CH + BAR}px;
      border-radius: 14px; overflow: hidden; background: #15142d; opacity: 0;
      box-shadow: 0 40px 90px rgba(0,0,0,.6), 0 0 0 1px rgba(255,255,255,.09); }
    #demo-bar { position: absolute; left: 0; top: 0; right: 0; height: ${BAR}px; background: #1f1d38;
      display: flex; align-items: center; justify-content: center; font-size: 14px; color: rgba(255,255,255,.6); }
    #demo-bar i { position: absolute; top: 9px; width: 12px; height: 12px; border-radius: 50%; }
    #demo-viewport { position: absolute; left: 0; top: ${BAR}px; width: ${CW}px; height: ${CH}px; overflow: hidden; }
    #demo-cam { position: absolute; left: 0; top: 0; width: ${CW}px; height: ${CH}px; }
    #demo-content { position: absolute; left: 0; top: 0; width: ${data.width}px; height: ${data.height}px;
      transform: scale(${S}); transform-origin: 0 0; overflow: hidden; }
    #demo-content img { position: absolute; left: 0; top: 0; width: ${data.width}px; height: ${data.height}px; }
    #demo-cover { position: absolute; left: 96px; top: 160px; width: 1090px; height: 840px; opacity: 0;
      background: radial-gradient(ellipse at 95% 10%, #1c1a40 0%, #16152f 45%, #121226 75%, #0d0c18 100%); }
    .tile { position: absolute; background-repeat: no-repeat; background-size: ${data.width}px ${data.height}px; }
    .tile.new { opacity: 0; }
    .badge { position: absolute; top: 6px; padding: 3px 6px; border-radius: 5px; background: #f5c518; color: #000;
      font-size: 12.5px; font-weight: 700; line-height: 1; box-shadow: 0 1px 4px rgba(0,0,0,.5); opacity: 0; }
    .btn { position: absolute; top: ${b.y}px; height: ${b.h}px; border-radius: ${b.h}px; display: flex; align-items: center;
      justify-content: center; font-size: 15px; font-weight: 500; white-space: nowrap; opacity: 0; }
    #demo-btn-off { left: ${b.x}px; width: ${b.w}px; background: rgba(255,255,255,.07); color: rgba(255,255,255,.92); }
    #demo-btn-on { left: ${BTN_ON.x}px; width: ${BTN_ON.w}px; background: #f5c518; color: #000; }
    #demo-sorted { opacity: 0; }
    #demo-cursor { position: absolute; left: 1320px; top: 780px; width: 34px; height: 34px; opacity: 0; }
    .cap { position: absolute; left: 0; right: 0; top: ${WY + BAR + CH + 34}px; display: flex; align-items: center;
      justify-content: center; gap: 18px; font-size: 40px; font-weight: 400; letter-spacing: -0.01em; }
    .cap .line { display: flex; gap: 11px; }
    .cap .w, .cap .tag { opacity: 0; }
    .tag { font-size: 20px; font-weight: 700; letter-spacing: .12em; padding: 7px 14px; border-radius: 8px; }
    .tag-before { background: rgba(255,255,255,.12); color: rgba(255,255,255,.85); }
    .tag-after { background: #f5c518; color: #000; }
    .hl { color: #f5c518; font-weight: 700; }
  </style>
  <div id="root" data-composition-id="demo" data-width="1920" data-height="1080">
    <div id="demo-wall"></div>
    <div id="demo-window">
      <div id="demo-bar"><i style="left:14px;background:#ff5f57"></i><i style="left:34px;background:#febc2e"></i><i style="left:54px;background:#28c840"></i>Stremio</div>
      <div id="demo-viewport" data-layout-allow-overflow data-layout-allow-overlap>
        <div id="demo-cam">
          <div id="demo-content" data-layout-allow-overflow data-layout-allow-overlap data-layout-allow-occlusion>
            <img id="demo-before" src="assets/before.png" alt="" />
            <div id="demo-cover"></div>${beforeTiles.join('')}${newTiles.join('')}
            <div class="btn" id="demo-btn-off">★ Sort by IMDb</div>
            <div class="btn" id="demo-btn-on">★ Sorted by IMDb</div>
            <img id="demo-sorted" src="assets/after-sorted.png" alt="" />
            <svg id="demo-cursor" viewBox="0 0 24 24"><path d="M4 2l15 11-6.5 1.2L16 21l-3 1.4-3.4-6.8L4 19z" fill="#fff" stroke="#000" stroke-width="1.4" stroke-linejoin="round"/></svg>
          </div>
        </div>
      </div>
    </div>
    ${caption('demo-cap1', 'BEFORE', "Stremio's Discover tab: no ratings")}
    ${caption('demo-cap2', 'AFTER', 'IMDb rating on every poster')}
    ${caption('demo-cap3', 'AFTER', 'One click to sort by IMDb rating')}
  </div>
  <script>
    const tl = gsap.timeline({ paused: true });
    const wordsIn = (cap, at) => {
      tl.fromTo(cap + ' .tag', { opacity: 0, filter: 'blur(6px)' }, { opacity: 1, filter: 'blur(0px)', duration: 0.16, ease: 'power4.out' }, at);
      gsap.utils.toArray(cap + ' .w').forEach((w, i) =>
        tl.fromTo(w, { opacity: 0, filter: 'blur(6px)' }, { opacity: 1, filter: 'blur(0px)', duration: 0.13, ease: 'power4.out' }, at + 0.08 + i * 0.067));
    };
    const capOut = (cap, at) =>
      tl.to([cap + ' .tag', cap + ' .w'], { opacity: 0, filter: 'blur(8px)', duration: 0.18, ease: 'power2.in' }, at);

    // 1. The app window opens.
    tl.fromTo('#demo-window', { opacity: 0.55, scale: 0.9, filter: 'blur(10px)' },
      { opacity: 1, scale: 1, filter: 'blur(0px)', duration: 0.9, ease: 'expo.out' }, 0.1);
    wordsIn('#demo-cap1', 0.7);
    capOut('#demo-cap1', 2.3);

    // 2. Punch in on the posters; IMDb badges land one by one.
    tl.fromTo('#demo-cam', { scale: 1 }, { scale: 1.75, duration: 0.7, ease: 'power2.inOut', transformOrigin: '182px 301px' }, 2.25);
    gsap.utils.toArray('#demo-content .tile .badge').forEach((el, i) =>
      tl.fromTo(el, { opacity: 0, scale: 0.35 }, { opacity: 1, scale: 1, duration: 0.45, ease: 'expo.out', transformOrigin: '100% 0%' }, 2.85 + i * 0.07));
    tl.fromTo('#demo-btn-off', { opacity: 0, filter: 'blur(8px)' }, { opacity: 1, filter: 'blur(0px)', duration: 0.2, ease: 'power4.out' }, 3.3);
    wordsIn('#demo-cap2', 2.95);
    tl.to('#demo-cam', { scale: 1, duration: 0.6, ease: 'power2.inOut' }, 4.45);
    capOut('#demo-cap2', 4.6);

    // 3. Click "Sort by IMDb".
    wordsIn('#demo-cap3', 4.85);
    tl.fromTo('#demo-cursor', { opacity: 0, x: 0, y: 0 }, { opacity: 1, duration: 0.15 }, 4.9);
    tl.to('#demo-cursor', { x: ${b.x + b.w / 2 - 1320 - 4}, y: ${b.y + b.h / 2 - 780 - 4}, duration: 0.8, ease: 'power2.inOut' }, 4.9);
    tl.to('#demo-btn-off', { scale: 0.94, duration: 0.07, ease: 'power2.in' }, 5.72);
    tl.to('#demo-cursor', { scale: 0.88, duration: 0.07, ease: 'power2.in' }, 5.72);
    tl.to('#demo-cursor', { scale: 1, duration: 0.14, ease: 'power2.out' }, 5.79);
    tl.to('#demo-btn-off', { opacity: 0, duration: 0.12 }, 5.8);
    tl.fromTo('#demo-btn-on', { opacity: 0, scale: 0.94 }, { opacity: 1, scale: 1, duration: 0.25, ease: 'power3.out' }, 5.8);

    // 4. Posters re-sort by rating.
    tl.to('#demo-cover', { opacity: 1, duration: 0.25, ease: 'power2.out' }, 5.95);
    ${moves.sort((a, c) => a.order - c.order).map((m, k) => m.leave
      ? `tl.to('${m.sel}', { y: 460, opacity: 0, duration: 0.6, ease: 'power3.in' }, ${(5.95 + 0.02 * (k % 8)).toFixed(2)});`
      : `tl.to('${m.sel}', { x: ${m.x}, y: ${m.y}, duration: 0.95, ease: 'power3.inOut' }, ${(5.95 + 0.035 * m.order).toFixed(3)});`).join('\n    ')}
    ${arrivals.map((a) => `tl.fromTo('${a.sel}', { y: 460, opacity: 0 }, { y: 0, opacity: 1, duration: 0.95, ease: 'power3.out' }, ${(6.1 + 0.035 * a.order).toFixed(3)});`).join('\n    ')}
    tl.to('#demo-cursor', { opacity: 0, duration: 0.2 }, 6.2);
    tl.to('#demo-sorted', { opacity: 1, duration: 0.3, ease: 'power1.inOut' }, 7.35);
    capOut('#demo-cap3', 8.6);

    // 5. Hand off to the end card.
    tl.to('#demo-window', { opacity: 0, scale: 0.94, filter: 'blur(12px)', duration: 0.45, ease: 'power3.in' }, 8.9);
    window.__timelines['demo'] = tl;
  </script>
</template>
`;
writeFileSync(join(VIDEO, 'compositions/demo.html'), html);
console.log('wrote compositions/demo.html:', beforeTiles.length, 'tiles,', newTiles.length, 'arrivals');
