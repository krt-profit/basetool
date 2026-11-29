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

/* global LOANER_MATRIX_MSG */

import { krtEvents } from '/js/kernel/event-delegation.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';

/** The danger confirmation of „Diese Revision anwenden"; it lives outside the swapped sections. */
const MODAL = 'loaner-apply-confirm-modal';

/** The page's path; `/revisions/{id}/apply` below it applies a revision. */
const PAGE_URL = '/admin/loaner-matrix';

/** Applying moves the revision in force and the texts' resting states, which both tabs show. */
const REFRESH = ['loaner-revisions', 'loaner-texts'];

/**
 * Fills the numbered placeholders of a message.
 *
 * @param {string} template the message with `{0}`, `{1}` …
 * @param {...(string | number)} values the values in placeholder order
 * @returns {string} the message
 */
function format(template, ...values) {
    return values.reduce(
        (/** @type {string} */ text, value, index) => text.replace(`{${index}}`, String(value)),
        template,
    );
}

/**
 * Wires „Diese Revision anwenden" of a revision waiting past the half-rows threshold
 * (REQ-HANGAR-031): the danger confirmation names the revision and the rows it drops, the write
 * re-renders both tabs in place and tells the other open pages, and a revision that no longer
 * waits refreshes the tab with a hint instead of the conflict dialog.
 *
 * @param {KrtPageSections} sections the page's section seam
 */
export function initLoanerRevisionApply(sections) {
    /** @type {{ id: string, stamp: string } | null} */
    let chosen = null;

    krtEvents.on('click', 'loaner-revision-apply-open', (button) => {
        chosen = {
            id: button.dataset.revisionId || '',
            stamp: button.dataset.revisionStamp || '',
        };
        const message = document.querySelector(`#${MODAL} [data-loaner-apply-message]`);
        if (message) {
            message.textContent = format(
                LOANER_MATRIX_MSG.applyConfirm,
                chosen.stamp,
                button.dataset.dropped || '0',
            );
        }
        krtModal.open(MODAL);
    });

    krtEvents.on('click', 'loaner-apply-close', () => {
        krtModal.close(MODAL);
    });

    krtEvents.on('click', 'loaner-revision-apply', (button) => {
        const revision = chosen;
        if (!revision) {
            return;
        }
        sections.write({
            method: 'POST',
            url: `${PAGE_URL}/revisions/${encodeURIComponent(revision.id)}/apply`,
            submitter: button,
            toast: false,
            errorMessage: LOANER_MATRIX_MSG.applyError,
            refresh: REFRESH,
            onSuccess() {
                chosen = null;
                krtModal.close(MODAL);
                showFrontendSuccessToast(format(LOANER_MATRIX_MSG.applied, revision.stamp));
            },
            onConflict() {
                chosen = null;
                krtModal.close(MODAL);
                showFrontendErrorToast(LOANER_MATRIX_MSG.applyStale);
                sections.refresh(REFRESH);
                return true;
            },
        });
    });
}
