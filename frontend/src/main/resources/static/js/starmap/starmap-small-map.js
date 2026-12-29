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
 * A star system from above in a small field of another page, without anything to press
 * (REQ-TRADE-195). What it read stays for the life of the page.
 */

import { krtHtml } from '/js/kernel/krt-html.js';
import { offerSmallMap } from '/js/kernel/krt-small-map.js';
import { LayerRegistry } from '/js/starmap/starmap-layers.js';
import { StarmapModel } from '/js/starmap/starmap-model.js';
import { readOverview, readSystem } from '/js/starmap/starmap-reads.js';
import { composeScene } from '/js/starmap/starmap-scene.js';
import { sceneMarkup } from '/js/starmap/starmap-svg.js';
import { applyTones } from '/js/starmap/starmap-tones.js';
import { TopView } from '/js/starmap/starmap-view-top.js';

/** @import { SmallMapScene } from '/js/kernel/krt-small-map.js' */
/** @import { ScreenBox } from '/js/starmap/starmap-room.js' */

/** The least height a star system is drawn with, in pixels. A lower field shows it smaller. */
const LEAST_HEIGHT = 190;

/**
 * Keeps the answers of a read. One that failed is read again.
 *
 * @template T
 * @param {(id: string) => Promise<T>} read the read
 * @returns {(id: string) => Promise<T>} the read that asks once per id
 */
function once(read) {
    /** @type {Map<string, Promise<T>>} */
    const answers = new Map();
    return (id) => {
        const answer = answers.get(id) ?? read(id);
        answers.set(id, answer);
        answer.catch(() => answers.delete(id));
        return answer;
    };
}

const overviewOnce = once(() => readOverview());
const systemOnce = once(readSystem);

/**
 * Reads the star systems a route touches. The others are read only when an object lies in none of
 * them.
 *
 * @param {{ names: Set<string>, objects: string[] }} wanted the names of the star systems, and the
 *     objects that have to be found
 * @returns {Promise<StarmapModel>} the loaded objects
 */
async function read({ names, objects }) {
    const model = new StarmapModel();
    const overview = await overviewOnce('');
    model.setOverview(overview);
    const take = async (/** @type {{ id: string }[]} */ systems) => {
        const answers = await Promise.all(systems.map(({ id }) => systemOnce(id)));
        for (const answer of answers) model.setSystem(answer);
    };
    await take(overview.systems.filter(({ name }) => names.has(name)));
    if (objects.some((id) => !model.objects.has(id))) {
        await take(overview.systems.filter(({ name }) => !names.has(name)));
    }
    return model;
}

/**
 * Measures the name over a drawing, which no other name may lie under.
 *
 * @param {DOMRect} area the drawing
 * @param {HTMLElement | null} name the name
 * @param {number} scale how many pixels of the drawing one on screen has
 * @returns {ScreenBox[]} its box in the drawing
 */
function nameBox(area, name, scale) {
    if (!name) return [];
    const { left, top, right, bottom } = name.getBoundingClientRect();
    return [
        [
            (left - area.left) * scale,
            (top - area.top) * scale,
            (right - area.left) * scale,
            (bottom - area.top) * scale,
        ],
    ];
}

/**
 * Draws a star system with the data of a layer. It is drawn for the present size of the field and
 * scales with it from then on.
 *
 * @param {SVGSVGElement} drawing the element to draw in
 * @param {SmallMapScene} scene what to draw
 * @returns {boolean} false when the field has no room, so nothing is drawn
 */
function draw(drawing, { model, system, data, name }) {
    const { clientWidth, clientHeight } = drawing;
    if (!(clientWidth > 0 && clientHeight > 0)) return false;
    const scale = Math.max(1, LEAST_HEIGHT / clientHeight);
    const [width, height] = [clientWidth * scale, clientHeight * scale];
    const registry = new LayerRegistry();
    registry.register({
        id: 'small',
        name: '',
        order: 0,
        on: true,
        fixed: true,
        supply: () => data,
    });
    const layers = registry.collect(model);
    model.bringForward(layers);
    const size = {
        width,
        height,
        touch: true,
        chips: nameBox(drawing.getBoundingClientRect(), name, scale),
    };
    const scene = composeScene(
        new TopView().frame(model, system, size),
        size,
        { selected: null, cursor: null },
        { layers, model, still: true },
    );
    drawing.setAttribute('viewBox', `0 0 ${width} ${height}`);
    krtHtml.set(drawing, sceneMarkup(scene));
    applyTones(drawing);
    return true;
}

offerSmallMap({ read, draw });
