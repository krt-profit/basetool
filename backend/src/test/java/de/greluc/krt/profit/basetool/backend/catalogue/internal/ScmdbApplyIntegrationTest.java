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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbDisable;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbDisableRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbState;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbStateRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * An APPLY follows the applied scmdb set (REQ-P4K-098, REQ-P4K-099): it makes, changes and lifts
 * the scmdb corrections, lets a curator's correction win, skips a disabled address, raises the
 * three scmdb cases on their conditions and settles them, leaves a correction whose record left the
 * export resting, reads a manufacturer by the name of the Basetool's row as well, and corrects a
 * blueprint's label on its produced item.
 */
@SpringBootTest
@Transactional
class ScmdbApplyIntegrationTest {

  /** The fixture item these tests correct: a copy of the fixture cooler under its own GUID. */
  private static final UUID ITEM = UUID.fromString("5c3d0b7e-1a2f-4c6d-9e8f-0a1b2c3d4e5f");

  /** The class name of {@link #ITEM}. */
  private static final String ITEM_CLASS = "TEST_SCMDB_Cooler";

  /** An entity GUID the export does not list. */
  private static final UUID ABSENT = UUID.fromString("6d4e1c8f-2b3a-4d7e-8f90-1b2c3d4e5f60");

  /** The field an entity entry's {@code attachType} maps onto. */
  private static final String TYPE = "type";

  /** The type the export carries for {@link #ITEM}, as stored JSON. */
  private static final String RAW = "\"Cooler\"";

  /** The curator every curator's correction and resolution of these tests is made by. */
  private static final UUID CURATOR = UUID.fromString("00000000-0000-0000-0000-00000000c0de");

  /** The note every entry carries. */
  private static final String NOTE = "The attach type is wrong in this build.";

  /** An entity entry naming another attach type. */
  private static final String POWER_PLANT = "{\"attachType\":\"PowerPlant\"}";

  /** {@link #POWER_PLANT} as a stored correction value. */
  private static final String POWER_PLANT_VALUE = "\"PowerPlant\"";

  /** An entity entry naming a third attach type. */
  private static final String RADAR = "{\"attachType\":\"Radar\"}";

  /** {@link #RADAR} as a stored correction value. */
  private static final String RADAR_VALUE = "\"Radar\"";

  /** The fixture's Aegis Dynamics record, whose name key {@link #BORROWER} borrows. */
  private static final UUID AEGS = UUID.fromString("cf4a74bf-eb2c-462a-9b78-f7f2724c31d2");

  /** A record borrowing the name of Aegis Dynamics under a code of its own, as MaxOx does. */
  private static final UUID BORROWER = UUID.fromString("7e5f2d90-3c4b-4e8f-9a01-2c3d4e5f6a71");

  /** The code and class name of {@link #BORROWER}. */
  private static final String BORROWER_CODE = "MXOX";

  /** The name of the manufacturer row holding {@link #BORROWER}. */
  private static final String BORROWER_ROW_NAME = "MaxOx";

  /** An entity entry naming {@link #BORROWER} by its row's name, spelled as scmdb spells it. */
  private static final String MAX_OX = "{\"manufacturer\":\"maxOx\"}";

  /** The field an entity entry's {@code manufacturer} maps onto. */
  private static final String MANUFACTURER_GUID = "manufacturerGuid";

  /** The fixture's light-armour blueprint. */
  private static final UUID ARMS_BLUEPRINT =
      UUID.fromString("0037f308-adfc-4c4e-994f-cd477e895aab");

  /** The light armour arms {@link #ARMS_BLUEPRINT} produces. */
  private static final UUID ARMS_ITEM = UUID.fromString("de20695c-eb2f-4b68-be6f-9806cbd205a7");

  /** The English name a label entry gives the item {@link #ARMS_BLUEPRINT} produces. */
  private static final String LABEL_NAME = "Scmdb Test Arms";

  /** The reasons of the scmdb cases. */
  private static final Set<P4kReviewReason> SCMDB_REASONS =
      Set.of(
          P4kReviewReason.SCMDB_ENTRY_UNMAPPED,
          P4kReviewReason.SCMDB_CURATOR_DIFFERS,
          P4kReviewReason.SCMDB_DISABLED_CHANGED);

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kReviewService reviewService;
  @Autowired private P4kCorrectionRepository correctionRepository;
  @Autowired private P4kReviewCaseRepository caseRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private ManufacturerRepository manufacturerRepository;
  @Autowired private ScmdbStateRepository stateRepository;
  @Autowired private ScmdbDisableRepository disableRepository;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;
  private GameItem item;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
    GameItem row = new GameItem();
    row.setName("Scmdb Test Cooler");
    row.setP4kUuid(ITEM);
    row.setSourceSystems(GameItemSourceSystem.BOTH);
    item = gameItemRepository.save(row);
  }

  /**
   * Builds the fixture catalogue with {@link #ITEM}.
   *
   * @return the tree
   */
  private static @NotNull ObjectNode withItem() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.copyItem(root, P4kTestCatalogues.COOLER, ITEM, ITEM_CLASS);
    P4kReducedRecords.itemName(root, ITEM, "Scmdb Test Cooler");
    return root;
  }

  /**
   * Builds the fixture catalogue with {@link #ITEM} and {@link #BORROWER}, and stores the
   * manufacturer row holding {@link #BORROWER} under the name scmdb uses for it.
   *
   * @return the tree
   */
  private @NotNull ObjectNode withBorrowerRow() {
    Manufacturer row = new Manufacturer();
    row.setName(BORROWER_ROW_NAME);
    row.setAbbreviation(BORROWER_CODE);
    row.setP4kUuid(BORROWER);
    manufacturerRepository.saveAndFlush(row);
    ObjectNode root = withItem();
    P4kReducedRecords.copyManufacturer(root, AEGS, BORROWER, BORROWER_CODE, BORROWER_CODE);
    return root;
  }

  /**
   * Writes an scmdb corrections file with entity entries.
   *
   * @param entries the entries, each made by {@link #entry}
   * @return the file's text
   */
  private static @NotNull String set(@NotNull String... entries) {
    return "{\"entities\":{" + String.join(",", entries) + "}}";
  }

  /**
   * Writes one entity entry.
   *
   * @param guid the entity-class GUID
   * @param expected the values the entry names, as a JSON object
   * @return the entry's text
   */
  private static @NotNull String entry(@NotNull UUID guid, @NotNull String expected) {
    return "\"" + guid + "\":{\"expected\":" + expected + ",\"note\":\"" + NOTE + "\"}";
  }

  /**
   * Stores a corrections file as the applied set, as a read of the build would.
   *
   * @param json the file's text
   */
  private void useSet(@NotNull String json) {
    ScmdbState state = stateRepository.findByChannel(ScmdbState.LIVE).orElseGet(ScmdbState::new);
    long changeNumber = Long.parseLong(P4kTestCatalogues.CHANGE_NUMBER);
    state.setSetVersion("4.10.3-live." + changeNumber);
    state.setSetChangeNumber(changeNumber);
    state.setSetJson(json);
    stateRepository.saveAndFlush(state);
  }

  /**
   * Applies a catalogue tree.
   *
   * @param root the tree
   * @return the run's id
   */
  private @NotNull UUID apply(@NotNull ObjectNode root) {
    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), false).runId();
    flushAndClear();
    return Objects.requireNonNull(runId);
  }

  /** Writes the pending changes and forgets the loaded entities. */
  private void flushAndClear() {
    entityManager.flush();
    entityManager.clear();
  }

  /**
   * Stores a curator's correction of {@link #ITEM}'s type.
   *
   * @param value the corrected value as JSON
   * @return the stored correction
   */
  private @NotNull P4kCorrection curatorType(@NotNull String value) {
    P4kCorrection correction = new P4kCorrection();
    correction.setKind(P4kKind.ITEM);
    correction.setRecordGuid(ITEM);
    correction.setFieldPath(TYPE);
    correction.setSource(P4kCorrectionSource.CURATOR);
    correction.setCorrectedValue(value);
    correction.setCreatedBy(CURATOR);
    correction.setReasonDe("Der Typ ist falsch.");
    correction.setReasonEn("The type is wrong.");
    return correctionRepository.saveAndFlush(correction);
  }

  /**
   * Disables the scmdb address of {@link #ITEM}'s type.
   *
   * @param expectedValue the value scmdb named when it was disabled
   * @return the stored disable
   */
  private @NotNull ScmdbDisable disableType(@NotNull String expectedValue) {
    ScmdbDisable disable = new ScmdbDisable();
    disable.setKind(P4kKind.ITEM);
    disable.setRecordGuid(ITEM);
    disable.setFieldPath(TYPE);
    disable.setExpectedValue(expectedValue);
    disable.setReason("The upstream value is wrong.");
    disable.setDisabledAt(Instant.now());
    return disableRepository.saveAndFlush(disable);
  }

  /**
   * Reads the live scmdb correction of {@link #ITEM}'s type.
   *
   * @return the correction, if any
   */
  private @NotNull Optional<P4kCorrection> liveScmdb() {
    return correctionRepository.findLive(P4kKind.ITEM, ITEM, TYPE, null, P4kCorrectionSource.SCMDB);
  }

  /**
   * Reads every scmdb correction of {@link #ITEM}, lifted ones included.
   *
   * @return the corrections
   */
  private @NotNull List<P4kCorrection> scmdbCorrectionsOfItem() {
    return correctionRepository.findAll().stream()
        .filter(correction -> ITEM.equals(correction.getRecordGuid()))
        .filter(correction -> correction.getSource() == P4kCorrectionSource.SCMDB)
        .toList();
  }

  /**
   * Reads one stored correction afresh.
   *
   * @param correction the correction
   * @return its stored state
   */
  private @NotNull P4kCorrection reload(@NotNull P4kCorrection correction) {
    return correctionRepository.findById(correction.getId()).orElseThrow();
  }

  /**
   * Reads one stored case afresh.
   *
   * @param reviewCase the case
   * @return its stored state
   */
  private @NotNull P4kReviewCase reload(@NotNull P4kReviewCase reviewCase) {
    return caseRepository.findById(reviewCase.getId()).orElseThrow();
  }

  /**
   * Reads the scmdb cases a run found.
   *
   * @param runId the run
   * @return the cases whose last run it is
   */
  private @NotNull List<P4kReviewCase> scmdbCases(@NotNull UUID runId) {
    return caseRepository.findByReasonIn(SCMDB_REASONS).stream()
        .filter(reviewCase -> runId.equals(reviewCase.getLastRunId()))
        .toList();
  }

  /**
   * Reads the one scmdb case a run found and checks it is an open case of {@link #ITEM}.
   *
   * @param runId the run
   * @param reason the reason the case must have
   * @return the case
   */
  private @NotNull P4kReviewCase onlyOpenCase(
      @NotNull UUID runId, @NotNull P4kReviewReason reason) {
    List<P4kReviewCase> cases = scmdbCases(runId);
    assertThat(cases).hasSize(1);
    P4kReviewCase found = cases.getFirst();
    assertThat(found.getReason()).isEqualTo(reason);
    assertThat(found.getKind()).isEqualTo(P4kKind.ITEM);
    assertThat(found.getStatus()).isEqualTo(P4kReviewStatus.OPEN);
    return found;
  }

  /**
   * Reads {@link #ITEM}'s stored P4K type.
   *
   * @return the type
   */
  private @Nullable String p4kType() {
    return gameItemRepository.findById(item.getId()).orElseThrow().getP4kType();
  }

  /**
   * Reads the audit events about a subject, oldest first.
   *
   * @param subjectId the subject
   * @return the event types
   */
  private @NotNull List<String> events(@NotNull UUID subjectId) {
    return jdbcTemplate.queryForList(
        "SELECT event_type FROM audit_event WHERE subject_id = ? ORDER BY occurred_at, event_type",
        String.class,
        subjectId);
  }

  /**
   * Reads the details of one audit event about a subject.
   *
   * @param subjectId the subject
   * @param eventType the event type
   * @return the details
   */
  private @Nullable String details(@NotNull UUID subjectId, @NotNull String eventType) {
    return jdbcTemplate.queryForObject(
        "SELECT details FROM audit_event WHERE subject_id = ? AND event_type = ?",
        String.class,
        subjectId,
        eventType);
  }

  @Test
  void anEntityEntry_makesAnScmdbCorrection_whichTheItemCarries_andTheRunReportsIt() {
    UUID before = apply(withItem());
    useSet(set(entry(ITEM, POWER_PLANT)));

    UUID run = apply(withItem());

    P4kCorrection correction = liveScmdb().orElseThrow();
    assertThat(correction.getListIndex()).isNull();
    assertThat(correction.getCorrectedValue()).isEqualTo(POWER_PLANT_VALUE);
    assertThat(correction.getReasonEn()).isEqualTo(NOTE);
    assertThat(correction.getReasonDe()).isNull();
    assertThat(correction.getCreatedBy()).isNull();
    assertThat(correction.getMadeAgainstRunId()).isEqualTo(before);
    assertThat(correction.getLastAppliedRunId()).isEqualTo(run);
    assertThat(correction.getRawValue()).isEqualTo(RAW);
    assertThat(p4kType()).isEqualTo("PowerPlant");
    assertThat(P4kImportRuns.report(changeRepository, run))
        .filteredOn(change -> change.getChangeType() == P4kChangeType.CORRECTED)
        .filteredOn(change -> ITEM.equals(change.getGuid()))
        .singleElement()
        .satisfies(change -> {
          assertThat(change.getKind()).isEqualTo(P4kKind.ITEM);
          assertThat(change.getFieldName()).isEqualTo(TYPE);
          assertThat(change.getOldValue()).isEqualTo(RAW);
          assertThat(change.getNewValue()).isEqualTo(POWER_PLANT_VALUE);
        });
    assertThat(events(correction.getId())).containsExactly("CATALOGUE_CORRECTION_CREATED");
    assertThat(details(correction.getId(), "CATALOGUE_CORRECTION_CREATED"))
        .contains("kind=ITEM", "fieldPath=type", "source=SCMDB")
        .doesNotContain(NOTE);
    assertThat(scmdbCases(run)).isEmpty();
  }

  @Test
  void aChangedEntry_changesTheCorrection_andARemovedOne_liftsIt_soTheRawValueReturns() {
    useSet(set(entry(ITEM, POWER_PLANT)));
    apply(withItem());
    P4kCorrection created = liveScmdb().orElseThrow();

    useSet(set(entry(ITEM, RADAR)));
    apply(withItem());

    assertThat(reload(created).getCorrectedValue()).isEqualTo(RADAR_VALUE);
    assertThat(reload(created).getLiftedAt()).isNull();
    assertThat(p4kType()).isEqualTo("Radar");
    assertThat(details(created.getId(), "CATALOGUE_CORRECTION_CHANGED"))
        .contains("changed=correctedValue", "source=SCMDB");

    useSet(set());
    apply(withItem());

    P4kCorrection lifted = reload(created);
    assertThat(lifted.getLiftedAt()).isNotNull();
    assertThat(lifted.getLiftedBy()).isNull();
    assertThat(liveScmdb()).isEmpty();
    assertThat(p4kType()).isEqualTo("Cooler");
    assertThat(events(created.getId()))
        .containsExactly(
            "CATALOGUE_CORRECTION_CREATED",
            "CATALOGUE_CORRECTION_CHANGED",
            "CATALOGUE_CORRECTION_LIFTED");
    assertThat(details(created.getId(), "CATALOGUE_CORRECTION_LIFTED")).contains("source=SCMDB");
  }

  @Test
  void anEntryAboutARecordTheExportDoesNotList_makesNothing_andACorrectionWhoseRecordLeftRests() {
    useSet(set(entry(ITEM, POWER_PLANT), entry(ABSENT, RADAR)));

    UUID first = apply(withItem());

    P4kCorrection held = liveScmdb().orElseThrow();
    assertThat(correctionRepository.findAll())
        .noneMatch(correction -> ABSENT.equals(correction.getRecordGuid()));
    assertThat(scmdbCases(first)).isEmpty();

    UUID second = apply(P4kTestCatalogues.tree());

    assertThat(reload(held).getLiftedAt()).isNull();
    assertThat(reload(held).getLastAppliedRunId()).isEqualTo(first);
    assertThat(scmdbCases(second)).isEmpty();

    useSet(set());
    apply(P4kTestCatalogues.tree());

    assertThat(reload(held).getLiftedAt()).isNull();
    assertThat(events(held.getId())).containsExactly("CATALOGUE_CORRECTION_CREATED");
  }

  @Test
  void aCuratorsCorrectionOfAnotherValue_winsAndOpensOneCase_whoseLiftLetsTheScmdbValueApply() {
    P4kCorrection curator = curatorType(RADAR_VALUE);
    useSet(set(entry(ITEM, POWER_PLANT)));

    UUID first = apply(withItem());

    assertThat(p4kType()).isEqualTo("Radar");
    P4kCorrection beaten = liveScmdb().orElseThrow();
    assertThat(beaten.getCorrectedValue()).isEqualTo(POWER_PLANT_VALUE);
    assertThat(beaten.getLastAppliedRunId()).isNull();
    assertThat(reload(curator).getLastAppliedRunId()).isEqualTo(first);
    P4kReviewCase differs = onlyOpenCase(first, P4kReviewReason.SCMDB_CURATOR_DIFFERS);
    assertThat(differs.getCorrectionId()).isEqualTo(curator.getId());

    reviewService.resolve(
        differs.getId(), P4kReviewResolution.LIFT, null, null, differs.getVersion(), CURATOR);
    flushAndClear();

    assertThat(reload(curator).getLiftedAt()).isNotNull();
    assertThat(reload(curator).getLiftedBy()).isEqualTo(CURATOR);

    UUID second = apply(withItem());

    assertThat(p4kType()).isEqualTo("PowerPlant");
    assertThat(liveScmdb().orElseThrow().getLastAppliedRunId()).isEqualTo(second);
    assertThat(reload(differs).getStatus()).isEqualTo(P4kReviewStatus.REVIEWED);
    assertThat(reload(differs).getResolution()).isEqualTo(P4kReviewResolution.LIFT);
    assertThat(scmdbCases(second)).isEmpty();
  }

  @Test
  void aCuratorsCorrectionOfTheSameValue_opensNoCase() {
    P4kCorrection curator = curatorType(POWER_PLANT_VALUE);
    useSet(set(entry(ITEM, POWER_PLANT)));

    UUID run = apply(withItem());

    assertThat(p4kType()).isEqualTo("PowerPlant");
    assertThat(reload(curator).getLastAppliedRunId()).isEqualTo(run);
    assertThat(liveScmdb().orElseThrow().getLastAppliedRunId()).isNull();
    assertThat(scmdbCases(run)).isEmpty();
  }

  @Test
  void anEntryTheMapperCannotMap_opensOneUnmappedCase_whichIsKeptButNeverLifted() {
    useSet(set(entry(ITEM, "{\"cgItemType\":\"Cooler\"}")));

    UUID first = apply(withItem());

    assertThat(scmdbCorrectionsOfItem()).isEmpty();
    assertThat(p4kType()).isEqualTo("Cooler");
    P4kReviewCase unmapped = onlyOpenCase(first, P4kReviewReason.SCMDB_ENTRY_UNMAPPED);
    assertThat(unmapped.getCorrectionId()).isNull();

    assertThatThrownBy(() ->
            reviewService.resolve(
                unmapped.getId(),
                P4kReviewResolution.LIFT,
                null,
                null,
                unmapped.getVersion(),
                CURATOR))
        .isInstanceOf(BadRequestException.class);
    reviewService.resolve(
        unmapped.getId(), P4kReviewResolution.KEEP, null, null, unmapped.getVersion(), CURATOR);
    flushAndClear();

    assertThat(reload(unmapped).getStatus()).isEqualTo(P4kReviewStatus.REVIEWED);
    assertThat(reload(unmapped).getResolution()).isEqualTo(P4kReviewResolution.KEEP);

    apply(withItem());

    assertThat(reload(unmapped).getStatus()).isEqualTo(P4kReviewStatus.REVIEWED);
    assertThat(reload(unmapped).getResolution()).isEqualTo(P4kReviewResolution.KEEP);
    assertThat(scmdbCorrectionsOfItem()).isEmpty();
  }

  @Test
  void anEntryNamingAnUnknownManufacturer_mapsNotAtAll_andItsCaseClosesOnceTheEntryMaps() {
    useSet(set(entry(ITEM, "{\"attachType\":\"PowerPlant\",\"manufacturer\":\"Nobody Ind\"}")));

    UUID first = apply(withItem());

    assertThat(scmdbCorrectionsOfItem()).isEmpty();
    assertThat(p4kType()).isEqualTo("Cooler");
    P4kReviewCase unmapped = onlyOpenCase(first, P4kReviewReason.SCMDB_ENTRY_UNMAPPED);

    useSet(set(entry(ITEM, POWER_PLANT)));
    UUID second = apply(withItem());

    assertThat(reload(unmapped).getStatus()).isEqualTo(P4kReviewStatus.REVIEWED);
    assertThat(reload(unmapped).getResolution()).isEqualTo(P4kReviewResolution.RESOLVED);
    assertThat(liveScmdb().orElseThrow().getLastAppliedRunId()).isEqualTo(second);
    assertThat(p4kType()).isEqualTo("PowerPlant");
  }

  @Test
  void anEntryNamingTheRowOfTheItemsBorrowingManufacturer_makesNothing_andOpensNoCase() {
    ObjectNode root = withBorrowerRow();
    P4kReducedRecords.itemManufacturer(root, ITEM, BORROWER);
    useSet(set(entry(ITEM, MAX_OX)));

    UUID run = apply(root);

    assertThat(scmdbCorrectionsOfItem()).isEmpty();
    assertThat(scmdbCases(run)).isEmpty();
  }

  @Test
  void anEntryNamingTheRowOfABorrowingManufacturer_movesAnItemOfAnotherBrandToThatRecord() {
    useSet(set(entry(ITEM, MAX_OX)));

    UUID run = apply(withBorrowerRow());

    assertThat(
            correctionRepository.findLive(
                P4kKind.ITEM, ITEM, MANUFACTURER_GUID, null, P4kCorrectionSource.SCMDB))
        .hasValueSatisfying(correction ->
            assertThat(correction.getCorrectedValue()).isEqualTo("\"" + BORROWER + "\""));
    assertThat(scmdbCases(run)).isEmpty();
  }

  @Test
  void aLabelEntry_correctsTheEnglishNameOfTheBlueprintsProducedItem() {
    useSet(
        "{\"blueprintRecords\":{\""
            + ARMS_BLUEPRINT
            + "\":{\"kind\":\"label\",\"expected\":{\"name\":\""
            + LABEL_NAME
            + "\"},\"note\":\""
            + NOTE
            + "\"}}}");

    UUID run = apply(P4kTestCatalogues.tree());

    assertThat(
            correctionRepository.findLive(
                P4kKind.ITEM, ARMS_ITEM, "name.en", null, P4kCorrectionSource.SCMDB))
        .hasValueSatisfying(correction ->
            assertThat(correction.getCorrectedValue()).isEqualTo("\"" + LABEL_NAME + "\""));
    assertThat(correctionRepository.findAll())
        .noneMatch(correction -> ARMS_BLUEPRINT.equals(correction.getRecordGuid()));
    assertThat(scmdbCases(run)).isEmpty();
  }

  @Test
  void aDisabledAddress_getsNoCorrection_andAnotherScmdbValueOpensOneCase() {
    ScmdbDisable disable = disableType(POWER_PLANT_VALUE);
    useSet(set(entry(ITEM, POWER_PLANT)));

    UUID first = apply(withItem());

    assertThat(scmdbCorrectionsOfItem()).isEmpty();
    assertThat(p4kType()).isEqualTo("Cooler");
    assertThat(scmdbCases(first)).isEmpty();

    useSet(set(entry(ITEM, RADAR)));
    UUID second = apply(withItem());

    assertThat(scmdbCorrectionsOfItem()).isEmpty();
    assertThat(p4kType()).isEqualTo("Cooler");
    assertThat(disableRepository.findById(disable.getId())).isPresent();
    P4kReviewCase changed = onlyOpenCase(second, P4kReviewReason.SCMDB_DISABLED_CHANGED);
    assertThat(changed.getCorrectionId()).isNull();

    assertThatThrownBy(() ->
            reviewService.resolve(
                changed.getId(),
                P4kReviewResolution.LIFT,
                null,
                null,
                changed.getVersion(),
                CURATOR))
        .isInstanceOf(BadRequestException.class);
    reviewService.resolve(
        changed.getId(), P4kReviewResolution.KEEP, null, null, changed.getVersion(), CURATOR);
    flushAndClear();

    assertThat(reload(changed).getResolution()).isEqualTo(P4kReviewResolution.KEEP);
    assertThat(disableRepository.findById(disable.getId())).isPresent();
  }
}
