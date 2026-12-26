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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemName;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutShipTypes;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEntryView;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutState;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutStateReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.MemberLoadout;
import de.greluc.krt.profit.basetool.backend.loadout.api.MemberLoadoutPage;
import de.greluc.krt.profit.basetool.backend.loadout.api.MemberLoadoutReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesMark;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Reads many loadouts of a member at once, stored and judged. It writes nothing. */
@Service
@RequiredArgsConstructor
public class MemberLoadoutService implements MemberLoadoutReader, LoadoutStateReader {

  /** Sorts before every id, so the first page starts after it. */
  private static final UUID BEFORE_FIRST = new UUID(0, 0);

  private final HeldLoadoutRepository held;
  private final LoadoutEquipmentStore store;
  private final LoadoutItemNames itemNames;
  private final LoadoutShipTypes shipTypes;
  private final LoadoutCatalogueReader catalogueReader;
  private final LoadoutNoteMarks noteMarks;
  private final LoadoutNoteRepository notes;

  @Override
  @Transactional(readOnly = true)
  public @NotNull MemberLoadoutPage page(
      @NotNull UUID memberId, @Nullable UUID after, int size, @NotNull NotesAccess notes) {
    if (size < 1) {
      throw new IllegalArgumentException("A page holds at least one loadout");
    }
    requireBounded(size);
    List<HeldLoadout> found =
        held.findPage(memberId, after == null ? BEFORE_FIRST : after, Limit.of(size + 1));
    boolean more = found.size() > size;
    return new MemberLoadoutPage(judged(more ? found.subList(0, size) : found, notes), more);
  }

  @Override
  @Transactional(readOnly = true)
  public @NotNull @Unmodifiable List<MemberLoadout> byIds(
      @NotNull UUID memberId, @NotNull Collection<UUID> loadoutIds, @NotNull NotesAccess notes) {
    return judged(named(memberId, loadoutIds), notes);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull @Unmodifiable Map<UUID, LoadoutState> of(
      @NotNull UUID memberId, @NotNull Collection<UUID> loadoutIds) {
    List<HeldLoadout> loadouts = named(memberId, loadoutIds);
    Map<UUID, LoadoutEquipment> equipment = equipmentOf(loadouts);
    Map<UUID, ItemName> names = itemNames.of(equipment.values());
    return loadouts.stream()
        .collect(
            Collectors.toUnmodifiableMap(
                HeldLoadout::id,
                loadout ->
                    state(loadout, Objects.requireNonNull(equipment.get(loadout.id())), names)));
  }

  @Override
  @Transactional(readOnly = true)
  public long count(@NotNull UUID memberId) {
    return held.countHeldBy(memberId);
  }

  @Override
  @Transactional(readOnly = true)
  public long countNotes(@NotNull UUID memberId) {
    return notes.countOwnedBy(memberId);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull ActiveLoadoutDto activeOf(@NotNull UUID memberId, @NotNull UUID shipId) {
    return LoadoutDtos.active(
        held.findMark(memberId, shipId).orElseGet(() -> new ActiveLoadout(shipId)));
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull Optional<UUID> idNamed(
      @NotNull UUID memberId, @NotNull UUID shipId, @NotNull String name) {
    return held.findIdNamed(memberId, shipId, name);
  }

  private @NotNull List<HeldLoadout> named(
      @NotNull UUID memberId, @NotNull Collection<UUID> loadoutIds) {
    requireBounded(loadoutIds.size());
    return loadoutIds.isEmpty() ? List.of() : held.findByIds(memberId, loadoutIds);
  }

  private static void requireBounded(int loadouts) {
    if (loadouts > MAX_LOADOUTS) {
      throw new IllegalArgumentException("One read answers at most " + MAX_LOADOUTS + " loadouts");
    }
  }

  private @NotNull @Unmodifiable Map<UUID, LoadoutEquipment> equipmentOf(
      @NotNull List<HeldLoadout> loadouts) {
    return loadouts.isEmpty()
        ? Map.of()
        : store.allOf(loadouts.stream().map(HeldLoadout::header).toList());
  }

  /**
   * Judges some loadouts against one snapshot of the catalogue.
   *
   * @param loadouts the loadouts
   * @param notes whether the caller may know about the notes
   * @return the judged loadouts in the same order
   */
  private @NotNull @Unmodifiable List<MemberLoadout> judged(
      @NotNull List<HeldLoadout> loadouts, @NotNull NotesAccess notes) {
    if (loadouts.isEmpty()) {
      return List.of();
    }
    Map<UUID, LoadoutEquipment> equipment = equipmentOf(loadouts);
    Set<UUID> carrying =
        shipTypes.carrying(
            loadouts.stream().map(HeldLoadout::shipTypeId).collect(Collectors.toSet()));
    LoadoutCatalogue catalogue =
        catalogueReader.read(
            carrying,
            equipment.values().stream()
                .flatMap(parts -> parts.itemIds().stream())
                .collect(Collectors.toUnmodifiableSet()));
    Map<UUID, NotesMark> marks =
        switch (notes) {
          case GRANTED -> noteMarks.of(loadouts.stream().map(HeldLoadout::id).toList());
          case WITHHELD -> Map.of();
        };
    return loadouts.stream()
        .map(loadout ->
            judged(
                loadout,
                Objects.requireNonNull(equipment.get(loadout.id())),
                carrying.contains(loadout.shipTypeId()),
                catalogue,
                marks.get(loadout.id())))
        .toList();
  }

  /**
   * Judges one loadout.
   *
   * @param loadout the loadout
   * @param sets what it sets
   * @param awake whether the ship's type carries loadouts
   * @param catalogue the snapshot
   * @param notes the mark of its notes, or {@code null}
   * @return the judged loadout
   */
  private static @NotNull MemberLoadout judged(
      @NotNull HeldLoadout loadout,
      @NotNull LoadoutEquipment sets,
      boolean awake,
      @NotNull LoadoutCatalogue catalogue,
      @Nullable NotesMark notes) {
    LoadoutStatuses statuses =
        awake
            ? LoadoutStatuses.of(LoadoutResolver.resolve(loadout.shipTypeId(), sets, catalogue))
            : LoadoutStatuses.NONE;
    return new MemberLoadout(
        loadout.id(),
        loadout.shipId(),
        loadout.name(),
        loadout.erkulUrl(),
        loadout.buildVersion(),
        loadout.counters(),
        loadout.activeSince(),
        !awake,
        LoadoutDtos.paint(sets.paintItemId(), catalogue, statuses),
        sets.entries().values().stream()
            .map(entry -> new LoadoutEntryView(LoadoutDtos.entry(entry), statuses.of(entry)))
            .toList(),
        sets.assignments().values().stream().map(LoadoutDtos::assignment).toList(),
        notes);
  }

  private static @NotNull LoadoutState state(
      @NotNull HeldLoadout loadout,
      @NotNull LoadoutEquipment sets,
      @NotNull Map<UUID, ItemName> names) {
    return new LoadoutState(
        loadout.id(),
        loadout.shipId(),
        loadout.name(),
        loadout.erkulUrl(),
        loadout.paintItemId(),
        loadout.buildVersion(),
        loadout.counters(),
        loadout.activeSince(),
        sets.entries().values().stream().map(LoadoutDtos::entry).toList(),
        sets.assignments().values().stream().map(LoadoutDtos::assignment).toList(),
        LoadoutItemNames.named(sets, names));
  }
}
