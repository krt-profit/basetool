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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractScenarioDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractScenarioDto.FactionTiers;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractScenarioDto.Progression;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractScenarioDto.Tier;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Builds the contract scenarios of {@code contractScenarios} with their faction reward tiers
 * (REQ-P4K-109); every value is a sourced cell, so each part carries the strictest origin of its
 * own cells.
 */
final class P4kReducedContractScenarios {

  /** The contract scenarios. */
  static final String SCENARIOS = "contractScenarios";

  /** The datasets the scenario kind is built from. */
  static final Set<String> PATHS = Set.of(SCENARIOS);

  /** The field holding a record link's GUID. */
  private static final String GUID = "guid";

  private final List<P4kContractScenarioDto> scenarios = new ArrayList<>();

  /**
   * Takes one row of a dataset this part reads.
   *
   * @param path the dataset path, one of {@link #PATHS}
   * @param row the row
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    if (!SCENARIOS.equals(path)) {
      throw new IllegalArgumentException("Not a contract scenario dataset: " + path);
    }
    scenarios.add(scenario(row));
  }

  /**
   * Returns the scenarios in the order of the dataset.
   *
   * @return the scenarios
   */
  @NotNull
  List<P4kContractScenarioDto> build() {
    return List.copyOf(scenarios);
  }

  /**
   * Reads one scenario.
   *
   * @param row the scenario row
   * @return the scenario
   */
  @NotNull
  private static P4kContractScenarioDto scenario(@NotNull JsonNode row) {
    JsonNode tiers = row.get("factionRewardTiers");
    List<FactionTiers> factionTiers = null;
    if (P4kReducedCells.value(tiers).isArray()) {
      factionTiers =
          P4kReducedCells.elements(tiers).stream()
              .map(P4kReducedContractScenarios::factionTiers)
              .toList();
    }
    return new P4kContractScenarioDto(
        P4kReducedCells.text(row.get(GUID)),
        P4kReducedCells.text(row.get("className")),
        P4kReducedCells.text(row.get("recordPath")),
        P4kReducedCells.identityOrigin(row),
        factionTiers);
  }

  /**
   * Reads the reward tiers of one faction.
   *
   * @param cell the faction's cell
   * @return the faction's tiers
   */
  @NotNull
  private static FactionTiers factionTiers(@NotNull JsonNode cell) {
    JsonNode entry = P4kReducedCells.value(cell);
    JsonNode faction = P4kReducedCells.child(entry.get("faction"), GUID);
    JsonNode reputation = P4kReducedCells.child(entry.get("factionReputation"), GUID);
    JsonNode percent = entry.get("pointsAsPercent");
    return new FactionTiers(
        P4kReducedCells.text(faction),
        P4kReducedCells.text(reputation),
        P4kReducedCells.bool(percent),
        P4kReducedCells.elements(entry.get("progressions")).stream()
            .map(P4kReducedContractScenarios::progression)
            .toList(),
        own(cell, faction, reputation, percent));
  }

  /**
   * Reads one progression.
   *
   * @param cell the progression's cell
   * @return the progression
   */
  @NotNull
  private static Progression progression(@NotNull JsonNode cell) {
    JsonNode entry = P4kReducedCells.value(cell);
    JsonNode completion = entry.get("completionType");
    JsonNode threshold = entry.get("minMultiplierThreshold");
    return new Progression(
        P4kReducedCells.text(completion),
        P4kReducedCells.number(threshold),
        P4kReducedCells.elements(entry.get("tiers")).stream()
            .map(P4kReducedContractScenarios::tier)
            .toList(),
        own(cell, completion, threshold));
  }

  /**
   * Reads one tier with the GUIDs of its pools, a link to a pool the catalogue lacks keeping its
   * GUID.
   *
   * @param cell the tier's cell
   * @return the tier
   */
  @NotNull
  private static Tier tier(@NotNull JsonNode cell) {
    JsonNode entry = P4kReducedCells.value(cell);
    List<String> pools = new ArrayList<>();
    for (JsonNode pool : P4kReducedCells.elements(entry.get("blueprintPools"))) {
      String guid = P4kReducedCells.text(P4kReducedCells.child(pool, GUID));
      if (guid != null) {
        pools.add(guid);
      }
    }
    return new Tier(
        P4kReducedCells.whole(entry.get("minPoints")),
        P4kReducedCells.whole(entry.get("globalPointsMultiplier")),
        P4kReducedCells.text(entry.get("badgeToAward")),
        pools,
        P4kReducedCells.strictest(cell));
  }

  /**
   * Combines the origin of an element's cell with the origins of its own value cells.
   *
   * @param cell the element's cell
   * @param values the cells of the element's own values
   * @return the strictest of these origins
   */
  @NotNull
  private static P4kValueOrigin own(@NotNull JsonNode cell, @Nullable JsonNode... values) {
    P4kValueOrigin origin = P4kReducedCells.origin(cell);
    for (JsonNode value : values) {
      origin = origin.and(P4kReducedCells.origin(value));
    }
    return origin;
  }
}
