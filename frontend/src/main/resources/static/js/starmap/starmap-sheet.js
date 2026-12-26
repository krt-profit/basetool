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
 * The bottom sheet of the starmap below 768 px (REQ-MAP-032): the grip steps through the heights on
 * click and arrow key and follows a drag. Above that width the grip is not shown.
 */

/** @typedef {'peek' | 'half' | 'full'} SheetHeight */

/** @type {SheetHeight[]} */
const HEIGHTS = ['peek', 'half', 'full'];

/** The share of the page each height covers; `peek` stands for the grip alone. */
const SHARES = { peek: 0.08, half: 0.5, full: 0.82 };

/** How far the pointer moves before a press counts as a drag, in pixels. */
const SHEET_DRAG_FROM = 6;

/**
 * Finds the height nearest to a dragged one.
 *
 * @param {number} share the dragged height as a share of the page
 * @returns {SheetHeight} the nearest height
 */
export function nearestHeight(share) {
    return HEIGHTS.reduce((best, height) =>
        Math.abs(SHARES[height] - share) < Math.abs(SHARES[best] - share) ? height : best,
    );
}

/**
 * Finds the height a key or click leads to.
 *
 * @param {string | undefined} from the current height
 * @param {'up' | 'down' | 'next'} step one up, one down, or the next one round
 * @returns {SheetHeight} the new height
 */
export function steppedHeight(from, step) {
    const at = Math.max(0, HEIGHTS.indexOf(/** @type {SheetHeight} */ (from)));
    if (step === 'next') return HEIGHTS[(at + 1) % HEIGHTS.length];
    return HEIGHTS[Math.min(HEIGHTS.length - 1, Math.max(0, at + (step === 'up' ? 1 : -1)))];
}

/**
 * Sets the height of a sheet. At full height the parts on the map are hidden, so the focus moves
 * to the grip when it stood in one of them. On a low page the sheet scrolls as a whole, so the least
 * height shows its top.
 *
 * @param {HTMLElement} panel the sheet
 * @param {SheetHeight} height the height
 * @param {HTMLElement} stage the map area
 */
export function setSheetHeight(panel, height, stage) {
    panel.dataset.sheet = height;
    if (height === 'peek') panel.scrollTop = 0;
    if (height === 'full' && stage.contains(document.activeElement)) {
        /** @type {HTMLElement | null} */ (panel.querySelector('.map-page__grip'))?.focus();
    }
}

/**
 * Lowers a full sheet to half, so a message on the map can be seen.
 *
 * @param {HTMLElement} panel the sheet
 */
export function lowerFullSheet(panel) {
    if (panel.dataset.sheet === 'full') panel.dataset.sheet = 'half';
}

/**
 * Raises a sheet that shows only its head to half, so its list can be seen.
 *
 * @param {HTMLElement} panel the sheet
 */
export function raiseSheet(panel) {
    if (panel.dataset.sheet === 'peek') panel.dataset.sheet = 'half';
}

/**
 * Wires the grip of a sheet.
 *
 * @param {HTMLElement} page the starmap page, whose height the sheet is a share of
 * @param {HTMLElement} panel the sheet
 * @param {HTMLElement} stage the map area
 */
export function bindSheet(page, panel, stage) {
    const grip = /** @type {HTMLElement | null} */ (panel.querySelector('.map-page__grip'));
    if (!grip) return;
    /** @type {{ y: number, height: number, moved: boolean } | null} */
    let drag = null;
    let dragged = false;

    grip.addEventListener('click', (event) => {
        // A click by keyboard or screen reader has no detail and never ends a drag.
        const endsDrag = dragged && event.detail > 0;
        dragged = false;
        if (!endsDrag) setSheetHeight(panel, steppedHeight(panel.dataset.sheet, 'next'), stage);
    });
    grip.addEventListener('keydown', (event) => {
        if (event.key !== 'ArrowUp' && event.key !== 'ArrowDown') return;
        event.preventDefault();
        const step = event.key === 'ArrowUp' ? 'up' : 'down';
        setSheetHeight(panel, steppedHeight(panel.dataset.sheet, step), stage);
    });
    grip.addEventListener('pointerdown', (event) => {
        drag = { y: event.clientY, height: panel.offsetHeight, moved: false };
        dragged = false;
        grip.setPointerCapture(event.pointerId);
    });
    grip.addEventListener('pointermove', (event) => {
        if (!drag) return;
        const risen = drag.y - event.clientY;
        drag.moved ||= Math.abs(risen) >= SHEET_DRAG_FROM;
        if (!drag.moved) return;
        if (panel.dataset.sheet === 'peek') panel.dataset.sheet = 'half';
        const share = Math.min(SHARES.full, (drag.height + risen) / page.offsetHeight);
        panel.style.setProperty('height', `${Math.max(SHARES.peek, share) * page.offsetHeight}px`);
    });
    const release = () => {
        if (drag?.moved) {
            dragged = true;
            const height = nearestHeight(panel.offsetHeight / page.offsetHeight);
            panel.style.removeProperty('height');
            setSheetHeight(panel, height, stage);
        }
        drag = null;
    };
    grip.addEventListener('pointerup', release);
    grip.addEventListener('pointercancel', release);
}
