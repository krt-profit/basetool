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

package de.greluc.krt.profit.basetool.backend.catalogue;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kTestCatalogues;
import de.greluc.krt.profit.basetool.backend.kernel.GameMedia;
import de.greluc.krt.profit.basetool.backend.kernel.GameText;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Every catalogue column filled from a game text carries {@link GameText}, and no column carries
 * both classes (REQ-P4K-033). The reduced p4kx catalogue keeps its game texts in the table {@code
 * texts.gameTexts}, which its vendored schema marks {@code "x-gameText"}; a record field holds a
 * game text when its value is an id of that table ({@code text:…}), as the reduced fixtures show.
 */
class GameTextClassificationTest {

  /** The catalogue's classes, main sources only. */
  private static final JavaClasses CATALOGUE =
      new ClassFileImporter()
          .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
          .importPackages("de.greluc.krt.profit.basetool.backend.catalogue");

  /**
   * The vendored reduced catalogue schema; its provenance is in {@code p4k/README.md} beside it.
   */
  private static final String SCHEMA = "/p4k/basetool-catalog-reduced.schema.json";

  /** The JSON Pointer prefix of the game-text table in the schema. */
  private static final String GAME_TEXT_TABLE =
      "/properties/catalog/properties/texts/properties/gameTexts/";

  /** The reduced LIVE fixtures whose records name the game texts. */
  private static final List<String> FIXTURES =
      List.of(P4kTestCatalogues.FIXTURE, P4kTestCatalogues.REDUCED_FIXTURE);

  /** The prefix of an id of the game-text table. */
  private static final String GAME_TEXT_ID = "text:";

  /** The family holding the text tables themselves. */
  private static final String TEXTS = "texts";

  /** The field of a dataset object holding its rows. */
  private static final String ROWS = "rows";

  /** The field that marks an object as a cell. */
  private static final String CELL_STATE = "state";

  /** The field of a cell holding its value. */
  private static final String CELL_VALUE = "value";

  /**
   * Description columns no game-data source fills: an admin writes them in the Basetool, so they
   * hold no game text. Each with the writer.
   */
  private static final Map<String, String> ADMIN_AUTHORED =
      Map.of(
          "Location.description", "LocationService, the admin's location form",
          "StarSystem.description", "StarSystemService, the admin's star-system form",
          "FrequencyType.description", "FrequencyTypeService, the admin's frequency-type form",
          "RefiningMethod.description", "RefiningMethodService, the admin's refining-method form",
          "JobType.description", "JobTypeService, the admin's job-type form");

  /**
   * The entity fields filled from a record field that holds a game text, keyed by the field as
   * {@code dataset:path}, where {@code []} steps into a list.
   */
  private static final Map<String, List<String>> IMPORTED_GAME_TEXTS =
      Map.ofEntries(
          Map.entry(
              "definitions.manufacturers:localization.description",
              List.of("Manufacturer.description", "Manufacturer.descriptionDe")),
          Map.entry(
              "definitions.items:components[].value.localization.description",
              List.of("GameItem.descriptionEn", "GameItem.descriptionDe")),
          Map.entry(
              "ships:description", List.of("ShipType.descriptionEn", "ShipType.descriptionDe")),
          Map.entry(
              "projections.commodityPresentation:description", List.of("Material.description")),
          Map.entry(
              "definitions.starmapObjects:name",
              List.of("StarmapObject.name", "StarmapObject.nameDe")),
          Map.entry(
              "definitions.starmapObjects:description",
              List.of("StarmapObject.description", "StarmapObject.descriptionDe")),
          Map.entry(
              "definitions.reputationStandings:displayName",
              List.of("ReputationStanding.name", "ReputationStanding.nameDe")),
          Map.entry(
              "definitions.reputationStandings:perkDescription",
              List.of(
                  "ReputationStanding.perkDescription", "ReputationStanding.perkDescriptionDe")),
          Map.entry(
              "definitions.reputationScopes:displayName",
              List.of("ReputationScope.name", "ReputationScope.nameDe")),
          Map.entry(
              "definitions.factionReputations:displayName",
              List.of("FactionReputation.name", "FactionReputation.nameDe")),
          Map.entry(
              "definitions.reputationPerks:perks[].perk.displayName",
              List.of("ReputationPerk.name", "ReputationPerk.nameDe")),
          Map.entry(
              "definitions.reputationPerks:perks[].perk.displayDescription",
              List.of("ReputationPerk.description", "ReputationPerk.descriptionDe")),
          Map.entry(
              "declarations.blueprintRewardSources:title",
              List.of("BlueprintPoolRewardSource.title", "BlueprintPoolRewardSource.titleDe")),
          Map.entry("projections.contracts:title", List.of("GameContract.title")),
          Map.entry("projections.contracts:missionType", List.of("GameContract.missionType")),
          Map.entry("projections.contracts:contractor", List.of("GameContract.contractor")),
          Map.entry(
              "projections.contracts:pickupPlaces[].place", List.of("GameContractPlace.name")),
          Map.entry(
              "projections.contracts:offeredAt.locations[].place",
              List.of("GameContractPlace.name")),
          Map.entry(
              "projections.missionTitles:description.key", List.of("GameContract.description")));

  /** The record fields holding a game text that the Basetool does not store. */
  private static final Set<String> NOT_IMPORTED =
      Set.of(
          "definitions.items:components[].value.displayType",
          "projections.commodityPresentation:displayType",
          "definitions.reputationScopes:description",
          "definitions.factionReputations:entityDescription",
          "definitions.factionReputations:hostilityParams.markerParams.description.reference",
          "definitions.factionReputations:alliedParams.markerParams.description.reference",
          "definitions.factions:description.reference",
          "projections.contracts:faction.displayName",
          "projections.contracts:giverFaction.faction.displayName",
          "projections.missionTitles:title.key");

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  @Test
  void everyDescriptionColumnIsAGameTextOrAdminAuthored() {
    Set<String> unclassified = new TreeSet<>();
    Set<String> descriptions = new TreeSet<>();
    for (JavaField field : entityFields()) {
      if (!field.getName().toLowerCase(Locale.ROOT).startsWith("description")) {
        continue;
      }
      String name = name(field);
      descriptions.add(name);
      if (!field.isAnnotatedWith(GameText.class) && !ADMIN_AUTHORED.containsKey(name)) {
        unclassified.add(name);
      }
    }
    assertThat(unclassified).as("description columns without @GameText").isEmpty();
    assertThat(descriptions)
        .as("every admin-authored column exists")
        .containsAll(ADMIN_AUTHORED.keySet());
  }

  @Test
  void anAdminAuthoredColumnIsNoGameText() {
    assertThat(entityFields())
        .filteredOn(field -> ADMIN_AUTHORED.containsKey(name(field)))
        .noneMatch(field -> field.isAnnotatedWith(GameText.class));
  }

  @Test
  void theVendoredSchemaMarksTheGameTextTable() {
    Set<String> pointers =
        gameTextPointers(MAPPER.readTree(P4kTestCatalogues.resourceBytes(SCHEMA)));

    assertThat(pointers)
        .isNotEmpty()
        .allSatisfy(pointer -> assertThat(pointer).startsWith(GAME_TEXT_TABLE));
    assertThat(pointers)
        .anyMatch(pointer -> pointer.contains("/en/properties/displayText/"))
        .anyMatch(pointer -> pointer.contains("/de/properties/displayText/"));
  }

  @Test
  void everyFieldFilledFromAGameTextCarriesGameText() {
    Set<String> gameTexts = new TreeSet<>();
    for (String fixture : FIXTURES) {
      gameTexts.addAll(gameTextFields(MAPPER.readTree(P4kTestCatalogues.resourceBytes(fixture))));
    }

    assertThat(
            violations(
                gameTexts,
                IMPORTED_GAME_TEXTS,
                NOT_IMPORTED,
                annotatedFields(),
                entityFieldNames()))
        .isEmpty();
  }

  @Test
  void aRecordFieldHoldsAGameText_whenItsValueIsAnIdOfTheGameTextTable() {
    JsonNode planted =
        MAPPER.readTree(
            """
            {"catalog": {
              "texts": {"gameTexts": [{"id": "text:1:@lore"}]},
              "things": [{"lore": {"state": "present", "value": "text:1:@lore"}}],
              "definitions": {"others": {"rows": [
                {"name": "name:2:@name", "parts": [{"label": "text:3:@label"}]}]}}}}
            """);

    assertThat(gameTextFields(planted))
        .containsExactlyInAnyOrder("things:lore", "definitions.others:parts[].label");
  }

  @Test
  void aGameTextOnAnUnannotatedColumnFails() {
    List<String> violations =
        violations(
            Set.of("things:lore", "things:tagline"),
            Map.of("things:lore", List.of("Thing.lore")),
            Set.of("gone:text"),
            Set.of(),
            Set.of("Thing.lore"));

    assertThat(violations)
        .containsExactlyInAnyOrder(
            "things:lore fills Thing.lore, which lacks @GameText",
            "things:tagline is a game text the mapping does not list",
            "gone:text is listed but holds no game text in the fixtures");
  }

  @Test
  void noColumnCarriesBothClasses() {
    assertThat(entityFields())
        .noneMatch(field ->
            field.isAnnotatedWith(GameText.class) && field.isAnnotatedWith(GameMedia.class));
  }

  @Test
  void noColumnCarriesGameMedia() {
    assertThat(entityFields()).noneMatch(field -> field.isAnnotatedWith(GameMedia.class));
  }

  /**
   * Checks the mapping of the record fields holding game texts onto the entity fields.
   *
   * @param gameTexts the record fields holding a game text, as {@code dataset:path}
   * @param imported the entity fields each imported game-text field fills
   * @param notImported the game-text fields the Basetool does not store
   * @param annotated the entity fields that carry {@code @GameText}, as {@code Entity.field}
   * @param existing every entity field, as {@code Entity.field}
   * @return one message per violation; empty when the mapping holds
   */
  private static @NotNull List<String> violations(
      @NotNull Set<String> gameTexts,
      @NotNull Map<String, List<String>> imported,
      @NotNull Set<String> notImported,
      @NotNull Set<String> annotated,
      @NotNull Set<String> existing) {
    Set<String> out = new TreeSet<>();
    for (String field : gameTexts) {
      if (!imported.containsKey(field) && !notImported.contains(field)) {
        out.add(field + " is a game text the mapping does not list");
      }
    }
    Set<String> listed = new TreeSet<>(imported.keySet());
    listed.addAll(notImported);
    for (String field : listed) {
      if (!gameTexts.contains(field)) {
        out.add(field + " is listed but holds no game text in the fixtures");
      }
    }
    imported.forEach((field, columns) -> {
      for (String column : columns) {
        if (!existing.contains(column)) {
          out.add(field + " fills " + column + ", which does not exist");
        } else if (!annotated.contains(column)) {
          out.add(field + " fills " + column + ", which lacks @GameText");
        }
      }
    });
    return List.copyOf(out);
  }

  /**
   * Lists the record fields of a reduced catalogue whose value is a game-text id.
   *
   * @param root the envelope around {@code catalog}
   * @return the fields as {@code dataset:path}, sorted
   */
  private static @NotNull Set<String> gameTextFields(@NotNull JsonNode root) {
    Set<String> out = new TreeSet<>();
    for (Map.Entry<String, JsonNode> member : root.path("catalog").properties()) {
      String name = member.getKey();
      JsonNode value = member.getValue();
      if (TEXTS.equals(name)) {
        continue;
      }
      if (value.isArray()) {
        rows(name, value, out);
      } else if (value.isObject()) {
        for (Map.Entry<String, JsonNode> child : value.properties()) {
          JsonNode dataset = child.getValue();
          rows(name + "." + child.getKey(), dataset.isObject() ? dataset.path(ROWS) : dataset, out);
        }
      }
    }
    return out;
  }

  /**
   * Collects the game-text fields of one dataset's rows.
   *
   * @param dataset the dataset path
   * @param rows the rows; a node that is no array holds none
   * @param out the collected fields
   */
  private static void rows(
      @NotNull String dataset, @NotNull JsonNode rows, @NotNull Set<String> out) {
    if (rows.isArray()) {
      for (JsonNode row : rows) {
        collectTexts(dataset, row, "", out);
      }
    }
  }

  /**
   * Collects the game-text fields below one value, looking through cells to their values.
   *
   * @param dataset the dataset path
   * @param node the value, or {@code null}
   * @param path the field path of the value within its row
   * @param out the collected fields
   */
  private static void collectTexts(
      @NotNull String dataset,
      @Nullable JsonNode node,
      @NotNull String path,
      @NotNull Set<String> out) {
    JsonNode value =
        node != null && node.isObject() && node.has(CELL_STATE) ? node.get(CELL_VALUE) : node;
    if (value == null) {
      return;
    }
    if (value.isString() && value.stringValue().startsWith(GAME_TEXT_ID)) {
      out.add(dataset + ":" + path);
    } else if (value.isObject()) {
      for (Map.Entry<String, JsonNode> member : value.properties()) {
        collectTexts(
            dataset,
            member.getValue(),
            path.isEmpty() ? member.getKey() : path + "." + member.getKey(),
            out);
      }
    } else if (value.isArray()) {
      for (JsonNode element : value) {
        collectTexts(dataset, element, path + "[]", out);
      }
    }
  }

  /**
   * Lists the JSON Pointers of every schema node marked {@code "x-gameText": true}.
   *
   * @param schema the schema
   * @return the pointers, sorted
   */
  private static @NotNull Set<String> gameTextPointers(@NotNull JsonNode schema) {
    Set<String> out = new TreeSet<>();
    collectPointers(schema, "", out);
    return out;
  }

  /**
   * Collects the game-text pointers below one node.
   *
   * @param node the node
   * @param pointer its JSON Pointer
   * @param out the collected pointers
   */
  private static void collectPointers(
      @NotNull JsonNode node, @NotNull String pointer, @NotNull Set<String> out) {
    if (node.isObject()) {
      if (node.path("x-gameText").asBoolean(false)) {
        out.add(pointer);
      }
      for (Map.Entry<String, JsonNode> member : node.properties()) {
        String token = member.getKey().replace("~", "~0").replace("/", "~1");
        collectPointers(member.getValue(), pointer + "/" + token, out);
      }
    } else if (node.isArray()) {
      for (int i = 0; i < node.size(); i++) {
        collectPointers(node.get(i), pointer + "/" + i, out);
      }
    }
  }

  /**
   * Names the entity fields that carry {@code @GameText}.
   *
   * @return the names, as {@code Entity.field}
   */
  private static @NotNull Set<String> annotatedFields() {
    Set<String> out = new TreeSet<>();
    for (JavaField field : entityFields()) {
      if (field.isAnnotatedWith(GameText.class)) {
        out.add(name(field));
      }
    }
    return out;
  }

  /**
   * Names every entity field.
   *
   * @return the names, as {@code Entity.field}
   */
  private static @NotNull Set<String> entityFieldNames() {
    Set<String> out = new TreeSet<>();
    entityFields().forEach(field -> out.add(name(field)));
    return out;
  }

  /**
   * Lists the fields of every catalogue entity and of every type an entity embeds.
   *
   * @return the fields
   */
  private static @NotNull List<JavaField> entityFields() {
    return CATALOGUE.stream()
        .filter(
            type -> type.isAnnotatedWith(Entity.class) || type.isAnnotatedWith(Embeddable.class))
        .map(JavaClass::getFields)
        .flatMap(Set::stream)
        .toList();
  }

  /**
   * Names a field as {@code Entity.field}.
   *
   * @param field the field
   * @return the name
   */
  private static @NotNull String name(@NotNull JavaField field) {
    return field.getOwner().getSimpleName() + "." + field.getName();
  }
}
