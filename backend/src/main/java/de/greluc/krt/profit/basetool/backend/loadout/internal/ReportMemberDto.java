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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A member as an administrator sees them on a report.
 *
 * @param memberId the member, an {@code app_user.id}
 * @param memberName the member's effective name
 */
public record ReportMemberDto(@NotNull UUID memberId, @NotNull String memberName) {

  /**
   * Describes a member.
   *
   * @param member the member
   * @return id and name
   */
  static @NotNull ReportMemberDto of(@NotNull User member) {
    return new ReportMemberDto(member.getId(), member.getEffectiveName());
  }
}
