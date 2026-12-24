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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kRecordCorrections;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the catalogue says about a weapon's fire modes (REQ-P4K-030).
 *
 * @param modes the modes in list order, {@code null} when the stored list stays as it is
 * @param origin the origin of the item's stats, or {@code null} for a list the catalogue does not
 *     confirm (REQ-P4K-085)
 * @param vanished how many stored modes the list lacks without a correction having removed them
 */
record P4kFireModeReading(
    @Nullable @Unmodifiable List<P4kItemStats.FireMode> modes,
    @Nullable P4kValueOrigin origin,
    int vanished) {

  /** The stored list stays: the catalogue cannot tell it. */
  private static final P4kFireModeReading UNKNOWN = new P4kFireModeReading(null, null, 0);

  /**
   * Reads the fire modes of an item. A list the stats leave unstated is the stored one with the
   * corrections of its entries, or stays without any.
   *
   * @param stats the item's corrected stats, or {@code null} when the catalogue states none
   * @param corrections the corrections the run laid over the item
   * @param stored the stored modes
   * @return the reading
   */
  @NotNull
  static P4kFireModeReading read(
      @Nullable P4kItemStats stats,
      @NotNull P4kRecordCorrections corrections,
      @NotNull List<GameItemWeaponMode> stored) {
    List<P4kItemStats.FireMode> modes = P4kItemStatExtractor.fireModes(stats);
    List<P4kItemStats.FireMode> current = GameItemWeaponModeWriter.modes(stored);
    boolean corrected = corrections.reach(P4kItemStatPlaces.FIRE_MODES);
    if (P4kItemStatExtractor.fireModesUnstated(stats)) {
      return corrected
          ? new P4kFireModeReading(
              corrections.settle(
                  P4kItemStatPlaces.FIRE_MODES,
                  modes,
                  current,
                  P4kItemStats.FireMode.class,
                  P4kFireModeReading::key),
              null,
              0)
          : UNKNOWN;
    }
    return new P4kFireModeReading(
        modes,
        stats == null ? P4kValueOrigin.ENCRYPTED : stats.origin(),
        corrected ? 0 : vanished(current, modes));
  }

  /**
   * Tells whether the run writes the list.
   *
   * @param removes whether the run removes the modes the catalogue no longer lists
   * @return {@code false} when the stored list stays as it is
   */
  boolean isWritten(boolean removes) {
    return modes != null && (removes || vanished == 0);
  }

  private static int vanished(
      @NotNull List<P4kItemStats.FireMode> stored, @NotNull List<P4kItemStats.FireMode> modes) {
    List<List<Object>> listed =
        new ArrayList<>(modes.stream().map(P4kFireModeReading::key).toList());
    return (int) stored.stream().filter(mode -> !listed.remove(key(mode))).count();
  }

  /**
   * Returns what tells the entries of a fire-mode list apart.
   *
   * @param mode the entry
   * @return its fire mode index and ammunition role
   */
  @NotNull
  private static List<Object> key(@NotNull P4kItemStats.FireMode mode) {
    return Arrays.asList(mode.modeIndex(), mode.ammunitionRole());
  }
}
