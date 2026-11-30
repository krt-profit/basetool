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

package de.greluc.krt.profit.basetool.backend.mission.api;

import de.greluc.krt.profit.basetool.backend.kernel.SquadronReferenceDto;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/**
 * Data transfer record carrying Mission List payload.
 *
 * <p>{@code signedUp} is an answer about the caller: {@code true} iff the calling member holds a
 * participant row on the mission. {@code operation} names the operation the mission belongs to by
 * its id and name only (REQ-MISSION-034).
 */
public record MissionListDto(
    UUID id,
    String name,
    String description,
    String calendarLink,
    String status,
    Instant meetingTime,
    Instant plannedStartTime,
    Instant actualStartTime,
    Instant plannedEndTime,
    Instant actualEndTime,
    Boolean isInternal,
    @Schema(ref = "#/components/schemas/OperationReferenceDto")
        MissionOperationReferenceDto operation,
    SquadronReferenceDto owningSquadron,
    String meetingPoint,
    long registeredCount,
    boolean signedUp,
    Long version) {}
