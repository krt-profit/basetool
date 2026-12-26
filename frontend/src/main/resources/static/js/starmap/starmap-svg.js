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
 * Draws a scene as SVG with the patterns of the design system (REQ-MAP-029). Orange marks the chosen
 * object only.
 */

import { krtHtml } from '/js/kernel/krt-html.js';
import { stepsBack } from '/js/starmap/starmap-crowding.js';
import { isLarge } from '/js/starmap/starmap-frame.js';
import { badgesMarkup, pathsMarkup, signsMarkup } from '/js/starmap/starmap-overlay-svg.js';
import { BODY_RINGS, CHOSEN_RADIUS, CURSOR_GAP } from '/js/starmap/starmap-rings.js';
import { surfaceKey } from '/js/starmap/starmap-surface.js';
import { mapText } from '/js/starmap/starmap-text.js';

/** @import { MapNode } from '/js/starmap/starmap-frame.js' */
/** @import { MapLabel } from '/js/starmap/starmap-labels.js' */
/** @import { MapScene, SceneState } from '/js/starmap/starmap-scene.js' */

/** The size of a place symbol. */
const SYMBOL_SIZE = 22;

/** How far the text line lies below the middle of a name. */
const BASELINE = 4;

/** The distance of a system's name and number from its edge. */
const SYSTEM_LINES = [18, 34];

/**
 * Writes a coordinate with one decimal.
 *
 * @param {number} value the coordinate
 * @returns {string} the text
 */
function px(value) {
    return String(Math.round(value * 10) / 10);
}

/**
 * Draws a circle.
 *
 * @param {string} className its class
 * @param {number} r its radius
 * @param {number} [x] its centre from the left
 * @param {number} [y] its centre from the top
 * @returns {KrtHtml} the circle
 */
function circle(className, r, x = 0, y = 0) {
    return krtHtml`<circle class="${className}" cx="${px(x)}" cy="${px(y)}" r="${px(r)}"></circle>`;
}

/**
 * Draws a line.
 *
 * @param {string} className its class
 * @param {[number, number]} from where it begins
 * @param {[number, number]} to where it ends
 * @returns {KrtHtml} the line
 */
function line(className, from, to) {
    return krtHtml`<line class="${className}" x1="${px(from[0])}" y1="${px(from[1])}" x2="${px(
        to[0],
    )}" y2="${px(to[1])}"></line>`;
}

/**
 * Draws the thin line between an object and what was set aside from it, with a dot at the object.
 *
 * @param {[number, number]} from the end at the object
 * @param {[number, number]} to the other end
 * @returns {KrtHtml} the line and its dot
 */
function leaderMark(from, to) {
    return krtHtml`${line('map-leader', from, to)}${circle('map-leader__dot', 1.6, from[0], from[1])}`;
}

/**
 * Names the tone of a body for `applyTones`.
 *
 * @param {string | null} tone the planet tone
 * @returns {KrtHtml | string} the attribute, or nothing
 */
function toneAttribute(tone) {
    return tone === null ? '' : krtHtml` data-map-tone="${tone}"`;
}

/**
 * Draws a star, planet or moon around the origin. Its disc shows until its surface is painted. Where
 * the 3D drawing shows a sphere, the disc is there for forced colours only.
 *
 * @param {MapNode} node the body
 * @returns {KrtHtml} the body
 */
function bodyMark(node) {
    return krtHtml`<g class="map-body map-body--${node.type}${node.solid ? ' map-body--solid' : ''}"${toneAttribute(node.tone)}>${
        node.type === 'star' ? circle('map-body__glow', node.r + BODY_RINGS.glow) : ''
    }${circle('map-body__disc', node.r)}${
        isLarge(node)
            ? [
                  node.solid
                      ? ''
                      : krtHtml`<circle class="map-body__surface" r="${px(node.r)}" fill="url(#${surfaceKey(
                            node,
                        )})"></circle>`,
                  circle('map-body__ring', node.r + BODY_RINGS.hue),
                  circle('map-body__edge', node.r + BODY_RINGS.edge),
              ]
            : ''
    }</g>`;
}

/**
 * Draws a system of the overview around the origin.
 *
 * @param {MapNode} node the system
 * @returns {KrtHtml} the system
 */
function systemMark(node) {
    return krtHtml`${circle('map-system', node.r)}<g class="map-body map-body--star">${circle(
        'map-body__disc',
        node.r * 0.16,
    )}</g>${node.planets.map(
        (planet) =>
            krtHtml`${circle('map-orbit', planet.orbit)}<g class="map-body"${toneAttribute(
                planet.tone,
            )}>${circle('map-body__disc', planet.r, planet.x, planet.y)}</g>`,
    )}`;
}

/**
 * Draws the name of a system of the overview below it, with the number of its places.
 *
 * @param {MapNode} node the system
 * @param {SceneState} state what the member chose
 * @returns {KrtHtml} the texts
 */
function systemName(node, { selected }) {
    const [nameLine, countLine] = SYSTEM_LINES;
    const count = node.count ?? 0;
    return krtHtml`<g${node.id === selected ? krtHtml` class="is-selected"` : ''} transform="translate(${px(
        node.x,
    )} ${px(node.y)})"><text class="map-label map-label--body" y="${px(node.r + nameLine)}" text-anchor="middle">${
        node.name
    }</text><text class="map-label" y="${px(node.r + countLine)}" text-anchor="middle"><tspan class="map-label__count">${
        count === 1 ? mapText('place') : mapText('places', count)
    }</tspan></text></g>`;
}

/**
 * Draws a place or group around the origin.
 *
 * @param {MapNode} node the place or group
 * @returns {KrtHtml} the marker
 */
function placeMark(node) {
    if (node.type === 'group') {
        return krtHtml`${circle('map-group__disc', node.r)}<text class="map-group__count">${
            node.members.length
        }</text>`;
    }
    const corner = -SYMBOL_SIZE / 2;
    return krtHtml`${circle('map-marker__disc', CHOSEN_RADIUS)}<use class="map-symbol" href="#krt-map-${
        node.symbol
    }" x="${corner}" y="${corner}" width="${SYMBOL_SIZE}" height="${SYMBOL_SIZE}"></use>`;
}

/**
 * Draws a node at its place, with the line to its true spot when it was pushed aside.
 *
 * @param {MapNode} node the node
 * @param {SceneState} state what the member chose
 * @returns {KrtHtml} the node
 */
function nodeMark(node, { selected, cursor, front }) {
    const classes = ['map-marker'];
    if (stepsBack(node, front, selected)) classes.push('is-aside');
    if (node.id === selected && node.type !== 'group') classes.push('is-selected');
    if (node.id === cursor) classes.push('is-cursor');
    const mark =
        node.type === 'system'
            ? systemMark(node)
            : node.type === 'place' || node.type === 'group'
              ? placeMark(node)
              : bodyMark(node);
    return krtHtml`${node.from ? leaderMark(node.from, [node.x, node.y]) : ''}<g class="${classes.join(' ')}" transform="translate(${px(node.x)} ${px(node.y)})">${mark}${circle(
        'map-marker__cursor',
        node.r + CURSOR_GAP,
    )}</g>`;
}

/**
 * Draws a name, with the line to its object when it stands apart.
 *
 * @param {MapLabel} label the name
 * @returns {KrtHtml} the line and the text
 */
function labelMark(label) {
    const text = krtHtml`<text class="map-label${label.body ? ' map-label--body' : ''}" x="${px(
        label.x,
    )}" y="${px(label.y + BASELINE)}" text-anchor="${label.anchor}">${label.text}${
        label.count === null
            ? ''
            : krtHtml`<tspan class="map-label__count" dx="5">${label.count}</tspan>`
    }</text>`;
    return krtHtml`${label.leader ? leaderMark(...label.leader) : ''}${
        label.selected ? krtHtml`<g class="is-selected">${text}</g>` : text
    }`;
}

/**
 * Draws a scene: rings and lines at the back, then the bodies, the ways of the layers, the markers,
 * the signs of the layers, the names, and the badges of the layers.
 *
 * @param {MapScene} scene the scene
 * @returns {KrtHtml} the content of the map's `svg`
 */
export function sceneMarkup(scene) {
    const bodies = scene.nodes.filter(({ type }) => type !== 'place' && type !== 'group');
    const markers = scene.nodes.filter((node) => !bodies.includes(node));
    const { equator } = scene;
    return krtHtml`${scene.orbits.map(({ x, y, r }) => circle('map-orbit', r, x, y))}${scene.lines.map(
        ({ type, from, to }) =>
            line(type === 'trunk' ? 'map-branch map-branch--trunk' : `map-${type}`, from, to),
    )}${bodies.map((node) => nodeMark(node, scene.state))}${
        equator ? circle('map-equator', equator.r, equator.x, equator.y) : ''
    }${pathsMarkup(scene.overlay)}${markers.map((node) => nodeMark(node, scene.state))}${signsMarkup(
        scene.overlay,
    )}${bodies
        .filter(({ type }) => type === 'system')
        .map((node) =>
            systemName(node, scene.state),
        )}${scene.labels.map(labelMark)}${badgesMarkup(scene.overlay)}`;
}
