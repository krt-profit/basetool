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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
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

  /** The table of the item tags. */
  private static final String TAGS = "itemTags";

  /** The cell of an item's default mounts. */
  private static final String MOUNTS_CELL = "defaultMountEditability";

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobService jobService;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private EntityManager entityManager;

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
  void theHoldOfAListTable_outlivesARunWithPartialItems() {
    runs.apply(withMounts(0, KNOWN), true, true);
    byte[] file = withMounts(GONE, KNOWN + ADDED);
    assertTableHeld(file, MOUNTS, HELD);

    P4kImportResultDto between = runs.apply(partialItems(withMounts(0, KNOWN + ADDED)), true);

    assertThat(sweeps(between, MOUNTS))
        .extracting(P4kImportResultDto.Sweep::outcome)
        .containsExactly(P4kSweepOutcome.SKIPPED_PARTIAL);
    assertTableHeld(file, MOUNTS, STILL_HELD);
  }

  @Test
  void theHoldOfARowTable_outlivesARunWithPartialItems() {
    List<UUID> all = new ArrayList<>(kept);
    all.addAll(gone);
    runs.apply(itemsListing(all), true);
    byte[] file = itemsListing(listed);
    assertTableHeld(file, TAGS, HELD);

    P4kImportResultDto between = runs.apply(partialItems(file), true);

    assertThat(sweeps(between, TAGS))
        .extracting(P4kImportResultDto.Sweep::outcome)
        .containsExactly(P4kSweepOutcome.SKIPPED_PARTIAL);
    assertTableHeld(file, TAGS, STILL_HELD);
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
   * Previews and applies a file and checks that both hold the gone rows of a table back alike.
   *
   * @param file the file
   * @param table the table
   * @param reason the reason in the report
   */
  private void assertTableHeld(
      byte @NotNull [] file, @NotNull String table, @NotNull String reason) {
    P4kImportService.P4kPreview preview = runs.previewWithReport(file);
    P4kImportResultDto applied = runs.apply(file, true);

    String row = reason + " " + KNOWN + " " + GONE;
    assertThat(skips(preview.changes(), table)).containsExactly(row);
    assertThat(skips(P4kImportRuns.report(changeRepository, applied.runId()), table))
        .containsExactly(row);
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
