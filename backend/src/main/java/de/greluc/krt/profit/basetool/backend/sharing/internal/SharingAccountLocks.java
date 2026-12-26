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

import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRows;
import de.greluc.krt.profit.basetool.backend.platform.api.PreparedUserErasureParticipant;
import de.greluc.krt.profit.basetool.backend.platform.api.PreparedUserReassignmentParticipant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Takes the members' sharing locks at the start of an account merge or deletion, before any shared
 * row and any account row. A share and a ban take them first as well, so neither deadlocks with a
 * merge or a deletion of the member. A merge locks its two members in ascending order of the key.
 */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class SharingAccountLocks
    implements PreparedUserReassignmentParticipant, PreparedUserErasureParticipant {

  /** Before every other participant of a merge and of a deletion. */
  static final int POSITION = 5;

  private final SharingBanRepository bans;

  @Override
  public int position() {
    return POSITION;
  }

  @Override
  public void prepareMerge(@NotNull UUID source, @NotNull UUID target) {
    Stream.of(source, target)
        .map(UUID::hashCode)
        .distinct()
        .sorted()
        .forEach(bans::lockForBan);
  }

  @Override
  public void prepareErasure(@NotNull UUID userId) {
    bans.lockForBan(userId.hashCode());
  }

  @Override
  public @NotNull List<OwnedRows> followsTheMember() {
    return List.of();
  }

  @Override
  public @NotNull List<String> staysWithTheAct() {
    return List.of();
  }

  @Override
  public void assertMergeable(@NotNull UUID source, @NotNull UUID target) {}

  @Override
  public @NotNull List<Moved> reassign(@NotNull UUID source, @NotNull UUID target) {
    return List.of();
  }

  @Override
  public @NotNull Phase phase() {
    return Phase.DELETE;
  }

  @Override
  public @NotNull Map<Erased, Integer> erase(@NotNull UUID userId, @NotNull UUID fallbackAdminId) {
    return Map.of();
  }
}
