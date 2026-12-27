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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedItemStats.Paths;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Tells whether the entries {@link P4kReducedWeaponModes} builds of a weapon stand at their places
 * (REQ-P4K-092): a row it cannot assign, a role it cannot read or a value that decides whether two
 * rows are one entry leaves the number, the order and the keys of the weapon's entries uncertain. A
 * value of a single entry that cannot be read does not.
 */
final class P4kReducedWeaponPlaces {

  /** The path of the combat bases in the evidence. */
  private static final String BASES = "weaponCombatBases";

  /** The name of the ammunition selections in a path. */
  private static final String SELECTIONS = "weaponProjectileAmmoSelections";

  /** The field of an ammunition selection naming the action it belongs to. */
  private static final String ACTION = "actionSourceValueOrdinal";

  /** The field of a combat base holding its fire mode's slot. */
  private static final String MODE_INDEX = "modeIndex";

  /** The field of a combat base holding its model. */
  private static final String MODEL = "model";

  /** The path of the values of a combat base's model. */
  private static final String VALUES = BASES + ".model.values";

  /** The values of a charge that decide which shot its mode fires and whether it states a value. */
  private static final Set<String> CHARGE_KEYS =
      Set.of(VALUES + ".actionSourceValueOrdinal", VALUES + ".maxChargeModifier");

  /** The model of a charged mode's root. */
  private static final String CHARGE = "charge";

  /** The model of a beam mode's row, whose values sit in the weapon's actions. */
  private static final String BEAM = "beam";

  /** The weapons whose entries have no certain place. */
  private final Set<String> unplaced = new HashSet<>();

  /** The keys the rows of a weapon lack, by weapon. */
  private final Map<String, Set<String>> lackingKeys = new HashMap<>();

  /** The weapons with an action cell the catalogue cannot read. */
  private final Set<String> unreadActions = new HashSet<>();

  /** What is known of the combat bases of each ammunition of a weapon's fire mode. */
  private final Map<String, Map<Shot, Rows>> shots = new HashMap<>();

  /**
   * The ammunition of a fire mode.
   *
   * @param modeIndex the fire mode's slot
   * @param ammunition the record index of the ammunition, or {@code null}
   */
  private record Shot(int modeIndex, @Nullable Long ammunition) {}

  /**
   * The combat bases of one {@link Shot}.
   *
   * @param count their number
   * @param unread whether a value of one cannot be read
   * @param beam whether one takes its values from the weapon's actions
   */
  private record Rows(int count, boolean unread, boolean beam) {

    @NotNull
    private Rows and(@NotNull Rows other) {
      return new Rows(count + other.count, unread || other.unread, beam || other.beam);
    }

    private boolean isPlaced(boolean actionsRead) {
      return count == 1 || (!unread && (actionsRead || !beam));
    }
  }

  /**
   * Takes one row of {@code projections.weaponCombatBases}.
   *
   * @param owner the weapon's GUID
   * @param row the row
   */
  void acceptBase(@NotNull String owner, @NotNull JsonNode row) {
    JsonNode modeCell = row.get(MODE_INDEX);
    JsonNode modelCell = row.get(MODEL);
    Integer modeIndex = P4kReducedCells.integer(modeCell);
    String type = P4kReducedCells.text(P4kReducedCells.child(modelCell, "type"));
    if (modeIndex == null) {
      lack(owner, BASES + '.' + MODE_INDEX, modeCell);
    }
    if (type == null) {
      lack(owner, BASES + '.' + MODEL, modelCell);
    }
    Set<String> unread = P4kReducedStatForms.unusable(Paths.COMBAT_BASES, row);
    boolean unreadValue = unread.removeIf(path -> isValue(path, type));
    if (!unread.isEmpty()) {
      unplaced.add(owner);
    }
    if (modeIndex != null) {
      shots
          .computeIfAbsent(owner, _ -> new HashMap<>())
          .merge(
              new Shot(modeIndex, P4kReducedCells.whole(row.get("ammunitionRecordIndex"))),
              new Rows(1, unreadValue, BEAM.equals(type)),
              Rows::and);
    }
  }

  /**
   * Takes one row of {@code projections.weaponProjectileAmmoSelections}, which gives an entry its
   * role.
   *
   * @param owner the weapon's GUID
   * @param row the row
   */
  void acceptSelection(@NotNull String owner, @NotNull JsonNode row) {
    if (!P4kReducedStatForms.unusable(Paths.AMMO_SELECTIONS, row).isEmpty()) {
      unplaced.add(owner);
    }
    if (P4kReducedCells.text(row.get(ACTION)) == null) {
      lack(owner, SELECTIONS + '.' + ACTION, row.get(ACTION));
    }
  }

  /**
   * Takes one row of {@code configurations.weaponActions}, which gives a weapon its fire modes.
   *
   * @param owner the weapon's GUID
   * @param row the row
   */
  void acceptActions(@NotNull String owner, @NotNull JsonNode row) {
    if (!P4kReducedStatForms.unusable(Paths.WEAPON_ACTIONS, row).isEmpty()) {
      unreadActions.add(owner);
    }
    if (!P4kReducedWeaponActions.isPlaced(row)) {
      unplaced.add(owner);
    }
  }

  /**
   * Whether the entries of a weapon stand at their places.
   *
   * @param guid the weapon's GUID
   * @return {@code false} when their number, order or keys are uncertain
   */
  boolean isPlaced(@NotNull String guid) {
    boolean actionsRead = !unreadActions.contains(guid);
    return !unplaced.contains(guid)
        && lackingKeys(guid).isEmpty()
        && shots.getOrDefault(guid, Map.of()).values().stream()
            .allMatch(rows -> rows.isPlaced(actionsRead));
  }

  /**
   * Lists the keys the combat bases and ammunition selections of a weapon lack, which no cell marks
   * as unreadable.
   *
   * @param guid the weapon's GUID
   * @return the paths of the fields
   */
  @NotNull
  Set<String> lackingKeys(@NotNull String guid) {
    return lackingKeys.getOrDefault(guid, Set.of());
  }

  private void lack(@NotNull String owner, @NotNull String path, @Nullable JsonNode cell) {
    if (P4kReducedCells.gap(cell) != P4kGap.UNSTATED) {
      lackingKeys.computeIfAbsent(owner, _ -> new HashSet<>()).add(path);
    }
  }

  private static boolean isValue(@NotNull String path, @Nullable String type) {
    return P4kReducedCells.isWithin(path, VALUES)
        && (!CHARGE.equals(type)
            || (!path.equals(VALUES)
                && CHARGE_KEYS.stream().noneMatch(key -> P4kReducedCells.isWithin(path, key))));
  }
}
