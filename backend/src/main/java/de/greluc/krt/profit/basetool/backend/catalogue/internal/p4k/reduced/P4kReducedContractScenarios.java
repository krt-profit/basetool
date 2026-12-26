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
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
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
    return new P4kContractScenarioDto(
        P4kReducedCells.text(row.get(GUID)),
        P4kReducedCells.text(row.get("className")),
        P4kReducedCells.text(row.get("recordPath")),
        P4kReducedCells.identityOrigin(row),
        P4kReducedEntry.readList(
            row.get("factionRewardTiers"),
            Map.of("faction", "factionGuid", "factionReputation", "factionReputationGuid"),
            P4kReducedContractScenarios::factionTiers));
  }

  /**
   * Reads the reward tiers of one faction.
   *
   * @param entry the faction's entry
   * @return the faction's tiers
   */
  @NotNull
  private static FactionTiers factionTiers(@NotNull P4kReducedEntry entry) {
    P4kReducedEntry faction = entry.in("faction");
    P4kReducedEntry reputation = entry.in("factionReputation");
    return new FactionTiers(
        faction.text(GUID),
        reputation.text(GUID),
        entry.bool("pointsAsPercent"),
        entry.list("progressions", P4kReducedContractScenarios::progression),
        entry
            .originWith("pointsAsPercent")
            .and(origin(faction, GUID))
            .and(origin(reputation, GUID)));
  }

  /**
   * Reads one progression.
   *
   * @param entry the progression's entry
   * @return the progression
   */
  @NotNull
  private static Progression progression(@NotNull P4kReducedEntry entry) {
    return new Progression(
        entry.text("completionType"),
        entry.number("minMultiplierThreshold"),
        entry.list("tiers", P4kReducedContractScenarios::tier),
        entry.originWith("completionType", "minMultiplierThreshold"));
  }

  /**
   * Reads one tier with the GUIDs of its pools, a link to a pool the catalogue lacks keeping its
   * GUID.
   *
   * @param entry the tier's entry
   * @return the tier
   */
  @NotNull
  private static Tier tier(@NotNull P4kReducedEntry entry) {
    return new Tier(
        entry.whole("minPoints"),
        entry.whole("globalPointsMultiplier"),
        entry.text("badgeToAward"),
        entry.list("blueprintPools", pool -> pool.text(GUID)).stream()
            .filter(Objects::nonNull)
            .toList(),
        entry.strictest());
  }

  @NotNull
  private static P4kValueOrigin origin(@NotNull P4kReducedEntry object, @NotNull String name) {
    return P4kReducedCells.origin(P4kReducedCells.child(object.cell(), name));
  }
}
