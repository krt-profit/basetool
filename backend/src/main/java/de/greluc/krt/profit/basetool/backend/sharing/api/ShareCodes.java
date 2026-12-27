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
 * the member may share the target, and audits what it does. No method detaches the entities of the
 * caller's transaction.
 */
public interface ShareCodes {

  /**
   * Takes the member's sharing lock for the transaction. A caller that locks rows of its own before
   * it calls {@link #share}, or stores something about what the member shares, calls this first: a
   * ban, a merge and a deletion of the account take the lock before they lock such rows.
   *
   * @param ownerId the member who shares or is about to share, an {@code app_user.id}
   */
  void lockForShare(@NotNull UUID ownerId);

  /**
   * Takes the sharing locks of several members as {@link #lockForShare(UUID)} does, in the order a
   * merge of two of them takes them.
   *
   * @param memberIds the members, each an {@code app_user.id}
   */
  void lockAllForShare(@NotNull Collection<UUID> memberIds);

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
   * Finds the codes of everything of one kind a member shares.
   *
   * @param kind the kind
   * @param ownerId the member, an {@code app_user.id}
   * @return the code of each shared target, by the target's id
   */
  @NotNull
  @Unmodifiable
  Map<UUID, ShareCode> codesOf(@NotNull ShareKind kind, @NotNull UUID ownerId);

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
   * Finds the ids of the running shares of many targets of one kind with one query. A share's id is
   * random, a new share of the target gets another one, and only who opened the share learns it, so
   * it may name a live room where the code may not.
   *
   * @param kind the targets' kind
   * @param targetIds the targets
   * @return the shares' ids by target; one that is not shared is absent
   */
  @NotNull
  @Unmodifiable
  Map<UUID, UUID> shareIdsOf(@NotNull ShareKind kind, @NotNull Collection<UUID> targetIds);

  /**
   * Finds the ids of every share of one kind that a member runs.
   *
   * @param kind the kind
   * @param ownerId the member, an {@code app_user.id}
   * @return the shares' ids by target
   */
  @NotNull
  @Unmodifiable
  Map<UUID, UUID> shareIdsOf(@NotNull ShareKind kind, @NotNull UUID ownerId);

  /**
   * Tells whether a share of one kind runs.
   *
   * @param kind the kind
   * @param shareId the share's id
   * @return {@code false} for an ended share, one of another kind and an unknown id alike
   */
  boolean runs(@NotNull ShareKind kind, @NotNull UUID shareId);

  /**
   * Ends the share of a target. Its code opens nothing from then on and is never used again.
   *
   * @param target the target
   * @return {@code true} when a running share ended
   */
  boolean end(@NotNull ShareTarget target);

  /**
   * Ends the shares of many targets of one kind.
   *
   * @param kind the targets' kind
   * @param targetIds the targets
   * @return the ids of those that were shared, in no particular order
   */
  @NotNull
  @Unmodifiable
  List<UUID> endAll(@NotNull ShareKind kind, @NotNull Collection<UUID> targetIds);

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

  /**
   * Counts the running shares of one kind.
   *
   * @param kind the kind
   * @return their number
   */
  long count(@NotNull ShareKind kind);
}
