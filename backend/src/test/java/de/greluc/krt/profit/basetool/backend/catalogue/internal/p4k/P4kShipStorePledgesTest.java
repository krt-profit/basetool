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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The pledge dataset as the import holds it (REQ-P4K-087): the GUID that stands for an RSI ship id
 * in review cases and report rows, and when the dataset is present and complete.
 */
class P4kShipStorePledgesTest {

  private static final P4kShipStorePledge MERCHANTMAN =
      new P4kShipStorePledge(36, "Merchantman", "Merchantman", "BANU", "in-concept");

  @Test
  void theKeyGuidOfAnRsiId_isTheSameNameBasedUuidInEveryRun() {
    assertThat(P4kShipStorePledge.keyGuid(36))
        .isEqualTo(UUID.fromString("04c825b1-4d01-3498-8dbe-e2cc91aec7ab"));
    assertThat(P4kShipStorePledge.keyGuid(86))
        .isEqualTo(UUID.fromString("bcda040d-c6a7-33e6-97b6-051865f4bad7"));
    assertThat(P4kShipStorePledge.keyGuid(36).version()).isEqualTo(3);
  }

  @Test
  void anEntrysGuid_isTheKeyGuidOfItsRsiId_andAnEntryWithoutOneHasNone() {
    P4kShipStorePledge withoutId = new P4kShipStorePledge(null, "Orion", "Orion", "RSI", null);

    assertThat(MERCHANTMAN.parsedGuid()).isEqualTo(P4kShipStorePledge.keyGuid(36));
    assertThat(MERCHANTMAN.guid()).isEqualTo(P4kShipStorePledge.keyGuid(36).toString());
    assertThat(withoutId.guid()).isNull();
    assertThat(withoutId.parsedGuid()).isNull();
  }

  @Test
  void anEntryReportsItsSlugAsClassName_andItsStoreNameAsName() {
    assertThat(MERCHANTMAN.className()).isEqualTo("Merchantman");
    assertThat(MERCHANTMAN.nameEn()).isEqualTo("Merchantman");
    assertThat(MERCHANTMAN.recordPath()).isNull();
    assertThat(new P4kShipStorePledge(36, "Merchantman", null, null, null).name()).isNull();
  }

  @Test
  void theAbsentDataset_isNeitherPresentNorComplete() {
    assertThat(P4kShipStorePledges.ABSENT.isPresent()).isFalse();
    assertThat(P4kShipStorePledges.ABSENT.isComplete(true)).isFalse();
    assertThat(P4kShipStorePledges.ABSENT.rows()).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({
    "true, reviewedCandidates, true",
    "false, reviewedCandidates, false",
    "true, sampledCandidates, false",
    "true, , false"
  })
  void aDataset_isCompleteOnlyForAReviewedScopeOfACompleteExport(
      boolean exportComplete, String scope, boolean complete) {
    P4kShipStorePledges pledges =
        new P4kShipStorePledges(
            new P4kPledgeSnapshot("source", "digest", "2026-10-28", "2026-11-24", 1, scope),
            List.of(MERCHANTMAN));

    assertThat(pledges.isPresent()).isTrue();
    assertThat(pledges.isComplete(exportComplete)).isEqualTo(complete);
  }

  @Test
  void theDataset_keepsACopyOfItsRows() {
    List<P4kShipStorePledge> rows = new ArrayList<>(List.of(MERCHANTMAN));
    P4kShipStorePledges pledges = new P4kShipStorePledges(null, rows);

    rows.clear();

    assertThat(pledges.rows()).containsExactly(MERCHANTMAN);
  }
}
