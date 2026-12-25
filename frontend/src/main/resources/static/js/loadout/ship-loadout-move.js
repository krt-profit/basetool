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

/** The dialog that moves an entry or a note to another slot (REQ-LOADOUT-018). */

import { krtEvents } from '/js/kernel/event-delegation.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';
import { STALE_WRITE } from '/js/loadout/ship-loadout-draft.js';

const MOVE_MODAL = 'loadout-move-modal';

/** @typedef {{ from: string, noteId: string, noteVersion: number }} Moving */

/**
 * Wires the move dialog. A move works on what is saved, so it waits for unsaved changes.
 *
 * @param {{ sections: KrtPageSections, text: (name: string) => string,
 *     draft: import('/js/loadout/ship-loadout-draft.js').LoadoutDraft,
 *     showOutcome: (loadoutId: string) => Promise<void> }} page the page, its unsaved state and
 *     what shows a write
 */
export function initMoveDialog({ sections, text, draft, showOutcome }) {
    const form = document.getElementById('loadout-move-form');
    const chooser = document.getElementById('loadout-move-target');
    if (!(form instanceof HTMLFormElement) || !(chooser instanceof HTMLSelectElement)) return;
    const target = chooser;
    const subject = form.querySelector('[data-move-subject]');
    const notice = form.querySelector('[data-move-replaced]');
    const submit = form.querySelector('[type="submit"]');

    /** @type {Moving} */
    let moving = { from: '', noteId: '', noteVersion: 0 };

    /**
     * Opens the dialog for the slot a button belongs to.
     *
     * @param {HTMLElement} button the pressed button
     */
    function open(button) {
        if (draft.holdsChanges()) {
            showFrontendErrorToast(text('moveUnsaved'));
            return;
        }
        const place = button.closest('details, [data-slot]');
        moving = {
            from: place?.getAttribute('data-slot') || '',
            noteId: button.dataset.noteId || '',
            noteVersion: Number(button.dataset.noteVersion || 0),
        };
        if (subject) {
            subject.textContent =
                place?.getAttribute('data-slot-name') ||
                place?.getAttribute('data-part') ||
                moving.from;
        }
        fillTargets();
        showReplaced();
        krtModal.open(MOVE_MODAL, { focus: target });
    }

    /** Offers every slot but the own one, for a note only those without a note. */
    function fillTargets() {
        const [choose] = target.options;
        const offered = slotOptions().filter(
            (option) =>
                slotKey(option.value) !== slotKey(moving.from) &&
                !(moving.noteId && option.dataset.noted === 'true'),
        );
        target.replaceChildren(
            choose,
            ...offered.map((option) => /** @type {Node} */ (option.cloneNode(true))),
        );
        target.value = '';
    }

    /**
     * Names the entries that go when the entry moves to the chosen slot.
     *
     * @returns {string[]} the slots with their parts
     */
    function replaced() {
        if (moving.noteId || !target.value) return [];
        const options = slotOptions();
        const orphans = Array.from(document.querySelectorAll('[data-orphan-entry]'));
        return draft
            .entries()
            .map((entry) => /** @type {{ slot: string }} */ (entry).slot)
            .filter((slot) => standsWithin(slot, target.value) && !standsWithin(slot, moving.from))
            .map((slot) => {
                const option = options.find((it) => slotKey(it.value) === slotKey(slot));
                const orphan = orphans.find(
                    (it) => slotKey(it.getAttribute('data-slot') || '') === slotKey(slot),
                );
                const part = option?.dataset.part || orphan?.getAttribute('data-part');
                return part ? `${option?.text || slot}: ${part}` : option?.text || slot;
            });
    }

    /** Shows which entries go and words the button after it. */
    function showReplaced() {
        const going = replaced();
        const list = notice?.querySelector('ul');
        if (!(notice instanceof HTMLElement) || !list || !submit) return;
        list.replaceChildren(
            ...going.map((name) => {
                const item = document.createElement('li');
                item.textContent = name;
                return item;
            }),
        );
        notice.hidden = going.length === 0;
        submit.textContent = text(going.length === 0 ? 'moveSubmit' : 'moveReplace');
    }

    /**
     * Builds the write of the dialog.
     *
     * @returns {{ method: string, url: string, payload: object }} the request
     */
    function request() {
        const to = target.value;
        if (moving.noteId) {
            return {
                method: 'PUT',
                url: `${draft.loadoutUrl()}/notes/${encodeURIComponent(moving.noteId)}/slot`,
                payload: { slot: to, version: moving.noteVersion },
            };
        }
        return {
            method: 'POST',
            url: `${draft.loadoutUrl()}/moves`,
            payload: {
                equipmentVersion: draft.equipmentVersion(),
                from: moving.from,
                to,
                replace: replaced().length > 0,
            },
        };
    }

    target.addEventListener('change', showReplaced);
    form.addEventListener('submit', async (event) => {
        event.preventDefault();
        const loadoutId = draft.loadoutId();
        const result = await sections.write({
            ...request(),
            submitter: event.submitter,
            toast: false,
            async onConflict(/** @type {any} */ body) {
                if (body?.code !== STALE_WRITE) {
                    showFrontendErrorToast(body?.detail || text('conflict'));
                    return true;
                }
                krtModal.close(MOVE_MODAL);
                if (await draft.refresh({ broadcast: false })) {
                    showFrontendErrorToast(text('conflict'));
                }
                return true;
            },
            onError(/** @type {number} */ _status, /** @type {any} */ body) {
                if (!body?.detail) return false;
                showFrontendErrorToast(body.detail);
                return true;
            },
        });
        if (result.ok) {
            const stayed = /** @type {{ stayed?: string[] }} */ (result.body || {}).stayed || [];
            showFrontendSuccessToast(
                stayed.length === 0
                    ? text('moved')
                    : `${text('moved')} ${text('moveStayed')} ${stayed.join(', ')}`,
            );
            krtModal.close(MOVE_MODAL);
            await showOutcome(loadoutId);
        }
        draft.guard();
    });
    krtEvents.on('click', 'loadout-entry-move', open);
    krtEvents.on('click', 'loadout-note-move', open);
}

/**
 * Lists the slots the page offers as targets.
 *
 * @returns {HTMLOptionElement[]} an option for each slot
 */
function slotOptions() {
    const template = document.getElementById('loadout-move-targets');
    return template instanceof HTMLTemplateElement
        ? Array.from(template.content.querySelectorAll('option'))
        : [];
}

/**
 * Spells a path as slots are compared.
 *
 * @param {string} path the slot's path
 * @returns {string} the path ignoring case
 */
function slotKey(path) {
    return path.toLowerCase();
}

/**
 * Tells whether a slot is another one or stands below it.
 *
 * @param {string} path the slot's path
 * @param {string} top the path of the other slot
 * @returns {boolean} true when it does
 */
function standsWithin(path, top) {
    return slotKey(path) === slotKey(top) || slotKey(path).startsWith(`${slotKey(top)}/`);
}
