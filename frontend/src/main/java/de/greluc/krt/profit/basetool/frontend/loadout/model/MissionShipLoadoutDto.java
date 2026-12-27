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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The ship of a mission's unit with the key values of its loadout (REQ-MISSION-039).
 *
 * @param unitId the unit
 * @param unitName the unit's name
 * @param shipTypeName the name of the ship's type
 * @param line what the ship's loadout is worth, or {@code null} while the ship shows none
 * @param own the reader's choice, or {@code null} unless the ship is the reader's and has a line
 */
@DtoMirror
public record MissionShipLoadoutDto(
    @NotNull UUID unitId,
    @NotNull String unitName,
    @NotNull String shipTypeName,
    @Nullable ShipKeyValuesDto line,
    @Nullable OwnShipChoiceDto own) {}
