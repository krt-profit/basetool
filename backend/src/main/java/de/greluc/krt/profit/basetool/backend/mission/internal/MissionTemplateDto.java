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

package de.greluc.krt.profit.basetool.backend.mission.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeDto;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * A saved mission template and its editor revision.
 *
 * <p>A {@code null} value or an empty list is a part the template leaves to the planner.
 *
 * @param id the template id
 * @param owningOrgUnitId the owning unit
 * @param name the template name
 * @param version the revision of the complete template
 * @param description the optional Markdown description
 * @param meetingPoint the optional meeting point
 * @param isInternal the optional visibility
 * @param meetingTime the optional TeamSpeak meeting time of day
 * @param plannedStartTime the optional planned start time of day
 * @param plannedEndTime the optional planned end time of day
 * @param frequencies the ordered mission-wide radio channels
 * @param objectives the ordered goals
 * @param steps the ordered procedure
 * @param units the ordered unit plan
 * @param refusedShipTypes the ship types the units name that missions refuse (REQ-P4K-080), ordered
 *     by name, each with the catalogue state its chip shows (REQ-MISSION-035)
 */
public record MissionTemplateDto(
    UUID id,
    UUID owningOrgUnitId,
    String name,
    long version,
    @Nullable String description,
    @Nullable String meetingPoint,
    @Nullable Boolean isInternal,
    @Nullable LocalTime meetingTime,
    @Nullable LocalTime plannedStartTime,
    @Nullable LocalTime plannedEndTime,
    List<MissionTemplatePlan.Frequency> frequencies,
    List<MissionTemplatePlan.Objective> objectives,
    List<MissionTemplatePlan.Step> steps,
    List<MissionTemplatePlan.Unit> units,
    List<ShipTypeDto> refusedShipTypes) {}
