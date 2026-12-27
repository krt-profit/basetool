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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.repository.query.Param;

/** The stored stop overheads, by member. */
interface MemberStopOverheadsRepository extends JpaRepository<MemberStopOverheads, UUID> {

  /**
   * Creates the member's row when there is none; a concurrent creator is not an error.
   *
   * @param memberId the member
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @NativeQuery(
      "INSERT INTO trade_route_stop_overheads (user_id) VALUES (:memberId)"
          + " ON CONFLICT (user_id) DO NOTHING")
  void insertIfAbsent(@NotNull @Param("memberId") UUID memberId);
}
