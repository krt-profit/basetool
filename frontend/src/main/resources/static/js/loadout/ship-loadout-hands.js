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
 * What the member has in hand while an answer replaces the markup of the editor (REQ-LOADOUT-032):
 * the focused control and the caret in it. Every other part that keeps something over a new
 * rendering puts it back here, before the focus returns.
 */

import { isCovered } from '/js/kernel/own-dialog.js';

/**
 * @typedef {object} Hold
 * @property {string} loadoutId the loadout on view
 * @property {HTMLElement} element the focused control
 * @property {[number, number, 'forward' | 'backward' | 'none']} [selection] the marked text
 */

/**
 * @typedef {object} Hands
 * @property {() => boolean} replacing whether markup is being replaced; a field that leaves the page
 *     then may report a change the member did not finish
 * @property {(restore: (container: Element) => void) => void} onReplaced takes what puts something
 *     back into a new rendering, in the order of the calls
 * @property {() => boolean} busy whether the member is in a field of the editor or in a dialog, which
 *     nothing that waited may take the focus from, or another loadout is being loaded
 */

/**
 * Follows every rendering of the editor or a part of it.
 *
 * @param {object} page the page
 * @param {HTMLElement} page.editor the container the editor renders into
 * @param {() => string} page.loadoutId the loadout on view
 * @param {() => void} page.focusShown takes the focus when its control is gone
 * @returns {Hands} what the other parts of the page use
 */
export function keepHands({ editor, loadoutId, focusShown }) {
    /** @type {((container: Element) => void)[]} */
    const restores = [];
    let replacing = false;
    /** @type {Hold | null} */
    let held = null;

    document.addEventListener('krt:swapping', ({ detail: { container } }) => {
        if (!container || !editor.contains(container)) return;
        replacing = true;
        held = holdIn(container, loadoutId());
    });
    document.addEventListener('krt:swapped', ({ detail: { container } }) => {
        if (!container || !replacing) return;
        replacing = false;
        restores.forEach((restore) => restore(container));
        openRuns(editor);
        if (held && !(held.loadoutId === loadoutId() && takeAgain(held))) focusShown();
        held = null;
    });
    editor.addEventListener('keydown', (event) => {
        // The focus may go on to another button with the answer, which a held key would press too.
        const isHeldPress = event.key === 'Enter' && event.repeat;
        if (isHeldPress && event.target instanceof HTMLButtonElement) event.preventDefault();
    });
    document.addEventListener('krt:focus-lost', ({ detail: { control } }) => {
        // While another loadout loads, the editor takes no focus; the one who loads it sets it then.
        if (!editor.inert && !takeAgain({ element: control })) focusShown();
    });

    return {
        replacing: () => replacing,
        onReplaced: (restore) => void restores.push(restore),
        busy: () =>
            isCovered() ||
            editor.inert ||
            (editor.contains(document.activeElement) &&
                !!document.activeElement?.matches('input, select, textarea')),
    };
}

/**
 * Remembers the focused control.
 *
 * @param {Element} container the markup about to be replaced
 * @param {string} loadoutId the loadout on view
 * @returns {Hold | null} the control, or null when the focus is elsewhere
 */
function holdIn(container, loadoutId) {
    const element = document.activeElement;
    if (!(element instanceof HTMLElement) || !container.contains(element)) return null;
    if (!isText(element)) return { loadoutId, element };
    const { selectionStart, selectionEnd, selectionDirection } = element;
    return {
        loadoutId,
        element,
        selection: [selectionStart ?? 0, selectionEnd ?? 0, selectionDirection ?? 'none'],
    };
}

/**
 * Focuses the control again. When it is gone, hidden or disabled, that is the control it names as the
 * next one, the same button of the next line of its list, or what opens the disclosure or menu it
 * stood in.
 *
 * @param {Pick<Hold, 'element' | 'selection'>} hold the control
 * @returns {boolean} whether one of them has the focus
 */
function takeAgain({ element, selection }) {
    const same = twinOf(element);
    if (same && focuses(same)) {
        if (selection && isText(same)) same.setSelectionRange(...selection);
        return true;
    }
    return [
        document.getElementById(element.dataset.next || ''),
        nextInList(element),
        openerOf(element),
    ].some((other) => other instanceof HTMLElement && focuses(other));
}

/**
 * Finds the button that does for the next line of a list what a gone one did for its line.
 *
 * @param {HTMLElement} element the gone button
 * @returns {Element | null | undefined} the button of the line that took the place, else of the last
 *     line; none outside of a list with an id
 */
function nextInList(element) {
    const list = element.closest('ul[id]');
    if (!list) return null;
    const kind = `[data-trigger="${CSS.escape(element.dataset.trigger ?? '')}"]`;
    const at = Array.from(list.querySelectorAll(kind)).indexOf(element);
    const present = document.getElementById(list.id)?.querySelectorAll(kind) ?? [];
    return present[at] ?? Array.from(present).at(-1);
}

/**
 * Finds what opens the disclosure or menu a control stands in.
 *
 * @param {HTMLElement} element the control
 * @returns {Element | null} the line of the disclosure or the button of the menu
 */
function openerOf(element) {
    const around = element.closest('details, .overflow-menu__panel');
    if (!around?.id) return null;
    const id = CSS.escape(around.id);
    return document.querySelector(`#${id} > summary, button[aria-controls="${id}"]`);
}

/**
 * Names the disclosure or slot a control stands in, the same in every rendering.
 *
 * @param {Element} control the control
 * @returns {string} its id or the slot's path, empty outside of both
 */
export function placeOf(control) {
    const place = control.closest('details, [data-slot]');
    return place?.id || place?.getAttribute('data-slot') || '';
}

/**
 * Finds what stands for a control now.
 *
 * @param {HTMLElement} element the control
 * @returns {HTMLElement | null} the control itself while it is on the page, else the one with the
 *     same id, unless it stands for another blueprint; without an id the link to the same address or
 *     the button that does the same for the same thing in the same place
 */
export function twinOf(element) {
    if (element.isConnected) return element;
    const { trigger, assignment, loadoutId, noteId, blueprint } = element.dataset;
    if (element.id) {
        const same = document.getElementById(element.id);
        return same?.dataset.blueprint === blueprint ? same : null;
    }
    const href = element.getAttribute('href');
    if (!href && !trigger) return null;
    const kind = href
        ? `#loadout-editor a[href="${CSS.escape(href)}"]`
        : `button[data-trigger="${CSS.escape(trigger ?? '')}"]`;
    const twin = Array.from(document.querySelectorAll(kind)).find(
        (one) =>
            one instanceof HTMLElement &&
            placeOf(one) === placeOf(element) &&
            one.dataset.assignment === assignment &&
            one.dataset.loadoutId === loadoutId &&
            one.dataset.noteId === noteId,
    );
    return twin instanceof HTMLElement ? twin : null;
}

/**
 * Focuses an element without scrolling to it.
 *
 * @param {HTMLElement} element the element
 * @returns {boolean} whether it took the focus
 */
function focuses(element) {
    element.focus({ preventScroll: true });
    return document.activeElement === element;
}

/**
 * Tells whether a control holds text with a caret.
 *
 * @param {Element} element the control
 * @returns {element is HTMLInputElement | HTMLTextAreaElement} true when it does
 */
function isText(element) {
    return element instanceof HTMLInputElement || element instanceof HTMLTextAreaElement;
}

/**
 * Opens the run an open slot is in, since an edit can move the slot into one.
 *
 * @param {Element} editor the editor
 */
function openRuns(editor) {
    editor.querySelectorAll('details details[open]').forEach((slot) => {
        const run = slot.parentElement?.closest('details');
        if (run) run.open = true;
    });
}
