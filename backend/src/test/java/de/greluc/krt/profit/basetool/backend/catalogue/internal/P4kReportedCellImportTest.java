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
import static org.junit.jupiter.params.provider.Arguments.arguments;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * A value nobody can read is reported with its record although no column of the record's row holds
 * it, because the import links or names other rows by it (REQ-P4K-003).
 */
@SpringBootTest
@Transactional
class P4kReportedCellImportTest {

  private static final UUID TITAN = P4kTestCatalogues.PLAYER_SHIP;
  private static final UUID BLUEPRINT = UUID.fromString("0037f308-adfc-4c4e-994f-cd477e895aab");
  private static final UUID TUNGSTEN = UUID.fromString("60f116f4-c02a-45b2-9ded-333747795124");
  private static final String UNREADABLE = "unreadable";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;

  @NotNull
  private static Stream<Arguments> cells() {
    Function<ObjectNode, ObjectNode> ship = root -> P4kReducedRecords.ship(root, TITAN);
    Function<ObjectNode, ObjectNode> blueprint =
        root -> P4kReducedRecords.blueprintPresentation(root, BLUEPRINT);
    Function<ObjectNode, ObjectNode> resource = P4kReportedCellImportTest::resource;
    return Stream.of(
        arguments(TITAN, ship, "vehicleManufacturer", "manufacturer_id"),
        arguments(TITAN, ship, "variantOf", "variantOf"),
        arguments(BLUEPRINT, blueprint, "name", "name"),
        arguments(BLUEPRINT, blueprint, "ingredients", "ingredients"),
        arguments(TUNGSTEN, resource, "name", "name"),
        arguments(TUNGSTEN, resource, "groupGuids", "group_guids"));
  }

  @NotNull
  private static ObjectNode resource(@NotNull ObjectNode root) {
    return P4kReducedRecords.row(
        root, P4kReducedRecords.RESOURCE_TYPES, "guid", TUNGSTEN.toString());
  }

  @ParameterizedTest
  @MethodSource("cells")
  void aPreviewAndAnApply_nameTheCellNobodyCanRead(
      @NotNull UUID guid,
      @NotNull Function<ObjectNode, ObjectNode> row,
      @NotNull String cell,
      @NotNull String field) {
    P4kImportRuns runs = new P4kImportRuns(service, jobRepository);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.name(root, resource(root), "name", "Tungsten", null);
    UUID whole = runs.apply(P4kTestCatalogues.bytes(root), true).runId();
    assertThat(unread(P4kImportRuns.report(changeRepository, whole), guid)).doesNotContain(field);
    row.apply(root).set(cell, P4kCells.withState(UNREADABLE));
    byte[] catalogue = P4kTestCatalogues.bytes(root);

    assertThat(unread(runs.previewWithReport(catalogue).changes(), guid)).contains(field);
    UUID runId = runs.apply(catalogue, true, true).runId();
    assertThat(unread(P4kImportRuns.report(changeRepository, runId), guid)).contains(field);
  }

  @NotNull
  private static List<String> unread(@NotNull List<P4kImportChange> changes, @NotNull UUID guid) {
    return changes.stream()
        .filter(change -> guid.equals(change.getGuid()))
        .filter(change -> UNREADABLE.equals(change.getNewValue()))
        .map(P4kImportChange::getFieldName)
        .toList();
  }
}
