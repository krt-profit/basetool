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

package de.greluc.krt.profit.basetool.backend.refinery.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The goods of a refinery order change only through its mutators, and an update carries its goods
 * as a copy that stays absent when none are supplied.
 */
class RefineryOrderGoodsTest {

  @Test
  void theGoodsView_refusesWrites() {
    RefineryOrder order = new RefineryOrder();

    Set<RefineryGood> goods = order.getGoods();
    RefineryGood good = new RefineryGood();

    assertThrows(UnsupportedOperationException.class, () -> goods.add(good));
    assertThrows(UnsupportedOperationException.class, goods::clear);
  }

  @Test
  void addGood_attachesTheGoodToTheOrder() {
    RefineryOrder order = new RefineryOrder();
    RefineryGood good = new RefineryGood();

    order.addGood(good);

    assertEquals(Set.of(good), order.getGoods());
    assertSame(order, good.getRefineryOrder());
  }

  @Test
  void removeGoodsIf_removesOnlyTheMatchingGoods() {
    RefineryOrder order = new RefineryOrder();
    RefineryGood kept = good(10);
    RefineryGood removed = good(20);
    order.addGood(kept);
    order.addGood(removed);

    assertTrue(order.removeGoodsIf(good -> good.getInputQuantity() == 20));
    assertFalse(order.removeGoodsIf(good -> good.getInputQuantity() == 30));
    assertEquals(Set.of(kept), order.getGoods());
  }

  @Test
  void anUpdate_holdsACopyOfItsGoods() {
    RefineryGood good = good(10);
    List<RefineryGood> source = new ArrayList<>(List.of(good));

    RefineryOrderUpdate update = RefineryOrderUpdate.builder().goods(source).build();

    assertNotSame(source, update.goods());
    assertEquals(List.of(good), update.goods());
  }

  @Test
  void anUpdateWithoutGoods_suppliesNone() {
    assertNull(RefineryOrderUpdate.builder().build().goods());
  }

  /**
   * A transient good.
   *
   * @param inputQuantity the input amount
   * @return the good
   */
  private static RefineryGood good(int inputQuantity) {
    RefineryGood good = new RefineryGood();
    good.setInputQuantity(inputQuantity);
    return good;
  }
}
