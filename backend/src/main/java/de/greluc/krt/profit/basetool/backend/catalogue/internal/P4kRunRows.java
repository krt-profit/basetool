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

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.IdentityHashMap;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What identifies the catalogue's rows within a run (REQ-P4K-007). An APPLY reads the row it wrote;
 * a preview, which writes nothing, reads what the APPLY's row would hold by then. A step that runs
 * after another one may have written a row reads the row here and not through its getters.
 */
@RequiredArgsConstructor
final class P4kRunRows {

  /** The run whose previewed keys are read. */
  @NotNull private final P4kImportContext context;

  /** The SC Wiki UUID a preview hands from a merged twin to the material that stays. */
  private final IdentityHashMap<Material, UUID> wikiUuids = new IdentityHashMap<>();

  /**
   * Returns the name a material holds within the run.
   *
   * @param material the material
   * @return the name, or {@code null}
   */
  @Nullable
  String name(@NotNull Material material) {
    return context.key(P4kKind.COMMODITY, material, P4kRowKey.NAME, Material::getName);
  }

  /**
   * Returns the name an item holds within the run.
   *
   * @param item the item
   * @return the name, or {@code null}
   */
  @Nullable
  String name(@NotNull GameItem item) {
    return context.key(P4kKind.ITEM, item, P4kRowKey.NAME, GameItem::getName);
  }

  /**
   * Returns the name a resource group holds within the run.
   *
   * @param group the group
   * @return the name, or {@code null}
   */
  @Nullable
  String name(@NotNull MaterialCategory group) {
    return context.key(P4kKind.RESOURCE_GROUP, group, P4kRowKey.NAME, MaterialCategory::getName);
  }

  /**
   * Returns the P4K GUID a material holds within the run.
   *
   * @param material the material
   * @return the GUID, or {@code null}
   */
  @Nullable
  UUID p4kUuid(@NotNull Material material) {
    return context.p4kUuid(P4kKind.COMMODITY, material);
  }

  /**
   * Returns the P4K GUID a resource group holds within the run.
   *
   * @param group the group
   * @return the GUID, or {@code null} for an admin's category
   */
  @Nullable
  UUID p4kUuid(@NotNull MaterialCategory group) {
    return context.p4kUuid(P4kKind.RESOURCE_GROUP, group);
  }

  /**
   * Returns the P4K GUID a starmap object holds within the run.
   *
   * @param object the object
   * @return the GUID, or {@code null}
   */
  @Nullable
  UUID p4kUuid(@NotNull StarmapObject object) {
    return context.p4kUuid(P4kKind.STARMAP_OBJECT, object);
  }

  /**
   * Keeps the SC Wiki UUID a preview hands to a material; an APPLY writes it onto the row.
   *
   * @param material the material that stays
   * @param wikiUuid the UUID of the twin merged into it
   */
  void handWikiUuid(@NotNull Material material, @NotNull UUID wikiUuid) {
    if (!context.isApply()) {
      wikiUuids.put(material, wikiUuid);
    }
  }

  /**
   * Returns the SC Wiki UUID a material holds within the run.
   *
   * @param material the material
   * @return the UUID, or {@code null}
   */
  @Nullable
  UUID wikiUuid(@NotNull Material material) {
    UUID handed = wikiUuids.get(material);
    return handed == null ? material.getScwikiUuid() : handed;
  }

  /**
   * Whether a game source names a material within the run: it holds a P4K GUID, an SC Wiki UUID or
   * a P4K subtype.
   *
   * @param material the material
   * @return {@code false} for a material no game source names
   */
  boolean hasGameSource(@NotNull Material material) {
    return !material.isWithoutGameSource()
        || p4kUuid(material) != null
        || wikiUuid(material) != null;
  }

  /**
   * Whether the run merges a material into another or hides it as retired.
   *
   * @param material the material
   * @return {@code false} for a material that stays
   */
  boolean isLeaving(@NotNull Material material) {
    return context.isMergedAway(P4kKind.COMMODITY, material.getId())
        || context.isRetired(P4kKind.COMMODITY, material.getId());
  }

  /**
   * Whether a sweep marked a material as gone and no record of the run brings it back.
   *
   * @param material the material
   * @return {@code false} for a live or reappeared material
   */
  boolean isDeleted(@NotNull Material material) {
    UUID guid = p4kUuid(material);
    return material.getP4kDeletedAt() != null
        && (guid == null
            || !Objects.equals(material, context.stampedRows(P4kKind.COMMODITY).get(guid)));
  }

  /**
   * Whether members do not see an item after the run, because an administrator or a retirement hid
   * it.
   *
   * @param item the item
   * @return {@code false} for an item shown to members
   */
  boolean isHidden(@NotNull GameItem item) {
    return item.getP4kHiddenAt() != null || context.isRetired(P4kKind.ITEM, item.getId());
  }

  /**
   * Whether the category a material is stored with is a resource group within the run.
   *
   * @param material the material
   * @return {@code false} for a material without a category or in an admin's
   */
  boolean isGrouped(@NotNull Material material) {
    MaterialCategory category = material.getCategory();
    return category != null && p4kUuid(category) != null;
  }

  /**
   * Returns the name a blueprint category shows within the run.
   *
   * @param category the category
   * @return its English name, or its class name while it has none
   */
  @Nullable
  String displayName(@NotNull BlueprintCategory category) {
    return BlueprintCategory.displayName(
        context.key(
            P4kKind.BLUEPRINT_CATEGORY, category, P4kRowKey.NAME, BlueprintCategory::getName),
        context.key(
            P4kKind.BLUEPRINT_CATEGORY,
            category,
            P4kRowKey.CLASS_NAME,
            BlueprintCategory::getClassName));
  }

  /**
   * Returns the class name a starmap object holds within the run.
   *
   * @param object the object
   * @return the class name, or {@code null}
   */
  @Nullable
  String className(@NotNull StarmapObject object) {
    return context.key(
        P4kKind.STARMAP_OBJECT, object, P4kRowKey.CLASS_NAME, StarmapObject::getClassName);
  }

  /**
   * Returns the record path a starmap object holds within the run.
   *
   * @param object the object
   * @return the record path, or {@code null}
   */
  @Nullable
  String recordPath(@NotNull StarmapObject object) {
    return context.key(
        P4kKind.STARMAP_OBJECT, object, P4kRowKey.RECORD_PATH, StarmapObject::getRecordPath);
  }
}
