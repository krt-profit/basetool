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

import static de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kTestCatalogues.SHIELD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprint;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.BlueprintProductCorrections;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionMarkersDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.CatalogueCorrectionMarkerService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.CatalogueCorrectionMarkerService.RecordKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionChangeRequest;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionCreateRequest;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.support.CachesEmptiedAroundTransaction;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import jakarta.persistence.EntityManager;
import java.text.Normalizer;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.Session;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

/** Exercises the member correction reads over the catalogue, import and role gates. */
@SpringBootTest
@Transactional
class CatalogueCorrectionMarkerControllerMvcTest implements CachesEmptiedAroundTransaction {

  private static final String RECORDS = "/api/v1/catalogue/correction-markers/{kind}";
  private static final String PRODUCTS = "/api/v1/blueprints/products/correction-markers";
  private static final int TOO_MANY = CatalogueCorrectionMarkersDto.MAX_RECORDS + 1;

  @Autowired private WebApplicationContext context;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entities;
  @Autowired private P4kImportService importer;
  @Autowired private P4kImportJobRepository jobs;
  @Autowired private CatalogueCorrectionMarkerService markers;
  @Autowired private CatalogueCorrectionReader exchange;
  @Autowired private P4kCorrectionService corrections;
  @Autowired private BlueprintProductCorrections products;
  @Autowired private ObjectMapper mapper;

  private final UUID memberId = UUID.randomUUID();
  private MockMvc mvc;
  private UUID runId;

  @BeforeEach
  void setUp() {
    jdbc.update(
        "INSERT INTO app_user (id, username, version) VALUES (?, ?, 0)",
        memberId,
        "marker-" + memberId);
    mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  void onlyAnApplyingImportMarksTheItemAndTheMarkerOmitsPrivateFields() throws Exception {
    GameItem shield = item(SHIELD);
    P4kCorrection grade = P4kTestCorrections.curators(P4kKind.ITEM, SHIELD, "grade", null, "2");
    grade.setEvidenceUrl("https://example.org/evidence");
    entities.persist(grade);
    entities.flush();
    String key = shield.getId().toString();
    mvc.perform(recordPage("ITEM", key))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.byRecord").isEmpty());

    new P4kImportRuns(importer, jobs).apply(P4kTestCatalogues.fixtureBytes(), false);
    entities.flush();
    entities.clear();
    assertThat(entities.find(GameItem.class, shield.getId()).getP4kGradeRaw()).isEqualTo(2);
    String marker = "$.byRecord['" + key + "'][0]";
    mvc.perform(recordPage("ITEM", key))
        .andExpect(status().isOk())
        .andExpect(jsonPath(marker + ".exportPath").value("grade"))
        .andExpect(jsonPath(marker + ".raw").value("3"))
        .andExpect(jsonPath(marker + ".reasonDe").value(grade.getReasonDe()))
        .andExpect(jsonPath(marker + ".reasonEn").value(grade.getReasonEn()))
        .andExpect(jsonPath(marker + ".source").value("CURATOR"))
        .andExpect(jsonPath(marker + ".createdBy").doesNotHaveJsonPath())
        .andExpect(jsonPath(marker + ".evidence").doesNotHaveJsonPath())
        .andExpect(jsonPath(marker + ".evidenceUrl").doesNotHaveJsonPath());
  }

  @Test
  void removingATagSupersedesItsReplacementUntilAnotherApply() throws Exception {
    UUID guid = UUID.fromString("00ab31a0-7de2-44f7-a567-7ff88fdbad49");
    UUID id = item(guid).getId();
    var replacement =
        corrections.create(
            new P4kCorrectionCreateRequest(
                P4kKind.ITEM,
                guid,
                "tags.tags[0]",
                null,
                "\"newTag\"",
                "Tag ersetzen.",
                "Replace tag.",
                null),
            memberId);
    var removal =
        corrections.create(
            new P4kCorrectionCreateRequest(
                P4kKind.ITEM, guid, "tags.tags", 0, "null", "Tag entfernen.", "Remove tag.", null),
            memberId);
    P4kImportRuns runs = new P4kImportRuns(importer, jobs);
    byte[] payload = P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE);
    String row = "$.byRecord['" + id + "']";
    var kind = CatalogueCorrectionReader.Kind.ITEM;

    runs.apply(payload, false);
    entities.flush();
    entities.clear();
    assertThat(entities.find(GameItemTags.class, id).getTags())
        .containsExactly("LaserCannon", "flightReady", "weaponMountUsable");
    mvc.perform(recordPage("ITEM", id.toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath(row, hasSize(1)))
        .andExpect(jsonPath(row + "[0].raw").value("VNCL"))
        .andExpect(jsonPath(row + "[0].reasonEn").value(removal.reasonEn()));
    assertThat(exchange.appliedCorrections(kind).get(guid))
        .extracting(correction -> correction.reasonEn())
        .containsExactly(removal.reasonEn());

    corrections.lift(removal.id(), corrections.get(removal.id()).version(), memberId);
    mvc.perform(recordPage("ITEM", id.toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.byRecord").isEmpty());
    assertThat(exchange.appliedCorrections(kind)).doesNotContainKey(guid);

    runs.apply(payload, false);
    entities.flush();
    entities.clear();
    assertThat(entities.find(GameItemTags.class, id).getTags())
        .containsExactly("newTag", "LaserCannon", "flightReady", "weaponMountUsable");
    mvc.perform(recordPage("ITEM", id.toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath(row, hasSize(1)))
        .andExpect(jsonPath(row + "[0].raw").value("VNCL"))
        .andExpect(jsonPath(row + "[0].reasonEn").value(replacement.reasonEn()));
    assertThat(exchange.appliedCorrections(kind).get(guid))
        .extracting(correction -> correction.reasonEn())
        .containsExactly(replacement.reasonEn());
  }

  @Test
  void anEditedValueWaitsForItsNextApplyButANewReasonIsVisibleImmediately() throws Exception {
    GameItem shield = item(SHIELD);
    P4kCorrection grade = P4kTestCorrections.curators(P4kKind.ITEM, SHIELD, "grade", null, "2");
    entities.persist(grade);
    entities.flush();
    P4kImportRuns runs = new P4kImportRuns(importer, jobs);
    UUID applied = runs.apply(P4kTestCatalogues.fixtureBytes(), false).runId();
    String key = shield.getId().toString();
    String reason = "$.byRecord['" + key + "'][0].reasonEn";

    var explained =
        corrections.change(
            grade.getId(),
            new P4kCorrectionChangeRequest("2", "Zwei.", "Two.", null, grade.getVersion()),
            memberId);
    mvc.perform(recordPage("ITEM", key))
        .andExpect(status().isOk())
        .andExpect(jsonPath(reason).value("Two."));

    var edited =
        corrections.change(
            grade.getId(),
            new P4kCorrectionChangeRequest("1", "Eins.", "One.", null, explained.version()),
            memberId);
    assertThat(edited.lastAppliedRunId()).isEqualTo(applied);
    assertThat(edited.lastSeenRawValue()).isEqualTo("3");
    entities.clear();
    assertThat(entities.find(GameItem.class, shield.getId()).getP4kGradeRaw()).isEqualTo(2);
    mvc.perform(recordPage("ITEM", key))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.byRecord").isEmpty());

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    entities.flush();
    entities.clear();
    assertThat(entities.find(GameItem.class, shield.getId()).getP4kGradeRaw()).isEqualTo(1);
    mvc.perform(recordPage("ITEM", key))
        .andExpect(status().isOk())
        .andExpect(jsonPath(reason).value("One."));
  }

  @Test
  void liftingTheCuratorDoesNotReviveAnOlderScmdbMarkerBeforeItsNextApply() throws Exception {
    UUID guid = UUID.randomUUID();
    GameItem item = item(guid);
    runId = importRun();
    item.setP4kSeenRunId(runId);
    P4kCorrection scmdb = P4kTestCorrections.curators(P4kKind.ITEM, guid, "grade", null, "2");
    asScmdb(scmdb);
    scmdb.setLastAppliedRunId(runId);
    scmdb.setLastSeenRawValue("3");
    entities.persist(scmdb);
    entities.flush();
    var kind = CatalogueCorrectionReader.Kind.ITEM;
    assertThat(exchange.appliedCorrections(kind)).containsKey(guid);

    runId = importRun();
    item.setP4kSeenRunId(runId);
    P4kCorrection curator = applied(P4kKind.ITEM, guid, "grade", "3", "1");
    entities.flush();
    curator.setLiftedAt(Instant.now());
    curator.setLiftedBy(memberId);
    entities.flush();
    entities.clear();
    mvc.perform(recordPage("ITEM", item.getId().toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.byRecord").isEmpty());
    assertThat(exchange.appliedCorrections(kind)).doesNotContainKey(guid);
  }

  @Test
  void aCorrectedDisplayNameIsVisibleOnTheMemberPage() throws Exception {
    runId = importRun();
    GameItem item = item(UUID.randomUUID());
    item.setP4kSeenRunId(runId);
    applied(P4kKind.ITEM, item.getP4kUuid(), "name.en", "\"Item A\"", "\"Item B\"");
    entities.flush();
    entities.clear();
    mvc.perform(recordPage("ITEM", item.getId().toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.byRecord['" + item.getId() + "'][0].raw").value("Item A"));
  }

  @Test
  void theItemPageSeesOnlyLiveScalarCorrectionsWithTheirLatestRawValues() throws Exception {
    runId = importRun();
    GameItem item = item(UUID.randomUUID());
    item.setP4kSeenRunId(runId);
    UUID guid = item.getP4kUuid();
    P4kCorrection type = applied(P4kKind.ITEM, guid, "type", "\"Cooler\"", "\"Shield\"");
    type.setRawValue("\"Radar\"");
    P4kCorrection other = P4kTestCorrections.curators(P4kKind.ITEM, guid, "type", null, "\"Gun\"");
    other.setLastAppliedRunId(runId);
    other.setLastSeenRawValue("\"Cooler\"");
    asScmdb(other);
    entities.persist(other);
    applied(P4kKind.ITEM, guid, "description.en", "\"text\"", "\"changed\"");
    applied(P4kKind.ITEM, guid, "size", "1", "1");
    applied(P4kKind.ITEM, guid, "mass", "2.0", "3.0").setLiftedAt(Instant.now());
    applied(P4kKind.ITEM, guid, "subType", null, "\"new\"");
    applied(P4kKind.ITEM, guid, "noLongerValid", "1", "2");
    P4kCorrection tag = P4kTestCorrections.curators(P4kKind.ITEM, guid, "tags.tags", 0, "null");
    tag.setLastAppliedRunId(runId);
    tag.setLastSeenRawValue("\"occupied\"");
    entities.persist(tag);
    entities.flush();
    entities.clear();

    String row = "$.byRecord['" + item.getId() + "']";
    mvc.perform(recordPage("ITEM", item.getId().toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath(row, hasSize(2)))
        .andExpect(jsonPath(row + "[0].index").value(0))
        .andExpect(jsonPath(row + "[0].raw").value("occupied"))
        .andExpect(jsonPath(row + "[1].raw").value("Cooler"))
        .andExpect(jsonPath(row + "[1].source").value("CURATOR"));
  }

  @Test
  void materialAndShipReadsUseTheRecordsOwnKindAndLeaveRetiredRowsOut() throws Exception {
    runId = importRun();
    UUID guid = UUID.randomUUID();
    Material material = new Material();
    material.setP4kSeenRunId(runId);
    material.setName("Material " + guid);
    material.setType(MaterialType.RAW);
    material.setP4kUuid(guid);
    material.setP4kSubtypeUuid(UUID.randomUUID());
    entities.persist(material);
    P4kCorrection density =
        P4kTestCorrections.curators(
            P4kKind.COMMODITY, guid, "densityGramsPerCubicCentimetre", null, "2.5");
    asScmdb(density);
    ShipType ship = ship(guid);
    density.setLastAppliedRunId(runId);
    density.setLastSeenRawValue("null");
    entities.persist(density);
    ShipType retired = ship(UUID.randomUUID());
    retired.setP4kDeletedAt(Instant.now());
    ShipType hidden = ship(UUID.randomUUID());
    hidden.setP4kHiddenAt(Instant.now());
    ShipType unrequested = ship(UUID.randomUUID());
    ShipType superseded = ship(UUID.randomUUID());
    superseded.setP4kSeenRunId(importRun());
    entities.flush();
    entities.clear();

    String row = "$.byRecord['" + material.getId() + "']";
    mvc.perform(recordPage("MATERIAL", material.getId().toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath(row, hasSize(1)))
        .andExpect(jsonPath(row + "[0].source").value("SCMDB"))
        .andExpect(jsonPath(row + "[0].raw").value("null"));
    mvc.perform(
            recordPage(
                "SHIP",
                ship.getId()
                    + ","
                    + retired.getId()
                    + ","
                    + hidden.getId()
                    + ","
                    + superseded.getId()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.byRecord['" + ship.getId() + "'][0].exportPath").value("mass"))
        .andExpect(jsonPath("$.byRecord['" + retired.getId() + "']").doesNotExist())
        .andExpect(jsonPath("$.byRecord['" + hidden.getId() + "']").doesNotExist())
        .andExpect(jsonPath("$.byRecord['" + superseded.getId() + "']").doesNotExist())
        .andExpect(jsonPath("$.byRecord['" + unrequested.getId() + "']").doesNotExist());
  }

  @Test
  void productMarkersKeepTheVariantIdAndNameKeysKeepTheirPunctuation() throws Exception {
    runId = importRun();
    UUID output = UUID.randomUUID();
    Blueprint first = recipe(output, "Variant A");
    Blueprint second = recipe(output, "Variant B");
    recipe(output, "Hidden").setP4kHiddenAt(Instant.now());
    recipe(output, "Deleted").setScwikiDeletedAt(Instant.now());
    Blueprint fallback = recipe(null, "Insulated,   Guard");
    recipe(null, "Other");
    entities.flush();
    entities.clear();

    String key = output.toString();
    String name = "insulated, guard";
    mvc.perform(productPage(List.of(key, name, key)))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath(
                "$.byRecord['" + key + "'][*].blueprintId",
                containsInAnyOrder(first.getId().toString(), second.getId().toString())))
        .andExpect(
            jsonPath("$.byRecord['" + name + "'][0].blueprintId")
                .value(fallback.getId().toString()))
        .andExpect(jsonPath("$.byRecord.other").doesNotExist());
    mvc.perform(productPage(List.of(name)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.byRecord['" + name + "'][0].raw").value("190"))
        .andExpect(jsonPath("$.byRecord['" + key + "']").doesNotExist());
  }

  @Test
  void magazineFamilyMarkersKeepTheirLeadingSpaceAndOrdinaryNamesStayDistinct() throws Exception {
    runId = importRun();
    Blueprint magazine =
        recipe(UUID.randomUUID(), Normalizer.normalize("Café Magazine", Normalizer.Form.NFD));
    Blueprint ordinary = recipe(UUID.randomUUID(), "Mag:Guard");
    entities.flush();
    entities.clear();

    String decomposed = Normalizer.normalize(" mag:café magazine ", Normalizer.Form.NFD);
    mvc.perform(productPage(List.of(decomposed, "mag:guard")))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.byRecord[' mag:café magazine'][0].blueprintId")
                .value(magazine.getId().toString()))
        .andExpect(
            jsonPath("$.byRecord['mag:guard'][0].blueprintId").value(ordinary.getId().toString()))
        .andExpect(jsonPath("$.byRecord['mag:café magazine']").doesNotExist());
  }

  @Test
  void nameKeyReadLoadsOnlyTheRequestedRecipesCorrections() throws Exception {
    runId = importRun();
    String key = "guard \"élite\" " + runId;
    Blueprint wanted = recipe(null, "Guard   “Élite” " + runId);
    recipe(UUID.randomUUID(), wanted.getOutputName());
    recipe(null, "Guard " + runId);
    recipe(null, "Unrelated " + runId);
    entities.flush();
    entities.clear();
    products.overviewMarkers(List.of("guard " + runId));
    entities.clear();

    var page = StatementCounter.measured(() -> products.markers(List.of(key)));

    assertThat(page.statements()).isEqualTo(1);
    assertThat(page.result().byRecord().get(key))
        .extracting(marker -> marker.blueprintId())
        .containsExactly(wanted.getId());
    assertThat(entities.unwrap(Session.class).getStatistics().getEntityCount()).isEqualTo(1);
  }

  @Test
  void aRenamedProductFollowsItsGuidEvenWhenAnotherRecipeTakesTheOldName() throws Exception {
    runId = importRun();
    UUID output = UUID.randomUUID();
    String oldName = "Original Helmet " + runId;
    String name = "Racing Helmet " + runId;
    String family = "racing helmet " + runId;
    String oldFamily = "original helmet " + runId;
    Blueprint current = recipe(output, name);
    recipe(output, oldName).setP4kHiddenAt(Instant.now());
    Blueprint other = recipe(UUID.randomUUID(), oldName);
    own(output, oldName);
    entities.flush();

    mvc.perform(overview())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(1)))
        .andExpect(jsonPath("$.content[0].productKey").value(family))
        .andExpect(jsonPath("$.content[0].productName").value(name));

    mvc.perform(productPage(List.of(family, oldFamily)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.byRecord['" + oldFamily + "']", hasSize(1)))
        .andExpect(
            jsonPath("$.byRecord['" + oldFamily + "'][0].blueprintId")
                .value(other.getId().toString()))
        .andExpect(jsonPath("$.byRecord['" + family + "']", hasSize(1)))
        .andExpect(
            jsonPath("$.byRecord['" + family + "'][0].blueprintId")
                .value(current.getId().toString()));
  }

  @Test
  void ownersFollowOnlyTheFirstListedNameOrTheFirstRetiredNameWhenNoneIsListed() throws Exception {
    runId = importRun();
    UUID current = UUID.randomUUID();
    UUID retired = UUID.randomUUID();
    recipe(current, "alpha " + runId).setP4kHiddenAt(Instant.now());
    recipe(current, "charlie " + runId);
    recipe(current, "bravo " + runId);
    recipe(retired, "echo " + runId).setP4kHiddenAt(Instant.now());
    recipe(retired, "delta " + runId).setP4kDeletedAt(Instant.now());
    own(current, "alpha " + runId);
    own(retired, "echo " + runId);
    entities.flush();

    mvc.perform(overview())
        .andExpect(status().isOk())
        .andExpect(
            jsonPath(
                "$.content[*].productKey", containsInAnyOrder("bravo " + runId, "delta " + runId)));
    for (String name : List.of("bravo ", "delta ")) {
      mvc.perform(owners(name + runId))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$", hasSize(1)))
          .andExpect(jsonPath("$[0].ownerName").value("marker-" + memberId));
    }
    for (String name : List.of("alpha ", "charlie ", "echo ")) {
      mvc.perform(owners(name + runId))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$").isEmpty());
    }
  }

  private void own(UUID output, String name) {
    entities.persist(
        PersonalBlueprint.builder()
            .ownerUserId(memberId)
            .productKey(output.toString())
            .productName(name)
            .build());
  }

  private MockHttpServletRequestBuilder overview() {
    return asAdmin(get("/api/v1/personal-blueprints/overview").param("search", runId.toString()));
  }

  private MockHttpServletRequestBuilder owners(String key) {
    return asAdmin(get("/api/v1/personal-blueprints/overview/owners").param("productKey", key));
  }

  private MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder request) {
    return request.with(
        jwt()
            .jwt(token -> token.subject(memberId.toString()))
            .authorities(new SimpleGrantedAuthority(Roles.authority(Roles.ADMIN))));
  }

  @Test
  void aPageCostsOneStatementForEitherRead() throws Exception {
    runId = importRun();
    UUID output = UUID.randomUUID();
    recipe(output, "First");
    recipe(output, "Second");
    List<UUID> ids = List.of(ship(UUID.randomUUID()).getId(), ship(UUID.randomUUID()).getId());
    entities.flush();
    entities.clear();

    var records = StatementCounter.measured(() -> markers.markers(RecordKind.SHIP, ids));
    assertThat(records.statements()).isEqualTo(1);
    assertThat(records.result().byRecord()).hasSize(ids.size());
    var page = StatementCounter.measured(() -> products.markers(List.of(output.toString())));
    assertThat(page.statements()).isEqualTo(1);
    assertThat(page.result().byRecord().get(output.toString())).hasSize(2);
  }

  @Test
  void aReadRequiresSignInAndItemsRequireTheItemDetailRole() throws Exception {
    String itemId = UUID.randomUUID().toString();
    mvc.perform(get(RECORDS, "ITEM").param("ids", itemId)).andExpect(status().isUnauthorized());
    mvc.perform(post(PRODUCTS).contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            get(RECORDS, "ITEM")
                .param("ids", itemId)
                .with(jwt().jwt(token -> token.subject(memberId.toString()))))
        .andExpect(status().isForbidden());
  }

  @Test
  void eachReadIsBoundedAndRejectsInvalidInput() throws Exception {
    String id = UUID.randomUUID().toString();
    mvc.perform(recordPage("SHIP", String.join(",", Collections.nCopies(TOO_MANY, id))))
        .andExpect(status().isBadRequest());
    mvc.perform(recordPage("SHIP", "")).andExpect(status().isBadRequest());
    mvc.perform(recordPage("SHIP", "invalid")).andExpect(status().isBadRequest());
    mvc.perform(recordPage("OTHER", id)).andExpect(status().isBadRequest());
    mvc.perform(productPage(Collections.nCopies(TOO_MANY, id))).andExpect(status().isBadRequest());
    mvc.perform(productPage(List.of())).andExpect(status().isBadRequest());
    mvc.perform(productPage(List.of(" "))).andExpect(status().isBadRequest());
    mvc.perform(productPage(List.of(" mag:"))).andExpect(status().isBadRequest());
    mvc.perform(productPage(List.of(" mag:   "))).andExpect(status().isBadRequest());
    mvc.perform(productPage(List.of(123))).andExpect(status().isBadRequest());
  }

  @Test
  void productNameLimitCountsCodePointsAndExcludesOnlyTheMagazinePrefix() throws Exception {
    for (String name : List.of("a".repeat(255), "🚀".repeat(255))) {
      mvc.perform(productPage(List.of(name, " mag:" + name))).andExpect(status().isOk());
      mvc.perform(productPage(List.of(name + "x"))).andExpect(status().isBadRequest());
      mvc.perform(productPage(List.of(" mag:" + name + "x"))).andExpect(status().isBadRequest());
      mvc.perform(productPage(List.of("mag:" + name))).andExpect(status().isBadRequest());
    }
  }

  private MockHttpServletRequestBuilder recordPage(String kind, String ids) {
    return signedIn(get(RECORDS, kind).param("ids", ids));
  }

  private MockHttpServletRequestBuilder productPage(List<?> keys) {
    return signedIn(
        post(PRODUCTS)
            .contentType(MediaType.APPLICATION_JSON)
            .content(mapper.writeValueAsBytes(Map.of("productKeys", keys))));
  }

  private MockHttpServletRequestBuilder signedIn(MockHttpServletRequestBuilder request) {
    return request.with(
        jwt()
            .jwt(token -> token.subject(memberId.toString()))
            .authorities(new SimpleGrantedAuthority(Roles.authority(Roles.KRT_MEMBER))));
  }

  private GameItem item(UUID guid) {
    GameItem item = new GameItem();
    item.setName("Item " + guid);
    item.setP4kUuid(guid);
    item.setSourceSystems(GameItemSourceSystem.BOTH);
    entities.persist(item);
    return item;
  }

  private ShipType ship(UUID guid) {
    ShipType ship = new ShipType();
    ship.setName("Ship " + guid);
    ship.setP4kUuid(guid);
    ship.setP4kSeenRunId(runId);
    entities.persist(ship);
    applied(P4kKind.SHIP, guid, "mass", "875.0", "860.0");
    return ship;
  }

  private Blueprint recipe(@Nullable UUID output, @NotNull String name) {
    Blueprint blueprint = new Blueprint();
    blueprint.setP4kUuid(UUID.randomUUID());
    blueprint.setP4kSeenRunId(runId);
    blueprint.setProducedItemGuid(output);
    blueprint.setOutputName(name);
    entities.persist(blueprint);
    applied(P4kKind.BLUEPRINT, blueprint.getP4kUuid(), "craftTimeSeconds", "190", "210");
    return blueprint;
  }

  private UUID importRun() {
    P4kImportRun run = new P4kImportRun();
    run.setChannel("LIVE");
    run.setBuildBranch("sc-alpha-4.10.2");
    run.setBuildVersion("4.10.197.2878");
    run.setChangeNumber(1L);
    run.setBuildId(UUID.randomUUID().toString());
    run.setCreatedBy(memberId);
    run.setAppliedAt(Instant.now());
    entities.persist(run);
    return run.getId();
  }

  private P4kCorrection applied(
      P4kKind kind, UUID guid, String path, @Nullable String seen, String corrected) {
    P4kCorrection correction = P4kTestCorrections.curators(kind, guid, path, null, corrected);
    correction.setLastAppliedRunId(runId);
    correction.setLastSeenRawValue(seen);
    entities.persist(correction);
    return correction;
  }

  private static void asScmdb(P4kCorrection correction) {
    correction.setSource(P4kCorrectionSource.SCMDB);
    correction.setCreatedBy(null);
    correction.setReasonDe(null);
    correction.setReasonEn(null);
  }
}
