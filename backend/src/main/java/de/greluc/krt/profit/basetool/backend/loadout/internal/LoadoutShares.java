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

import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCode;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareTarget;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * The running shares of loadouts, without access check or audit. Every end of one is announced to
 * its open pages, and to the administrators when the loadout is reported. Callers hold a
 * transaction.
 */
@Component
@RequiredArgsConstructor
class LoadoutShares {

  private final LoadoutRepository loadouts;
  private final ShareCodes shareCodes;
  private final LoadoutShareReportRepository reports;
  private final LoadoutLiveSync liveSync;

  /**
   * Reads what the owner of some loadouts sees about their sharing.
   *
   * @param ownerId the owner
   * @param loadoutIds the loadouts, in the order of the answer
   * @return the running shares and whether the owner is banned
   */
  @NotNull
  LoadoutSharingDto of(@NotNull UUID ownerId, @NotNull List<UUID> loadoutIds) {
    Map<UUID, ShareCode> codes = shareCodes.codesOf(ShareKind.LOADOUT, loadoutIds);
    List<LoadoutShareDto> shares =
        loadoutIds.stream()
            .flatMap(id ->
                Optional.ofNullable(codes.get(id))
                    .map(code -> LoadoutShareDto.of(id, code))
                    .stream())
            .toList();
    return new LoadoutSharingDto(shareCodes.isBanned(ownerId), shares);
  }

  /**
   * Finds the code of a loadout.
   *
   * @param loadoutId the loadout
   * @return its code, if it is shared
   */
  @NotNull
  Optional<ShareCode> codeOf(@NotNull UUID loadoutId) {
    return shareCodes.codeOf(target(loadoutId));
  }

  /**
   * Finds the shared ones among some loadouts.
   *
   * @param loadoutIds the loadouts
   * @return those that are shared
   */
  @NotNull
  @Unmodifiable
  Set<UUID> sharedAmong(@NotNull Collection<UUID> loadoutIds) {
    return shareCodes.codesOf(ShareKind.LOADOUT, loadoutIds).keySet();
  }

  /**
   * Takes the owner's sharing lock, which comes before the lock of the ship.
   *
   * @param ownerId the owner, who is about to share
   */
  void prepareStart(@NotNull UUID ownerId) {
    shareCodes.lockForShare(ownerId);
  }

  /**
   * Starts the share of a loadout, or finds the running one.
   *
   * @param loadoutId the loadout, on a ship locked after {@link #prepareStart}
   * @param ownerId the owner
   * @return the code
   */
  @NotNull
  ShareCode start(@NotNull UUID loadoutId, @NotNull UUID ownerId) {
    return shareCodes.share(target(loadoutId), ownerId);
  }

  /**
   * Ends the share of a loadout. The administrators hear of a reported one without a share too,
   * because its deletion ends the share first.
   *
   * @param loadoutId the loadout
   * @return {@code true} when it was shared
   */
  boolean end(@NotNull UUID loadoutId) {
    return !endAll(List.of(loadoutId)).isEmpty();
  }

  /**
   * Finds the id of a loadout's share, which names the room of its open pages.
   *
   * @param loadoutId the loadout
   * @return the share's id, if it is shared
   */
  @NotNull
  Optional<UUID> shareIdOf(@NotNull UUID loadoutId) {
    return Optional.ofNullable(
        shareCodes.shareIdsOf(ShareKind.LOADOUT, List.of(loadoutId)).get(loadoutId));
  }

  /**
   * Finds the ids of every share of a loadout that a member runs.
   *
   * @param ownerId the member
   * @return the shares' ids by loadout
   */
  @NotNull
  @Unmodifiable
  Map<UUID, UUID> shareIdsOf(@NotNull UUID ownerId) {
    return shareCodes.shareIdsOf(ShareKind.LOADOUT, ownerId);
  }

  /**
   * Tells whether a share of a loadout runs.
   *
   * @param shareId the share's id
   * @return {@code false} for an ended share, a route's and an unknown id alike
   */
  boolean runs(@NotNull UUID shareId) {
    return shareCodes.runs(ShareKind.LOADOUT, shareId);
  }

  /**
   * Ends the shares of every loadout of some ships.
   *
   * @param shipIds the ships
   * @return how many shares ended, by ship; a ship without one is absent
   */
  @NotNull
  @Unmodifiable
  Map<UUID, Long> endOfShips(@NotNull Collection<UUID> shipIds) {
    Map<UUID, UUID> shipOf =
        loadouts.findLoadoutsOfShips(shipIds).stream()
            .collect(Collectors.toMap(LoadoutOfShip::loadoutId, LoadoutOfShip::shipId));
    return endAll(shipOf.keySet()).stream()
        .map(shipOf::get)
        .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
  }

  /**
   * Ends every share of a member's loadouts.
   *
   * @param ownerId the member
   * @return the loadouts that were shared
   */
  @NotNull
  @Unmodifiable
  List<UUID> endOfOwner(@NotNull UUID ownerId) {
    Map<UUID, UUID> running = shareCodes.shareIdsOf(ShareKind.LOADOUT, ownerId);
    reportedChanged(running.keySet());
    return announced(running, shareCodes.endAll(ShareKind.LOADOUT, ownerId));
  }

  /**
   * Announces to the open pages of the shared ones among some loadouts that they read differently.
   *
   * @param loadoutIds the loadouts
   */
  void changed(@NotNull Collection<UUID> loadoutIds) {
    if (!loadoutIds.isEmpty()) {
      shareCodes.shareIdsOf(ShareKind.LOADOUT, loadoutIds).values().forEach(liveSync::shareChanged);
    }
  }

  /**
   * Announces to the administrators that some loadouts read differently, when one of them has an
   * open report.
   *
   * @param loadoutIds the loadouts
   */
  void reportedChanged(@NotNull Collection<UUID> loadoutIds) {
    if (!loadoutIds.isEmpty() && reports.existsByLoadoutIdInAndClosedAtIsNull(loadoutIds)) {
      liveSync.reportsChanged();
    }
  }

  /**
   * Ends the shares of some loadouts.
   *
   * @param loadoutIds the loadouts
   * @return those that were shared
   */
  @NotNull
  @Unmodifiable
  List<UUID> endAll(@NotNull Collection<UUID> loadoutIds) {
    reportedChanged(loadoutIds);
    Map<UUID, UUID> running = shareCodes.shareIdsOf(ShareKind.LOADOUT, loadoutIds);
    return announced(running, shareCodes.endAll(ShareKind.LOADOUT, loadoutIds));
  }

  private @NotNull List<UUID> announced(
      @NotNull Map<UUID, UUID> shareIds, @NotNull List<UUID> ended) {
    ended.stream().map(shareIds::get).filter(Objects::nonNull).forEach(liveSync::shareChanged);
    return ended;
  }

  private static @NotNull ShareTarget target(@NotNull UUID loadoutId) {
    return new ShareTarget(ShareKind.LOADOUT, loadoutId);
  }
}
