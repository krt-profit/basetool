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

package de.greluc.krt.profit.basetool.backend.sharing.internal;

import de.greluc.krt.profit.basetool.backend.sharing.api.OpenedShare;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCode;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareTarget;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingProblemCode;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingRefusedException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hands out share codes and ends shares (REQ-TRADE-088, REQ-LOADOUT-037, REQ-LOADOUT-040). Two
 * requests that share one target at the same time get the same code. A member banned from sharing
 * is refused, also when the ban is set at the same time (REQ-LOADOUT-042).
 */
@Service
@RequiredArgsConstructor
class ShareCodeService implements ShareCodes {

  /** A second draw is needed about once in 2^50 per issued code; more point to a broken source. */
  static final int MAX_DRAWS = 5;

  private final ShareRepository shares;
  private final ShareCodeGenerator generator;
  private final SharingBanRepository bans;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void lockForShare(@NotNull UUID ownerId) {
    bans.lockForSharing(ownerId.hashCode());
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void lockAllForShare(@NotNull Collection<UUID> memberIds) {
    memberIds.stream().map(UUID::hashCode).distinct().sorted().forEach(bans::lockForSharing);
  }

  @Override
  @Transactional
  public @NotNull ShareCode share(@NotNull ShareTarget target, @NotNull UUID ownerId) {
    bans.lockForSharing(ownerId.hashCode());
    if (bans.isBanned(ownerId)) {
      throw new SharingRefusedException(SharingProblemCode.SHARING_BANNED);
    }
    for (int draw = 0; draw < MAX_DRAWS; draw++) {
      Optional<ShareCode> running = codeOf(target);
      if (running.isPresent()) {
        return running.get();
      }
      ShareCode code = generator.draw();
      if (shares.issue(code.value()) == 1
          && shares.insertIfUnshared(
                  UUID.randomUUID(), code.value(), target.kind().name(), target.id(), ownerId)
              == 1) {
        return code;
      }
    }
    throw new IllegalStateException("No unused share code in " + MAX_DRAWS + " draws");
  }

  @Override
  @Transactional(readOnly = true)
  public boolean isBanned(@NotNull UUID memberId) {
    return bans.isBanned(memberId);
  }

  @Override
  @Transactional(readOnly = true)
  public @NotNull Optional<ShareCode> codeOf(@NotNull ShareTarget target) {
    return shares
        .findByKindAndTargetId(target.kind(), target.id())
        .map(Share::opened)
        .map(OpenedShare::code);
  }

  @Override
  @Transactional(readOnly = true)
  public @NotNull @Unmodifiable Map<UUID, ShareCode> codesOf(
      @NotNull ShareKind kind, @NotNull UUID ownerId) {
    return codesByTarget(shares.findByKindAndOwnerId(kind, ownerId));
  }

  @Override
  @Transactional(readOnly = true)
  public @NotNull @Unmodifiable Map<UUID, ShareCode> codesOf(
      @NotNull ShareKind kind, @NotNull Collection<UUID> targetIds) {
    return targetIds.isEmpty()
        ? Map.of()
        : codesByTarget(shares.findByKindAndTargetIdIn(kind, targetIds));
  }

  @Override
  @Transactional(readOnly = true)
  public @NotNull @Unmodifiable Map<UUID, UUID> shareIdsOf(
      @NotNull ShareKind kind, @NotNull Collection<UUID> targetIds) {
    return targetIds.isEmpty()
        ? Map.of()
        : idsByTarget(shares.findByKindAndTargetIdIn(kind, targetIds));
  }

  @Override
  @Transactional(readOnly = true)
  public @NotNull @Unmodifiable Map<UUID, UUID> shareIdsOf(
      @NotNull ShareKind kind, @NotNull UUID ownerId) {
    return idsByTarget(shares.findByKindAndOwnerId(kind, ownerId));
  }

  @Override
  @Transactional(readOnly = true)
  public boolean runs(@NotNull ShareKind kind, @NotNull UUID shareId) {
    return shares.existsByIdAndKind(shareId, kind);
  }

  @Override
  @Transactional
  public boolean end(@NotNull ShareTarget target) {
    return !endAll(target.kind(), List.of(target.id())).isEmpty();
  }

  @Override
  @Transactional
  public @NotNull @Unmodifiable List<UUID> endAll(
      @NotNull ShareKind kind, @NotNull Collection<UUID> targetIds) {
    return targetIds.isEmpty()
        ? List.of()
        : List.copyOf(shares.deleteByTargets(kind.name(), targetIds));
  }

  @Override
  @Transactional
  public @NotNull @Unmodifiable List<UUID> endAll(@NotNull ShareKind kind, @NotNull UUID ownerId) {
    return List.copyOf(shares.deleteByOwner(kind.name(), ownerId));
  }

  @Override
  @Transactional(readOnly = true)
  public long count(@NotNull ShareKind kind) {
    return shares.countByKind(kind);
  }

  private static @NotNull @Unmodifiable Map<UUID, ShareCode> codesByTarget(
      @NotNull List<Share> running) {
    return running.stream()
        .map(Share::opened)
        .collect(Collectors.toUnmodifiableMap(share -> share.target().id(), OpenedShare::code));
  }

  private static @NotNull @Unmodifiable Map<UUID, UUID> idsByTarget(@NotNull List<Share> running) {
    return running.stream()
        .collect(
            Collectors.toUnmodifiableMap(share -> share.opened().target().id(), Share::shareId));
  }
}
