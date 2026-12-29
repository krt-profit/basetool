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

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRevision;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRevisionReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipLoadoutRevisions;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Reads the counters and names of whole ships' loadouts. It writes nothing. */
@Service
@RequiredArgsConstructor
public class LoadoutRevisionService implements LoadoutRevisionReader {

  private final HeldLoadoutRepository held;
  private final LoadoutNoteRepository notes;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull @Unmodifiable Map<UUID, ShipLoadoutRevisions> onShips(
      @NotNull UUID memberId, @NotNull Collection<UUID> shipIds) {
    if (shipIds.isEmpty()) {
      return Map.of();
    }
    List<HeldLoadout> loadouts = held.findOnShips(memberId, shipIds);
    Map<UUID, Map<UUID, Long>> noted = notesOf(loadouts);
    Map<UUID, List<LoadoutRevision>> byShip =
        loadouts.stream()
            .collect(
                Collectors.groupingBy(
                    HeldLoadout::shipId,
                    Collectors.mapping(
                        loadout -> stored(loadout, noted.getOrDefault(loadout.id(), Map.of())),
                        Collectors.toList())));
    Map<UUID, ActiveLoadout> marks =
        held.findMarks(memberId, shipIds).stream()
            .collect(Collectors.toMap(ActiveLoadout::getId, Function.identity()));
    return shipIds.stream()
        .distinct()
        .collect(
            Collectors.toUnmodifiableMap(
                Function.identity(),
                shipId -> {
                  ActiveLoadout mark = marks.getOrDefault(shipId, new ActiveLoadout(shipId));
                  return new ShipLoadoutRevisions(
                      mark.getLoadoutId(),
                      mark.getMarkVersion(),
                      byShip.getOrDefault(shipId, List.of()));
                }));
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull @Unmodifiable Map<UUID, List<String>> namesOnShips(
      @NotNull UUID memberId, @NotNull Collection<UUID> shipIds) {
    return shipIds.isEmpty()
        ? Map.of()
        : held.findOnShips(memberId, shipIds).stream()
            .collect(
                Collectors.collectingAndThen(
                    Collectors.groupingBy(
                        HeldLoadout::shipId,
                        Collectors.mapping(HeldLoadout::name, Collectors.toUnmodifiableList())),
                    Map::copyOf));
  }

  private @NotNull Map<UUID, Map<UUID, Long>> notesOf(@NotNull List<HeldLoadout> loadouts) {
    return loadouts.isEmpty()
        ? Map.of()
        : notes.readVersionsOf(loadouts.stream().map(HeldLoadout::id).toList()).stream()
            .collect(
                Collectors.groupingBy(
                    NoteVersion::loadoutId,
                    Collectors.toMap(NoteVersion::noteId, NoteVersion::version)));
  }

  private static @NotNull LoadoutRevision stored(
      @NotNull HeldLoadout loadout, @NotNull Map<UUID, Long> notes) {
    return new LoadoutRevision(
        loadout.id(), loadout.counters().label(), loadout.counters().equipment(), notes);
  }
}
