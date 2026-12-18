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

import de.greluc.krt.profit.basetool.frontend.catalogue.model.MaterialDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryGoodDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderDto;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The input materials the goods rows of the refinery-order detail form render as their chosen
 * option (REQ-REFINERY-030).
 *
 * <p>The catalogue lists visible materials only, so a good whose stored input was hidden since
 * would render without a choice; the order's own copy of each stored input fills that gap and,
 * being read with the order, also carries its current visibility.
 */
final class RefineryInputMaterials {

  private RefineryInputMaterials() {}

  /**
   * Keys the catalogue by material id and puts each stored good's input material over it.
   *
   * @param catalogue the visible material catalogue
   * @param order the order whose goods' input materials are kept, or {@code null} when none loaded
   * @return a new map of the materials by id; the order's copies replace the catalogue's
   */
  @NotNull
  @Contract("_, _ -> new")
  static Map<UUID, MaterialDto> byId(
      @NotNull List<MaterialDto> catalogue, @Nullable RefineryOrderDto order) {
    Map<UUID, MaterialDto> byId = new LinkedHashMap<>();
    catalogue.forEach(material -> putById(byId, material));
    if (order != null && order.goods() != null) {
      order.goods().stream().map(RefineryGoodDto::inputMaterial).forEach(m -> putById(byId, m));
    }
    return byId;
  }

  /**
   * Puts a material under its id, skipping a missing material or one without an id.
   *
   * @param byId the map to fill
   * @param material the material, or {@code null}
   */
  private static void putById(
      @NotNull Map<UUID, MaterialDto> byId, @Nullable MaterialDto material) {
    if (material != null && material.id() != null) {
      byId.put(material.id(), material);
    }
  }
}
