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
 * The window that shows a loadout to someone who cannot edit it (REQ-LOADOUT-035). It shows the
 * loadout anew when the page hears of a change and closes with a notice once the server no longer
 * gives it out.
 */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { askLast } from '/js/kernel/last-wish.js';
import { isCovered } from '/js/kernel/own-dialog.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { choose } from '/js/loadout/loadout-choice.js';
import { initReading } from '/js/loadout/loadout-reading.js';
import { initValuesBar } from '/js/loadout/loadout-values-bar.js';

const DIALOG = 'loadout-window-modal';

/**
 * Names the element inside the window that takes the focus back after a rendering.
 *
 * @param {EventTarget | null} target the focused element
 * @returns {string} the id of the element, or of the slot whose row it is
 */
function focusKey(target) {
    if (!(target instanceof HTMLElement)) return '';
    return target.id || target.closest('details')?.id || '';
}

/**
 * Wires the page's loadout window.
 *
 * @returns {{ open(url: string): Promise<void>, refresh(): Promise<void>, close(): void } | null}
 *     the window, or null on a page without one
 */
export function initLoadoutWindow() {
    const found = document.getElementById('loadout-window');
    if (!found) return null;
    const container = found;
    const reading = initReading(container);
    initValuesBar();
    let address = '';
    let focused = '';

    container.addEventListener('focusin', (event) => {
        focused = focusKey(event.target);
    });

    /** Puts the focus back where it was when the rendering removed its element. */
    function restoreFocus() {
        if (!focused || container.contains(document.activeElement)) return;
        const element = document.getElementById(focused);
        const target =
            element instanceof HTMLDetailsElement ? element.querySelector('summary') : element;
        if (target instanceof HTMLElement) target.focus({ preventScroll: true });
    }

    /** @returns {string} the loadout chosen in the window, empty while it offers no choice */
    function chosen() {
        const choice = document.getElementById('loadout-window-choice');
        return choice instanceof HTMLSelectElement ? choice.value : '';
    }

    /** Closes the window. */
    function close() {
        krtModal.close(DIALOG);
        container.replaceChildren();
    }

    /**
     * Renders a loadout into the window.
     *
     * @param {string} loadoutId the loadout, empty for the one the server chooses
     * @returns {Promise<boolean>} whether the window shows it; one that is gone closes the window
     */
    async function show(loadoutId) {
        const shown = await krtFetch.swap({
            url: loadoutId ? `${address}?loadout=${encodeURIComponent(loadoutId)}` : address,
            container,
            fragmentValue: 'window',
            errorMessage: container.dataset.loadError,
        });
        if (!shown) return false;
        if (container.querySelector('[data-loadout-gone]')) {
            showFrontendErrorToast(container.dataset.gone || '');
            close();
            return false;
        }
        return true;
    }

    document.getElementById(DIALOG)?.addEventListener('close', () => {
        if (document.activeElement !== document.body) return;
        const opener = `button[data-url="${CSS.escape(address)}"]`;
        const line = document.querySelector(opener);
        if (line instanceof HTMLElement) line.focus({ preventScroll: true });
    });

    container.addEventListener('change', async ({ target }) => {
        if (!(target instanceof HTMLSelectElement)) return;
        await choose(target, () => show(chosen()));
        restoreFocus();
    });

    return {
        async open(url) {
            address = url;
            focused = '';
            reading.reset();
            const isLast = await askLast({ what: DIALOG, of: url }, () => show(''));
            if (isLast && !isCovered()) krtModal.open(DIALOG);
        },
        async refresh() {
            if (krtModal.isOpen(DIALOG) && (await show(chosen()))) restoreFocus();
        },
        close,
    };
}
