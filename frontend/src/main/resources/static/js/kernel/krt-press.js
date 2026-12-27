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
 * How long an ended press that produced no `click` keeps holding; a tap's `click` can follow its
 * `pointerup` as a separate input event.
 */
const PRESS_CLICK_GRACE_MS = 100;

/** The bit of the main button in the `buttons` of a pointer event. */
const MAIN_BUTTON = 1;

/**
 * The press of the primary pointer's main button, from its `pointerdown` until it settles. It is `heard`
 * from its `click`, or from the `change` of the native select it opened. Its end is `presumed` while only
 * a move without a button tells it.
 *
 * @typedef {{ target: Node, pointerId: number, ended: boolean, presumed: boolean, heard: boolean }} PointerPress
 */

/** @type {PointerPress | null} */
let pointerPress = null;
/** @type {number | null} */
let settleTimer = null;
/**
 * The text an input method composes, from its `compositionstart` until it settles.
 *
 * @type {{ target: Node } | null}
 */
let composition = null;
/** @type {Set<{ element: Element, release: () => void }>} */
const waiters = new Set();

/**
 * Tells whether something began inside the element and its target is still in the document.
 *
 * @param {{ target: Node } | null} begun the press or the composition, or null for none
 * @param {Element} element the element
 * @returns {boolean} true while it can hold the element
 */
function isWithin(begun, element) {
    return begun !== null && begun.target.isConnected && element.contains(begun.target);
}

/**
 * Tells whether a press or a composition that began inside the element has not settled yet. One whose
 * target left the document holds nothing.
 *
 * @param {Element} element the element
 * @returns {boolean} true while one of them holds the element
 */
export function isHeld(element) {
    return isWithin(pointerPress, element) || isWithin(composition, element);
}

/**
 * Tells whether the element still waits for what a press or a composition inside it leads to. Unlike
 * {@link isHeld} it lets the listeners of the `click` itself draw the element anew.
 *
 * @param {Element} element the element
 * @returns {boolean} true until the press was heard and the text confirmed
 */
export function awaitsInput(element) {
    return (
        isWithin(composition, element) || (isWithin(pointerPress, element) && !pointerPress?.heard)
    );
}

/** Forgets an ended press and releases every waiter nothing holds any longer. */
function settlePress() {
    settleTimer = null;
    if (pointerPress && pointerPress.ended) {
        pointerPress = null;
    }
    releaseWaiters();
}

/** Releases every waiter nothing holds any longer. */
function releaseWaiters() {
    for (const waiter of waiters) {
        if (!isHeld(waiter.element)) {
            waiters.delete(waiter);
            waiter.release();
        }
    }
}

/**
 * Marks the current press as ended and settles it after `delay`, replacing a settle already due.
 *
 * @param {number} delay milliseconds until the press settles
 * @param {boolean} [presumed] whether only a move without a button tells the end
 */
function endPress(delay, presumed = false) {
    if (!pointerPress) {
        return;
    }
    pointerPress.ended = true;
    pointerPress.presumed = presumed;
    stopSettling();
    settleTimer = window.setTimeout(settlePress, delay);
}

/** Drops a settle that is due. */
function stopSettling() {
    if (settleTimer !== null) {
        window.clearTimeout(settleTimer);
        settleTimer = null;
    }
}

window.addEventListener(
    'pointerdown',
    (event) => {
        if (event.isPrimary && event.button === 0 && event.target instanceof Node) {
            const { target, pointerId } = event;
            pointerPress = { target, pointerId, ended: false, presumed: false, heard: false };
        }
    },
    true,
);
window.addEventListener(
    'pointerup',
    (event) => {
        if (event.isPrimary) {
            endPress(PRESS_CLICK_GRACE_MS);
        }
    },
    true,
);
window.addEventListener(
    'pointercancel',
    (event) => {
        if (event.isPrimary) {
            endPress(0);
        }
    },
    true,
);
// WebKit tells neither a pointerup nor a pointercancel for a press that became a drag.
window.addEventListener('dragend', () => endPress(0), true);
/**
 * Ends the press once its mouse moves without a button, as after a release the page heard nothing of, and
 * goes on with it when the same mouse then moves with the main button down: Firefox can report no button
 * outside the window. The press that opened a native select is left to its dropdown.
 *
 * @param {PointerEvent} event the move
 */
function followMouse({ pointerType, pointerId, buttons }) {
    if (
        pointerType !== 'mouse' ||
        pointerPress?.pointerId !== pointerId ||
        pointerPress.target instanceof HTMLSelectElement
    ) {
        return;
    }
    if (buttons === 0 && !pointerPress.ended) {
        endPress(PRESS_CLICK_GRACE_MS, true);
    } else if (buttons & MAIN_BUTTON && pointerPress.presumed) {
        pointerPress.ended = false;
        pointerPress.presumed = false;
        stopSettling();
    }
}

window.addEventListener('pointermove', followMouse, true);
window.addEventListener(
    'click',
    () => {
        if (pointerPress && pointerPress.ended) {
            pointerPress.heard = true;
            endPress(0);
        }
    },
    true,
);
// A native dropdown can consume the pointerup of the press that opened it.
window.addEventListener(
    'change',
    (event) => {
        if (event.target instanceof HTMLSelectElement && event.target === pointerPress?.target) {
            pointerPress.heard = true;
            endPress(0);
        }
    },
    true,
);
/** Forgets the present composition once the handlers of its last event ran, unless a next one began. */
function endComposition() {
    const ended = composition;
    window.setTimeout(() => {
        if (composition === ended) composition = null;
        releaseWaiters();
    }, 0);
}

window.addEventListener('blur', () => endPress(0));
window.addEventListener(
    'compositionstart',
    ({ target }) => {
        composition = target instanceof Node ? { target } : null;
    },
    true,
);
window.addEventListener('compositionend', endComposition, true);
// A field that loses the focus composes nothing, also when no compositionend tells so.
window.addEventListener(
    'focusout',
    ({ target }) => {
        if (composition && composition.target === target) endComposition();
    },
    true,
);

/**
 * Resolves once neither a press of the primary pointer's main button nor the text an input method
 * composes, begun inside the element, is in progress; both settle in the macrotask after their last
 * event, so the handlers of the `click` or the `input` run first (REQ-FE-038).
 *
 * @param {Element} element the element about to be re-rendered
 * @returns {Promise<void>} resolved at once when nothing holds the element
 */
export function pressSettled(element) {
    if (!isHeld(element)) {
        return Promise.resolve();
    }
    return new Promise((release) => {
        waiters.add({ element, release });
    });
}
