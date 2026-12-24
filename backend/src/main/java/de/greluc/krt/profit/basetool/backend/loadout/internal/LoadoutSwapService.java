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
import de.greluc.krt.profit.basetool.backend.catalogue.api.RetiredGameItemException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPartDto;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Works out what a new part on a slot takes over from the one it replaces: every part below whose
 * port exists by name on the new part and accepts it (REQ-LOADOUT-006). It writes nothing.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LoadoutSwapService {

  private final LoadoutRepository loadouts;
  private final LoadoutShips ships;
  private final LoadoutEquipmentRules rules;

  /**
   * Plans a swap on the slots as the editor holds them.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @param request the slots at present and the slot with its new part
   * @return the slots after the swap and the parts that are not taken over
   * @throws NotFoundException when no ship of the member has such a loadout, or the catalogue no
   *     such item
   * @throws RetiredGameItemException when the new part is retired
   * @throws LoadoutRefusedException when the loadout is dormant, or the slot takes no part or not
   *     this one
   */
  public @NotNull LoadoutSwapDto plan(
      @NotNull UUID userId, @NotNull UUID loadoutId, @NotNull LoadoutSwapRequest request) {
    Loadout loadout =
        Entities.require(loadouts.findHeldBy(loadoutId, userId), LoadoutService.LOADOUT_NOT_FOUND);
    UUID shipTypeId = ships.heldCarrying(userId, loadout.getShipId()).getShipType().getId();
    LoadoutEquipment current =
        slots(request.entries().stream().map(LoadoutRequests::entry).toList());
    SlotEntry swap = LoadoutRequests.entry(request.swap());
    ResolvedLoadout before =
        LoadoutResolver.resolve(shipTypeId, current, rules.catalogueOf(shipTypeId, current));
    List<SlotEntry> carried = partsBelow(swap.key(), before);

    List<SlotEntry> wanted = new ArrayList<>(untouched(swap.key(), current, before));
    wanted.add(swap);
    List<SlotEntry> candidates = new ArrayList<>(wanted);
    candidates.addAll(carried);
    LoadoutEquipment candidate = slots(candidates);
    LoadoutCatalogue catalogue = rules.catalogueOf(shipTypeId, candidate);
    ResolvedLoadout after = LoadoutResolver.resolve(shipTypeId, candidate, catalogue);
    wanted.remove(swap);
    wanted.addAll(LoadoutEquipmentRules.fitting(List.of(swap), after));

    Map<String, PlacedEntry> placed = after.placedByKey();
    List<SlotPartDto> dropped = new ArrayList<>();
    for (SlotEntry part : carried) {
      PlacedEntry place = placed.get(part.key());
      if (place == null || place.judged().stale()) {
        dropped.add(part.named(catalogue));
      } else {
        wanted.add(place.spelled());
      }
    }
    return new LoadoutSwapDto(
        slots(wanted).entries().values().stream().map(LoadoutDtos::entry).toList(), dropped);
  }

  /**
   * Lists the parts mounted below a slot. A factory part counts as one whose origin is not stated;
   * a slot the member emptied holds none.
   *
   * @param key the slot's key
   * @param resolved the loadout before the swap
   * @return the parts as entries, in game order
   */
  private static @NotNull List<SlotEntry> partsBelow(
      @NotNull String key, @NotNull ResolvedLoadout resolved) {
    List<SlotEntry> parts = new ArrayList<>();
    resolved.walk(slot -> {
      String slotKey = SlotEntry.key(slot.path());
      if (!slot.settable() || slotKey.equals(key) || !SlotEntry.atOrBelow(slotKey, key)) {
        return;
      }
      if (slot.entry() != null && slot.entry().entry().itemId() != null) {
        parts.add(slot.entry().entry());
      } else if (slot.itemId() != null) {
        parts.add(new SlotEntry(slot.path(), slot.itemId(), Provenance.UNKNOWN));
      }
    });
    return parts;
  }

  /**
   * Lists the entries a swap leaves as they are: those beside the slot, and those below it that
   * have no slot already.
   *
   * @param key the slot's key
   * @param current the entries before the swap
   * @param resolved the loadout before the swap
   * @return the entries that stay
   */
  private static @NotNull List<SlotEntry> untouched(
      @NotNull String key, @NotNull LoadoutEquipment current, @NotNull ResolvedLoadout resolved) {
    return current.entries().values().stream()
        .filter(entry ->
            !SlotEntry.atOrBelow(entry.key(), key)
                || (!entry.key().equals(key) && resolved.withoutSlot().contains(entry)))
        .toList();
  }

  private static @NotNull LoadoutEquipment slots(@NotNull List<SlotEntry> entries) {
    return LoadoutEquipment.of(entries, List.of(), null);
  }
}
