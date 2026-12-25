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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The values panel of a loadout (REQ-LOADOUT-028).
 *
 * @param groups the values under their headings
 * @param weaponGroups the weapons by who fires them, empty when the pilot fires them all
 * @param parts the values that stay with a part
 * @param powerPools the power pools of the ship
 * @param standIns the slots where the factory part counts in place of an entry that does not hold
 * @param withoutBlueprint the crafted parts that count at their factory values, since their
 *     blueprint is not known
 * @param buildVersion the Build the values are read from, or {@code null} before the first import
 * @param formulaVersion the version of the formulas
 */
public record ValuesView(
    @NotNull @Unmodifiable List<ValueGroup> groups,
    @NotNull @Unmodifiable List<WeaponGroupValues> weaponGroups,
    @NotNull @Unmodifiable List<PartValues> parts,
    @NotNull @Unmodifiable List<PartValueLine> powerPools,
    @NotNull @Unmodifiable List<String> standIns,
    @NotNull @Unmodifiable List<String> withoutBlueprint,
    @Nullable String buildVersion,
    int formulaVersion) {

  /** The values the closed bar of a narrow window shows. */
  private static final List<LoadoutValueKind> IN_BRIEF =
      List.of(LoadoutValueKind.NOMINAL_DPS, LoadoutValueKind.SHIELD_CAPACITY);

  /**
   * Copies the lists.
   *
   * @param groups the values under their headings
   * @param weaponGroups the weapons by who fires them
   * @param parts the values that stay with a part
   * @param powerPools the power pools of the ship
   * @param standIns the slots where the factory part counts
   * @param withoutBlueprint the crafted parts of an unknown blueprint
   * @param buildVersion the Build the values are read from
   * @param formulaVersion the version of the formulas
   */
  public ValuesView {
    groups = List.copyOf(groups);
    weaponGroups = List.copyOf(weaponGroups);
    parts = List.copyOf(parts);
    powerPools = List.copyOf(powerPools);
    standIns = List.copyOf(standIns);
    withoutBlueprint = List.copyOf(withoutBlueprint);
  }

  /**
   * Lists damage and shield for the closed bar.
   *
   * @return those of the two the ship has
   */
  public @NotNull @Unmodifiable List<ValueLine> inBrief() {
    return lines().filter(line -> line.kind() != null && IN_BRIEF.contains(line.kind())).toList();
  }

  /**
   * Lists the values a member can report as wrong.
   *
   * @return the values in the order of the panel
   */
  public @NotNull @Unmodifiable List<ValueLine> reportable() {
    return lines().filter(ValueLine::reportable).toList();
  }

  /**
   * Lists what the values of the parts rest on.
   *
   * @return each assumption once
   */
  public @NotNull @Unmodifiable List<ValueAssumption> partAssumptions() {
    return parts.stream()
        .flatMap(part -> part.lines().stream())
        .map(PartValueLine::assumption)
        .filter(Objects::nonNull)
        .distinct()
        .toList();
  }

  private @NotNull Stream<ValueLine> lines() {
    return groups.stream().flatMap(group -> group.lines().stream());
  }
}
