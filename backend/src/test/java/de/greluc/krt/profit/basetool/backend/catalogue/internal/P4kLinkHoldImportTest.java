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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.List;
import java.util.UUID;
import org.assertj.core.groups.Tuple;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * What the mass guard holds back in a table of links outlives an APPLY that cannot tell about the
 * links of every owner (REQ-P4K-012).
 */
@SpringBootTest
@Transactional
class P4kLinkHoldImportTest {

  /** The links before the held run. */
  private static final int KNOWN = 50;

  /** The links the held run would remove: 6 % of {@link #KNOWN}. */
  private static final int GONE = 3;

  /** The links after the held run: {@link #GONE} is below 5 % of them. */
  private static final int ALL = 80;

  /** The Avenger paint of the fixture. */
  private static final UUID PAINT = UUID.fromString("05694347-4761-446b-8305-78e8af4b911a");

  private static final String PAINTS = "paints";
  private static final String SHOP_ITEMS = "shopItems";
  private static final String SHIP_VARIANTS = "shipVariants";
  private static final String PARTIAL = P4kSweepOutcome.SKIPPED_PARTIAL.name();
  private static final String EMPTY = P4kSweepOutcome.SKIPPED_EMPTY.name();

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;

  private final List<UUID> guids = P4kSweepFixtures.guids(ALL);
  private P4kImportRuns runs;
  private P4kSweepFixtures fixtures;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
    fixtures = new P4kSweepFixtures(gameItemRepository, shipTypeRepository);
  }

  @Test
  void theHoldOfThePaints_outlivesPartialAndEmptyPaints() {
    fixtures.knownItem(PAINT);
    fixtures.knownShips(guids);
    ObjectNode partial = paintFitting(guids);
    P4kReducedRecords.partial(partial, P4kReducedRecords.PAINTS);
    ObjectNode empty = P4kTestCatalogues.tree();
    P4kReducedRecords.rows(empty, P4kReducedRecords.PAINTS).removeAll();

    runs.apply(P4kTestCatalogues.bytes(paintFitting(guids.subList(0, KNOWN))), false);
    ObjectNode file = paintFitting(guids.subList(GONE, ALL));

    assertHoldOutlives(file, partial, PARTIAL, P4kKind.ITEM, PAINTS);
    assertHoldOutlives(file, empty, EMPTY, P4kKind.ITEM, PAINTS);
  }

  @Test
  void theHoldOfTheShopItems_outlivesPartialAndEmptyShops() {
    fixtures.knownItems(guids);
    ObjectNode partial = shopSelling(guids);
    P4kReducedRecords.partial(partial, P4kReducedRecords.SHOPS);
    ObjectNode empty = P4kTestCatalogues.tree();
    P4kShopFixtures.shops(empty).removeAll();

    runs.apply(P4kTestCatalogues.bytes(shopSelling(guids.subList(0, KNOWN))), false);
    ObjectNode file = shopSelling(guids.subList(GONE, ALL));

    assertHoldOutlives(file, partial, PARTIAL, P4kKind.SHOP, SHOP_ITEMS);
    assertHoldOutlives(file, empty, EMPTY, P4kKind.SHOP, SHOP_ITEMS);
  }

  @Test
  void theHoldOfTheVariants_outlivesPartialShipsAndACatalogueWithoutVariants() {
    ObjectNode partial = variants(guids);
    P4kReducedRecords.partial(partial, P4kReducedRecords.SHIPS);
    ObjectNode without = P4kTestCatalogues.tree();
    P4kReducedRecords.keys(without, P4kReducedRecords.SHIPS, "guid")
        .forEach(guid -> P4kReducedRecords.ship(without, guid).putNull("variantOf"));

    runs.apply(P4kTestCatalogues.bytes(variants(guids.subList(0, KNOWN))), false);
    ObjectNode file = variants(guids.subList(GONE, ALL));

    assertHoldOutlives(file, partial, PARTIAL, P4kKind.SHIP, SHIP_VARIANTS);
    assertHoldOutlives(file, without, EMPTY, P4kKind.SHIP, SHIP_VARIANTS);
  }

  /**
   * Applies a held file, another one and the held one again, and checks that the hold stands.
   *
   * @param file the file whose removals the guard holds back
   * @param between the file that does not tell about every owner
   * @param reason why that one keeps the rows
   * @param kind the kind the table belongs to
   * @param table the table's name in the report
   */
  private void assertHoldOutlives(
      @NotNull ObjectNode file,
      @NotNull ObjectNode between,
      @NotNull String reason,
      @NotNull P4kKind kind,
      @NotNull String table) {
    assertThat(skipped(file, kind, table))
        .singleElement()
        .satisfies(row -> assertThat(row.toList()).element(1).isEqualTo(String.valueOf(GONE)));

    assertThat(skipped(between, kind, table)).containsExactly(tuple(reason, "0"));

    assertThat(skipped(file, kind, table))
        .containsExactly(tuple(P4kMassGuard.HELD_BASE, String.valueOf(GONE)));
  }

  /**
   * Previews and applies a file and checks that both report the same skipped sweeps of a table.
   *
   * @param file the file
   * @param kind the kind the table belongs to
   * @param table the table's name in the report
   * @return the skipped sweeps
   */
  @NotNull
  private List<Tuple> skipped(
      @NotNull ObjectNode file, @NotNull P4kKind kind, @NotNull String table) {
    byte[] bytes = P4kTestCatalogues.bytes(file);
    List<Tuple> preview =
        P4kImportRuns.skippedSweeps(runs.previewWithReport(bytes).changes(), kind, table);
    UUID runId = runs.apply(bytes, false).runId();
    assertThat(
            P4kImportRuns.skippedSweeps(P4kImportRuns.report(changeRepository, runId), kind, table))
        .isEqualTo(preview);
    return preview;
  }

  @NotNull
  private static ObjectNode paintFitting(@NotNull List<UUID> ships) {
    ObjectNode root = P4kTestCatalogues.tree();
    ArrayNode list =
        P4kReducedRecords.row(root, P4kReducedRecords.PAINTS, "itemGuid", PAINT.toString())
            .putArray("shipGuids");
    ships.forEach(ship -> list.add(ship.toString()));
    return root;
  }

  @NotNull
  private static ObjectNode shopSelling(@NotNull List<UUID> items) {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kShopFixtures.withItems(
        P4kShopFixtures.shop(root, P4kShopFixtures.DUMPERS_DEPOT), items.toArray(UUID[]::new));
    return root;
  }

  @NotNull
  private static ObjectNode variants(@NotNull List<UUID> ships) {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kSweepFixtures.listOnlyShips(root, P4kTestCatalogues.AI_SHIP, ships);
    return root;
  }
}
