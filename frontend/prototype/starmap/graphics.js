const SVG = 'http://www.w3.org/2000/svg';

/** Creates an SVG element with attributes and children. */
function s(tag, attrs = {}, ...children) {
  const el = document.createElementNS(SVG, tag);
  for (const [k, v] of Object.entries(attrs)) if (v !== undefined && v !== null) el.setAttribute(k, v);
  el.append(...children.flat().filter((c) => c !== null && c !== undefined));
  return el;
}

/** Creates an HTML element with properties, on… listeners and children. */
function h(tag, props = {}, ...children) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(props)) {
    if (v === undefined || v === null || v === false) continue;
    if (k.startsWith('on')) el.addEventListener(k.slice(2), v);
    else if (k === 'class') el.className = v;
    else el.setAttribute(k, v === true ? '' : v);
  }
  el.append(...children.flat().filter((c) => c !== null && c !== undefined && c !== false));
  return el;
}

/** Symbol paths per kind in a 20 × 20 box around the origin; f = filled, l = line. */
const SYMBOLS = {
  landing: [['f', 'M-8 -7H8L0 5Z'], ['l', 'M-8 8H8']],
  gateway: [['l', 'M-3 -8.2A8.7 8.7 0 0 0 -3 8.2M3 -8.2A8.7 8.7 0 0 1 3 8.2'], ['f', 'M0 -3.4L3.4 0L0 3.4L-3.4 0Z']],
  station: [['f', 'M-4.5 -4.5H4.5V4.5H-4.5Z'], ['l', 'M-9 0H-4.5M4.5 0H9M0 -9V-4.5M0 4.5V9']],
  outpost: [['f', 'M0 -7L7.5 6.5H-7.5Z']],
  lagrange: [['l', 'M-6 -6L6 6M6 -6L-6 6']],
  asteroid: [['l', 'M-7 -3L-2 -8L6 -5L8 2L3 8L-5 6Z']],
  installation: [['l', 'M0 -2V9M-4 9H4M-6 -8A8 8 0 0 0 -6 3M6 -8A8 8 0 0 1 6 3'], ['f', 'M0 -5.5A3 3 0 1 1 -0.01 -5.5Z']],
  special: [['l', 'M-5 9V-8'], ['f', 'M-5 -8L8 -4L-5 1Z']],
};

/** Draws a place symbol with the dark outline that carries it over any surface. */
function symbol(kind, size, cls = '') {
  const g = s('g', { class: `sm-symbol ${cls}`, transform: `scale(${size / 20})` });
  for (const pass of ['halo', 'ink']) {
    for (const [mode, d] of SYMBOLS[kind]) g.append(s('path', { d, class: `sm-${pass} sm-${pass}--${mode}` }));
  }
  return g;
}

const SIGNS = { square: 'Quadrate', crate: 'Kisten', ring: 'Halbringe', bars: 'Balken darunter', letters: 'Buchstaben M / E' };

/** Draws one badge-like stock sign with its left edge at the origin. */
function badge(style, own) {
  const cls = own ? 'sm-stock--mine' : 'sm-stock--org';
  if (style === 'crate') {
    return s('g', {}, s('path', { d: 'M0-3 L2-6 H9 L11-3 V5 H0 Z', class: cls }),
      s('path', { d: 'M0-3 H11 M5.5-3 V0', class: own ? 'sm-sign-cut' : 'sm-sign-line' }));
  }
  if (style === 'letters') {
    return s('g', {}, s('rect', { x: 0, y: -6, width: 11, height: 12, rx: 2.5, class: cls }),
      s('text', { x: 5.5, y: 3.4, 'text-anchor': 'middle', class: own ? 'sm-sign-letter sm-sign-letter--own' : 'sm-sign-letter' }, own ? 'M' : 'E'));
  }
  return s('rect', { x: 0, y: -4, width: 8, height: 8, class: cls });
}

/** Draws the stock signs of a marker with radius r around the origin. */
function stockSign(mine, org, r, style = state.sign) {
  const g = s('g', { class: 'sm-stock' });
  if (style === 'ring') {
    const q = r + 4;
    const arc = (sweep) => `M0 ${-q} A${q} ${q} 0 0 ${sweep} 0 ${q}`;
    for (const cls of ['sm-sign-halo', 'sm-sign-arc']) {
      if (mine) g.append(s('path', { d: arc(0), class: cls }));
      if (org) g.append(s('path', { d: arc(1), class: `${cls} sm-sign-dash` }));
    }
    return g;
  }
  if (style === 'bars') {
    let y = r + 5;
    for (const cls of [mine && 'sm-sign-arc', org && 'sm-sign-arc sm-sign-dash'].filter(Boolean)) {
      g.append(s('path', { d: `M-8 ${y} H8`, class: 'sm-sign-halo' }), s('path', { d: `M-8 ${y} H8`, class: cls }));
      y += 5;
    }
    return g;
  }
  let x = r * 0.55;
  for (const own of [mine && 'own', org && 'org'].filter(Boolean)) {
    g.append(s('g', { transform: `translate(${x} ${-r * 0.75 - 3})` }, badge(style, own === 'own')));
    x += style === 'square' ? 11 : 13;
  }
  return g;
}
/** Returns a small standalone symbol for lists and filters. */
function listSymbol(o) {
  const svg = s('svg', { viewBox: '-11 -11 22 22', width: 22, height: 22, 'aria-hidden': 'true' });
  if (o.k in SYMBOLS) svg.append(symbol(o.k, 17));
  else if (o.k === 'system') svg.append(s('circle', { r: 3.5, fill: STAR_TONE }), s('circle', { r: 8, class: 'sm-orbit' }));
  else svg.append(s('circle', { r: 7, fill: toneOf(o), class: 'sm-edge' }));
  return svg;
}

const PALETTES = {
  rock: ['#4a4745', '#67625e', '#837d76', '#9d968d'],
  ice: ['#5f7a8d', '#86a0b2', '#afc4d1', '#dbe6ec'],
  desert: ['#6b4a2c', '#8f6a3f', '#b38d58', '#cdaf7e'],
  gas: ['#7d5a4c', '#a47a66', '#c79f88', '#dcc0a9'],
  city: ['#2c2723', '#443a31', '#5d4d3d', '#e0b878'],
  temperate: ['#234c66', '#2f6d84', '#5f7a45', '#8d8f5c'],
  volcanic: ['#241d1d', '#3b2b2b', '#553630', '#c2452c'],
  star: ['#d9a75a', '#f0cf8c', '#fbe9bd', '#fffaf0'],
};
const SURFACE_NAMES = {
  rock: 'Fels', ice: 'Eis', desert: 'Wüste', gas: 'Gas', city: 'Stadt', temperate: 'Gemäßigt', volcanic: 'Vulkanisch', star: 'Stern',
};

const rgb = (hex) => [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16));

function hash3(x, y, z, seed) {
  let n = Math.imul(x, 374761393) ^ Math.imul(y, 668265263) ^ Math.imul(z, 2147483647) ^ Math.imul(seed, 1274126177);
  n = Math.imul(n ^ (n >>> 13), 1274126177);
  return ((n ^ (n >>> 16)) >>> 0) / 4294967295;
}

/** Value noise in three dimensions, 0 to 1. */
function noise(x, y, z, seed) {
  const [ix, iy, iz] = [Math.floor(x), Math.floor(y), Math.floor(z)];
  const f = [x - ix, y - iy, z - iz].map((t) => t * t * (3 - 2 * t));
  let sum = 0;
  for (let c = 0; c < 8; c++) {
    const [dx, dy, dz] = [c & 1, (c >> 1) & 1, c >> 2];
    sum += hash3(ix + dx, iy + dy, iz + dz, seed) * (dx ? f[0] : 1 - f[0]) * (dy ? f[1] : 1 - f[1]) * (dz ? f[2] : 1 - f[2]);
  }
  return sum;
}

const layered = (x, y, z, seed) => 0.55 * noise(x, y, z, seed) + 0.3 * noise(x * 2.1, y * 2.1, z * 2.1, seed + 1)
  + 0.15 * noise(x * 4.3, y * 4.3, z * 4.3, seed + 2);

/** Returns the palette index of a surface type at a point of the unit sphere. */
function surfaceIndex(type, x, y, z, seed) {
  const n = layered(x * 2.4 + 9, y * 2.4 + 9, z * 2.4 + 9, seed);
  if (type === 'gas') return Math.floor((Math.sin(z * 11 + n * 3) * 0.5 + 0.5) * 3.99);
  if (type === 'city') {
    const lights = noise(x * 26 + 40, y * 26 + 40, z * 26 + 40, seed);
    return lights > 0.8 && n > 0.42 ? 3 : Math.min(2, Math.floor(n * 4.6) - 0.9 | 0);
  }
  if (type === 'temperate') return Math.abs(z) > 0.93 ? 3 : n < 0.44 ? 0 : n < 0.51 ? 1 : n < 0.62 ? 2 : 3;
  if (type === 'volcanic') return Math.abs(n - 0.5) < 0.018 ? 3 : n < 0.42 ? 0 : n < 0.55 ? 1 : 2;
  if (type === 'desert') return Math.min(3, Math.max(0, Math.floor((n + 0.06 * Math.sin(z * 24 + n * 9) - 0.28) * 9)));
  return Math.min(3, Math.max(0, Math.floor((n - 0.28) * 9)));
}

const seedOf = (id) => parseInt(id.slice(0, 7), 16) || 7;
const paintCache = new Map();

/** Paints pixels through a function that maps a pixel to a point of the unit sphere, or null outside it. */
function paint(key, w, ht, type, seed, toSphere, shade) {
  if (paintCache.has(key)) return paintCache.get(key);
  const canvas = document.createElement('canvas');
  canvas.width = w;
  canvas.height = ht;
  const ctx = canvas.getContext('2d');
  const img = ctx.createImageData(w, ht);
  const colours = PALETTES[type].map(rgb);
  for (let y = 0; y < ht; y++) {
    for (let x = 0; x < w; x++) {
      const p = toSphere((x + 0.5) / w, (y + 0.5) / ht);
      if (!p) continue;
      const c = colours[surfaceIndex(type, p[0], p[1], p[2], seed)];
      const light = shade(p);
      const i = (y * w + x) * 4;
      for (let j = 0; j < 3; j++) img.data[i + j] = c[j] * light;
      img.data[i + 3] = 255;
    }
  }
  ctx.putImageData(img, 0, 0);
  paintCache.set(key, canvas);
  return canvas;
}

/** Level at which surfaces are dimmed below the symbols; a star keeps its light. */
const DIM = 0.62;

/** Paints a disc; "whole" unrolls the full sphere with the north pole in the middle, otherwise it is seen from above. */
function discUrl(id, type, whole, size = 256) {
  const canvas = paint(`disc:${id}:${type}:${whole}:${size}`, size, size, type, seedOf(id), (u, v) => {
    const [x, y] = [u * 2 - 1, 1 - v * 2];
    const r = Math.hypot(x, y);
    if (r > 1) return null;
    const theta = whole ? 2 * Math.asin(r) : Math.asin(r);
    const side = r ? Math.sin(theta) / r : 0;
    return [x * side, y * side, Math.cos(theta)];
  }, (p) => (type === 'star' ? 1 : DIM * (whole ? 1 : 0.55 + 0.45 * Math.max(0, p[2]))));
  canvas.url ??= canvas.toDataURL();
  return canvas.url;
}

/** Paints the longitude-latitude map a globe is wrapped in; its middle column is longitude 0. */
function globeCanvas(id, type) {
  return paint(`globe:${id}:${type}`, 512, 256, type, seedOf(id), (u, v) => {
    const [lon, lat] = [(u - 0.5) * 2 * Math.PI, (0.5 - v) * Math.PI];
    return [Math.cos(lat) * Math.cos(lon), Math.cos(lat) * Math.sin(lon), Math.sin(lat)];
  }, () => (type === 'star' ? 1 : DIM));
}

/** Returns star-field dots in a fixed pattern: position 0 to 1, radius in px, opacity. */
function starDots(count) {
  return Array.from({ length: count }, (_, i) => ({
    x: hash3(i, 1, 2, 11), y: hash3(i, 3, 4, 12), r: 0.4 + 0.45 * hash3(i, 5, 6, 13), a: 0.18 + 0.3 * hash3(i, 7, 8, 14),
  }));
}
