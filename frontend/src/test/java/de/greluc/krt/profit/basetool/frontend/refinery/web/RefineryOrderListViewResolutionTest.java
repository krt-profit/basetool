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

package de.greluc.krt.profit.basetool.frontend.refinery.web;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.frontend.refinery.client.RefineryBackendClient.OrderQuery;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for how the refinery list maps its {@code view} and legacy {@code status} parameters
 * onto a segment and an exact filter, and how its pagination links keep them.
 */
class RefineryOrderListViewResolutionTest {

  private static final UUID PLACE = UUID.fromString("5a1c1f5e-0d3a-4a34-9d6e-3f1f0a4d2b11");

  /** A valid view wins, case-insensitively; an unknown one falls back to the status mapping. */
  @Test
  void viewParameterSelectsTheSegment() {
    assertThat(RefineryOrderPageController.resolveView("ready", null)).isEqualTo("READY");
    assertThat(RefineryOrderPageController.resolveView("ALL", List.of("COMPLETED")))
        .isEqualTo("ALL");
    assertThat(RefineryOrderPageController.resolveView("bogus", List.of("COMPLETED")))
        .isEqualTo("COMPLETED");
    assertThat(RefineryOrderPageController.resolveView(null, null)).isEqualTo("RUNNING");
  }

  /** Former status filters map onto their segment; other subsets stay exact. */
  @Test
  void legacyStatusFilterMapsOrStaysExact() {
    assertThat(RefineryOrderPageController.resolveView(null, List.of("OPEN", "IN_PROGRESS")))
        .isEqualTo("RUNNING");
    assertThat(RefineryOrderPageController.exactStatusFilter(List.of("OPEN", "IN_PROGRESS")))
        .isNull();
    assertThat(RefineryOrderPageController.exactStatusFilter(List.of("COMPLETED"))).isNull();
    assertThat(
            RefineryOrderPageController.exactStatusFilter(
                List.of("CANCELED", "COMPLETED", "IN_PROGRESS", "OPEN")))
        .isNull();
    assertThat(RefineryOrderPageController.exactStatusFilter(List.of("canceled")))
        .containsExactly("CANCELED");
    assertThat(RefineryOrderPageController.resolveView(null, List.of("CANCELED"))).isEqualTo("ALL");
    assertThat(RefineryOrderPageController.exactStatusFilter(List.of("OPEN,COMPLETED")))
        .containsExactly("OPEN", "COMPLETED");
    assertThat(RefineryOrderPageController.exactStatusFilter(List.of("nonsense"))).isNull();
  }

  /**
   * Each segment maps onto one backend filter: the open segments by end, {@code READY} with the
   * ready filter, the closed ones by start.
   */
  @Test
  void segmentsMapOntoOneServerSidePage() {
    assertThat(RefineryOrderPageController.segmentQuery("RUNNING", null, null))
        .isEqualTo(new OrderQuery(List.of("OPEN", "IN_PROGRESS"), false, null, null, "endsAt,asc"));
    assertThat(RefineryOrderPageController.segmentQuery("READY", "Gold", PLACE))
        .isEqualTo(
            new OrderQuery(List.of("OPEN", "IN_PROGRESS"), true, "Gold", PLACE, "endsAt,asc"));
    assertThat(RefineryOrderPageController.segmentQuery("COMPLETED", null, PLACE))
        .isEqualTo(new OrderQuery(List.of("COMPLETED"), false, null, PLACE, "startedAt,desc"));
    assertThat(RefineryOrderPageController.segmentQuery("ALL", "x", null).statuses())
        .containsExactly("OPEN", "IN_PROGRESS", "COMPLETED", "CANCELED");
  }

  /**
   * The pagination base keeps the segment or exact filter, the switch, the search and the place.
   */
  @Test
  void paginationBaseKeepsTheFilter() {
    assertThat(
            RefineryOrderPageController.buildPaginationBaseUrl(
                "READY", null, true, "Gold Erz", PLACE))
        .isEqualTo("/refinery-orders?view=READY&onlyMine=true&q=Gold%20Erz&locationId=" + PLACE);
    assertThat(
            RefineryOrderPageController.buildPaginationBaseUrl(
                "ALL", List.of("CANCELED"), false, null, null))
        .isEqualTo("/refinery-orders?status=CANCELED");
    assertThat(RefineryOrderPageController.buildPaginationBaseUrl("ALL", null, false, "A+B", null))
        .isEqualTo("/refinery-orders?view=ALL&q=A%2BB");
  }
}
