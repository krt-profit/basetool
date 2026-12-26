/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

/**
 * Draws the bodies, their ways and the star field of the view *3D* with three.js behind the nodes of
 * the map (REQ-MAP-028). It draws when it is told to and keeps no loop of its own.
 */

import {
    AmbientLight,
    BufferAttribute,
    BufferGeometry,
    ColorManagement,
    DataTexture,
    DirectionalLight,
    LineBasicMaterial,
    LineLoop,
    LinearFilter,
    LinearMipmapLinearFilter,
    LinearSRGBColorSpace,
    Mesh,
    MeshBasicMaterial,
    MeshLambertMaterial,
    OrthographicCamera,
    PerspectiveCamera,
    Points,
    PointsMaterial,
    RepeatWrapping,
    Scene,
    SphereGeometry,
    Vector3,
    WebGLRenderer,
} from '/js/vendor/three.js';
import { colourOf, paletteOf } from '/js/starmap/starmap-painter.js';
import { scatterOnSphere, starsInView } from '/js/starmap/starmap-starfield.js';
import { LIMB, paintGlobe, surfaceKey } from '/js/starmap/starmap-surface.js';

/** @import { Camera, Material, Object3D } from '/js/vendor/three.js' */
/** @import { MapSize } from '/js/starmap/starmap-frame.js' */
/** @import { GlobeScene } from '/js/starmap/starmap-globe-space.js' */
/** @import { MapVector } from '/js/starmap/starmap-model.js' */

/** The size of a painted globe in pixels: once around, and from pole to pole. */
const TEXTURE = { width: 512, height: 256 };

/** How finely a sphere and a ring are divided. */
const SEGMENTS = { around: 64, rise: 32, ring: 192 };

/** How far the camera stands from the level, whose radius is 1, and how far it sees. */
const CAMERA = { from: 10, far: 20 };

/** The angle the star field is seen under from top to bottom, in degrees. */
const STAR_ANGLE = 60;

/** The size of a star in pixels. */
const STAR_SIZE = 1.5;

/** Screens finer than this show no difference and cost the most. */
const MOST_PIXELS = 2;

/** Lambert surfaces reflect the share 1/pi of a light. */
const FULL_LIGHT = Math.PI;

/**
 * Turns a colour into the shares three.js reads.
 *
 * @param {string} token the design token
 * @returns {[number, number, number]} red, green and blue from 0 to 1
 */
function sharesOf(token) {
    const [red, green, blue] = colourOf(token);
    return [red / 255, green / 255, blue / 255];
}

/** Draws the view *3D*. */
export class GlobeDrawing {
    /**
     * @param {HTMLCanvasElement} canvas what it draws on
     * @param {Pick<WebGLRenderer, 'setPixelRatio' | 'setSize' | 'setClearAlpha' | 'clear' | 'clearDepth' | 'render'>} [renderer]
     *     the renderer, by default one on the canvas
     */
    constructor(canvas, renderer = rendererOn(canvas)) {
        this.renderer = renderer;
        this.space = new Scene();
        this.camera = new OrthographicCamera();
        this.light = new DirectionalLight(undefined, (1 - LIMB) * FULL_LIGHT);
        this.space.add(new AmbientLight(undefined, LIMB * FULL_LIGHT), this.light);
        this.sphere = new SphereGeometry(1, SEGMENTS.around, SEGMENTS.rise).rotateX(Math.PI / 2);
        /** @type {Map<string, Mesh>} */
        this.bodies = new Map();
        this.circle = new BufferGeometry().setFromPoints(
            Array.from({ length: SEGMENTS.ring }, (_, index) => {
                const angle = (index / SEGMENTS.ring) * 2 * Math.PI;
                return new Vector3(Math.cos(angle), Math.sin(angle), 0);
            }),
        );
        this.ringLine = new LineBasicMaterial();
        this.ringLine.color.fromArray(sharesOf('--color-control'));
        /** @type {LineLoop[]} */
        this.rings = [];
        this.sky = new Scene();
        this.skyCamera = new PerspectiveCamera(STAR_ANGLE);
        this.stars = new Points(new BufferGeometry(), starMaterial());
        this.sky.add(this.stars);
    }

    /**
     * Draws a scene once.
     *
     * @param {GlobeScene} scene what to draw
     * @param {Pick<MapSize, 'width' | 'height'>} size the map area
     * @param {boolean} stars whether the star field shows
     */
    draw(scene, size, stars) {
        this.renderer.setPixelRatio(Math.min(MOST_PIXELS, window.devicePixelRatio));
        this.renderer.setSize(size.width, size.height, false);
        this.showSpheres(scene.spheres);
        this.showRings(scene.rings);
        this.aim(scene);
        this.renderer.setClearAlpha(0);
        this.renderer.clear();
        if (stars) {
            this.showStars(size);
            this.renderer.render(this.sky, this.skyCamera);
            this.renderer.clearDepth();
        }
        this.renderer.render(this.space, this.camera);
    }

    /**
     * Points the cameras and the light, which comes from the viewer.
     *
     * @param {GlobeScene} scene what to draw
     */
    aim({ axes, window: { x, y, width, height } }) {
        const towards = new Vector3(...axes.towards);
        this.light.position.copy(towards);
        for (const camera of [this.camera, this.skyCamera]) {
            camera.up.set(0, 0, 1);
            camera.position.copy(towards).multiplyScalar(CAMERA.from);
            camera.lookAt(0, 0, 0);
        }
        this.skyCamera.position.set(0, 0, 0);
        Object.assign(this.camera, {
            left: x - width / 2,
            right: x + width / 2,
            top: height / 2 - y,
            bottom: -height / 2 - y,
            near: 0,
            far: CAMERA.far,
        });
        this.camera.updateProjectionMatrix();
    }

    /**
     * Shows the bodies and hides those of another level. A body is painted once.
     *
     * @param {GlobeScene['spheres']} spheres the bodies
     */
    showSpheres(spheres) {
        this.bodies.forEach((body) => (body.visible = false));
        for (const sphere of spheres) {
            const key = surfaceKey(sphere);
            const body = this.bodies.get(key) ?? this.paint(key, sphere);
            body.visible = true;
            body.position.fromArray(sphere.at);
            body.scale.setScalar(sphere.r);
        }
    }

    /**
     * Paints a body.
     *
     * @param {string} key the name of its surface
     * @param {{ id: string, surface: string }} body the body
     * @returns {Mesh} the painted sphere
     */
    paint(key, body) {
        const pixels = paintGlobe(body, paletteOf(body.surface), TEXTURE);
        const map = new DataTexture(pixels, TEXTURE.width, TEXTURE.height);
        map.wrapS = RepeatWrapping;
        map.magFilter = LinearFilter;
        map.minFilter = LinearMipmapLinearFilter;
        map.generateMipmaps = true;
        map.needsUpdate = true;
        const material =
            body.surface === 'star'
                ? new MeshBasicMaterial({ map })
                : new MeshLambertMaterial({ map });
        const mesh = new Mesh(this.sphere, material);
        this.bodies.set(key, mesh);
        this.space.add(mesh);
        return mesh;
    }

    /**
     * Shows the ways of the bodies around the pole.
     *
     * @param {GlobeScene['rings']} rings their radii and heights
     */
    showRings(rings) {
        while (this.rings.length < rings.length) {
            const ring = new LineLoop(this.circle, this.ringLine);
            this.rings.push(ring);
            this.space.add(ring);
        }
        this.rings.forEach((ring, index) => {
            const wanted = rings[index];
            ring.visible = wanted !== undefined;
            if (!wanted) return;
            ring.scale.setScalar(wanted.r);
            ring.position.setZ(wanted.z);
        });
    }

    /**
     * Scatters as many stars as the map area takes.
     *
     * @param {Pick<MapSize, 'width' | 'height'>} size the map area
     */
    showStars({ width, height }) {
        this.skyCamera.aspect = width / height;
        this.skyCamera.updateProjectionMatrix();
        const wanted = starsInView({ width, height }, (STAR_ANGLE * Math.PI) / 180);
        if (this.stars.geometry.getAttribute('position')?.count === wanted) return;
        const { places, colours } = scatterOnSphere(wanted, sharesOf('--color-gray-2'));
        this.stars.geometry.dispose();
        this.stars.geometry = new BufferGeometry()
            .setAttribute('position', new BufferAttribute(places, 3))
            .setAttribute('color', new BufferAttribute(colours, 4));
    }
}

/**
 * Creates the renderer of a canvas. Colours stay as the design tokens state them.
 *
 * @param {HTMLCanvasElement} canvas the canvas
 * @returns {WebGLRenderer} the renderer
 */
function rendererOn(canvas) {
    ColorManagement.enabled = false;
    const renderer = new WebGLRenderer({ canvas, alpha: true, antialias: true });
    renderer.outputColorSpace = LinearSRGBColorSpace;
    renderer.autoClear = false;
    return renderer;
}

/** @returns {PointsMaterial} how a star looks: a dot of the same size at any distance */
function starMaterial() {
    return new PointsMaterial({
        size: STAR_SIZE,
        sizeAttenuation: false,
        transparent: true,
        vertexColors: true,
        depthTest: false,
    });
}
