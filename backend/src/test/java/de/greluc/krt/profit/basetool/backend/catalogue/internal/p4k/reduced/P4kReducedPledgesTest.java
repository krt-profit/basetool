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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPledgeSnapshot;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStorePledge;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStorePledges;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The part of the reduced reader that takes p4kx's {@code shipStorePledges} dataset (REQ-P4K-087):
 * its rows and its snapshot, in either order, and no dataset without a snapshot.
 */
class P4kReducedPledgesTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  private static final String SNAPSHOT =
      """
      {"source": "https://robertsspaceindustries.com/ship-matrix/index",
       "sourceRevision": "ebd0549ca188d5c233b7cd82d79ccc8ebfc6f1bc7fd586b33a376780194a33d6",
       "captureDate": "2026-10-28", "reviewedDate": "2026-11-24", "revision": 1,
       "scope": "reviewedCandidates"}
      """;

  private static final String HULL_D =
      """
      {"rsiId": 86, "slug": "Hull-D", "storeName": "Hull D", "manufacturerCode": "MISC",
       "productionStatus": "in-concept"}
      """;

  @Test
  void theRowsAndTheSnapshot_makeTheDataset_inEitherOrder() {
    P4kReducedPledges rowsFirst = new P4kReducedPledges();
    rowsFirst.accept(P4kReducedPledges.ROWS, node(HULL_D));
    rowsFirst.accept(P4kReducedPledges.SNAPSHOT, node(SNAPSHOT));

    P4kShipStorePledges read = rowsFirst.build();

    assertThat(read.snapshot())
        .isEqualTo(
            new P4kPledgeSnapshot(
                "https://robertsspaceindustries.com/ship-matrix/index",
                "ebd0549ca188d5c233b7cd82d79ccc8ebfc6f1bc7fd586b33a376780194a33d6",
                "2026-10-28",
                "2026-11-24",
                1,
                "reviewedCandidates"));
    assertThat(read.rows())
        .containsExactly(new P4kShipStorePledge(86, "Hull-D", "Hull D", "MISC", "in-concept"));
    P4kReducedPledges snapshotFirst = new P4kReducedPledges();
    snapshotFirst.accept(P4kReducedPledges.SNAPSHOT, node(SNAPSHOT));
    snapshotFirst.accept(P4kReducedPledges.ROWS, node(HULL_D));
    assertThat(snapshotFirst.build()).isEqualTo(read);
  }

  @Test
  void rowsWithoutASnapshot_areNoDataset() {
    P4kReducedPledges pledges = new P4kReducedPledges();
    pledges.accept(P4kReducedPledges.ROWS, node(HULL_D));

    assertThat(pledges.build()).isSameAs(P4kShipStorePledges.ABSENT);
  }

  @Test
  void aValueOfTheWrongType_readsAsAbsent() {
    P4kReducedPledges pledges = new P4kReducedPledges();
    pledges.accept(P4kReducedPledges.SNAPSHOT, node("{\"revision\": \"one\", \"scope\": 7}"));
    pledges.accept(P4kReducedPledges.ROWS, node("{\"rsiId\": 86.5, \"slug\": 86}"));

    P4kShipStorePledges read = pledges.build();

    assertThat(read.snapshot())
        .isEqualTo(new P4kPledgeSnapshot(null, null, null, null, null, null));
    assertThat(read.rows())
        .containsExactly(
            new P4kShipStorePledge(
                null,
                null,
                null,
                null,
                null,
                Map.of(
                    "slug", P4kGap.UNREADABLE,
                    "storeName", P4kGap.UNKNOWN,
                    "manufacturerCode", P4kGap.UNKNOWN,
                    "productionStatus", P4kGap.UNKNOWN)));
    assertThat(read.rows().getFirst().unreadable()).containsExactly("slug");
  }

  @ParameterizedTest
  @ValueSource(strings = {"0", "-3", "2147483648", "'86.5'", "null"})
  void onlyAPositiveWholeNumber_isAnRsiId(String id) {
    P4kReducedPledges pledges = new P4kReducedPledges();
    pledges.accept(P4kReducedPledges.SNAPSHOT, node(SNAPSHOT));
    pledges.accept(
        P4kReducedPledges.ROWS, node("{\"rsiId\": %s}".formatted(id.replace('\'', '"'))));

    assertThat(pledges.build().rows().getFirst().rsiId()).isNull();
  }

  @Test
  void bothPathsAreHeld_andAnotherPathIsRefused() {
    assertThat(P4kReducedParts.isHeld(P4kReducedPledges.ROWS)).isTrue();
    assertThat(P4kReducedParts.isHeld(P4kReducedPledges.SNAPSHOT)).isTrue();
    assertThatThrownBy(() -> new P4kReducedPledges().accept("shipStoreSlugs", node(HULL_D)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @NotNull
  private static JsonNode node(@NotNull String json) {
    return MAPPER.readTree(json);
  }
}
