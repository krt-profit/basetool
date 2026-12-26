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
 * The requests of the loadout page that hold work of the member until they are answered
 * (REQ-LOADOUT-032): leaving the page asks meanwhile, and what builds on them waits.
 */

import { giveFocusBack } from '/js/kernel/focus-return.js';
import { askLast, isAwaited } from '/js/kernel/last-wish.js';
import { placeOf, twinOf } from '/js/loadout/ship-loadout-hands.js';

/**
 * What a request does: an edit of the unsaved state, a change of what the loadout stores, or
 * anything else the member entered.
 *
 * @typedef {'edit' | 'stored' | 'other'} WriteKind
 */

/**
 * @typedef {object} Writes
 * @property {<T>(kind: WriteKind, task: () => Promise<T>,
 *     dialog?: import('/js/kernel/own-dialog.js').OwnDialog) => Promise<T>} run runs a request and
 *     what shows its outcome; a dialog that stays open gets back the focus its disabled button lost
 * @property {(dialog: import('/js/kernel/own-dialog.js').OwnDialog, kind: WriteKind,
 *     task: () => Promise<boolean>) => Promise<void>} send runs a request with what was typed into a
 *     dialog; the task answers whether it is stored
 * @property {() => boolean} holdsText whether the open dialog holds text whose request failed
 * @property {(kind?: WriteKind) => boolean} any whether one of the kind, or one at all, is under way
 * @property {(kind?: WriteKind) => Promise<void>} settled waits until none of the kind, or none at
 *     all, is under way
 * @property {(button: HTMLElement, open: (button: HTMLElement) => void) => Promise<void>} afterStored
 *     opens what a button opens once the loadout stores every change before, unless the member went on
 *     to something else
 * @property {() => boolean} isAsked whether a press waits in `afterStored`
 */

/**
 * Keeps the running requests of a page.
 *
 * @param {import('/js/loadout/ship-loadout-hands.js').Hands} hands tells what the member is at
 * @param {() => void} changed hears that a request started or ended
 * @returns {Writes} the requests
 */
export function trackWrites(hands, changed) {
    /** @type {Map<Promise<unknown>, WriteKind>} */
    const running = new Map();
    /**
     * The opening whose text could not be stored.
     *
     * @type {import('/js/kernel/own-dialog.js').OwnDialog | null}
     */
    let unsent = null;
    /**
     * The last press that had to wait for the loadout to be stored.
     *
     * @type {import('/js/kernel/last-wish.js').Wish | null}
     */
    let asked = null;

    /**
     * Lists the running requests.
     *
     * @param {WriteKind} [kind] the kind, every one when left out
     * @returns {Promise<unknown>[]} the requests
     */
    function runningOf(kind) {
        return [...running].filter(([, it]) => !kind || it === kind).map(([run]) => run);
    }

    /**
     * Waits until no request is under way, those included that start meanwhile.
     *
     * @param {WriteKind} [kind] the kind, every one when left out
     */
    async function settled(kind) {
        while (runningOf(kind).length > 0) await Promise.allSettled(runningOf(kind));
    }

    /**
     * Runs a request and what shows its outcome.
     *
     * @template T
     * @param {WriteKind} kind what the request does
     * @param {() => Promise<T>} task sends it
     * @param {import('/js/kernel/own-dialog.js').OwnDialog} [dialog] the dialog whose button sent it
     * @returns {Promise<T>} its outcome
     */
    async function run(kind, task, dialog) {
        const focused = document.activeElement;
        const started = task();
        running.set(started, kind);
        changed();
        try {
            return await started;
        } finally {
            running.delete(started);
            changed();
            if (dialog?.isShown() && document.activeElement === document.body) {
                giveFocusBack(focused);
            }
        }
    }

    return {
        run,
        async send(dialog, kind, task) {
            const isStored = await run(kind, task, dialog);
            if (!isStored && dialog.isShown()) unsent = dialog;
        },
        holdsText: () => !!unsent?.isShown(),
        any: (kind) => runningOf(kind).length > 0,
        settled,
        async afterStored(button, open) {
            if (runningOf('stored').length === 0) {
                open(button);
                return;
            }
            const wish = { what: button.dataset.trigger || '', of: placeOf(button) };
            await askLast(wish, async () => {
                asked = wish;
                await settled('stored');
                if (!isAwaited(wish) || hands.busy()) return;
                const present = twinOf(button);
                if (present) open(present);
            });
        },
        isAsked: () => !!asked && isAwaited(asked),
    };
}
