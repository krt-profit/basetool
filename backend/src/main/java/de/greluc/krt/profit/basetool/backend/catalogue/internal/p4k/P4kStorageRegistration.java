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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The player storage the game registers for one starmap object (REQ-P4K-083): its slots in the
 * {@code LandingZoneInventory} records, folded into one set of flags. A flag is {@code true} when
 * any slot states {@code true}, {@code false} when every slot states {@code false}, and {@code
 * null} otherwise.
 *
 * @param slots how many slots register the object, at least one
 * @param visibleToPlayer whether the game lists the storage to the player
 * @param lawful whether the storage is a lawful one
 * @param impoundLocation whether the storage holds impounded goods
 */
public record P4kStorageRegistration(
    int slots,
    @Nullable Boolean visibleToPlayer,
    @Nullable Boolean lawful,
    @Nullable Boolean impoundLocation) {

  /**
   * Builds the registration of one slot.
   *
   * @param visibleToPlayer the slot's {@code visibleToPlayer}, or {@code null}
   * @param lawful the slot's {@code lawful}, or {@code null}
   * @param impoundLocation the slot's {@code impoundLocation}, or {@code null}
   * @return the registration
   */
  @NotNull
  public static P4kStorageRegistration slot(
      @Nullable Boolean visibleToPlayer,
      @Nullable Boolean lawful,
      @Nullable Boolean impoundLocation) {
    return new P4kStorageRegistration(1, visibleToPlayer, lawful, impoundLocation);
  }

  /**
   * Folds another registration of the same object into this one.
   *
   * @param other the other registration
   * @return the registration of both, its slots counted together
   */
  @NotNull
  public P4kStorageRegistration plus(@NotNull P4kStorageRegistration other) {
    return new P4kStorageRegistration(
        slots + other.slots,
        either(visibleToPlayer, other.visibleToPlayer),
        either(lawful, other.lawful),
        either(impoundLocation, other.impoundLocation));
  }

  /**
   * Whether players can use the storage: the game does not hide it from them and it holds no
   * impounded goods (REQ-P4K-086, REQ-P4K-088).
   *
   * @return {@code false} when {@link #visibleToPlayer()} is {@code false} or {@link
   *     #impoundLocation()} is {@code true}
   */
  @Contract(pure = true)
  public boolean offeredToPlayers() {
    return !Boolean.FALSE.equals(visibleToPlayer) && !Boolean.TRUE.equals(impoundLocation);
  }

  /**
   * Renders the registration for the import report.
   *
   * @return the slots and the three flags, e.g. {@code slots=1, visibleToPlayer=true, lawful=true,
   *     impoundLocation=false}
   */
  @NotNull
  public String label() {
    return "slots=%d, visibleToPlayer=%s, lawful=%s, impoundLocation=%s"
        .formatted(slots, visibleToPlayer, lawful, impoundLocation);
  }

  /**
   * Folds two flags.
   *
   * @param a one flag, or {@code null}
   * @param b the other flag, or {@code null}
   * @return {@code true} when either is {@code true}, {@code false} when both are {@code false},
   *     else {@code null}
   */
  @Contract(pure = true)
  @Nullable
  private static Boolean either(@Nullable Boolean a, @Nullable Boolean b) {
    if (Boolean.TRUE.equals(a) || Boolean.TRUE.equals(b)) {
      return Boolean.TRUE;
    }
    return (Boolean.FALSE.equals(a) && Boolean.FALSE.equals(b)) ? Boolean.FALSE : null;
  }
}
