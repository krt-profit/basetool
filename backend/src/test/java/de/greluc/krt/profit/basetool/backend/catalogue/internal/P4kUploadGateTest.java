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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCompression;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The synchronous upload gate accepts only a complete LIVE export of the reduced Basetool catalogue
 * of p4kx 0.5.7 or later that names its Build, within its size limits and the loadout row limit
 * (REQ-P4K-001, REQ-P4K-002).
 */
class P4kUploadGateTest {

  /** The decompressed limit of a gate that refuses nothing for its size. */
  private static final long DECOMPRESSED_LIMIT = 1_000_000_000L;

  /** A held limit the fixtures stay below. */
  private static final long HELD_LIMIT = 512_000_000L;

  /** A loadout row limit far above the reduced fixture's largest loadout row. */
  private static final int ROW_LIMIT = 100_000;

  /** The dataset of the reduced profile whose path in {@code exportHealth.scope} marks it. */
  private static final String PROFILE_DATASET = "placements.locationInventories";

  /** The head of a catalogue of {@code schemaVersion} 2, the format p4kx 0.4 wrote. */
  private static final String VERSION_2_CATALOGUE =
      """
      {"schemaVersion":2,"source":{"channel":"LIVE","build":{"changeNumber":"12913470"}},
       "items":[],"ships":[]}
      """;

  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

  @NotNull
  private P4kUploadGate gate(long decompressedLimit, long heldLimit, long loadoutRowLimit) {
    return new P4kUploadGate(
        P4kTestCatalogues.reader(),
        new P4kImportProperties(decompressedLimit, heldLimit, loadoutRowLimit),
        new P4kRejections(meters));
  }

  @NotNull
  private P4kUploadGate gate(long decompressedLimit, long heldLimit) {
    return gate(decompressedLimit, heldLimit, P4kTestCatalogues.LOADOUT_ROW_LIMIT);
  }

  @NotNull
  private P4kUploadGate gate() {
    return gate(DECOMPRESSED_LIMIT, HELD_LIMIT);
  }

  private double rejected(@NotNull P4kRejectionReason reason) {
    var counter =
        meters
            .find(CatalogueMetricNames.P4K_IMPORT_REJECTED)
            .tag("reason", reason.tagValue())
            .counter();
    return counter == null ? 0 : counter.count();
  }

  private void assertRefused(byte @NotNull [] upload, @NotNull P4kRejectionReason reason) {
    assertRefused(gate(), upload, reason);
  }

  private void assertRefused(@NotNull ObjectNode root, @NotNull P4kRejectionReason reason) {
    assertRefused(P4kTestCatalogues.bytes(root), reason);
  }

  private void assertRefused(
      @NotNull P4kUploadGate gate, byte @NotNull [] upload, @NotNull P4kRejectionReason reason) {
    assertThatThrownBy(() -> gate.check(upload))
        .isInstanceOfSatisfying(
            P4kUploadRejectedException.class, e -> assertThat(e.getReason()).isEqualTo(reason));
    assertThat(rejected(reason)).isEqualTo(1.0);
  }

  @NotNull
  private static ObjectNode source(@NotNull ObjectNode root) {
    return (ObjectNode) P4kReducedRecords.catalog(root).get("source");
  }

  @NotNull
  private static ObjectNode exportHealth(@NotNull ObjectNode root) {
    return (ObjectNode) P4kReducedRecords.catalog(root).get("exportHealth");
  }

  @NotNull
  private static ArrayNode loadouts(@NotNull ObjectNode root) {
    return (ArrayNode) P4kReducedRecords.catalog(root).get("loadouts");
  }

  @Test
  void aCompleteLiveExport_isAcceptedInEveryForm_andStoredCompressed() {
    for (byte[] plain :
        new byte[][] {
          P4kTestCatalogues.fixtureBytes(),
          P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE)
        }) {
      for (byte[] upload :
          new byte[][] {plain, P4kTestCatalogues.gzip(plain), P4kTestCatalogues.zstd(plain)}) {
        P4kAcceptedUpload accepted = gate().check(upload);
        assertThat(accepted.getUploadedBytes()).isEqualTo(upload.length);
        assertThat(P4kCompression.detect(accepted.getStoredPayload()))
            .isNotEqualTo(P4kCompression.PLAIN);
      }
    }
    assertThat(meters.find(CatalogueMetricNames.P4K_IMPORT_REJECTED).counters()).isEmpty();
  }

  @Test
  void zstdWithTheLiveWindowOf128MiB_isAccepted() {
    byte[] zstd = P4kTestCatalogues.zstd(P4kTestCatalogues.fixtureBytes());

    assertThat(windowLog(zstd)).isEqualTo(27);
    assertThat(gate().check(zstd).getStoredPayload()).isEqualTo(zstd);
  }

  @Test
  void zstdWithAWindowAboveTheContractsMaximum_isRefused() {
    byte[] zstd = P4kTestCatalogues.zstd(P4kTestCatalogues.fixtureBytes());
    zstd[5] = (byte) ((28 - 10) << 3);

    assertThat(windowLog(zstd)).isEqualTo(28);
    assertRefused(zstd, P4kRejectionReason.SCHEMA_VERSION);
  }

  /**
   * Reads the window log of a zstd frame that is not single-segment (RFC 8878, 3.1.1.1.2).
   *
   * @param frame the frame
   * @return the window log the header declares
   */
  private static int windowLog(byte @NotNull [] frame) {
    assertThat(frame[4] & 0x20).as("single-segment flag").isZero();
    return ((frame[5] & 0xff) >>> 3) + 10;
  }

  @Test
  void aVersion2CatalogueOfP4kx04_isRefusedAsSchemaVersion() {
    assertRefused(
        VERSION_2_CATALOGUE.getBytes(StandardCharsets.UTF_8), P4kRejectionReason.SCHEMA_VERSION);
  }

  @Test
  void theOldFlatFormat_isRefusedAsSchemaVersion() {
    byte[] oldFormat =
        "{\"manufacturers\":[],\"items\":[{\"guid\":\"x\",\"name\":\"A\"}]}"
            .getBytes(StandardCharsets.UTF_8);

    assertRefused(oldFormat, P4kRejectionReason.SCHEMA_VERSION);
  }

  @Test
  void unreadableContent_isRefusedAsSchemaVersion() {
    assertRefused("not json".getBytes(StandardCharsets.UTF_8), P4kRejectionReason.SCHEMA_VERSION);
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 2})
  void anotherFormatVersion_isRefusedAsSchemaVersion(int formatVersion) {
    ObjectNode root = P4kTestCatalogues.tree();
    root.put("formatVersion", formatVersion);

    assertRefused(root, P4kRejectionReason.SCHEMA_VERSION);
  }

  @Test
  void anotherFormatName_isRefusedAsSchemaVersion() {
    ObjectNode root = P4kTestCatalogues.tree();
    root.put("format", "p4kx-other-catalog");

    assertRefused(root, P4kRejectionReason.SCHEMA_VERSION);
  }

  @ParameterizedTest
  @ValueSource(ints = {2, 4})
  void anotherSchemaVersionInsideTheEnvelope_isRefusedAsSchemaVersion(int schemaVersion) {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.catalog(root).put("schemaVersion", schemaVersion);

    assertRefused(root, P4kRejectionReason.SCHEMA_VERSION);
  }

  @Test
  void anExportOfAProfileBeforeP4kx051_isRefusedAsSchemaVersion() {
    ObjectNode root = P4kTestCatalogues.tree();
    ArrayNode scope = (ArrayNode) exportHealth(root).get("scope");
    for (int index = scope.size() - 1; index >= 0; index--) {
      if (PROFILE_DATASET.equals(scope.get(index).asString())) {
        scope.remove(index);
      }
    }

    assertRefused(root, P4kRejectionReason.SCHEMA_VERSION);
  }

  @Test
  void anExportHealthWithoutScope_isRefusedAsSchemaVersion() {
    ObjectNode root = P4kTestCatalogues.tree();
    exportHealth(root).remove("scope");

    assertRefused(root, P4kRejectionReason.SCHEMA_VERSION);
  }

  @ParameterizedTest
  @ValueSource(strings = {"0.5.6", "0.5.2", "0.5.7-rc.1", "0.4.9", "0.5", "v0.5.7", ""})
  void anExportOfAP4kxBefore057OrOfNoVersion_isRefusedAsSchemaVersion(String toolVersion) {
    ObjectNode root = P4kTestCatalogues.tree();
    source(root).put("toolVersion", toolVersion);

    assertRefused(root, P4kRejectionReason.SCHEMA_VERSION);
  }

  @Test
  void anExportWithoutAToolVersion_isRefusedAsSchemaVersion() {
    ObjectNode root = P4kTestCatalogues.tree();
    source(root).remove("toolVersion");

    assertRefused(root, P4kRejectionReason.SCHEMA_VERSION);
  }

  @ParameterizedTest
  @ValueSource(strings = {"0.5.8", "0.6.0", "1.0.0+build.7"})
  void anExportOfALaterP4kx_isAccepted(String toolVersion) {
    ObjectNode root = P4kTestCatalogues.tree();
    source(root).put("toolVersion", toolVersion);

    assertThat(gate().check(P4kTestCatalogues.bytes(root)).getUploadedBytes()).isPositive();
  }

  @ParameterizedTest
  @ValueSource(strings = {"PTU", "EPTU", "TECH-PREVIEW", "HOTFIX"})
  void aTestChannel_isRefused(String channel) {
    ObjectNode root = P4kTestCatalogues.tree();
    source(root).put("channel", channel);

    assertRefused(root, P4kRejectionReason.CHANNEL);
  }

  @Test
  void aCatalogueWithoutBuild_isRefused() {
    ObjectNode root = P4kTestCatalogues.tree();
    source(root).putNull("build");

    assertRefused(root, P4kRejectionReason.BUILD_MISSING);
  }

  @Test
  void aNonDecimalChangeNumber_countsAsMissingBuild() {
    assertRefused(P4kTestCatalogues.withChangeNumber("12.9"), P4kRejectionReason.BUILD_MISSING);
  }

  @Test
  void anExportReadWithoutTheArchiveKey_isRefusedAsIncomplete() {
    ObjectNode root = P4kTestCatalogues.tree();
    source(root).put("archiveKey", "absent");

    assertRefused(root, P4kRejectionReason.INCOMPLETE_EXPORT);
  }

  @Test
  void anExportWithEncryptedEntriesUnread_isRefusedAsIncomplete() {
    ObjectNode root = P4kTestCatalogues.tree();
    source(root).put("encryptedEntriesUnread", 3);

    assertRefused(root, P4kRejectionReason.INCOMPLETE_EXPORT);
  }

  @Test
  void anExportWhoseHealthIsNotComplete_isRefusedAsIncomplete() {
    ObjectNode root = P4kTestCatalogues.tree();
    exportHealth(root).put("status", "partial");

    assertRefused(root, P4kRejectionReason.INCOMPLETE_EXPORT);
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 2, 3, 4, 5, 6, 7, 8})
  void scansSplitEscapesWithoutReadingOutsideTheChunk(int chunk) throws IOException {
    String literal = "text\\\\u0000";
    String withZero = literal + "\\\\\\u0000tail";
    byte[] buffer = new byte[chunk + 2];
    Arrays.fill(buffer, (byte) '\\');
    try (var scan =
        new P4kUnstorableTextScan(
            new ByteArrayInputStream(withZero.getBytes(StandardCharsets.US_ASCII)))) {
      int total = 0;
      int count;
      while ((count = scan.read(buffer, 1, chunk)) > 0) {
        total += count;
        assertThat(scan.isFound()).isEqualTo(total >= withZero.indexOf("tail"));
      }
      assertThat(total).isEqualTo(withZero.length());
    }
  }

  @Test
  void aTextWithTheCharacterZero_isRefused_whereverItStands() {
    ObjectNode root = P4kTestCatalogues.tree();
    exportHealth(root).put("krtNote", "Krt\u0000Note");

    assertThatThrownBy(() -> gate().check(P4kTestCatalogues.bytes(root)))
        .isInstanceOfSatisfying(
            P4kUploadRejectedException.class,
            e -> assertThat(e.getReason().tagValue()).isEqualTo("unstorable_text"));
  }

  @Test
  void aTextThatSpellsTheEscapeOfTheCharacterZero_isAccepted() {
    ObjectNode root = P4kTestCatalogues.tree();
    exportHealth(root).put("krtNote", "Krt\\u0000Note");

    assertThat(gate().check(P4kTestCatalogues.bytes(root))).isNotNull();
  }

  @Test
  void anUploadAboveTheUploadLimit_isRefusedWithoutReadingIt() {
    byte[] upload = new byte[(int) P4kUploadGate.UPLOAD_LIMIT_BYTES + 1];
    Arrays.fill(upload, (byte) ' ');

    assertRefused(upload, P4kRejectionReason.TOO_LARGE);
  }

  @Test
  void contentAboveTheDecompressedLimit_isRefused_evenWhenItsHeadIsFine() {
    byte[] zstd = P4kTestCatalogues.zstd(P4kTestCatalogues.fixtureBytes());

    assertRefused(gate(10_000, HELD_LIMIT), zstd, P4kRejectionReason.TOO_LARGE);
  }

  @Test
  void heldDatasetsAboveTheHeldLimit_areRefusedAsTooLarge() {
    byte[] zstd = P4kTestCatalogues.zstd(P4kTestCatalogues.fixtureBytes());

    assertRefused(gate(DECOMPRESSED_LIMIT, 10_000), zstd, P4kRejectionReason.TOO_LARGE);
  }

  @Test
  void datasetsTheImportSkips_doNotCountAgainstTheHeldLimit() {
    byte[] plain = P4kTestCatalogues.fixtureBytes();
    ObjectNode root = P4kTestCatalogues.tree();
    int tailLength = Math.multiplyExact(plain.length, 2);
    ((ObjectNode) P4kReducedRecords.catalog(root).get("definitions"))
        .putObject("unreadDataset")
        .put("availability", "available")
        .putArray("rows")
        .add("L".repeat(tailLength));

    assertThat(
            gate(DECOMPRESSED_LIMIT, plain.length)
                .check(P4kTestCatalogues.bytes(root))
                .getUploadedBytes())
        .isGreaterThan(tailLength);
  }

  @Test
  void aLoadoutRowAboveTheRowLimit_isRefusedAsTooLarge() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ((ObjectNode) loadouts(root).get(0)).put("padding", "L".repeat(ROW_LIMIT));
    byte[] zstd = P4kTestCatalogues.zstd(P4kTestCatalogues.bytes(root));

    assertRefused(
        gate(DECOMPRESSED_LIMIT, HELD_LIMIT, ROW_LIMIT), zstd, P4kRejectionReason.TOO_LARGE);
  }

  @Test
  void aStringAsTheLastLoadoutRow_countsInFull() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    loadouts(root).add("L".repeat(ROW_LIMIT));

    assertRefused(
        gate(DECOMPRESSED_LIMIT, HELD_LIMIT, ROW_LIMIT),
        P4kTestCatalogues.bytes(root),
        P4kRejectionReason.TOO_LARGE);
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
    assertThat(gate(DECOMPRESSED_LIMIT, HELD_LIMIT, ROW_LIMIT).check(plain).getUploadedBytes())
        .isEqualTo(plain.length);
  }

  @Test
  void aLoadoutRowAsLargeAsTheLargestOfTheLiveExport_passesTheDefaultLimit() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ((ObjectNode) loadouts(root).get(0))
        .put("padding", "L".repeat(P4kTestCatalogues.LARGEST_LIVE_LOADOUT_ROW_BYTES));
    byte[] zstd = P4kTestCatalogues.zstd(P4kTestCatalogues.bytes(root));

    assertThat(gate().check(zstd).getUploadedBytes()).isEqualTo(zstd.length);
  }
}
