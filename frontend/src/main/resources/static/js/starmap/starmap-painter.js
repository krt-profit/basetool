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
 * Paints the surfaces of the bodies shown large into patterns of the map's `defs`, one per frame, so
 * that entering a level does not wait for them. A painted surface stays for the life of the page.
 */

import { krtHtml } from '/js/kernel/krt-html.js';
import { isLarge } from '/js/starmap/starmap-frame.js';
import { paintDisc, surfaceKey } from '/js/starmap/starmap-surface.js';

/** @import { MapNode } from '/js/starmap/starmap-frame.js' */

/** The width of a painted surface in pixels; its finest detail is a 26th of the radius. */
const PAINTED_SIZE = 320;

/** The number of steps of a surface type. */
const STEPS = [1, 2, 3, 4];

/**
 * Reads a colour from the design tokens.
 *
 * @param {string} token the token, whose value is a hex colour of six digits
 * @returns {[number, number, number]} its red, green and blue
 */
export function colourOf(token) {
    const style = window.getComputedStyle(document.documentElement);
    const hex = style.getPropertyValue(token).trim();
    const channel = (/** @type {number} */ at) => parseInt(hex.slice(at, at + 2), 16);
    return [channel(1), channel(3), channel(5)];
}

/**
 * Reads the four colours of a surface type from the design tokens.
 *
 * @param {string} surface the surface type
 * @returns {[number, number, number][]} their red, green and blue
 */
export function paletteOf(surface) {
    return STEPS.map((step) => colourOf(`--krt-body-${surface}-${step}`));
}

/**
 * Paints a surface into an image.
 *
 * @param {{ id: string, surface: string }} body the body
 * @returns {string} the image as a data URL
 */
function paintedImage(body) {
    const canvas = document.createElement('canvas');
    canvas.width = PAINTED_SIZE;
    canvas.height = PAINTED_SIZE;
    const pixels = paintDisc(body, paletteOf(body.surface), PAINTED_SIZE);
    canvas.getContext('2d')?.putImageData(new ImageData(pixels, PAINTED_SIZE), 0, 0);
    return canvas.toDataURL();
}

/** Paints surfaces and keeps them. */
export class SurfacePainter {
    /** @param {Element} defs the `defs` that hold the patterns */
    constructor(defs) {
        this.defs = defs;
        /** @type {Set<string>} */
        this.known = new Set();
        /** @type {{ id: string, surface: string }[]} */
        this.waiting = [];
    }

    /**
     * Paints the surfaces a drawing needs and does not have yet.
     *
     * @param {MapNode[]} nodes the nodes on screen
     */
    provide(nodes) {
        const idle = this.waiting.length === 0;
        for (const node of nodes) {
            const { id, surface, solid } = node;
            if (surface === null || solid || !isLarge(node)) continue;
            if (this.known.has(surfaceKey(node))) continue;
            this.known.add(surfaceKey(node));
            this.waiting.push({ id, surface });
        }
        if (idle) this.schedule();
    }

    /** Paints the next surface with the next frame. */
    schedule() {
        if (this.waiting.length === 0) return;
        window.requestAnimationFrame(() => {
            const body = this.waiting.shift();
            if (body) this.paint(body);
            this.schedule();
        });
    }

    /**
     * Paints one surface.
     *
     * @param {{ id: string, surface: string }} body the body
     */
    paint(body) {
        const holder = document.createElementNS(this.defs.namespaceURI, 'g');
        this.defs.append(holder);
        const box = `0 0 ${PAINTED_SIZE} ${PAINTED_SIZE}`;
        krtHtml.set(
            holder,
            krtHtml`<pattern id="${surfaceKey(body)}" width="1" height="1" viewBox="${box}"><image width="${PAINTED_SIZE}" height="${PAINTED_SIZE}" href="${paintedImage(
                body,
            )}"></image></pattern>`,
        );
    }
}
