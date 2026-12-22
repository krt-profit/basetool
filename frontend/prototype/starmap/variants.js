/* PROTOTYPE. Each variant offers enter(id), frame(w, h) → { nodes, lines, texts }, pan, zoom and reset. */

const touch = () => matchMedia('(pointer: coarse)').matches || innerWidth < 768;
const BASE_RADIUS = { star: 15, planet: 10, moon: 7 };

/** Tells how many pixels a disc needs before it shows its surface instead of its tone. */
const SURFACE_FROM = 26;

/** Builds the overview shared by the map variants: systems as small rings joined by their jump connections. */
function overviewFrame(place, size) {
  const at = new Map(SYSTEMS.map((o) => [o.id, place(o.at)]));
  const nodes = SYSTEMS.map((o) => {
    const [x, y] = at.get(o.id);
    const planets = objects.filter((p) => p.s === o.id && p.k === 'planet').sort((a, b) => len(a.p) - len(b.p));
    return { o, x, y, r: size, planets };
  });
  const lines = JUMPS.map(([a, b]) => {
    const [p, q] = [at.get(a), at.get(b)];
    const d = Math.hypot(q[0] - p[0], q[1] - p[1]);
    const cut = (size + 8) / d;
    const on = (t) => [p[0] + (q[0] - p[0]) * t, p[1] + (q[1] - p[1]) * t];
    return { from: on(cut), to: on(1 - cut), cls: 'sm-jump' };
  });
  return { nodes, lines, texts: [], rings: [] };
}

const variantA = {
  name: 'Aufsicht',
  view: { x: 0, y: 0, k: 1 },
  maxZoom: 24,
  enter() { this.view = { x: 0, y: 0, k: 1 }; this.fresh = true; },
  /** Zooms a freshly entered body in on the stops of an active route or measurement. */
  frameLayer(w, ht) {
    this.fresh = false;
    const spots = this.frame(w, ht).nodes.filter((n) => isPlace(n.o) && keepSet.has(n.o.id));
    if (!spots.length) return;
    const [xs, ys, f] = [spots.map((n) => n.x), spots.map((n) => n.y), this.fit(w, ht)];
    const [cx, cy] = [(Math.max(...xs) + Math.min(...xs)) / 2, (Math.max(...ys) + Math.min(...ys)) / 2];
    const span = Math.max(Math.max(...xs) - Math.min(...xs), Math.max(...ys) - Math.min(...ys), 40);
    this.view = { x: (cx - w / 2) / f, y: (cy - ht / 2) / f, k: Math.max(1, Math.min(6, (Math.min(w, ht) * 0.45) / span)) };
  },
  fit(w, ht) { return Math.max(60, Math.min(w, ht) / 2 - (touch() ? 26 : 48)); },
  frame(w, ht) {
    const level = levelOf(state.at);
    if (this.fresh && level !== 'overview' && level !== 'system' && layerList.length) this.frameLayer(w, ht);
    const { x: cx, y: cy, k } = this.view;
    const fit = this.fit(w, ht) * k;
    if (level === 'overview') {
      const f = [w / 2 - 40, ht / 2 - 30];
      return overviewFrame((u) => [w / 2 + (u[0] - cx) * f[0] * k, ht / 2 + (u[1] - cy) * f[1] * k], Math.min(w, ht) * 0.13 * k);
    }
    const project = (u, surface, R) => {
      let [x, y] = u;
      if (surface) {
        const [nx, ny, nz] = u.map((c) => c / R);
        const flat = Math.hypot(nx, ny) || 1;
        const r = Math.sin(Math.acos(Math.max(-1, Math.min(1, nz))) / 2) * R;
        [x, y] = [(nx / flat) * r, (ny / flat) * r];
      }
      return [w / 2 + (x - cx) * fit, ht / 2 + (-y - cy) * fit];
    };
    const laid = layoutLevel(state.at);
    const R = laid[0].R;
    const nodes = laid.map(({ o, u, surface }) => {
      const [x, y] = project(u, surface, R);
      const focus = o.id === state.at;
      return { o, x, y, r: focus ? R * fit : BASE_RADIUS[o.k] * Math.min(4, Math.sqrt(k)), focus, whole: focus };
    });
    const [ox, oy] = project([0, 0, 0]);
    const rings = laid.filter(({ o }) => isBody(o) && o.id !== state.at)
      .map(({ u }) => ({ x: ox, y: oy, r: Math.hypot(u[0], u[1]) * fit }));
    const texts = [];
    if (level !== 'system') rings.push({ x: ox, y: oy, r: R * fit * Math.SQRT1_2, cls: 'sm-equator' });
    return { nodes, lines: [], texts, rings, project: (u, surface, r = R) => { const [x, y] = project(u, surface, r); return { x, y }; } };
  },
  pan(dx, dy, w, ht) {
    const f = this.fit(w, ht) * this.view.k;
    const limit = 1.05;
    this.view.x = Math.max(-limit, Math.min(limit, this.view.x - dx / f));
    this.view.y = Math.max(-limit, Math.min(limit, this.view.y - dy / f));
  },
  zoom(factor, px, py, w, ht) {
    const k = Math.max(1, Math.min(this.maxZoom, this.view.k * factor));
    const f = this.fit(w, ht);
    const [ux, uy] = [(px - w / 2) / (f * this.view.k), (py - ht / 2) / (f * this.view.k)];
    this.view.x += ux - (ux * this.view.k) / k;
    this.view.y += uy - (uy * this.view.k) / k;
    if (k === 1) Object.assign(this.view, { x: 0, y: 0 });
    const moved = k !== this.view.k;
    this.view.k = k;
    return moved;
  },
  centre(node, w, ht) {
    this.view.k = Math.max(this.view.k, 3);
    const n = this.frame(w, ht).nodes.find((m) => m.o === node);
    if (n) this.pan(w / 2 - n.x, ht / 2 - n.y, w, ht);
  },
};

const variantB = {
  name: 'Schema',
  view: { x: 0, y: 0, k: 1 },
  size: [0, 0],
  enter() { this.view = { x: 0, y: 0, k: 1 }; },
  /** Appends labelled rows in columns and returns the y below them. */
  rows(out, items, x, y, width, columns) {
    const cw = width / columns;
    const perColumn = Math.ceil(items.length / columns);
    items.forEach((o, i) => out.nodes.push({ o, x: x + Math.floor(i / perColumn) * cw + 12, y: y + (i % perColumn) * 26 + 12, row: cw - 30 }));
    return y + perColumn * 26;
  },
  system(out, w) {
    const members = membersOf(state.at);
    const star = members.find((o) => o.k === 'star');
    const planets = members.filter((o) => o.k === 'planet').sort((a, b) => len(a.p) - len(b.p));
    const free = new Map(planets.map((p) => [p, []]));
    for (const o of members.filter(isPlace)) {
      const near = planets.reduce((a, b) => (Math.abs(len(o.p) - len(b.p)) < Math.abs(len(o.p) - len(a.p)) ? b : a));
      free.get(near).push(o);
    }
    for (const list of free.values()) list.sort((a, b) => Object.keys(KINDS).indexOf(a.k) - Object.keys(KINDS).indexOf(b.k) || a.n.localeCompare(b.n));
    const moonsOf = (p) => objects.filter((o) => o.b === p.id && isBody(o)).sort((a, b) => len(vec(a, p)) - len(vec(b, p)));
    if (w < 760) {
      let y = 76;
      out.nodes.push({ o: star, x: 34, y, r: 15 });
      const top = y;
      for (const p of planets) {
        y += 62;
        out.nodes.push({ o: p, x: 34, y, r: 13 });
        moonsOf(p).forEach((m) => { y += 34; out.nodes.push({ o: m, x: 74, y, r: 8 }); out.lines.push({ from: [34, y - 34], to: [66, y], cls: 'sm-branch' }); });
        out.lines.push({ from: [34, y], to: [34, y + 40], cls: 'sm-trunk' });
        if (free.get(p).length) y = this.rows(out, free.get(p), 60, y + 22, w - 70, 1) - 12;
      }
      out.lines.push({ from: [34, top], to: [34, y], cls: 'sm-trunk' });
      return [w, y + 40];
    }
    const cw = Math.max(226, (w - 110) / planets.length);
    const deepest = Math.max(...planets.map((p) => free.get(p).length));
    const line = Math.max(130, deepest * 26 + 110);
    out.nodes.push({ o: star, x: 46, y: line, r: 18, trunk: true });
    let bottom = line;
    planets.forEach((p, i) => {
      const x = 110 + i * cw + 24;
      out.nodes.push({ o: p, x, y: line, r: 15, trunk: true });
      this.rows(out, free.get(p), x - 12, line - 34 - free.get(p).length * 26, cw - 16, 1);
      if (free.get(p).length) out.lines.push({ from: [x, line - 16], to: [x, line - 34], cls: 'sm-branch' });
      moonsOf(p).forEach((m, j) => {
        const y = line + 52 + j * 38;
        out.nodes.push({ o: m, x: x + 22, y, r: 9 });
        out.lines.push({ from: [x, y - (j ? 38 : 36)], to: [x, y], cls: 'sm-branch' }, { from: [x, y], to: [x + 12, y], cls: 'sm-branch' });
        bottom = Math.max(bottom, y);
      });
    });
    out.lines.push({ from: [46, line], to: [110 + (planets.length - 1) * cw + 24, line], cls: 'sm-trunk' });
    return [110 + planets.length * cw, bottom + 50];
  },
  body(out, w) {
    const [focus, ...rest] = membersOf(state.at);
    const big = w < 760 ? 44 : 64;
    const [top, pad] = [big + 60, layerList.length ? 48 : 16];
    out.nodes.push({ o: focus, x: big + 16, y: top, r: big, focus: true });
    const moons = rest.filter(isBody).sort((a, b) => len(vec(a, focus)) - len(vec(b, focus)));
    let y = top + big + 24;
    if (moons.length) {
      const step = w < 760 ? w : 200;
      moons.forEach((m, i) => {
        const at = w < 760 ? [40, y + i * 34] : [big * 2 + 150 + i * step, top];
        out.nodes.push({ o: m, x: at[0], y: at[1], r: w < 760 ? 9 : 14, trunk: w >= 760 });
        const from = w < 760 ? [40, y + (i - 1) * 34] : [i ? at[0] - step : big * 2 + 90, top];
        if (i || w >= 760) out.lines.push({ from, to: at, cls: 'sm-trunk' });
      });
      if (w < 760) y += moons.length * 34;
    }
    const columns = Math.max(1, Math.floor((w - pad - 16) / 210));
    for (const k of Object.keys(KINDS)) {
      const items = rest.filter((o) => o.k === k).sort((a, b) => a.n.localeCompare(b.n, 'de'));
      if (!items.length) continue;
      out.texts.push({ x: pad + 2, y: y + 18, text: `${KINDS[k].many} · ${items.length}`, cls: 'sm-heading' });
      y = this.rows(out, items, pad, y + 28, w - pad - 16, columns) + 14;
    }
    return [w, y + 20];
  },
  frame(w, ht) {
    const level = levelOf(state.at);
    if (level === 'overview') {
      this.size = [w, ht];
      return overviewFrame((u) => [w / 2 + u[0] * (w / 2 - 40), ht / 2 + u[1] * (ht / 2 - 30)], Math.min(w, ht) * 0.13);
    }
    const out = { nodes: [], lines: [], texts: [], rings: [], fixed: true };
    this.size = level === 'system' ? this.system(out, w) : this.body(out, w);
    this.clamp(w, ht);
    const { x, y, k } = this.view;
    const [ox, oy] = [this.size[0] * k < w ? (w - this.size[0] * k) / 2 : -x, this.size[1] * k < ht ? (ht - this.size[1] * k) / 2 : -y];
    const put = (p) => [p[0] * k + ox, p[1] * k + oy];
    for (const n of out.nodes) { [n.x, n.y] = put([n.x, n.y]); if (n.r) n.r *= Math.min(1.6, k); if (n.row) n.row *= k; }
    for (const l of out.lines) { l.from = put(l.from); l.to = put(l.to); }
    for (const t of out.texts) [t.x, t.y] = put([t.x, t.y]);
    return out;
  },
  clamp(w, ht) {
    this.view.x = Math.max(0, Math.min(this.size[0] * this.view.k - w, this.view.x));
    this.view.y = Math.max(0, Math.min(this.size[1] * this.view.k - ht, this.view.y));
  },
  pan(dx, dy, w, ht) { this.view.x -= dx; this.view.y -= dy; this.clamp(w, ht); },
  zoom(factor, px, py, w, ht) {
    const k = Math.max(1, Math.min(2, this.view.k * factor));
    const moved = k !== this.view.k;
    this.view.x = ((this.view.x + px) / this.view.k) * k - px;
    this.view.y = ((this.view.y + py) / this.view.k) * k - py;
    this.view.k = k;
    this.clamp(w, ht);
    return moved;
  },
  centre(node, w, ht) {
    const n = this.frame(w, ht).nodes.find((m) => m.o === node);
    if (n) this.pan(w / 2 - n.x, ht / 2 - n.y, w, ht);
  },
};

const variantC = {
  name: '3D',
  ready: false,
  start(canvas, redraw) {
    if (this.ready || this.failed) return;
    try {
      this.renderer = new THREE.WebGLRenderer({ canvas, antialias: true, alpha: true });
    } catch {
      this.failed = true;
      return;
    }
    this.renderer.setPixelRatio(Math.min(2, devicePixelRatio));
    this.camera = new THREE.PerspectiveCamera(40, 1, 0.01, 400);
    this.camera.up.set(0, 0, 1);
    this.controls = new THREE.OrbitControls(this.camera, canvas);
    this.controls.enablePan = false;
    this.controls.enableDamping = false;
    this.controls.zoomToCursor = false;
    this.controls.rotateSpeed = 0.7;
    this.controls.addEventListener('change', redraw);
    canvas.addEventListener('webglcontextrestored', redraw);
    this.ready = true;
    this.enter();
  },
  distances() {
    const level = levelOf(state.at);
    return level === 'system' ? [0.6, 3.2] : level === 'overview' ? [2.6, 2.6] : [1.15, 3.2];
  },
  fitDistance(w, ht) { const room = { overview: 1.05, system: 1.12 }[levelOf(state.at)] ?? (w > ht * 1.2 ? 0.85 : 1.12); return room / Math.tan((this.camera.fov * Math.PI) / 360) / Math.min(1, w / ht); },
  enter() {
    if (!this.ready) return;
    this.built = null;
  },
  build(w, ht) {
    const key = `${state.at}|${state.exponent}|${state.stars}`;
    if (this.built === key) return;
    const fresh = !this.built || this.built.split('|')[0] !== String(state.at);
    this.built = key;
    this.scene?.traverse((m) => { m.geometry?.dispose(); m.material?.map?.dispose(); m.material?.dispose(); });
    const scene = new THREE.Scene();
    this.scene = scene;
    const level = levelOf(state.at);
    if (state.stars) {
      const dots = Array.from({ length: 900 }, (_, i) => {
        const [z, a] = [hash3(i, 1, 1, 21) * 2 - 1, hash3(i, 2, 2, 22) * 2 * Math.PI];
        const f = Math.sqrt(1 - z * z);
        return [f * Math.cos(a) * 150, f * Math.sin(a) * 150, z * 150];
      }).flat();
      const g = new THREE.BufferGeometry();
      g.setAttribute('position', new THREE.Float32BufferAttribute(dots, 3));
      scene.add(new THREE.Points(g, new THREE.PointsMaterial({ color: 0x8f9399, size: 1.3, sizeAttenuation: false, transparent: true, opacity: 0.38 })));
    }
    if (level !== 'overview') {
      const laid = layoutLevel(state.at);
      for (const { o, u } of laid) {
        const r = Math.hypot(u[0], u[1]);
        if (isBody(o) && o.id !== state.at) this.ring(r, 0x4a525d, 0);
        if (level === 'system' && Math.abs(u[2]) > 0.02) this.line([[u[0], u[1], 0], u], 0x8f9399);
      }
      const focus = byId.get(state.at);
      if (level !== 'system') {
        const map = new THREE.CanvasTexture(globeCanvas(focus.id, surfaceOf(focus)));
        map.colorSpace = THREE.SRGBColorSpace;
        const globe = new THREE.Mesh(new THREE.SphereGeometry(laid[0].R * 0.995, 64, 40), new THREE.MeshBasicMaterial({ map }));
        globe.rotation.x = Math.PI / 2;
        scene.add(globe);
        this.ring(laid[0].R * 1.002, 0x9aa1ab, 0);
      } else this.ring(1, 0x2a3038, 0);
    }
    if (fresh) {
      const d = this.fitDistance(w, ht);
      const tilt = { overview: 1.4, system: 0.95 }[level] ?? 0.55;
      this.camera.position.set(0, -d * Math.cos(tilt), d * Math.sin(tilt));
      this.controls.target.set(0, 0, 0);
      this.controls.minDistance = level === 'system' ? 0.5 : (laidRadius(state.at) || 0.3) * 1.5;
      this.controls.maxDistance = d * 1.02;
      this.controls.update();
    }
  },
  ring(r, color, z) {
    const pts = Array.from({ length: 129 }, (_, i) => [r * Math.cos((i / 64) * Math.PI), r * Math.sin((i / 64) * Math.PI), z]);
    this.line(pts, color);
  },
  line(points, color) {
    const g = new THREE.BufferGeometry();
    g.setAttribute('position', new THREE.Float32BufferAttribute(points.flat(), 3));
    this.scene.add(new THREE.Line(g, new THREE.LineBasicMaterial({ color })));
  },
  frame(w, ht) {
    if (this.failed) return { nodes: [], lines: [], rings: [], texts: [{ x: 20, y: 40, text: 'Kein WebGL 2: Bitte die Ortsliste nutzen.', cls: 'sm-heading' }] };
    if (this.w !== w || this.h !== ht) {
      this.renderer.setSize(w, ht, false);
      this.camera.aspect = w / ht;
      this.camera.updateProjectionMatrix();
      if (this.w) this.built = null;
      [this.w, this.h] = [w, ht];
    }
    this.build(w, ht);
    this.camera.updateMatrixWorld();
    this.renderer.render(this.scene, this.camera);
    const eye = this.camera.position;
    const screen = (u) => {
      const v = new THREE.Vector3(...u).project(this.camera);
      return [(v.x + 1) * w / 2, (1 - v.y) * ht / 2, v.z];
    };
    if (levelOf(state.at) === 'overview') {
      return overviewFrame((u) => screen([u[0] * 0.9 * Math.min(1.5, w / ht), -u[1] * 0.95, 0]), Math.min(w, ht) * 0.12);
    }
    const laid = layoutLevel(state.at);
    const R = laid[0].R;
    const near = this.fitDistance(w, ht);
    const nodes = laid.map(({ o, u, surface }) => {
      const [x, y] = screen(u);
      const focus = o.id === state.at;
      const d = Math.hypot(eye.x - u[0], eye.y - u[1], eye.z - u[2]);
      const px = ht / 2 / Math.tan((this.camera.fov * Math.PI) / 360);
      const behind = !focus && R > 0 && hidden([eye.x, eye.y, eye.z], u, R * (surface ? 0.97 : 1));
      return { o, x, y, r: focus ? (px * R) / Math.sqrt(Math.max(0.01, d * d - R * R)) : BASE_RADIUS[o.k] * Math.min(2.4, Math.sqrt(near / d)), focus, mesh: focus, behind };
    });
    const project = (u) => { const [x, y] = screen(u); return { x, y, behind: R > 0 && hidden([eye.x, eye.y, eye.z], u, R * 0.97) }; };
    return { nodes, lines: [], rings: [], texts: [], project };
  },
  pan() {},
  zoom(factor) {
    if (!this.ready) return false;
    const d = this.camera.position.length();
    const next = Math.max(this.controls.minDistance, Math.min(this.controls.maxDistance, d / factor));
    this.camera.position.multiplyScalar(next / d);
    this.controls.update();
    return Math.abs(next - d) > 1e-6;
  },
  turn(dx, dy) {
    const p = new THREE.Spherical().setFromVector3(new THREE.Vector3(this.camera.position.x, this.camera.position.z, -this.camera.position.y));
    p.theta -= dx;
    p.phi = Math.max(0.05, Math.min(Math.PI - 0.05, p.phi - dy));
    const v = new THREE.Vector3().setFromSpherical(p);
    this.camera.position.set(v.x, -v.z, v.y);
    this.controls.update();
  },
  /** Turns the globe so that the chosen place faces the viewer. */
  centre(node, w, ht) {
    if (!this.ready) return;
    this.build(w, ht);
    const spot = layoutLevel(state.at).find((l) => l.o === node);
    if (!spot || !len(spot.u) || levelOf(state.at) === 'system') return;
    const d = this.camera.position.length();
    const dir = spot.u.map((c) => c / len(spot.u));
    const flat = Math.hypot(dir[0], dir[1]);
    if (flat < 0.15) { dir[1] -= 0.15; }
    const l = len(dir);
    this.camera.position.set((dir[0] / l) * d, (dir[1] / l) * d, (dir[2] / l) * d);
    this.controls.update();
  },
};

const laidRadius = (id) => (levelOf(id) === 'system' || !id ? 0 : layoutLevel(id)[0].R);

/** Tells whether the sphere of radius R around the origin hides point u from the eye. */
function hidden(eye, u, R) {
  const d = u.map((c, i) => c - eye[i]);
  const a = d.reduce((t, c) => t + c * c, 0);
  const b = 2 * d.reduce((t, c, i) => t + c * eye[i], 0);
  const c = eye.reduce((t, e) => t + e * e, 0) - R * R;
  const disc = b * b - 4 * a * c;
  if (disc <= 0) return false;
  const t = (-b - Math.sqrt(disc)) / (2 * a);
  return t > 0 && t < 0.999;
}

const VARIANTS = { A: variantA, B: variantB, C: variantC };
