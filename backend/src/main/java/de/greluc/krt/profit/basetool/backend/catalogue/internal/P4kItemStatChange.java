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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFactGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStat;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemFacts;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the catalogue says about the stats and the facts of one item, beside the rows the item
 * holds.
 *
 * @param row the item's row
 * @param stats the catalogue's base values
 * @param facts the catalogue's facts, or {@code null} when it states none
 * @param storedStats the stored base values
 * @param storedFacts the stored facts
 */
record P4kItemStatChange(
    @NotNull GameItem row,
    @NotNull P4kItemStatExtractor.Reading stats,
    @Nullable P4kItemFacts facts,
    @NotNull List<GameItemStat> storedStats,
    @NotNull List<GameItemFactValue> storedFacts) {

  /**
   * Lists the stored P4K values the catalogue no longer carries, without those a correction
   * removes.
   *
   * @return their properties
   */
  @NotNull
  Set<BlueprintStatProperty> vanishedStats() {
    return storedStats.stream()
        .filter(stat -> stat.getSource() == GameItemStatSource.P4K)
        .map(GameItemStat::getProperty)
        .filter(property -> !stats.values().containsKey(property))
        .filter(property -> !stats.unstated().contains(property))
        .filter(property -> !stats.cleared().contains(property))
        .collect(Collectors.toCollection(() -> EnumSet.noneOf(BlueprintStatProperty.class)));
  }

  /**
   * Counts the stored P4K values.
   *
   * @return the number of rows
   */
  int p4kStats() {
    return (int)
        storedStats.stream().filter(stat -> stat.getSource() == GameItemStatSource.P4K).count();
  }

  /**
   * Counts the stored facts of some groups.
   *
   * @param groups the groups
   * @return the number of rows
   */
  int factsOf(@NotNull Set<GameItemFactGroup> groups) {
    return (int)
        storedFacts.stream().filter(value -> groups.contains(value.getFact().getGroup())).count();
  }

  /**
   * Counts the stored P4K values the catalogue tells about.
   *
   * @return the number of rows whose value it does not leave unstated
   */
  int judgedStats() {
    return (int)
        storedStats.stream()
            .filter(stat -> stat.getSource() == GameItemStatSource.P4K)
            .filter(stat -> !stats.unstated().contains(stat.getProperty()))
            .count();
  }

  /**
   * Counts the stored facts of some groups the catalogue tells about.
   *
   * @param groups the groups
   * @return the number of rows whose fact it does not leave unstated
   */
  int judgedFacts(@NotNull Set<GameItemFactGroup> groups) {
    return (int)
        storedFacts.stream()
            .map(GameItemFactValue::getFact)
            .filter(fact -> groups.contains(fact.getGroup()))
            .filter(fact -> facts == null || !facts.unstated().contains(fact))
            .count();
  }

  /**
   * Counts the stored facts of some groups the catalogue no longer carries.
   *
   * @param groups the groups
   * @return the number of rows
   */
  int vanishedFacts(@NotNull Set<GameItemFactGroup> groups) {
    return (int)
        storedFacts.stream()
            .map(GameItemFactValue::getFact)
            .filter(fact -> groups.contains(fact.getGroup()) && !states(fact))
            .count();
  }

  private boolean states(@NotNull GameItemFact fact) {
    return facts != null && (facts.values().containsKey(fact) || facts.unstated().contains(fact));
  }

  /**
   * Lists the properties whose stored value outlives the run.
   *
   * @param removes whether the run removes the values the catalogue no longer carries
   * @return the properties the catalogue leaves unstated, and the vanished ones a run keeps
   */
  @NotNull
  Set<BlueprintStatProperty> keptStats(boolean removes) {
    Set<BlueprintStatProperty> kept =
        removes ? EnumSet.noneOf(BlueprintStatProperty.class) : vanishedStats();
    kept.addAll(stats.unstated());
    return kept;
  }
}
