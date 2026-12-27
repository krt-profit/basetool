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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading;

import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopEstimate;
import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Loading or unloading one ship at one stop.
 *
 * @param mode the way it is done
 * @param boxes the boxes moved
 * @param seconds how long it takes
 * @param fee the aUEC the terminal asks, or {@code null} when the mode has no fee; it is no part of
 *     the profit
 * @param estimates why the time is an estimate, in the order of the enum; empty when it is none
 */
public record LoadingJob(
    @NotNull LoadingMode mode,
    @NotNull BoxMix boxes,
    double seconds,
    @Nullable Double fee,
    @NotNull @Unmodifiable Set<StopEstimate> estimates) {

  /** Copies the reasons. */
  public LoadingJob {
    estimates = Collections.unmodifiableSet(new TreeSet<>(estimates));
  }
}
