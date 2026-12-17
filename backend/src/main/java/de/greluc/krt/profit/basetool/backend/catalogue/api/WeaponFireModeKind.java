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

import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The kind of a weapon's fire mode, read from the action the mode's slot of {@code
 * configurations.weaponActions.fireActions} points at (REQ-P4K-030, ADR-0449).
 */
public enum WeaponFireModeKind {
  /** One discharge per trigger pull. */
  SINGLE,
  /** Automatic fire while the trigger is held. */
  RAPID,
  /** A fixed number of discharges per trigger pull. */
  BURST,
  /** A discharge after a charge; its damage is that of a full charge, its fire rate unstated. */
  CHARGED,
  /** A continuous beam. */
  BEAM,
  /** Child actions fired one after another. */
  SEQUENCE,
  /** Child actions fired together, one discharge holding every child's projectiles. */
  PARALLEL,
  /** One of several child actions, picked by a game condition such as the loaded ammunition. */
  CONDITIONAL,
  /** A beam that salvages or repairs a hull. */
  SALVAGE_REPAIR,
  /** A beam that heals a person. */
  HEALING,
  /** A beam that collects material. */
  GATHERING,
  /** A tractor beam. */
  TRACTOR,
  /** Any other action, such as an authored action. */
  OTHER;

  /** The action kinds of the reduced catalogue that name a kind of their own. */
  private static final Map<String, WeaponFireModeKind> BY_ACTION =
      Map.ofEntries(
          Map.entry("single", SINGLE),
          Map.entry("rapid", RAPID),
          Map.entry("burst", BURST),
          Map.entry("charged", CHARGED),
          Map.entry("beam", BEAM),
          Map.entry("sequence", SEQUENCE),
          Map.entry("parallel", PARALLEL),
          Map.entry("conditional", CONDITIONAL),
          Map.entry("dynamicConditional", CONDITIONAL),
          Map.entry("salvageRepair", SALVAGE_REPAIR),
          Map.entry("healingBeam", HEALING),
          Map.entry("gatheringBeam", GATHERING),
          Map.entry("tractorBeam", TRACTOR));

  /**
   * Resolves the kind of a catalogue action node.
   *
   * @param actionKind the {@code type} of the node's {@code kind}, or {@code null}
   * @return the matching kind, {@link #OTHER} for any other or no action kind
   */
  @NotNull
  public static WeaponFireModeKind ofAction(@Nullable String actionKind) {
    return actionKind == null ? OTHER : BY_ACTION.getOrDefault(actionKind, OTHER);
  }
}
