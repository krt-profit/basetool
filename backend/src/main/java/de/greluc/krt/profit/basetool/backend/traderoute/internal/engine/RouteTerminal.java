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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine;

import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A commodity terminal, the place a stop can be at (REQ-TRADE-020), with what the place filters
 * read.
 *
 * @param id the terminal's id
 * @param starSystemId the live star system it lies in, or {@code null} when that is unknown
 * @param placeId the starmap object of its place, or {@code null} when none is linked; terminals
 *     with the same one lie at one place
 * @param locationKind the kind of its place
 * @param loadingModes the loading modes it offers
 * @param maxContainerScu the largest box it handles in SCU, or {@code null} when unknown
 * @param refuelling whether a ship can refuel there; unknown counts as no
 * @param armistice whether its place is an armistice zone, or {@code null} when that is unknown
 * @param monitored whether its place is monitored, or {@code null} when that is unknown
 */
public record RouteTerminal(
    @NotNull UUID id,
    @Nullable UUID starSystemId,
    @Nullable UUID placeId,
    @NotNull LocationKind locationKind,
    @NotNull @Unmodifiable Set<LoadingMode> loadingModes,
    @Nullable Integer maxContainerScu,
    boolean refuelling,
    @Nullable Boolean armistice,
    @Nullable Boolean monitored) {

  /** Copies the loading modes. */
  public RouteTerminal {
    loadingModes = Set.copyOf(loadingModes);
  }
}
