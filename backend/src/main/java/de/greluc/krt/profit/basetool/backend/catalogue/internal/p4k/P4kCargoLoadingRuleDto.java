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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoBoxValue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One of the game's global cargo records (REQ-P4K-120): the cargo loading record states the times,
 * the shop commodity record the fee; each leaves the values of the other absent. Every list per box
 * size is ordered by the size.
 *
 * @param guid the Record GUID
 * @param className the Record name, e.g. {@code GlobalCargoLoadingData}
 * @param recordPath the record path without {@code .xml}
 * @param identityOrigin the strictest origin of the GUID, the record name and the record path
 * @param baseLoadingSeconds the seconds every automatic loading job takes
 * @param baseUnloadingSeconds the seconds every automatic unloading job takes
 * @param deckSecondsPerScu the seconds per SCU at a cargo deck
 * @param boxLoadingSeconds the seconds each box adds to a loading job
 * @param boxUnloadingSeconds the seconds each box adds to an unloading job
 * @param baseFee the aUEC every automatic job costs
 * @param boxFees the aUEC each box adds to the fee
 */
public record P4kCargoLoadingRuleDto(
    @Nullable String guid,
    @Nullable String className,
    @Nullable String recordPath,
    @NotNull P4kValueOrigin identityOrigin,
    @NotNull P4kSourced<Double> baseLoadingSeconds,
    @NotNull P4kSourced<Double> baseUnloadingSeconds,
    @NotNull P4kSourced<Double> deckSecondsPerScu,
    @NotNull P4kSourced<List<CargoBoxValue>> boxLoadingSeconds,
    @NotNull P4kSourced<List<CargoBoxValue>> boxUnloadingSeconds,
    @NotNull P4kSourced<Double> baseFee,
    @NotNull P4kSourced<List<CargoBoxValue>> boxFees)
    implements P4kRecord {

  /**
   * Returns no name: the game names no global record.
   *
   * @return {@code null}
   */
  @Override
  @Nullable
  public P4kLocalisedText name() {
    return null;
  }
}
