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

import { draftUnits } from '/js/mission/mission-refused-ship-types.js';

/** @import { DraftUnit } from '/js/mission/mission-refused-ship-types.js' */
/** @typedef {ApiDto<'CreateMissionTemplateRequest'>} TemplateDraft */

/**
 * A template draft taken from a mission, whose times are still instants and whose units keep the
 * mission's ship types.
 *
 * @typedef {{
 *     template: TemplateDraft,
 *     refusedShipTypes?: ApiDto<'ShipTypeDto'>[],
 *     meetingTime?: string | null,
 *     plannedStartTime?: string | null,
 *     plannedEndTime?: string | null,
 * }} SourceMissionDraft
 */

/**
 * The editor's starting content for a new template, whose units may carry the hint naming a ship
 * type they left out.
 *
 * @typedef {Omit<TemplateDraft, 'units'> & { units?: DraftUnit[] }} SourceTemplate
 */

/**
 * Turns a mission instant into the time of day the viewer sees it at.
 *
 * @param {string | null | undefined} instant the ISO instant
 * @returns {string | undefined} the local `HH:mm`, or undefined when absent or invalid
 */
function localTimeOfDay(instant) {
    const date = instant ? new Date(instant) : null;
    if (!date || Number.isNaN(date.getTime())) return undefined;
    const pad = (/** @type {number} */ value) => String(value).padStart(2, '0');
    return `${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

/**
 * Turns the draft taken from a mission into the editor's starting content (REQ-MISSION-036): the
 * times become times of day in the viewer's zone, and a unit of a ship type missions refuse enters
 * without the type, keeping its name, note, flag and frequency, with the hint naming the type.
 *
 * @param {SourceMissionDraft} draft the draft the page embeds
 * @param {string} hint the localized hint, `{0}` standing for the type's name
 * @returns {SourceTemplate} the content the editor opens with
 */
export function templateFromSourceMission(draft, hint) {
    return {
        ...draft.template,
        units: draftUnits(
            { units: draft.template.units, refusedShipTypes: draft.refusedShipTypes },
            hint,
        ),
        meetingTime: localTimeOfDay(draft.meetingTime),
        plannedStartTime: localTimeOfDay(draft.plannedStartTime),
        plannedEndTime: localTimeOfDay(draft.plannedEndTime),
    };
}
