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
import { krtFetch } from '/js/kernel/krt-fetch.js';
import {
    showFrontendErrorToast,
    showFrontendSuccessToast,
    showKrtConfirm,
} from '/js/kernel/toast.js';
import { armUnsavedChanges } from '/js/kernel/unsaved-changes.js';
import { isSameText } from '/js/loadout/loadout-text.js';
import { HTTP_NOT_FOUND, STALE_WRITE } from '/js/loadout/ship-loadout-draft.js';

/**
 * What a press on a note is about.
 *
 * @typedef {object} NoteWrite
 * @property {string} url the notes of the loadout
 * @property {string} loadoutId the loadout
 * @property {string} fieldId the id of the note's field
 * @property {HTMLElement} pressed the note's form or its delete button
 */

/**
 * @typedef {object} Notes
 * @property {() => string[]} texts lists what is typed and not saved
 * @property {() => HTMLFormElement | null} unsavedForm finds the form of one that is not saved
 */

/**
 * Wires the notes.
 *
 * @param {{ editor: HTMLElement, sections: KrtPageSections, text: (name: string) => string,
 *     hands: import('/js/loadout/ship-loadout-hands.js').Hands,
 *     draft: import('/js/loadout/ship-loadout-draft.js').LoadoutDraft }} page the page, what follows
 *     its renderings and its unsaved state
 * @returns {Notes} what the unsaved state asks
 */
export function initNotes({ editor, sections, text, hands, draft }) {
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

    /**
     * Puts what was typed back into a new rendering of the same loadout. A text whose slot or loadout is
     * gone is told; while the page shows no notes at all, as when they could not be read, it waits.
     */
    function putBack() {
        const isElsewhere = draft.loadoutId() !== loadoutId;
        loadoutId = draft.loadoutId();
        const showsNotes = !!editor.querySelector('[data-note-form]');
        typed.forEach((value, id) => {
            const field = isElsewhere ? null : fieldOf(id);
            if (field?.form && value !== field.defaultValue) {
                if (field.value !== value) field.value = value;
                armUnsavedChanges(field.form);
            } else if (field) {
                typed.delete(id);
            } else if (showsNotes || isElsewhere) {
                typed.delete(id);
                draft.tellDropped(value);
            }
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
     * goes through. When the refused text is what is stored, as after a save whose answer got lost, it
     * counts as saved.
     *
     * @param {string} fieldId the id of the note's field
     * @param {string | undefined} sent the refused text, undefined for a deletion
     */
    async function showStored(fieldId, sent) {
        await showNotes(fieldId);
        const field = fieldOf(fieldId);
        if (field?.form?.dataset.noteId && isSameText(field.defaultValue, sent ?? '')) {
            if (typed.get(fieldId) === sent) {
                typed.delete(fieldId);
                field.value = field.defaultValue;
            }
            showFrontendSuccessToast(text('noteSaved'));
            sections.notify('loadouts');
            return;
        }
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
     * @param {string} [sent] the refused text, left out for a deletion
     * @returns {Partial<KrtWriteOpts>} the handlers of the write
     */
    function refusals(fieldId, sent) {
        return {
            async onConflict(/** @type {any} */ body) {
                if (body?.code === STALE_WRITE) await showStored(fieldId, sent);
                else showFrontendErrorToast(body?.detail || text('conflict'));
                return true;
            },
            async onError(/** @type {number} */ status) {
                if (status !== HTTP_NOT_FOUND) return false;
                await showStored(fieldId, sent);
                return true;
            },
        };
    }

    /**
     * Describes a press on a note of the loadout on view.
     *
     * @param {HTMLElement} pressed the note's form or its delete button
     * @param {string} fieldId the id of the note's field
     * @returns {NoteWrite} what the press is about
     */
    function writeOf(pressed, fieldId) {
        return {
            url: `${draft.loadoutUrl()}/notes`,
            loadoutId: draft.loadoutId(),
            fieldId,
            pressed,
        };
    }

    /**
     * Runs a write of a note once the writes of the same note before are done and shown.
     *
     * @param {NoteWrite} write the write
     * @param {() => Promise<void>} task sends it
     * @returns {Promise<void>} resolved once its outcome is shown
     */
    function inTurn({ url, fieldId }, task) {
        return draft.writes.run('stored', () => krtFetch.serialize(`${url} ${fieldId}`, task));
    }

    /**
     * Saves the note of a slot; an emptied one is deleted.
     *
     * @param {HTMLFormElement} form the note's form
     */
    async function save(form) {
        const field = /** @type {HTMLTextAreaElement} */ (form.elements.namedItem('text'));
        const sent = field.value;
        const write = writeOf(form, field.id);
        const isNew = sent !== field.defaultValue;
        if (sent.trim()) {
            await inTurn(write, () => store(write, sent, isNew));
        } else if (form.dataset.noteId) {
            await remove(write, form.dataset.noteId);
        } else {
            typed.delete(field.id);
            draft.guard();
        }
    }

    /**
     * Stores the text of a press, unless a press before stored the same.
     *
     * @param {NoteWrite} write what the press is about
     * @param {string} sent the text
     * @param {boolean} isNew whether the text differed from the stored one at the press
     */
    async function store({ url, loadoutId: written, fieldId, pressed }, sent, isNew) {
        const present = draft.loadoutId() === written ? fieldOf(fieldId) : null;
        if (isNew && present?.defaultValue === sent) return;
        const { slot, noteId, noteVersion } = (present?.form ?? pressed).dataset;
        const result = await sections.write({
            method: noteId ? 'PUT' : 'POST',
            url: noteId ? `${url}/${encodeURIComponent(noteId)}` : url,
            payload: noteId ? { text: sent, version: Number(noteVersion) } : { slot, text: sent },
            submitter: false,
            successMessage: text('noteSaved'),
            ...refusals(fieldId, sent),
        });
        if (!result.ok) return;
        const stored = /** @type {ApiDto<'LoadoutNoteDto'>} */ (result.body);
        if (present?.form && present.isConnected) {
            present.form.dataset.noteId = stored.id;
            present.form.dataset.noteVersion = String(stored.version);
            present.defaultValue = stored.text ?? sent;
        }
        await showWritten(fieldId, sent);
    }

    /**
     * Deletes a note after asking, unless a press before did so.
     *
     * @param {NoteWrite} write what the press is about
     * @param {string} noteId the note
     */
    async function remove(write, noteId) {
        const { url, loadoutId: written, fieldId, pressed } = write;
        const asked = typed.get(fieldId);
        const sure = await showKrtConfirm(
            text('noteTitle'),
            text('noteQuestion'),
            text('noteTitle'),
        );
        if (!sure) return;
        await inTurn(write, async () => {
            const present = draft.loadoutId() === written ? noteOnPage(noteId) : pressed;
            if (!present) return;
            const version = Number(present.dataset.noteVersion);
            const result = await sections.write({
                method: 'DELETE',
                url: `${url}/${encodeURIComponent(noteId)}?version=${version}`,
                successMessage: text('noteDeleted'),
                ...refusals(fieldId),
            });
            if (result.ok) await showWritten(fieldId, asked);
        });
    }

    /**
     * Finds what carries the present counter of a note: its form, or its button without a slot.
     *
     * @param {string} noteId the note
     * @returns {HTMLElement | null} the element, null when the page no longer shows the note
     */
    function noteOnPage(noteId) {
        const named = `[data-note-id="${CSS.escape(noteId)}"]`;
        return (
            editor.querySelector(`form${named}`) ??
            editor.querySelector(`button[data-trigger="loadout-note-delete"]${named}`)
        );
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
        void save(form);
    });
    hands.onReplaced(putBack);
    krtEvents.on('click', 'loadout-note-delete', (button) => {
        const slot = button.closest('[data-slot]')?.getAttribute('data-slot') || '';
        return remove(writeOf(button, `loadout-note-${slot}`), button.dataset.noteId || '');
    });

    return { texts: () => [...typed.values()], unsavedForm };
}
