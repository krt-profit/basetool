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

package de.greluc.krt.profit.basetool.frontend.hangar.web;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.frontend.hangar.model.HangarEntryKind;
import de.greluc.krt.profit.basetool.frontend.hangar.model.LoanerVisibility;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipOrigin;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The hangar tabs' list filters (REQ-HANGAR-002, REQ-HANGAR-017, REQ-HANGAR-044): a crafted query
 * value filters nothing, the switch lists the hidden loaners too, and the pagination links keep
 * exactly the active filters.
 */
class HangarListFilterTest {

  private static final UUID PLACE = UUID.fromString("5a1c1f5e-0d3a-4a34-9d6e-3f1f0a4d2b11");

  @Test
  void theQueryIsReadLeniently() {
    assertThat(HangarListFilter.of("  Cutlass ", "TRUE", "IN_GAME", "LOANER", " " + PLACE, "TRUE"))
        .isEqualTo(
            new HangarListFilter(
                "Cutlass", Boolean.TRUE, ShipOrigin.IN_GAME, HangarEntryKind.LOANER, PLACE, true));
    assertThat(HangarListFilter.of(" ", "maybe", "RENTED", "BOAT", "Orison", "yes"))
        .isEqualTo(HangarListFilter.NONE);
    assertThat(HangarListFilter.of(null, "false", null, null, null, null).fitted()).isFalse();
  }

  @Test
  void theFilterControlsHoldTheActiveValuesOrNothing() {
    HangarListFilter filter =
        new HangarListFilter(
            null, Boolean.FALSE, ShipOrigin.PLEDGE, HangarEntryKind.SHIP, null, false);

    assertThat(filter.fittedParam()).isEqualTo("false");
    assertThat(filter.originParam()).isEqualTo("PLEDGE");
    assertThat(filter.kindParam()).isEqualTo("SHIP");
    assertThat(HangarListFilter.NONE.kindParam()).isEmpty();
    assertThat(HangarListFilter.NONE.fittedParam()).isEmpty();
    assertThat(HangarListFilter.NONE.originParam()).isEmpty();
    assertThat(filter.visibility()).as("the shown entries are the backend's default").isNull();
    assertThat(HangarListFilter.of(null, null, null, null, null, "true").visibility())
        .isEqualTo(LoanerVisibility.ALL);
  }

  @Test
  void everyFilterAndTheHiddenLoanerSwitchMakeTheListFiltered() {
    assertThat(HangarListFilter.NONE.active()).isFalse();
    assertThat(HangarListFilter.of(" ", "maybe", "RENTED", "BOAT", "Orison", "yes").active())
        .isFalse();
    assertThat(HangarListFilter.searchOnly("Hull").active()).isTrue();
    assertThat(HangarListFilter.of(null, "false", null, null, null, null).active()).isTrue();
    assertThat(HangarListFilter.of(null, null, "UNKNOWN", null, null, null).active()).isTrue();
    assertThat(HangarListFilter.of(null, null, null, "SHIP", null, null).active()).isTrue();
    assertThat(HangarListFilter.of(null, null, null, null, PLACE.toString(), null).active())
        .isTrue();
    assertThat(HangarListFilter.of(null, null, null, null, null, "true").active()).isTrue();
  }

  @Test
  void thePaginationLinkKeepsTheActiveFilters() {
    assertThat(HangarListFilter.NONE.baseUrl("/hangar")).isEqualTo("/hangar");
    assertThat(
            new HangarListFilter(
                    "Cutlass",
                    Boolean.TRUE,
                    ShipOrigin.IN_GAME,
                    HangarEntryKind.LOANER,
                    PLACE,
                    true)
                .baseUrl("/hangar"))
        .isEqualTo(
            "/hangar?search=Cutlass&fitted=true&origin=IN_GAME&kind=LOANER&locationId="
                + PLACE
                + "&hidden=true");
    assertThat(HangarListFilter.searchOnly(" Hull ").baseUrl("/hangar/squadron"))
        .isEqualTo("/hangar/squadron?search=Hull");
    assertThat(HangarListFilter.searchOnly("A+B").baseUrl("/hangar"))
        .isEqualTo("/hangar?search=A%2BB");
  }
}
