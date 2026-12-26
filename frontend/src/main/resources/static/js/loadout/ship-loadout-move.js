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
import { openOwnDialog } from '/js/kernel/own-dialog.js';
import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';
import { STALE_WRITE } from '/js/loadout/ship-loadout-draft.js';

const MOVE_MODAL = 'loadout-move-modal';

/**
 * What one opening of the dialog moves, and the slots, entries and counters it was opened with.
 *
 * @typedef {object} Moving
 * @property {import('/js/kernel/own-dialog.js').OwnDialog} dialog the opening
 * @property {string} url the loadout
 * @property {string} from the slot
 * @property {string} noteId the note, empty for an entry
 * @property {number} noteVersion the counter of the note
 * @property {number} equipmentVersion the counter of slots and paint
 * @property {string[]} taken the slots with an entry
 * @property {HTMLOptionElement[]} slots an option for each slot
 * @property {Map<string, string>} orphans the parts of the entries without a slot, by {@link slotKey}
 */

/**
 * Wires the move dialog. A move works on what is saved, so it waits for unsaved changes.
 *
 * @param {{ sections: KrtPageSections, text: (name: string) => string,
 *     draft: import('/js/loadout/ship-loadout-draft.js').LoadoutDraft }} page the page and its
 *     unsaved state
 */
export function initMoveDialog({ sections, text, draft }) {
    const form = document.getElementById('loadout-move-form');
    const chooser = document.getElementById('loadout-move-target');
    if (!(form instanceof HTMLFormElement) || !(chooser instanceof HTMLSelectElement)) return;
    const target = chooser;
    const subject = form.querySelector('[data-move-subject]');
    const notice = form.querySelector('[data-move-replaced]');
    const submit = form.querySelector('[type="submit"]');

    /** @type {Moving | null} */
    let opened = null;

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
        const from = place?.getAttribute('data-slot') || '';
        const moving = {
            dialog: openOwnDialog(MOVE_MODAL, { focus: target }),
            url: draft.loadoutUrl(),
            from,
            noteId: button.dataset.noteId || '',
            noteVersion: Number(button.dataset.noteVersion || 0),
            equipmentVersion: draft.equipmentVersion(),
            taken: draft.entries().map((entry) => /** @type {{ slot: string }} */ (entry).slot),
            slots: slotOptions(),
            orphans: orphanParts(),
        };
        opened = moving;
        if (subject) {
            subject.textContent =
                place?.getAttribute('data-slot-name') || place?.getAttribute('data-part') || from;
        }
        fillTargets(moving);
        showReplaced();
    }

    /**
     * Offers every slot but the own one, for a note only those without a note.
     *
     * @param {Moving} moving what moves
     */
    function fillTargets(moving) {
        const [choose] = target.options;
        const offered = moving.slots.filter(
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
     * @param {Moving} moving what moves
     * @returns {string[]} the slots with their parts
     */
    function replaced({ from, noteId, taken, slots, orphans }) {
        if (noteId || !target.value) return [];
        return taken
            .filter((slot) => standsWithin(slot, target.value) && !standsWithin(slot, from))
            .map((slot) => {
                const option = slots.find((it) => slotKey(it.value) === slotKey(slot));
                const part = option?.dataset.part || orphans.get(slotKey(slot));
                return part ? `${option?.text || slot}: ${part}` : option?.text || slot;
            });
    }

    /** Shows which entries go and words the button after it. */
    function showReplaced() {
        const going = opened ? replaced(opened) : [];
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
     * @param {Moving} moving what moves
     * @returns {{ method: string, url: string, payload: object }} the request
     */
    function request(moving) {
        const to = target.value;
        if (moving.noteId) {
            return {
                method: 'PUT',
                url: `${moving.url}/notes/${encodeURIComponent(moving.noteId)}/slot`,
                payload: { slot: to, version: moving.noteVersion },
            };
        }
        return {
            method: 'POST',
            url: `${moving.url}/moves`,
            payload: {
                equipmentVersion: moving.equipmentVersion,
                from: moving.from,
                to,
                replace: replaced(moving).length > 0,
            },
        };
    }

    /**
     * Moves what the dialog was opened for and shows the outcome.
     *
     * @param {Moving} moving what moves
     * @param {HTMLElement | null} submitter the pressed button
     */
    async function move(moving, submitter) {
        const result = await sections.write({
            ...request(moving),
            submitter,
            toast: false,
            async onConflict(/** @type {any} */ body) {
                if (body?.code !== STALE_WRITE) {
                    showFrontendErrorToast(body?.detail || text('conflict'));
                    return true;
                }
                moving.dialog.close();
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
        if (!result.ok) return;
        const stayed = /** @type {{ stayed?: string[] }} */ (result.body || {}).stayed || [];
        showFrontendSuccessToast(
            stayed.length === 0
                ? text('moved')
                : `${text('moved')} ${text('moveStayed')} ${stayed.join(', ')}`,
        );
        moving.dialog.close();
        await draft.refresh();
    }

    target.addEventListener('change', showReplaced);
    form.addEventListener('submit', (event) => {
        event.preventDefault();
        const moving = opened;
        if (!moving) return;
        void draft.writes.run('stored', () => move(moving, event.submitter), moving.dialog);
    });
    krtEvents.on('click', 'loadout-entry-move', (button) => draft.writes.afterStored(button, open));
    krtEvents.on('click', 'loadout-note-move', (button) => draft.writes.afterStored(button, open));
}

/**
 * Reads the parts of the entries without a slot.
 *
 * @returns {Map<string, string>} the parts by {@link slotKey}
 */
function orphanParts() {
    return new Map(
        Array.from(document.querySelectorAll('[data-orphan-entry]'), (entry) => [
            slotKey(entry.getAttribute('data-slot') || ''),
            entry.getAttribute('data-part') || '',
        ]),
    );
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
