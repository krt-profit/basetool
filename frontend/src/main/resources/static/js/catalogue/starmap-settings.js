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

/**
 * The settings an admin changes in a row of the starmap's object list: whether players see the object
 * (REQ-P4K-038) and how a planet or moon is drawn (REQ-P4K-118).
 */

import { krtHtml } from '/js/kernel/krt-html.js';
import { t } from '/js/catalogue/starmap-common.js';

/** @typedef {ApiDto<'StarmapObjectAdminDto'>} StarmapObject */

/**
 * One setting of an object.
 *
 * @typedef {object} ObjectSetting
 * @property {string} path the last part of the address its change is sent to
 * @property {'visibilityOverride' | 'surfaceType'} holds the object's property with its value
 * @property {string} field the name of the value in the request
 * @property {string} label the key of its name
 * @property {string} toast the key of the text a saved change shows
 * @property {string} options what the keys of its values start with
 * @property {string} unset the key of the empty value below `options`
 * @property {readonly string[]} values its values besides the empty one
 */

/**
 * The settings by the name their select carries.
 *
 * @type {Readonly<Record<string, ObjectSetting>>}
 */
const SETTINGS = {
    visibility: {
        path: 'visibility',
        holds: 'visibilityOverride',
        field: 'override',
        label: 'overrideLabel',
        toast: 'toastVisibility',
        options: 'override',
        unset: 'rule',
        values: ['VISIBLE', 'HIDDEN'],
    },
    surface: {
        path: 'surface-type',
        holds: 'surfaceType',
        field: 'surfaceType',
        label: 'surfaceLabel',
        toast: 'toastSurface',
        options: 'surface',
        unset: 'none',
        values: ['ROCK', 'ICE', 'DESERT', 'GAS', 'CITY', 'TEMPERATE', 'VOLCANIC'],
    },
};

/**
 * Renders the select of a setting. `selectCurrent` gives it its value once it is in the page.
 *
 * @param {'visibility' | 'surface'} name the setting
 * @param {StarmapObject} o the object
 * @returns {KrtHtml} the select
 */
export function settingSelect(name, o) {
    const { holds, label, options, unset, values } = SETTINGS[name];
    return krtHtml`<select data-setting="${name}" data-current="${o[holds] || ''}" aria-label="${t(
        label,
    )}"><option value="">${t(`${options}.${unset}`)}</option>${values.map(
        (value) => krtHtml`<option value="${value}">${t(`${options}.${value}`)}</option>`,
    )}</select>`;
}

/**
 * Selects the current value of every setting after a render.
 *
 * @param {ParentNode} root the rendered rows
 */
export function selectCurrent(root) {
    root.querySelectorAll('select[data-setting]').forEach((select) => {
        if (select instanceof HTMLSelectElement) select.value = select.dataset.current || '';
    });
}

/**
 * Reads what a changed select asks for.
 *
 * @param {HTMLSelectElement} select the select of a setting
 * @param {StarmapObject} o the object as shown
 * @returns {{ path: string, payload: Record<string, unknown>, toast: string } | null} the last part
 *     of the address, the request and the key of the success text, or null for a foreign select
 */
export function changeOf(select, o) {
    const setting = SETTINGS[select.dataset.setting || ''];
    if (!setting) return null;
    return {
        path: setting.path,
        payload: { [setting.field]: select.value || null, version: o.version },
        toast: setting.toast,
    };
}
