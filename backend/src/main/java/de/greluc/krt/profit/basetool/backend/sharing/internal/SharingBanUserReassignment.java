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
import de.greluc.krt.profit.basetool.backend.platform.api.UserReassignmentParticipant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sharing ban's part of the account merge: if either account was banned, the surviving one is,
 * and its shares end (REQ-LOADOUT-050). It runs after every module has moved what it shares.
 */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class SharingBanUserReassignment implements UserReassignmentParticipant {

  static final int POSITION = 250;

  private static final List<OwnedRows> FOLLOWS = List.of(OwnedRows.of("sharing_ban", "user_id"));

  private final SharingBanService bans;

  @Override
  public int position() {
    return POSITION;
  }

  @Override
  public @NotNull List<OwnedRows> followsTheMember() {
    return FOLLOWS;
  }

  @Override
  public @NotNull List<String> staysWithTheAct() {
    return List.of();
  }

  @Override
  public void assertMergeable(@NotNull UUID source, @NotNull UUID target) {}

  @Override
  public @NotNull List<Moved> reassign(@NotNull UUID source, @NotNull UUID target) {
    return bans.move(source, target)
        ? List.of(new Moved(FOLLOWS.getFirst().qualified(), 1))
        : List.of();
  }
}
