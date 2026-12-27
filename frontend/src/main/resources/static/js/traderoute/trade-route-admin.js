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

import { krtPageSections } from '/js/kernel/krt-page-sections.js';
import { UNSAVED_CLEARED_EVENT } from '/js/kernel/krt-unsaved-marks.js';
import { showKrtConfirm } from '/js/kernel/toast.js';
import { routeFetch } from '/js/traderoute/route-write.js';

/** The address of the switch. */
const SETTINGS = '/api/proxy/trade-routes/admin/settings';

/**
 * The version of the stored switch the edit in progress began on; null while none is.
 *
 * @type {string | null}
 */
let editBeganOn = null;

/**
 * Reads an attribute of the stored switch, which a live update replaces.
 *
 * @param {string} name the attribute
 * @returns {string | null} its value
 */
function storedAttribute(name) {
    const state = document.getElementById('trade-route-state');
    return state ? state.getAttribute(name) : null;
}

/** @returns {boolean} whether the route tool is on as far as the page knows */
function storedEnabled() {
    return storedAttribute('data-enabled') === 'true';
}

/**
 * Shows the stored switch: the version the next save echoes, the state chip and the checkbox.
 *
 * @param {HTMLInputElement} checkbox the switch
 * @param {ApiDto<'TradeRouteSettingsResponse'>} stored the stored switch
 */
function showStored(checkbox, stored) {
    const enabled = stored.enabled === true;
    const state = document.getElementById('trade-route-state');
    if (state) {
        state.setAttribute('data-version', String(stored.version));
        state.setAttribute('data-enabled', String(enabled));
    }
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

/**
 * Notes the version an edit begins on. Once the switch shows the stored state again the edit is
 * over, and a live update that waited for it goes through.
 *
 * @param {HTMLInputElement} checkbox the switch
 */
function followEdit(checkbox) {
    if (checkbox.checked !== storedEnabled()) {
        editBeganOn ??= storedAttribute('data-version');
        return;
    }
    editBeganOn = null;
    document.dispatchEvent(new CustomEvent(UNSAVED_CLEARED_EVENT, { detail: {} }));
}

/**
 * Shows another admin's flip. An edit in progress keeps the switch and the version it began on, so
 * its save answers 409.
 *
 * @param {HTMLInputElement} checkbox the switch
 */
function followStoredSwitch(checkbox) {
    krtPageSections.create({
        topicClass: 'TRADE_ROUTES_ADMIN',
        topic: 'traderoutes-admin',
        sections: {
            switch: { container: '#trade-route-switch', fragmentValue: 'state' },
        },
        pageUrl() {
            return window.location.pathname;
        },
        receiver: {
            coalesceMs: 1500,
            busyTest() {
                return checkbox.checked !== storedEnabled();
            },
            async refresh(keys, run) {
                const before = storedEnabled();
                await run(keys);
                if (checkbox.checked === before) checkbox.checked = storedEnabled();
                if (checkbox.checked === storedEnabled()) editBeganOn = null;
            },
        },
    });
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

    followStoredSwitch(checkbox);
    checkbox.addEventListener('change', () => followEdit(checkbox));

    form.addEventListener('submit', async (event) => {
        event.preventDefault();
        const enabled = checkbox.checked;
        const switchesOff = storedEnabled() && !enabled;
        if (switchesOff && !(await confirmSwitchOff())) {
            checkbox.checked = true;
            followEdit(checkbox);
            return;
        }
        await routeFetch.write({
            method: 'PUT',
            url: SETTINGS,
            payload: {
                enabled,
                version: Number(editBeganOn ?? storedAttribute('data-version')),
            },
            successMessage: tradeRouteAdminI18n.saved,
            errorMessage: tradeRouteAdminI18n.error,
            conflict: tradeRouteAdminConflict,
            submitter:
                /** @type {HTMLButtonElement | null} */ (
                    form.querySelector('button[type="submit"]')
                ) || undefined,
            onSuccess(body) {
                if (body) {
                    showStored(checkbox, body);
                    followEdit(checkbox);
                }
            },
            lostMessage: tradeRouteAdminI18n.lost,
            reread: async () => {
                const today = await routeFetch.getJson(SETTINGS);
                return today.enabled === enabled ? today : null;
            },
        });
    });
}

/** Re-renders the data jobs when a sync run ends. */
function initDataJobs() {
    krtPageSections.create({
        topicClass: 'ADMIN_DASHBOARD',
        topic: 'admin-dashboard',
        sections: {
            'sync-status': { container: '#trade-route-jobs', fragmentValue: 'jobs' },
        },
        pageUrl() {
            return window.location.pathname;
        },
        receiver: { coalesceMs: 1500 },
    });
}

initTradeRouteSettings();
initDataJobs();
