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

import { versionOf } from '/js/kernel/dataset-version.js';
import { isConflict } from '/js/kernel/krt-conflict.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';

const MENU_URL = '/navigation/menu';
const FAVOURITES_URL = '/navigation/favourites';
const HIDDEN_URL = '/navigation/hidden';
const BOTH_URL = '/navigation/favourites-and-hidden';
const STATE_SELECTOR = '[data-favourites-state]';

/** Lock scope that queues every preference write of the page, so each echoes a current version. */
export const WRITE_LOCK = 'nav-preferences';

/** The marker the state attributes use for an automatic tab-bar slot. */
export const AUTOMATIC_SLOT = '-';

/** Each navigation mode as the server names it and as the state fields spell it. */
const MODES = /** @type {const} */ ([
    ['member', 'Member'],
    ['admin', 'Admin'],
]);

/** Fired on the document after the personalised lists were swapped in place. */
export const NAV_RENDERED_EVENT = 'krt:nav-rendered';

/** Fired on the document when the shortcut switch of „Darstellung“ changed. */
export const NAV_SHORTCUTS_EVENT = 'krt:nav-shortcuts-changed';

/** Fired on the document when a start page of „Darstellung“ changed. */
export const NAV_START_PAGE_EVENT = 'krt:nav-start-page-changed';

/** Fired on the document after the favourites were reordered; `detail.keys` is the new order. */
export const NAV_FAVOURITES_ORDER_EVENT = 'krt:nav-favourites-reordered';

/** Fired on the document when „Anpassen“ turns on or off. */
export const NAV_EDIT_EVENT = 'krt:nav-edit-changed';

/** The data-* fields of the state element; an empty value is rendered as an absent attribute. */
const STATE_FIELDS = [
    'loaded',
    'version',
    'keys',
    'max',
    'hiddenVersion',
    'hiddenKeys',
    'error',
    'conflict',
    'full',
    'hiddenError',
    'orderMemberVersion',
    'orderAdminVersion',
    'orderError',
    'tabbarMemberVersion',
    'tabbarMemberStored',
    'tabbarMemberShown',
    'tabbarAdminVersion',
    'tabbarAdminStored',
    'tabbarAdminShown',
    'tabbarError',
];

/**
 * Says something to assistive technology without moving focus.
 *
 * @param {string} dataKey the dataset key of the message pattern on the live region
 * @param {string} [name] the page name that replaces `{name}` in the pattern
 */
export function announce(dataKey, name = '') {
    const region = document.querySelector('[data-nav-live]');
    const pattern = region instanceof HTMLElement ? region.dataset[dataKey] : undefined;
    if (region && pattern) {
        region.textContent = pattern.replace('{name}', name);
    }
}

/**
 * Moves focus to the first of the selectors that matches a visible element, so that the keyboard
 * position survives a control that was swapped out.
 *
 * @param {string[]} selectors candidates in order of preference
 */
export function focusFirst(selectors) {
    for (const selector of selectors) {
        const element = document.querySelector(selector);
        if (element instanceof HTMLElement && element.getClientRects().length > 0) {
            element.focus({ preventScroll: false });
            return;
        }
    }
}

/**
 * @typedef {object} NavChange
 * @property {string[]} [favourites] the new favourite keys; absent when the section stays
 * @property {string[]} [hidden] the new hidden page keys; absent when the section stays
 */

/**
 * The element that carries the preference state of the page.
 *
 * @returns {HTMLElement | null} the state element, or null when the page has no navigation
 */
export function stateElement() {
    return document.querySelector(STATE_SELECTOR);
}

/**
 * @param {string | undefined} value a space-separated key list
 * @returns {string[]} the keys
 */
function split(value) {
    return (value || '').split(' ').filter((key) => key.length > 0);
}

/**
 * The stored favourite keys in order.
 *
 * @param {HTMLElement} state the state element
 * @returns {string[]} the keys
 */
export function favouriteKeys(state) {
    return split(state.dataset.keys);
}

/**
 * The stored hidden page keys.
 *
 * @param {HTMLElement} state the state element
 * @returns {string[]} the keys
 */
export function hiddenKeys(state) {
    return split(state.dataset.hiddenKeys);
}

/**
 * The change that stars or unstars a page. Starring a hidden page shows it again in the same
 * change, as a page is never both.
 *
 * @param {string[]} favourites the stored favourites
 * @param {string[]} hidden the stored hidden pages
 * @param {string} key the entry key
 * @param {boolean} wanted whether the page should be a favourite afterwards
 * @returns {NavChange} the change
 */
export function starChange(favourites, hidden, key, wanted) {
    const rest = favourites.filter((stored) => stored !== key);
    if (!wanted) {
        return { favourites: rest };
    }
    return hidden.includes(key)
        ? { favourites: [...rest, key], hidden: hidden.filter((stored) => stored !== key) }
        : { favourites: [...rest, key] };
}

/**
 * The change that hides a page. Hiding a favourite removes the favourite in the same change.
 *
 * @param {string[]} favourites the stored favourites
 * @param {string[]} hidden the stored hidden pages
 * @param {string} key the entry key
 * @returns {NavChange} the change
 */
export function hideChange(favourites, hidden, key) {
    const next = [...hidden.filter((stored) => stored !== key), key];
    return favourites.includes(key)
        ? { favourites: favourites.filter((stored) => stored !== key), hidden: next }
        : { hidden: next };
}

/**
 * Opens the administration through `/start?mode=admin` when an administration start page is set.
 *
 * @returns {boolean} whether the browser is on its way to the start page
 */
export function enterAdminViaStartPage() {
    const appearance = document.querySelector('[data-appearance-state]');
    if (appearance instanceof HTMLElement && appearance.dataset.startAdmin) {
        window.location.assign('/start?mode=admin');
        return true;
    }
    return false;
}

/**
 * Reads the server's current rendering of the navigation. A rendering without the member's
 * preferences, which the server sends when it could not read them, counts as not read.
 *
 * @returns {Promise<{ doc: Document, freshState: HTMLElement } | null>} the rendering and its state
 *     element, or null when the navigation could not be read
 */
async function readMenu() {
    let markup;
    try {
        const response = await krtFetch.get(MENU_URL, { accept: 'text/html' });
        if (!response || !response.ok) {
            return null;
        }
        markup = await response.text();
    } catch (_unreachable) {
        return null;
    }
    const doc = krtFetch.parseTrustedDocument(markup);
    const freshState = doc.querySelector(STATE_SELECTOR);
    return freshState instanceof HTMLElement && freshState.dataset.loaded === 'true'
        ? { doc, freshState }
        : null;
}

/**
 * Swaps both modes' lists and the preference state for the server's current rendering and tells
 * the rest of the page. Lists and state stay as they are when the navigation could not be read.
 *
 * @returns {Promise<boolean>} whether the lists were re-rendered
 */
export async function reloadMenu() {
    const menu = await readMenu();
    if (!menu) {
        return false;
    }
    const { doc, freshState } = menu;
    document.querySelectorAll('#sidebar .nav-mode[data-nav-mode]').forEach((container) => {
        const mode = container.getAttribute('data-nav-mode');
        const fresh = doc.querySelector(`.nav-mode[data-nav-mode="${mode}"]`);
        krtFetch.setTrustedHtml(container, fresh ? fresh.innerHTML : '');
    });
    document
        .querySelectorAll('#nav-rail .nav-rail-mode[data-nav-rail-mode]')
        .forEach((container) => {
            const mode = container.getAttribute('data-nav-rail-mode');
            const fresh = doc.querySelector(`.nav-rail-mode[data-nav-rail-mode="${mode}"]`);
            krtFetch.setTrustedHtml(container, fresh ? fresh.innerHTML : '');
        });
    const pages = document.querySelector('.palette-source-pages');
    const freshPages = doc.querySelector('.palette-source-pages');
    if (pages && freshPages) {
        krtFetch.setTrustedHtml(pages, freshPages.innerHTML);
    }
    document.querySelectorAll('[data-nav-swap]').forEach((host) => {
        const fresh = doc.querySelector(`[data-nav-swap="${host.getAttribute('data-nav-swap')}"]`);
        if (fresh) {
            krtFetch.setTrustedHtml(host, fresh.innerHTML);
        }
    });
    const state = stateElement();
    if (state) {
        STATE_FIELDS.forEach((field) => {
            state.dataset[field] = freshState.dataset[field] || '';
        });
    }
    document.dispatchEvent(new CustomEvent(NAV_RENDERED_EVENT));
    return true;
}

/**
 * @typedef {object} StoredKeys
 * @property {string[]} keys the stored entry keys
 * @property {number} version the section's version
 */

/**
 * @typedef {object} StoredTabBar
 * @property {(string | null)[]} slots the stored slots, null for an automatic one
 * @property {number} version the section's version
 */

/**
 * The sections a write's answer carries; a section the write did not touch may be absent.
 *
 * @typedef {object} StoredPreferences
 * @property {StoredKeys} [favourites] the favourites
 * @property {StoredKeys} [hidden] the hidden pages
 * @property {{ member?: { version: number }, admin?: { version: number } }} [order] the order by mode
 * @property {{ member?: StoredTabBar, admin?: StoredTabBar }} [tabBars] the tab bar by mode
 */

/**
 * Takes over what the server stored, so the next write starts from it even when the lists cannot
 * be read again.
 *
 * @param {StoredPreferences} stored the sections of the write's answer
 */
export function takeOverStored({ favourites, hidden, order, tabBars }) {
    const state = stateElement();
    if (!state) {
        return;
    }
    const { dataset } = state;
    if (favourites) {
        dataset.keys = favourites.keys.join(' ');
        dataset.version = String(favourites.version);
    }
    if (hidden) {
        dataset.hiddenKeys = hidden.keys.join(' ');
        dataset.hiddenVersion = String(hidden.version);
    }
    MODES.forEach(([mode, name]) => {
        const modeOrder = order?.[mode];
        if (modeOrder) {
            dataset[`order${name}Version`] = String(modeOrder.version);
        }
        const bar = tabBars?.[mode];
        if (bar) {
            dataset[`tabbar${name}Stored`] = bar.slots
                .map((key) => key ?? AUTOMATIC_SLOT)
                .join(' ');
            dataset[`tabbar${name}Version`] = String(bar.version);
        }
    });
}

/**
 * Takes over a stored write and re-renders the lists. Throws when they could not be read again, so
 * that the write's own success handling says that the change is saved and the display is old
 * (REQ-FE-036).
 *
 * @param {StoredPreferences} stored the sections of the write's answer
 * @param {() => void} [onDone] runs once the lists show the stored state
 * @returns {Promise<void>} settles when the lists are re-rendered
 */
export async function renderSavedMenu(stored, onDone) {
    takeOverStored(stored);
    if (!(await reloadMenu())) {
        throw new Error('The navigation lists could not be read again after a stored change');
    }
    if (onDone) {
        onDone();
    }
}

/**
 * Writes a change of the favourites, the hidden pages or both through the endpoint that checks
 * exactly the versions involved. The change is computed when the write is sent, so a queued write
 * starts from the state the previous one left. A version conflict drops the change, reloads the
 * lists before the next queued write is sent and says so.
 *
 * @param {(favourites: string[], hidden: string[]) => NavChange} compute derives the change from
 *     the stored state
 * @param {object} [options] write options
 * @param {HTMLElement} [options.submitter] the control to disable while the write is in flight
 * @param {() => void} [options.onDone] runs after the write and the reload succeeded
 */
export function writePreferences(compute, options = {}) {
    const state = stateElement();
    if (!state) {
        return;
    }
    const plan = () => {
        const favourites = favouriteKeys(state);
        const hidden = hiddenKeys(state);
        const change = compute(favourites, hidden);
        return {
            favourites: change.favourites ?? favourites,
            hidden: change.hidden ?? hidden,
            favouritesChanged: change.favourites !== undefined,
            hiddenChanged: change.hidden !== undefined,
        };
    };
    let sent = plan();
    const favouritesVersion = () => versionOf(state.dataset, 'version');
    const hiddenVersion = () => versionOf(state.dataset, 'hiddenVersion');
    krtFetch.write({
        method: 'PUT',
        url: () => {
            const next = plan();
            if (next.favouritesChanged && next.hiddenChanged) {
                return BOTH_URL;
            }
            return next.hiddenChanged ? HIDDEN_URL : FAVOURITES_URL;
        },
        payload: () => {
            sent = plan();
            const favourites = { keys: sent.favourites, version: favouritesVersion() };
            const hidden = { keys: sent.hidden, version: hiddenVersion() };
            if (sent.favouritesChanged && sent.hiddenChanged) {
                return { favourites, hidden };
            }
            return sent.hiddenChanged ? hidden : favourites;
        },
        serialize: WRITE_LOCK,
        submitter: options.submitter,
        toast: false,
        errorMessage: state.dataset.hiddenError || state.dataset.error,
        onSuccess: (body) => {
            if (sent.favouritesChanged && sent.hiddenChanged) {
                return renderSavedMenu(body, options.onDone);
            }
            return renderSavedMenu(
                sent.hiddenChanged ? { hidden: body } : { favourites: body },
                options.onDone,
            );
        },
        onError: (status, problem) => {
            if (!isConflict(status, problem)) {
                return false;
            }
            showFrontendErrorToast(state.dataset.conflict || '');
            return reloadMenu().then(() => true);
        },
    });
}
