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

package de.greluc.krt.profit.basetool.backend.sharing.api;

import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Bans members from sharing by code (REQ-LOADOUT-042). A ban covers every {@link ShareKind}; {@link
 * ShareCodes#share} refuses a banned member. The caller has checked that it may ban, and audits
 * what it does. No method detaches the entities of the caller's transaction.
 */
public interface SharingBans {

  /**
   * Takes the member's sharing lock for the transaction alone. A caller that checks whether the
   * member exists calls this first, since a deletion of the account takes the lock as well.
   *
   * @param memberId the member about to be banned or freed, an {@code app_user.id}
   */
  void lock(@NotNull UUID memberId);

  /**
   * Bans a member and ends everything the member shares. A share the member starts at the same time
   * is either ended with the others or refused.
   *
   * @param memberId the member, an existing {@code app_user.id}
   * @return how many shares ended, or empty when the member was banned already and nothing changed
   */
  @NotNull
  Optional<EndedShares> ban(@NotNull UUID memberId);

  /**
   * Lifts a ban. No ended code opens again.
   *
   * @param memberId the member, an {@code app_user.id}
   * @return {@code true} when the member was banned
   */
  boolean lift(@NotNull UUID memberId);

  /**
   * Lists the banned members, the latest ban first.
   *
   * @param page the page to read; its sort does not count
   * @return the bans of the page
   */
  @NotNull
  Page<SharingBan> list(@NotNull Pageable page);
}
