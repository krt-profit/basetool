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

package de.greluc.krt.profit.basetool.frontend.starmap.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import java.util.Set;

/**
 * Frontend mirror of the backend {@code MeasuredSectionDto}: the way between two consecutive
 * measuring points (REQ-MAP-002, REQ-MAP-006).
 *
 * @param status {@code KNOWN}, {@code UNKNOWN} or {@code UNREACHABLE}
 * @param metres the flown distance in metres, or {@code null} without a known way
 * @param straightMetres the straight line in metres where it differs from the flown path
 * @param seconds the flight time in seconds, or {@code null} when none is known
 * @param untimed why the section never has a flight time: {@code HEIGHT}, {@code STAR} or {@code
 *     null}
 * @param estimates why the values are an estimate
 * @param path the points of the way in flying order
 * @param steps the way between each two points of the path
 * @param detour how the way differs from the one without a closed tunnel, or {@code null}
 * @param gap what is missing for the distance, or {@code null}
 * @param closures why the way cannot be flown
 */
@DtoMirror
public record MeasuredSectionDto(
    @BackendEnumAsString String status,
    Double metres,
    Double straightMetres,
    Double seconds,
    @BackendEnumAsString String untimed,
    Set<String> estimates,
    List<MeasuredPathPointDto> path,
    List<MeasuredStepDto> steps,
    MeasuredDetourDto detour,
    @BackendEnumAsString String gap,
    Set<String> closures) {}
