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

import static java.nio.charset.StandardCharsets.UTF_8;

import de.greluc.krt.profit.basetool.backend.catalogue.api.City;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StoragePlaceCreateRequest;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Builds the starmap objects of a test catalogue and the UEX location rows they link to
 * (REQ-P4K-034…038).
 *
 * @param starSystems the UEX star systems
 * @param planets the UEX planets
 * @param cities the UEX cities
 */
record P4kStarmapFixtures(
    @NotNull StarSystemRepository starSystems,
    @NotNull PlanetRepository planets,
    @NotNull CityRepository cities) {

  /** The UEX name of the test star system; no other test uses it. */
  static final String SYSTEM = "Krtstanton";

  /** The record index of the gate entity's owner. */
  private static final int GATE_OWNER = 990_185;

  /** The GUID of the gate entity's owner. */
  static final String GATE_OWNER_GUID = "5a000000-0000-4000-8000-000000990185";

  /** The jump configurations of the gate entities. */
  static final String JUMP_CONFIGURATIONS = "configurations.jumpPointConfigurations";

  /** The placed jump points. */
  static final String JUMP_ENDPOINTS = "placements.jumpEndpoints";

  /** The jurisdictions, which the trimmed fixture does not list. */
  static final String JURISDICTIONS = "definitions.jurisdictions";

  /** The fields of a record a test may add to an object; one it leaves out states none. */
  private static final List<String> STATED_FIELDS =
      List.of(
          "quantumTravelData",
          "blockTravel",
          "navIcon",
          "amenities",
          "affiliation",
          "jurisdiction");

  /**
   * Returns a stored object as an admin sees it.
   *
   * @param object the object
   * @return its id and its GUID
   */
  @NotNull
  static SeenStarmapObject seen(@NotNull StarmapObject object) {
    return new SeenStarmapObject(Objects.requireNonNull(object.getId()), object.getP4kUuid());
  }

  /**
   * Builds an admin's request for a storage place on an object.
   *
   * @param object the object
   * @param name the place's name
   * @return the request
   */
  @NotNull
  static StoragePlaceCreateRequest placeOn(@NotNull StarmapObject object, @NotNull String name) {
    return new StoragePlaceCreateRequest(
        name, null, false, false, Objects.requireNonNull(object.getId()), object.getP4kUuid());
  }

  /**
   * The fixture catalogue with exactly the given starmap objects: each object's record, its type
   * and its placement.
   *
   * @param objects the objects, as {@link #object} builds them
   * @return the catalogue tree
   */
  @NotNull
  static ObjectNode catalogue(@NotNull ObjectNode... objects) {
    ObjectNode root = P4kTestCatalogues.tree();
    ArrayNode records = P4kReducedRecords.rows(root, P4kReducedRecords.STARMAP_OBJECTS);
    ArrayNode placements = P4kReducedRecords.rows(root, P4kReducedRecords.STARMAP_PLACEMENTS);
    records.removeAll();
    placements.removeAll();
    for (ObjectNode object : objects) {
      JsonNode name = object.get("name");
      ObjectNode record =
          records
              .addObject()
              .put("guid", object.get("guid").asString())
              .put("className", object.get("className").asString())
              .put("recordPath", object.get("recordPath").asString())
              .put(
                  "name",
                  P4kReducedRecords.text(
                      root,
                      name.get("key").asString(),
                      P4kReducedRecords.text(name, "en"),
                      P4kReducedRecords.text(name, "de")))
              .put("type", type(root, object.get("type").asString()))
              .put("parent", P4kReducedRecords.text(object, "parentGuid"));
      record.set("hideInStarmap", object.get("hideInStarmap"));
      STATED_FIELDS.forEach(field -> stated(record, object, field));
      ObjectNode placement =
          placements
              .addObject()
              .put("objectGuid", object.get("guid").asString())
              .put("system", object.get("system").asString())
              .put("entityName", P4kReducedRecords.text(object, "entityName"));
      placement.set("position", object.get("position"));
      stated(placement, object, "planetRadius");
      if (object.has("description")) {
        JsonNode description = object.get("description");
        record.put(
            "description",
            P4kReducedRecords.text(
                root,
                description.get("key").asString(),
                P4kReducedRecords.text(description, "en"),
                P4kReducedRecords.text(description, "de")));
      }
    }
    return root;
  }

  /**
   * Copies a field an object states onto its row, an explicit {@code null} for one it leaves out.
   *
   * @param row the row
   * @param object the object
   * @param field the field
   */
  private static void stated(
      @NotNull ObjectNode row, @NotNull ObjectNode object, @NotNull String field) {
    if (object.has(field)) {
      row.set(field, object.get(field));
    } else {
      row.putNull(field);
    }
  }

  /**
   * Builds the catalogue of one object that is a jump gate.
   *
   * @param object the object
   * @param shipSizeCode the size code of the largest ship its gate admits
   * @return the catalogue tree
   */
  @NotNull
  static ObjectNode withGate(@NotNull ObjectNode object, @NotNull String shipSizeCode) {
    ObjectNode root = catalogue(object);
    addGate(root, object.get("guid").asString(), shipSizeCode);
    return root;
  }

  /**
   * Places a jump gate at an object of a catalogue.
   *
   * @param root the catalogue tree
   * @param objectGuid the object's GUID
   * @param shipSizeCode the size code of the largest ship the gate admits
   */
  static void addGate(
      @NotNull ObjectNode root, @NotNull String objectGuid, @NotNull String shipSizeCode) {
    configure(root, 0).put("largestShipSizeCode", shipSizeCode);
    ObjectNode entity =
        P4kReducedRecords.rows(root, JUMP_ENDPOINTS)
            .addObject()
            .put("starmapRecordGuid", objectGuid)
            .putObject("gate")
            .putArray("entities")
            .addObject();
    entity
        .putObject("operatingEntity")
        .put("ownerGuid", GATE_OWNER_GUID)
        .put("ownerRecordIndex", GATE_OWNER);
    operate(entity.putArray("operatingConfigurations"), 0);
  }

  /**
   * Adds a jurisdiction to a catalogue.
   *
   * @param root the catalogue tree
   * @param guid the jurisdiction's GUID
   * @return its row, without a name
   */
  @NotNull
  static ObjectNode addJurisdiction(@NotNull ObjectNode root, @NotNull String guid) {
    ObjectNode definitions = (ObjectNode) P4kReducedRecords.catalog(root).get("definitions");
    if (!definitions.has("jurisdictions")) {
      definitions.putObject("jurisdictions").put("availability", "available").putArray("rows");
    }
    return P4kReducedRecords.rows(root, JURISDICTIONS).addObject().put("guid", guid);
  }

  /**
   * Lets the last gate of a catalogue operate one more jump configuration.
   *
   * @param root the catalogue tree {@link #withGate} built
   * @param ordinal the component ordinal of the configuration
   * @return the configuration, without a size
   */
  @NotNull
  static ObjectNode operateAlso(@NotNull ObjectNode root, int ordinal) {
    ArrayNode endpoints = P4kReducedRecords.rows(root, JUMP_ENDPOINTS);
    operate(
        (ArrayNode)
            endpoints
                .get(endpoints.size() - 1)
                .get("gate")
                .get("entities")
                .get(0)
                .get("operatingConfigurations"),
        ordinal);
    return configure(root, ordinal);
  }

  @NotNull
  private static ObjectNode configure(@NotNull ObjectNode root, int ordinal) {
    return P4kReducedRecords.rows(root, JUMP_CONFIGURATIONS)
        .addObject()
        .put("ownerGuid", GATE_OWNER_GUID)
        .put("ownerRecordIndex", GATE_OWNER)
        .put("componentOrdinal", ordinal);
  }

  private static void operate(@NotNull ArrayNode configurations, int ordinal) {
    configurations.addObject().put("ownerRecordIndex", GATE_OWNER).put("componentOrdinal", ordinal);
  }

  /**
   * Finds or adds the starmap type of a name.
   *
   * @param root the catalogue tree
   * @param name the type's name, e.g. {@code Planet}
   * @return the type's GUID
   */
  @NotNull
  private static String type(@NotNull ObjectNode root, @NotNull String name) {
    ArrayNode types = P4kReducedRecords.rows(root, P4kReducedRecords.STARMAP_TYPES);
    for (JsonNode type : types) {
      if (name.equals(P4kReducedRecords.text(type, "name"))) {
        return P4kReducedRecords.text(type, "guid");
      }
    }
    String guid = UUID.nameUUIDFromBytes(("starmap-type:" + name).getBytes(UTF_8)).toString();
    types
        .addObject()
        .put("guid", guid)
        .put("name", name)
        .putNull("validQuantumTravelDestination")
        .putNull("ignoreAsRoutingObstacle");
    return guid;
  }

  /**
   * A placed starmap object of the test star system, not hidden, as the fields {@link #catalogue}
   * writes into the catalogue's starmap datasets; a test may vary {@code hideInStarmap}, {@code
   * entityName}, {@code system} and {@code position} first.
   *
   * @param guid the GUID
   * @param type the type
   * @param name the English name
   * @param parent the parent's GUID, or {@code null}
   * @return the record
   */
  @NotNull
  static ObjectNode object(
      @NotNull UUID guid, @NotNull String type, @NotNull String name, @Nullable UUID parent) {
    ObjectNode node = P4kTestCatalogues.tree().objectNode();
    node.put("guid", guid.toString());
    node.put("className", name.replace(' ', '_'));
    node.put("recordPath", "libs/foundry/records/starmap/pu/" + name.replace(' ', '_'));
    ObjectNode localised = node.putObject("name");
    localised.put("key", "@" + name.replace(' ', '_'));
    localised.put("en", name);
    localised.put("de", name + " (DE)");
    node.put("type", type);
    if (parent == null) {
      node.putNull("parentGuid");
    } else {
      node.put("parentGuid", parent.toString());
    }
    node.put("hideInStarmap", false);
    node.put("system", SYSTEM.toLowerCase(Locale.ROOT));
    ArrayNode position = node.putArray("position");
    position.add(1.0).add(2.0).add(3.0);
    return node;
  }

  /**
   * Saves a UEX star system.
   *
   * @param name the name
   * @param live whether UEX reports it live-available
   * @return the row
   */
  @NotNull
  StarSystem starSystem(@NotNull String name, boolean live) {
    StarSystem system = new StarSystem();
    system.setName(name);
    system.setIsAvailableLive(live);
    return starSystems.save(system);
  }

  /**
   * Saves a UEX planet.
   *
   * @param name the name
   * @param system the star system's name
   * @return the row
   */
  @NotNull
  Planet planet(@NotNull String name, @NotNull String system) {
    Planet planet = new Planet();
    planet.setName(name);
    planet.setStarSystemName(system);
    return planets.save(planet);
  }

  /**
   * Saves a UEX city.
   *
   * @param name the name
   * @param system the star system's name
   * @param planet the planet's name
   * @return the row
   */
  @NotNull
  City city(@NotNull String name, @NotNull String system, @NotNull String planet) {
    City city = new City();
    city.setName(name);
    city.setStarSystemName(system);
    city.setPlanetName(planet);
    return cities.saveAndFlush(city);
  }
}
