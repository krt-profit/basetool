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
import { retryNote, staleNote, waitNote } from '/js/starmap/starmap-load-notes.js';
import { updateRegion } from '/js/starmap/starmap-region.js';
import { mapText } from '/js/starmap/starmap-text.js';
import { applyTones } from '/js/starmap/starmap-tones.js';

/** @import { DetailsAdditions } from '/js/starmap/starmap-additions.js' */
/** @import { LoadState } from '/js/starmap/starmap-loader.js' */
/** @import { MapObject, StarmapModel } from '/js/starmap/starmap-model.js' */

/**
 * A tab of the details.
 *
 * @typedef {object} DetailsTab
 * @property {string} id its name, also of its text
 * @property {boolean} atOnce whether it loads with the details instead of when it is opened
 * @property {'prices' | 'stock'} [source] what its content follows, if anything
 * @property {boolean} [fresh] whether it is read again each time it opens
 * @property {boolean} outOfGame whether a place that is no longer in the game has it
 * @property {(object: MapObject, data: any) => number | null} count how many entries it has, or null
 *     for a tab that always shows; `data` is what it read, or null before that
 * @property {(id: string, again: boolean) => Promise<any>} read reads what it shows; `again` while the
 *     member looks at it
 * @property {(data: any) => void} [onRead] hears what was read about the place on screen
 * @property {(object: MapObject, data: any) => KrtHtml} render renders what it read
 * @property {(body: HTMLElement, data: any) => void} [fill] writes the parts of its content that change while
 *     the rest stays
 * @property {() => void} [reset] hears that it is opened anew
 * @property {(body: HTMLElement, again: () => void) => void} [bind] connects what its content does;
 *     `again` renders the tab
 */

/**
 * What is loaded for a tab.
 *
 * @typedef {object} TabLoad
 * @property {LoadState} state how far it is
 * @property {any} data what it read, or null
 * @property {boolean} pressed whether a button asked for it
 * @property {boolean} [due] whether it has to be read once more after the running read
 */

/**
 * The elements of the details.
 *
 * @typedef {object} DetailsParts
 * @property {HTMLElement} panel the panel
 * @property {HTMLElement} head its head
 * @property {HTMLElement} tabs the row of tabs
 * @property {HTMLElement} note says that the open tab could not be read again
 * @property {HTMLElement} body the part below the tabs
 */

/** @type {TabLoad} */
const NOT_LOADED = { state: 'waiting', data: null, pressed: false };

/** The data attribute of the button that reads a tab again. */
const RETRY = krtHtml`data-details-retry`;

/** The id of the tab the details open on. */
export const FIRST_TAB = 'overview';

/**
 * Hears what a member does with the details.
 *
 * @typedef {object} DetailsHandlers
 * @property {() => void} onClose hears that they closed them
 * @property {() => void} onTab hears that another tab is on screen
 * @property {(id: string) => void} onMeasure hears that they measure from an object
 */

/** Shows the details of one place. */
export class PlaceDetails {
    /**
     * @param {DetailsParts} parts the elements
     * @param {StarmapModel} model the loaded objects
     * @param {DetailsTab[]} tabs the tabs in their order
     * @param {DetailsHandlers} handlers hears what a member does
     * @param {DetailsAdditions} additions what extensions add
     */
    constructor(parts, model, tabs, { onClose, onTab, onMeasure }, additions) {
        this.parts = parts;
        this.model = model;
        this.tabs = tabs;
        this.additions = additions;
        /** @type {string | null} */
        this.id = null;
        this.tab = FIRST_TAB;
        this.onTab = onTab;
        /**
         * The tab on screen.
         *
         * @type {string | null}
         */
        this.shown = null;
        /** @type {Map<string, TabLoad>} */
        this.loads = new Map();
        parts.head.addEventListener('click', (event) => {
            const target = /** @type {Element} */ (event.target);
            const measure = target.closest('[data-details-measure]');
            const from =
                measure instanceof HTMLElement ? measure.dataset.detailsMeasure : undefined;
            if (target.closest('[data-details-close]')) onClose();
            else if (from) onMeasure(from);
        });
        parts.panel.addEventListener('keydown', (event) => {
            if (event.key === 'Escape' && !event.defaultPrevented) onClose();
        });
        parts.tabs.addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('[data-details-tab]');
            const id = button instanceof HTMLElement ? button.dataset.detailsTab : undefined;
            if (id) this.open(id);
        });
        for (const region of [parts.note, parts.body]) {
            region.addEventListener('click', (event) => {
                const target = /** @type {Element} */ (event.target);
                const current = this.current();
                if (!current || !target.closest('[data-details-retry]')) return;
                if (this.loadOf(current.id).state === 'failed') this.load(current.id, true);
            });
        }
        parts.body.addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('button');
            if (button) additions.onPress(button);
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
            this.tabs.forEach((tab) => tab.reset?.());
            this.additions.onPlace((id !== null && this.model.objects.get(id)) || null);
            if (id !== null)
                this.tabs.filter(({ atOnce }) => atOnce).forEach((tab) => this.load(tab.id));
        }
        this.render();
    }

    /**
     * Opens a tab and loads it unless it is there. One the place does not have yet opens as soon as it
     * has it.
     *
     * @param {string} id the tab
     */
    open(id) {
        this.tab = id;
        this.parts.body.scrollTop = 0;
        const tab = this.current();
        if (tab?.id === id) {
            tab.reset?.();
            if (this.loadOf(id).state === 'waiting') this.load(id);
            else this.refresh();
        }
        this.render();
    }

    /**
     * Reads again what follows a source that changed: the open tab at once, another one when it opens.
     *
     * @param {'prices' | 'stock' | null} source what changed, or null for the place itself
     */
    follow(source) {
        const current = this.current();
        for (const tab of this.tabs) {
            if (source !== null && tab.source !== source) continue;
            if (tab === current || (source === null && tab.atOnce)) this.reread(tab.id);
            else if (!tab.atOnce) this.loads.delete(tab.id);
        }
    }

    /** Reads the open tab again unless it is being read, when part of its content changes unannounced. */
    refresh() {
        const tab = this.current();
        if (tab?.fresh && this.loadOf(tab.id).state !== 'loading') this.reread(tab.id);
    }

    /**
     * Reads a loaded tab again, after the running read when there is one.
     *
     * @param {string} id the tab
     */
    reread(id) {
        const load = this.loadOf(id);
        if (load.state === 'loading') load.due = true;
        else if (load.state !== 'waiting') this.load(id);
    }

    /**
     * Finds the tab on screen: the opened one, else the first the place has.
     *
     * @returns {DetailsTab | undefined} the tab, or undefined without a place or a tab
     */
    current() {
        const object = this.id === null ? undefined : this.model.objects.get(this.id);
        const shown = object ? this.tabsOf(object).map(({ tab }) => tab) : [];
        return shown.find(({ id }) => id === this.tab) ?? shown[0];
    }

    /**
     * Reads what a tab shows. An answer for a place that is no longer on screen is dropped; a failure
     * keeps what was read before.
     *
     * @param {string} id the tab
     * @param {boolean} [pressed] whether a button asked for it
     */
    async load(id, pressed = false) {
        const tab = this.tabs.find((candidate) => candidate.id === id);
        const place = this.id;
        if (!tab || place === null) return;
        const { loads } = this;
        const data = loads.get(id)?.data ?? null;
        /** @type {TabLoad} */
        const running = { state: 'loading', data, pressed };
        loads.set(id, running);
        this.render();
        /** @type {TabLoad} */
        let done;
        try {
            done = { state: 'ready', data: await tab.read(place, data !== null), pressed: false };
        } catch (_e) {
            done = { state: 'failed', data, pressed: false };
        }
        if (loads !== this.loads || loads.get(id) !== running) return;
        if (done.state === 'ready' || !running.due) loads.set(id, done);
        if (done.state === 'ready') tab.onRead?.(done.data);
        if (running.due) this.load(id);
        else this.render();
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
     * Lists the tabs the place has. One that never loaded because it failed stays, so it can be read
     * again.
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
                const unread = state === 'failed' && data === null;
                return { tab, count: count === 0 && unread ? null : count };
            })
            .filter(({ count }) => count !== 0);
    }

    /** Renders the place on screen. */
    render() {
        const object = this.id === null ? undefined : this.model.objects.get(this.id);
        this.renderNote(object && this.current());
        if (!object) return;
        const { head, tabs, body } = this.parts;
        const shown = this.tabsOf(object);
        const current = this.current();
        const facts = this.loadOf(FIRST_TAB).data;
        const added = this.additions.head(object);
        if (updateRegion(head, krtHtml`${renderHead(this.model, object, facts)}${added}`)) {
            applyTones(head);
        }
        tabs.hidden = shown.length === 0;
        updateRegion(
            tabs,
            krtHtml`${shown.map(({ tab, count }) => tabButton(tab.id, count, tab === current))}`,
        );
        body.setAttribute('aria-busy', String(this.loadOf(current?.id ?? '').state === 'loading'));
        updateRegion(body, current ? this.content(current, object) : krtHtml``);
        const { data } = this.loadOf(current?.id ?? '');
        if (data !== null) current?.fill?.(body, data);
        const tab = current?.id ?? null;
        if (tab === this.shown) return;
        this.shown = tab;
        this.onTab();
    }

    /**
     * Says above the open tab that what it shows could not be read again. The keyboard focus goes from
     * the button to the tab when that worked.
     *
     * @param {DetailsTab | undefined} tab the open tab, or undefined without one
     */
    renderNote(tab) {
        const { note, body } = this.parts;
        const { state, data, pressed } = this.loadOf(tab?.id ?? '');
        const stale = data !== null && (state === 'failed' || pressed);
        const held = note.contains(document.activeElement);
        updateRegion(note, stale ? staleNote(RETRY, pressed) : krtHtml``);
        if (held && !stale) body.focus({ preventScroll: true });
    }

    /**
     * Renders what stands below the tabs. What is there stays while it is read again.
     *
     * @param {DetailsTab} tab the open tab
     * @param {MapObject} object the place
     * @returns {KrtHtml} its content, or a line that says it loads or failed to
     */
    content(tab, object) {
        const { state, data, pressed } = this.loadOf(tab.id);
        if (data !== null) return tab.render(object, data);
        return state === 'failed' ? retryNote(RETRY) : waitNote(pressed ? RETRY : null);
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
