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

/** The line that describes a terminal in a list. */

import { decimal } from '/js/traderoute/route-format.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { TerminalChoice } from '/js/traderoute/route-choices.js' */

/**
 * Describes a terminal in one line: where it is and how members rate it.
 *
 * @param {TerminalChoice} terminal the terminal
 * @returns {string} the line
 */
export function terminalLabel({ name, locationKind, starSystemName, danger, bugs }) {
    const mean = (/** @type {{ value?: number } | null | undefined} */ rating) =>
        rating?.value === undefined ? null : decimal(rating.value, 1);
    return [
        name,
        routeText(`kind.${locationKind}`),
        starSystemName,
        mean(danger) && routeText('option.danger', /** @type {string} */ (mean(danger))),
        mean(bugs) && routeText('option.bugs', /** @type {string} */ (mean(bugs))),
    ]
        .filter(Boolean)
        .join(' · ');
}
