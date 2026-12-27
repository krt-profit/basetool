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

import { krtHtml } from '/js/kernel/krt-html.js';
import {
    bindPager,
    pagerLabels,
    reloadedBeyondEnd,
    renderPager,
} from '/js/catalogue/catalogue-pager.js';
import { byId as $ } from '/js/catalogue/catalogue-link-admin.js';
import { PAGE_URL, readJson, readList, t } from '/js/catalogue/starmap-common.js';

let waitingPage = 0;

/**
 * Renders one UEX city or space station that waits for a starmap object (REQ-P4K-086).
 *
 * @param {ApiDto<'StarmapUexPlaceDto'>} p the place
 * @returns {KrtHtml} the row markup
 */
export function waitingRow(p) {
    return krtHtml`<tr data-testid="starmap-waiting-row"><td><span class="cell-title">${
        p.name || ''
    }</span></td><td data-label="${t('type')}">${t(`waitingKind.${p.kind}`)}</td><td data-label="${t(
        'system',
    )}">${p.starSystem || ''}</td></tr>`;
}

/**
 * Loads one page of the waiting UEX places.
 *
 * @param {number} page the zero-based page
 */
export function loadWaiting(page) {
    readList('starmap-waiting', () =>
        readJson(
            `${PAGE_URL}/waiting-places?${new URLSearchParams({ page: String(page) })}`,
            'starmap-waiting',
        ).then((/** @type {ApiPage<'StarmapUexPlaceDto'> | null} */ result) => {
            if (!result) return;
            if (reloadedBeyondEnd(page, result, loadWaiting)) return;
            waitingPage = page;
            const rows = result.content || [];
            const body = $('starmap-waiting');
            const empty = $('starmap-waiting-empty');
            if (empty) empty.hidden = rows.length > 0;
            if (body) krtHtml.set(body, rows.map(waitingRow));
            renderPager($('starmap-waiting-pager'), result, pagerLabels(t));
        }),
    );
}

/** Reloads the page the list shows, so a place that got its object leaves it. */
export function reloadWaiting() {
    loadWaiting(waitingPage);
}

/** Wires the list's pager. */
export function bindWaiting() {
    bindPager($('starmap-waiting-pager'), loadWaiting);
}
