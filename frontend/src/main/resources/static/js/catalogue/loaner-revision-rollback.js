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
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';

/** The danger confirmation of a rollback; it lives outside the swapped sections. */
const MODAL = 'loaner-rollback-confirm-modal';

/** The page's path; `/revisions/{id}/impact` and `/revisions/{id}/rollback` lie below it. */
const PAGE_URL = '/admin/loaner-matrix';

/** A rollback moves the revision in force, the texts' states and the pairs, which every tab shows. */
const REFRESH = ['loaner-revisions', 'loaner-texts', 'loaner-pairs'];

/**
 * Fills the numbered placeholders of a message.
 *
 * @param {string} template the message with `{0}`, `{1}` …
 * @param {...(string | number)} values the values in placeholder order
 * @returns {string} the message
 */
function format(template, ...values) {
    return values.reduce(
        (/** @type {string} */ text, value, index) =>
            text.replace(`{${index}}`, () => String(value)),
        template,
    );
}

/**
 * Wires „Diese Revision anwenden" of an earlier kept revision (REQ-HANGAR-039): the danger
 * confirmation names the revision and, once the dry run arrives, the members touched, the loaners
 * added and removed and the removed ones a mission unit carries; the confirm stays disabled until
 * then. The write re-renders every tab in place, tells the other open pages and names its effect
 * in a toast; a revision that can no longer be applied refreshes the tab with a hint.
 *
 * @param {KrtPageSections} sections the page's section seam
 */
export function initLoanerRevisionRollback(sections) {
    /** @type {{ id: string, stamp: string } | null} */
    let chosen = null;

    /**
     * Returns an element of the confirmation.
     *
     * @param {string} selector the element's selector inside the modal
     * @returns {HTMLElement | null} the element
     */
    function part(selector) {
        return /** @type {HTMLElement | null} */ (document.querySelector(`#${MODAL} ${selector}`));
    }

    /** Closes the confirmation and forgets the revision. */
    function close() {
        chosen = null;
        krtModal.close(MODAL);
    }

    krtEvents.on('click', 'loaner-revision-rollback-open', (button) => {
        const revision = {
            id: button.dataset.revisionId || '',
            stamp: button.dataset.revisionStamp || '',
        };
        chosen = revision;
        const message = part('[data-loaner-rollback-message]');
        if (message) {
            message.textContent = format(LOANER_MATRIX_MSG.rollbackConfirm, revision.stamp);
        }
        const impact = part('[data-loaner-rollback-impact]');
        if (impact) {
            impact.textContent = LOANER_MATRIX_MSG.rollbackLoading;
        }
        const confirm = /** @type {HTMLButtonElement | null} */ (
            part('[data-trigger="loaner-revision-rollback"]')
        );
        if (confirm) {
            confirm.disabled = true;
        }
        krtModal.open(MODAL);
        krtFetch
            .getJson(`${PAGE_URL}/revisions/${encodeURIComponent(revision.id)}/impact`)
            .then((body) => {
                if (chosen !== revision) {
                    return;
                }
                const dryRun = /** @type {ApiDto<'LoanerImpactDto'> | null} */ (body);
                if (impact) {
                    impact.textContent = format(
                        LOANER_MATRIX_MSG.rollbackImpact,
                        dryRun ? dryRun.members || 0 : 0,
                        dryRun ? dryRun.loanersAdded || 0 : 0,
                        dryRun ? dryRun.loanersRemoved || 0 : 0,
                        dryRun ? dryRun.removedAssigned || 0 : 0,
                    );
                }
                if (confirm) {
                    confirm.disabled = false;
                }
            })
            .catch(() => {
                if (chosen !== revision) {
                    return;
                }
                close();
                showFrontendErrorToast(LOANER_MATRIX_MSG.rollbackStale);
                sections.refresh(REFRESH);
            });
    });

    krtEvents.on('click', 'loaner-rollback-close', () => {
        close();
    });

    krtEvents.on('click', 'loaner-revision-rollback', (button) => {
        const revision = chosen;
        if (!revision) {
            return;
        }
        sections.write({
            method: 'POST',
            url: `${PAGE_URL}/revisions/${encodeURIComponent(revision.id)}/rollback`,
            submitter: button,
            toast: false,
            errorMessage: LOANER_MATRIX_MSG.rollbackError,
            refresh: REFRESH,
            onSuccess(body) {
                close();
                const result = /** @type {ApiDto<'LoanerRollbackResultDto'> | null} */ (body);
                const effect = result && result.effect ? result.effect : null;
                showFrontendSuccessToast(
                    format(
                        LOANER_MATRIX_MSG.rollbackDone,
                        revision.stamp,
                        effect ? effect.members || 0 : 0,
                        effect ? effect.loanersAdded || 0 : 0,
                        effect ? effect.loanersRemoved || 0 : 0,
                        effect ? effect.detachedUnits || 0 : 0,
                    ),
                );
            },
            onConflict() {
                close();
                showFrontendErrorToast(LOANER_MATRIX_MSG.rollbackStale);
                sections.refresh(REFRESH);
                return true;
            },
        });
    });
}
