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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Puts a member's loadouts back into a state a {@link LoadoutStateReader} read (REQ-LXCH-008), as
 * it was: neither the port tree nor the fit rule is asked, so a stale entry and a dormant loadout
 * come back as well. An item the catalogue no longer holds is left out.
 *
 * <p>It runs in the caller's transaction. The caller decides whether anything else changed the
 * loadout since.
 */
public interface LoadoutRestorer {

  /**
   * Creates a deleted loadout again on its ship, under a new id and without its notes and its
   * share. It becomes active again when it was and the ship has no active loadout.
   *
   * @param memberId the member's {@code app_user.id}
   * @param state the loadout before it was deleted
   * @return how it ended
   */
  @NotNull
  LoadoutRestoration recreate(@NotNull UUID memberId, @NotNull LoadoutState state);

  /**
   * Puts name, link, slots, paint and weapon assignments of a stored loadout back. The active mark
   * stays as it is.
   *
   * @param memberId the member's {@code app_user.id}
   * @param state the earlier state
   * @return how it ended
   */
  @NotNull
  LoadoutRestoration putBack(@NotNull UUID memberId, @NotNull LoadoutState state);
}
