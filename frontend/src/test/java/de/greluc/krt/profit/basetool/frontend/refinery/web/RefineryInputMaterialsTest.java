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

import de.greluc.krt.profit.basetool.frontend.catalogue.model.MaterialDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryGoodDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * The goods rows' input materials keep each stored input, hidden or missing from the catalogue, and
 * take its visibility from the order (REQ-REFINERY-030).
 */
class RefineryInputMaterialsTest {

  /** A stored input the visible catalogue omits is added under its id. */
  @Test
  void addsAStoredInputTheCatalogueOmits() {
    MaterialDto listed = material(UUID.randomUUID(), "Listed Ore", true);
    MaterialDto hidden = material(UUID.randomUUID(), "Hidden Ore", false);

    var byId = RefineryInputMaterials.byId(List.of(listed), order(hidden));

    assertThat(byId).containsEntry(listed.id(), listed).containsEntry(hidden.id(), hidden);
  }

  /** The order's copy of a stored input replaces a stale catalogue entry. */
  @Test
  void theOrdersCopyReplacesTheCatalogueEntry() {
    UUID id = UUID.randomUUID();
    MaterialDto cached = material(id, "Ore", true);
    MaterialDto stored = material(id, "Ore", false);

    var byId = RefineryInputMaterials.byId(List.of(cached), order(stored));

    assertThat(byId).hasSize(1).containsEntry(id, stored);
  }

  /** Without an order, or with a good lacking its input, the catalogue alone is keyed. */
  @Test
  void keysTheCatalogueAloneWithoutAStoredInput() {
    MaterialDto listed = material(UUID.randomUUID(), "Listed Ore", true);

    assertThat(RefineryInputMaterials.byId(List.of(listed), null)).containsOnlyKeys(listed.id());
    assertThat(RefineryInputMaterials.byId(List.of(listed), order(null)))
        .containsOnlyKeys(listed.id());
  }

  /**
   * A material of the given visibility.
   *
   * @param id the material id
   * @param name the material name
   * @param visible whether the catalogue lists it
   * @return the material
   */
  private static @NotNull MaterialDto material(
      @NotNull UUID id, @NotNull String name, boolean visible) {
    return new MaterialDto(
        id, name, "RAW", "SCU", null, null, null, null, null, null, true, null, null, visible, 1L);
  }

  /**
   * An order with one good refining the given input.
   *
   * @param input the good's input material, or {@code null}
   * @return the order
   */
  private static @NotNull RefineryOrderDto order(@Nullable MaterialDto input) {
    List<RefineryGoodDto> goods = new ArrayList<>();
    goods.add(new RefineryGoodDto(UUID.randomUUID(), input, 100, null, 29, 500, null));
    return new RefineryOrderDto(
        UUID.randomUUID(),
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        goods,
        RefineryOrderStatus.COMPLETED,
        null,
        1L,
        null,
        null,
        null,
        null);
  }
}
