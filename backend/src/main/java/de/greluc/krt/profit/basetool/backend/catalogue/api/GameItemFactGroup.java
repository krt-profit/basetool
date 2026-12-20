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

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** The item component an item fact describes (REQ-P4K-111). */
public enum GameItemFactGroup {
  /** A shield generator, from {@code configurations.shieldGenerators}. */
  SHIELD,
  /** A quantum drive, from {@code configurations.quantumDrives}. */
  QUANTUM_DRIVE,
  /** A suit armour, from the damage resistance macro its {@code configurations.suitArmor} links. */
  SUIT_ARMOR,
  /** A component's resource draws and power ranges, from its resource component row. */
  RESOURCE_FLOWS,
  /** A vehicle armour, from {@code configurations.vehicleArmor}. */
  VEHICLE_ARMOR;

  /**
   * Lists the facts of this group.
   *
   * @return every {@link GameItemFact} whose group is this one
   */
  @NotNull
  @Unmodifiable
  public Set<GameItemFact> facts() {
    return Arrays.stream(GameItemFact.values())
        .filter(fact -> fact.getGroup() == this)
        .collect(Collectors.toUnmodifiableSet());
  }
}
