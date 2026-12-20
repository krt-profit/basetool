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

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The contract records of a catalogue (REQ-P4K-109).
 *
 * @param contracts the contracts and sub contracts, empty when the file has none
 * @param scenarios the contract scenarios, empty when the file has none
 */
public record P4kContractCatalogue(
    @NotNull @Unmodifiable List<P4kContractDto> contracts,
    @NotNull @Unmodifiable List<P4kContractScenarioDto> scenarios) {

  /** A catalogue without contract records. */
  public static final P4kContractCatalogue EMPTY = new P4kContractCatalogue(List.of(), List.of());

  /**
   * Copies the lists.
   *
   * @param contracts the contracts
   * @param scenarios the scenarios
   */
  public P4kContractCatalogue {
    contracts = List.copyOf(contracts);
    scenarios = List.copyOf(scenarios);
  }
}
