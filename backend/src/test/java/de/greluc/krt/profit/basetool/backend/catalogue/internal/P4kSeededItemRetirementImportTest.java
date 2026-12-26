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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/** A seeded item no rule would create and no member references hides itself (REQ-P4K-056). */
@SpringBootTest
@Transactional
class P4kSeededItemRetirementImportTest {

  /** The fixture's seat access: named, {@code playability} {@code null}. */
  private static final UUID SEAT = UUID.fromString("000ec670-7acc-4771-b567-7c939d2a80c0");

  /** The fixture's heavy-armour blueprint. */
  private static final UUID HEAVY_BLUEPRINT =
      UUID.fromString("005d95db-96ca-45b7-9647-7e7537b8fac8");

  @Autowired private P4kImportService imports;
  @Autowired private P4kImportJobRepository jobs;
  @Autowired private P4kReviewCaseRepository cases;
  @Autowired private P4kImportChangeRepository changes;
  @Autowired private GameItemRepository items;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(imports, jobs);
  }

  @Test
  void anUnreferencedSeededItemNoRuleWouldCreateIsHidden() {
    GameItem seeded = items.saveAndFlush(seededSeat());

    UUID runId = runs.apply(P4kTestCatalogues.fixtureBytes(), false).runId();

    assertThat(seeded.getP4kHiddenAt()).isNotNull();
    assertThat(seededCase()).isFalse();
    assertThat(P4kImportRuns.report(changes, runId))
        .anyMatch(change ->
            change.getChangeType() == P4kChangeType.CHANGED
                && change.getKind() == P4kKind.ITEM
                && SEAT.equals(change.getGuid())
                && "p4k_hidden_at".equals(change.getFieldName()));
  }

  @Test
  void aSeededItemWhosePlayabilityNobodyCanReadStaysVisible() {
    GameItem seeded = items.saveAndFlush(seededSeat());
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.item(root, SEAT).put("playability", 5);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), false).runId();

    assertThat(seeded.getP4kHiddenAt()).isNull();
    assertThat(seededCase()).isFalse();
    assertThat(reported(runId, SEAT, "playability")).containsExactly("unreadable");
  }

  @Test
  void aSeededItemOfAnUnknownPlayabilityStaysVisible() {
    GameItem seeded = items.saveAndFlush(seededSeat());
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.item(root, SEAT).put("playability", "krt-unheard-of");

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), false).runId();

    assertThat(seeded.getP4kHiddenAt()).isNull();
    assertThat(seededCase()).isFalse();
    assertThat(reported(runId, SEAT, "playability")).containsExactly("krt-unheard-of");
  }

  /** What an export does not tell of the shop and the blueprint that keep the seat. */
  private enum Untold {
    LIST_OF_ANOTHER_FORM(root -> cubbyBlast(root).put("itemGuids", 5), true),
    LIST_MISSING(root -> cubbyBlast(root).remove("itemGuids"), false),
    ENTRY_OF_ANOTHER_FORM(
        root ->
            P4kShopFixtures.itemGuids(root, P4kShopFixtures.CUBBY_BLAST).set(0, root.numberNode(5)),
        true),
    KEY_OF_ANOTHER_FORM(root -> cubbyBlast(root).put("key", 5), true),
    PRODUCT_OF_ANOTHER_FORM(root -> blueprint(root).put("producedItem", 5), true),
    PRODUCT_NO_GUID(root -> blueprint(root).put("producedItem", "seat"), true),
    PRODUCT_MISSING(root -> blueprint(root).remove("producedItem"), false);

    private final Consumer<ObjectNode> change;
    private final boolean isReported;

    Untold(@NotNull Consumer<ObjectNode> change, boolean isReported) {
      this.change = change;
      this.isReported = isReported;
    }

    private boolean isOfShop() {
      return switch (this) {
        case LIST_OF_ANOTHER_FORM, LIST_MISSING, ENTRY_OF_ANOTHER_FORM, KEY_OF_ANOTHER_FORM -> true;
        case PRODUCT_OF_ANOTHER_FORM, PRODUCT_NO_GUID, PRODUCT_MISSING -> false;
      };
    }

    @NotNull
    private static ObjectNode cubbyBlast(@NotNull ObjectNode root) {
      return P4kShopFixtures.shop(root, P4kShopFixtures.CUBBY_BLAST);
    }

    @NotNull
    private static ObjectNode blueprint(@NotNull ObjectNode root) {
      return P4kReducedRecords.blueprintPresentation(root, HEAVY_BLUEPRINT);
    }
  }

  /** The seat is kept by one shop or one blueprint only, whose stored link then decides. */
  @ParameterizedTest
  @EnumSource(Untold.class)
  void aSeededItemTheStoredShopOrBlueprintKeepsStaysVisibleWhenTheExportDoesNotTell(
      @NotNull Untold untold) {
    GameItem seeded = items.saveAndFlush(seededSeat());
    ObjectNode root = P4kTestCatalogues.tree();
    if (untold.isOfShop()) {
      P4kShopFixtures.itemGuids(root, P4kShopFixtures.CUBBY_BLAST).insert(0, SEAT.toString());
    } else {
      P4kReducedRecords.blueprintPresentation(root, HEAVY_BLUEPRINT)
          .put("producedItem", SEAT.toString());
    }
    long before = unreadable(runs.apply(P4kTestCatalogues.bytes(root), true).runId(), untold);
    assertThat(seeded.getP4kHiddenAt()).isNull();
    untold.change.accept(root);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), true).runId();

    assertThat(seeded.getP4kHiddenAt()).isNull();
    assertThat(unreadable(runId, untold) - before).isEqualTo(untold.isReported ? 1 : 0);
  }

  /** Counts the unreadable values a run reports of the shops or blueprints. */
  private long unreadable(@NotNull UUID runId, @NotNull Untold untold) {
    return P4kImportRuns.report(changes, runId).stream()
        .filter(change ->
            change.getChangeType() == P4kChangeType.UNKNOWN_VALUE
                && change.getKind() == (untold.isOfShop() ? P4kKind.SHOP : P4kKind.BLUEPRINT)
                && "unreadable".equals(change.getNewValue()))
        .count();
  }

  @Test
  void aSeededItemNoShopSellsAnyLongerIsHidden() {
    GameItem seeded = items.saveAndFlush(seededSeat());
    ObjectNode root = P4kTestCatalogues.tree();
    P4kShopFixtures.itemGuids(root, P4kShopFixtures.CUBBY_BLAST).insert(0, SEAT.toString());
    runs.apply(P4kTestCatalogues.bytes(root), false);
    assertThat(seeded.getP4kHiddenAt()).isNull();

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(seeded.getP4kHiddenAt()).isNotNull();
  }

  private @NotNull List<String> reported(
      @NotNull UUID runId, @NotNull UUID guid, @NotNull String field) {
    return P4kImportRuns.report(changes, runId).stream()
        .filter(change ->
            change.getChangeType() == P4kChangeType.UNKNOWN_VALUE
                && guid.equals(change.getGuid())
                && field.equals(change.getFieldName()))
        .map(P4kImportChange::getNewValue)
        .toList();
  }

  @Test
  void aSeededItemADefaultBlueprintProducesStaysACase() {
    GameItem seeded = items.saveAndFlush(seededSeat());
    entityManager
        .createNativeQuery(
            "INSERT INTO default_blueprint (id, product_key, product_name, output_item_id)"
                + " VALUES (:id, 'seat', 'Seat', :item)")
        .setParameter("id", UUID.randomUUID())
        .setParameter("item", seeded.getId())
        .executeUpdate();

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(seeded.getP4kHiddenAt()).isNull();
    assertThat(seededCase()).isTrue();
  }

  @Test
  void aSeededItemACatalogueBlueprintProducesStaysACase() {
    GameItem seeded = items.saveAndFlush(seededSeat());
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.blueprintPresentation(root, HEAVY_BLUEPRINT)
        .put("producedItem", SEAT.toString());

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(seeded.getP4kHiddenAt()).isNull();
    assertThat(seededCase()).isTrue();
  }

  private boolean seededCase() {
    return cases
        .findByKindAndGuidAndReason(P4kKind.ITEM, SEAT, P4kReviewReason.SEEDED_NOT_CREATABLE)
        .filter(review -> review.getStatus() == P4kReviewStatus.OPEN)
        .isPresent();
  }

  private static GameItem seededSeat() {
    GameItem item = new GameItem();
    item.setName("Seat");
    item.setClassName("ORIG_600i_Pilot_SeatAccess");
    item.setKind(GameItemKind.GENERIC);
    item.setP4kUuid(SEAT);
    item.setSourceSystems(GameItemSourceSystem.P4K);
    return item;
  }
}
