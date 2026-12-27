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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Implemented once per {@link ShareKind} by the module that owns the shared things (ADR-0494). A
 * code of a kind without an implementation opens nothing.
 */
public interface ShareKindOwner {

  /**
   * Names the kind.
   *
   * @return the kind this module owns
   */
  @NotNull
  ShareKind kind();

  /**
   * Tells whether a shared target still exists and opens for a member.
   *
   * @param targetId the target's id
   * @param memberId the member who opens it, an {@code app_user.id}
   * @return {@code true} when it opens
   */
  boolean opensFor(@NotNull UUID targetId, @NotNull UUID memberId);

  /**
   * Ends every share of this kind that a member runs, with the module's own audit and live update,
   * because the member is banned from sharing. The caller holds the member's sharing lock, which
   * every sharer takes before rows of its own, so the module may lock its shared rows here.
   *
   * @param ownerId the member, an {@code app_user.id}
   * @return how many shares ended
   */
  int endSharesOf(@NotNull UUID ownerId);
}
