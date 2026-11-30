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

import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';
import { krtPageSections } from '/js/kernel/krt-page-sections.js';
import { initLoanerTexts } from '/js/catalogue/loaner-texts.js';
import { initLoanerRevisionApply } from '/js/catalogue/loaner-revision-apply.js';
import { initLoanerRevisionRollback } from '/js/catalogue/loaner-revision-rollback.js';
import { initLoanerPairs } from '/js/catalogue/loaner-pairs.js';
import { holdsEditedPicker, initLoanerTypePickers } from '/js/catalogue/loaner-type-picker.js';
import { formatLoanerMessage } from '/js/catalogue/loaner-matrix-format.js';

/** The page's path; `/read` below it reads the article at once. */
const PAGE_URL = '/admin/loaner-matrix';

/** A read may keep and apply a revision, which every tab shows. */
const REFRESH = ['loaner-revisions', 'loaner-texts', 'loaner-pairs'];

/**
 * Shows the toast naming what a "read now" came to (REQ-HANGAR-025).
 *
 * @param {ApiDto<'LoanerMatrixReadResultDto'> | null | undefined} result the read's outcome
 */
function announceOutcome(result) {
    const outcome = result ? result.outcome : 'FAILED';
    switch (outcome) {
        case 'NEW_REVISION':
            showFrontendSuccessToast(
                formatLoanerMessage(LOANER_MATRIX_MSG.readNew, result ? result.rows : 0),
            );
            return;
        case 'UNCHANGED':
            showFrontendSuccessToast(LOANER_MATRIX_MSG.readUnchanged);
            return;
        case 'RESHAPED':
            showFrontendErrorToast(LOANER_MATRIX_MSG.readReshaped);
            return;
        default:
            showFrontendErrorToast(LOANER_MATRIX_MSG.readFailed);
    }
}

/**
 * Wires the page „Loaner-Matrix" (REQ-HANGAR-026, REQ-HANGAR-029, REQ-HANGAR-040): "read now" with
 * its outcome toast, the texts with their type pickers, the release of a revision past the
 * half-rows threshold (REQ-HANGAR-031), the rollback to an earlier kept revision (REQ-HANGAR-039),
 * the pair overrides (REQ-HANGAR-038), and the `catalogue-admin` room every read, mapping,
 * override and apply announces in, on which the tab shown refreshes in place; a peer's change
 * waits behind the live-sync pill while a type picker holds chips the administrator has not saved.
 */
function initLoanerMatrix() {
    const sections = krtPageSections.create({
        dict() {
            return { 'loanerMatrix.refresh.error': LOANER_MATRIX_MSG.refreshError };
        },
        keys: { refreshErrorKey: 'loanerMatrix.refresh.error' },
        topicClass: 'CATALOGUE_ADMIN',
        sections: {
            'loaner-revisions': { container: '#loaner-revisions', fragmentValue: 'revisions' },
            'loaner-texts': { container: '#loaner-texts', fragmentValue: 'texts' },
            'loaner-pairs': { container: '#loaner-pairs', fragmentValue: 'pairs' },
        },
        pageUrl() {
            return window.location.pathname;
        },
        topic: 'catalogue-admin',
        receiver: {
            coalesceMs: 1000,
            /**
             * @param {string} _sectionKey the section a peer changed
             * @param {Element | '' | null} container the section's container on this page
             * @returns {boolean} whether the section waits
             */
            busyTest: (_sectionKey, container) =>
                container ? holdsEditedPicker(container) : false,
        },
    });

    initLoanerTypePickers();
    initLoanerTexts(sections);
    initLoanerRevisionApply(sections);
    initLoanerRevisionRollback(sections);
    initLoanerPairs(sections);

    const button = /** @type {HTMLButtonElement | null} */ (
        document.getElementById('loaner-read-now')
    );
    if (!button) {
        return;
    }
    button.addEventListener('click', () => {
        sections.write({
            method: 'POST',
            url: `${PAGE_URL}/read`,
            toast: false,
            submitter: button,
            errorMessage: LOANER_MATRIX_MSG.readError,
            refresh: REFRESH,
            onSuccess(body) {
                announceOutcome(/** @type {ApiDto<'LoanerMatrixReadResultDto'> | null} */ (body));
            },
            onConflict() {
                showFrontendErrorToast(LOANER_MATRIX_MSG.readBusy);
                return true;
            },
        });
    });
}

initLoanerMatrix();
