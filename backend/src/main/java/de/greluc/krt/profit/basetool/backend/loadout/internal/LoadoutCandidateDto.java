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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitVerdict;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPartDto;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A part a member can choose for a slot (REQ-LOADOUT-028, REQ-LCALC-008).
 *
 * @param part the part
 * @param factoryPart whether the slot holds it from the factory
 * @param verdict whether it fits, or its fit cannot be verified
 * @param blueprintOwned whether the reader owns its blueprint, or {@code null} when the catalogue
 *     knows none
 * @param values the values of the part alone, at its factory quality
 */
public record LoadoutCandidateDto(
    @NotNull LoadoutPartDto part,
    boolean factoryPart,
    @NotNull LoadoutFitVerdict verdict,
    @Nullable Boolean blueprintOwned,
    @NotNull LoadoutValuesDto values) {}
