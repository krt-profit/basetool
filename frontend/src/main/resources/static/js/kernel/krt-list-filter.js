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

/** The pause after the last keystroke in the search box before the list filters, in ms. */
const SEARCH_PAUSE_MS = 300;

/**
 * Reads a remembered choice.
 *
 * @param {string} key the storage key
 * @returns {Record<string, unknown>} the stored value per control name, empty when there is none or
 *     the storage is denied
 */
function readChoice(key) {
    try {
        const stored = JSON.parse(localStorage.getItem(key) || '{}');
        return stored && typeof stored === 'object' ? stored : {};
    } catch (_e) {
        return {};
    }
}

/**
 * Stores a choice; a denied storage leaves the filter unremembered.
 *
 * @param {string} key the storage key
 * @param {Record<string, unknown>} choice the value per control name
 */
function writeChoice(key, choice) {
    try {
        localStorage.setItem(key, JSON.stringify(choice));
    } catch (_ignored) {}
}

/**
 * Binds the filter form of a server-filtered list (REQ-FE-001): the search box filters a pause
 * after the last keystroke, every other control at once, and the empty state's „Filter
 * zurücksetzen" clears the form. Each swaps the list in place and writes the filter into the
 * address bar, which paging and the list's live re-pull read. A remembered select is stored when it
 * changes and restored on load, unless the address names a filter of the form (REQ-UI-017).
 *
 * @param {object} options the list's parts
 * @param {HTMLFormElement | null} options.form the filter form
 * @param {HTMLElement | null} options.results the list container the filtered page swaps into
 * @param {string} options.searchId the id of the form's search box
 * @param {string} options.listPath the list's path, without a query
 * @param {(url: string) => void} [options.navigate] routes the read through the live list's sections
 * @param {{ key: string, names: string[] }} [options.remember] the storage key and the names of the
 *     selects this browser remembers
 */
export function bindListFilter({ form, results, searchId, listPath, remember, navigate }) {
    if (!form || !results) return;
    const filterForm = form;
    const list = results;
    /** @type {number | null} */
    let pause = null;

    /**
     * Builds the list address for the form's current values, leaving the empty ones out.
     *
     * @returns {string} the list path with the filter query
     */
    function filterUrl() {
        const params = new URLSearchParams();
        for (const [key, value] of new FormData(filterForm).entries()) {
            if (value !== '') params.append(key, String(value));
        }
        const query = params.toString();
        return `${listPath}${query ? `?${query}` : ''}`;
    }

    /**
     * Swaps the list for the form's current values, or for `url` when given, dropping a pending
     * search pause.
     *
     * @param {string | null} [url] the list address to load instead of the form's values
     */
    function apply(url) {
        clearTimeout(pause ?? undefined);
        const target = url || filterUrl();
        if (navigate) navigate(target);
        else krtFetch.swap({ url: target, container: list, history: true });
    }

    /**
     * Clears the search box, puts every segment and every select that offers one on its „Alle"
     * choice and turns every switch off.
     */
    function resetForm() {
        /** @type {NodeListOf<HTMLInputElement>} */ (
            filterForm.querySelectorAll('input[type="search"]')
        ).forEach((box) => {
            box.value = '';
        });
        /** @type {NodeListOf<HTMLInputElement>} */ (
            filterForm.querySelectorAll('input[type="radio"]')
        ).forEach((radio) => {
            radio.checked = radio.value === '';
        });
        /** @type {NodeListOf<HTMLInputElement>} */ (
            filterForm.querySelectorAll('input[type="checkbox"]')
        ).forEach((box) => {
            box.checked = false;
        });
        /** @type {NodeListOf<HTMLSelectElement>} */ (
            filterForm.querySelectorAll('select')
        ).forEach((select) => {
            if (Array.from(select.options).some((option) => option.value === '')) {
                select.value = '';
            }
        });
    }

    /**
     * Finds the remembered selects of the form.
     *
     * @returns {HTMLSelectElement[]} the selects in document order
     */
    function rememberedSelects() {
        const names = remember ? remember.names : [];
        return Array.from(
            /** @type {NodeListOf<HTMLSelectElement>} */ (filterForm.querySelectorAll('select')),
        ).filter((select) => names.includes(select.name));
    }

    /**
     * Stores what the given selects show; the stored choice of every other one stays.
     *
     * @param {HTMLSelectElement[]} decided the remembered selects that were just decided
     */
    function persist(decided) {
        if (!remember || decided.length === 0) return;
        writeChoice(remember.key, {
            ...readChoice(remember.key),
            ...Object.fromEntries(decided.map((select) => [select.name, select.value])),
        });
    }

    /**
     * Tells whether the address names a filter of the form. A hidden input carries the page's state,
     * such as the page size, and is none.
     *
     * @param {URLSearchParams} address the address's query
     * @returns {boolean} whether a filter is named
     */
    function namesFilter(address) {
        const controls = /** @type {HTMLInputElement[]} */ (Array.from(filterForm.elements));
        return controls.some(
            (control) => control.name && control.type !== 'hidden' && address.has(control.name),
        );
    }

    /**
     * Puts the remembered choice back on the first load. An address that names a filter wins: its
     * own remembered values are stored, and nothing else is restored on top of it.
     */
    function restore() {
        if (!remember) return;
        const address = new URLSearchParams(window.location.search);
        if (namesFilter(address)) {
            persist(rememberedSelects().filter((select) => address.has(select.name)));
            return;
        }
        const stored = readChoice(remember.key);
        const changed = rememberedSelects().filter((select) => {
            const value = stored[select.name];
            const offered = Array.from(select.options).some((option) => option.value === value);
            if (!offered || select.value === value) return false;
            select.value = String(value);
            return true;
        });
        if (changed.length > 0) apply();
    }

    filterForm.addEventListener('input', (e) => {
        const target = /** @type {HTMLElement | null} */ (e.target);
        if (!target || target.id !== searchId) return;
        clearTimeout(pause ?? undefined);
        pause = setTimeout(() => apply(), SEARCH_PAUSE_MS);
    });

    filterForm.addEventListener('change', (e) => {
        const target = /** @type {HTMLElement | null} */ (e.target);
        if (!target || target.id === searchId) return;
        persist(rememberedSelects().filter((select) => select === target));
        apply();
    });

    filterForm.addEventListener('submit', (e) => {
        e.preventDefault();
        apply();
    });

    list.addEventListener('click', (e) => {
        const target = /** @type {Element} */ (e.target);
        const clear = target.closest ? target.closest('[data-testid="empty-state-action"]') : null;
        if (!clear || !list.contains(clear)) return;
        e.preventDefault();
        resetForm();
        persist(rememberedSelects());
        apply(clear.getAttribute('href'));
    });

    restore();
}
