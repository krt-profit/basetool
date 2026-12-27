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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Builds small random catalogues whose records of the kinds that move between rows share few GUIDs,
 * names and class names, so a run renames, adopts, merges, repeats and drops them (REQ-P4K-007). A
 * blueprint mostly keeps its recipe from one catalogue to the next, so a new name of a material or
 * item is often all that changes in it.
 */
@RequiredArgsConstructor
final class P4kRandomCatalogues {

  private static final UUID AEGIS = UUID.fromString("cf4a74bf-eb2c-462a-9b78-f7f2724c31d2");
  private static final UUID ARMS_BLUEPRINT =
      UUID.fromString("0037f308-adfc-4c4e-994f-cd477e895aab");
  private static final String CATEGORIES = "definitions.blueprintCategories";

  /** The words a ship's playability is drawn from, half of them for a flyable one. */
  private static final List<String> PLAYABILITY =
      List.of("player", "player", "player", "mission", "ai", "special");

  /** The kinds whose records a catalogue may list twice. */
  private static final List<P4kKind> REPEATABLE =
      List.of(
          P4kKind.MANUFACTURER,
          P4kKind.ITEM,
          P4kKind.SHIP,
          P4kKind.COMMODITY,
          P4kKind.RESOURCE_GROUP,
          P4kKind.BLUEPRINT_CATEGORY,
          P4kKind.BLUEPRINT);

  /** The random choices. */
  @NotNull private final P4kRandomDraws draws;

  /** The recipe each blueprint had in the last catalogue that listed it. */
  private final Map<UUID, Recipe> recipes = new HashMap<>();

  /**
   * What a random blueprint costs.
   *
   * @param item the item it takes
   * @param quantity how many of the item
   * @param resource the type of the material it takes
   */
  private record Recipe(@NotNull UUID item, int quantity, @NotNull UUID resource) {}

  /**
   * Builds the next catalogue.
   *
   * @return the catalogue tree
   */
  @NotNull
  ObjectNode next() {
    ObjectNode root = P4kTestCatalogues.tree();
    manufacturers(root);
    items(root);
    ships(root);
    resourceGroups(root);
    resourceTypes(root);
    commodities(root);
    categories(root);
    blueprints(root);
    if (draws.oneIn(4)) {
      P4kRepeatedRecords.repeat(root, draws.of(REPEATABLE));
    }
    return root;
  }

  private void manufacturers(@NotNull ObjectNode root) {
    for (UUID guid : draws.some(P4kRandomDraws.MAKERS)) {
      P4kReducedRecords.copyManufacturer(
          root, AEGIS, guid, "TEST_" + draws.name("Maker"), draws.name("RM").replace(" ", ""));
      P4kReducedRecords.name(
          root,
          P4kReducedRecords.manufacturerLocalization(root, guid),
          "name",
          draws.name("Maker"),
          null);
    }
  }

  private void items(@NotNull ObjectNode root) {
    for (UUID guid : draws.some(P4kRandomDraws.ITEMS)) {
      P4kReducedRecords.copyItem(root, P4kTestCatalogues.SHIELD, guid, draws.className("Item"));
      P4kReducedRecords.itemName(root, guid, draws.name("Item"));
      P4kReducedRecords.itemManufacturer(root, guid, draws.of(P4kRandomDraws.MAKERS));
    }
  }

  private void ships(@NotNull ObjectNode root) {
    for (UUID guid : draws.some(P4kRandomDraws.SHIPS)) {
      ObjectNode ship =
          P4kReducedRecords.copyShip(
              root, P4kTestCatalogues.PLAYER_SHIP, guid, draws.className("Ship"));
      P4kReducedRecords.name(root, ship, "name", draws.name("Ship"), null);
      ship.put("playability", draws.of(PLAYABILITY));
      P4kReducedRecords.shipManufacturer(root, guid, draws.of(P4kRandomDraws.MAKERS));
    }
  }

  private void resourceGroups(@NotNull ObjectNode root) {
    for (UUID guid : draws.some(P4kRandomDraws.GROUPS)) {
      UUID parent = draws.oneIn(2) ? draws.of(P4kRandomDraws.GROUPS) : null;
      P4kCommodityFixtures.resourceGroup(
          root,
          guid,
          draws.className("Group"),
          draws.name("Group"),
          null,
          guid.equals(parent) ? null : parent);
    }
  }

  private void resourceTypes(@NotNull ObjectNode root) {
    for (UUID guid : draws.some(P4kRandomDraws.TYPES)) {
      P4kCommodityFixtures.resourceType(
          root, guid, draws.className("Type"), draws.name("Material"), groupOrNone());
    }
  }

  private void commodities(@NotNull ObjectNode root) {
    for (UUID guid : draws.some(P4kRandomDraws.COMMODITIES)) {
      P4kCommodityFixtures.commodity(
          root,
          guid,
          draws.className("Commodity"),
          draws.name("Material"),
          draws.of(P4kRandomDraws.TYPES),
          draws.of(P4kRandomDraws.GROUPS));
    }
  }

  @Nullable
  private UUID groupOrNone() {
    return draws.oneIn(4) ? null : draws.of(P4kRandomDraws.GROUPS);
  }

  private void categories(@NotNull ObjectNode root) {
    JsonNode first = P4kReducedRecords.rows(root, CATEGORIES).get(0);
    String guid = P4kReducedRecords.text(first, "guid");
    for (UUID added : draws.some(P4kRandomDraws.CATEGORIES)) {
      P4kReducedRecords.copy(root, CATEGORIES, "guid", String.valueOf(guid), added.toString())
          .put("className", draws.className("Category"));
    }
  }

  private void blueprints(@NotNull ObjectNode root) {
    for (UUID guid : draws.some(P4kRandomDraws.BLUEPRINTS)) {
      P4kReducedRecords.copyBlueprint(root, ARMS_BLUEPRINT, guid, draws.className("Blueprint"));
      P4kReducedRecords.blueprintPresentation(root, guid)
          .put("category", draws.of(P4kRandomDraws.CATEGORIES).toString())
          .put("producedItem", draws.of(P4kRandomDraws.ITEMS).toString());
      Recipe recipe =
          recipes.compute(guid, (_, last) -> last == null || draws.oneIn(4) ? recipe() : last);
      ObjectNode tier = P4kReducedRecords.blueprintTiers(root, guid).getFirst();
      P4kReducedRecords.meaning(P4kReducedRecords.cost(tier, 0, 0))
          .removeAll()
          .put("type", "item")
          .put("itemGuid", recipe.item().toString())
          .put("quantityUnits", recipe.quantity())
          .put("minQuality", 0);
      P4kReducedRecords.meaning(P4kReducedRecords.cost(tier, 1, 0))
          .put("resourceGuid", recipe.resource().toString());
    }
  }

  @NotNull
  private Recipe recipe() {
    return new Recipe(
        draws.of(P4kRandomDraws.ITEMS), 1 + draws.below(3), draws.of(P4kRandomDraws.TYPES));
  }
}
