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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutShipTypes;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPartDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.ResolvedLoadoutReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.ResolvedLoadoutView;
import de.greluc.krt.profit.basetool.backend.loadout.api.ResolvedSlotView;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotName;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponMountView;
import java.util.ArrayList;
import java.util.IdentityHashMap;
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
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Resolves a loadout for other modules, by the resolution the editor shows. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ResolvedLoadoutService implements ResolvedLoadoutReader {

  private final HeldLoadoutRepository held;
  private final LoadoutEquipmentStore store;
  private final LoadoutShipTypes shipTypes;
  private final LoadoutCatalogueReader catalogueReader;

  @Override
  public @NotNull Optional<ResolvedLoadoutView> read(
      @NotNull UUID memberId, @NotNull UUID loadoutId) {
    return held.findByIds(memberId, List.of(loadoutId)).stream().findFirst().map(this::resolved);
  }

  private @NotNull ResolvedLoadoutView resolved(@NotNull HeldLoadout loadout) {
    LoadoutEquipment sets =
        Objects.requireNonNull(store.allOf(List.of(loadout.header())).get(loadout.id()));
    Set<UUID> carrying = shipTypes.carrying(Set.of(loadout.shipTypeId()));
    LoadoutCatalogue catalogue = catalogueReader.read(carrying, sets.itemIds());
    boolean dormant = carrying.isEmpty();
    ResolvedLoadout resolved =
        dormant
            ? ResolvedLoadout.EMPTY
            : LoadoutResolver.resolve(loadout.shipTypeId(), sets, catalogue);
    return new ResolvedLoadoutView(
        loadout.id(),
        loadout.shipId(),
        loadout.counters(),
        dormant,
        LoadoutDtos.paint(
            sets.paintItemId(),
            catalogue,
            dormant ? LoadoutStatuses.NONE : LoadoutStatuses.of(resolved)),
        slots(resolved, sets.assignments()));
  }

  private static @NotNull List<ResolvedSlotView> slots(
      @NotNull ResolvedLoadout resolved, @NotNull Map<String, SlotAssignment> assignments) {
    IdentityHashMap<ResolvedSlot, TopMount> mounts =
        TopMount.of(resolved).stream()
            .collect(
                Collectors.toMap(
                    TopMount::slot,
                    Function.identity(),
                    (first, _) -> first,
                    IdentityHashMap::new));
    List<ListedSlot> listed = ListedSlot.of(resolved);
    List<SlotName> names = SlotNaming.of(listed);
    List<ResolvedSlotView> slots = new ArrayList<>(listed.size());
    for (int index = 0; index < listed.size(); index++) {
      ListedSlot slot = listed.get(index);
      slots.add(slot(slot, names.get(index), mount(mounts.get(slot.slot()), assignments)));
    }
    return slots;
  }

  /**
   * Maps a slot.
   *
   * @param listed the slot with its place
   * @param name the building blocks of its name
   * @param mount who fires it, or {@code null} for a slot that is no top mount
   * @return the slot as other modules read it
   */
  private static @NotNull ResolvedSlotView slot(
      @NotNull ListedSlot listed, @NotNull SlotName name, @Nullable WeaponMountView mount) {
    ResolvedSlot slot = listed.slot();
    LoadoutPort port = slot.port();
    JudgedEntry entry = slot.entry();
    return new ResolvedSlotView(
        slot.path(),
        listed.parentPath(),
        name,
        port.minSize(),
        port.maxSize(),
        port.fixed(),
        port.pathShared(),
        LoadoutPartDto.ofNullable(slot.item()),
        slot.unknownPart(),
        slot.origin() == PartOrigin.ENTRY,
        entry == null ? null : entry.standIn(),
        mount);
  }

  private static @Nullable WeaponMountView mount(
      @Nullable TopMount mount, @NotNull Map<String, SlotAssignment> assignments) {
    if (mount == null) {
      return null;
    }
    SlotAssignment set =
        mount.assignable() ? assignments.get(SlotEntry.key(mount.slot().path())) : null;
    return new WeaponMountView(
        mount.pointDefence(), mount.assignable(), set == null ? null : set.assignment());
  }
}
