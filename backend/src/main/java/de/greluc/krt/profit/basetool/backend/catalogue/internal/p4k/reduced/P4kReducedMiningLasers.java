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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kMiningLaser;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Reads the mining laser component of each item from {@code configurations.miningLasers}, the
 * mining lasers p4kx selects on exported items (REQ-P4K-105). An item with several components takes
 * the one with the lowest {@code componentOrdinal}. Only a cell whose state is {@code absent} or
 * {@code null} states no value; a field the row lacks cannot be read, like any other value outside
 * the contract.
 */
final class P4kReducedMiningLasers {

  /** The dataset this part reads. */
  static final String LASERS = "configurations.miningLasers";

  /** The selection p4kx gives the lasers: every laser on an exported item. */
  static final String SELECTION = "miningLaserItems";

  /** The only modifier kind the import reads; its value is a change in percent. */
  private static final String MULTIPLICATIVE = "FloatModifierMultiplicative";

  /** The field holding the laser's modifiers. */
  private static final String MODIFIERS = "miningLaserModifiers";

  /** The field holding the laser's ore filter. */
  private static final String FILTER = "filterParams";

  /** The field holding the share of full power the laser can be throttled down to. */
  private static final String THROTTLE_MINIMUM = "throttleMinimum";

  /** The first component of each owner, by owner GUID. */
  private final Map<String, Component> components = new HashMap<>();

  /**
   * Takes one laser row; of several rows of one owner, the lowest component ordinal is kept and the
   * first of equal ones.
   *
   * @param row the row
   */
  void accept(@NotNull JsonNode row) {
    String owner = P4kReducedCells.text(row.get("ownerGuid"));
    if (owner == null) {
      return;
    }
    Integer ordinal = P4kReducedCells.integer(row.get("componentOrdinal"));
    Component next = new Component(ordinal == null ? Integer.MAX_VALUE : ordinal, read(row));
    components.merge(
        owner, next, (kept, offered) -> offered.ordinal() < kept.ordinal() ? offered : kept);
  }

  /**
   * Returns the values of an item's mining laser.
   *
   * @param guid the item GUID
   * @return the values of its first component, or {@code null} when the catalogue lists no laser of
   *     the item
   */
  @Nullable
  P4kMiningLaser laser(@NotNull String guid) {
    Component component = components.get(guid);
    return component == null ? null : component.laser();
  }

  /**
   * Reads the values of one laser row.
   *
   * @param row the row
   * @return the values, with the paths of the stated fields the import cannot read
   */
  @NotNull
  static P4kMiningLaser read(@NotNull JsonNode row) {
    Fields fields = new Fields(row);
    Double throttleMinimum = fields.share(THROTTLE_MINIMUM);
    Double instability = fields.modifier(MODIFIERS, "laserInstability");
    Double windowSize = fields.modifier(MODIFIERS, "optimalChargeWindowSizeModifier");
    Double windowRate = fields.modifier(MODIFIERS, "optimalChargeWindowRateModifier");
    Double resistance = fields.modifier(MODIFIERS, "resistanceModifier");
    Double shatterDamage = fields.modifier(MODIFIERS, "shatterdamageModifier");
    Double clusterFactor = fields.modifier(MODIFIERS, "clusterFactorModifier");
    Double catastrophicRate = fields.modifier(MODIFIERS, "catastrophicChargeWindowRateModifier");
    Double inertFilter = fields.modifier(FILTER, "filterModifier");
    return new P4kMiningLaser(
        throttleMinimum,
        instability,
        windowSize,
        windowRate,
        resistance,
        shatterDamage,
        clusterFactor,
        catastrophicRate,
        inertFilter,
        fields.origin,
        Set.copyOf(fields.unreadable));
  }

  /**
   * The component of an owner that stands for it.
   *
   * @param ordinal the component's ordinal, {@link Integer#MAX_VALUE} when unreadable
   * @param laser the component's values
   */
  private record Component(int ordinal, @NotNull P4kMiningLaser laser) {}

  /** Reads the fields of one row, gathering their origin and the fields it cannot read. */
  private static final class Fields {

    /** The row. */
    private final JsonNode row;

    /** The strictest origin of the cells read so far. */
    private P4kValueOrigin origin = P4kValueOrigin.UNENCRYPTED;

    /** The paths of the stated fields that could not be read. */
    private final Set<String> unreadable = new HashSet<>();

    /**
     * Binds the reader to a row.
     *
     * @param row the row
     */
    private Fields(@NotNull JsonNode row) {
      this.row = row;
    }

    /**
     * Reads a share from 0 to 1.
     *
     * @param field the field
     * @return the share, or {@code null} when the field states none or cannot be read
     */
    @Nullable
    private Double share(@NotNull String field) {
      JsonNode cell = row.get(field);
      if (P4kReducedCells.isUnstated(cell)) {
        return null;
      }
      Double share = P4kReducedCells.number(cell);
      if (share == null || share < 0 || share > 1) {
        unreadable.add(field);
        return null;
      }
      origin = origin.and(P4kReducedCells.strictest(cell));
      return share;
    }

    /**
     * Reads a multiplicative modifier of a group; another modifier kind and a value that is no
     * finite number cannot be read.
     *
     * @param group the field holding the modifier
     * @param field the modifier's field in the group
     * @return the change in percent, or {@code null} when the modifier is not stated or cannot be
     *     read
     */
    @Nullable
    private Double modifier(@NotNull String group, @NotNull String field) {
      JsonNode container = row.get(group);
      if (P4kReducedCells.isUnstated(container)) {
        return null;
      }
      JsonNode values = P4kReducedCells.value(container);
      if (!values.isObject()) {
        unreadable.add(group);
        return null;
      }
      JsonNode modifier = values.get(field);
      if (P4kReducedCells.isUnstated(modifier)) {
        return null;
      }
      JsonNode kind = P4kReducedCells.child(modifier, "sourceType");
      JsonNode amount = P4kReducedCells.child(modifier, "value");
      Double percent = P4kReducedCells.number(amount);
      if (!MULTIPLICATIVE.equals(P4kReducedCells.text(kind)) || percent == null) {
        unreadable.add(group + "." + field);
        return null;
      }
      origin =
          origin
              .and(P4kReducedCells.origin(container))
              .and(P4kReducedCells.origin(modifier))
              .and(P4kReducedCells.strictest(kind))
              .and(P4kReducedCells.strictest(amount));
      return percent;
    }
  }
}
