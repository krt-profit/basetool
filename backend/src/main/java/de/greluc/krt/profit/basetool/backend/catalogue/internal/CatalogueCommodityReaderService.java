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
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCommodityFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCommodityReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueResourceGroupFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueResourceTypeFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the facts of every commodity for the exchange catalogue snapshot, each with its resource
 * group path and its resource type (REQ-CATX-019); UEX-only columns, mining evidence and game texts
 * other than the display name stay behind.
 */
@Service
@RequiredArgsConstructor
class CatalogueCommodityReaderService implements CatalogueCommodityReader {

  private final CatalogueCommodityFactsRepository commodities;

  @NotNull
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public List<CatalogueCommodityFacts> allCommodities() {
    List<Material> rows = commodities.findAllCommodities();
    Map<UUID, Material> byId =
        rows.stream().collect(Collectors.toMap(Material::getId, Function.identity()));
    Map<UUID, MaterialCategory> groups =
        commodities.findAllResourceGroups().stream()
            .collect(Collectors.toMap(MaterialCategory::getId, Function.identity()));
    Map<UUID, CatalogueResourceTypeFacts> types = new HashMap<>();
    for (ResourceType resourceType : commodities.findAllResourceTypes()) {
      types.put(resourceType.getP4kUuid(), type(resourceType));
    }
    return rows.stream().map(row -> facts(row, byId, groups, types)).toList();
  }

  /**
   * Builds one commodity's facts.
   *
   * @param row the commodity
   * @param byId every commodity by id
   * @param groups every resource group by id
   * @param types every resource type by P4K GUID
   * @return the facts
   */
  @NotNull
  private static CatalogueCommodityFacts facts(
      @NotNull Material row,
      @NotNull Map<UUID, Material> byId,
      @NotNull Map<UUID, MaterialCategory> groups,
      @NotNull Map<UUID, CatalogueResourceTypeFacts> types) {
    P4kValueOrigins origins = row.getP4kValueOrigins();
    MaterialType type = row.getType();
    UUID refinedId = idOf(row.getRefinedMaterial());
    Material refined = refinedId == null ? null : byId.get(refinedId);
    UUID groupId = idOf(row.getCategory());
    return new CatalogueCommodityFacts(
        row.getId(),
        row.getP4kUuid(),
        row.getName(),
        new CatalogueAttested<>(
            type == null ? null : type.name(),
            CatalogueAttested.of(origins, P4kCommodityReconciler.TYPE, type).origin()),
        CatalogueAttested.of(origins, P4kCommodityReconciler.DENSITY, row.getDensityGramPerCc()),
        CatalogueAttested.of(origins, P4kCommodityReconciler.SUBTYPE, row.getP4kSubtypeUuid()),
        CatalogueAttested.of(origins, P4kReportColumns.REFINED_MATERIAL, refinedId),
        refined == null ? null : refined.getP4kUuid(),
        CatalogueAttested.of(origins, P4kReportColumns.RESOURCE_GROUP, groupId),
        path(groupId, groups),
        row.getP4kSubtypeUuid() == null ? null : types.get(row.getP4kSubtypeUuid()),
        Boolean.TRUE.equals(row.getIsVisible()) && !row.isSourcelessHidden(),
        row.getP4kDeletedAt(),
        row.getP4kHiddenAt(),
        row.getScwikiUuid() != null,
        row.getScwikiDeletedAt());
  }

  /**
   * Builds one resource type's facts.
   *
   * @param type the resource type
   * @return the facts
   */
  @NotNull
  private static CatalogueResourceTypeFacts type(@NotNull ResourceType type) {
    P4kValueOrigins origins = type.getP4kValueOrigins();
    return new CatalogueResourceTypeFacts(
        type.getId(),
        type.getP4kUuid(),
        CatalogueAttested.of(origins, P4kReportColumns.CLASS_NAME, type.getClassName()),
        CatalogueAttested.of(
            origins,
            P4kResourceTypeReconciler.VALIDATE_DEFAULT_CARGO_BOX,
            type.getValidateDefaultCargoBox()),
        type.getCargoContainers().stream()
            .map(container ->
                new CatalogueResourceTypeFacts.CargoContainer(
                    container.slot(),
                    container.entityClassGuid(),
                    container.p4kValueOrigin() == null
                        ? P4kValueOrigin.ENCRYPTED
                        : container.p4kValueOrigin()))
            .toList(),
        type.getP4kDeletedAt(),
        type.getP4kHiddenAt());
  }

  /**
   * Walks from a resource group to its root, stopping at a group seen before.
   *
   * @param groupId the commodity's group id, or {@code null}
   * @param groups every resource group by id
   * @return the group, then each parent up to the root; empty without a group
   */
  @NotNull
  private static List<CatalogueResourceGroupFacts> path(
      @Nullable UUID groupId, @NotNull Map<UUID, MaterialCategory> groups) {
    List<CatalogueResourceGroupFacts> path = new ArrayList<>();
    Set<UUID> seen = new HashSet<>();
    UUID next = groupId;
    while (next != null && seen.add(next)) {
      MaterialCategory group = groups.get(next);
      if (group == null) {
        break;
      }
      P4kValueOrigins origins = group.getP4kValueOrigins();
      UUID parentId = idOf(group.getParent());
      path.add(
          new CatalogueResourceGroupFacts(
              group.getId(),
              group.getP4kUuid(),
              CatalogueAttested.of(origins, P4kReportColumns.CLASS_NAME, group.getClassName()),
              CatalogueAttested.of(origins, P4kReportColumns.PARENT_ID, parentId).origin()));
      next = parentId;
    }
    return path;
  }

  /**
   * Reads an entity's id without loading it.
   *
   * @param entity the entity, a lazy reference included, or {@code null}
   * @return its id, or {@code null}
   */
  @Nullable
  private static UUID idOf(@Nullable AbstractEntity<UUID> entity) {
    return entity == null ? null : entity.getId();
  }
}
