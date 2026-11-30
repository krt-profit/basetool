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

package de.greluc.krt.profit.basetool.frontend.hangar.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import java.util.UUID;

/**
 * An entry of a CCU Game Fleetview upload the hangar import set aside as a possible loaner
 * (REQ-HANGAR-015).
 *
 * @param shipTypeId the possible loaner's ship type, which a choice names
 * @param name the ship type's name
 * @param grantedBy the names of the upload's ship types whose matrix row names it
 */
@DtoMirror
public record PossibleLoanerDto(UUID shipTypeId, String name, List<String> grantedBy) {}
