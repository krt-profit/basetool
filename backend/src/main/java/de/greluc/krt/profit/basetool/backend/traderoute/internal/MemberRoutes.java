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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import java.util.Collection;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** One kind of trade route a member's account holds (REQ-TRADE-170). */
public interface MemberRoutes {

  /**
   * Names the count in the audit details.
   *
   * @return the key
   */
  @NotNull
  String summaryKey();

  /**
   * Counts a member's routes of this kind.
   *
   * @param memberId the member
   * @return how many there are
   */
  long countOf(@NotNull UUID memberId);

  /**
   * Locks some members' routes of this kind until the transaction ends, one after the other by
   * their ids.
   *
   * @param memberIds the members
   */
  void lockOf(@NotNull Collection<UUID> memberIds);
}
