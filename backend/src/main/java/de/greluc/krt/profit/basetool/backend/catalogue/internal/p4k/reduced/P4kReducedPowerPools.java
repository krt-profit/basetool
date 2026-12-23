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

import de.greluc.krt.profit.basetool.backend.catalogue.api.PowerPool;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PowerPoolKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipPowerPools;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kComponentValue;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/** Reads the power pools of the ships from their resource networks (REQ-P4K-119). */
final class P4kReducedPowerPools {

  /** The dataset this part reads. */
  static final String NETWORKS = "declarations.resourceNetworkLinks";

  /** The kinds of a pool by the catalogue's source type. */
  private static final Map<String, PowerPoolKind> KINDS =
      Map.of("FixedPowerPool", PowerPoolKind.FIXED, "DynamicPowerPool", PowerPoolKind.DYNAMIC);

  /** The field of a network holding its pools. */
  private static final String POOLS = "resourceNetworkPowerPools";

  /** The field of the pools holding the list. */
  private static final String ITEM_POOLS = "itemPools";

  /** The field of a pool naming its kind. */
  private static final String KIND = "sourceType";

  private final P4kReducedComponents<P4kComponentValue<ShipPowerPools>> networks =
      new P4kReducedComponents<>();

  /**
   * Takes one network of an item or ship.
   *
   * @param row the row
   */
  void accept(@NotNull JsonNode row) {
    networks.accept(row, read(row));
  }

  /**
   * Returns the pools of a ship.
   *
   * @param shipGuid the ship's GUID, or {@code null}
   * @return the pools, or {@code null} when the catalogue lists no network of the ship
   */
  @Nullable
  P4kComponentValue<ShipPowerPools> of(@Nullable String shipGuid) {
    return networks.of(shipGuid);
  }

  @NotNull
  private static P4kComponentValue<ShipPowerPools> read(@NotNull JsonNode row) {
    P4kReducedFields fields = new P4kReducedFields(row);
    Boolean maxDefault = fields.flag(POOLS, "maxDefaultDistribution");
    Integer slots = fields.size(POOLS, ITEM_POOLS);
    if (slots == null) {
      return fields.reading(null);
    }
    List<PowerPool> pools = new ArrayList<>(slots);
    for (int slot = 0; slot < slots; slot++) {
      PowerPool pool = pool(fields, slot);
      if (pool != null) {
        pools.add(pool);
      }
    }
    return fields.reading(new ShipPowerPools(maxDefault, pools));
  }

  /**
   * Reads the pool of one slot.
   *
   * @param fields the network's fields
   * @param slot the slot
   * @return the pool, or {@code null} for an empty slot and for a pool whose kind or item type
   *     cannot be read
   */
  @Nullable
  private static PowerPool pool(@NotNull P4kReducedFields fields, int slot) {
    String place = String.valueOf(slot);
    String source = fields.text(POOLS, ITEM_POOLS, place, KIND);
    if (source == null) {
      return null;
    }
    PowerPoolKind kind = KINDS.get(source);
    if (kind == null) {
      fields.refuse(POOLS, ITEM_POOLS, place, KIND);
    }
    String itemType = fields.text(POOLS, ITEM_POOLS, place, "itemType");
    Integer poolSize = fields.integer(POOLS, ITEM_POOLS, place, "poolSize");
    Integer maxItemCount = fields.integer(POOLS, ITEM_POOLS, place, "maxItemCount");
    return kind == null || itemType == null
        ? null
        : new PowerPool(slot, kind, itemType, poolSize, maxItemCount);
  }
}
