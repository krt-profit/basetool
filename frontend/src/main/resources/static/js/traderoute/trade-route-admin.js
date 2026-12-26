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

/* global tradeRouteAdminI18n, tradeRouteAdminConflict */

import { showKrtConfirm } from '/js/kernel/toast.js';
import { routeFetch } from '/js/traderoute/route-write.js';

/** The address of the switch. */
const SETTINGS = '/api/proxy/trade-routes/admin/settings';

/**
 * Shows the stored switch: the version the next save echoes, the state chip and the checkbox.
 *
 * @param {HTMLFormElement} form the settings form
 * @param {HTMLInputElement} checkbox the switch
 * @param {ApiDto<'TradeRouteSettingsResponse'>} stored the stored switch
 */
function showStored(form, checkbox, stored) {
    const enabled = stored.enabled === true;
    form.setAttribute('data-version', String(stored.version));
    form.setAttribute('data-enabled', String(enabled));
    checkbox.checked = enabled;
    const on = document.getElementById('trade-route-state-on');
    const off = document.getElementById('trade-route-state-off');
    if (on) on.hidden = !enabled;
    if (off) off.hidden = enabled;
}

/**
 * Asks before the route tool is switched off.
 *
 * @returns {Promise<boolean>} whether the admin confirmed
 */
function confirmSwitchOff() {
    return showKrtConfirm(
        String(tradeRouteAdminI18n.switchOffTitle),
        String(tradeRouteAdminI18n.switchOffText),
        String(tradeRouteAdminI18n.switchOffAction),
    );
}

/** Wires the settings form of the route tool. */
function initTradeRouteSettings() {
    const form = /** @type {HTMLFormElement | null} */ (
        document.getElementById('trade-route-settings-form')
    );
    const checkbox = /** @type {HTMLInputElement | null} */ (
        document.getElementById('trade-route-enabled')
    );
    if (!form || !checkbox) return;

    form.addEventListener('submit', async (event) => {
        event.preventDefault();
        const enabled = checkbox.checked;
        const switchesOff = form.getAttribute('data-enabled') === 'true' && !enabled;
        if (switchesOff && !(await confirmSwitchOff())) {
            checkbox.checked = true;
            return;
        }
        await routeFetch.write({
            method: 'PUT',
            url: SETTINGS,
            payload: { enabled, version: Number(form.getAttribute('data-version')) },
            successMessage: tradeRouteAdminI18n.saved,
            errorMessage: tradeRouteAdminI18n.error,
            conflict: tradeRouteAdminConflict,
            submitter:
                /** @type {HTMLButtonElement | null} */ (
                    form.querySelector('button[type="submit"]')
                ) || undefined,
            onSuccess(body) {
                if (body) showStored(form, checkbox, body);
            },
            lostMessage: tradeRouteAdminI18n.lost,
            reread: async () => {
                const today = await routeFetch.getJson(SETTINGS);
                return today.enabled === enabled ? today : null;
            },
        });
    });
}

initTradeRouteSettings();
