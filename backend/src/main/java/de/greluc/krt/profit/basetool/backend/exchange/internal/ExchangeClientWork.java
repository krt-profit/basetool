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

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRevision;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSharing;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Tells a client's own loadouts and notes from everybody else's work, which no undo deletes
 * (REQ-LXCH-008). Its own is what the client created and nobody else wrote, shared or chose for a
 * mission since.
 */
@Component
@RequiredArgsConstructor
class ExchangeClientWork {

  private final ExchangeJournalRepository journalRepository;
  private final ExchangeLoadoutJournal journal;
  private final ExchangeShareOriginRepository shareOrigins;
  private final ShareCodes shareCodes;
  private final LoadoutSharing sharing;

  /**
   * Picks the loadouts that hold more than the client's own work.
   *
   * @param member the member
   * @param clientId the client, whichever of its installations wrote
   * @param loadouts the member's loadouts as they are stored
   * @return the ones others wrote or use
   */
  @NotNull
  OthersWork othersOf(
      @NotNull UUID member,
      @NotNull String clientId,
      @NotNull Collection<LoadoutRevision> loadouts) {
    if (loadouts.isEmpty()) {
      return OthersWork.NONE;
    }
    Map<String, List<ExchangeJournalEntry>> writes =
        journalRepository.findLoadoutWrites(member, clientId).stream()
            .collect(Collectors.groupingBy(ExchangeJournalEntry::getEntityKey));
    Set<UUID> used = usedByOthers(member, clientId, idsOf(loadouts, _ -> true));
    Set<UUID> kept =
        idsOf(
            loadouts,
            loadout ->
                used.contains(loadout.id())
                    || loadout.notes().entrySet().stream()
                        .anyMatch(note ->
                            !journal.isOwnNote(writesTo(writes, note.getKey()), note.getValue())));
    Set<UUID> others =
        idsOf(
            loadouts,
            loadout ->
                kept.contains(loadout.id())
                    || !journal.isOwnLoadout(writesTo(writes, loadout.id()), loadout));
    return new OthersWork(others, kept);
  }

  private @NotNull Set<UUID> usedByOthers(
      @NotNull UUID member, @NotNull String clientId, @NotNull Set<UUID> loadoutIds) {
    Set<UUID> started = shareOrigins.findShareIds(member, clientId);
    Set<UUID> used = new HashSet<>(sharing.chosenAmong(loadoutIds));
    shareCodes
        .shareIdsOf(ShareKind.LOADOUT, loadoutIds)
        .forEach((loadoutId, shareId) -> {
          if (!started.contains(shareId)) {
            used.add(loadoutId);
          }
        });
    return used;
  }

  private static @NotNull List<ExchangeJournalEntry> writesTo(
      @NotNull Map<String, List<ExchangeJournalEntry>> writes, @NotNull UUID id) {
    return writes.getOrDefault(id.toString(), List.of());
  }

  private static @NotNull Set<UUID> idsOf(
      @NotNull Collection<LoadoutRevision> loadouts, @NotNull Predicate<LoadoutRevision> wanted) {
    return loadouts.stream()
        .filter(wanted)
        .map(LoadoutRevision::id)
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * The loadouts others worked on.
   *
   * @param loadouts those somebody else created, changed or uses
   * @param kept those among them with a note somebody else wrote, with a share the client did not
   *     start or chosen for an unfinished mission, which their counters do not tell
   */
  record OthersWork(
      @NotNull @Unmodifiable Set<UUID> loadouts, @NotNull @Unmodifiable Set<UUID> kept) {

    /** Nobody else's work. */
    static final OthersWork NONE = new OthersWork(Set.of(), Set.of());
  }
}
