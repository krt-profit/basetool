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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Of several items covering one, a visible one goes first, then the one the blueprint is linked to,
 * then the one another blueprint is linked to, then the first.
 */
class P4kCoveringItemsTest {

  private final GameItem first = item();
  private final GameItem second = item();
  private final GameItem third = item();

  private final P4kCoveringItems items =
      new P4kCoveringItems(
          List.of(first, second, third).stream()
              .map(item -> P4kSourced.of(item, P4kValueOrigin.UNENCRYPTED))
              .toList());

  @Test
  void withoutALink_theFirstOneCovers() {
    assertThat(picked(List.of(), List.of())).isSameAs(first);
  }

  @Test
  void aLinkedOne_keepsItsPlace_andALinkToAnotherItemDecidesNothing() {
    assertThat(picked(List.of(third), List.of())).isSameAs(third);
    assertThat(picked(List.of(item()), List.of())).isSameAs(first);
  }

  @Test
  void theItemOfAnotherBlueprint_comesAfterTheOwnOne_andBeforeTheFirst() {
    assertThat(items.pick(List.of(), List.of(third, second), _ -> false))
        .extracting(P4kSourced::value)
        .isSameAs(second);
    assertThat(items.pick(List.of(third), List.of(second, third), _ -> false))
        .extracting(P4kSourced::value)
        .isSameAs(third);
  }

  @Test
  void aHiddenOne_stepsBack_alsoWhenItIsLinked() {
    assertThat(picked(List.of(), List.of(first))).isSameAs(second);
    assertThat(picked(List.of(first), List.of(first))).isSameAs(second);
  }

  @Test
  void whenEveryOneIsHidden_theLinkedOneCovers_elseTheFirst() {
    List<GameItem> all = List.of(first, second, third);

    assertThat(picked(List.of(second), all)).isSameAs(second);
    assertThat(picked(List.of(), all)).isSameAs(first);
  }

  @Test
  void anItemNoRowCovers_hasNone() {
    assertThat(P4kCoveringItems.NONE.pick(List.of(first), List.of(), _ -> false)).isNull();
  }

  private GameItem picked(List<GameItem> linked, List<GameItem> hidden) {
    P4kSourced<GameItem> picked = items.pick(linked, List.of(), hidden::contains);
    return picked == null ? null : picked.value();
  }

  private static GameItem item() {
    GameItem item = new GameItem();
    item.setId(UUID.randomUUID());
    return item;
  }
}
