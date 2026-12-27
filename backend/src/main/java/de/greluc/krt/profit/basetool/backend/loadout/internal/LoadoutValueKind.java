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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.NominalProjectile;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceFlowUnit;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The values of the calculator a member can report as wrong (REQ-LCALC-009); its name is stored.
 */
public enum LoadoutValueKind {

  /** The damage of one discharge. */
  ALPHA,

  /** The damage per second in continuous fire. */
  NOMINAL_DPS,

  /** The damage per second of the beam weapons. */
  BEAM_DPS,

  /** The damage of the missiles, torpedoes and bombs. */
  MISSILES,

  /** The installed shield capacity. */
  SHIELD_CAPACITY,

  /** The health of the hull. */
  HULL_HEALTH,

  /** The power generated. */
  POWER_GENERATED,

  /** The power drawn. */
  POWER_DRAWN,

  /** The coolant generated. */
  COOLING_GENERATED,

  /** The coolant drawn. */
  COOLING_DRAWN,

  /** The capacity of the normal cargo hold. */
  CARGO;

  /**
   * Reads the value.
   *
   * @param values the calculator's values
   * @return the number, or {@code null} when the calculator states none
   */
  @Nullable
  Double of(@NotNull LoadoutValuesDto values) {
    return switch (this) {
      case ALPHA -> total(values.damage().alpha());
      case NOMINAL_DPS -> total(values.damage().nominalDps());
      case BEAM_DPS -> plain(values.damage().beamDps());
      case MISSILES -> total(values.damage().missiles());
      case SHIELD_CAPACITY -> plain(values.defence().shieldCapacity());
      case HULL_HEALTH -> values.defence().hullHealth();
      case POWER_GENERATED -> flow(values.resources().power().generated());
      case POWER_DRAWN -> flow(values.resources().power().drawn());
      case COOLING_GENERATED -> flow(values.resources().cooling().generated());
      case COOLING_DRAWN -> flow(values.resources().cooling().drawn());
      case CARGO -> plain(values.resources().cargo());
    };
  }

  private static @Nullable Double total(@Nullable LoadoutSumDto<NominalProjectile.Channels> sum) {
    NominalProjectile.Channels channels = sum == null ? null : sum.value();
    return channels == null ? null : channels.total();
  }

  private static @Nullable Double plain(@Nullable LoadoutSumDto<Double> sum) {
    return sum == null ? null : sum.value();
  }

  /** Amounts in several units have no one number to compare. */
  private static @Nullable Double flow(@Nullable LoadoutSumDto<Map<ResourceFlowUnit, Double>> sum) {
    Map<ResourceFlowUnit, Double> amounts = sum == null ? null : sum.value();
    return amounts == null || amounts.size() != 1 ? null : amounts.values().iterator().next();
  }
}
