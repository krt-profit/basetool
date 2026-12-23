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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCommodityDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kResourceGroupDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kResourceTypeCargoContainer;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kResourceTypeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Builds the commodities, the resource groups and the resource types: {@code
 * definitions.commodities} joined with {@code projections.commodityPresentation}, {@code
 * definitions.resourceGroups} joined with {@code projections.resourceGroupParents}, and {@code
 * definitions.resourceTypes}.
 */
final class P4kReducedResources {

  /** The commodity records. */
  static final String COMMODITIES = "definitions.commodities";

  /** The presented commodity fields. */
  static final String PRESENTATION = "projections.commodityPresentation";

  /** The resource groups. */
  static final String GROUPS = "definitions.resourceGroups";

  /** The parent of each resource group. */
  static final String PARENTS = "projections.resourceGroupParents";

  /** The resource types. */
  static final String TYPES = "definitions.resourceTypes";

  /** The datasets this part reads. */
  static final Set<String> PATHS = Set.of(COMMODITIES, PRESENTATION, GROUPS, PARENTS, TYPES);

  /** The field holding a record's GUID. */
  private static final String GUID = "guid";

  private final List<Identity> commodities = new ArrayList<>();
  private final Map<String, JsonNode> presentations = new HashMap<>();
  private final List<Identity> groups = new ArrayList<>();
  private final Map<String, P4kSourced<String>> parents = new HashMap<>();
  private final List<Function<P4kReducedTexts, P4kResourceTypeDto>> types = new ArrayList<>();

  /**
   * The identity fields of a record, with the text id of its name.
   *
   * @param guid the GUID
   * @param className the record name
   * @param recordPath the record path
   * @param origin the origin of the GUID, the record name and the record path
   * @param nameId the text id of the name with its origin
   */
  private record Identity(
      @Nullable String guid,
      @Nullable String className,
      @Nullable String recordPath,
      @NotNull P4kValueOrigin origin,
      @NotNull P4kSourced<String> nameId) {

    /**
     * Reads the identity of a definition row.
     *
     * @param row the row
     * @return the identity
     */
    @NotNull
    static Identity of(@NotNull JsonNode row) {
      return new Identity(
          P4kReducedCells.text(row.get(GUID)),
          P4kReducedCells.text(row.get("className")),
          P4kReducedCells.text(row.get("recordPath")),
          P4kReducedCells.identityOrigin(row),
          P4kReducedCells.sourcedText(row.get("name")));
    }
  }

  /**
   * Takes one row.
   *
   * @param path one of {@link #PATHS}
   * @param row the row
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    switch (path) {
      case COMMODITIES -> commodities.add(Identity.of(row));
      case PRESENTATION -> {
        String guid = P4kReducedCells.text(row.get("commodityGuid"));
        if (guid != null) {
          presentations.putIfAbsent(guid, row);
        }
      }
      case GROUPS -> groups.add(Identity.of(row));
      case PARENTS -> {
        String guid = P4kReducedCells.text(row.get(GUID));
        if (guid != null && !parents.containsKey(guid)) {
          parents.put(guid, P4kReducedCells.sourcedLink(row.get("parent")));
        }
      }
      case TYPES -> {
        Identity identity = Identity.of(row);
        JsonNode groupsNode = row.get("groupGuids");
        List<String> groupGuids = P4kReducedCells.links(groupsNode);
        P4kValueOrigin groupsOrigin = P4kReducedCells.strictest(groupsNode);
        P4kSourced<Boolean> validateDefaultCargoBox =
            P4kReducedCells.sourcedBool(row.get("validateDefaultCargoBox"));
        List<P4kResourceTypeCargoContainer> containers =
            cargoContainers(row.get("defaultCargoContainers"));
        types.add(texts ->
            new P4kResourceTypeDto(
                identity.guid(),
                identity.className(),
                identity.recordPath(),
                identity.origin(),
                texts.resolve(identity.nameId()),
                groupGuids,
                groupsOrigin,
                validateDefaultCargoBox,
                containers));
      }
      default -> throw new IllegalArgumentException("Not a resource dataset: " + path);
    }
  }

  /**
   * Builds the commodities in the order of {@code definitions.commodities}.
   *
   * @param texts the text tables
   * @return the commodities
   */
  @NotNull
  List<P4kCommodityDto> commodities(@NotNull P4kReducedTexts texts) {
    List<P4kCommodityDto> out = new ArrayList<>(commodities.size());
    for (Identity commodity : commodities) {
      JsonNode presentation = commodity.guid() == null ? null : presentations.get(commodity.guid());
      JsonNode fields = P4kReducedCells.value(presentation);
      out.add(
          new P4kCommodityDto(
              commodity.guid(),
              commodity.className(),
              commodity.recordPath(),
              commodity.origin(),
              texts.resolve(P4kReducedCells.sourcedText(fields.get("name"))),
              texts.resolve(P4kReducedCells.sourcedText(fields.get("description"))),
              P4kReducedCells.sourcedLink(fields.get("typeGuid")),
              P4kReducedCells.sourcedLink(fields.get("subtypeGuid")),
              P4kReducedCells.sourcedNumber(fields.get("densityGramsPerCubicCentimetre")),
              P4kReducedCells.sourcedLink(fields.get("refinedSubtypeGuid"))));
    }
    return out;
  }

  /**
   * Builds the resource groups in the order of {@code definitions.resourceGroups}.
   *
   * @param texts the text tables
   * @param complete whether the catalogue lists the parent of every group
   * @return the resource groups
   */
  @NotNull
  List<P4kResourceGroupDto> groups(@NotNull P4kReducedTexts texts, boolean complete) {
    P4kSourced<String> unlisted = P4kSourced.missing(complete ? P4kGap.UNSTATED : P4kGap.UNKNOWN);
    return groups.stream()
        .map(group ->
            new P4kResourceGroupDto(
                group.guid(),
                group.className(),
                group.recordPath(),
                group.origin(),
                texts.resolve(group.nameId()),
                group.guid() == null ? unlisted : parents.getOrDefault(group.guid(), unlisted)))
        .toList();
  }

  /**
   * Builds the resource types in the order of {@code definitions.resourceTypes}.
   *
   * @param texts the text tables
   * @return the resource types
   */
  @NotNull
  List<P4kResourceTypeDto> types(@NotNull P4kReducedTexts texts) {
    return types.stream().map(type -> type.apply(texts)).toList();
  }

  /**
   * Reads the default cargo containers of a resource type, keeping a slot without an entity class
   * and the GUID of an entity class the catalogue lacks.
   *
   * @param node the type's container list, or {@code null}
   * @return the containers in the catalogue's order; {@code null} when the catalogue states no list
   */
  @Nullable
  private static List<P4kResourceTypeCargoContainer> cargoContainers(@Nullable JsonNode node) {
    if (!P4kReducedCells.value(node).isArray()) {
      return null;
    }
    List<P4kResourceTypeCargoContainer> containers = new ArrayList<>();
    for (JsonNode cell : P4kReducedCells.elements(node)) {
      JsonNode entry = P4kReducedCells.value(cell);
      containers.add(
          new P4kResourceTypeCargoContainer(
              P4kReducedCells.sourcedText(entry.get("slot")),
              P4kReducedCells.sourcedText(P4kReducedCells.child(entry.get("entityClass"), GUID)),
              P4kReducedCells.strictest(cell)));
    }
    return containers;
  }
}
