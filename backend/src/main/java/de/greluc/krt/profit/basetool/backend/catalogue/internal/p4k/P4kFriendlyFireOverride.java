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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A friendly-fire override of a catalogue faction: whether the faction tolerates fire from a player
 * it has a given reaction to (REQ-P4K-090).
 *
 * @param reaction the reaction the override applies to, as the catalogue writes it
 * @param allowFriendlyFire whether the faction tolerates the fire
 * @param origin the strictest origin of the override's values (REQ-P4K-114)
 */
public record P4kFriendlyFireOverride(
    @Nullable String reaction,
    @Nullable Boolean allowFriendlyFire,
    @NotNull P4kValueOrigin origin) {}
