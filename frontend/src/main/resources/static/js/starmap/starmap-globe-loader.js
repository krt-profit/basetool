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
 * Loads the 3D drawing and with it three.js when a member chooses the view *3D* (REQ-MAP-028,
 * ADR-0484). This is the one place where a script may be loaded with `import()` (REQ-FE-035).
 */

/** @returns {boolean} whether the browser has WebGL 2 */
export function offersGlobe() {
    const context = document.createElement('canvas').getContext('webgl2');
    context?.getExtension('WEBGL_lose_context')?.loseContext();
    return context !== null;
}

/** @returns {Promise<typeof import('/js/starmap/starmap-globe.js')>} the module of the 3D drawing */
export function loadGlobe() {
    return import('/js/starmap/starmap-globe.js');
}
