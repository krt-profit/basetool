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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradingCategoryDto;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** Unit tests of {@link MaterialCategoryTree}: subgroups and the options of the trading filter. */
class MaterialCategoryTreeTest {

  private static final UUID METAL = UUID.randomUUID();
  private static final UUID ALLOY = UUID.randomUUID();
  private static final UUID STEEL = UUID.randomUUID();
  private static final UUID GAS = UUID.randomUUID();
  private static final UUID VICE = UUID.randomUUID();

  private final MaterialCategoryTree tree =
      MaterialCategoryTree.of(
          List.of(
              node(STEEL, "Steel", ALLOY),
              node(VICE, "vice", null),
              node(METAL, "Metal", null),
              node(ALLOY, "Alloy", METAL),
              node(GAS, "Gas", null)));

  @Test
  void aGroupIncludesItsSubgroupsAtEveryDepth() {
    assertThat(tree.withSubgroups(METAL)).containsExactlyInAnyOrder(METAL, ALLOY, STEEL);
    assertThat(tree.withSubgroups(ALLOY)).containsExactlyInAnyOrder(ALLOY, STEEL);
    assertThat(tree.withSubgroups(GAS)).containsExactly(GAS);
  }

  @Test
  void anUnknownGroupIsOnlyItself() {
    UUID unknown = UUID.randomUUID();

    assertThat(tree.withSubgroups(unknown)).containsExactly(unknown);
  }

  @Test
  void theOptionsFollowTheTree_siblingsByNameIgnoringCase() {
    assertThat(tree.options(Set.of(METAL, ALLOY, STEEL, GAS, VICE)))
        .containsExactly(
            new TradingCategoryDto(GAS, "Gas", 0),
            new TradingCategoryDto(METAL, "Metal", 0),
            new TradingCategoryDto(ALLOY, "Alloy", 1),
            new TradingCategoryDto(STEEL, "Steel", 2),
            new TradingCategoryDto(VICE, "vice", 0));
  }

  @Test
  void onlyGroupsWithTradedCommoditiesInThemOrBelowAreOffered() {
    assertThat(tree.options(Set.of(ALLOY)))
        .containsExactly(
            new TradingCategoryDto(METAL, "Metal", 0), new TradingCategoryDto(ALLOY, "Alloy", 1));
    assertThat(tree.options(Set.of())).isEmpty();
  }

  @Test
  void aGroupNoPickerOffersIsLeftOut_andItsSubgroupsMoveUp() {
    MaterialCategoryTree withHidden =
        MaterialCategoryTree.of(
            List.of(
                node(METAL, "Metal", null),
                new MaterialCategoryNode(ALLOY, "Alloy", METAL, false),
                node(STEEL, "Steel", ALLOY)));

    assertThat(withHidden.options(Set.of(ALLOY, STEEL)))
        .containsExactly(
            new TradingCategoryDto(METAL, "Metal", 0), new TradingCategoryDto(STEEL, "Steel", 1));
    assertThat(withHidden.withSubgroups(METAL)).containsExactlyInAnyOrder(METAL, ALLOY, STEEL);
  }

  /**
   * A group the pickers offer.
   *
   * @param id its id
   * @param name its name
   * @param parentId the group above it, or {@code null}
   * @return the node
   */
  private static @NotNull MaterialCategoryNode node(
      @NotNull UUID id, @NotNull String name, @Nullable UUID parentId) {
    return new MaterialCategoryNode(id, name, parentId, true);
  }
}
