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

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Starts and ends shares for the modules that own the shared things. The caller has checked that
 * the member may share the target, and audits what it does.
 */
public interface ShareCodes {

  /**
   * Shares a target. A target has at most one code, so sharing it again returns the running one.
   *
   * @param target what to share
   * @param ownerId the member who shares it, an {@code app_user.id}
   * @return the target's code
   * @throws SharingRefusedException when the member is banned from sharing
   */
  @NotNull
  ShareCode share(@NotNull ShareTarget target, @NotNull UUID ownerId);

  /**
   * Tells whether a member is banned from sharing.
   *
   * @param memberId the member, an {@code app_user.id}
   * @return {@code true} when {@link #share} refuses the member
   */
  boolean isBanned(@NotNull UUID memberId);

  /**
   * Finds the code of a shared target.
   *
   * @param target the target
   * @return its code, or empty when it is not shared
   */
  @NotNull
  Optional<ShareCode> codeOf(@NotNull ShareTarget target);

  /**
   * Finds the codes of many targets of one kind with one query.
   *
   * @param kind the targets' kind
   * @param targetIds the targets
   * @return the codes by target; one that is not shared is absent
   */
  @NotNull
  @Unmodifiable
  Map<UUID, ShareCode> codesOf(@NotNull ShareKind kind, @NotNull Collection<UUID> targetIds);

  /**
   * Ends the share of a target. Its code opens nothing from then on and is never used again.
   *
   * @param target the target
   * @return {@code true} when a running share ended
   */
  boolean end(@NotNull ShareTarget target);

  /**
   * Ends every share of one kind that a member runs.
   *
   * @param kind the kind
   * @param ownerId the member, an {@code app_user.id}
   * @return the ids of the targets that were shared, in no particular order
   */
  @NotNull
  @Unmodifiable
  List<UUID> endAll(@NotNull ShareKind kind, @NotNull UUID ownerId);
}
