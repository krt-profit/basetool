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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One reward tier of a contract scenario with its faction and progression (REQ-CATX-022).
 *
 * @param faction the position of the faction in the scenario
 * @param gameFactionGuid the GUID of the game faction
 * @param factionBt the Basetool id of the faction, or {@code null} when it holds none
 * @param factionGuid the GUID of the faction reputation
 * @param pointsAsPercent whether the faction's points count as a percentage
 * @param progression the position of the progression in the faction
 * @param completionType how progress is counted
 * @param minMultiplierThreshold the lowest multiplier that counts
 * @param tier the position of the tier in the progression
 * @param minPoints the points the tier needs
 * @param globalPointsMultiplier the multiplier of the global points
 * @param badgeToAward the badge the tier awards, {@code None} for none
 * @param blueprintPools the blueprint pools the tier rewards from, in order
 */
public record ExchangeCatalogContractScenarioTierDto(
    int faction,
    @Nullable UUID gameFactionGuid,
    @Nullable UUID factionBt,
    @Nullable UUID factionGuid,
    @Nullable Boolean pointsAsPercent,
    int progression,
    @Nullable String completionType,
    @Nullable Double minMultiplierThreshold,
    int tier,
    @Nullable Long minPoints,
    @Nullable Long globalPointsMultiplier,
    @Nullable String badgeToAward,
    @NotNull @Unmodifiable List<ExchangeCatalogPoolLinkDto> blueprintPools) {

  /** Copies the lists. */
  public ExchangeCatalogContractScenarioTierDto {
    blueprintPools = List.copyOf(blueprintPools);
  }
}
