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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The resource group of a material no commodity record of the run reconciles, taken from the {@code
 * ResourceType} it stands for (REQ-P4K-073): the type of its SC Wiki UUID or stored {@code
 * subtypeGuid} (G1), else the only type of its reduced name (G2). Only a live material without a
 * resource group, or with an admin category, takes one; a placeholder group ({@link
 * P4kResourceTypes}) is never taken.
 */
final class P4kMaterialTypeGroups {

  /** Non-instantiable holder of the rule. */
  private P4kMaterialTypeGroups() {}

  /**
   * Collects the resource groups the materials without one need, so the run creates them.
   *
   * @param materials the stored materials
   * @param types the catalogue's resource types
   * @param rows what the rows hold within the run
   * @return the GUIDs of the groups their types name
   */
  @NotNull
  @Unmodifiable
  static Set<UUID> needed(
      @NotNull Collection<Material> materials,
      @NotNull P4kResourceTypes types,
      @NotNull P4kRunRows rows) {
    Set<UUID> needed = new HashSet<>();
    for (Material material : materials) {
      P4kResourceTypes.Type type =
          needsGroup(material, rows) ? groupingType(material, types, rows) : null;
      UUID group = type == null ? null : type.groupGuid();
      if (group != null) {
        needed.add(group);
      }
    }
    return Set.copyOf(needed);
  }

  /**
   * Gives each material without a resource group the group of its type, reported as {@code CHANGED
   * category_id}, and attests the group's origin (REQ-P4K-085); a preview writes nothing.
   *
   * @param materials the materials no commodity record of the run reconciled
   * @param types the catalogue's resource types
   * @param context the run, whose resource groups are reconciled
   * @return the ids of the saved materials that take a group
   */
  @NotNull
  @Unmodifiable
  static Set<UUID> assign(
      @NotNull Collection<Material> materials,
      @NotNull P4kResourceTypes types,
      @NotNull P4kImportContext context) {
    P4kRunRows rows = context.getRows();
    Set<UUID> grouped = new HashSet<>();
    for (Material material : materials) {
      P4kResourceTypes.Type type =
          needsGroup(material, rows) ? groupingType(material, types, rows) : null;
      UUID guid = type == null ? null : type.groupGuid();
      MaterialCategory group = guid == null ? null : context.resourceGroup(guid.toString());
      if (type == null || group == null || material.getId() == null) {
        continue;
      }
      MaterialCategory current = material.getCategory();
      context
          .getReport()
          .changed(
              P4kKind.COMMODITY,
              P4kMaterialRecord.of(material, context),
              P4kReportColumns.RESOURCE_GROUP,
              current == null ? null : rows.name(current),
              rows.name(group));
      if (context.isApply()) {
        material.setCategory(group);
        material.setP4kValueOrigins(
            material
                .getP4kValueOrigins()
                .confirm(
                    P4kReportColumns.RESOURCE_GROUP,
                    material.getCategory(),
                    group,
                    type.groupOrigin()));
      }
      grouped.add(material.getId());
    }
    return Set.copyOf(grouped);
  }

  /**
   * Whether a material lacks a resource group the import may give it: it is live and its group is
   * none or an admin category.
   *
   * @param material the material
   * @param rows what the rows hold within the run
   * @return {@code true} when the type's group is written
   */
  private static boolean needsGroup(@NotNull Material material, @NotNull P4kRunRows rows) {
    return !material.isP4kRetired() && !rows.isLeaving(material) && !rows.isGrouped(material);
  }

  /**
   * Returns the type a material stands for when that type names the group the material may take.
   *
   * @param material the material
   * @param types the resource types
   * @param rows what the material holds within the run
   * @return the type, or {@code null} when the material stands for no type or its type only for a
   *     placeholder group; its {@code groupGuid} is {@code null} when no single group lists it
   */
  @Nullable
  private static P4kResourceTypes.Type groupingType(
      @NotNull Material material, @NotNull P4kResourceTypes types, @NotNull P4kRunRows rows) {
    P4kResourceTypes.Type type = types.typeOf(material, rows);
    return type == null || type.placeholder() ? null : type;
  }

  /**
   * Whether the catalogue's files know a material: it holds a listed commodity's GUID, or it stands
   * for a {@code ResourceType} of the catalogue that no placeholder group lists (REQ-P4K-074).
   *
   * @param material the material
   * @param listed the GUIDs of the catalogue's commodity records
   * @param types the resource types
   * @param rows what the material holds within the run
   * @return {@code false} for a material the game files lack
   */
  static boolean isKnown(
      @NotNull Material material,
      @NotNull Set<UUID> listed,
      @NotNull P4kResourceTypes types,
      @NotNull P4kRunRows rows) {
    UUID guid = rows.p4kUuid(material);
    if (guid != null && listed.contains(guid)) {
      return true;
    }
    P4kResourceTypes.Type type = types.typeOf(material, rows);
    return type != null && !type.placeholder();
  }
}
