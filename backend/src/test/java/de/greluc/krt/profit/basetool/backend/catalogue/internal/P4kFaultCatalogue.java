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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The valid catalogue the faults of a {@link P4kFaultPlan} are put into: the fixture with a row in
 * every dataset the reader maps, and with copies of the records that hold many values.
 */
final class P4kFaultCatalogue {

  /** How many copies there are of what holds many values, so that an import tries many faults. */
  private static final int SPECIMENS = 3;

  /** The record index of the first copied resistance record, which no other record has. */
  private static final long FIRST_RESISTANCE = 20_000_000;

  /** The record index of the first copied blueprint, which no other record has. */
  private static final int FIRST_BLUEPRINT = 30_000_000;

  /** The record index of the first copied blueprint pool, which no other record has. */
  private static final int FIRST_POOL = 40_000_000;

  /** The record index of the first copied loading rule, which no other record has. */
  private static final int FIRST_LOADING_RULE = 50_000_000;

  /** The values of a combat base. */
  private static final String BULLET = "/model/value/values";

  /** The damage of a combat base. */
  private static final String DAMAGE = BULLET + "/damage";

  /** The datasets that state how long loading takes and what it costs. */
  private static final List<String> LOADING_RULES =
      List.of("configurations.cargoLoadingGlobals", "configurations.shopCommodityGlobals");

  /** The datasets with a row of an item the fixture does not list, which nobody reads. */
  private static final List<String> WITH_UNLISTED =
      List.of(
          "configurations.facilities",
          "configurations.miningLasers",
          "configurations.turretHealth");

  /** The first RSI id no pledge of the fixture has. */
  private static final int FIRST_STORE_ID = 999_000;

  private final ObjectNode root = P4kTestCatalogues.tree();

  /** Completes the fixture. */
  P4kFaultCatalogue() {
    P4kFaultValues values = new P4kFaultValues(root);
    values.complete();
    values.mount(addSpecimens());
    completeDamage();
    addLists();
    addPools();
    completeStarmap();
    addStoreSlugs();
    removeUnlisted();
    P4kPowerPoolFixtures.addNetwork(root, P4kTestCatalogues.PLAYER_SHIP, "FixedPowerPool");
    values.limitPowerPool();
  }

  /**
   * Returns the catalogue.
   *
   * @return the envelope
   */
  @NotNull
  ObjectNode tree() {
    return root;
  }

  /** Adds the copies of the specimen, each with a loadout of its own. */
  @NotNull
  private List<UUID> addSpecimens() {
    List<UUID> items = new ArrayList<>();
    P4kCellSpecimen specimen = new P4kCellSpecimen();
    ArrayNode loadouts = P4kReducedRecords.rows(root, P4kCatalogue.LOADOUTS);
    ObjectNode loadout =
        (ObjectNode)
            loadouts
                .valueStream()
                .max(Comparator.comparingInt(one -> one.toString().length()))
                .orElseThrow();
    for (int copy = 0; copy < SPECIMENS; copy++) {
      UUID item = UUID.randomUUID();
      items.add(item);
      specimen.addTo(
          root,
          item,
          P4kCellSpecimen.FIRST_RECORD + (long) copy * P4kCellSpecimen.RECORDS,
          List.of());
      P4kReducedRecords.itemName(root, item, "Krt Specimen " + copy);
      addResistance(item, FIRST_RESISTANCE + copy);
      addBlueprint(item, FIRST_BLUEPRINT + copy);
      loadouts.add(loadout.deepCopy().put("entityKind", "item").put("entityGuid", item.toString()));
    }
    return items;
  }

  /** Gives every bullet of the specimens the damage of the fixture's, which states each channel. */
  private void completeDamage() {
    ArrayNode bases = P4kReducedRecords.rows(root, "projections.weaponCombatBases");
    JsonNode damage = bases.get(0).at(DAMAGE);
    bases.forEach(base -> {
      if (base.at(DAMAGE).isObject()) {
        ((ObjectNode) base.at(BULLET)).set("damage", damage.deepCopy());
      }
    });
  }

  /** Gives an item a resistance record of its own, a copy of the one its suit armour links. */
  private void addResistance(@NotNull UUID item, long record) {
    ObjectNode link =
        (ObjectNode)
            P4kReducedRecords.value(
                P4kReducedRecords.row(
                        root, "configurations.suitArmor", "ownerGuid", item.toString())
                    .get("damageResistance"));
    String linked = P4kReducedRecords.text(link, "guid");
    ArrayNode macros = P4kReducedRecords.rows(root, "definitions.damageResistanceMacros");
    ObjectNode macro =
        (ObjectNode)
            macros
                .valueStream()
                .filter(row -> linked.equals(P4kReducedRecords.text(row.get("source"), "guid")))
                .findFirst()
                .orElseThrow()
                .deepCopy();
    String guid = UUID.randomUUID().toString();
    ((ObjectNode) link.get("guid")).put("value", guid);
    ((ObjectNode) link.get("targetRecordIndex")).put("value", record);
    ((ObjectNode) macro.at("/source/guid")).put("value", guid);
    ((ObjectNode) macro.at("/source/recordIndex")).put("value", record);
    macros.add(macro);
  }

  /** Copies the first blueprint of the fixture for another produced item. */
  private void addBlueprint(@NotNull UUID item, int record) {
    ObjectNode blueprint = copyFirst("definitions.blueprints");
    ((ObjectNode) blueprint.get("guid")).put("value", UUID.randomUUID().toString());
    ((ObjectNode) blueprint.get("recordIndex")).put("value", record);
    ((ObjectNode) blueprint.get("className")).put("value", "BP_CRAFT_krt_" + record);
    ObjectNode tier = copyFirst(P4kReducedRecords.BLUEPRINT_TIERS);
    ((ObjectNode) tier.get("blueprint")).put("recordIndex", record);
    ObjectNode presentation = copyFirst("projections.blueprintPresentation");
    ((ObjectNode) presentation.get("blueprint")).put("recordIndex", record);
    ((ObjectNode) presentation.get("producedItem")).put("value", item.toString());
  }

  @NotNull
  private ObjectNode copyFirst(@NotNull String path) {
    ArrayNode rows = P4kReducedRecords.rows(root, path);
    ObjectNode copy = (ObjectNode) rows.get(0).deepCopy();
    rows.add(copy);
    return copy;
  }

  /** Copies the records with a value that holds many: scenarios, perk lists and loading rules. */
  private void addLists() {
    for (int copy = 0; copy < SPECIMENS; copy++) {
      for (String path : List.of("contractScenarios", "definitions.reputationPerks")) {
        ((ObjectNode) copyFirst(path).get("guid")).put("value", UUID.randomUUID().toString());
      }
      for (String path : LOADING_RULES) {
        ObjectNode rule = copyFirst(path);
        ((ObjectNode) rule.get("guid")).put("value", UUID.randomUUID().toString());
        ((ObjectNode) rule.get("recordIndex")).put("value", FIRST_LOADING_RULE + copy);
      }
    }
  }

  /** Copies the first blueprint pool with its weight and its reward source. */
  private void addPools() {
    String first =
        P4kReducedRecords.text(
            P4kReducedRecords.rows(root, "definitions.blueprintPools").get(0), "guid");
    for (int copy = 0; copy < SPECIMENS; copy++) {
      String guid = UUID.randomUUID().toString();
      ObjectNode pool = copyFirst("definitions.blueprintPools");
      ((ObjectNode) pool.get("guid")).put("value", guid);
      ((ObjectNode) pool.get("recordIndex")).put("value", FIRST_POOL + copy);
      addToPool("projections.blueprintPoolWeights", "/pool", "recordIndex", first, copy, guid);
      addToPool(
          "declarations.blueprintRewardSources",
          "/pool/value",
          "targetRecordIndex",
          first,
          copy,
          guid);
    }
  }

  /** Copies the row that links a pool for a copy of that pool. */
  private void addToPool(
      @NotNull String path,
      @NotNull String link,
      @NotNull String index,
      @NotNull String linked,
      int copy,
      @NotNull String guid) {
    ArrayNode rows = P4kReducedRecords.rows(root, path);
    ObjectNode row =
        (ObjectNode)
            rows.valueStream()
                .filter(one -> linked.equals(P4kReducedRecords.text(one.at(link), "guid")))
                .findFirst()
                .orElseThrow()
                .deepCopy();
    ((ObjectNode) row.at(link + "/guid")).put("value", guid);
    ((ObjectNode) row.at(link + '/' + index)).put("value", FIRST_POOL + copy);
    rows.add(row);
  }

  /** Gives the first starmap objects an amenity and a jump gate each. */
  private void completeStarmap() {
    ArrayNode objects = P4kReducedRecords.rows(root, P4kReducedRecords.STARMAP_OBJECTS);
    for (int copy = 0; copy < SPECIMENS; copy++) {
      String amenity = UUID.randomUUID().toString();
      P4kReducedRecords.rows(root, "definitions.starmapAmenities")
          .addObject()
          .put("guid", amenity)
          .put("name", "Krt Clinic " + copy);
      ObjectNode object = (ObjectNode) objects.get(copy);
      object
          .putArray("amenities")
          .addObject()
          .put("guid", amenity)
          .put("recordPath", "records/krt");
      P4kStarmapFixtures.addGate(root, P4kReducedRecords.text(object, "guid"), "M");
    }
  }

  /** Names the first ships in the store. */
  private void addStoreSlugs() {
    ArrayNode ships = P4kReducedRecords.rows(root, P4kReducedRecords.SHIPS);
    for (int copy = 0; copy < SPECIMENS; copy++) {
      P4kReducedRecords.rows(root, P4kReducedRecords.STORE_SLUGS)
          .addObject()
          .put("rsiId", FIRST_STORE_ID + copy)
          .put("slug", "krt-slug-" + copy)
          .put("storeName", "Krt Store Name " + copy)
          .put("className", "KRT_Class_" + copy)
          .put("shipGuid", P4kReducedRecords.text(ships.get(copy), "guid"))
          .put("retired", false);
    }
  }

  /** Takes the rows of unlisted items away, so that every fault meets a row somebody reads. */
  private void removeUnlisted() {
    Set<UUID> listed = Set.copyOf(P4kReducedRecords.keys(root, P4kReducedRecords.ITEMS, "guid"));
    for (String path : WITH_UNLISTED) {
      P4kReducedRecords.rows(root, path)
          .removeIf(
              row -> !listed.contains(UUID.fromString(P4kReducedRecords.text(row, "ownerGuid"))));
    }
  }
}
