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

/** The owner's side of a share by code (REQ-LOADOUT-037): start it, copy its link and end it. */

import { krtEvents } from '/js/kernel/event-delegation.js';
import { runOnce } from '/js/kernel/run-once.js';
import {
    showFrontendErrorToast,
    showFrontendSuccessToast,
    showKrtConfirm,
} from '/js/kernel/toast.js';

/**
 * Wires the sharing controls.
 *
 * @param {{ sections: KrtPageSections, text: (name: string) => string, pageUrl: string,
 *     showStored: () => Promise<unknown> }} page the page and what renders the stored state anew
 */
export function initSharing({ sections, text, pageUrl, showStored }) {
    /**
     * Asks, writes and shows the outcome.
     *
     * @param {string} loadoutId the loadout
     * @param {'PUT' | 'DELETE'} method starts or ends the share
     * @param {{ question: string, confirm: string, success: string }} wording the texts' names
     */
    async function change(loadoutId, method, { question, confirm, success }) {
        const action = text(confirm);
        const title = method === 'DELETE' ? action : text('shareTitle');
        if (!(await showKrtConfirm(title, text(question), action))) return;
        const result = await sections.write({
            method,
            url: `${pageUrl}/${encodeURIComponent(loadoutId)}/share`,
            successMessage: text(success),
            onConflict: (/** @type {any} */ body) => {
                showFrontendErrorToast(body?.detail || text('conflict'));
                return true;
            },
        });
        if (result.ok) await showStored();
    }

    /**
     * Changes the share of the loadout a button belongs to, unless a press before still does.
     *
     * @param {HTMLElement} button the pressed button
     * @param {'PUT' | 'DELETE'} method starts or ends the share
     * @param {{ question: string, confirm: string, success: string }} wording the texts' names
     * @returns {Promise<void>} resolved once the page shows the outcome
     */
    function press({ dataset }, method, wording) {
        const loadoutId = dataset.loadoutId || '';
        return runOnce(`share ${loadoutId}`, () => change(loadoutId, method, wording));
    }

    krtEvents.on('click', 'loadout-share', (button) =>
        press(button, 'PUT', {
            question: 'shareQuestion',
            confirm: 'shareConfirm',
            success: 'shared',
        }),
    );
    krtEvents.on('click', 'loadout-share-end', (button) =>
        press(button, 'DELETE', {
            question: 'endQuestion',
            confirm: 'endConfirm',
            success: 'shareEnded',
        }),
    );
    krtEvents.on('click', 'loadout-share-copy', async (button) => {
        try {
            await navigator.clipboard.writeText(
                new URL(button.dataset.link || '', location.origin).href,
            );
            showFrontendSuccessToast(text('linkCopied'));
        } catch {
            showFrontendErrorToast(text('linkError'));
        }
    });
}
