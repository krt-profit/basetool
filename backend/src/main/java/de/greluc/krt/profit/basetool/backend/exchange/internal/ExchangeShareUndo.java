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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSharing;
import de.greluc.krt.profit.basetool.backend.loadout.api.SharedOnShip;
import de.greluc.krt.profit.basetool.backend.orgunit.api.ProfitHierarchyService;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/** Ends the shares a client started, as part of the undo of its writes (REQ-LXCH-008). */
@Component
@RequiredArgsConstructor
class ExchangeShareUndo {

  private final ProfitHierarchyService profitHierarchy;
  private final ShareCodes shareCodes;
  private final ExchangeShareOriginRepository origins;
  private final LoadoutSharing sharing;

  /**
   * Takes the member's sharing lock after the undo holds its items and before it locks any other
   * row, in the order an account merge takes its locks: the Profit hierarchy, which the stock
   * writes need too, comes first.
   *
   * @param member the member
   */
  void lock(@NotNull UUID member) {
    profitHierarchy.lockForOrderWrite();
    shareCodes.lockForShare(member);
  }

  /**
   * Finds the running shares the client started in the span, whose ships the undo locks.
   *
   * @param member the member
   * @param clientId the client
   * @param from the start of the span
   * @param installationKey the one installation, or {@code null} for all
   * @return the shares
   */
  @NotNull
  @Unmodifiable
  List<SharedOnShip> find(
      @NotNull UUID member,
      @NotNull String clientId,
      @NotNull Instant from,
      @Nullable String installationKey) {
    return sharing.running(
        member,
        origins.findByUserIdAndClientIdAndCreatedAtGreaterThanEqual(member, clientId, from).stream()
            .filter(origin ->
                installationKey == null || installationKey.equals(origin.getInstallationKey()))
            .map(ExchangeShareOrigin::getShareId)
            .toList());
  }

  /**
   * Ends the shares found before the ships were locked; one that ended since is left out, and so is
   * the one the member started in its place.
   *
   * @param member the member
   * @param ships the locked ships
   * @param found the shares
   * @return how many shares ended
   */
  int end(
      @NotNull UUID member, @NotNull ExchangeUndoShips ships, @NotNull List<SharedOnShip> found) {
    Set<UUID> loadouts =
        sharing.running(member, found.stream().map(SharedOnShip::shareId).toList()).stream()
            .filter(shared -> ships.storedOn(shared.shipId()) != null)
            .map(SharedOnShip::loadoutId)
            .collect(Collectors.toUnmodifiableSet());
    return loadouts.isEmpty() ? 0 : sharing.endForUndo(member, loadouts);
  }
}
