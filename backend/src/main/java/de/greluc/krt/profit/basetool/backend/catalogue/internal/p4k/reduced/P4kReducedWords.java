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

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The words p4kx tells the variants of a value apart by. Another word is a variant nobody knows, so
 * the import cannot tell what it says (REQ-P4K-003).
 */
final class P4kReducedWords {

  /** The kinds of a weapon's action node. */
  @Unmodifiable
  static final Set<String> ACTIONS =
      Set.of(
          "single",
          "rapid",
          "burst",
          "beam",
          "tractorBeam",
          "mining",
          "gatheringBeam",
          "healingBeam",
          "salvageRepair",
          "aim",
          "sequence",
          "parallel",
          "conditional",
          "dynamicConditional",
          "toggle",
          "charged",
          "wrapped",
          "authored");

  /** The kinds of a beam's damage. */
  @Unmodifiable
  static final Set<String> BEAM_DAMAGES = Set.of("base", "channels", "parameters", "authored");

  /** The kinds of a vehicle armour's damage multiplier. */
  @Unmodifiable static final Set<String> DAMAGES = Set.of("base", "info", "parameters");

  /** The kinds of an attachable effect. */
  @Unmodifiable
  static final Set<String> EFFECTS =
      Set.of(
          "miningLaser", "mineableRock", "miningFilter", "weapon", "itemPortTraversal", "authored");

  /** The magazines an ammunition selection feeds. */
  @Unmodifiable static final Set<String> MAGAZINES = Set.of("primary", "secondary");

  /** The kinds of a resource component's delta. */
  @Unmodifiable
  static final Set<String> DELTAS =
      Set.of("consumption", "generation", "conversion", "storage", "networkReflection");

  /** The resources of the resource network. */
  @Unmodifiable
  static final Set<String> RESOURCES =
      Set.of("Power", "Coolant", "Fuel", "QuantumFuel", "Shield", "LifeSupport", "CPU");

  /** The kinds of a resource amount; {@code base} states none. */
  @Unmodifiable
  static final Set<String> AMOUNTS =
      Stream.concat(
              Stream.of("base"),
              Arrays.stream(P4kReducedFlowUnit.values()).map(P4kReducedFlowUnit::getKind))
          .collect(Collectors.toUnmodifiableSet());

  /** The kinds of an explosive other than a missile, of which the import stores nothing. */
  @Unmodifiable static final Set<String> OTHER_EXPLOSIVES = Set.of("bomb");

  /** The kinds of a mount's configuration that hold no cargo grid. */
  @Unmodifiable static final Set<String> GRIDLESS_MOUNTS = Set.of("inventory");

  /** The kinds of a tagged link that say themselves that they lead to no record. */
  @Unmodifiable static final Set<String> UNLINKED = Set.of("authored");

  /** Non-instantiable holder of constants. */
  private P4kReducedWords() {}
}
