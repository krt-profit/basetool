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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.traderoute.api.CommodityWarning;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCommodityFilters;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Which commodities a route may trade, in the stated precedence (REQ-TRADE-025). */
class CommodityAdmissionTest {

  private static final UUID ROOT = UUID.randomUUID();
  private static final UUID GROUP = UUID.randomUUID();
  private static final RouteCommodity PLAIN = commodity(Set.of(GROUP, ROOT), false, Set.of());
  private static final RouteCommodity UNGROUPED = commodity(Set.of(), false, Set.of());
  private static final RouteCommodity ILLEGAL = commodity(Set.of(GROUP, ROOT), true, Set.of());

  @Test
  @DisplayName("a fresh form admits plain and ungrouped commodities and refuses illegal ones")
  void aFreshFormAdmitsLegalCommodities() {
    CommodityAdmission admission = new CommodityAdmission(RouteCommodityFilters.DEFAULT);

    assertThat(admission.judge(PLAIN)).isEqualTo(Admission.ADMITTED);
    assertThat(admission.judge(UNGROUPED)).isEqualTo(Admission.ADMITTED);
    assertThat(admission.judge(ILLEGAL)).isEqualTo(Admission.REFUSED);
  }

  @ParameterizedTest
  @EnumSource(CommodityWarning.class)
  @DisplayName("each warning keeps a commodity out until warning commodities are allowed")
  void aWarningNeedsItsSwitch(CommodityWarning warning) {
    RouteCommodity commodity = commodity(Set.of(GROUP), false, Set.of(warning));

    assertThat(new CommodityAdmission(RouteCommodityFilters.DEFAULT).judge(commodity))
        .isEqualTo(Admission.REFUSED);
    assertThat(admission(Set.of(), Set.of(), Set.of(), false, true).judge(commodity))
        .isEqualTo(Admission.ADMITTED);
    assertThat(admission(Set.of(), Set.of(), Set.of(), true, false).judge(commodity))
        .isEqualTo(Admission.REFUSED);
  }

  @Test
  @DisplayName("the illegal switch admits illegal commodities")
  void theIllegalSwitchAdmitsIllegalCommodities() {
    assertThat(admission(Set.of(), Set.of(), Set.of(), true, false).judge(ILLEGAL))
        .isEqualTo(Admission.ADMITTED);
  }

  @Test
  @DisplayName("a chosen group takes its subgroups and leaves others and ungrouped ones out")
  void aCategoryIncludesItsSubgroups() {
    CommodityAdmission byRoot = admission(Set.of(ROOT), Set.of(), Set.of(), false, false);

    assertThat(byRoot.judge(PLAIN)).isEqualTo(Admission.ADMITTED);
    assertThat(byRoot.judge(UNGROUPED)).isEqualTo(Admission.REFUSED);
    assertThat(byRoot.judge(commodity(Set.of(UUID.randomUUID()), false, Set.of())))
        .isEqualTo(Admission.REFUSED);
  }

  @Test
  @DisplayName(
      "only the listed commodities enter, marked where another setting speaks against them")
  void theIncludeListBeatsTheOtherSettings() {
    RouteCommodity warning = commodity(Set.of(GROUP), false, Set.of(CommodityWarning.EXPLOSIVE));
    CommodityAdmission listed =
        admission(
            Set.of(ROOT),
            Set.of(PLAIN.id(), UNGROUPED.id(), ILLEGAL.id(), warning.id()),
            Set.of(),
            false,
            false);

    assertThat(listed.judge(PLAIN)).isEqualTo(Admission.ADMITTED);
    assertThat(listed.judge(UNGROUPED)).isEqualTo(Admission.ADMITTED_MARKED);
    assertThat(listed.judge(ILLEGAL)).isEqualTo(Admission.ADMITTED_MARKED);
    assertThat(listed.judge(warning)).isEqualTo(Admission.ADMITTED_MARKED);
    assertThat(listed.judge(commodity(Set.of(ROOT), false, Set.of()))).isEqualTo(Admission.REFUSED);
  }

  @Test
  @DisplayName("an excluded commodity never enters, even when it is listed")
  void anExclusionBeatsEverything() {
    Set<UUID> id = Set.of(PLAIN.id());

    assertThat(admission(Set.of(), id, id, true, true).judge(PLAIN).isAdmitted()).isFalse();
  }

  private static CommodityAdmission admission(
      Set<UUID> categories,
      Set<UUID> included,
      Set<UUID> excluded,
      boolean illegal,
      boolean warning) {
    return new CommodityAdmission(
        new RouteCommodityFilters(categories, included, excluded, illegal, warning, 0));
  }

  private static RouteCommodity commodity(
      Set<UUID> groups, boolean illegal, Set<CommodityWarning> warnings) {
    return new RouteCommodity(UUID.randomUUID(), groups, illegal, warnings);
  }
}
