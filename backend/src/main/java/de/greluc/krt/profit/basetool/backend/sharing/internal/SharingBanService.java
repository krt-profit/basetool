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

import de.greluc.krt.profit.basetool.backend.sharing.api.EndedShares;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKindOwner;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingBan;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingBans;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Sets and lifts sharing bans and ends the shares of a banned member (REQ-LOADOUT-042). */
@Service
@RequiredArgsConstructor
class SharingBanService implements SharingBans {

  private final SharingBanRepository bans;
  private final ShareRepository shares;
  private final ShareKindOwners owners;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void lock(@NotNull UUID memberId) {
    bans.lockForBan(memberId.hashCode());
  }

  @Override
  @Transactional
  public @NotNull Optional<EndedShares> ban(@NotNull UUID memberId) {
    bans.lockForBan(memberId.hashCode());
    return bans.insertIfFree(memberId) == 0 ? Optional.empty() : Optional.of(endShares(memberId));
  }

  @Override
  @Transactional
  public boolean lift(@NotNull UUID memberId) {
    bans.lockForBan(memberId.hashCode());
    return bans.deleteOf(memberId) > 0;
  }

  @Override
  @Transactional(readOnly = true)
  public @NotNull Page<SharingBan> list(@NotNull Pageable page) {
    return bans.findLatest(PageRequest.of(page.getPageNumber(), page.getPageSize()))
        .map(SharingBanRow::ban);
  }

  /**
   * Lets the ban of one account follow the member onto another and ends what the surviving account
   * shares then.
   *
   * @param source the account that is emptied, locked like the target by {@link
   *     SharingAccountLocks}
   * @param target the surviving account
   * @return {@code true} when the emptied account was banned
   */
  boolean move(@NotNull UUID source, @NotNull UUID target) {
    boolean moved = bans.deleteOf(source) > 0;
    if (moved) {
      bans.insertIfFree(target);
    }
    if (bans.isBanned(target)) {
      endShares(target);
    }
    return moved;
  }

  /**
   * Ends everything a member shares. A kind no module owns is ended here.
   *
   * @param memberId the member, whose lock is held
   * @return how many shares ended
   */
  private @NotNull EndedShares endShares(@NotNull UUID memberId) {
    Map<ShareKind, Integer> ended = new EnumMap<>(ShareKind.class);
    for (ShareKind kind : ShareKind.values()) {
      ShareKindOwner owner = owners.of(kind);
      ended.put(
          kind,
          owner == null
              ? shares.deleteByOwner(kind.name(), memberId).size()
              : owner.endSharesOf(memberId));
    }
    return new EndedShares(ended);
  }
}
