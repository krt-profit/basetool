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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kRejectionReason;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kUploadRejectedException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The upload gate reads the head of a reduced p4kx Basetool catalogue and accepts only a complete
 * LIVE export of format 1 in the profile of p4kx 0.5.1 or later (REQ-P4K-001, REQ-P4K-002).
 */
class P4kReducedUploadGateTest {

  /** A held limit the reduced fixture stays below. */
  private static final long HELD_LIMIT = 256_000_000L;

  /** A loadout row limit far above the reduced fixture's largest loadout row. */
  private static final int ROW_LIMIT = 100_000;

  /** The dataset of the p4kx 0.5.1 profile whose path in {@code exportHealth.scope} marks it. */
  private static final String PROFILE_DATASET = "placements.locationInventories";

  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

  @NotNull
  private P4kUploadGate gate(long heldLimit, long loadoutRowLimit) {
    return new P4kUploadGate(
        P4kTestCatalogues.readers(),
        new P4kImportProperties(1_000_000_000L, heldLimit, loadoutRowLimit),
        new P4kRejections(meters));
  }

  @NotNull
  private P4kUploadGate gate(long heldLimit) {
    return gate(heldLimit, P4kTestCatalogues.LOADOUT_ROW_LIMIT);
  }

  private void assertRefused(@NotNull ObjectNode root, @NotNull P4kRejectionReason reason) {
    assertRefused(P4kTestCatalogues.bytes(root), HELD_LIMIT, reason);
  }

  private void assertRefused(
      byte @NotNull [] upload, long heldLimit, @NotNull P4kRejectionReason reason) {
    assertRefused(gate(heldLimit), upload, reason);
  }

  private void assertRefused(
      @NotNull P4kUploadGate gate, byte @NotNull [] upload, @NotNull P4kRejectionReason reason) {
    assertThatThrownBy(() -> gate.check(upload))
        .isInstanceOfSatisfying(
            P4kUploadRejectedException.class, e -> assertThat(e.getReason()).isEqualTo(reason));
    assertThat(
            meters
                .find(CatalogueMetricNames.P4K_IMPORT_REJECTED)
                .tag("reason", reason.tagValue())
                .counter()
                .count())
        .isEqualTo(1.0);
  }

  @NotNull
  private static ObjectNode catalog(@NotNull ObjectNode root) {
    return (ObjectNode) root.get("catalog");
  }

  @NotNull
  private static ObjectNode source(@NotNull ObjectNode root) {
    return (ObjectNode) catalog(root).get("source");
  }

  @NotNull
  private static ArrayNode loadouts(@NotNull ObjectNode root) {
    return (ArrayNode) catalog(root).get("loadouts");
  }

  @Test
  void aCompleteLiveExport_isAcceptedPlainAndCompressed() {
    byte[] plain = P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE);
    for (byte[] upload :
        new byte[][] {plain, P4kTestCatalogues.gzip(plain), P4kTestCatalogues.zstd(plain)}) {
      assertThat(gate(HELD_LIMIT).check(upload).getUploadedBytes()).isEqualTo(upload.length);
    }
    assertThat(meters.find(CatalogueMetricNames.P4K_IMPORT_REJECTED).counters()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 2})
  void anotherFormatVersion_isRefusedAsSchemaVersion(int formatVersion) {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    root.put("formatVersion", formatVersion);

    assertRefused(root, P4kRejectionReason.SCHEMA_VERSION);
  }

  @Test
  void anotherFormatName_isRefusedAsSchemaVersion() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    root.put("format", "p4kx-other-catalog");

    assertRefused(root, P4kRejectionReason.SCHEMA_VERSION);
  }

  @Test
  void anotherSchemaVersionInsideTheEnvelope_isRefusedAsSchemaVersion() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    catalog(root).put("schemaVersion", 4);

    assertRefused(root, P4kRejectionReason.SCHEMA_VERSION);
  }

  @Test
  void anExportOfAProfileBeforeP4kx051_isRefusedAsSchemaVersion() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ArrayNode scope = (ArrayNode) catalog(root).get("exportHealth").get("scope");
    for (int index = scope.size() - 1; index >= 0; index--) {
      if (PROFILE_DATASET.equals(scope.get(index).asString())) {
        scope.remove(index);
      }
    }

    assertRefused(root, P4kRejectionReason.SCHEMA_VERSION);
  }

  @Test
  void anExportHealthWithoutScope_isRefusedAsSchemaVersion() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ((ObjectNode) catalog(root).get("exportHealth")).remove("scope");

    assertRefused(root, P4kRejectionReason.SCHEMA_VERSION);
  }

  @Test
  void aTestChannel_isRefused() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    source(root).put("channel", "PTU");

    assertRefused(root, P4kRejectionReason.CHANNEL);
  }

  @Test
  void aCatalogueWithoutBuild_isRefused() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    source(root).putNull("build");

    assertRefused(root, P4kRejectionReason.BUILD_MISSING);
  }

  @Test
  void anExportReadWithoutTheArchiveKey_isRefusedAsIncomplete() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    source(root).put("archiveKey", "absent");

    assertRefused(root, P4kRejectionReason.INCOMPLETE_EXPORT);
  }

  @Test
  void anExportWithEncryptedEntriesUnread_isRefusedAsIncomplete() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    source(root).put("encryptedEntriesUnread", 3);

    assertRefused(root, P4kRejectionReason.INCOMPLETE_EXPORT);
  }

  @Test
  void anExportWhoseHealthIsNotComplete_isRefusedAsIncomplete() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ((ObjectNode) catalog(root).get("exportHealth")).put("status", "partial");

    assertRefused(root, P4kRejectionReason.INCOMPLETE_EXPORT);
  }

  @Test
  void heldDatasetsAboveTheHeldLimit_areRefusedAsTooLarge() {
    byte[] plain = P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE);

    assertRefused(P4kTestCatalogues.zstd(plain), 10_000, P4kRejectionReason.TOO_LARGE);
  }

  @Test
  void datasetsTheImportSkips_doNotCountAgainstTheHeldLimit() {
    byte[] plain = P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE);
    ObjectNode root = P4kTestCatalogues.reducedTree();
    int tailLength = Math.multiplyExact(plain.length, 2);
    ((ObjectNode) catalog(root).get("definitions"))
        .putObject("unreadDataset")
        .put("availability", "available")
        .putArray("rows")
        .add("L".repeat(tailLength));

    assertThat(gate(plain.length).check(P4kTestCatalogues.bytes(root)).getUploadedBytes())
        .isGreaterThan(tailLength);
  }

  @Test
  void aLoadoutRowAboveTheRowLimit_isRefusedAsTooLarge() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ((ObjectNode) loadouts(root).get(0)).put("padding", "L".repeat(ROW_LIMIT));
    byte[] zstd = P4kTestCatalogues.zstd(P4kTestCatalogues.bytes(root));

    assertRefused(gate(HELD_LIMIT, ROW_LIMIT), zstd, P4kRejectionReason.TOO_LARGE);
  }

  @Test
  void aStringAsTheLastLoadoutRow_countsInFull() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    loadouts(root).add("L".repeat(ROW_LIMIT));

    assertRefused(
        gate(HELD_LIMIT, ROW_LIMIT), P4kTestCatalogues.bytes(root), P4kRejectionReason.TOO_LARGE);
  }

  @Test
  void loadoutRowsBelowTheRowLimit_passTheGate_whateverTheirTotal() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ArrayNode loadouts = loadouts(root);
    ObjectNode row = ((ObjectNode) loadouts.get(0).deepCopy()).put("padding", "L".repeat(50_000));
    for (int copy = 0; copy < 50; copy++) {
      loadouts.add(row.deepCopy());
    }
    byte[] plain = P4kTestCatalogues.bytes(root);

    assertThat(plain.length).isGreaterThan(20 * ROW_LIMIT);
    assertThat(gate(HELD_LIMIT, ROW_LIMIT).check(plain).getUploadedBytes()).isEqualTo(plain.length);
  }

  @Test
  void aLoadoutRowAsLargeAsTheLargestOfTheLiveExport_passesTheDefaultLimit() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ((ObjectNode) loadouts(root).get(0))
        .put("padding", "L".repeat(P4kTestCatalogues.LARGEST_LIVE_LOADOUT_ROW_BYTES));
    byte[] zstd = P4kTestCatalogues.zstd(P4kTestCatalogues.bytes(root));

    assertThat(gate(HELD_LIMIT).check(zstd).getUploadedBytes()).isEqualTo(zstd.length);
  }
}
