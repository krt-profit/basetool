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

import { localisedName } from '/js/kernel/krt-localised-name.js';

/**
 * Lists the items the restored loadouts of an undo lost, one line each (REQ-LOADOUT-019).
 *
 * @param {Pick<ApiDto<'ExchangeUndoResultDto'>, 'leftOut' | 'leftOutTotal'>} result the undo's
 *     answer
 * @param {{ paint: string, more: string }} texts what a paint is called, and the closing line of a
 *     cut list with `{0}` for the number of items it does not show
 * @returns {string[]} the lines, empty when nothing was lost
 */
export function leftOutLines(result, texts) {
    const items = result.leftOut || [];
    const lines = items.map((item) => {
        const place = `${item.loadout}: ${item.slot || texts.paint}`;
        const part = localisedName(item.part, item.partDe);
        return part ? `${place} \u2013 ${part}` : place;
    });
    return cut(lines, result.leftOutTotal, texts.more);
}

/**
 * Lists the loadouts that went with a loaner an undo ended, one line each (REQ-LXCH-008).
 *
 * @param {Pick<ApiDto<'ExchangeUndoResultDto'>, 'lostLoadouts' | 'lostLoadoutsTotal'>} result the
 *     undo's answer
 * @param {{ more: string }} texts the closing line of a cut list with `{0}` for the number of
 *     loadouts it does not show
 * @returns {string[]} the lines, empty when none went
 */
export function lostLoadoutLines(result, texts) {
    const lines = (result.lostLoadouts || []).map((lost) => `${lost.shipType}: ${lost.loadout}`);
    return cut(lines, result.lostLoadoutsTotal, texts.more);
}

/**
 * Lists the restored loadouts of an undo that are not active again, one line each (REQ-LXCH-008).
 *
 * @param {Pick<ApiDto<'ExchangeUndoResultDto'>, 'inactiveLoadouts' | 'inactiveLoadoutsTotal'>} result
 *     the undo's answer
 * @param {{ more: string }} texts the closing line of a cut list with `{0}` for the number of
 *     loadouts it does not show
 * @returns {string[]} the lines, empty when there are none
 */
export function inactiveLoadoutLines(result, texts) {
    return cut(result.inactiveLoadouts || [], result.inactiveLoadoutsTotal, texts.more);
}

/**
 * Closes a list the answer cut with the number of entries it does not show.
 *
 * @param {string[]} lines the shown entries
 * @param {number | undefined} total how many there are
 * @param {string} more the closing line with `{0}` for the number
 * @returns {string[]} the lines
 */
function cut(lines, total, more) {
    const hidden = (total || 0) - lines.length;
    return hidden > 0 ? [...lines, more.replace('{0}', String(hidden))] : lines;
}
