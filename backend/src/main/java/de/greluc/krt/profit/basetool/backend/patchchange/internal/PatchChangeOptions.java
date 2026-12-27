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

package de.greluc.krt.profit.basetool.backend.patchchange.internal;

import de.greluc.krt.profit.basetool.backend.patchchange.api.PatchKind;
import de.greluc.krt.profit.basetool.backend.patchchange.api.WipeExceptionMode;
import de.greluc.krt.profit.basetool.backend.patchchange.api.WipeGroup;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.EnumSet;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The options of a patch change (REQ-PATCH-002): the patch kind presets them and the admin may
 * change each before the trigger.
 *
 * @param wipeGroups the selected wipe groups; a missing set reads as none
 * @param wipeExceptions the single game items and materials kept or wiped beside the groups
 *     (REQ-PATCH-011); a missing set reads as none
 * @param cancelRefineryOrders whether running refinery orders started before the live time end
 * @param currencyWipe whether the currency wipe runs
 * @param homeLocationPrompt whether members are asked for a new home location
 * @param resetReputation whether the faction standings stored before the live time are cleared
 *     (REQ-PATCH-019)
 * @param resetActiveLoadouts whether the active loadout marks set before the live time are cleared
 *     (REQ-LOADOUT-023)
 */
public record PatchChangeOptions(
    @NotNull @Unmodifiable Set<WipeGroup> wipeGroups,
    @NotNull @Unmodifiable @Size(max = PatchChangeOptions.MAX_WIPE_EXCEPTIONS)
        Set<@jakarta.validation.constraints.NotNull @Valid WipeException> wipeExceptions,
    boolean cancelRefineryOrders,
    boolean currencyWipe,
    boolean homeLocationPrompt,
    boolean resetReputation,
    boolean resetActiveLoadouts) {

  /** The most wipe exceptions one patch change carries. */
  public static final int MAX_WIPE_EXCEPTIONS = 100;

  /** Copies the sets, so the options never share a caller's set. */
  public PatchChangeOptions {
    wipeGroups = wipeGroups == null ? Set.of() : Set.copyOf(wipeGroups);
    wipeExceptions = wipeExceptions == null ? Set.of() : Set.copyOf(wipeExceptions);
  }

  /**
   * Builds options without wipe exceptions.
   *
   * @param wipeGroups the selected wipe groups
   * @param cancelRefineryOrders whether running refinery orders end
   * @param currencyWipe whether the currency wipe runs
   * @param homeLocationPrompt whether members are asked for a new home location
   * @param resetReputation whether the standings stored before the live time are cleared
   * @param resetActiveLoadouts whether the active marks set before the live time are cleared
   */
  public PatchChangeOptions(
      @NotNull Set<WipeGroup> wipeGroups,
      boolean cancelRefineryOrders,
      boolean currencyWipe,
      boolean homeLocationPrompt,
      boolean resetReputation,
      boolean resetActiveLoadouts) {
    this(
        wipeGroups,
        Set.of(),
        cancelRefineryOrders,
        currencyWipe,
        homeLocationPrompt,
        resetReputation,
        resetActiveLoadouts);
  }

  /**
   * Returns the options a patch kind presets.
   *
   * @param kind the patch kind
   * @return the preset: a rebuild wipes consumables, a full wipe every group and clears the faction
   *     standings and the active loadouts; both end refinery orders and ask for a home location,
   *     neither wipes the currency; no exceptions
   */
  public static @NotNull PatchChangeOptions presetFor(@NotNull PatchKind kind) {
    return switch (kind) {
      case REBUILD ->
          new PatchChangeOptions(
              EnumSet.of(WipeGroup.CONSUMABLES), true, false, true, false, false);
      case FULL_WIPE ->
          new PatchChangeOptions(EnumSet.allOf(WipeGroup.class), true, false, true, true, true);
    };
  }

  /**
   * Tells whether the options wipe any stock row: a stock wipe group or a wiping exception.
   *
   * @return {@code true} when the stock wipe runs
   */
  public boolean wipesStock() {
    return wipeGroups.stream().anyMatch(WipeGroup::selectsStock)
        || wipeExceptions.stream()
            .anyMatch(exception -> exception.mode() == WipeExceptionMode.WIPE);
  }
}
