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

/** Writes into the line of a page that says what became of a write (REQ-TRADE-111). */

/**
 * Writes a message into a line, where it stays until another one takes its place.
 *
 * @param {HTMLElement} line the line
 * @param {string} message the message, an empty one hides the line
 * @param {ScrollLogicalPosition} [block] where in the window the line comes to stand
 */
export function fillNotice(line, message, block = 'nearest') {
    line.textContent = message;
    line.hidden = message === '';
    if (message) line.scrollIntoView({ block });
}

/**
 * Writes a message into the line of the page and brings it to the middle of the window, clear of the
 * banner of the maintenance mode below the header.
 *
 * @param {string} message the message, an empty one hides the line
 */
export function sayOnPage(message) {
    const line = /** @type {HTMLElement} */ (document.querySelector('[data-page-notice]'));
    fillNotice(line, message, 'center');
}

/**
 * Hides the line of the page while it still says a message.
 *
 * @param {string} message the message that holds no more
 */
export function takeBackOnPage(message) {
    const line = /** @type {HTMLElement} */ (document.querySelector('[data-page-notice]'));
    if (line.textContent === message) fillNotice(line, '');
}
