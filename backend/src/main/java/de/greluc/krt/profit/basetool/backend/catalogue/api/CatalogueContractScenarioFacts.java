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

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The facts of one P4K contract scenario the catalogue exchange delivers (REQ-CATX-022): its record
 * identity with the attested origins and its reward tiers, each with its own origin.
 *
 * @param id the Basetool id
 * @param p4kUuid the P4K GUID
 * @param className the record name
 * @param recordPath the record path
 * @param tiers the reward tiers, flattened in the catalogue's order
 * @param p4kDeletedAt when the P4K import last missed the scenario, or {@code null}
 * @param p4kHiddenAt when a review hid the scenario, or {@code null}
 */
public record CatalogueContractScenarioFacts(
    @NotNull UUID id,
    @NotNull UUID p4kUuid,
    @NotNull CatalogueAttested<String> className,
    @NotNull CatalogueAttested<String> recordPath,
    @NotNull @Unmodifiable List<Tier> tiers,
    @Nullable Instant p4kDeletedAt,
    @Nullable Instant p4kHiddenAt) {

  /** Copies the tiers. */
  public CatalogueContractScenarioFacts {
    tiers = List.copyOf(tiers);
  }

  /**
   * One reward tier with the faction and progression it belongs to.
   *
   * @param factionIndex the position of the faction in the scenario
   * @param gameFactionGuid the GUID of the game faction, or {@code null}
   * @param factionGuid the GUID of the faction reputation, or {@code null}
   * @param factionId the Basetool id of that faction reputation, or {@code null}
   * @param pointsAsPercent whether the faction's points count as a percentage, or {@code null}
   * @param progressionIndex the position of the progression in the faction
   * @param completionType how progress is counted, or {@code null}
   * @param minMultiplierThreshold the lowest multiplier that counts, or {@code null}
   * @param tierIndex the position of the tier in the progression
   * @param minPoints the points the tier needs, or {@code null}
   * @param globalPointsMultiplier the multiplier of the global points, or {@code null}
   * @param badgeToAward the badge the tier awards, or {@code null}
   * @param blueprintPools the blueprint pools the tier rewards from, in the catalogue's order
   * @param origin the strictest origin of the tier's values and those of its faction and
   *     progression
   */
  public record Tier(
      int factionIndex,
      @Nullable UUID gameFactionGuid,
      @Nullable UUID factionGuid,
      @Nullable UUID factionId,
      @Nullable Boolean pointsAsPercent,
      int progressionIndex,
      @Nullable String completionType,
      @Nullable Double minMultiplierThreshold,
      int tierIndex,
      @Nullable Long minPoints,
      @Nullable Long globalPointsMultiplier,
      @Nullable String badgeToAward,
      @NotNull @Unmodifiable List<PoolLink> blueprintPools,
      @NotNull P4kValueOrigin origin) {

    /** Copies the pools. */
    public Tier {
      blueprintPools = List.copyOf(blueprintPools);
    }
  }

  /**
   * A link to a blueprint pool by its P4K GUID.
   *
   * @param guid the pool's GUID
   * @param id the Basetool id of that pool, or {@code null} when the Basetool holds none
   */
  public record PoolLink(@NotNull UUID guid, @Nullable UUID id) {}
}
