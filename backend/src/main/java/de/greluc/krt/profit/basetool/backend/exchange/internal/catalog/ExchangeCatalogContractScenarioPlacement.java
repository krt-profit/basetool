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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueContractScenarioFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Places a correction of a P4K contract scenario record in one variant of its row (REQ-CATX-015):
 * the record name and path at their fields, a tier's value at the row's entry for that tier, a
 * faction's or a progression's value at the first delivered tier of that faction or progression.
 *
 * @param scenario the scenario
 * @param delivered the tier indices the row delivers, in row order
 * @param publicOnly whether the record name and path are delivered only when attested as
 *     unencrypted
 */
record ExchangeCatalogContractScenarioPlacement(
    @NotNull CatalogueContractScenarioFacts scenario,
    @NotNull @Unmodifiable List<Integer> delivered,
    boolean publicOnly)
    implements ExchangeCatalogCorrections.Placement {

  /** A faction's value: group 1 the faction index, group 2 the component. */
  private static final Pattern FACTION =
      Pattern.compile(
          "factionTiers\\[(\\d{1,9})]\\.(factionGuid|factionReputationGuid|pointsAsPercent)");

  /** A progression's value: groups 1 and 2 the faction and progression, group 3 the field. */
  private static final Pattern PROGRESSION =
      Pattern.compile(
          "factionTiers\\[(\\d{1,9})]\\.progressions\\[(\\d{1,9})]\\."
              + "(completionType|minMultiplierThreshold)");

  /** A tier's value: groups 1 to 3 the faction, progression and tier indices, group 4 the field. */
  private static final Pattern TIER =
      Pattern.compile(
          "factionTiers\\[(\\d{1,9})]\\.progressions\\[(\\d{1,9})]\\.tiers\\[(\\d{1,9})]\\."
              + "(minPoints|globalPointsMultiplier|badgeToAward|blueprintPoolGuids)");

  /** The row field of each placed p4kx component of a faction, progression or tier. */
  private static final Map<String, String> ROW_FIELDS =
      Map.of(
          "factionGuid", "gameFactionGuid",
          "factionReputationGuid", "factionGuid",
          "pointsAsPercent", "pointsAsPercent",
          "completionType", "completionType",
          "minMultiplierThreshold", "minMultiplierThreshold",
          "minPoints", "minPoints",
          "globalPointsMultiplier", "globalPointsMultiplier",
          "badgeToAward", "badgeToAward",
          "blueprintPoolGuids", "blueprintPools");

  /** The p4kx component that is a list of the tier, corrected one entry at a time. */
  private static final String POOLS = "blueprintPoolGuids";

  /**
   * Copies the delivered tier indices.
   *
   * @param scenario the scenario
   * @param delivered the delivered tier indices
   * @param publicOnly whether the row is of the public variant
   */
  ExchangeCatalogContractScenarioPlacement {
    delivered = List.copyOf(delivered);
  }

  @Nullable
  @Override
  public String pointer(@NotNull CatalogueCorrection correction) {
    String path = correction.placementPath();
    boolean entry = correction.index() != null;
    if (!entry && "className".equals(path)) {
      return !publicOnly || scenario.className().unencrypted() ? "/className" : null;
    }
    if (!entry && "recordPath".equals(path)) {
      return !publicOnly || scenario.recordPath().unencrypted() ? "/recordPath" : null;
    }
    Matcher tier = TIER.matcher(path);
    if (tier.matches()) {
      int faction = Integer.parseInt(tier.group(1));
      int progression = Integer.parseInt(tier.group(2));
      int index = Integer.parseInt(tier.group(3));
      return entry == POOLS.equals(tier.group(4))
          ? at(
              t ->
                  t.factionIndex() == faction
                      && t.progressionIndex() == progression
                      && t.tierIndex() == index,
              tier.group(4))
          : null;
    }
    if (entry) {
      return null;
    }
    Matcher progression = PROGRESSION.matcher(path);
    if (progression.matches()) {
      int faction = Integer.parseInt(progression.group(1));
      int index = Integer.parseInt(progression.group(2));
      return at(
          t -> t.factionIndex() == faction && t.progressionIndex() == index, progression.group(3));
    }
    Matcher faction = FACTION.matcher(path);
    if (faction.matches()) {
      int index = Integer.parseInt(faction.group(1));
      return at(t -> t.factionIndex() == index, faction.group(2));
    }
    return null;
  }

  /**
   * Points at a field of the first delivered tier that matches.
   *
   * @param match selects the tier
   * @param component the p4kx component
   * @return the pointer, or {@code null} when the row delivers no such tier
   */
  @Nullable
  private String at(
      @NotNull Predicate<CatalogueContractScenarioFacts.Tier> match, @NotNull String component) {
    for (int position = 0; position < delivered.size(); position++) {
      if (match.test(scenario.tiers().get(delivered.get(position)))) {
        return "/tiers/" + position + "/" + ROW_FIELDS.get(component);
      }
    }
    return null;
  }
}
