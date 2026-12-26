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

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;

/**
 * Frontend mirror of the backend {@code MeasurementResponse}: the answer to a measurement
 * (REQ-MAP-001…006).
 *
 * @param sections the way between each two consecutive points
 * @param metres the whole distance in metres, or {@code null} as soon as one section has none
 * @param seconds the whole flight time in seconds, or {@code null} as soon as one section has none
 * @param distanceEstimated whether the distance of a section is an estimate
 * @param timeEstimated whether a time is an estimate
 * @param drive the drive the time is computed with, or {@code null}
 */
@DtoMirror
public record MeasurementResponse(
    List<MeasuredSectionDto> sections,
    Double metres,
    Double seconds,
    boolean distanceEstimated,
    boolean timeEstimated,
    MeasuredDriveDto drive) {}
