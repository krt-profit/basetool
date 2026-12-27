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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The stored values of an item the loadout calculator shows or adds up (REQ-LCALC-003).
 *
 * @param stats the base values crafting quality can change, by property
 * @param facts the values quality never changes, by fact
 * @param fireModes a weapon's entries per fire mode and ammunition, in list order
 * @param cargoGrid what a cargo grid holds, or {@code null}
 * @param missile what a missile or torpedo deals, or {@code null}
 * @param output what the item generates, or {@code null}
 * @param signature the item's signature, or {@code null}
 * @param flight the limits of a flight controller, or {@code null}
 * @param unstatedDraw the resources it draws without a stated amount, or {@code null} without a
 *     resource component
 * @param pilotControl whether the pilot can fire a turret, or {@code null} when it is not stated
 */
public record LoadoutItemValues(
    @NotNull @Unmodifiable Map<BlueprintStatProperty, Double> stats,
    @NotNull @Unmodifiable Map<GameItemFact, Double> facts,
    @NotNull @Unmodifiable List<WeaponFireMode> fireModes,
    @Nullable CargoGridValues cargoGrid,
    @Nullable MissileValues missile,
    @Nullable ResourceOutputValues output,
    @Nullable SignatureValues signature,
    @Nullable FlightValues flight,
    @Nullable UnstatedDrawValues unstatedDraw,
    @Nullable PilotControlValues pilotControl) {

  /** The values of an item the catalogue states none for. */
  public static final LoadoutItemValues NONE =
      new LoadoutItemValues(
          Map.of(), Map.of(), List.of(), null, null, null, null, null, null, null);

  /**
   * Copies the collections.
   *
   * @param stats the base values
   * @param facts the facts
   * @param fireModes the fire modes
   * @param cargoGrid the cargo grid
   * @param missile the missile
   * @param output what is generated
   * @param signature the signature
   * @param flight the flight limits
   * @param unstatedDraw the resources drawn without a stated amount
   * @param pilotControl who can fire it
   */
  public LoadoutItemValues {
    stats = Map.copyOf(stats);
    facts = Map.copyOf(facts);
    fireModes = List.copyOf(fireModes);
  }
}
