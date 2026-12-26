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
import java.util.Set;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code MeasuredDriveDto}: the quantum drive a time is computed
 * with (REQ-TRADE-019).
 *
 * @param gameItemId the drive's item, or {@code null} when the catalogue names none
 * @param source {@code CHOSEN}, {@code LOADOUT} or {@code FACTORY}
 * @param estimates why its values are an estimate
 */
@DtoMirror
public record MeasuredDriveDto(
    UUID gameItemId, @BackendEnumAsString String source, Set<String> estimates) {}
