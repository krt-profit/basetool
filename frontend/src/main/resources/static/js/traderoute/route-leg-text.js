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

/** Words what a leg of a route takes and which way it goes (REQ-TRADE-030, REQ-TRADE-076). */

import { distance, duration } from '/js/traderoute/route-format.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @typedef {ApiDto<'TradeRouteLeg'>} Leg */

/**
 * Lists the systems a leg crosses.
 *
 * @param {Leg} leg the leg
 * @returns {{ from: string, to: string }[]} the crossed jump connections in their order
 */
export function crossings({ sections = [] }) {
    return sections.flatMap(({ tunnel }) =>
        tunnel ? [{ from: tunnel.fromSystemName ?? '?', to: tunnel.toSystemName ?? '?' }] : [],
    );
}

/**
 * Words how long a leg takes.
 *
 * @param {Leg} leg the leg
 * @returns {string} its duration, marked when it is an estimate, or why it is unknown
 */
export function legTime({ seconds, gap, estimates = [] }) {
    return `${estimates.length > 0 ? '≈ ' : ''}${gap ? routeText(`gap.${gap}`) : duration(seconds)}`;
}

/**
 * Words which way a detoured leg must not take and what that costs.
 *
 * @param {Leg} leg the leg
 * @returns {string | null} the words, or null without a detour
 */
export function detourText(leg) {
    const { detour } = leg;
    if (!detour) return null;
    const closed = (detour.closed ?? [])
        .map(
            ({ tunnel, reason }) =>
                `${tunnel?.fromSystemName} – ${tunnel?.toSystemName} (${routeText(`closed.${reason}`)})`,
        )
        .join(', ');
    const by = crossings(leg)
        .slice(0, -1)
        .map(({ to }) => to);
    const extra =
        typeof detour.extraSeconds === 'number'
            ? duration(detour.extraSeconds)
            : distance(detour.extraMetres);
    return [
        routeText('detour.not', closed),
        ...(by.length > 0 ? [routeText('detour.via', by.join(', '))] : []),
        routeText('detour.extra', extra),
    ].join(' ');
}
