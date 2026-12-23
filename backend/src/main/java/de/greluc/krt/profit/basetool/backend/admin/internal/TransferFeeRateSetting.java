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

package de.greluc.krt.profit.basetool.backend.admin.internal;

import de.greluc.krt.profit.basetool.backend.admin.api.TransferFeePolicy.RateSnapshot;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.technical.DecimalLimits;
import org.jetbrains.annotations.NotNull;

/** The stored transfer-fee rate: its key, how it is read and what may be written (REQ-BANK-033). */
final class TransferFeeRateSetting {

  /** Key of the rate in the settings store. */
  static final String KEY = "operation.transfer_fee_rate";

  /** Most decimals a written rate may have; the settings page stores a percentage with four. */
  static final int MAX_DECIMALS = 6;

  private static final String REFUSAL =
      "The transfer-fee rate must lie in [0, 1) with at most " + MAX_DECIMALS + " decimals";

  /** Non-instantiable holder of static helpers. */
  private TransferFeeRateSetting() {}

  /**
   * Reads a stored rate.
   *
   * @param raw the stored text
   * @return the rate basis
   * @throws IllegalArgumentException when the text is no number within {@link DecimalLimits} or the
   *     rate lies outside {@code [0, 1)}
   */
  static @NotNull RateSnapshot parse(@NotNull String raw) {
    return new RateSnapshot(DecimalLimits.parse(raw.trim()));
  }

  /**
   * Refuses a text that must not be stored as the rate.
   *
   * @param raw the submitted text
   * @throws BadRequestException when {@link #parse} cannot read it or it has more than {@value
   *     #MAX_DECIMALS} decimals, trailing zeros aside
   */
  static void requireStorable(@NotNull String raw) {
    RateSnapshot basis;
    try {
      basis = parse(raw);
    } catch (IllegalArgumentException invalid) {
      throw new BadRequestException(REFUSAL, invalid);
    }
    if (basis.rate().scale() > MAX_DECIMALS) {
      throw new BadRequestException(REFUSAL);
    }
  }
}
