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
import {
    showFrontendErrorToast,
    showFrontendSuccessToast,
    showKrtConfirm,
} from '/js/kernel/toast.js';

/**
 * Wires the sharing controls.
 *
 * @param {{ sections: KrtPageSections, text: (name: string) => string, pageUrl: string,
 *     showOutcome: (loadoutId: string) => Promise<void> }} page the page and what shows a write
 */
export function initSharing({ sections, text, pageUrl, showOutcome }) {
    /**
     * Asks, writes and shows the outcome.
     *
     * @param {HTMLElement} button the pressed button
     * @param {'PUT' | 'DELETE'} method starts or ends the share
     * @param {{ question: string, confirm: string, success: string }} wording the texts' names
     */
    async function change(button, method, { question, confirm, success }) {
        const loadoutId = button.dataset.loadoutId || '';
        if (!(await showKrtConfirm(text('shareTitle'), text(question), text(confirm)))) return;
        const result = await sections.write({
            method,
            url: `${pageUrl}/${encodeURIComponent(loadoutId)}/share`,
            successMessage: text(success),
            onConflict: (/** @type {any} */ body) => {
                showFrontendErrorToast(body?.detail || text('conflict'));
                return true;
            },
        });
        if (result.ok) await showOutcome(loadoutId);
    }

    krtEvents.on('click', 'loadout-share', (button) =>
        change(button, 'PUT', {
            question: 'shareQuestion',
            confirm: 'shareConfirm',
            success: 'shared',
        }),
    );
    krtEvents.on('click', 'loadout-share-end', (button) =>
        change(button, 'DELETE', {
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
