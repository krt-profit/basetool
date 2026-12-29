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

import { showKrtConfirm } from '/js/kernel/toast.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtI18nText } from '/js/kernel/krt-i18n.js';
import {
    inactiveLoadoutLines,
    leftOutLines,
    lostLoadoutLines,
} from '/js/exchange/connected-apps-left-out.js';
import { undoOutcomeUnknown } from '/js/exchange/connected-apps-undo-outcome.js';

function initConnectedApps() {
    const BASE = '/connected-apps';

    const host = document.getElementById('ca-host');
    if (!host) {
        return;
    }
    const i18n = readMessages();
    const undoI18n = readUndoMessages();
    const HOUR_MS = 3600000;
    /** @type {string | null} */
    let undoClientId = null;

    function readMessages() {
        const holder = document.getElementById('ca-i18n');
        const data = holder ? holder.dataset : /** @type {DOMStringMap} */ ({});
        /** @param {string} key */
        const text = function (key) {
            const attribute = `data-${key.replace(/[A-Z]/g, (c) => `-${c.toLowerCase()}`)}`;
            return krtI18nText(data[key], attribute);
        };
        return {
            disconnected: text('disconnected'),
            error: text('error'),
            confirmOk: text('confirmOk'),
            confirmCancel: text('confirmCancel'),
            confirmClientTitle: text('confirmClientTitle'),
            confirmClientBody: text('confirmClientBody'),
            confirmClientShares: text('confirmClientShares'),
            confirmInstallationTitle: text('confirmInstallationTitle'),
            confirmInstallationBody: text('confirmInstallationBody'),
        };
    }

    /**
     * Reads the undo dialog's localized texts from the `ca-undo-i18n` data attributes.
     *
     * @returns {{
     *     done: string,
     *     endedShares: string,
     *     skippedTitle: string,
     *     leftOutTitle: string,
     *     lostLoadoutsTitle: string,
     *     inactiveLoadoutsTitle: string,
     *     leftOut: { paint: string, more: string },
     *     unnamed: string,
     *     unknown: { title: string, body: string },
     *     reasons: Record<string, string>,
     *     resources: Record<string, string>,
     * }} the texts, the reason and resource labels keyed by their backend codes; a reason that
     *     reads differently for one resource is keyed by `RESOURCE:REASON`
     */
    function readUndoMessages() {
        const holder = document.getElementById('ca-undo-i18n');
        const data = holder ? holder.dataset : /** @type {DOMStringMap} */ ({});
        /** @param {string} key */
        const text = function (key) {
            const attribute = `data-${key.replace(/[A-Z]/g, (c) => `-${c.toLowerCase()}`)}`;
            return krtI18nText(data[key], attribute);
        };
        return {
            done: text('done'),
            endedShares: text('endedShares'),
            skippedTitle: text('skippedTitle'),
            leftOutTitle: text('leftOutTitle'),
            lostLoadoutsTitle: text('lostLoadoutsTitle'),
            inactiveLoadoutsTitle: text('inactiveLoadoutsTitle'),
            leftOut: { paint: text('leftOutPaint'), more: text('leftOutMore') },
            unnamed: text('unnamed'),
            unknown: { title: text('unknownTitle'), body: text('unknownBody') },
            reasons: {
                CHANGED_AFTERWARDS: text('reasonChangedAfterwards'),
                'LOADOUT:CHANGED_AFTERWARDS': text('reasonChangedAfterwardsLoadout'),
                GONE: text('reasonGone'),
                ACTIVE_LOADOUT_GONE: text('reasonActiveLoadoutGone'),
                HOLDS_OWN_LOADOUTS: text('reasonHoldsOwnLoadouts'),
                STOCK_BOOKED: text('reasonStockBooked'),
            },
            resources: {
                BLUEPRINT: text('resourceBlueprint'),
                STOCK: text('resourceStock'),
                SHIP: text('resourceShip'),
                ORG_STOCK: text('resourceOrgStock'),
                REFINERY_ORDER: text('resourceRefineryOrder'),
                LOANER: text('resourceLoaner'),
                LOADOUT: text('resourceLoadout'),
            },
        };
    }

    /**
     * Closes the undo dialog and shows how the undo ended in its place on the page, which gets the
     * focus because the list with the button that opened the dialog is rendered anew.
     * @param {'success' | 'warning'} kind
     * @param {(box: HTMLElement) => void} fill
     */
    function showUndoEnd(kind, fill) {
        krtModal.close('ca-undo-modal');
        const box = document.getElementById('ca-undo-result');
        if (!box) {
            return;
        }
        box.className = `alert alert-${kind} ca-undo-result`;
        box.replaceChildren();
        fill(box);
        box.hidden = false;
        box.focus();
    }

    /**
     * Adds a line of text to the undo's result.
     * @param {HTMLElement} box
     * @param {'p' | 'h3'} tag
     * @param {string} line
     */
    function appendText(box, tag, line) {
        const element = document.createElement(tag);
        element.textContent = line;
        box.appendChild(element);
    }

    /**
     * Adds a titled list to the undo's result, unless it is empty.
     * @param {HTMLElement} box
     * @param {string} titleText
     * @param {string[]} lines
     */
    function appendList(box, titleText, lines) {
        if (!lines.length) {
            return;
        }
        appendText(box, 'h3', titleText);
        const list = document.createElement('ul');
        list.className = 'ca-undo-list';
        lines.forEach((line) => {
            const item = document.createElement('li');
            item.textContent = line;
            list.appendChild(item);
        });
        box.appendChild(list);
    }

    /**
     * Lists what an undo restored, which loadouts are back but not active, what it left alone, what
     * the restored loadouts lost and which loadouts went with a loaner, as text only.
     * @param {HTMLElement} box
     * @param {{ restored: number, skipped: Array<{ resource: string, label: string | null, reason: string }> } & Pick<ApiDto<'ExchangeUndoResultDto'>, 'inactiveLoadouts' | 'inactiveLoadoutsTotal' | 'leftOut' | 'leftOutTotal' | 'lostLoadouts' | 'lostLoadoutsTotal' | 'endedShares'>} result
     */
    function appendUndoResult(box, result) {
        appendText(box, 'p', undoI18n.done.replace('{0}', String(result.restored)));
        if (result.endedShares) {
            appendText(box, 'p', undoI18n.endedShares.replace('{0}', String(result.endedShares)));
        }
        appendList(
            box,
            undoI18n.inactiveLoadoutsTitle,
            inactiveLoadoutLines(result, undoI18n.leftOut),
        );
        appendList(
            box,
            undoI18n.skippedTitle,
            (result.skipped || []).map((entry) => {
                const resource = undoI18n.resources[entry.resource] || entry.resource;
                const reason =
                    undoI18n.reasons[`${entry.resource}:${entry.reason}`] ||
                    undoI18n.reasons[entry.reason] ||
                    entry.reason;
                return `${resource}: ${entry.label || undoI18n.unnamed} \u2013 ${reason}`;
            }),
        );
        appendList(box, undoI18n.leftOutTitle, leftOutLines(result, undoI18n.leftOut));
        appendList(box, undoI18n.lostLoadoutsTitle, lostLoadoutLines(result, undoI18n.leftOut));
    }

    /**
     * Says that the outcome of an undo is open, when its answer leaves that open. It offers no reload:
     * while the server does not answer, a reload loses the page.
     *
     * @param {number} status the answer's HTTP status, or 0 when none arrived
     * @returns {boolean} whether the failure is reported
     */
    function reportUnknownOutcome(status) {
        if (!undoOutcomeUnknown(status)) {
            return false;
        }
        showUndoEnd('warning', (box) => {
            appendText(box, 'h3', undoI18n.unknown.title);
            appendText(box, 'p', undoI18n.unknown.body);
        });
        return true;
    }

    const undoForm = document.getElementById('ca-undo-form');
    if (undoForm instanceof HTMLFormElement) {
        undoForm.addEventListener('submit', (event) => {
            event.preventDefault();
            if (!undoClientId) {
                return;
            }
            const span = /** @type {HTMLSelectElement | null} */ (
                document.getElementById('ca-undo-span')
            );
            const hours = span ? Number(span.value) : 24;
            const since = new Date(Date.now() - hours * HOUR_MS).toISOString();
            const submitter = undoForm.querySelector('button[type="submit"]');
            krtFetch.write({
                method: 'POST',
                url: `${BASE}/${encodeURIComponent(undoClientId)}/undo`,
                payload: { since },
                toast: false,
                errorMessage: i18n.error,
                submitter,
                onSuccess(result) {
                    showUndoEnd('success', (box) => appendUndoResult(box, result));
                    return refreshApps();
                },
                onError(status) {
                    const handled = reportUnknownOutcome(status);
                    if (!handled && document.activeElement === document.body) span?.focus();
                    return handled;
                },
                onNetworkError: () => reportUnknownOutcome(0),
            });
        });
    }

    /**
     * Reports one new installation as seen after the member acknowledged it, then re-renders the list.
     * @param {string} id
     * @param {Element} submitter
     */
    function markSeen(id, submitter) {
        krtFetch.write({
            method: 'POST',
            url: `${BASE}/installations/${encodeURIComponent(id)}/seen`,
            toast: false,
            errorMessage: i18n.error,
            submitter,
            onSuccess() {
                return refreshApps();
            },
        });
    }

    /** Re-renders the list in place from the `apps` fragment. */
    function refreshApps() {
        return krtFetch.swap({
            url: BASE,
            container: '#ca-host',
            fragmentValue: 'apps',
            errorMessage: i18n.error,
        });
    }

    /**
     * Asks first, then sends one disconnect and re-renders the list.
     * @param {string} titleText
     * @param {string} bodyText
     * @param {string} url
     * @param {Element} submitter
     */
    function disconnect(titleText, bodyText, url, submitter) {
        const send = function () {
            krtFetch.write({
                method: 'DELETE',
                url,
                successMessage: i18n.disconnected,
                errorMessage: i18n.error,
                submitter,
                onSuccess() {
                    return refreshApps();
                },
            });
        };

        showKrtConfirm(titleText, bodyText, i18n.confirmOk, i18n.confirmCancel).then((ok) => {
            if (ok) {
                send();
            }
        });
    }

    host.addEventListener('click', (event) => {
        const target = event.target;
        if (!(target instanceof Element)) {
            return;
        }
        const undoBtn = target.closest('[data-ca-undo]');
        if (undoBtn) {
            const app = undoBtn.closest('[data-client-id]');
            undoClientId = app ? app.getAttribute('data-client-id') : null;
            if (undoClientId) {
                krtModal.open('ca-undo-modal');
            }
            return;
        }
        const clientBtn = target.closest('[data-ca-disconnect-client]');
        if (clientBtn) {
            const app = clientBtn.closest('[data-client-id]');
            const clientId = app ? app.getAttribute('data-client-id') : null;
            const shares = app ? Number(app.getAttribute('data-shares')) : 0;
            if (clientId) {
                disconnect(
                    i18n.confirmClientTitle,
                    shares > 0
                        ? `${i18n.confirmClientBody} ${i18n.confirmClientShares.replace('{0}', String(shares))}`
                        : i18n.confirmClientBody,
                    `${BASE}/${encodeURIComponent(clientId)}`,
                    clientBtn,
                );
            }
            return;
        }
        const seenBtn = target.closest('[data-ca-mark-seen]');
        if (seenBtn) {
            const row = seenBtn.closest('[data-installation-id]');
            const id = row ? row.getAttribute('data-installation-id') : null;
            if (id) {
                markSeen(id, seenBtn);
            }
            return;
        }
        const installationBtn = target.closest('[data-ca-disconnect-installation]');
        if (installationBtn) {
            const row = installationBtn.closest('[data-installation-id]');
            const id = row ? row.getAttribute('data-installation-id') : null;
            if (id) {
                disconnect(
                    i18n.confirmInstallationTitle,
                    i18n.confirmInstallationBody,
                    `${BASE}/installations/${encodeURIComponent(id)}`,
                    installationBtn,
                );
            }
        }
    });
}

initConnectedApps();
