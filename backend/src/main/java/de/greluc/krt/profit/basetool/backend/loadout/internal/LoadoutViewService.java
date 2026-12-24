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
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogueReader;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads a member's loadouts resolved against the current Build (REQ-LOADOUT-024). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LoadoutViewService {

  private final LoadoutRepository loadouts;
  private final LoadoutShips ships;
  private final LoadoutEquipmentStore store;
  private final LoadoutEquipmentRules rules;
  private final LoadoutCatalogueReader catalogueReader;
  private final CraftingRecipeReader recipeReader;

  /**
   * Resolves one of the member's loadouts. It writes nothing.
   *
   * @param userId the member's {@code app_user.id}
   * @param loadoutId the loadout
   * @return every listed slot with the part that counts, the entries without a slot and the paint
   * @throws NotFoundException when no ship of the member has such a loadout
   */
  public @NotNull LoadoutViewDto view(@NotNull UUID userId, @NotNull UUID loadoutId) {
    Loadout loadout =
        Entities.require(loadouts.findHeldBy(loadoutId, userId), LoadoutService.LOADOUT_NOT_FOUND);
    LoadoutPreviewDto resolved =
        resolved(userId, ships.held(userId, loadout.getShipId()), store.of(loadout));
    return new LoadoutViewDto(
        loadoutId,
        resolved.shipId(),
        resolved.shipTypeId(),
        loadout.getEquipmentVersion(),
        loadout.getBuildVersion(),
        resolved.dormant(),
        resolved.paint(),
        resolved.slots(),
        resolved.withoutSlot());
  }

  /**
   * Resolves the slots of one of the member's ships as the member holds them at present, unsaved
   * changes included; without any it is the default loadout. It writes nothing.
   *
   * @param userId the member's {@code app_user.id}
   * @param shipId the ship
   * @param request the slots, the paint and the weapon assignments
   * @return every listed slot with the part that counts, the entries without a slot and the paint
   * @throws NotFoundException when the member has no such ship
   * @throws LoadoutRefusedException when the catalogue lacks a named item, a slot is named twice or
   *     a quality is not allowed
   */
  public @NotNull LoadoutPreviewDto preview(
      @NotNull UUID userId, @NotNull UUID shipId, @NotNull LoadoutPreviewRequest request) {
    return resolved(
        userId,
        ships.held(userId, shipId),
        LoadoutRequests.assembled(request.entries(), request.assignments(), request.paintItemId()));
  }

  private @NotNull LoadoutPreviewDto resolved(
      @NotNull UUID userId, @NotNull Ship ship, @NotNull LoadoutEquipment equipment) {
    UUID shipTypeId = ship.getShipType().getId();
    boolean dormant = !ships.carriesLoadouts(ship);
    LoadoutCatalogue catalogue =
        dormant
            ? catalogueReader.read(Set.of(), equipment.itemIds())
            : rules.catalogueOf(shipTypeId, equipment);
    LoadoutViewMapper mapper =
        new LoadoutViewMapper(
            catalogue,
            recipeReader.recipesOf(equipment.parts(SlotEntry::crafted)),
            recipeReader.ownedBlueprints(userId, equipment.parts(_ -> true)),
            equipment.assignments());
    ResolvedLoadout resolved =
        dormant
            ? new ResolvedLoadout(List.of(), List.copyOf(equipment.entries().values()), null)
            : LoadoutResolver.resolve(shipTypeId, equipment, catalogue);
    return new LoadoutPreviewDto(
        ship.getId(),
        shipTypeId,
        dormant,
        LoadoutViewMapper.paint(resolved.paint()),
        mapper.slots(resolved),
        mapper.unplaced(resolved.withoutSlot()));
  }
}
