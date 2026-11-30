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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Which concept types a catalogue trigger regranted, from the grants before and after it
 * (REQ-HANGAR-013): a type whose loaners differ, or that became or stopped being a concept ship,
 * and no other.
 */
class ConceptShipGrantsTest {

  private static final UUID KRAKEN = UUID.fromString("c0c0a000-0000-4000-8000-000000000001");
  private static final UUID HULL_D = UUID.fromString("c0c0a000-0000-4000-8000-000000000002");
  private static final UUID ODIN = UUID.fromString("c0c0a000-0000-4000-8000-000000000003");
  private static final UUID POLARIS = UUID.fromString("c0c0a000-0000-4000-8000-0000000000a1");
  private static final UUID MOLE = UUID.fromString("c0c0a000-0000-4000-8000-0000000000a2");
  private static final UUID HULL_C = UUID.fromString("c0c0a000-0000-4000-8000-0000000000a3");

  private static final ConceptShipGrants BEFORE =
      ConceptShipGrants.of(
          List.of(KRAKEN, HULL_D, ODIN),
          List.of(
              new LoanerPair(KRAKEN, POLARIS),
              new LoanerPair(KRAKEN, MOLE),
              new LoanerPair(HULL_D, HULL_C)));

  @Test
  void theSameGrantsRegrantNothing() {
    ConceptShipGrants after =
        ConceptShipGrants.of(
            List.of(ODIN, HULL_D, KRAKEN),
            List.of(
                new LoanerPair(HULL_D, HULL_C),
                new LoanerPair(KRAKEN, MOLE),
                new LoanerPair(KRAKEN, POLARIS)));

    assertThat(after.changedSince(BEFORE)).isEmpty();
  }

  @Test
  void aTypeThatLostOrGainedALoanerIsRegranted() {
    ConceptShipGrants after =
        ConceptShipGrants.of(
            List.of(KRAKEN, HULL_D, ODIN),
            List.of(
                new LoanerPair(KRAKEN, POLARIS),
                new LoanerPair(HULL_D, HULL_C),
                new LoanerPair(ODIN, MOLE)));

    assertThat(after.changedSince(BEFORE)).containsExactlyInAnyOrder(KRAKEN, ODIN);
  }

  @Test
  void aTypeThatBecameOrStoppedBeingAConceptShipIsRegranted_evenGrantingNothing() {
    UUID javelin = UUID.fromString("c0c0a000-0000-4000-8000-000000000004");
    ConceptShipGrants after =
        ConceptShipGrants.of(
            List.of(KRAKEN, HULL_D, javelin),
            List.of(
                new LoanerPair(KRAKEN, POLARIS),
                new LoanerPair(KRAKEN, MOLE),
                new LoanerPair(HULL_D, HULL_C)));

    assertThat(after.changedSince(BEFORE)).containsExactlyInAnyOrder(ODIN, javelin);
  }

  @Test
  void theConceptTypesIncludeTheOnesGrantingNothing() {
    assertThat(BEFORE.conceptTypes()).containsExactlyInAnyOrder(KRAKEN, HULL_D, ODIN);
  }
}
