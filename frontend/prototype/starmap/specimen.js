/* PROTOTYPE. The specimen page: symbols, surfaces, tones and the star field side by side. */

/** Renders one globe and returns it as a 2D canvas. */
function globeShot(renderer, id, type, px) {
  const scene = new THREE.Scene();
  const map = new THREE.CanvasTexture(globeCanvas(id, type));
  map.colorSpace = THREE.SRGBColorSpace;
  const globe = new THREE.Mesh(new THREE.SphereGeometry(1, 48, 32), new THREE.MeshBasicMaterial({ map }));
  globe.rotation.set(Math.PI / 2 - 0.5, 0, 0);
  const camera = new THREE.PerspectiveCamera(30, 1, 0.1, 10);
  camera.position.set(0, -4, 0);
  camera.up.set(0, 0, 1);
  camera.lookAt(0, 0, 0);
  scene.add(globe);
  renderer.render(scene, camera);
  const out = document.createElement('canvas');
  out.width = px;
  out.height = px;
  out.getContext('2d').drawImage(renderer.domElement, 0, 0, px, px);
  map.dispose();
  return out;
}

const figure = (caption, ...content) => h('figure', { class: 'sm-spec' }, ...content, h('figcaption', {}, caption));

function symbolStrip(bg, px, chosen) {
  const kinds = Object.keys(KINDS);
  const step = px * 2.9;
  const box = s('svg', { width: step * kinds.length, height: step, viewBox: `0 0 ${step * kinds.length} ${step}`, role: 'img', 'aria-label': 'Ortssymbole' });
  if (bg) kinds.forEach((_, i) => box.append(s('image', { x: i * step, y: 0, width: step, height: step, href: bg, preserveAspectRatio: 'xMidYMid slice' })));
  kinds.forEach((k, i) => {
    box.append(s('g', { transform: `translate(${(i + 0.5) * step} ${step / 2})` }, symbol(k, px, chosen ? 'is-chosen' : ''), stockSign(i % 2 === 0, i % 3 === 0, px / 2)));
  });
  return box;
}

/** Shows one stock-sign style on a place, a group and a body: own, org unit, both. */
function signStrip(style, bg) {
  const box = s('svg', { width: 165, height: 150, viewBox: '0 0 165 150', role: 'img', 'aria-label': SIGNS[style] });
  const cases = [[true, false], [false, true], [true, true]];
  const draw = [
    [8.5, () => symbol('outpost', 17, '')],
    [12.5, () => s('g', {}, s('circle', { r: 12.5, class: 'sm-group' }), s('text', { y: 4, 'text-anchor': 'middle', class: 'sm-group-count' }, 12))],
    [9, () => s('circle', { r: 9, fill: toneOf(byName('Hurston')), class: 'sm-edge' })],
  ];
  draw.forEach(([r, shape], i) => cases.forEach(([mine, org], j) => {
    const [x, y] = [24 + i * 55, 25 + j * 50];
    if (bg) box.append(s('image', { x: x - 24, y: y - 25, width: 55, height: 50, href: bg, preserveAspectRatio: 'xMidYMid slice' }));
    box.append(s('g', { transform: `translate(${x} ${y})` }, shape(), stockSign(mine, org, r, style)));
  }));
  return box;
}

function renderSpecimen() {
  const root = $('specimen');
  const types = Object.keys(SURFACE_NAMES);
  const sample = { rock: 'Wala', ice: 'microTech', desert: 'Hurston', gas: 'Crusader', city: 'ArcCorp', temperate: 'Bloom', volcanic: 'Ignis', star: 'Stanton' };
  const bodyOf = (t) => (t === 'star' ? objects.find((o) => o.k === 'star') : byName(sample[t]));
  let renderer = null;
  try {
    renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true, preserveDrawingBuffer: true });
    renderer.setSize(240, 240, false);
  } catch { /* shown as missing below */ }
  const ringed = (o, inner) => s('svg', { width: 132, height: 132, viewBox: '-66 -66 132 132' }, inner,
    o.k === 'star' ? null : s('circle', { r: 58, class: 'sm-ring', stroke: toneOf(o) }), s('circle', { r: 60.5, class: 'sm-edge sm-edge--ring' }));
  root.replaceChildren(
    h('h2', {}, 'Bestandszeichen im Vergleich'),
    h('p', {}, 'Spalten: Ort, Gruppe, Himmelskörper. Zeilen: nur eigener Bestand, nur Einheit, beides.'),
    h('div', { class: 'sm-specs' }, Object.keys(SIGNS).map((k) => figure(SIGNS[k], signStrip(k), signStrip(k, discUrl(byName('microTech').id, 'ice', true))))),
    h('h2', {}, 'Ortssymbole'),
    h('div', { class: 'sm-specs' }, [14, 17, 22].map((px) => figure(`${px} px auf der Karte, mit Bestandszeichen`, symbolStrip(null, px))), figure('17 px, ausgewählt', symbolStrip(null, 17, true))),
    h('ul', { class: 'sm-legend' }, Object.entries(KINDS).map(([k, v]) => h('li', {}, listSymbol({ k }), v.one))),
    h('h2', {}, 'Ortssymbole auf den Oberflächen'),
    h('div', { class: 'sm-specs' }, types.filter((t) => t !== 'star').map((t) => figure(SURFACE_NAMES[t], symbolStrip(discUrl(bodyOf(t).id, t, true), 17)))),
    h('h2', {}, 'Oberflächen in 2D und 3D'),
    h('div', { class: 'sm-specs' }, types.map((t) => {
      const o = bodyOf(t);
      const flat = ringed(o, s('image', { x: -57, y: -57, width: 114, height: 114, href: discUrl(o.id, t, true) }));
      return figure(`${SURFACE_NAMES[t]} (${o.n})`, flat, renderer ? globeShot(renderer, o.id, t, 132) : 'kein WebGL 2');
    })),
    h('h2', {}, 'Töne der Himmelskörper mit hellem Rand'),
    h('div', { class: 'sm-specs' }, objects.filter((o) => o.k === 'planet').map((p) => figure(p.n, s('svg', { width: 130, height: 44, viewBox: '0 0 130 44' },
      s('circle', { cx: 20, cy: 22, r: 12, fill: toneOf(p), class: 'sm-edge' }),
      objects.filter((m) => m.b === p.id && isBody(m)).map((m, i) => s('circle', { cx: 46 + i * 16, cy: 22, r: 6, fill: toneOf(m), class: 'sm-edge' })))))));
  renderer?.dispose();
}
