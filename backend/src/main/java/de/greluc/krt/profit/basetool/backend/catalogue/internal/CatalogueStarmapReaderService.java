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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueStarmapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueStarmapReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the facts of every starmap object for the exchange catalogue snapshots (REQ-CATX-026); the
 * names, the {@code hide_in_starmap} flag and the admin's override stay behind, the latter two
 * reduced to the computed visibility.
 */
@Service
@RequiredArgsConstructor
class CatalogueStarmapReaderService implements CatalogueStarmapReader {

  private final StarmapObjectRepository objects;
  private final StarmapVisibility visibility;

  @NotNull
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public List<CatalogueStarmapObjectFacts> allStarmapObjects() {
    List<StarmapObject> rows = objects.findAll();
    Map<UUID, UUID> guidById = new HashMap<>();
    rows.forEach(row -> guidById.put(row.getId(), row.getP4kUuid()));
    Set<String> liveSystems = visibility.liveSystems();
    return rows.stream().map(row -> facts(row, guidById, liveSystems)).toList();
  }

  /**
   * Builds one object's facts.
   *
   * @param row the object
   * @param guidById every object's P4K GUID by Basetool id
   * @param liveSystems the normalised names of the live-available UEX star systems
   * @return the facts
   */
  @NotNull
  private static CatalogueStarmapObjectFacts facts(
      @NotNull StarmapObject row,
      @NotNull Map<UUID, UUID> guidById,
      @NotNull Set<String> liveSystems) {
    P4kValueOrigins origins = row.getP4kValueOrigins();
    return new CatalogueStarmapObjectFacts(
        row.getId(),
        row.getP4kUuid(),
        CatalogueAttested.of(origins, P4kReportColumns.CLASS_NAME, row.getClassName()),
        CatalogueAttested.of(origins, "record_path", row.getRecordPath()),
        CatalogueAttested.of(origins, "type", row.getType()),
        CatalogueAttested.of(origins, P4kReportColumns.PARENT_ID, row.getParentId()),
        guidOf(row.getParentId(), guidById),
        CatalogueAttested.of(origins, "star_system", row.getStarSystem()),
        CatalogueAttested.of(origins, "position_x", row.getPositionX()),
        CatalogueAttested.of(origins, "position_y", row.getPositionY()),
        CatalogueAttested.of(origins, "position_z", row.getPositionZ()),
        CatalogueAttested.of(origins, "storage_slots", row.getStorageSlots()),
        CatalogueAttested.of(origins, "storage_visible_to_player", row.getStorageVisibleToPlayer()),
        CatalogueAttested.of(origins, "storage_lawful", row.getStorageLawful()),
        CatalogueAttested.of(origins, "storage_impound_location", row.getStorageImpoundLocation()),
        CatalogueAttested.of(origins, "storage_inventory_id", row.getStorageInventoryId()),
        guidOf(row.getStorageInventoryId(), guidById),
        StarmapVisibility.isVisible(row, liveSystems),
        row.getVisibilityOverride() == StarmapVisibilityOverride.HIDDEN,
        row.getP4kDeletedAt(),
        row.getP4kHiddenAt());
  }

  /**
   * Finds the P4K GUID of a linked object.
   *
   * @param id the linked object's Basetool id, or {@code null}
   * @param guidById every object's P4K GUID by Basetool id
   * @return the GUID, or {@code null} without a link or for an object the Basetool does not hold
   */
  @Nullable
  private static UUID guidOf(@Nullable UUID id, @NotNull Map<UUID, UUID> guidById) {
    return id == null ? null : guidById.get(id);
  }
}
