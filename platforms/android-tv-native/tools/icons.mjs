// Turns Lucide icons (https://lucide.dev, ISC licence) into Android vector drawables for the app.
// Usage: node tools/icons.mjs <path to a lucide-react package>
// Writes app/src/main/res/drawable/ic_<name>.xml (24x24, 2px round strokes, white; tinted in code).
import { writeFileSync, mkdirSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const ICONS = ['play', 'plus', 'check', 'search', 'house', 'library', 'settings', 'user', 'hard-drive', 'server',
  'globe', 'volume-1', 'log-out', 'rotate-ccw', 'info', 'star', 'tv', 'list-video', 'clapperboard', 'chevron-up', 'chevron-down', 'compass', 'list-filter', 'arrow-down-wide-narrow', 'eye', 'eye-off', 'rows-3', 'download', 'pause', 'trash', 'fast-forward', 'captions', 'chevron-left', 'audio-lines', 'calendar', 'mic', 'delete', 'space', 'x', 'wifi-off', 'arrow-right', 'palette', 'mail', 'zap', 'grip-vertical', 'chevron-right', 'triangle-alert'];

const FILLED = ['play'];          // drawn solid, as Netflix's Play is
const lucide = process.argv[2];
if (!lucide) { console.error('usage: node tools/icons.mjs <lucide-react dir>'); process.exit(1); }
const out = join(dirname(fileURLToPath(import.meta.url)), '..', 'app', 'src', 'main', 'res', 'drawable');
mkdirSync(out, { recursive: true });

const n = (v) => Number(v ?? 0);
function toPath(tag, a) {
  switch (tag) {
    case 'path': return a.d;
    case 'circle': { const r = n(a.r), cx = n(a.cx), cy = n(a.cy);
      return `M${cx - r} ${cy}a${r} ${r} 0 1 0 ${2 * r} 0a${r} ${r} 0 1 0 ${-2 * r} 0`; }
    case 'ellipse': { const rx = n(a.rx), ry = n(a.ry), cx = n(a.cx), cy = n(a.cy);
      return `M${cx - rx} ${cy}a${rx} ${ry} 0 1 0 ${2 * rx} 0a${rx} ${ry} 0 1 0 ${-2 * rx} 0`; }
    case 'line': return `M${n(a.x1)} ${n(a.y1)}L${n(a.x2)} ${n(a.y2)}`;
    case 'polyline': case 'polygon': {
      const p = a.points.trim().split(/[\s,]+/).map(Number); let d = `M${p[0]} ${p[1]}`;
      for (let i = 2; i < p.length; i += 2) d += `L${p[i]} ${p[i + 1]}`;
      return tag === 'polygon' ? d + 'Z' : d; }
    case 'rect': { const x = n(a.x), y = n(a.y), w = n(a.width), h = n(a.height); const r = Math.min(n(a.rx ?? a.ry), w / 2, h / 2);
      if (!r) return `M${x} ${y}h${w}v${h}h${-w}Z`;
      return `M${x + r} ${y}h${w - 2 * r}a${r} ${r} 0 0 1 ${r} ${r}v${h - 2 * r}a${r} ${r} 0 0 1 ${-r} ${r}h${-(w - 2 * r)}` +
        `a${r} ${r} 0 0 1 ${-r} ${-r}v${-(h - 2 * r)}a${r} ${r} 0 0 1 ${r} ${-r}Z`; }
    default: throw new Error('unknown shape ' + tag);
  }
}

for (const name of ICONS) {
  const { __iconData } = await import(pathToFileURL(join(lucide, 'dist', 'esm', 'icons', name + '.mjs')).href);
  const node = __iconData.node;
  const fill = FILLED.includes(name) ? '#FFFFFFFF' : '#00000000';
  const paths = node.map(([tag, a]) =>
    `    <path android:pathData="${toPath(tag, a)}" android:fillColor="${fill}" android:strokeColor="#FFFFFFFF"\n` +
    `        android:strokeWidth="2" android:strokeLineCap="round" android:strokeLineJoin="round" />`).join('\n');
  writeFileSync(join(out, 'ic_' + name.replace(/-/g, '_') + '.xml'),
    `<?xml version="1.0" encoding="utf-8"?>\n<!-- Lucide "${name}" (ISC licence), made by tools/icons.mjs -->\n` +
    `<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp"\n` +
    `    android:viewportWidth="24" android:viewportHeight="24">\n${paths}\n</vector>\n`);
}
console.log('wrote', ICONS.length, 'icons to', out);
