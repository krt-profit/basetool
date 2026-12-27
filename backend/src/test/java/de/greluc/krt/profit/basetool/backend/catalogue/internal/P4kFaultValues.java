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

import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.cell;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.object;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.text;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** States in the first records of a catalogue the values its fixture leaves out. */
@RequiredArgsConstructor
final class P4kFaultValues {

  /** The position of the port a specimen's freight grid is mounted at. */
  private static final int FREIGHT_PORT = 1;

  /** The edges of a box that holds one SCU, in metres. */
  private static final double[] ONE_SCU = {1.25, 1.25, 1.25};

  private static final String GUID = "guid";
  private static final String CONTRACTS = "projections.contracts";

  /** How many starmap objects get a jurisdiction, so that an import tries several faults. */
  private static final int JURISDICTIONS = 3;

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** The envelope. */
  private final ObjectNode root;

  /** States every value a record of the fixture can hold. */
  void complete() {
    translateTexts();
    completeBlueprints();
    completeResources();
    completeContracts();
    completeReputation();
    completeStarmap();
    ObjectNode ship = P4kReducedRecords.ship(root, P4kTestCatalogues.PLAYER_SHIP);
    set(ship, "itemPortTags", cell("[" + text("Krt_Port") + "]"));
    set(ship, "requiredItemTags", cell("[" + text("Krt_Item") + "]"));
  }

  /** Translates every text that has an English wording only. */
  private void translateTexts() {
    for (String path : List.of(P4kReducedRecords.PUBLIC_NAMES, P4kReducedRecords.GAME_TEXTS)) {
      for (JsonNode row : P4kReducedRecords.rows(root, path)) {
        String english = P4kReducedRecords.displayText(row, "en");
        if (english != null && P4kReducedRecords.displayText(row, "de") == null) {
          JsonNode translations = P4kReducedRecords.value(row.get("translations"));
          set((ObjectNode) translations.get("de"), "displayText", quoted(english + " (DE)"));
        }
      }
    }
  }

  /** Names a category and a blueprint and adds an item and an optional cost to a recipe. */
  private void completeBlueprints() {
    name(first("definitions.blueprintCategories"), "name", "Krt Category");
    ObjectNode presentation = first(P4kReducedRecords.BLUEPRINT_PRESENTATION);
    name(presentation, "name", "Krt Blueprint");
    ObjectNode tier = first(P4kReducedRecords.BLUEPRINT_TIERS);
    ObjectNode item = P4kReducedRecords.costPosition(tier, 0, 1);
    ((ArrayNode) P4kReducedRecords.meaning(P4kReducedRecords.cost(tier, 0)).get("options"))
        .add(item);
    addCost(
        tier,
        item,
        object(
            "type",
            quotedPlain("item"),
            "itemGuid",
            text(P4kReducedRecords.text(presentation, "producedItem")),
            "quantityUnits",
            cell("3"),
            "minQuality",
            cell("5")));
    ObjectNode optional = tier.objectNode().put("tierIndex", 0);
    optional.putObject("root").put("type", "optional").put("index", 0);
    optional.putArray("options");
    ((ArrayNode) tier.get("optional")).add(optional);
    addCost(
        tier,
        optional,
        object(
            "type",
            quotedPlain("resource"),
            "resourceGuid",
            text(P4kTestCatalogues.ASLARITE.toString()),
            "quantityScu",
            cell("0.5"),
            "minQuality",
            cell("7")));
  }

  private static void addCost(
      @NotNull ObjectNode tier, @NotNull ObjectNode position, @NotNull String meaning) {
    ObjectNode cost = P4kReducedRecords.costs(tier).addObject();
    set(cost, "position", cell(position.toString()));
    set(cost, "context", object("quantityMultiplier", cell("2.0"), "modifiers", "[]"));
    set(cost, "meaning", meaning);
  }

  /** Adds a group below another one with a resource type and refines a commodity. */
  private void completeResources() {
    UUID parent = UUID.randomUUID();
    UUID group = UUID.randomUUID();
    String path = "libs/foundry/records/resourcetypedatabase/krt";
    P4kReducedRecords.addResourceGroup(root, parent, "KrtParent", path, "Krt", "Krt DE", null);
    P4kReducedRecords.addResourceGroup(root, group, "KrtGroup", path, "Krt", "Krt DE", parent);
    ObjectNode type =
        P4kReducedRecords.addResourceType(
            root, UUID.randomUUID(), "KrtType", path, "Krt Type", group);
    name(type, "name", "Krt Type");
    ArrayNode commodities = P4kReducedRecords.rows(root, P4kReducedRecords.COMMODITY_PRESENTATION);
    set(
        (ObjectNode) commodities.get(0),
        "refinedSubtypeGuid",
        text(P4kReducedRecords.text(commodities.get(1), "subtypeGuid")));
  }

  /** Links a broker entry to a contract and names the token of a place it needs. */
  private void completeContracts() {
    set(first(CONTRACTS), "brokerEntryGuid", text(UUID.randomUUID().toString()));
    for (JsonNode contract : P4kReducedRecords.rows(root, CONTRACTS)) {
      contract
          .path("locationPrerequisites")
          .forEach(place -> ((ObjectNode) place).put("token", "KrtLocation"));
    }
  }

  /** Gives a faction allies, enemies and perks and describes the perks. */
  private void completeReputation() {
    ArrayNode factions = P4kReducedRecords.rows(root, "definitions.factionReputations");
    ArrayNode perkLists = P4kReducedRecords.rows(root, "definitions.reputationPerks");
    ObjectNode faction = (ObjectNode) factions.get(0);
    link(faction, "allies", factions.get(1));
    link(faction, "enemies", factions.get(2));
    link(faction, "perkReputationRewardList", perkLists.get(0));
    for (JsonNode perkList : perkLists) {
      for (JsonNode entry : P4kReducedRecords.value(perkList.get("perks"))) {
        if (P4kReducedRecords.value(P4kReducedRecords.value(entry).get("perk"))
            instanceof ObjectNode perk) {
          perk.set("displayDescription", perk.get("displayName").deepCopy());
        }
      }
    }
  }

  private static void link(
      @NotNull ObjectNode row, @NotNull String field, @NotNull JsonNode linked) {
    set(row, field, cell("[" + text(P4kReducedRecords.text(linked, GUID)) + "]"));
  }

  /**
   * Gives a placed starmap object a faction, a radius and the storage of another one, and some an
   * icon and a named jurisdiction.
   */
  private void completeStarmap() {
    ArrayNode placements = P4kReducedRecords.rows(root, P4kReducedRecords.STARMAP_PLACEMENTS);
    ObjectNode placement = (ObjectNode) placements.get(0);
    set(placement, "planetRadius", cell("325000.0"));
    String placed = P4kReducedRecords.text(placement, "objectGuid");
    ObjectNode object =
        P4kReducedRecords.row(root, P4kReducedRecords.STARMAP_OBJECTS, GUID, placed);
    set(object, "affiliation", target(UUID.randomUUID().toString()));
    for (int law = 0; law < JURISDICTIONS; law++) {
      ObjectNode ruled =
          P4kReducedRecords.row(
              root,
              P4kReducedRecords.STARMAP_OBJECTS,
              GUID,
              P4kReducedRecords.text(placements.get(law), "objectGuid"));
      String guid = UUID.randomUUID().toString();
      set(ruled, "navIcon", text("KrtIcon" + law));
      set(ruled, "jurisdiction", target(guid));
      ObjectNode jurisdiction = P4kStarmapFixtures.addJurisdiction(root, guid);
      set(jurisdiction, GUID, text(guid));
      name(jurisdiction, "name", "Krt Law " + law);
    }
    set(
        first("placements.locationInventories"),
        "locationRedirects",
        cell(
            "["
                + cell(
                    object(
                        "location",
                        target(placed),
                        "inventoryLocation",
                        target(P4kReducedRecords.text(placements.get(1), "objectGuid"))))
                + "]"));
  }

  @NotNull
  private static String target(@NotNull String guid) {
    return cell(object(GUID, text(guid), "recordPath", text("libs/foundry/records/krt/target")));
  }

  /**
   * Mounts what copies of the specimen are: the cargo grid of each as the freight grid of a ship of
   * its own and one of them as a tank in the player's, and lets each of them fit into a grid.
   *
   * @param items the copies, of which the second becomes a power plant and the last the tank
   */
  void mount(@NotNull List<UUID> items) {
    List<UUID> ships = P4kReducedRecords.keys(root, P4kReducedRecords.SHIPS, GUID);
    for (UUID item : items) {
      UUID ship = ships.get(items.indexOf(item));
      P4kReducedRecords.cargoByPurpose(root, ship, 8.0, 2.0, 1.0, 11.0);
      P4kReducedRecords.cargoMount(root, ship, "freight", FREIGHT_PORT);
      P4kReducedRecords.mountFacility(root, ship, item, P4kCellSpecimen.COMPONENT, FREIGHT_PORT);
      P4kReducedRecords.occupancy(root, item, 1, ONE_SCU);
    }
    set(P4kReducedRecords.attachment(root, items.get(1)), "itemType", text("PowerPlant"));
    set(P4kReducedRecords.attachment(root, items.getLast()), "itemType", text("FuelTank"));
    P4kReducedRecords.addPort(
            P4kReducedRecords.loadout(root, P4kTestCatalogues.PLAYER_SHIP), "krt_tank")
        .put("itemGuid", items.getLast().toString())
        .put("source", "loadout");
  }

  /** Lets the first power pool of the catalogue hold a number of items. */
  void limitPowerPool() {
    JsonNode pools =
        first(P4kPowerPoolFixtures.NETWORKS)
            .at("/resourceNetworkPowerPools/value/itemPools/value/0/value");
    set((ObjectNode) pools, "maxItemCount", cell("2"));
  }

  @NotNull
  private ObjectNode first(@NotNull String path) {
    return (ObjectNode) P4kReducedRecords.rows(root, path).get(0);
  }

  private void name(@NotNull ObjectNode row, @NotNull String field, @NotNull String name) {
    set(row, field, text(P4kReducedRecords.text(root, "@krt_" + field, name, name + " (DE)")));
  }

  private static void set(@NotNull ObjectNode holder, @NotNull String field, @NotNull String json) {
    holder.set(field, MAPPER.readTree(json));
  }

  /** The cell of a text that may hold any character. */
  @NotNull
  private static String quoted(@NotNull String text) {
    return cell(MAPPER.writeValueAsString(text));
  }

  @NotNull
  private static String quotedPlain(@NotNull String word) {
    return '"' + word + '"';
  }
}
