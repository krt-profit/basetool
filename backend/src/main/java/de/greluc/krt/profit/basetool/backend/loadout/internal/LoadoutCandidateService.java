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

import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftingRecipeReader;
import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityEffect;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCandidate;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCandidateReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemValuesReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPort;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPartDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lists what a member can choose for a slot or as the paint (REQ-LOADOUT-028). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LoadoutCandidateService {

  private final LoadoutShips ships;
  private final LoadoutEquipmentRules rules;
  private final LoadoutCandidateReader candidateReader;
  private final LoadoutItemValuesReader valuesReader;
  private final CraftingRecipeReader recipeReader;

  /**
   * Lists the parts a slot takes, each with its own values. It writes nothing.
   *
   * @param userId the member's {@code app_user.id}
   * @param shipId the ship
   * @param request the slot and the slots the member sets at present
   * @return the parts a save would accept, for a fixed slot its factory part only
   * @throws NotFoundException when the member has no such ship
   * @throws LoadoutRefusedException when the ship's type carries no loadouts, the catalogue lacks a
   *     named item or no member can set the slot
   */
  public @NotNull LoadoutCandidatesDto candidates(
      @NotNull UUID userId, @NotNull UUID shipId, @NotNull LoadoutCandidatesRequest request) {
    UUID shipTypeId = ships.heldCarrying(userId, shipId).getShipType().getId();
    LoadoutEquipment equipment =
        LoadoutEquipment.of(LoadoutRequests.entries(request.entries()), List.of(), null);
    ResolvedLoadout resolved =
        LoadoutResolver.resolve(shipTypeId, equipment, rules.catalogueOf(shipTypeId, equipment));
    ResolvedSlot slot = settable(request.slot(), resolved);
    List<LoadoutCandidate> offered =
        candidateReader.candidates(shipTypeId, slot.path(), partAbove(slot, resolved));
    Set<UUID> items =
        offered.stream().map(candidate -> candidate.item().id()).collect(Collectors.toSet());
    Map<UUID, LoadoutItemValues> values = valuesReader.read(items);
    Map<UUID, Boolean> owned = recipeReader.ownedBlueprints(userId, items);
    return new LoadoutCandidatesDto(
        slot.path(),
        offered.stream()
            .map(candidate ->
                new LoadoutCandidateDto(
                    LoadoutPartDto.of(candidate.item()),
                    candidate.factoryOccupant(),
                    candidate.fit().verdict(),
                    owned.get(candidate.item().id()),
                    valuesOf(slot, candidate.item(), values)))
            .toList());
  }

  /**
   * Lists the paints of one of the member's ships.
   *
   * @param userId the member's {@code app_user.id}
   * @param shipId the ship
   * @return the paints by name
   * @throws NotFoundException when the member has no such ship
   */
  public @NotNull @Unmodifiable List<LoadoutPartDto> paints(
      @NotNull UUID userId, @NotNull UUID shipId) {
    return candidateReader.paints(ships.held(userId, shipId).getShipType().getId()).stream()
        .map(LoadoutPartDto::of)
        .toList();
  }

  private static @NotNull ResolvedSlot settable(
      @NotNull String slot, @NotNull ResolvedLoadout resolved) {
    ResolvedSlot found = resolved.settableSlots().get(SlotEntry.key(slot));
    if (found == null) {
      throw new LoadoutRefusedException(
          LoadoutProblemCode.LOADOUT_SLOT_NOT_SETTABLE, List.of(slot));
    }
    return found;
  }

  /**
   * Finds the part a slot belongs to.
   *
   * @param slot the slot
   * @param resolved the loadout
   * @return the part mounted at the port above, or {@code null} for a port of the ship
   */
  private static @Nullable UUID partAbove(
      @NotNull ResolvedSlot slot, @NotNull ResolvedLoadout resolved) {
    int end = slot.path().lastIndexOf(LoadoutPort.PATH_SEPARATOR);
    if (end < 0) {
      return null;
    }
    String above = SlotEntry.key(slot.path().substring(0, end));
    AtomicReference<UUID> part = new AtomicReference<>();
    resolved.walk(port -> {
      if (SlotEntry.key(port.path()).equals(above)) {
        part.set(port.itemId());
      }
    });
    return part.get();
  }

  private static @NotNull LoadoutValuesDto valuesOf(
      @NotNull ResolvedSlot slot,
      @NotNull LoadoutItem item,
      @NotNull Map<UUID, LoadoutItemValues> values) {
    CountedPart alone =
        new CountedPart(
            slot.mounting(item),
            values.getOrDefault(item.id(), LoadoutItemValues.NONE),
            QualityEffect.NONE,
            false);
    return LoadoutValuesDto.of(List.of(alone), List.of(), null, null);
  }
}
