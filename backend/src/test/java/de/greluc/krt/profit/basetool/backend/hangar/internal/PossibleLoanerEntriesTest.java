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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import de.greluc.krt.profit.basetool.backend.hangar.internal.FleetExportParser.FleetImportEntry;
import de.greluc.krt.profit.basetool.backend.hangar.internal.PossibleLoanerEntries.SetAside;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Pure tests of how an upload that lists loaners as ships sets its possible loaners aside
 * (REQ-HANGAR-015).
 */
class PossibleLoanerEntriesTest {

  private static final UUID KRAKEN = UUID.randomUUID();
  private static final UUID MUSTANG = UUID.randomUUID();
  private static final UUID POLARIS = UUID.randomUUID();
  private static final UUID ARROW = UUID.randomUUID();
  private static final UUID MOLE = UUID.randomUUID();

  @Test
  void setsAsideOneEntryOfEachPossibleLoanerType_preferringOneWithoutAName() {
    FleetImportEntry named = entry("Polaris", "Big Bertha");
    FleetImportEntry unnamed = entry("Polaris", null);
    Map<UUID, List<FleetImportEntry>> upload =
        Map.of(
            KRAKEN, List.of(entry("Kraken", null)),
            POLARIS, List.of(named, unnamed, entry("Polaris", null)),
            MUSTANG, List.of(entry("Mustang", null)),
            ARROW, List.of(entry("Arrow", null)));

    SetAside setAside =
        PossibleLoanerEntries.setAside(
            upload,
            Set.of(pair(KRAKEN, POLARIS), pair(KRAKEN, MOLE), pair(MUSTANG, ARROW)),
            List.of());

    assertThat(setAside.possibleLoaners())
        .as("the Mole is no type of the upload, so nothing of it is set aside")
        .containsOnlyKeys(POLARIS, ARROW)
        .containsEntry(POLARIS, Set.of(KRAKEN))
        .containsEntry(ARROW, Set.of(MUSTANG));
    assertThat(setAside.remaining().get(POLARIS))
        .as("a loaner carries no name of its own")
        .containsExactly(named, entry("Polaris", null));
    assertThat(setAside.remaining().get(ARROW)).isEmpty();
    assertThat(setAside.remaining().get(KRAKEN)).hasSize(1);
    assertThat(setAside.importedAsOwned()).isEmpty();
  }

  @Test
  void aTypeChosenAsOwnSetsNothingAside_andAChoiceOutsideTheRunIsIgnored() {
    Map<UUID, List<FleetImportEntry>> upload =
        Map.of(
            KRAKEN, List.of(entry("Kraken", null)),
            POLARIS, List.of(entry("Polaris", null)));

    SetAside setAside =
        PossibleLoanerEntries.setAside(
            upload, Set.of(pair(KRAKEN, POLARIS)), List.of(POLARIS, KRAKEN, UUID.randomUUID()));

    assertThat(setAside.possibleLoaners()).isEmpty();
    assertThat(setAside.remaining()).isEqualTo(upload);
    assertThat(setAside.importedAsOwned()).containsExactly(POLARIS);
  }

  @Test
  void whenEveryEntryHasAName_theFirstOneIsSetAside() {
    FleetImportEntry first = entry("Polaris", "One");
    FleetImportEntry second = entry("Polaris", "Two");

    SetAside setAside =
        PossibleLoanerEntries.setAside(
            Map.of(KRAKEN, List.of(entry("Kraken", null)), POLARIS, List.of(first, second)),
            Set.of(pair(KRAKEN, POLARIS)),
            List.of());

    assertThat(setAside.remaining().get(POLARIS)).containsExactly(second);
  }

  @Test
  void anUploadOfAnotherFormatKeepsEveryEntry() {
    Map<UUID, List<FleetImportEntry>> upload =
        Map.of(POLARIS, List.of(entry("Polaris", null), entry("Polaris", null)));

    SetAside setAside = PossibleLoanerEntries.none(upload);

    assertThat(setAside.remaining()).isEqualTo(upload);
    assertThat(setAside.possibleLoaners()).isEmpty();
  }

  private static FleetImportEntry entry(String name, String individualName) {
    return new FleetImportEntry(name, individualName, null, null);
  }

  private static LoanerPair pair(UUID shipTypeId, UUID loanerTypeId) {
    return new LoanerPair(shipTypeId, loanerTypeId);
  }
}
