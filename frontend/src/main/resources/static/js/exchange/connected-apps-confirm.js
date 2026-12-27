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

import { hiddenLoanerTypes } from '/js/exchange/connected-apps-hidden-loaners.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtI18nText } from '/js/kernel/krt-i18n.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';

function initConnectedAppsConfirm() {
    const BASE = '/connected-apps/confirm';

    const box = document.getElementById('cac-box');
    if (!box) {
        return;
    }
    const handoffId = box.dataset.handoffId || '';
    const i18n = readMessages();
    stripHandoff();

    function readMessages() {
        const holder = document.getElementById('cac-i18n');
        const data = holder ? holder.dataset : /** @type {DOMStringMap} */ ({});
        /** @param {string} key */
        const text = function (key) {
            const attribute = `data-${key.replace(/[A-Z]/g, (c) => `-${c.toLowerCase()}`)}`;
            return krtI18nText(data[key], attribute);
        };
        return {
            error: text('error'),
            summary: text('summary'),
            summaryRemoves: text('summaryRemoves'),
            summaryMixed: text('summaryMixed'),
            done: text('done'),
            discarded: text('discarded'),
            refused: text('refused'),
            keyReused: text('keyReused'),
            resources: /** @type {Record<string, string>} */ ({
                blueprints: text('resourceBlueprints'),
                stock: text('resourceStock'),
                ships: text('resourceShips'),
                'org-stock': text('resourceOrgStock'),
                'refinery-orders': text('resourceRefineryOrders'),
                loaners: text('resourceLoaners'),
                loadouts: text('resourceLoadouts'),
                'loadout-notes': text('resourceLoadoutNotes'),
            }),
            hints: /** @type {Record<string, string>} */ ({
                blueprints: text('hintBlueprints'),
                stock: text('hintStock'),
                ships: text('hintShips'),
                'org-stock': text('hintOrgStock'),
                'refinery-orders': text('hintRefineryOrders'),
                loaners: text('hintLoaners'),
                loadouts: text('hintLoadouts'),
                'loadout-notes': text('hintLoadoutNotes'),
            }),
        };
    }

    /** Removes the single-use id from the address bar, so a reload or a shared link cannot reuse it. */
    function stripHandoff() {
        const url = new URL(window.location.href);
        if (url.searchParams.has('handoff') && window.history && window.history.replaceState) {
            url.searchParams.delete('handoff');
            window.history.replaceState(null, '', url.pathname + url.search);
        }
    }

    /**
     * Shows one of the page's states and hides the others.
     * @param {string} id
     */
    function show(id) {
        ['cac-loading', 'cac-preview', 'cac-missing', 'cac-failed', 'cac-outcome'].forEach(
            (other) => {
                const element = document.getElementById(other);
                if (element) {
                    element.hidden = other !== id;
                }
            },
        );
    }

    /**
     * Shows a closing message.
     * @param {string} message
     */
    function outcome(message) {
        const element = document.getElementById('cac-outcome');
        if (element) {
            element.textContent = message;
        }
        show('cac-outcome');
    }

    /**
     * Replaces the numbered placeholders of a message.
     * @param {string} template
     * @param {Array<string | number>} values
     */
    function format(template, values) {
        return template.replace(/\{(\d)\}/g, (match, index) => {
            const value = values[Number(index)];
            return value === undefined ? match : String(value);
        });
    }

    /**
     * Handles a refusal of the backend; truthy when it was handled.
     * @param {number} status
     * @param {any} body
     */
    function refusal(status, body) {
        if (status === 404) {
            show('cac-missing');
            return true;
        }
        if (status === 403) {
            outcome(i18n.refused);
            return true;
        }
        if (status === 422 && body?.code === 'IDEMPOTENCY_KEY_REUSED') {
            outcome(i18n.keyReused);
            return true;
        }
        return false;
    }

    /**
     * Shows the retryable failure state; truthy, so krtFetch adds no toast of its own.
     * @returns {boolean}
     */
    function failed() {
        show('cac-failed');
        return true;
    }

    /**
     * Lists the loaner types the previewed change set hides, one data chip per type with its
     * count after the line's label, and hides the line when it hides none.
     * @param {ApiDto<'ShipTypeNameDto'>[] | undefined} hiddenLoaners
     */
    function renderHiddenLoaners(hiddenLoaners) {
        const line = document.getElementById('cac-hidden');
        if (!line) {
            return;
        }
        const chips = hiddenLoanerTypes(hiddenLoaners).map((type) => {
            const chip = document.createElement('span');
            chip.className = 'chip chip--data';
            chip.dataset.testid = 'cac-hidden-type';
            const name = document.createElement('strong');
            name.textContent = type.name;
            chip.append(name, `: ${type.count}`);
            return chip;
        });
        line.querySelectorAll('.chip').forEach((chip) => chip.remove());
        line.append(...chips);
        line.hidden = chips.length === 0;
    }

    /**
     * Says what the previewed change set does; removals are named as such.
     * @param {Required<ApiDto<'ConnectedAppMassChangeResultDto'>>} result
     * @returns {string}
     */
    function summaryOf(result) {
        const removed = result.removed;
        let template = i18n.summary;
        if (removed > 0) {
            template = removed === result.applied ? i18n.summaryRemoves : i18n.summaryMixed;
        }
        return format(template, [
            result.clientName,
            i18n.resources[result.resource] || result.resource,
            result.applied,
            result.unchanged,
            result.notApplied,
            removed,
        ]);
    }

    /**
     * Says what of the change set can be taken back later, which differs by resource.
     * @param {string} resource
     */
    function renderHint(resource) {
        const hint = document.getElementById('cac-hint');
        if (hint) {
            hint.textContent = i18n.hints[resource] || '';
        }
    }

    /** Loads the preview; every failure leaves the loading state for a closing or retryable one. */
    function load() {
        show('cac-loading');
        krtFetch.write({
            method: 'POST',
            url: `${BASE}/load`,
            payload: { handoffId },
            toast: false,
            errorMessage: i18n.error,
            onError: (/** @type {number} */ status, /** @type {any} */ body) =>
                refusal(status, body) || failed(),
            onNetworkError: failed,
            onSuccess(result) {
                const summary = document.getElementById('cac-summary');
                if (summary) {
                    summary.textContent = summaryOf(result);
                }
                renderHint(result.resource);
                renderHiddenLoaners(result.hiddenLoaners);
                show('cac-preview');
            },
        });
    }

    /**
     * Handles a refused confirmation; truthy when it was handled. A batch that met a newer state is
     * previewed again, because the page's address no longer names it after a reload.
     * @param {number} status
     * @param {any} body
     */
    function refusedConfirmation(status, body) {
        if (body?.code === 'OPTIMISTIC_LOCK') {
            showFrontendErrorToast(body.detail || i18n.error);
            load();
            return true;
        }
        return refusal(status, body);
    }

    if (!handoffId) {
        show('cac-missing');
        return;
    }

    load();

    const retryBtn = document.getElementById('cac-retry');
    if (retryBtn) {
        retryBtn.addEventListener('click', load);
    }

    const confirmBtn = document.getElementById('cac-confirm');
    if (confirmBtn) {
        confirmBtn.addEventListener('click', () => {
            krtFetch.write({
                method: 'POST',
                url: `${BASE}/apply`,
                payload: { handoffId },
                toast: false,
                errorMessage: i18n.error,
                submitter: confirmBtn,
                onError: refusedConfirmation,
                onSuccess(result) {
                    outcome(format(i18n.done, [result.applied]));
                },
            });
        });
    }

    const discardBtn = document.getElementById('cac-discard');
    if (discardBtn) {
        discardBtn.addEventListener('click', () => {
            krtFetch.write({
                method: 'POST',
                url: `${BASE}/discard`,
                payload: { handoffId },
                toast: false,
                errorMessage: i18n.error,
                submitter: discardBtn,
                onSuccess() {
                    outcome(i18n.discarded);
                },
            });
        });
    }
}

initConnectedAppsConfirm();
