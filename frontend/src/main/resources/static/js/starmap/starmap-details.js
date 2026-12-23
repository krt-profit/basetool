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
 * The details of the chosen place (REQ-MAP-015): a head that is there at once and tabs that load on
 * their own. A tab without an entry is left out.
 */

import { krtHtml } from '/js/kernel/krt-html.js';
import { renderHead } from '/js/starmap/starmap-details-head.js';
import { updateRegion } from '/js/starmap/starmap-region.js';
import { mapText } from '/js/starmap/starmap-text.js';
import { applyTones } from '/js/starmap/starmap-tones.js';

/** @import { LoadState } from '/js/starmap/starmap-loader.js' */
/** @import { MapObject, StarmapModel } from '/js/starmap/starmap-model.js' */

/**
 * A tab of the details.
 *
 * @typedef {object} DetailsTab
 * @property {string} id its name, also of its text
 * @property {boolean} atOnce whether it loads with the details instead of when it is opened
 * @property {boolean} [fresh] whether it is read again each time it opens or the window returns
 * @property {boolean} outOfGame whether a place that is no longer in the game has it
 * @property {(object: MapObject, data: any) => number | null} count how many entries it has, or null
 *     for a tab that always shows; `data` is what it read, or null before that
 * @property {(id: string) => Promise<any>} read reads what it shows
 * @property {(object: MapObject, data: any) => KrtHtml} render renders what it read
 * @property {(body: HTMLElement) => void} [fill] writes the parts of its content that change while
 *     the rest stays
 * @property {(body: HTMLElement, again: () => void) => void} [bind] connects what its content does;
 *     `again` renders the tab
 */

/**
 * What is loaded for a tab.
 *
 * @typedef {object} TabLoad
 * @property {LoadState} state how far it is
 * @property {any} data what it read, or null
 */

/**
 * The elements of the details.
 *
 * @typedef {object} DetailsParts
 * @property {HTMLElement} panel the panel
 * @property {HTMLElement} head its head
 * @property {HTMLElement} tabs the row of tabs
 * @property {HTMLElement} body the part below the tabs
 */

/** @type {TabLoad} */
const NOT_LOADED = { state: 'waiting', data: null };

/** The id of the tab the details open on. */
const FIRST_TAB = 'overview';

/** Shows the details of one place. */
export class PlaceDetails {
    /**
     * @param {DetailsParts} parts the elements
     * @param {StarmapModel} model the loaded objects
     * @param {DetailsTab[]} tabs the tabs in their order
     * @param {() => void} onClose hears that the member closed the details
     */
    constructor(parts, model, tabs, onClose) {
        this.parts = parts;
        this.model = model;
        this.tabs = tabs;
        /** @type {string | null} */
        this.id = null;
        this.tab = FIRST_TAB;
        /** @type {Map<string, TabLoad>} */
        this.loads = new Map();
        parts.head.addEventListener('click', (event) => {
            const target = /** @type {Element} */ (event.target);
            if (target.closest('[data-details-close]')) onClose();
        });
        parts.panel.addEventListener('keydown', (event) => {
            if (event.key === 'Escape' && !event.defaultPrevented) onClose();
        });
        parts.tabs.addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('[data-details-tab]');
            const id = button instanceof HTMLElement ? button.dataset.detailsTab : undefined;
            if (id) this.open(id);
        });
        parts.body.addEventListener('click', (event) => {
            const target = /** @type {Element} */ (event.target);
            if (target.closest('[data-details-retry]')) this.load(this.tab);
        });
        tabs.forEach((tab) => tab.bind?.(parts.body, () => this.render()));
    }

    /**
     * Shows a place from its top, or renders the one on screen again.
     *
     * @param {string | null} id the place, or null for none
     */
    show(id) {
        if (id !== this.id) {
            this.id = id;
            this.tab = FIRST_TAB;
            this.loads = new Map();
            this.parts.panel.scrollTop = 0;
            this.parts.body.scrollTop = 0;
            if (id !== null)
                this.tabs.filter(({ atOnce }) => atOnce).forEach((tab) => this.load(tab.id));
        }
        this.render();
    }

    /**
     * Opens a tab and loads it unless it is there.
     *
     * @param {string} id the tab
     */
    open(id) {
        this.tab = id;
        this.parts.body.scrollTop = 0;
        if (this.loadOf(id).state === 'waiting') this.load(id);
        else if (!this.refresh()) this.render();
    }

    /**
     * Reads the open tab again when its content has no other way to stay current.
     *
     * @returns {boolean} whether it is read
     */
    refresh() {
        const tab = this.tabs.find(({ id }) => id === this.tab);
        const { state } = this.loadOf(this.tab);
        const due = tab?.fresh === true && (state === 'ready' || state === 'failed');
        if (due) this.load(this.tab);
        return due;
    }

    /**
     * Reads what a tab shows. An answer for a place that is no longer on screen is dropped.
     *
     * @param {string} id the tab
     */
    async load(id) {
        const tab = this.tabs.find((candidate) => candidate.id === id);
        const place = this.id;
        if (!tab || place === null) return;
        const { loads } = this;
        loads.set(id, { state: 'loading', data: loads.get(id)?.data ?? null });
        this.render();
        try {
            loads.set(id, { state: 'ready', data: await tab.read(place) });
        } catch (_e) {
            loads.set(id, { state: 'failed', data: null });
        }
        if (loads === this.loads) this.render();
    }

    /**
     * Tells how far a tab is.
     *
     * @param {string} id the tab
     * @returns {TabLoad} its state and what it read
     */
    loadOf(id) {
        return this.loads.get(id) ?? NOT_LOADED;
    }

    /**
     * Lists the tabs the place has. One that failed to load stays, so it can be read again.
     *
     * @param {MapObject} object the place
     * @returns {{ tab: DetailsTab, count: number | null }[]} the tabs with their counts
     */
    tabsOf(object) {
        return this.tabs
            .filter(({ outOfGame }) => outOfGame || object.mark !== 'NOT_IN_GAME')
            .map((tab) => {
                const { state, data } = this.loadOf(tab.id);
                const count = tab.count(object, data);
                return { tab, count: count === 0 && state === 'failed' ? null : count };
            })
            .filter(({ count }) => count !== 0);
    }

    /** Renders the place on screen. */
    render() {
        const object = this.id === null ? undefined : this.model.objects.get(this.id);
        if (!object) return;
        const { head, tabs, body } = this.parts;
        const shown = this.tabsOf(object);
        const current = shown.find(({ tab }) => tab.id === this.tab) ?? shown[0];
        if (updateRegion(head, renderHead(this.model, object, this.loadOf(FIRST_TAB).data))) {
            applyTones(head);
        }
        tabs.hidden = shown.length === 0;
        updateRegion(
            tabs,
            krtHtml`${shown.map(({ tab, count }) => tabButton(tab.id, count, tab === current?.tab))}`,
        );
        body.setAttribute(
            'aria-busy',
            String(this.loadOf(current?.tab.id ?? '').state === 'loading'),
        );
        updateRegion(body, current ? this.content(current.tab, object) : krtHtml``);
        if (current && this.loadOf(current.tab.id).data !== null) current.tab.fill?.(body);
    }

    /**
     * Renders what stands below the tabs. What is there stays while it is read again.
     *
     * @param {DetailsTab} tab the open tab
     * @param {MapObject} object the place
     * @returns {KrtHtml} its content, or a line that says it loads or failed to
     */
    content(tab, object) {
        const { state, data } = this.loadOf(tab.id);
        if (data !== null) return tab.render(object, data);
        if (state === 'failed') {
            return krtHtml`<div class="empty-state"><p>${mapText('details.failed')}</p><button type="button" class="btn btn-ghost" data-details-retry>${mapText('retry')}</button></div>`;
        }
        return krtHtml`<p class="empty-state"><span class="krt-spinner" aria-hidden="true"></span> ${mapText('details.loading')}</p>`;
    }
}

/**
 * Renders the button of a tab.
 *
 * @param {string} id the tab
 * @param {number | null} count how many entries it has
 * @param {boolean} current whether it is open
 * @returns {KrtHtml} the button
 */
function tabButton(id, count, current) {
    return krtHtml`<button type="button" class="tab${current ? ' active' : ''}" data-details-tab="${id}"${
        current ? krtHtml` aria-current="page"` : ''
    }>${mapText(`tab.${id}`)}${
        count === null ? '' : krtHtml` <span class="tab-count">${count}</span>`
    }</button>`;
}
