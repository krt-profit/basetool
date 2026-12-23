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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.List;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The game's values of automatic cargo loading, each {@code null} while no live record states it
 * (REQ-P4K-120).
 *
 * @param baseLoadingSeconds the seconds of every loading job
 * @param baseUnloadingSeconds the seconds of every unloading job
 * @param boxLoadingSeconds the seconds each box adds to loading, by size
 * @param boxUnloadingSeconds the seconds each box adds to unloading, by size
 * @param baseFee the aUEC of every job
 * @param boxFees the aUEC each box adds, by size
 */
public record CargoLoadingFacts(
    @Nullable Double baseLoadingSeconds,
    @Nullable Double baseUnloadingSeconds,
    @Nullable @Unmodifiable List<CargoBoxValue> boxLoadingSeconds,
    @Nullable @Unmodifiable List<CargoBoxValue> boxUnloadingSeconds,
    @Nullable Double baseFee,
    @Nullable @Unmodifiable List<CargoBoxValue> boxFees) {}
