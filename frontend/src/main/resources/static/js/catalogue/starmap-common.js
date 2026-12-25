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

import { krtHtml } from '/js/kernel/krt-html.js';
import { localisedName } from '/js/kernel/krt-localised-name.js';
import { byId as $, dictionaryLabels, jsonReader } from '/js/catalogue/catalogue-link-admin.js';

/** @typedef {ApiDto<'StarmapObjectAdminDto'>} StarmapObject */
/** @typedef {ApiDto<'StarmapObjectRefDto'>} StarmapObjectRef */
/** @typedef {ApiDto<'StarmapStorageProposalDto'>} StarmapProposal */
/** @typedef {ApiDto<'StarmapStorageDto'>} StarmapStorage */

/** The page and proxy base path of the admin starmap. */
export const PAGE_URL = '/admin/starmap';

/** Reads one label of the page's dictionary. */
export const t = dictionaryLabels(() => window.krtStarmapI18n, 'krtStarmapI18n');

/** Reads a JSON answer for one render target, or null after the load-error toast or a newer read. */
export const readJson = jsonReader(() => t('loadError'));

/**
 * The current read owning each list's loading state.
 *
 * @type {WeakMap<HTMLElement, object>}
 */
const pendingListReads = new WeakMap();

/**
 * Announces a list's current read until its result has rendered or failed.
 *
 * @param {string} target the result container's id
 * @param {() => Promise<void>} read reads and renders the result
 */
export function readList(target, read) {
    const body = $(target);
    const ticket = {};
    if (body) {
        pendingListReads.set(body, ticket);
        body.setAttribute('aria-busy', 'true');
    }
    read().finally(() => {
        if (body && pendingListReads.get(body) === ticket) {
            pendingListReads.delete(body);
            body.setAttribute('aria-busy', 'false');
        }
    });
}

/**
 * The name a list shows for an object: its P4K name in the page language, else its class name.
 *
 * @param {StarmapObject | StarmapObjectRef | StarmapProposal} o the object
 * @returns {string} the name
 */
export function objectName(o) {
    return localisedName(o.name, o.nameDe) || o.className || ('guid' in o ? o.guid : '') || '';
}

/**
 * Names an object for a question: its name and, where it differs, its class name, which tells two
 * objects of one name apart.
 *
 * @param {StarmapObject | StarmapObjectRef | StarmapProposal} o the object
 * @returns {string} the label
 */
export function questionLabel(o) {
    const name = objectName(o);
    return o.className && o.className !== name ? `${name} (${o.className})` : name;
}

/**
 * Joins the facts an object has into one line, with a separator between two of them only.
 *
 * @param {...(string | null | undefined)} facts the facts, absent ones empty
 * @returns {string} the line, empty without a fact
 */
export function joinFacts(...facts) {
    return facts.filter(Boolean).join(' · ');
}

/**
 * Renders an object's type and, when it has one, its star system, each with its label.
 *
 * @param {StarmapObject | StarmapProposal} o the object
 * @returns {KrtHtml} the first line of the object's P4K data
 */
export function typeAndSystem(o) {
    return krtHtml`<span>${joinFacts(
        o.type ? `${t('type')}: ${o.type}` : '',
        o.starSystem ? `${t('system')}: ${o.starSystem}` : '',
    )}</span>`;
}

/**
 * Renders the player storage the game registers for an object (REQ-P4K-083): a chip for the
 * registration and each noteworthy flag.
 *
 * @param {StarmapStorage | null | undefined} reg the registration
 * @returns {KrtHtml | string} the chips, empty without a registration
 */
export function storageChips(reg) {
    if (!reg) return '';
    return krtHtml`<span class="chip chip--info">${t('storageRegistered')}</span>${
        (reg.slots ?? 1) > 1
            ? krtHtml` <span class="chip chip--data">${t('storageSlots')}: ${reg.slots}</span>`
            : ''
    }${
        reg.visibleToPlayer === false
            ? krtHtml` <span class="chip chip--muted">${t('storageNotVisibleToPlayer')}</span>`
            : ''
    }${
        reg.impoundLocation
            ? krtHtml` <span class="chip chip--warning">${t('storageImpound')}</span>`
            : ''
    }${
        reg.lawful === false
            ? krtHtml` <span class="chip chip--warning">${t('storageUnlawful')}</span>`
            : ''
    }`;
}
