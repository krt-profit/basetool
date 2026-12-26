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
 * The private notes of the slots (REQ-LOADOUT-009). A note is saved on its own; what is typed and
 * not saved outlives every new rendering of the editor.
 */

import { krtEvents } from '/js/kernel/event-delegation.js';
import { showFrontendErrorToast, showKrtConfirm } from '/js/kernel/toast.js';
import { armUnsavedChanges } from '/js/kernel/unsaved-changes.js';
import { STALE_WRITE } from '/js/loadout/ship-loadout-draft.js';

const HTTP_NOT_FOUND = 404;

/**
 * Wires the notes.
 *
 * @param {{ editor: HTMLElement, sections: KrtPageSections, text: (name: string) => string,
 *     draft: import('/js/loadout/ship-loadout-draft.js').LoadoutDraft }} page the page and its
 *     unsaved state
 * @returns {{ unsavedForm: () => HTMLFormElement | null }} finds a note that is not saved
 */
export function initNotes({ editor, sections, text, draft }) {
    /**
     * What is typed and not saved, by the field's id.
     *
     * @type {Map<string, string>}
     */
    const typed = new Map();
    let loadoutId = draft.loadoutId();

    /**
     * Finds the field of a note.
     *
     * @param {string} id the field's id
     * @returns {HTMLTextAreaElement | null} the field, null while its slot is not on the page
     */
    function fieldOf(id) {
        const field = document.getElementById(id);
        return field instanceof HTMLTextAreaElement ? field : null;
    }

    /** @returns {HTMLFormElement | null} the form of a note that is not saved */
    function unsavedForm() {
        for (const id of typed.keys()) {
            const form = fieldOf(id)?.form;
            if (form) return form;
        }
        return null;
    }

    /** Puts what was typed back into a new rendering of the same loadout. */
    function putBack() {
        if (draft.loadoutId() !== loadoutId) {
            loadoutId = draft.loadoutId();
            typed.clear();
        }
        typed.forEach((value, id) => {
            const field = fieldOf(id);
            if (!field?.form) return;
            field.value = value;
            armUnsavedChanges(field.form);
        });
    }

    /**
     * Renders the slots with the stored notes and keeps the focus near the note.
     *
     * @param {string} fieldId the id of the note's field
     */
    async function showNotes(fieldId) {
        await draft.rerender();
        if (document.activeElement === document.body) {
            fieldOf(fieldId)?.focus({ preventScroll: true });
        }
    }

    /**
     * Shows above the typed text what another page stored, or that it deleted the note, which needs
     * no word when nothing is typed. The rendered form carries the present counter, so the next save
     * goes through.
     *
     * @param {string} fieldId the id of the note's field
     */
    async function showStored(fieldId) {
        await showNotes(fieldId);
        const field = fieldOf(fieldId);
        const notice = field?.form?.querySelector('[data-note-stored]');
        const stored = notice?.querySelector('[data-note-stored-text]');
        const changed = notice?.querySelector('[data-note-changed]');
        const deleted = notice?.querySelector('[data-note-gone]');
        if (!field?.form || !(notice instanceof HTMLElement) || !stored) return;
        if (!(changed instanceof HTMLElement) || !(deleted instanceof HTMLElement)) return;
        const gone = !field.form.dataset.noteId;
        if (gone && !typed.get(fieldId)?.trim()) {
            typed.delete(fieldId);
            field.value = field.defaultValue;
            return;
        }
        stored.textContent = field.defaultValue;
        deleted.hidden = !gone;
        changed.hidden = !deleted.hidden;
        notice.hidden = false;
    }

    /**
     * Builds what a refused write does: a note changed or deleted elsewhere is shown as it is
     * stored, every other refusal is told.
     *
     * @param {string} fieldId the id of the note's field
     * @returns {Partial<KrtWriteOpts>} the handlers of the write
     */
    function refusals(fieldId) {
        return {
            async onConflict(/** @type {any} */ body) {
                if (body?.code === STALE_WRITE) await showStored(fieldId);
                else showFrontendErrorToast(body?.detail || text('conflict'));
                return true;
            },
            async onError(/** @type {number} */ status) {
                if (status !== HTTP_NOT_FOUND) return false;
                await showStored(fieldId);
                return true;
            },
        };
    }

    /**
     * Saves the note of a slot; an emptied one is deleted.
     *
     * @param {HTMLFormElement} form the note's form
     * @param {HTMLElement | null} submitter the save button
     */
    async function save(form, submitter) {
        const field = /** @type {HTMLTextAreaElement} */ (form.elements.namedItem('text'));
        const { slot, noteId, noteVersion } = form.dataset;
        const sent = field.value;
        if (!sent.trim()) {
            if (noteId) await remove(noteId, noteVersion, field.id);
            else typed.delete(field.id);
            draft.guard();
            return;
        }
        const url = `${draft.loadoutUrl()}/notes`;
        const result = await sections.write({
            method: noteId ? 'PUT' : 'POST',
            url: noteId ? `${url}/${encodeURIComponent(noteId)}` : url,
            payload: noteId ? { text: sent, version: Number(noteVersion) } : { slot, text: sent },
            submitter,
            successMessage: text('noteSaved'),
            ...refusals(field.id),
        });
        if (result.ok) await showWritten(field.id, sent);
        draft.guard();
    }

    /**
     * Deletes a note after asking.
     *
     * @param {string} noteId the note
     * @param {string | undefined} version its counter
     * @param {string} fieldId the id of its field
     */
    async function remove(noteId, version, fieldId) {
        const asked = typed.get(fieldId);
        const sure = await showKrtConfirm(
            text('noteTitle'),
            text('noteQuestion'),
            text('noteTitle'),
        );
        if (!sure) return;
        const result = await sections.write({
            method: 'DELETE',
            url: `${draft.loadoutUrl()}/notes/${encodeURIComponent(noteId)}?version=${Number(version)}`,
            successMessage: text('noteDeleted'),
            ...refusals(fieldId),
        });
        if (result.ok) await showWritten(fieldId, asked);
        draft.guard();
    }

    /**
     * Shows a written note here and tells the member's other pages. What was typed meanwhile stays.
     *
     * @param {string} fieldId the id of the note's field
     * @param {string | undefined} settled the text the write settled
     */
    async function showWritten(fieldId, settled) {
        if (typed.get(fieldId) === settled) typed.delete(fieldId);
        await showNotes(fieldId);
        sections.notify('loadouts');
    }

    editor.addEventListener('input', (event) => {
        const field = event.target;
        if (!(field instanceof HTMLTextAreaElement) || !field.closest('[data-note-form]')) return;
        if (field.value === field.defaultValue) typed.delete(field.id);
        else typed.set(field.id, field.value);
    });
    editor.addEventListener('submit', (event) => {
        const form = event.target;
        if (!(form instanceof HTMLFormElement) || !form.matches('[data-note-form]')) return;
        event.preventDefault();
        void save(form, event.submitter);
    });
    document.addEventListener('krt:swapped', putBack);
    krtEvents.on('click', 'loadout-note-delete', (button) => {
        const slot = button.closest('[data-slot]')?.getAttribute('data-slot') || '';
        return remove(
            button.dataset.noteId || '',
            button.dataset.noteVersion,
            `loadout-note-${slot}`,
        );
    });

    return { unsavedForm };
}
