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
 * Asks the admin what a starmap link does to the storage places it touches (REQ-P4K-036,
 * REQ-P4K-117): the place of the row can move along or stay, and the place of the linked object can
 * take the row.
 */

import { showKrtConfirm } from '/js/kernel/toast.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { byId as $ } from '/js/catalogue/catalogue-link-admin.js';
import { objectName, t } from '/js/catalogue/starmap-common.js';

/** @typedef {ApiDto<'StarmapObjectAdminDto'>} LinkTarget */
/** @typedef {ApiDto<'StarmapPlaceLinkDto'>} LinkedRow */
/** @typedef {'MOVE' | 'LEAVE'} StoragePlaceChange */

/**
 * What the admin confirmed about the storage places a link touches.
 *
 * @typedef {object} StoragePlaceEffect
 * @property {Record<string, unknown>} payload the confirmation, as the link request carries it
 * @property {{ saved: string, conflict: string }} labels the dictionary keys of the link's toasts
 */

/** The dialog that offers both ways for the storage place of a row. */
const CHOICE_DIALOG = 'starmap-relink-modal';

/** The UEX tables whose rows a storage place references. */
const PLACED_KINDS = ['CITY', 'SPACE_STATION'];

/** The toasts of a link that leaves the row's storage place on its object. */
const LEAVE_LABELS = { saved: 'toastLeft', conflict: 'linkConflict' };

/**
 * The button the admin pressed in the open choice dialog.
 *
 * @type {StoragePlaceChange | null}
 */
let pressed = null;

/**
 * Hands the open choice dialog's answer to its caller.
 *
 * @type {((change: StoragePlaceChange | null) => void) | null}
 */
let answer = null;

/**
 * Names an object for a question: its name and, where it differs, its class name, which tells two
 * objects of one name apart.
 *
 * @param {LinkTarget | ApiDto<'StarmapObjectRefDto'>} o the object
 * @returns {string} the label
 */
function questionLabel(o) {
    const name = objectName(o);
    return o.className && o.className !== name ? `${name} (${o.className})` : name;
}

/**
 * Fills the numbered placeholders of a dictionary text.
 *
 * @param {string} key the dictionary key
 * @param {string[]} names the values by placeholder number
 * @returns {string} the text
 */
function filled(key, names) {
    return t(key).replace(/\{(\d)\}/g, (_, index) => names[Number(index)] ?? '');
}

/**
 * The names the questions about a row's own storage place show.
 *
 * @param {LinkedRow} row the row
 * @param {LinkTarget} to the picked object
 * @returns {string[]} the place, its object, the row and the picked object
 */
function ownPlaceNames(row, to) {
    const from = row.storagePlaceObject;
    return [
        row.storagePlaceName || '',
        from ? questionLabel(from) : '',
        row.name || '',
        questionLabel(to),
    ];
}

/**
 * Opens the dialog that offers both ways for the row's storage place.
 *
 * @param {LinkedRow} row the row
 * @param {LinkTarget} to the picked object
 * @returns {Promise<StoragePlaceChange | null>} the admin's choice, or null when dismissed
 */
function askMoveOrLeave(row, to) {
    const text = $('starmap-relink-text');
    if (text) text.textContent = filled('relinkText', ownPlaceNames(row, to));
    return new Promise((resolve) => {
        pressed = null;
        answer = resolve;
        krtModal.open(CHOICE_DIALOG);
    });
}

/**
 * Builds the confirmation of what the row's own storage place does.
 *
 * @param {LinkedRow} row the row
 * @param {StoragePlaceChange} change what the place does
 * @returns {Record<string, unknown>} the request fields
 */
function ownPlacePayload(row, change) {
    return {
        expectedStoragePlaceId: row.storagePlaceId,
        expectedStoragePlaceGuid: row.storagePlaceObject?.guid,
        storagePlaceChange: change,
    };
}

/**
 * Asks before a link after which the picked object's storage place can take the row.
 *
 * @param {LinkedRow} row the row
 * @param {LinkTarget} to the picked object, which carries a storage place
 * @param {boolean} leaves whether the row leaves a storage place of its own
 * @returns {Promise<StoragePlaceEffect | null>} the confirmed effect, or null when declined
 */
function askJoin(row, to, leaves) {
    const names = [to.storagePlaceName || '', questionLabel(to), row.name || ''];
    const text = filled('joinText', names);
    return showKrtConfirm(
        t('joinTitle'),
        leaves ? `${filled('leaveText', ownPlaceNames(row, to))} ${text}` : text,
        t('joinConfirm'),
    ).then((confirmed) => {
        if (!confirmed) return null;
        return {
            payload: { ...(leaves ? ownPlacePayload(row, 'LEAVE') : {}), joinsStoragePlace: true },
            labels: leaves ? LEAVE_LABELS : { saved: 'toastLinked', conflict: 'linkConflict' },
        };
    });
}

/**
 * Whether linking a row to an object touches a storage place, so the admin is asked first.
 *
 * @param {LinkedRow} row the row
 * @param {LinkTarget} to the picked object
 * @returns {boolean} true when a storage place moves, loses the row or can take it
 */
export function touchesStoragePlace(row, to) {
    if (row.storagePlaceId) return row.storagePlaceId !== to.id;
    return !!to.storagePlaceId && PLACED_KINDS.includes(row.kind || '');
}

/**
 * Asks what a link that touches a storage place does to it.
 *
 * @param {LinkedRow} row the row
 * @param {LinkTarget} to the picked object
 * @returns {Promise<StoragePlaceEffect | null>} the confirmed effect, or null when the admin
 *     declined
 */
export function askStoragePlaceEffect(row, to) {
    if (to.storagePlaceId) return askJoin(row, to, !!row.storagePlaceId);
    return askMoveOrLeave(row, to).then((change) => {
        if (!change) return null;
        return {
            payload: ownPlacePayload(row, change),
            labels:
                change === 'MOVE'
                    ? { saved: 'toastRelinked', conflict: 'relinkConflict' }
                    : LEAVE_LABELS,
        };
    });
}

/** Wires the choice dialog: a button answers it, and closing it otherwise declines. */
export function bindLinkChoice() {
    const dialog = $(CHOICE_DIALOG);
    if (!dialog) return;
    dialog.addEventListener('click', (e) => {
        const target = e.target instanceof Element ? e.target : null;
        const button = target ? target.closest('[data-relink-choice]') : null;
        if (!(button instanceof HTMLElement)) return;
        pressed = button.dataset.relinkChoice === 'MOVE' ? 'MOVE' : 'LEAVE';
        krtModal.close(CHOICE_DIALOG);
    });
    dialog.addEventListener('close', () => {
        answer?.(pressed);
        answer = null;
    });
}
