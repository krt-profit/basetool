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

/** Turns pointers and the wheel on the map area into taps, movements and zooms (REQ-MAP-027). */

/** @import { ScreenPoint } from '/js/starmap/starmap-frame.js' */

/**
 * Hears the gestures; points are relative to the map area.
 *
 * @typedef {object} GestureHandlers
 * @property {(at: ScreenPoint) => void} onTap hears a tap or click
 * @property {(dx: number, dy: number) => void} onPan hears a movement in pixels
 * @property {(factor: number, about: ScreenPoint) => void} onZoom hears a zoom, above 1 for nearer
 */

/** How far a pointer moves before it drags instead of tapping, in pixels. */
const DRAG_FROM = { mouse: 4, touch: 10 };

/** How much one pixel of the wheel zooms, as an exponent. */
const WHEEL_RATE = 0.0015;

/** The height a wheel movement in lines or pages stands for, in pixels. */
const WHEEL_UNITS = [1, 16, 400];

/** The most one wheel event zooms, in pixels of the wheel. */
const WHEEL_MOST = 240;

/**
 * Binds the gestures to the map area.
 *
 * @param {Element} area the map area
 * @param {GestureHandlers} handlers hears them
 */
export function bindGestures(area, { onTap, onPan, onZoom }) {
    /** @type {Map<number, ScreenPoint>} */
    const pointers = new Map();
    /** Where a possible tap began; null once the gesture is a drag or pinch. */
    /** @type {ScreenPoint | null} */
    let pressed = null;

    /**
     * @param {MouseEvent} event the event
     * @returns {ScreenPoint} its place on the map area
     */
    const at = (event) => {
        const box = area.getBoundingClientRect();
        return [event.clientX - box.left, event.clientY - box.top];
    };
    /** @returns {{ middle: ScreenPoint, spread: number }} the middle and distance of both fingers */
    const pinch = () => {
        const [[ax, ay], [bx, by]] = [...pointers.values()];
        return { middle: [(ax + bx) / 2, (ay + by) / 2], spread: Math.hypot(ax - bx, ay - by) };
    };
    /** @param {PointerEvent} event the event */
    const release = (event) => {
        pointers.delete(event.pointerId);
    };

    area.addEventListener('pointerdown', (raw) => {
        const event = /** @type {PointerEvent} */ (raw);
        if (event.button !== 0 || pointers.size === 2) return;
        pointers.set(event.pointerId, at(event));
        pressed = pointers.size === 1 ? at(event) : null;
        area.setPointerCapture(event.pointerId);
    });
    area.addEventListener('pointermove', (raw) => {
        const event = /** @type {PointerEvent} */ (raw);
        const last = pointers.get(event.pointerId);
        if (!last) return;
        const point = at(event);
        if (pointers.size === 2) {
            const before = pinch();
            pointers.set(event.pointerId, point);
            const after = pinch();
            onPan(after.middle[0] - before.middle[0], after.middle[1] - before.middle[1]);
            if (before.spread > 0 && after.spread > 0) {
                onZoom(after.spread / before.spread, after.middle);
            }
            return;
        }
        const slack = event.pointerType === 'mouse' ? DRAG_FROM.mouse : DRAG_FROM.touch;
        if (pressed && Math.hypot(point[0] - pressed[0], point[1] - pressed[1]) < slack) return;
        pressed = null;
        pointers.set(event.pointerId, point);
        onPan(point[0] - last[0], point[1] - last[1]);
    });
    area.addEventListener('pointerup', (raw) => {
        const event = /** @type {PointerEvent} */ (raw);
        if (!pointers.has(event.pointerId)) return;
        release(event);
        if (pressed) onTap(pressed);
        pressed = null;
    });
    area.addEventListener('pointercancel', (raw) => {
        release(/** @type {PointerEvent} */ (raw));
        pressed = null;
    });
    area.addEventListener(
        'wheel',
        (raw) => {
            const event = /** @type {WheelEvent} */ (raw);
            event.preventDefault();
            const delta = event.deltaY * (WHEEL_UNITS[event.deltaMode] ?? 1);
            if (delta === 0) return;
            const limited = Math.max(-WHEEL_MOST, Math.min(WHEEL_MOST, delta));
            onZoom(Math.exp(-limited * WHEEL_RATE), at(event));
        },
        { passive: false },
    );
}
