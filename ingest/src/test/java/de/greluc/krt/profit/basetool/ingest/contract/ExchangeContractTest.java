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

package de.greluc.krt.profit.basetool.ingest.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import de.greluc.krt.profit.basetool.ingest.observability.ExchangeRefusals;
import de.greluc.krt.profit.basetool.ingest.relay.ExchangeRelay;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Pins the exchange API v1 contract (REQ-XCH-011, REQ-XCH-025, REQ-XCH-026): every published schema
 * is a valid JSON Schema 2020-12 document at its permanent {@code $id}, every conformance fixture
 * passes or fails as its folder says, the OpenAPI document serves exactly the REQ-XCH-001 routes
 * and references only existing schemas, and the error registry holds unique codes.
 */
class ExchangeContractTest {

  private static final String BASE = "https://ingest.profit-base.online/exchange/v1/schemas/";

  private static final Path SCHEMAS = Path.of("src/main/resources/exchange/v1/schemas");

  private static final Path OPENAPI = Path.of("src/main/resources/api/exchange-v1.openapi.json");

  private static final Path EXAMPLES = Path.of("../docs/exchange/examples/v1");

  private static final Path ERRORS = Path.of("../docs/exchange/errors.md");

  private static final Set<String> ROUTES =
      Set.of(
          "/exchange/v1",
          "/exchange/v1/openapi.json",
          "/exchange/v1/schemas/{name}.schema.json",
          "/exchange/v1/me/installation",
          "/exchange/v1/me/account-check",
          "/exchange/v1/catalog/resolve",
          "/exchange/v1/catalog/locations",
          "/exchange/v1/catalog/manufacturers",
          "/exchange/v1/catalog/manufacturers/v/{version}/{page}",
          "/exchange/v1/catalog/items",
          "/exchange/v1/catalog/items/v/{version}/{page}",
          "/exchange/v1/catalog/blueprints",
          "/exchange/v1/catalog/blueprints/v/{version}/{page}",
          "/exchange/v1/catalog/commodities",
          "/exchange/v1/catalog/commodities/v/{version}/{page}",
          "/exchange/v1/catalog/blueprint-pools",
          "/exchange/v1/catalog/blueprint-pools/v/{version}/{page}",
          "/exchange/v1/catalog/contracts",
          "/exchange/v1/catalog/contracts/v/{version}/{page}",
          "/exchange/v1/catalog/contract-scenarios",
          "/exchange/v1/catalog/contract-scenarios/v/{version}/{page}",
          "/exchange/v1/catalog/factions",
          "/exchange/v1/catalog/factions/v/{version}/{page}",
          "/exchange/v1/catalog/ships",
          "/exchange/v1/catalog/ships/v/{version}/{page}",
          "/exchange/v1/catalog/loadouts",
          "/exchange/v1/catalog/loadouts/v/{version}/{page}",
          "/exchange/v1/catalog/starmap",
          "/exchange/v1/catalog/starmap/v/{version}/{page}",
          "/exchange/v1/catalog/shops",
          "/exchange/v1/catalog/shops/v/{version}/{page}",
          "/exchange/v1/loaner-matrix",
          "/exchange/v1/me/blueprints",
          "/exchange/v1/me/blueprints/changes",
          "/exchange/v1/me/stock",
          "/exchange/v1/me/stock/changes",
          "/exchange/v1/me/ships",
          "/exchange/v1/me/ships/changes",
          "/exchange/v1/me/loaners",
          "/exchange/v1/me/loaners/changes",
          "/exchange/v1/me/loadouts",
          "/exchange/v1/me/loadouts/changes",
          "/exchange/v1/me/loadouts/{id}/notes",
          "/exchange/v1/me/loadouts/{id}/notes/changes",
          "/exchange/v1/me/loadouts/{id}/resolved",
          "/exchange/v1/me/loadouts/take-over",
          "/exchange/v1/me/loadouts/{id}/share",
          "/exchange/v1/me/loadouts/{id}/share/end",
          "/exchange/v1/share-codes/open",
          "/exchange/v1/me/refinery-orders",
          "/exchange/v1/me/refinery-orders/changes",
          "/exchange/v1/me/org-demand",
          "/exchange/v1/me/org-units",
          "/exchange/v1/me/patch-change",
          "/exchange/v1/me/patch-change/home-location",
          "/exchange/v1/org-stock",
          "/exchange/v1/org-stock/changes",
          "/exchange/v1/org-stock/members",
          "/exchange/v1/org-stock/targets",
          "/exchange/v1/me/store-choices/receivers",
          "/exchange/v1/me/store-choices/job-orders",
          "/exchange/v1/me/drafts/blueprints",
          "/exchange/v1/me/drafts/refinery-orders",
          "/exchange/v1/bank/accounts",
          "/exchange/v1/bank/accounts/{id}/bookings",
          "/exchange/v1/bank/accounts/{id}/balance-series",
          "/exchange/v1/bank/queue",
          "/exchange/v1/bank/requests",
          "/exchange/v1/bank/requests/{id}/correction",
          "/exchange/v1/bank/requests/{id}/cancel",
          "/exchange/v1/job-orders",
          "/exchange/v1/job-orders/create-options",
          "/exchange/v1/job-orders/{id}/cancel",
          "/exchange/v1/job-orders/{id}/target",
          "/exchange/v1/job-orders/{id}/comment",
          "/catalog/v1/public/manufacturers",
          "/catalog/v1/public/manufacturers/v/{version}/{page}",
          "/catalog/v1/public/items",
          "/catalog/v1/public/items/v/{version}/{page}",
          "/catalog/v1/public/blueprints",
          "/catalog/v1/public/blueprints/v/{version}/{page}",
          "/catalog/v1/public/commodities",
          "/catalog/v1/public/commodities/v/{version}/{page}",
          "/catalog/v1/public/blueprint-pools",
          "/catalog/v1/public/blueprint-pools/v/{version}/{page}",
          "/catalog/v1/public/contracts",
          "/catalog/v1/public/contracts/v/{version}/{page}",
          "/catalog/v1/public/contract-scenarios",
          "/catalog/v1/public/contract-scenarios/v/{version}/{page}",
          "/catalog/v1/public/factions",
          "/catalog/v1/public/factions/v/{version}/{page}",
          "/catalog/v1/public/ships",
          "/catalog/v1/public/ships/v/{version}/{page}",
          "/catalog/v1/public/loadouts",
          "/catalog/v1/public/loadouts/v/{version}/{page}",
          "/catalog/v1/public/starmap",
          "/catalog/v1/public/starmap/v/{version}/{page}",
          "/exchange/v1/trade-routes/catalog",
          "/exchange/v1/trade-routes/settings",
          "/exchange/v1/trade-routes/jobs/search",
          "/exchange/v1/trade-routes/jobs/{id}",
          "/exchange/v1/trade-routes/jobs/{id}/stop",
          "/exchange/v1/trade-routes/flight",
          "/exchange/v1/trade-routes/flight/history",
          "/exchange/v1/trade-routes/flight/position",
          "/exchange/v1/trade-routes/flight/loading-jobs/{id}",
          "/exchange/v1/trade-routes/flight/marks",
          "/exchange/v1/trade-routes/flight/undo",
          "/exchange/v1/trade-routes/flight/redo",
          "/exchange/v1/trade-routes/flight/finish",
          "/exchange/v1/trade-routes/flight/abandon",
          "/exchange/v1/trade-routes/flight/history/{id}/delete",
          "/exchange/v1/trade-routes/saved-routes",
          "/exchange/v1/trade-routes/saved-routes/{id}",
          "/exchange/v1/trade-routes/saved-routes/{id}/label",
          "/exchange/v1/trade-routes/saved-routes/{id}/content",
          "/exchange/v1/trade-routes/saved-routes/{id}/delete",
          "/exchange/v1/trade-routes/jobs/open-saved",
          "/exchange/v1/trade-routes/jobs/open-shared",
          "/exchange/v1/trade-routes/jobs/replan",
          "/exchange/v1/trade-routes/jobs/optimise",
          "/exchange/v1/trade-routes/jobs/candidates",
          "/exchange/v1/trade-routes/jobs/alternatives",
          "/exchange/v1/trade-routes/stop-ratings",
          "/exchange/v1/trade-routes/stop-ratings/mine",
          "/exchange/v1/trade-routes/stop-ratings/reports",
          "/exchange/v1/trade-routes/stop-ratings/reports/{id}/delete");

  /**
   * Narrowings within v1 the owner accepted as corrections, each with the reason: the schema now
   * refuses what the Basetool has always refused, so no request it newly refuses ever succeeded
   * (REQ-XCH-026).
   */
  private static final Map<String, String> ACCEPTED_NARROWINGS =
      Map.of(
          "refinery-draft.schema.json#/properties/orders/minItems: narrowed from 0 to 1",
          "the backend has always refused an empty orders list with 400 VALIDATION_FAILED",
          "refinery-draft.schema.json#/$defs/order/properties/goods/minItems: narrowed from 0 to 1",
          "the backend has always refused an order with an empty goods list with 400"
              + " VALIDATION_FAILED",
          "refinery-draft.schema.json#/$defs/order/properties/sourceImages/minItems: narrowed from"
              + " 0 to 1",
          "the backend has always refused an order with an empty sourceImages list with 400"
              + " VALIDATION_FAILED");

  private static final Pattern ERROR_ROW =
      Pattern.compile("^\\| `([A-Z][A-Z0-9_]+)` \\| (\\d{3}) \\|", Pattern.MULTILINE);

  private final JsonMapper mapper = JsonMapper.builder().build();

  private final SchemaRegistry registry =
      SchemaRegistry.withDefaultDialect(
          SpecificationVersion.DRAFT_2020_12,
          builder ->
              builder.schemaIdResolvers(
                  resolvers -> resolvers.mapPrefix(BASE, "classpath:exchange/v1/schemas/")));

  @Test
  void everySchemaSitsAtItsPermanentIdAndIsValidAgainstTheMetaSchema() throws IOException {
    Schema meta =
        registry.getSchema(SchemaLocation.of("https://json-schema.org/draft/2020-12/schema"));
    List<Path> files = schemaFiles();
    assertThat(files).hasSizeGreaterThanOrEqualTo(28);
    for (Path file : files) {
      String text = Files.readString(file, StandardCharsets.UTF_8);
      JsonNode node = mapper.readTree(text);
      assertThat(node.path("$schema").asString())
          .as(file.toString())
          .isEqualTo("https://json-schema.org/draft/2020-12/schema");
      assertThat(node.path("$id").asString())
          .as(file.toString())
          .isEqualTo(BASE + file.getFileName());
      assertThat(meta.validate(text, InputFormat.JSON)).as(file.toString()).isEmpty();
    }
  }

  @Test
  void everyReferenceBetweenSchemasResolves() throws IOException {
    for (Path file : schemaFiles()) {
      for (String ref : refs(mapper.readTree(Files.readString(file, StandardCharsets.UTF_8)))) {
        if (ref.startsWith("#")) {
          continue;
        }
        assertResolves(file.toString(), BASE + ref);
      }
    }
  }

  @Test
  void everyFixtureValidatesAsItsFolderSays() throws IOException {
    int checked = 0;
    try (Stream<Path> targets = Files.list(EXAMPLES)) {
      for (Path target : targets.filter(Files::isDirectory).sorted().toList()) {
        Schema schema = registry.getSchema(SchemaLocation.of(locationOf(target)));
        for (Path fixture : jsonFiles(target.resolve("valid"))) {
          assertThat(schema.validate(read(fixture), InputFormat.JSON))
              .as("valid fixture " + fixture)
              .isEmpty();
          checked++;
        }
        for (Path fixture : jsonFiles(target.resolve("invalid"))) {
          assertThat(schema.validate(read(fixture), InputFormat.JSON))
              .as("invalid fixture " + fixture)
              .isNotEmpty();
          checked++;
        }
      }
    }
    assertThat(checked).isGreaterThanOrEqualTo(90);
  }

  @Test
  void theOpenApiDocumentServesExactlyTheSpecifiedRoutes() throws IOException {
    JsonNode doc = mapper.readTree(Files.readString(OPENAPI, StandardCharsets.UTF_8));
    assertThat(doc.path("openapi").asString()).startsWith("3.1.");
    assertThat(new TreeSet<>(doc.path("paths").propertyNames()))
        .containsExactlyInAnyOrderElementsOf(ROUTES);
    for (String route : doc.path("paths").propertyNames()) {
      assertThat(List.of("get", "post"))
          .as("only GET and POST pass the ingest bot filter: " + route)
          .containsAll(doc.path("paths").path(route).propertyNames());
    }
  }

  @Test
  void everySchemaTheOpenApiDocumentNamesExistsAndHasFixturesBothWays() throws IOException {
    JsonNode doc = mapper.readTree(Files.readString(OPENAPI, StandardCharsets.UTF_8));
    Set<String> targets = new TreeSet<>();
    for (String ref : refs(doc)) {
      if (!ref.startsWith(BASE)) {
        continue;
      }
      assertResolves("openapi", ref);
      targets.add(fixtureFolderOf(ref.substring(BASE.length())));
    }
    assertThat(targets).isNotEmpty();
    for (String target : targets) {
      assertThat(jsonFiles(EXAMPLES.resolve(target).resolve("valid"))).as(target).isNotEmpty();
      assertThat(jsonFiles(EXAMPLES.resolve(target).resolve("invalid"))).as(target).isNotEmpty();
    }
  }

  @Test
  void theErrorRegistryHoldsUniqueCodesWithErrorStatuses() throws IOException {
    String text = Files.readString(ERRORS, StandardCharsets.UTF_8);
    String requestErrors = text.substring(0, text.indexOf("## Per-op reasons"));
    Matcher matcher = ERROR_ROW.matcher(requestErrors);
    Set<String> codes = new TreeSet<>();
    while (matcher.find()) {
      assertThat(codes.add(matcher.group(1))).as("duplicate " + matcher.group(1)).isTrue();
      assertThat(matcher.group(2)).as(matcher.group(1)).matches("[45]\\d\\d");
    }
    assertThat(codes)
        .contains(
            "DPOP_REQUIRED",
            "INSTALLATION_REVOKED",
            "CLIENT_VERSION_UNSUPPORTED",
            "MASS_CHANGE_CONFIRMATION_REQUIRED",
            "EXCHANGE_BUDGET_EXHAUSTED",
            "LEGACY_ENDPOINT_GONE")
        .hasSizeGreaterThanOrEqualTo(30);
  }

  @Test
  void everyCodeTheGatewayAnswersOnItsOwnIsRegistered() throws IOException {
    String text = Files.readString(ERRORS, StandardCharsets.UTF_8);
    Matcher matcher = ERROR_ROW.matcher(text.substring(0, text.indexOf("## Per-op reasons")));
    Set<String> registered = new TreeSet<>();
    while (matcher.find()) {
      registered.add(matcher.group(1));
    }
    Set<String> answered = new TreeSet<>(ExchangeRefusals.CODES);
    answered.addAll(
        List.of(
            "SCHEMA_INVALID",
            "BATCH_TOO_LARGE",
            "PAYLOAD_TOO_LARGE",
            "CURSOR_EXPIRED",
            ExchangeRelay.RELAY_FAILED,
            "UNSUPPORTED_MEDIA_TYPE",
            "INTERNAL_ERROR"));
    assertThat(registered).containsAll(answered);
  }

  @Test
  void theSchemasOnlyGrewSinceThePreviousRelease() throws IOException {
    String baselineDir = System.getProperty("exchange.baseline", "");
    Path baseline = Path.of(baselineDir);
    Assumptions.assumeTrue(
        !baselineDir.isBlank() && Files.isDirectory(baseline) && !jsonFiles(baseline).isEmpty(),
        "the previous release's v1 schemas are not in -Dexchange.baseline; CI's \"Fetch the"
            + " previous release's exchange schemas\" step puts them into"
            + " ingest/build/exchange-baseline (REQ-XCH-026)");
    List<String> breaking = new ArrayList<>();
    for (Path released : jsonFiles(baseline)) {
      Path current = SCHEMAS.resolve(released.getFileName().toString());
      if (!Files.exists(current)) {
        breaking.add(released.getFileName() + ": removed");
        continue;
      }
      breaking.addAll(
          SchemaCompatibility.breakingChanges(
              mapper.readTree(read(released)),
              mapper.readTree(read(current)),
              released.getFileName() + "#"));
    }
    assertThat(unaccepted(breaking)).as("breaking changes within v1 (REQ-XCH-026)").isEmpty();
  }

  @Test
  void theAcceptedNarrowingsAreExactlyWhatTheComparisonReportsForThem() throws IOException {
    JsonNode current = mapper.readTree(read(SCHEMAS.resolve("refinery-draft.schema.json")));
    JsonNode released = current.deepCopy();
    ((ObjectNode) released.at("/properties/orders")).put("minItems", 0);
    ((ObjectNode) released.at("/$defs/order/properties/goods")).put("minItems", 0);
    ((ObjectNode) released.at("/$defs/order/properties/sourceImages")).put("minItems", 0);

    List<String> breaking =
        SchemaCompatibility.breakingChanges(released, current, "refinery-draft.schema.json#");

    assertThat(breaking).containsExactlyInAnyOrderElementsOf(ACCEPTED_NARROWINGS.keySet());
    assertThat(unaccepted(breaking)).isEmpty();
  }

  @Test
  void anAcceptedNarrowingHidesNoOtherBreakingChange() throws IOException {
    JsonNode current = mapper.readTree(read(SCHEMAS.resolve("refinery-draft.schema.json")));
    JsonNode released = current.deepCopy();
    ((ObjectNode) released.at("/properties/orders")).put("minItems", 0).put("maxItems", 6);

    List<String> breaking =
        SchemaCompatibility.breakingChanges(released, current, "refinery-draft.schema.json#");

    assertThat(breaking).hasSize(2);
    assertThat(unaccepted(breaking))
        .containsExactly(
            "refinery-draft.schema.json#/properties/orders/maxItems: narrowed from 6 to 5");
  }

  /**
   * Drops the breaking changes the owner accepted as corrections.
   *
   * @param breaking the breaking changes the comparison reported
   * @return those not in {@link #ACCEPTED_NARROWINGS}
   */
  private static @NotNull List<String> unaccepted(@NotNull List<String> breaking) {
    return breaking.stream().filter(change -> !ACCEPTED_NARROWINGS.containsKey(change)).toList();
  }

  /**
   * Asserts that a schema reference loads and, when it carries a JSON Pointer fragment, that the
   * pointer names a node of the referenced document.
   *
   * @param context what holds the reference, for the failure message
   * @param absoluteRef the reference resolved against {@link #BASE}
   * @throws IOException when the referenced file cannot be read
   */
  private void assertResolves(@NotNull String context, @NotNull String absoluteRef)
      throws IOException {
    int hash = absoluteRef.indexOf('#');
    String file = hash < 0 ? absoluteRef : absoluteRef.substring(0, hash);
    Path local = SCHEMAS.resolve(file.substring(BASE.length()));
    assertThat(local).as(context + " -> " + absoluteRef).exists();
    if (hash >= 0 && hash < absoluteRef.length() - 1) {
      JsonNode target =
          mapper
              .readTree(Files.readString(local, StandardCharsets.UTF_8))
              .at(absoluteRef.substring(hash + 1));
      assertThat(target.isMissingNode()).as(context + " -> " + absoluteRef).isFalse();
    }
  }

  /**
   * Maps a fixture folder to the schema location it targets: {@code name} to the whole schema,
   * {@code name--def} to {@code name.schema.json#/$defs/def}.
   *
   * @param folder a folder under the fixture root
   * @return the absolute schema location
   */
  private static @NotNull String locationOf(@NotNull Path folder) {
    String name = folder.getFileName().toString();
    int split = name.indexOf("--");
    return split < 0
        ? BASE + name + ".schema.json"
        : BASE + name.substring(0, split) + ".schema.json#/$defs/" + name.substring(split + 2);
  }

  /**
   * Maps a schema reference relative to {@link #BASE} to the fixture folder that must cover it.
   *
   * @param relative a reference such as {@code page.schema.json#/$defs/stockPage}
   * @return the folder name, such as {@code page--stockPage}
   */
  private static @NotNull String fixtureFolderOf(@NotNull String relative) {
    int hash = relative.indexOf('#');
    String file = (hash < 0 ? relative : relative.substring(0, hash)).replace(".schema.json", "");
    return hash < 0 ? file : file + "--" + relative.substring(relative.lastIndexOf('/') + 1);
  }

  /**
   * Collects every {@code $ref} value in a JSON tree, depth first.
   *
   * @param node the tree to walk
   * @return the reference strings in document order
   */
  private static @NotNull List<String> refs(@NotNull JsonNode node) {
    List<String> out = new ArrayList<>();
    if (node.isObject()) {
      for (String field : node.propertyNames()) {
        JsonNode child = node.get(field);
        if ("$ref".equals(field) && child.isString()) {
          out.add(child.asString());
        } else {
          out.addAll(refs(child));
        }
      }
    } else if (node.isArray()) {
      node.forEach(child -> out.addAll(refs(child)));
    }
    return out;
  }

  /**
   * Lists the published schema files in a stable order.
   *
   * @return every {@code *.schema.json} under the schema source folder
   * @throws IOException when the folder cannot be listed
   */
  private static @NotNull List<Path> schemaFiles() throws IOException {
    try (Stream<Path> files = Files.list(SCHEMAS)) {
      return files.filter(p -> p.toString().endsWith(".schema.json")).sorted().toList();
    }
  }

  /**
   * Lists the JSON fixtures in one folder, or none when the folder does not exist.
   *
   * @param folder a {@code valid} or {@code invalid} fixture folder
   * @return the fixture files in a stable order
   * @throws IOException when an existing folder cannot be listed
   */
  private static @NotNull List<Path> jsonFiles(@NotNull Path folder) throws IOException {
    if (!Files.isDirectory(folder)) {
      return List.of();
    }
    try (Stream<Path> files = Files.list(folder)) {
      return files.filter(p -> p.toString().endsWith(".json")).sorted().toList();
    }
  }

  /**
   * Reads a fixture as UTF-8 text.
   *
   * @param file the fixture
   * @return its content
   * @throws IOException when it cannot be read
   */
  private static @NotNull String read(@NotNull Path file) throws IOException {
    return Files.readString(file, StandardCharsets.UTF_8);
  }
}
