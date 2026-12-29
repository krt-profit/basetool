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

import { krtFetch } from '/js/kernel/krt-fetch.js';

/**
 * Wires a paginated catalogue list (REQ-ADMIN-001): the page links and page-size links inside the
 * results container swap it in place, and the search form swaps it after a pause in typing, on a
 * picked suggestion or on submit, keeping the address bar in step.
 *
 * @param {object} cfg the wiring
 * @param {string} cfg.formSelector the selector of the search form
 * @param {string} cfg.containerSelector the selector of the results container
 * @param {string} cfg.listUrl the path of the list page
 * @param {(url: string) => Promise<boolean>} [cfg.navigate] navigates a live list through its sections
 * @returns {(() => Promise<void>) | undefined} waits for navigation before refreshing a saved row
 */
export function bindCatalogueList(cfg) {
    if (!document.querySelector(cfg.containerSelector)) return;
    const options = { container: cfg.containerSelector, fragmentValue: 'results', history: true };
    const form = /** @type {HTMLFormElement | null} */ (document.querySelector(cfg.formSelector));
    const size = /** @type {HTMLInputElement | null | undefined} */ (
        form?.querySelector('input[name="size"]')
    );
    /** @type {{params: URLSearchParams, result: Promise<boolean>} | null} */
    let pending = null;

    /** @param {string} url the page, page size or search selected by the user */
    async function navigate(url) {
        const requested = {
            params: new URL(url, window.location.origin).searchParams,
            result: cfg.navigate?.(url) ?? krtFetch.swap({ ...options, url }),
        };
        pending = requested;
        try {
            const shown = await requested.result;
            const pageSize = requested.params.get('size');
            if (shown && pageSize && size) size.value = pageSize;
        } finally {
            if (pending === requested) pending = null;
        }
    }

    krtFetch.bindSwap(options, navigate);
    if (!form) return;
    /** @type {number | undefined} */
    let timer;

    /** Compares the typed search with the pending or displayed URL. */
    const apply = () => {
        clearTimeout(timer);
        const params = currentQuery(form);
        const displayed = pending?.params ?? new URLSearchParams(window.location.search);
        if (params.get('query') === (displayed.get('query')?.trim() || null)) return;
        void navigate(`${cfg.listUrl}?${params}`);
    };

    form.addEventListener('submit', (event) => {
        event.preventDefault();
        apply();
    });
    form.addEventListener('change', apply);
    form.addEventListener('input', () => {
        clearTimeout(timer);
        timer = setTimeout(apply, 300);
    });

    return async () => {
        while (pending) await pending.result;
    };
}

/**
 * Serialises the non-empty fields of the search form, trimmed, as a query string.
 *
 * @param {HTMLFormElement} form the search form
 * @returns {URLSearchParams} the search parameters
 */
function currentQuery(form) {
    const params = new URLSearchParams();
    for (const [key, value] of new FormData(form).entries()) {
        const text = String(value).trim();
        if (text !== '') params.append(key, text);
    }
    return params;
}
