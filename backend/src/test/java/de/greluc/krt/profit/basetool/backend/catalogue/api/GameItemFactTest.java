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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** The item facts share the exchange's {@code stats} with the blueprint stats (REQ-P4K-111). */
class GameItemFactTest {

  /** The pattern the exchange schema requires of a stat's {@code property}. */
  private static final Pattern EXCHANGE_PROPERTY = Pattern.compile("^[A-Z][A-Z0-9_]{0,63}$");

  private static final Pattern SHIELD_RANGE =
      Pattern.compile("SHIELD_(RESISTANCE|ABSORPTION)_[A-Z]+_(MIN|MAX)");

  @Test
  void theFactNames_areDisjointFromTheBlueprintStatNames() {
    Set<String> stats =
        Arrays.stream(BlueprintStatProperty.values()).map(Enum::name).collect(Collectors.toSet());

    assertThat(GameItemFact.values()).noneMatch(fact -> stats.contains(fact.name()));
  }

  @Test
  void everyFactName_fitsTheExchangePropertyPattern() {
    assertThat(GameItemFact.values())
        .allMatch(fact -> EXCHANGE_PROPERTY.matcher(fact.name()).matches());
  }

  @Test
  void onlyTheRangesPerDamageTypeOfAShield_restOnAnAssumption() {
    assertThat(GameItemFact.values())
        .filteredOn(fact -> fact.getAssumption() != null)
        .hasSize(24)
        .allMatch(fact -> SHIELD_RANGE.matcher(fact.name()).matches())
        .allMatch(fact -> fact.getAssumption() == ValueAssumption.SHIELD_DAMAGE_TYPES);
    assertThat(GameItemFact.values())
        .filteredOn(fact -> SHIELD_RANGE.matcher(fact.name()).matches())
        .hasSize(24);
  }

  @Test
  void eachGroup_holdsItsFacts() {
    assertThat(GameItemFactGroup.SHIELD.facts()).hasSize(37);
    assertThat(GameItemFactGroup.QUANTUM_DRIVE.facts()).hasSize(37);
    assertThat(GameItemFactGroup.SUIT_ARMOR.facts()).hasSize(23);
    assertThat(GameItemFactGroup.RESOURCE_FLOWS.facts()).hasSize(16);
    assertThat(GameItemFactGroup.VEHICLE_ARMOR.facts()).hasSize(23);
    assertThat(GameItemFact.values()).hasSize(136);
  }
}
