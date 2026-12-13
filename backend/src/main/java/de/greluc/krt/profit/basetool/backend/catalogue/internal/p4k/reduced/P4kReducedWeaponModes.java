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

import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponAmmunitionRole;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Builds a weapon's base values per fire mode and ammunition from {@code
 * projections.weaponCombatBases} (REQ-P4K-030, ADR-0448). Only a row of model {@code nominalBullet}
 * carries values. A mode lists one entry per ammunition its rows fire, the primary one first;
 * identical rows of one ammunition are one entry, and those of a parallel mode fire together, so
 * their projectiles add up. A charged mode, whose rows describe the uncharged shot, and a mode
 * without such a row list one entry without values; a weapon none of whose modes states a value
 * lists none.
 */
final class P4kReducedWeaponModes {

  /** The model of a combat base that carries values. */
  private static final String NOMINAL_BULLET = "nominalBullet";

  /** The ammunition selection that declares the weapon's primary ammunition. */
  private static final String DECLARED_PRIMARY = "declaredPrimary";

  /** The ammunition roles a selection names. */
  private static final Map<String, WeaponAmmunitionRole> ROLES =
      Map.of("primary", WeaponAmmunitionRole.PRIMARY, "secondary", WeaponAmmunitionRole.SECONDARY);

  /** The six damage channels of one projectile. */
  private static final List<String> CHANNELS =
      List.of("physical", "energy", "distortion", "thermal", "biochemical", "stun");

  /** Orders entries of one mode by role: primary, secondary, then without a role. */
  private static final Comparator<Entry> BY_ROLE =
      Comparator.comparing(Entry::role, Comparator.nullsLast(Comparator.naturalOrder()));

  private final Map<String, List<Base>> bases = new HashMap<>();
  private final Map<String, Map<String, WeaponAmmunitionRole>> roles = new HashMap<>();

  /**
   * The values of one combat base row of model {@code nominalBullet}.
   *
   * @param modeIndex the fire mode's slot
   * @param action the source ordinal of the action the row describes, or {@code null}
   * @param ammunition the record index of the ammunition, or {@code null}
   * @param values the row's values
   */
  private record Base(
      int modeIndex, @Nullable String action, @Nullable Long ammunition, @NotNull Values values) {}

  /**
   * The values of one entry.
   *
   * @param pellets the projectiles per discharge, or {@code null}
   * @param damagePerPellet the damage of one projectile, or {@code null}
   * @param fireRate the discharges per minute, or {@code null}
   */
  private record Values(
      @Nullable Integer pellets, @Nullable Double damagePerPellet, @Nullable Double fireRate) {

    /** The values of a mode the catalogue states none for. */
    private static final Values NONE = new Values(null, null, null);
  }

  /**
   * One entry of a mode before its position is known.
   *
   * @param role the ammunition's role, or {@code null}
   * @param values the values
   */
  private record Entry(@Nullable WeaponAmmunitionRole role, @NotNull Values values) {}

  /**
   * Takes one row of {@code projections.weaponCombatBases}; a row of another model than {@code
   * nominalBullet} or without a mode is dropped.
   *
   * @param owner the weapon's GUID
   * @param row the row
   */
  void acceptBase(@NotNull String owner, @NotNull JsonNode row) {
    Integer modeIndex = P4kReducedCells.integer(row.get("modeIndex"));
    JsonNode model = P4kReducedCells.value(row.get("model"));
    if (modeIndex == null || !NOMINAL_BULLET.equals(P4kReducedCells.text(model.get("type")))) {
      return;
    }
    bases
        .computeIfAbsent(owner, _ -> new ArrayList<>())
        .add(
            new Base(
                modeIndex,
                P4kReducedCells.text(row.get("actionSourceValueOrdinal")),
                P4kReducedCells.whole(row.get("ammunitionRecordIndex")),
                values(P4kReducedCells.value(model.get("values")))));
  }

  /**
   * Takes the role of one row of {@code projections.weaponProjectileAmmoSelections}; the first row
   * of an action counts.
   *
   * @param owner the weapon's GUID
   * @param row the row
   */
  void acceptSelection(@NotNull String owner, @NotNull JsonNode row) {
    String action = P4kReducedCells.text(row.get("actionSourceValueOrdinal"));
    JsonNode selection = P4kReducedCells.value(row.get("selection"));
    String stated = P4kReducedCells.text(selection.get("role"));
    WeaponAmmunitionRole role =
        DECLARED_PRIMARY.equals(P4kReducedCells.text(selection.get("type")))
            ? WeaponAmmunitionRole.PRIMARY
            : stated == null ? null : ROLES.get(stated);
    if (action != null && role != null) {
      roles.computeIfAbsent(owner, _ -> new HashMap<>()).putIfAbsent(action, role);
    }
  }

  /**
   * Builds the entries of one weapon.
   *
   * @param guid the weapon's GUID
   * @param modeKinds the kind of each of the weapon's fire-mode slots, by slot
   * @return the entries in list order, or {@code null} when no mode states a value
   */
  @Nullable
  List<P4kItemStats.FireMode> build(
      @NotNull String guid, @NotNull List<WeaponFireModeKind> modeKinds) {
    List<Base> rows = bases.getOrDefault(guid, List.of());
    Map<String, WeaponAmmunitionRole> actionRoles = roles.getOrDefault(guid, Map.of());
    List<P4kItemStats.FireMode> out = new ArrayList<>();
    boolean stated = false;
    for (int mode = 0; mode < modeKinds.size(); mode++) {
      WeaponFireModeKind kind = modeKinds.get(mode);
      for (Entry entry : entries(kind, of(rows, mode), actionRoles)) {
        Values values = entry.values();
        stated |= !Values.NONE.equals(values);
        out.add(
            new P4kItemStats.FireMode(
                mode,
                kind,
                entry.role(),
                values.pellets(),
                values.damagePerPellet(),
                values.fireRate()));
      }
    }
    return stated ? List.copyOf(out) : null;
  }

  /**
   * Builds the entries of one mode.
   *
   * @param kind the mode's kind
   * @param rows the mode's rows in stored order
   * @param actionRoles the ammunition role of each of the weapon's actions
   * @return the entries, at least one
   */
  @NotNull
  private static List<Entry> entries(
      @NotNull WeaponFireModeKind kind,
      @NotNull List<Base> rows,
      @NotNull Map<String, WeaponAmmunitionRole> actionRoles) {
    if (kind == WeaponFireModeKind.CHARGED || rows.isEmpty()) {
      return List.of(new Entry(null, Values.NONE));
    }
    Map<Long, List<Base>> byAmmunition = new LinkedHashMap<>();
    rows.forEach(
        row -> byAmmunition.computeIfAbsent(row.ammunition(), _ -> new ArrayList<>()).add(row));
    List<Entry> out = new ArrayList<>();
    for (List<Base> group : byAmmunition.values()) {
      WeaponAmmunitionRole role =
          group.stream()
              .map(row -> row.action() == null ? null : actionRoles.get(row.action()))
              .filter(Objects::nonNull)
              .findFirst()
              .orElse(null);
      Set<Values> distinct = new LinkedHashSet<>();
      group.forEach(row -> distinct.add(row.values()));
      if (kind == WeaponFireModeKind.PARALLEL && distinct.size() == 1) {
        out.add(new Entry(role, together(group)));
      } else {
        distinct.forEach(values -> out.add(new Entry(role, values)));
      }
    }
    out.sort(BY_ROLE);
    return out;
  }

  /**
   * The values of identical rows fired together: their projectiles add up.
   *
   * @param group the rows, all with the same values
   * @return the values with the summed projectile count, {@code null} when a row states none
   */
  @NotNull
  private static Values together(@NotNull List<Base> group) {
    Values one = group.getFirst().values();
    Integer pellets = one.pellets() == null ? null : one.pellets() * group.size();
    return new Values(pellets, one.damagePerPellet(), one.fireRate());
  }

  /**
   * Selects the rows of one mode.
   *
   * @param rows the weapon's rows
   * @param mode the mode's slot
   * @return the mode's rows in stored order
   */
  @NotNull
  private static List<Base> of(@NotNull List<Base> rows, int mode) {
    return rows.stream().filter(row -> row.modeIndex() == mode).toList();
  }

  /**
   * Reads the values of a {@code nominalBullet} model.
   *
   * @param values the model's {@code values}
   * @return the values; a value that is absent, not positive or not finite is {@code null}
   */
  @NotNull
  private static Values values(@NotNull JsonNode values) {
    Integer pellets = P4kReducedCells.integer(values.get("projectilesPerDischarge"));
    return new Values(
        pellets == null || pellets <= 0 ? null : pellets,
        damagePerPellet(values),
        positive(P4kReducedCells.number(values.get("fireRateRpm"))));
  }

  /**
   * Reads the damage of one projectile: its stated damage types summed, times the launcher's damage
   * multiplier.
   *
   * @param values the model's {@code values}
   * @return the damage, or {@code null} when no type or no multiplier is stated, or it is not
   *     positive
   */
  @Nullable
  private static Double damagePerPellet(@NotNull JsonNode values) {
    Double multiplier = P4kReducedCells.number(values.get("launcherDamageMultiplier"));
    JsonNode perProjectile =
        P4kReducedCells.field(P4kReducedCells.value(values.get("damage")), "perProjectile");
    if (multiplier == null || !perProjectile.isObject()) {
      return null;
    }
    double sum = 0;
    boolean stated = false;
    for (String channel : CHANNELS) {
      Double amount = P4kReducedCells.number(perProjectile.get(channel));
      if (amount != null) {
        sum += amount;
        stated = true;
      }
    }
    return stated ? positive(sum * multiplier) : null;
  }

  /**
   * Keeps a positive value.
   *
   * @param value the value, or {@code null}
   * @return the value, or {@code null} when it is absent or not positive
   */
  @Nullable
  private static Double positive(@Nullable Double value) {
    return value == null || value <= 0 ? null : value;
  }
}
