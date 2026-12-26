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

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.RateLimitExceededException;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Resolves share codes under each member's one budget (REQ-TRADE-090). */
public interface ShareLookup {

  /**
   * Resolves a typed code. Every call costs the member one token, whatever comes of it.
   *
   * @param input the code as the member typed or followed it
   * @param memberId the member who opens it, an {@code app_user.id}
   * @return the code and what it opens
   * @throws RateLimitExceededException when the member's budget is spent
   * @throws NotFoundException when the text is no code, no share runs under it, or its target does
   *     not open for the member; the answers do not differ
   */
  @NotNull
  OpenedShare open(@Nullable String input, @NotNull UUID memberId);
}
