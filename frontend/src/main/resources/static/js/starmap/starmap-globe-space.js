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
 * Looks at the unit space of a level from any side: parallel rays, the pole up (REQ-MAP-028). The view
 * *3D* and the 3D drawing share it, so markers and spheres always meet. It knows nothing of the page.
 */

/** @import { MapVector } from '/js/starmap/starmap-model.js' */

/**
 * How the level is turned, in radians.
 *
 * @typedef {object} Turn
 * @property {number} yaw the turn about the pole; at 0 the level faces the view as in *Aufsicht*
 * @property {number} pitch how high the view stands over the equator, up to a quarter turn
 */

/**
 * The directions of the screen in unit space.
 *
 * @typedef {object} ScreenAxes
 * @property {MapVector} right to the right
 * @property {MapVector} up upwards
 * @property {MapVector} towards towards the viewer
 */

/**
 * What the 3D drawing shows.
 *
 * @typedef {object} GlobeScene
 * @property {ScreenAxes} axes the directions of the screen
 * @property {{ x: number, y: number, width: number, height: number }} window the part of the level on
 *     screen: its centre, y downwards, and its size in unit space
 * @property {{ id: string, surface: string, at: MapVector, r: number }[]} spheres the bodies shown large
 * @property {{ r: number, z: number }[]} rings the ways of the bodies around the pole: radius and height
 */

/** The least and greatest height of the view over the equator; short of the poles, where up is lost. */
export const PITCH_LIMIT = (85 * Math.PI) / 180;

/**
 * Finds the directions of the screen.
 *
 * @param {Turn} turn how the level is turned
 * @returns {ScreenAxes} the directions
 */
export function axesOf({ yaw, pitch }) {
    const [sin, cos] = [Math.sin(yaw), Math.cos(yaw)];
    const [high, level] = [Math.sin(pitch), Math.cos(pitch)];
    return {
        right: [cos, sin, 0],
        up: [-high * sin, high * cos, level],
        towards: [level * sin, -level * cos, high],
    };
}

/**
 * Multiplies two vectors.
 *
 * @param {MapVector} a a vector
 * @param {MapVector} b another one
 * @returns {number} their scalar product
 */
function along(a, b) {
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
}

/**
 * Projects a point.
 *
 * @param {MapVector} at the point
 * @param {ScreenAxes} axes the directions of the screen
 * @returns {{ x: number, y: number, depth: number }} its place, y downwards, and how near it is
 */
export function projected(at, { right, up, towards }) {
    return { x: along(at, right), y: -along(at, up), depth: along(at, towards) };
}

/**
 * Finds the turn that shows a point in front, by the shorter way round.
 *
 * @param {MapVector} at the point
 * @param {Turn} from how the level is turned
 * @returns {Turn} the turn
 */
export function facing(at, from) {
    const pitch = Math.atan2(at[2], Math.hypot(at[0], at[1]));
    const yaw = Math.atan2(at[0], -at[1]);
    const rounds = Math.round((from.yaw - yaw) / (2 * Math.PI));
    return { yaw: yaw + rounds * 2 * Math.PI, pitch: limitedPitch(pitch) };
}

/**
 * Keeps the view off the poles.
 *
 * @param {number} pitch the wanted height over the equator
 * @returns {number} the limited one
 */
export function limitedPitch(pitch) {
    return Math.max(-PITCH_LIMIT, Math.min(PITCH_LIMIT, pitch));
}
