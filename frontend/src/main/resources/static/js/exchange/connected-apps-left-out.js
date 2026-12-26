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
    const hidden = (result.leftOutTotal || 0) - items.length;
    if (hidden > 0) {
        lines.push(texts.more.replace('{0}', String(hidden)));
    }
    return lines;
}
