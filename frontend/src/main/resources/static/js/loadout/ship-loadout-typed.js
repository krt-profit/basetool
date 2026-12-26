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
 * What is typed into a quality and not stored in the unsaved state yet (REQ-LOADOUT-032). A field
 * that is rendered anew keeps it, and leaving the field sends it even when the browser reports no
 * change for it.
 */

import { krtMaintenance } from '/js/kernel/krt-maintenance.js';

/**
 * The text of a field: typed, refused by its field, or sent and not answered. It belongs to the
 * blueprint its field stood for.
 *
 * @typedef {{ value: string, blueprint?: string, state: 'typed' | 'refused' | 'sending' }} TypedText
 */

/**
 * @typedef {object} TypedFields
 * @property {() => string[]} texts lists the texts that are not in the unsaved state
 * @property {(field: HTMLInputElement) => (answered: boolean) => void} send notes that a field's
 *     text is being sent; the returned function takes the outcome
 * @property {(field: HTMLInputElement) => void} refuse notes that a field did not accept its text
 * @property {() => void} clear forgets everything typed
 */

/**
 * Follows the quality fields of the editor.
 *
 * @param {object} page the page
 * @param {HTMLElement} page.editor the container the editor renders into
 * @param {import('/js/loadout/ship-loadout-hands.js').Hands} page.hands follows the renderings
 * @param {() => string} page.loadoutId the loadout on view
 * @param {(field: HTMLInputElement) => unknown} page.offer sends what a field holds
 * @param {() => void} page.changed hears that text was typed or sent
 * @param {(text: string) => void} page.dropped hears that the field of a text is gone
 * @returns {TypedFields} what the unsaved state asks
 */
export function followTypedQualities({ editor, hands, loadoutId, offer, changed, dropped }) {
    /** @type {Map<string, TypedText>} */
    const typed = new Map();
    let shown = loadoutId();

    /** Puts what is typed into the fields on the page, those of another loadout excepted. */
    function show() {
        if (loadoutId() !== shown) {
            shown = loadoutId();
            typed.forEach((text, id) => drop(id, text));
        }
        typed.forEach((text, id) => {
            const field = fieldOf(id, text);
            const isTyped = text.state === 'typed';
            if (field && !(isTyped && text.value === field.defaultValue)) write(field, text.value);
            else if (field) typed.delete(id);
            else if (text.state !== 'sending') drop(id, text);
        });
    }

    /**
     * Forgets a text whose field is gone.
     *
     * @param {string} id the field's id
     * @param {TypedText} text the text
     */
    function drop(id, { value }) {
        typed.delete(id);
        dropped(value);
    }

    editor.addEventListener('input', (event) => {
        const field = qualityOf(event);
        if (!field) return;
        const isStored = field.value === field.defaultValue;
        if (isStored && typed.get(field.id)?.state !== 'sending') typed.delete(field.id);
        else typed.set(field.id, textOf(field, 'typed'));
        changed();
    });
    editor.addEventListener('focusout', (event) => {
        const field = qualityOf(event);
        if (!field || hands.replacing()) return;
        if (typed.get(field.id)?.state === 'typed') offer(field);
    });
    hands.onReplaced(show);
    document.addEventListener('krt:reachable', () => {
        show();
        changed();
    });

    return {
        texts: () => Array.from(typed.values(), ({ value }) => value),
        send(sent) {
            const { id } = sent;
            const text = textOf(sent, 'sending');
            typed.set(id, text);
            return (answered) => {
                if (typed.get(id) !== text) return;
                const field = fieldOf(id, text);
                // No message shows while the tool is away; `krt:reachable` tells the text then.
                const isToldLater = !answered && krtMaintenance.isActive();
                if (!field && !isToldLater) drop(id, text);
                else if (field && answered) {
                    typed.delete(id);
                    write(field, field.defaultValue);
                } else text.state = 'typed';
                changed();
            };
        },
        refuse: (field) => void typed.set(field.id, textOf(field, 'refused')),
        clear: () => typed.clear(),
    };
}

/**
 * Reads the text of a field.
 *
 * @param {HTMLInputElement} field the field
 * @param {TypedText['state']} state what became of the text
 * @returns {TypedText} the text
 */
function textOf({ value, dataset: { blueprint } }, state) {
    return { value, blueprint, state };
}

/**
 * Finds the field a text belongs to.
 *
 * @param {string} id the field's id
 * @param {TypedText} text the text
 * @returns {HTMLInputElement | null} the field, null while it is not on the page or stands for
 *     another blueprint
 */
function fieldOf(id, { blueprint }) {
    const field = document.getElementById(id);
    return field instanceof HTMLInputElement && field.dataset.blueprint === blueprint
        ? field
        : null;
}

/**
 * Writes a text into a field that shows another one, since writing moves the caret.
 *
 * @param {HTMLInputElement} field the field
 * @param {string} text the text
 */
function write(field, text) {
    if (field.value !== text) field.value = text;
}

/**
 * Finds the quality field an event came from.
 *
 * @param {Event} event the event
 * @returns {HTMLInputElement | null} the field, null for another control
 */
function qualityOf({ target }) {
    return target instanceof HTMLInputElement && target.dataset.trigger === 'loadout-quality'
        ? target
        : null;
}
