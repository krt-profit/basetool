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

/**
 * What a line about the loadout of a ship names (REQ-LOADOUT-035).
 *
 * @param shipId the ship
 * @param standard whether no loadout of the ship counts, so the values are those of the default one
 * @param stale whether something the owner set no longer holds
 * @param values the values
 */
@DtoMirror
public record ShipKeyValuesDto(
    @NotNull UUID shipId, boolean standard, boolean stale, @NotNull KeyValuesDto values) {}
