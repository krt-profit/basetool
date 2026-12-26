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

import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A commodity the pickers offer with what a trade route's commodity filters ask (REQ-TRADE-025). A
 * flag UEX does not state counts as not set.
 *
 * @param id the commodity's id
 * @param resourceGroupIds its resource group and every group above it; empty without a group
 * @param illegal whether it is illegal
 * @param volatileInQuantumTravel whether it reacts to quantum travel
 * @param volatileOverTime whether it decays
 * @param explosive whether it explodes
 * @param buggy whether it is faulty in the game
 */
public record TradeCommodityFacts(
    @NotNull UUID id,
    @NotNull @Unmodifiable Set<UUID> resourceGroupIds,
    boolean illegal,
    boolean volatileInQuantumTravel,
    boolean volatileOverTime,
    boolean explosive,
    boolean buggy) {

  /** Copies the groups. */
  public TradeCommodityFacts {
    resourceGroupIds = Set.copyOf(resourceGroupIds);
  }
}
