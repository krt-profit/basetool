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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCommodityDto;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.node.ObjectNode;

/** The commodity join where the catalogue does not tell a value it rests on (REQ-P4K-003). */
class P4kCommodityJoinTest {

  private static final UUID SUBTYPE = UUID.fromString("8950d9c5-8a54-4e2c-87a2-c56c1b9edd3c");

  /** The fixture's light-armour blueprint. */
  private static final UUID ARMS = UUID.fromString("0037f308-adfc-4c4e-994f-cd477e895aab");

  private static final UUID LEADER = guid(1);
  private static final UUID PACKAGING = guid(2);

  @NotNull
  private static UUID guid(int n) {
    return UUID.fromString("0f000000-0000-4000-8000-0000000c000" + n);
  }

  /** Two packagings of one commodity of a type the catalogue does not list. */
  @NotNull
  private static ObjectNode twoPackagings() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kCommodityFixtures.commodity(root, LEADER, "Slam_A", "SLAM", SUBTYPE, null);
    P4kCommodityFixtures.commodity(root, PACKAGING, "Slam_B", "SLAM", SUBTYPE, null);
    return root;
  }

  @NotNull
  private static P4kCatalogue read(@NotNull ObjectNode root) {
    return P4kTestCatalogues.reader()
        .read(new ByteArrayInputStream(P4kTestCatalogues.bytes(root)), Long.MAX_VALUE);
  }

  @NotNull
  private static P4kCommodityJoin join(
      @NotNull P4kCatalogue catalogue, @NotNull Material... stored) {
    Map<UUID, Material> rows = new HashMap<>();
    Arrays.stream(stored).forEach(row -> rows.put(row.getP4kUuid(), row));
    return P4kCommodityJoin.of(
        catalogue,
        P4kResourceTypes.of(catalogue),
        rows::get,
        P4kImportContext.forPreview(catalogue, Instant.EPOCH, Set.of()).getRows());
  }

  @NotNull
  private static P4kCommodityDto record(@NotNull P4kCatalogue catalogue, @NotNull UUID guid) {
    return catalogue.commodities().stream()
        .filter(commodity -> guid.equals(commodity.parsedGuid()))
        .findFirst()
        .orElseThrow();
  }

  @NotNull
  private static Material stored(@NotNull UUID guid, @NotNull String name, @Nullable UUID subtype) {
    Material material = new Material();
    material.setName(name);
    material.setP4kUuid(guid);
    material.setP4kSubtypeUuid(subtype);
    return material;
  }

  @Test
  void aCatalogueThatTellsEveryReference_tellsWhichCommodityNothingReferences() {
    P4kCatalogue catalogue = read(twoPackagings());

    P4kCommodityJoin join = join(catalogue);

    assertThat(join.isWhole()).isTrue();
    assertThat(join.mayBeCreatable(record(catalogue, LEADER))).isFalse();
  }

  @ParameterizedTest
  @ValueSource(strings = {"ingredients", "refinedSubtypeGuid", "subtypeGuid"})
  void aReferenceNobodyCanRead_leavesOpenWhatNothingReferences(@NotNull String field) {
    ObjectNode root = twoPackagings();
    ObjectNode row =
        "ingredients".equals(field)
            ? P4kReducedRecords.blueprintPresentation(root, ARMS)
            : P4kReducedRecords.commodityPresentation(root, P4kCommodityFixtures.BORASE);

    for (boolean missing : new boolean[] {false, true}) {
      if (missing) {
        row.remove(field);
      } else {
        row.put(field, 5);
      }
      P4kCatalogue catalogue = read(root);

      P4kCommodityJoin join = join(catalogue);

      assertThat(join.isWhole()).as("%s missing: %s", field, missing).isFalse();
      assertThat(join.isCreatable(record(catalogue, LEADER))).isFalse();
      assertThat(join.mayBeCreatable(record(catalogue, LEADER))).isTrue();
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {P4kReducedRecords.BLUEPRINT_PRESENTATION, P4kReducedRecords.COMMODITIES})
  void aPartialDataset_leavesOpenWhatNothingReferences(@NotNull String dataset) {
    ObjectNode root = twoPackagings();
    P4kReducedRecords.partial(root, dataset);

    assertThat(join(read(root)).isWhole()).isFalse();
  }

  @Test
  void aCommodityWhoseTypeNobodyCanRead_isJoinedByTheStoredOne() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kCommodityFixtures.commodity(root, LEADER, "Slam_A", "SLAM", SUBTYPE, null);
    P4kReducedRecords.commodityPresentation(root, LEADER).put("subtypeGuid", 5);
    P4kCatalogue catalogue = read(root);

    P4kCommodityJoin join = join(catalogue, stored(LEADER, "SLAM", SUBTYPE));

    assertThat(join.single(SUBTYPE)).isEqualTo(record(catalogue, LEADER));
    assertThat(join.subtype(record(catalogue, LEADER))).isEqualTo(SUBTYPE);
    assertThat(join.isWhole()).isTrue();
    assertThat(join(catalogue).single(SUBTYPE)).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"name", "typeGuid"})
  void aPackagingNobodyCanTellTheNameOrTheGroupOf_staysAPackaging(@NotNull String field) {
    ObjectNode root = twoPackagings();
    P4kReducedRecords.commodityPresentation(root, PACKAGING).put(field, 5);
    P4kCatalogue catalogue = read(root);

    P4kCommodityJoin join = join(catalogue, stored(LEADER, "SLAM", SUBTYPE));

    assertThat(join.leader(record(catalogue, PACKAGING))).isEqualTo(record(catalogue, LEADER));
    assertThat(join.single(SUBTYPE)).isEqualTo(record(catalogue, LEADER));
  }

  @Test
  void aCommodityOfItsOwnWhoseNameNobodyCanRead_isKnownByTheStoredOne() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kCommodityFixtures.commodity(root, LEADER, "Slam_A", "SLAM", SUBTYPE, null);
    P4kCommodityFixtures.commodity(root, PACKAGING, "Slam_B", "SLAM Extract", SUBTYPE, null);
    P4kReducedRecords.commodityPresentation(root, PACKAGING).put("name", 5);
    P4kCatalogue catalogue = read(root);

    P4kCommodityJoin join = join(catalogue, stored(PACKAGING, "SLAM Extract", SUBTYPE));

    assertThat(join.leads(record(catalogue, PACKAGING))).isTrue();
    assertThat(join.single(SUBTYPE)).isNull();
  }

  @Test
  void aTypeWithoutAClassName_leavesTheLeadToTheRecordWithAMaterial() {
    P4kCatalogue catalogue = read(twoPackagings());

    P4kCommodityJoin join = join(catalogue, stored(PACKAGING, "SLAM", SUBTYPE));

    assertThat(join.leader(record(catalogue, LEADER))).isEqualTo(record(catalogue, PACKAGING));
    assertThat(join(catalogue).leader(record(catalogue, PACKAGING)))
        .isEqualTo(record(catalogue, LEADER));
  }
}
