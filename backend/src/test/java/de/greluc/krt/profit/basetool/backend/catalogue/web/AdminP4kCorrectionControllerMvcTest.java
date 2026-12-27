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

package de.greluc.krt.profit.basetool.backend.catalogue.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJob;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kApplyChoices;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportJobRunner;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kReviewCase;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kReviewCaseRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kReviewReason;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kTestCatalogues;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCompression;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.kernel.Permissions;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * A curator makes, changes and lifts a P4K correction through the API, each write audited without
 * its text, and resolves a correction's review case as keep or lift (REQ-P4K-093, REQ-P4K-095,
 * REQ-SEC-095).
 */
@SpringBootTest
@Transactional
class AdminP4kCorrectionControllerMvcTest {

  private static final String BASE = "/api/v1/catalog/admin/import/p4k";

  /** Gorgon Defender Industries, code {@code GODI} in the fixture. */
  private static final UUID GORGON = UUID.fromString("57bfcf3d-13f6-4c2c-b7c7-6bf8eacb8a24");

  /** A German reason no audit row may carry. */
  private static final String REASON_DE = "Der Hersteller heisst im Spiel anders.";

  @Autowired private WebApplicationContext context;
  @Autowired private P4kImportService importService;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kReviewCaseRepository caseRepository;
  @Autowired private P4kCorrectionRepository correctionRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private EntityManager entityManager;

  /** The background runner stays out of the test transaction. */
  @MockitoBean private P4kImportJobRunner jobRunner;

  private MockMvc mockMvc;

  /** The signed-in curator; a real {@code app_user} row, since audit events name their actor. */
  private final UUID curatorId = UUID.randomUUID();

  @BeforeEach
  void setUp() {
    jdbcTemplate.update(
        "INSERT INTO app_user (id, username, version) VALUES (?, ?, 0)",
        curatorId,
        "p4k-correction-" + curatorId);
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  /**
   * Signs the request in as a catalogue curator without {@code ROLE_ADMIN}.
   *
   * @param request the request
   * @return the signed-in request
   */
  private MockHttpServletRequestBuilder asCurator(MockHttpServletRequestBuilder request) {
    return request.with(
        jwt()
            .jwt(token -> token.subject(curatorId.toString()))
            .authorities(
                new SimpleGrantedAuthority("ROLE_CATALOGUE_CURATOR"),
                new SimpleGrantedAuthority(Permissions.CATALOGUE_CORRECT)));
  }

  /**
   * Writes a create request's body.
   *
   * @param kind the kind
   * @param path the field path
   * @param value the corrected value as JSON
   * @param reasonDe the German reason
   * @param evidence the evidence link, or {@code null}
   * @return the JSON body
   */
  private static String createBody(
      String kind, String path, String value, String reasonDe, String evidence) {
    return """
    {"kind":"%s","recordGuid":"%s","fieldPath":"%s","correctedValue":%s,\
    "reasonDe":%s,"reasonEn":"The manufacturer is named differently in the game.",\
    "evidenceUrl":%s}
    """
        .formatted(
            kind,
            GORGON,
            path,
            quoted(value),
            quoted(reasonDe),
            evidence == null ? "null" : quoted(evidence));
  }

  /**
   * Quotes a text as a JSON string.
   *
   * @param text the text
   * @return the JSON string
   */
  private static String quoted(String text) {
    return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
  }

  /** Applies the fixture catalogue. */
  private void apply() {
    P4kImportJob job = new P4kImportJob();
    job.setKind(P4kImportJobKind.APPLY);
    job.setStatus(P4kImportJobStatus.SUCCEEDED);
    job.setCreatedBy(UUID.randomUUID());
    jobRepository.save(job);
    importService.applyImport(
        P4kCompression.toStoredPayload(P4kTestCatalogues.fixtureBytes()),
        new P4kImportService.P4kApplyRequest(
            job.getId(), job.getCreatedBy(), new P4kApplyChoices(false, false, false), null));
    entityManager.flush();
  }

  /**
   * Stores a curator's correction of Gorgon's code.
   *
   * @param value the corrected value as JSON
   * @param raw the raw value it stands against, or {@code null}
   * @return the correction
   */
  private P4kCorrection gorgonCode(String value, String raw) {
    P4kCorrection correction = new P4kCorrection();
    correction.setKind(P4kKind.MANUFACTURER);
    correction.setRecordGuid(GORGON);
    correction.setFieldPath("code");
    correction.setSource(P4kCorrectionSource.CURATOR);
    correction.setCorrectedValue(value);
    correction.setRawValue(raw);
    correction.setCreatedBy(curatorId);
    correction.setReasonDe(REASON_DE);
    correction.setReasonEn("The code is wrong.");
    return correctionRepository.saveAndFlush(correction);
  }

  /**
   * Reads the one case about a correction.
   *
   * @param correction the correction
   * @return the case
   */
  private P4kReviewCase caseOf(P4kCorrection correction) {
    return caseRepository.findByReasonIn(P4kReviewReason.CORRECTION_REASONS).stream()
        .filter(reviewCase -> correction.getId().equals(reviewCase.getCorrectionId()))
        .findFirst()
        .orElseThrow();
  }

  /**
   * Resolves a case.
   *
   * @param reviewCase the case
   * @param resolution the resolution
   * @return the request
   */
  private MockHttpServletRequestBuilder resolve(P4kReviewCase reviewCase, String resolution) {
    return asCurator(
        post(BASE + "/review-cases/" + reviewCase.getId() + "/resolve")
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                "{\"resolution\":\""
                    + resolution
                    + "\",\"version\":"
                    + reviewCase.getVersion()
                    + "}"));
  }

  /**
   * Reads the audit events about a subject, oldest first.
   *
   * @param subjectId the subject
   * @return the event types
   */
  private @NotNull List<String> events(UUID subjectId) {
    return jdbcTemplate.queryForList(
        "SELECT event_type FROM audit_event WHERE subject_id = ? ORDER BY occurred_at, event_type",
        String.class,
        subjectId);
  }

  @Test
  void aCurator_makesChangesAndLiftsACorrection_eachAuditedWithoutItsText() throws Exception {
    String created =
        mockMvc
            .perform(
                asCurator(
                    post(BASE + "/corrections")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                            createBody(
                                "MANUFACTURER",
                                "code",
                                "\"GDX\"",
                                REASON_DE,
                                "https://example.org/gorgon"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.source").value("CURATOR"))
            .andExpect(jsonPath("$.correctedValue").value("\"GDX\""))
            .andExpect(jsonPath("$.createdBy").value(curatorId.toString()))
            .andReturn()
            .getResponse()
            .getContentAsString();
    UUID id = UUID.fromString(created.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1"));
    long version = correctionRepository.findById(id).orElseThrow().getVersion();

    mockMvc
        .perform(
            asCurator(
                post(BASE + "/corrections")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(createBody("MANUFACTURER", "code", "\"GDY\"", REASON_DE, null))))
        .andExpect(status().isConflict());
    mockMvc
        .perform(asCurator(get(BASE + "/corrections")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[*].id", hasItem(id.toString())));

    String change =
        """
        {"correctedValue":"\\"GDZ\\"","reasonDe":"Neuer Grund.","reasonEn":"New reason.",\
        "evidenceUrl":null,"version":%d}
        """;
    mockMvc
        .perform(
            asCurator(
                put(BASE + "/corrections/" + id)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(change.formatted(version + 1))))
        .andExpect(status().isConflict());
    mockMvc
        .perform(
            asCurator(
                put(BASE + "/corrections/" + id)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(change.formatted(version))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.correctedValue").value("\"GDZ\""))
        .andExpect(jsonPath("$.reasonHistory", hasSize(1)))
        .andExpect(jsonPath("$.reasonHistory[0].reasonDe").value(REASON_DE))
        .andExpect(jsonPath("$.reasonHistory[0].replacedBy").value(curatorId.toString()));
    entityManager.flush();
    long changed = correctionRepository.findById(id).orElseThrow().getVersion();

    mockMvc
        .perform(asCurator(delete(BASE + "/corrections/" + id).param("version", "" + changed)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.liftedAt", notNullValue()))
        .andExpect(jsonPath("$.liftedBy").value(curatorId.toString()));
    mockMvc
        .perform(asCurator(get(BASE + "/corrections").param("lifted", "true")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[*].id", hasItem(id.toString())));
    mockMvc
        .perform(asCurator(delete(BASE + "/corrections/" + id).param("version", "" + changed)))
        .andExpect(status().is4xxClientError());
    mockMvc
        .perform(
            asCurator(
                post(BASE + "/corrections")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(createBody("MANUFACTURER", "code", "\"GDY\"", REASON_DE, null))))
        .andExpect(status().isCreated());

    entityManager.flush();
    assertThat(events(id))
        .containsExactly(
            "CATALOGUE_CORRECTION_CREATED",
            "CATALOGUE_CORRECTION_CHANGED",
            "CATALOGUE_CORRECTION_LIFTED");
    assertThat(
            jdbcTemplate.queryForList(
                "SELECT details FROM audit_event WHERE subject_id = ?", String.class, id))
        .allSatisfy(details ->
            assertThat(details)
                .contains("fieldPath=code", "source=CURATOR", "reasonDeLength=")
                .doesNotContain(REASON_DE, "Neuer Grund", "example.org"));
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT details FROM audit_event WHERE subject_id = ? AND event_type = ?",
                String.class,
                id,
                "CATALOGUE_CORRECTION_CHANGED"))
        .contains("changed=correctedValue,reasonDe,reasonEn,evidenceUrl");
  }

  @Test
  void anInvalidCorrection_isRefused() throws Exception {
    List<String> refused =
        List.of(
            createBody("MANUFACTURER", "guid", "\"x\"", REASON_DE, null),
            createBody("MANUFACTURER", "retiredField", "\"x\"", REASON_DE, null),
            createBody("MANUFACTURER", "identityOrigin", "\"x\"", REASON_DE, null),
            createBody("SHIP_PLEDGE", "code", "\"x\"", REASON_DE, null),
            createBody("MANUFACTURER", "code", "{\"a\":1}", REASON_DE, null),
            createBody("ITEM", "stats.weapon.fireModes[0]", "null", REASON_DE, null),
            createBody("SHOP", "itemGuids[0]", "null", REASON_DE, null),
            createBody("MANUFACTURER", "code", "\"GDX\"", "Zeile eins.\nZeile zwei.", null),
            createBody("MANUFACTURER", "code", "\"GDX\"", " ", null),
            createBody("MANUFACTURER", "code", "\"GDX\"", REASON_DE, "ftp://example.org/x"),
            createBody("MANUFACTURER", "code", "\"GDX\"", REASON_DE, "not a link"));
    for (String body : refused) {
      mockMvc
          .perform(
              asCurator(
                  post(BASE + "/corrections")
                      .contentType(MediaType.APPLICATION_JSON)
                      .content(body)))
          .andExpect(status().isBadRequest());
    }
    assertThat(correctionRepository.count()).isZero();
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      quoteCharacter = '~',
      value = {
        "stats.weapon.fireModes[0].pellets | 0 | pellets",
        "stats.weapon.fireModes[0].fireRate | -1 | fireRate",
        "stats.weapon.fireModes[0].damagePerPellet | 0 | damagePerPellet",
        "stats.weapon.fireModes[0].beam | {'damagePerSecond':0} | damagePerSecond",
        "stats.weapon.fireModes[0].beam.zeroDamageRange | 0 | zeroDamageRange",
        "stats.weapon.fireModes[0].tool.collectionRate | 0 | collectionRate",
        "stats.weapon | {'fireModes':[{'modeIndex':0,'kind':'RAPID','pellets':0}]} | pellets",
        "ports.ports[0].name | null | name",
        "ports.ports[0].minSize | -1 | minSize",
        "ports.ports[0].maxSize | -1 | maxSize",
        "defaultMounts.vehicles[0].editable | -1 | editable",
        "defaultMounts.vehicles[0].fixed | null | fixed"
      })
  void aListValueTheTableRefuses_isRefused_andTheFieldIsNamed(
      String path, String value, String field) throws Exception {
    mockMvc
        .perform(
            asCurator(
                post(BASE + "/corrections")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(createBody("ITEM", path, value.replace('\'', '"'), REASON_DE, null))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value(containsString(field)));
    assertThat(correctionRepository.count()).isZero();
  }

  @Test
  void aMember_isRefused() throws Exception {
    MockHttpServletRequestBuilder member =
        post(BASE + "/corrections")
            .contentType(MediaType.APPLICATION_JSON)
            .content(createBody("MANUFACTURER", "code", "\"GDX\"", REASON_DE, null))
            .with(
                jwt()
                    .jwt(token -> token.subject(curatorId.toString()))
                    .authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER")));

    mockMvc.perform(member).andExpect(status().isForbidden());
    mockMvc
        .perform(
            get(BASE + "/corrections")
                .with(
                    jwt()
                        .jwt(token -> token.subject(curatorId.toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER"))))
        .andExpect(status().isForbidden());
    assertThat(correctionRepository.count()).isZero();
  }

  @Test
  void aCorrectionsCase_isLifted_butNeverHidden() throws Exception {
    P4kCorrection correction = gorgonCode("\"GODI\"", null);
    apply();
    P4kReviewCase reviewCase = caseOf(correction);
    assertThat(reviewCase.getReason()).isEqualTo(P4kReviewReason.CORRECTION_SOURCE_FIXED);

    mockMvc.perform(resolve(reviewCase, "HIDE")).andExpect(status().isBadRequest());
    mockMvc
        .perform(resolve(reviewCase, "LIFT"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("REVIEWED"))
        .andExpect(jsonPath("$.resolution").value("LIFT"))
        .andExpect(jsonPath("$.correctionId").value(correction.getId().toString()));

    entityManager.flush();
    entityManager.clear();
    P4kCorrection lifted = correctionRepository.findById(correction.getId()).orElseThrow();
    assertThat(lifted.getLiftedAt()).isNotNull();
    assertThat(lifted.getLiftedBy()).isEqualTo(curatorId);
    assertThat(events(reviewCase.getId())).containsExactly("CATALOGUE_P4K_REVIEW_LIFTED");
    assertThat(events(correction.getId())).containsExactly("CATALOGUE_CORRECTION_LIFTED");
  }

  @Test
  void keepingAChangedRawValue_makesItTheOneTheCorrectionStandsAgainst() throws Exception {
    P4kCorrection correction = gorgonCode("\"GDX\"", "\"GDI\"");
    apply();
    P4kReviewCase reviewCase = caseOf(correction);
    assertThat(reviewCase.getReason()).isEqualTo(P4kReviewReason.CORRECTION_RAW_CHANGED);

    mockMvc
        .perform(resolve(reviewCase, "KEEP"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.resolution").value("KEEP"));

    entityManager.flush();
    entityManager.clear();
    P4kCorrection kept = correctionRepository.findById(correction.getId()).orElseThrow();
    assertThat(kept.getRawValue()).isEqualTo("\"GODI\"");
    assertThat(kept.getLiftedAt()).isNull();
    assertThat(events(reviewCase.getId())).containsExactly("CATALOGUE_P4K_REVIEW_KEPT");
  }

  @Test
  void anotherCase_isNeverLifted() throws Exception {
    ShipType seeded = new ShipType();
    seeded.setName("Correction MVC seeded AI Hornet");
    seeded.setClassName(P4kTestCatalogues.AI_SHIP_CLASS);
    seeded.setSourceSystems(GameItemSourceSystem.P4K);
    shipTypeRepository.save(seeded);
    apply();
    P4kReviewCase reviewCase =
        caseRepository
            .findByKindAndGuidAndReason(
                P4kKind.SHIP, P4kTestCatalogues.AI_SHIP, P4kReviewReason.SEEDED_NOT_CREATABLE)
            .orElseThrow();

    mockMvc.perform(resolve(reviewCase, "LIFT")).andExpect(status().isBadRequest());
  }

  @Test
  void theList_narrowsToTheSourceKindRecordAndPathGiven() throws Exception {
    P4kCorrection curators = gorgonCode("\"GDX\"", null);
    P4kCorrection scmdb = new P4kCorrection();
    scmdb.setKind(P4kKind.ITEM);
    scmdb.setRecordGuid(UUID.randomUUID());
    scmdb.setFieldPath("mass");
    scmdb.setSource(P4kCorrectionSource.SCMDB);
    scmdb.setCorrectedValue("12.5");
    scmdb.setReasonEn("scmdb's note.");
    correctionRepository.saveAndFlush(scmdb);

    mockMvc
        .perform(asCurator(get(BASE + "/corrections").param("source", "SCMDB")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[*].id", hasItem(scmdb.getId().toString())))
        .andExpect(jsonPath("$.content[*].source", everyItem(is("SCMDB"))));
    mockMvc
        .perform(
            asCurator(
                get(BASE + "/corrections")
                    .param("kind", "MANUFACTURER")
                    .param("recordGuid", GORGON.toString())
                    .param("fieldPath", "code")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[*].id", contains(curators.getId().toString())));
    mockMvc
        .perform(
            asCurator(
                get(BASE + "/corrections")
                    .param("recordGuid", GORGON.toString())
                    .param("fieldPath", "mass")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(0)));
    mockMvc
        .perform(asCurator(get(BASE + "/corrections").param("source", "NOBODY")))
        .andExpect(status().isBadRequest());
  }
}
