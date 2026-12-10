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
 * @typedef {object} ShortfallState
 * @property {boolean} blocked whether the source's missing money keeps the draft from saving
 * @property {boolean} offered whether the dialog offers to provide the missing part additionally
 * @property {string[]} personal the labels of personal holders whose money a Bank account cannot pay
 */

/**
 * Explains in the movement preview why a draft whose source lacks the order's money cannot be
 * saved, and names the personal holders when an Order account position is the source
 * (REQ-ORDERS-067).
 *
 * @param {HTMLElement} notice the blocked-save notice carrying the localized texts
 * @param {ShortfallState} state the preview's funding state
 */
export function showShortfallNotice(notice, { blocked, offered, personal }) {
    notice.hidden = !blocked;
    if (!blocked) {
        notice.textContent = '';
        return;
    }
    const reason = (offered ? notice.dataset.topUp : notice.dataset.source) || '';
    const holders = personal.length
        ? (notice.dataset.personal || '').replace('{0}', () => personal.join(', '))
        : '';
    notice.textContent = holders ? `${reason} ${holders}` : reason;
}
