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
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDomain;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventDto;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * What the mass guard holds back stays held, however many rows the held run itself adds, until a
 * run sweeps the kind or table (REQ-P4K-012).
 */
@SpringBootTest
@Transactional
class P4kMassGuardImportTest {

  /** The rows of a kind before the held run. */
  private static final int KNOWN = 50;

  /** The rows the held run would stamp: 6 % of {@link #KNOWN}. */
  private static final int GONE = 3;

  /** The rows the held run adds: {@link #GONE} is below 5 % of the sum. */
  private static final int ADDED = 30;

  /** The reason of a hold measured against the stored rows. */
  private static final String HELD = "SKIPPED_MASS_GUARD";

  /** The reason of a hold measured against the rows before an earlier hold. */
  private static final String STILL_HELD = "SKIPPED_MASS_GUARD_HELD_BASE";

  /** The table of the default mounts. */
  private static final String MOUNTS = "defaultMounts";

  /** The dataset of the blueprint categories. */
  private static final String CATEGORIES = "definitions.blueprintCategories";

  /** The cell of an item's default mounts. */
  private static final String MOUNTS_CELL = "defaultMountEditability";

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobService jobService;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private GameItemDefaultMountRepository mountRepository;
  @Autowired private EntityManager entityManager;
  @Autowired private AuditService auditService;

  private final List<UUID> kept = P4kSweepFixtures.guids(KNOWN - GONE);
  private final List<UUID> gone = P4kSweepFixtures.guids(GONE);
  private final List<UUID> listed = new ArrayList<>(kept);
  private P4kImportRuns runs;
  private P4kSweepFixtures fixtures;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
    fixtures = new P4kSweepFixtures(gameItemRepository, shipTypeRepository);
    fixtures.knownItems(kept);
    fixtures.knownItems(gone);
    listed.addAll(P4kSweepFixtures.guids(ADDED));
  }

  @Test
  void theSameFileAgain_staysHeld_andReportsTheSame_inAPreviewToo() {
    byte[] file = itemsListing(listed);
    assertHeld(file, HELD);

    assertHeld(file, STILL_HELD);
    assertHeld(file, STILL_HELD);

    assertThat(stamped()).isZero();
  }

  @Test
  void aHold_outlivesThePruningOfItsJob() {
    byte[] file = itemsListing(listed);
    assertHeld(file, HELD);
    entityManager.flush();
    entityManager
        .createQuery("UPDATE P4kImportJob j SET j.createdAt = :past, j.status = :done")
        .setParameter("past", Instant.parse("2020-01-01T00:00:00Z"))
        .setParameter("done", P4kImportJobStatus.SUCCEEDED)
        .executeUpdate();
    entityManager.clear();
    assertThat(jobService.pruneOldJobs()).isPositive();

    assertHeld(file, STILL_HELD);
  }

  @Test
  void theOverride_sweeps_andTheNextRunCountsTheStoredRowsAgain() {
    byte[] file = itemsListing(listed);
    assertHeld(file, HELD);

    runs.apply(file, true, true);

    assertThat(stamped()).isEqualTo(GONE);
    P4kImportResultDto next = runs.apply(itemsListing(listed.subList(GONE, listed.size())), true);
    assertThat(items(next).outcome()).isEqualTo(P4kSweepOutcome.SWEPT);
    assertThat(items(next).known()).isEqualTo(KNOWN - GONE + ADDED);
  }

  @Test
  void aFileBelowTheShareOfTheHeldRows_sweeps_andEndsTheHold() {
    assertHeld(itemsListing(listed), HELD);
    List<UUID> back = new ArrayList<>(listed);
    back.addAll(gone.subList(1, GONE));

    P4kImportResultDto swept = runs.apply(itemsListing(back), true);

    assertThat(items(swept).outcome()).isEqualTo(P4kSweepOutcome.SWEPT);
    assertThat(items(swept).known()).isEqualTo(KNOWN);
    assertThat(stamped()).isEqualTo(1);
    P4kImportResultDto next = runs.apply(itemsListing(back.subList(GONE, back.size())), true);
    assertThat(items(next).outcome()).isEqualTo(P4kSweepOutcome.SWEPT);
    assertThat(items(next).known()).isEqualTo(KNOWN + ADDED - 1);
  }

  @Test
  void aPartialRunInBetween_leavesTheHold() {
    byte[] file = itemsListing(listed);
    assertHeld(file, HELD);
    ObjectNode partial = tree(listed);
    P4kReducedRecords.partial(partial, P4kReducedRecords.ITEMS);

    P4kImportResultDto skipped = runs.apply(P4kTestCatalogues.bytes(partial), true);

    assertThat(items(skipped).outcome()).isEqualTo(P4kSweepOutcome.SKIPPED_PARTIAL);
    assertHeld(file, STILL_HELD);
  }

  @Test
  void theOverride_endsTheHold_alsoWhenTheRunCannotSweepTheKind() {
    assertHeld(itemsListing(listed), HELD);

    runs.apply(partialItems(itemsListing(listed)), true, true);

    assertThat(stamped()).isZero();
    P4kImportResultDto next = runs.apply(itemsListing(listed), true);
    assertThat(items(next).outcome()).isEqualTo(P4kSweepOutcome.SWEPT);
    assertThat(items(next).known()).isEqualTo(KNOWN + ADDED);
    assertThat(stamped()).isEqualTo(GONE);
  }

  @Test
  void theOverride_auditsTheHoldItEnds_ofAKindTheRunCannotSweep() {
    assertHeld(itemsListing(listed), HELD);

    UUID runId = runs.apply(partialItems(itemsListing(listed)), true, true).runId();

    assertThat(overrides(runId)).containsExactly("kind=ITEM endedHoldOf=" + KNOWN);
  }

  @Test
  void theOverride_auditsTheHoldItEnds_ofATableNoSweepNames() {
    runs.apply(withMounts(0, KNOWN), true, true);
    runs.apply(withMounts(GONE, KNOWN + ADDED), true);
    ObjectNode root = (ObjectNode) MAPPER.readTree(withMounts(0, KNOWN + ADDED));
    P4kReducedRecords.item(root, kept.getFirst())
        .set(MOUNTS_CELL, P4kCells.withState("unreadable"));

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), true, true).runId();

    assertThat(overrides(runId)).contains("kind=ITEM dataset=" + MOUNTS + " endedHoldOf=" + KNOWN);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void theOverride_leavesAHoldOfAKindItsPreviewDidNotName(boolean partial) {
    List<UUID> other = new ArrayList<>(kept);
    other.addAll(gone.subList(1, GONE));
    byte[] shown = partial ? partialItems(itemsListing(other)) : itemsListing(other);
    P4kImportResultDto preview = runs.preview(shown);
    assertThat(preview.standingHolds()).isEmpty();
    assertHeld(itemsListing(listed), HELD);

    P4kImportResultDto applied = runs.applyShown(shown, preview);

    assertThat(stamped()).isZero();
    assertThat(items(applied).outcome())
        .isEqualTo(partial ? P4kSweepOutcome.SKIPPED_PARTIAL : P4kSweepOutcome.SKIPPED_MASS_GUARD);
    assertThat(applied.standingHolds())
        .isEqualTo(
            partial ? List.of(new P4kImportResultDto.Hold(P4kKind.ITEM, null, KNOWN)) : List.of());
    assertThat(overrides(applied.runId())).isEmpty();
    assertHeld(itemsListing(listed), STILL_HELD);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void theOverride_leavesAHoldOfATableItsPreviewDidNotName(boolean partial) {
    runs.apply(withMounts(0, KNOWN), true, true);
    byte[] shown = partial ? partialItems(withMounts(0, KNOWN)) : withMounts(0, KNOWN);
    P4kImportResultDto preview = runs.preview(shown);
    byte[] held = withMounts(GONE, KNOWN + ADDED);
    runs.apply(held, true);

    P4kImportResultDto applied = runs.applyShown(shown, preview);

    assertThat(sweeps(applied, MOUNTS))
        .extracting(P4kImportResultDto.Sweep::outcome)
        .containsExactly(P4kSweepOutcome.SKIPPED_MASS_GUARD);
    assertThat(overrides(applied.runId())).noneMatch(details -> details.contains(MOUNTS));
    assertThat(sweep(runs.apply(held, true), P4kKind.ITEM, MOUNTS))
        .extracting(P4kImportResultDto.Sweep::outcome, P4kImportResultDto.Sweep::known)
        .containsExactly(P4kSweepOutcome.SKIPPED_MASS_GUARD, KNOWN);
  }

  @Test
  void theOverride_releasesNothingOfAKindItsPreviewNamed_onceAnotherRunWasApplied() {
    byte[] shown = itemsListing(listed);
    P4kImportResultDto preview = runs.preview(shown);
    assertThat(items(preview).outcome()).isEqualTo(P4kSweepOutcome.SKIPPED_MASS_GUARD);
    List<UUID> more = new ArrayList<>(listed);
    more.addAll(P4kSweepFixtures.guids(ADDED));
    runs.apply(itemsListing(more), true);

    P4kImportResultDto applied = runs.applyShown(shown, preview);

    assertThat(stamped()).isZero();
    assertThat(items(applied).outcome()).isEqualTo(P4kSweepOutcome.SKIPPED_MASS_GUARD);
    assertThat(overrides(applied.runId())).isEmpty();
  }

  @Test
  void theOverride_releasesNothingOfATableItsPreviewNamed_onceAnotherRunWasApplied() {
    runs.apply(withMounts(0, KNOWN), true, true);
    byte[] shown = withMounts(GONE, KNOWN + ADDED);
    P4kImportResultDto preview = runs.preview(shown);
    assertThat(sweep(preview, P4kKind.ITEM, MOUNTS).outcome())
        .isEqualTo(P4kSweepOutcome.SKIPPED_MASS_GUARD);
    runs.apply(withMounts(0, KNOWN + 2 * ADDED), true);

    P4kImportResultDto applied = runs.applyShown(shown, preview);

    assertThat(sweep(applied, P4kKind.ITEM, MOUNTS).outcome())
        .isEqualTo(P4kSweepOutcome.SKIPPED_MASS_GUARD);
    assertThat(overrides(applied.runId())).noneMatch(details -> details.contains(MOUNTS));
  }

  @Test
  void theOverride_releasesWhatItsPreviewNamed_withoutARunInBetween() {
    byte[] shown = itemsListing(listed);
    assertHeld(shown, HELD);
    P4kImportResultDto preview = runs.preview(shown);

    runs.applyShown(shown, preview);

    assertThat(stamped()).isEqualTo(GONE);
  }

  @Test
  void aBoxWithoutEffect_saysWhy_inTheResultAndTheAuditLog() {
    byte[] file = itemsListing(listed);
    P4kImportResultDto preview = runs.preview(file);
    P4kImportResultDto first = runs.applyShown(file, preview);
    P4kImportResultDto outdated = runs.applyShown(file, preview);
    P4kImportResultDto unread = runs.applyShown(file, null);
    P4kImportResultDto unticked = runs.apply(file, true);

    assertThat(List.of(first, outdated, unread, unticked))
        .extracting(P4kImportResultDto::massGuardIgnored)
        .containsExactly(
            null,
            P4kMassGuardIgnored.PREVIEW_OUTDATED,
            P4kMassGuardIgnored.PREVIEW_UNREADABLE,
            null);
    assertThat(List.of(outdated, unread, unticked))
        .extracting(P4kImportResultDto::basedOnRunId)
        .containsExactly(first.runId(), outdated.runId(), unread.runId());
    assertThat(audited(CatalogueAuditEventType.CATALOGUE_P4K_APPLIED, outdated.runId()))
        .singleElement()
        .asString()
        .contains("massGuardIgnored=PREVIEW_OUTDATED");
    assertThat(audited(CatalogueAuditEventType.CATALOGUE_P4K_APPLIED, unticked.runId()))
        .singleElement()
        .asString()
        .doesNotContain("massGuardIgnored");
  }

  @Test
  void theOverride_leavesAKindHeld_whoseRemovalOutgrewItsPreview_withoutARunInBetween() {
    byte[] file = itemsListing(listed);
    P4kImportResultDto preview = runs.preview(file);
    fixtures.knownItems(P4kSweepFixtures.guids(1));

    P4kImportResultDto applied = runs.applyShown(file, preview);

    assertThat(items(applied))
        .extracting(P4kImportResultDto.Sweep::outcome, P4kImportResultDto.Sweep::toStamp)
        .containsExactly(P4kSweepOutcome.SKIPPED_MASS_GUARD, GONE + 1);
    assertThat(applied.massGuardIgnored()).isEqualTo(P4kMassGuardIgnored.REMOVAL_GREW);
    assertThat(stamped()).isZero();
    assertThat(overrides(applied.runId())).isEmpty();
  }

  @Test
  void theOverride_leavesATableHeld_whoseRemovalOutgrewItsPreview_andReleasesTheKind() {
    runs.apply(withMounts(0, KNOWN), true, true);
    fixtures.knownItems(P4kSweepFixtures.guids(ADDED));
    byte[] file = withMounts(GONE, KNOWN + ADDED);
    P4kImportResultDto preview = runs.preview(file);
    UUID mounted = gameItemRepository.findByP4kUuid(kept.getFirst()).orElseThrow().getId();
    mountRepository.saveAndFlush(
        new GameItemDefaultMount(mounted, new UUID(2, 0), 1, 0, P4kValueOrigin.UNENCRYPTED));
    long before = stamped();

    P4kImportResultDto applied = runs.applyShown(file, preview);

    assertThat(sweep(applied, P4kKind.ITEM, MOUNTS))
        .extracting(P4kImportResultDto.Sweep::outcome, P4kImportResultDto.Sweep::toStamp)
        .containsExactly(P4kSweepOutcome.SKIPPED_MASS_GUARD, GONE + 1);
    assertThat(applied.massGuardIgnored()).isEqualTo(P4kMassGuardIgnored.REMOVAL_GREW);
    assertThat(overrides(applied.runId())).noneMatch(details -> details.contains(MOUNTS));
    assertThat(items(applied).outcome()).isEqualTo(P4kSweepOutcome.SWEPT);
    assertThat(stamped()).isEqualTo(before + ADDED);
  }

  @Test
  void theOverride_releasesNothing_whenThePreviewCannotBeRead() {
    assertHeld(itemsListing(listed), HELD);

    P4kImportResultDto applied = runs.applyShown(itemsListing(listed), null);

    assertThat(items(applied).outcome()).isEqualTo(P4kSweepOutcome.SKIPPED_MASS_GUARD);
    assertThat(stamped()).isZero();
  }

  @Test
  void anUnreadableGuid_makesItsKindPartial_sweepsNothing_andLeavesTheHold() {
    runs.apply(P4kTestCatalogues.bytes(P4kTestCatalogues.tree()), true, true);
    ObjectNode shorter = P4kTestCatalogues.tree();
    P4kReducedRecords.rows(shorter, CATEGORIES).remove(0);
    P4kImportResultDto held = runs.apply(P4kTestCatalogues.bytes(shorter), true);
    P4kImportResultDto.Sweep before = sweep(held, P4kKind.BLUEPRINT_CATEGORY, null);
    assertThat(before.outcome()).isEqualTo(P4kSweepOutcome.SKIPPED_MASS_GUARD);
    ObjectNode unreadable = P4kTestCatalogues.tree();
    ((ObjectNode) P4kReducedRecords.rows(unreadable, CATEGORIES).get(0)).put("guid", "no-guid");
    byte[] file = P4kTestCatalogues.bytes(unreadable);

    P4kImportResultDto skipped = runs.apply(file, true);

    assertThat(sweep(skipped, P4kKind.BLUEPRINT_CATEGORY, null).outcome())
        .isEqualTo(P4kSweepOutcome.SKIPPED_PARTIAL);
    assertThat(Objects.requireNonNull(skipped.blueprintCategories()).completeness())
        .isEqualTo(P4kCompleteness.PARTIAL);
    assertThat(P4kImportRuns.report(changeRepository, skipped.runId()))
        .filteredOn(change ->
            change.getKind() == P4kKind.BLUEPRINT_CATEGORY
                && change.getChangeType() == P4kChangeType.SWEEP_SKIPPED)
        .extracting(P4kImportChange::getFieldName, P4kImportChange::getOldValue)
        .containsExactlyInAnyOrder(
            tuple("SKIPPED_PARTIAL", String.valueOf(before.known())),
            tuple("MASS_GUARD_HOLD_STANDS", String.valueOf(before.known())));
    assertThat(skipped.standingHolds())
        .containsExactly(
            new P4kImportResultDto.Hold(P4kKind.BLUEPRINT_CATEGORY, null, before.known()));
    assertThat(sweep(runs.apply(file, true, true), P4kKind.BLUEPRINT_CATEGORY, null).vanished())
        .isZero();
  }

  @Test
  void theHoldOfOneKind_leavesAnotherKindAlone() {
    List<UUID> ships = P4kSweepFixtures.guids(KNOWN + 10);
    fixtures.knownShips(ships);
    ObjectNode first = tree(listed);
    P4kSweepFixtures.listOnlyShips(first, P4kTestCatalogues.PLAYER_SHIP, ships);
    assertHeld(P4kTestCatalogues.bytes(first), HELD);
    ObjectNode second = tree(listed);
    P4kSweepFixtures.listOnlyShips(
        second, P4kTestCatalogues.PLAYER_SHIP, ships.subList(GONE, ships.size()));

    P4kImportResultDto result = runs.apply(P4kTestCatalogues.bytes(second), true);

    assertThat(items(result).outcome()).isEqualTo(P4kSweepOutcome.SKIPPED_MASS_GUARD);
    assertThat(sweep(result, P4kKind.SHIP, null).outcome()).isEqualTo(P4kSweepOutcome.SWEPT);
    assertThat(sweep(result, P4kKind.SHIP, null).known()).isEqualTo(KNOWN + 10);
    assertThat(shipTypeRepository.findAll().stream().map(ShipType::getP4kDeletedAt))
        .filteredOn(Objects::nonNull)
        .hasSize(GONE);
  }

  @Test
  void theHoldOfATable_staysInAFurtherRun() {
    runs.apply(withMounts(0, KNOWN), true, true);
    byte[] file = withMounts(GONE, KNOWN + ADDED);

    P4kImportResultDto first = runs.apply(file, true);
    P4kImportResultDto second = runs.apply(file, true);

    assertThat(List.of(first, second))
        .allSatisfy(result -> {
          P4kImportResultDto.Sweep mounts = sweep(result, P4kKind.ITEM, MOUNTS);
          assertThat(mounts.outcome()).isEqualTo(P4kSweepOutcome.SKIPPED_MASS_GUARD);
          assertThat(mounts.known()).isEqualTo(KNOWN);
          assertThat(mounts.toStamp()).isEqualTo(GONE);
        });
    assertThat(skips(P4kImportRuns.report(changeRepository, second.runId()), MOUNTS))
        .containsExactly(STILL_HELD + " " + KNOWN + " " + GONE);
  }

  @Test
  void partialItems_stillLoseTheRowsTheirOwnListNoLongerNames() {
    runs.apply(withMounts(0, KNOWN), true, true);

    P4kImportResultDto result = runs.apply(partialItems(withMounts(1, KNOWN)), true);

    assertThat(sweeps(result, MOUNTS))
        .extracting(P4kImportResultDto.Sweep::outcome, P4kImportResultDto.Sweep::toStamp)
        .containsExactly(
            tuple(P4kSweepOutcome.SWEPT, 1), tuple(P4kSweepOutcome.SKIPPED_PARTIAL, 0));
    P4kImportResultDto next = runs.apply(withMounts(1, KNOWN), true);
    assertThat(sweep(next, P4kKind.ITEM, MOUNTS).known()).isEqualTo(KNOWN - 1);
  }

  /**
   * Previews and applies a file and checks that both hold the gone items back alike.
   *
   * @param file the file
   * @param reason the reason in the report
   */
  private void assertHeld(byte @NotNull [] file, @NotNull String reason) {
    P4kImportService.P4kPreview preview = runs.previewWithReport(file);
    P4kImportResultDto applied = runs.apply(file, true);

    assertThat(items(applied)).isEqualTo(items(preview.result()));
    assertThat(items(applied).outcome()).isEqualTo(P4kSweepOutcome.SKIPPED_MASS_GUARD);
    assertThat(items(applied).known()).isEqualTo(KNOWN);
    assertThat(items(applied).toStamp()).isEqualTo(GONE);
    String row = reason + " " + KNOWN + " " + GONE;
    assertThat(skips(preview.changes(), null)).containsExactly(row);
    assertThat(skips(P4kImportRuns.report(changeRepository, applied.runId()), null))
        .containsExactly(row);
  }

  @NotNull
  private List<String> overrides(@Nullable UUID runId) {
    return audited(CatalogueAuditEventType.CATALOGUE_P4K_MASS_GUARD_OVERRIDDEN, runId);
  }

  @NotNull
  private List<String> audited(@NotNull CatalogueAuditEventType type, @Nullable UUID runId) {
    return auditService
        .getEvents(AuditDomain.CATALOGUE, null, null, null, type, null, PageRequest.of(0, 50))
        .getContent()
        .stream()
        .filter(event -> Objects.equals(runId, event.subjectId()))
        .map(AuditEventDto::details)
        .toList();
  }

  @NotNull
  private static List<String> skips(
      @NotNull List<P4kImportChange> changes, @Nullable String table) {
    return changes.stream()
        .filter(change -> change.getChangeType() == P4kChangeType.SWEEP_SKIPPED)
        .filter(change -> change.getKind() == P4kKind.ITEM)
        .filter(change -> Objects.equals(table, change.getClassName()))
        .map(change ->
            change.getFieldName() + " " + change.getOldValue() + " " + change.getNewValue())
        .toList();
  }

  private static P4kImportResultDto.@NotNull Sweep items(@NotNull P4kImportResultDto result) {
    return sweep(result, P4kKind.ITEM, null);
  }

  private static P4kImportResultDto.@NotNull Sweep sweep(
      @NotNull P4kImportResultDto result, @NotNull P4kKind kind, @Nullable String table) {
    return result.sweeps().stream()
        .filter(sweep -> sweep.kind() == kind && Objects.equals(table, sweep.dataset()))
        .findFirst()
        .orElseThrow();
  }

  @NotNull
  private static List<P4kImportResultDto.Sweep> sweeps(
      @NotNull P4kImportResultDto result, @NotNull String table) {
    return result.sweeps().stream().filter(sweep -> table.equals(sweep.dataset())).toList();
  }

  private static byte @NotNull [] partialItems(byte @NotNull [] file) {
    ObjectNode root = (ObjectNode) MAPPER.readTree(file);
    P4kReducedRecords.partial(root, P4kReducedRecords.ITEMS);
    return P4kTestCatalogues.bytes(root);
  }

  private long stamped() {
    entityManager.flush();
    entityManager.clear();
    return gameItemRepository.findAll().stream()
        .map(GameItem::getP4kDeletedAt)
        .filter(Objects::nonNull)
        .count();
  }

  private static byte @NotNull [] itemsListing(@NotNull List<UUID> guids) {
    return P4kTestCatalogues.bytes(tree(guids));
  }

  @NotNull
  private static ObjectNode tree(@NotNull List<UUID> guids) {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kSweepFixtures.listOnlyItems(root, P4kTestCatalogues.SHIELD, guids);
    return root;
  }

  /**
   * Returns a file whose only item with mounts is the first kept one, on a range of vehicles.
   *
   * @param from the first vehicle
   * @param to the vehicle after the last
   * @return the file
   */
  private byte @NotNull [] withMounts(int from, int to) {
    ObjectNode root = tree(listed);
    for (JsonNode item : P4kReducedRecords.rows(root, P4kReducedRecords.ITEMS)) {
      ((ObjectNode) item).remove(MOUNTS_CELL);
    }
    List<String> vehicles = new ArrayList<>();
    for (int vehicle = from; vehicle < to; vehicle++) {
      vehicles.add(
          "{\"vehicleGuid\":\"" + new UUID(1, vehicle) + "\",\"editable\":1,\"uneditable\":0}");
    }
    P4kReducedRecords.item(root, kept.getFirst())
        .set(
            MOUNTS_CELL,
            MAPPER.readTree(
                "{\"state\":\"present\",\"containsEncryptedSource\":false,"
                    + "\"value\":{\"byVehicle\":["
                    + String.join(",", vehicles)
                    + "]}}"));
    return P4kTestCatalogues.bytes(root);
  }
}
