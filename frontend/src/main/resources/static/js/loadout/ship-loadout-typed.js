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
 * What is typed into a quality and not sent yet (REQ-LOADOUT-032). A field that is rendered anew
 * keeps it, and leaving the field sends it even when the browser reports no change for it.
 */

/**
 * @typedef {object} TypedFields
 * @property {() => boolean} any whether a field holds text that is not sent
 * @property {(field: HTMLInputElement) => () => void} take notes that a field's text is being sent;
 *     the returned function puts it back when no answer came, unless the field was used since
 * @property {(field: HTMLInputElement) => void} refuse notes that a field did not accept its text
 * @property {() => void} clear forgets everything typed
 */

/**
 * Follows the quality fields of the editor.
 *
 * @param {object} page the page
 * @param {HTMLElement} page.editor the container the editor renders into
 * @param {() => string} page.loadoutId the loadout on view
 * @param {(field: HTMLInputElement) => unknown} page.offer sends what a field holds
 * @param {() => void} page.changed hears that text was typed
 * @returns {TypedFields} what the unsaved state asks
 */
export function followTypedQualities({ editor, loadoutId, offer, changed }) {
    /**
     * The typed text by the field's id, and whether its field refused it.
     *
     * @type {Map<string, { value: string, refused: boolean }>}
     */
    const typed = new Map();
    /**
     * The last sending of each field, by the field's id.
     *
     * @type {Map<string, object>}
     */
    const sent = new Map();
    let shown = loadoutId();

    /** Forgets everything typed and sent. */
    function clear() {
        typed.clear();
        sent.clear();
    }

    /** Puts what is typed into the fields on the page. */
    function show() {
        typed.forEach(({ value }, id) => {
            const field = document.getElementById(id);
            if (field instanceof HTMLInputElement) field.value = value;
            else typed.delete(id);
        });
    }

    /**
     * Finds the quality field an event came from.
     *
     * @param {Event} event the event
     * @returns {HTMLInputElement | null} the field, null for another control
     */
    function fieldOf(event) {
        const field = event.target;
        return field instanceof HTMLInputElement && field.dataset.trigger === 'loadout-quality'
            ? field
            : null;
    }

    editor.addEventListener('input', (event) => {
        const field = fieldOf(event);
        if (!field) return;
        if (field.value === field.defaultValue) typed.delete(field.id);
        else typed.set(field.id, { value: field.value, refused: false });
        changed();
    });
    editor.addEventListener('focusout', (event) => {
        const field = fieldOf(event);
        if (field?.isConnected && typed.get(field.id)?.refused === false) offer(field);
    });
    document.addEventListener('krt:swapped', () => {
        if (loadoutId() !== shown) {
            shown = loadoutId();
            clear();
        }
        show();
    });

    return {
        any: () => typed.size > 0,
        take({ id, value }) {
            const sending = {};
            sent.set(id, sending);
            typed.delete(id);
            return () => {
                if (sent.get(id) !== sending || typed.has(id)) return;
                typed.set(id, { value, refused: false });
                show();
                changed();
            };
        },
        refuse: (field) => void typed.set(field.id, { value: field.value, refused: true }),
        clear,
    };
}
