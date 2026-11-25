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

/** The page's path, from which the tab „Revisionen" is fetched. */
const PAGE_URL = '/admin/loaner-matrix';

/** The HTTP status the backend answers while a sync or import holds the lock. */
const CONFLICT = 409;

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
                LOANER_MATRIX_MSG.readNew.replace('{0}', String(result ? result.rows : 0)),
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
 * Wires the page „Loaner-Matrix" (REQ-HANGAR-026): "read now" with its outcome toast, and the
 * `catalogue-admin` room every read announces in, on which the tab „Revisionen" refreshes in place.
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
        },
        pageUrl() {
            return PAGE_URL;
        },
        topic: 'catalogue-admin',
        receiver: { coalesceMs: 1000 },
    });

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
            refresh: ['loaner-revisions'],
            onSuccess(body) {
                announceOutcome(/** @type {ApiDto<'LoanerMatrixReadResultDto'> | null} */ (body));
            },
            onError(status) {
                if (status === CONFLICT) {
                    showFrontendErrorToast(LOANER_MATRIX_MSG.readBusy);
                    return true;
                }
                return false;
            },
        });
    });
}

initLoanerMatrix();
