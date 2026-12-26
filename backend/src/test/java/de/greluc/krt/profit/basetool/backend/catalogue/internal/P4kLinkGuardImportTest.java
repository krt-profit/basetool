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
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The loadout trees and the link rows only the import writes share the mass guard of the value
 * tables, in a preview like in an APPLY (REQ-P4K-012), and what stays without the export's
 * confirmation loses its attestation (REQ-P4K-085).
 */
@SpringBootTest
@Transactional
class P4kLinkGuardImportTest {

  /** The Avenger paint of the fixture. */
  private static final UUID PAINT = UUID.fromString("05694347-4761-446b-8305-78e8af4b911a");

  /** The base the fixture's AI Hornet names as its {@code variantOf}. */
  private static final UUID HORNET_BASE = UUID.fromString("fb231ba1-dba1-4c9f-823a-746c772ae92f");

  private static final String LOADOUTS = "loadouts";
  private static final String SHOP_ITEMS = "shopItems";
  private static final String SHIP_VARIANTS = "shipVariants";
  private static final String ENTITY_GUID = "entityGuid";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ShipTypeLoadoutPortRepository shipPortRepository;
  @Autowired private GameItemLoadoutPortRepository itemPortRepository;
  @Autowired private ShipTypePaintRepository paintRepository;
  @Autowired private ShopRepository shopRepository;
  @Autowired private ShopItemRepository shopItemRepository;
  @Autowired private ShipTypeP4kVariantRepository variantRepository;
  @Autowired private AuditService auditService;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void shipTreesPastTheMassGuard_stay_areReported_andLoseTheirAttestation_untilListedAgain() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    ShipType javelin = ship("Javelin", "AEGS_Javelin");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    List<ShipTypeLoadoutPort> before = ports(javelin);
    assertThat(before).isNotEmpty().allSatisfy(P4kLinkGuardImportTest::assertAttested);

    assertHeld(withoutJavelinLoadout(), P4kKind.SHIP, LOADOUTS, "1");

    assertThat(ports(javelin))
        .hasSameSizeAs(before)
        .allSatisfy(P4kLinkGuardImportTest::assertUnattested);
    assertThat(ports(titan)).isNotEmpty().allSatisfy(P4kLinkGuardImportTest::assertAttested);

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(ports(javelin))
        .hasSameSizeAs(before)
        .allSatisfy(P4kLinkGuardImportTest::assertAttested);
  }

  @Test
  void theOverride_removesTheShipTree_andIsAuditedUnderItsKind() {
    ship("Avenger Titan", "AEGS_Avenger_Titan");
    ShipType javelin = ship("Javelin", "AEGS_Javelin");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(withoutJavelinLoadout()), false, true).runId();

    assertThat(ports(javelin)).isEmpty();
    assertThat(overrides(runId))
        .singleElement()
        .asString()
        .startsWith("kind=SHIP dataset=loadouts count=1 ");
  }

  @Test
  void aShipTreeAPartialExportDoesNotList_staysWithoutAttestation() {
    ship("Avenger Titan", "AEGS_Avenger_Titan");
    ShipType javelin = ship("Javelin", "AEGS_Javelin");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = withoutJavelinLoadout();
    P4kReducedRecords.partial(root, P4kReducedRecords.LOADOUTS);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(ports(javelin)).isNotEmpty().allSatisfy(P4kLinkGuardImportTest::assertUnattested);
  }

  @Test
  void aShipTreeWhoseLoadoutHasNoReadableOwner_staysWithoutAttestation() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    ShipType javelin = ship("Javelin", "AEGS_Javelin");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.loadout(root, P4kTestCatalogues.SPECIAL_SHIP)
        .set(ENTITY_GUID, P4kCells.withState("unreadable"));

    runs.apply(P4kTestCatalogues.bytes(root), false, true);

    assertThat(ports(javelin)).isNotEmpty().allSatisfy(P4kLinkGuardImportTest::assertUnattested);
    assertThat(ports(titan)).isNotEmpty().allSatisfy(P4kLinkGuardImportTest::assertAttested);
  }

  @Test
  void itemTreesPastTheMassGuard_stay_areReported_andLoseTheirAttestation() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "AllStop");
    item(P4kTestCatalogues.COOLER, "Cooler");
    runs.apply(
        P4kTestCatalogues.bytes(
            withItemLoadouts(P4kTestCatalogues.SHIELD, P4kTestCatalogues.COOLER)),
        false);
    List<GameItemLoadoutPort> before = itemPortRepository.findByOwnerItemId(shield.getId());
    assertThat(before).isNotEmpty();

    assertHeld(withItemLoadouts(P4kTestCatalogues.COOLER), P4kKind.ITEM, "itemLoadouts", "1");

    assertThat(itemPortRepository.findByOwnerItemId(shield.getId()))
        .hasSameSizeAs(before)
        .allSatisfy(P4kLinkGuardImportTest::assertUnattested);
  }

  @Test
  void aTreeTheRunAddsItself_isNotCountedByTheMassGuard() {
    item(P4kTestCatalogues.SHIELD, "AllStop");
    item(P4kTestCatalogues.COOLER, "Cooler");
    runs.apply(P4kTestCatalogues.bytes(withItemLoadouts(P4kTestCatalogues.SHIELD)), false);
    byte[] other = P4kTestCatalogues.bytes(withItemLoadouts(P4kTestCatalogues.COOLER));

    assertThat(itemTrees(runs.preview(other)).known()).isOne();
    assertThat(itemTrees(runs.apply(other, false)).known()).isOne();
  }

  @Test
  void paintLinksPastTheMassGuard_stay_areReported_andLoseTheirAttestation() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    ShipType hornet = ship("Hornet AI", P4kTestCatalogues.AI_SHIP_CLASS);
    GameItem paint = item(PAINT, "Avenger Copernicus Paint");
    runs.apply(
        P4kTestCatalogues.bytes(
            paintFitting(P4kTestCatalogues.PLAYER_SHIP, P4kTestCatalogues.AI_SHIP)),
        false);
    assertThat(paintOrigins(paint))
        .containsOnlyKeys(titan.getId(), hornet.getId())
        .doesNotContainValue(null);

    assertHeld(paintFitting(P4kTestCatalogues.PLAYER_SHIP), P4kKind.ITEM, "paints", "1");

    assertThat(paintOrigins(paint)).containsOnlyKeys(titan.getId(), hornet.getId());
    assertThat(paintOrigins(paint).get(hornet.getId())).isNull();
    assertThat(paintOrigins(paint).get(titan.getId())).isNotNull();
  }

  @Test
  void aLinkOfAPaintAPartialExportDoesNotList_staysWithoutAttestation() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    GameItem unlisted = item(UUID.randomUUID(), "Unlisted Paint");
    paintRepository.save(
        new ShipTypePaint(titan.getId(), unlisted.getId(), P4kValueOrigin.UNENCRYPTED));
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.partial(root, P4kReducedRecords.PAINTS);

    runs.apply(P4kTestCatalogues.bytes(root), false, true);

    assertThat(paintOrigins(unlisted)).containsOnlyKeys(titan.getId()).containsValue(null);
  }

  @Test
  void shopItemsPastTheMassGuard_stay_areReported_andLoseTheirAttestation() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "Krt AllStop");
    GameItem armour = item(P4kShopFixtures.HEAVY_ARMOUR, "Krt Heavy Arms");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kShopFixtures.itemGuids(root, P4kShopFixtures.DUMPERS_DEPOT).removeAll();
    final UUID dumpers = shopId(P4kShopFixtures.guid(root, P4kShopFixtures.DUMPERS_DEPOT));
    final UUID cubby = shopId(P4kShopFixtures.guid(root, P4kShopFixtures.CUBBY_BLAST));
    assertThat(shopItemOrigins(dumpers)).containsKey(shield.getId()).doesNotContainValue(null);

    assertHeld(root, P4kKind.SHOP, SHOP_ITEMS, "1");

    assertThat(shopItemOrigins(dumpers)).containsOnlyKeys(shield.getId()).containsValue(null);
    assertThat(shopItemOrigins(cubby).get(armour.getId())).isNotNull();
  }

  @Test
  void theItemsOfAShopTheExportDoesNotList_stayWithoutAttestation() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "Krt AllStop");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    final UUID dumpers = shopId(P4kShopFixtures.guid(root, P4kShopFixtures.DUMPERS_DEPOT));
    P4kShopFixtures.shops(root).remove(2);
    P4kReducedRecords.partial(root, P4kReducedRecords.SHOPS);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(shopItemOrigins(dumpers)).containsOnlyKeys(shield.getId()).containsValue(null);
  }

  @Test
  void variantsPastTheMassGuard_stay_areReported_andLoseTheirAttestation() {
    UUID stale = staleVariant();

    assertHeld(P4kTestCatalogues.tree(), P4kKind.SHIP, SHIP_VARIANTS, "1");

    assertThat(variant(stale)).isNotNull();
    assertThat(variant(stale).getP4kValueOrigin()).isNull();
    assertThat(variant(P4kTestCatalogues.AI_SHIP).getP4kValueOrigin()).isNotNull();
  }

  @Test
  void theOverride_removesTheVariant() {
    UUID stale = staleVariant();

    runs.apply(P4kTestCatalogues.fixtureBytes(), false, true);

    assertThat(variant(stale)).isNull();
  }

  @Test
  void aVariantWhoseBaseCannotBeRead_staysWithoutAttestation() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode other = P4kReducedRecords.ship(root, P4kTestCatalogues.PLAYER_SHIP);
    other.put("variantOf", HORNET_BASE.toString());
    P4kReducedRecords.ship(root, P4kTestCatalogues.AI_SHIP)
        .set("variantOf", P4kCells.withState("unreadable"));

    runs.apply(P4kTestCatalogues.bytes(root), false, true);

    assertThat(variant(P4kTestCatalogues.AI_SHIP)).isNotNull();
    assertThat(variant(P4kTestCatalogues.AI_SHIP).getBaseUuid()).isEqualTo(HORNET_BASE);
    assertThat(variant(P4kTestCatalogues.AI_SHIP).getP4kValueOrigin()).isNull();
  }

  /**
   * Previews and applies a catalogue and checks that both report the rows the guard keeps.
   *
   * @param root the catalogue tree
   * @param kind the kind the table belongs to
   * @param table the table's name in the report
   * @param toRemove the rows the guard keeps
   */
  private void assertHeld(
      @NotNull ObjectNode root,
      @NotNull P4kKind kind,
      @NotNull String table,
      @NotNull String toRemove) {
    byte[] catalogue = P4kTestCatalogues.bytes(root);

    List<P4kImportChange> preview = runs.previewWithReport(catalogue).changes();
    UUID runId = runs.apply(catalogue, false).runId();
    entityManager.flush();
    entityManager.clear();

    assertThat(P4kImportRuns.skippedSweeps(preview, kind, table))
        .containsExactly(tuple(P4kSweepOutcome.SKIPPED_MASS_GUARD.name(), toRemove));
    assertThat(
            P4kImportRuns.skippedSweeps(P4kImportRuns.report(changeRepository, runId), kind, table))
        .isEqualTo(P4kImportRuns.skippedSweeps(preview, kind, table));
  }

  @NotNull
  private static P4kImportResultDto.Sweep itemTrees(@NotNull P4kImportResultDto result) {
    return result.sweeps().stream()
        .filter(sweep -> sweep.kind() == P4kKind.ITEM && "itemLoadouts".equals(sweep.dataset()))
        .findFirst()
        .orElseThrow();
  }

  @NotNull
  private static ObjectNode withoutJavelinLoadout() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.remove(
        root, P4kReducedRecords.LOADOUTS, ENTITY_GUID, P4kTestCatalogues.SPECIAL_SHIP.toString());
    return root;
  }

  /**
   * Builds the fixture with every loadout listed and the Titan's copied onto some items.
   *
   * @param items the items' P4K GUIDs
   * @return the catalogue tree
   */
  @NotNull
  private static ObjectNode withItemLoadouts(@NotNull UUID... items) {
    ObjectNode root = P4kTestCatalogues.tree();
    for (UUID item : items) {
      P4kReducedRecords.copy(
              root,
              P4kReducedRecords.LOADOUTS,
              ENTITY_GUID,
              P4kTestCatalogues.PLAYER_SHIP.toString(),
              item.toString())
          .put("entityKind", "item");
    }
    return P4kTestCatalogues.withSelection(root, P4kReducedRecords.LOADOUTS, "all");
  }

  @NotNull
  private static ObjectNode paintFitting(@NotNull UUID... ships) {
    ObjectNode root = P4kTestCatalogues.tree();
    ArrayNode guids =
        P4kReducedRecords.row(root, P4kReducedRecords.PAINTS, "itemGuid", PAINT.toString())
            .putArray("shipGuids");
    for (UUID ship : ships) {
      guids.add(ship.toString());
    }
    return root;
  }

  /**
   * Stores an attested variant the fixture does not list.
   *
   * @return its GUID
   */
  @NotNull
  private UUID staleVariant() {
    UUID stale = UUID.randomUUID();
    variantRepository.save(
        new ShipTypeP4kVariant(
            stale, "TEST_Stale_Variant", HORNET_BASE, P4kValueOrigin.UNENCRYPTED));
    return stale;
  }

  @NotNull
  private List<String> overrides(@NotNull UUID runId) {
    return auditService
        .getEvents(
            AuditDomain.CATALOGUE,
            null,
            null,
            null,
            CatalogueAuditEventType.CATALOGUE_P4K_MASS_GUARD_OVERRIDDEN,
            null,
            PageRequest.of(0, 50))
        .getContent()
        .stream()
        .filter(event -> runId.equals(event.subjectId()))
        .map(AuditEventDto::details)
        .toList();
  }

  @NotNull
  private List<ShipTypeLoadoutPort> ports(@NotNull ShipType ship) {
    entityManager.flush();
    entityManager.clear();
    return shipPortRepository.findByShipTypeId(ship.getId());
  }

  private static void assertAttested(@NotNull LoadoutPortColumns port) {
    assertThat(port.getP4kValueOrigin()).isNotNull();
  }

  private static void assertUnattested(@NotNull LoadoutPortColumns port) {
    assertThat(port.getP4kValueOrigin()).isNull();
    assertThat(port.getVisibilityValueOrigin()).isNull();
  }

  @NotNull
  private Map<UUID, @Nullable P4kValueOrigin> paintOrigins(@NotNull GameItem paint) {
    entityManager.flush();
    entityManager.clear();
    Map<UUID, @Nullable P4kValueOrigin> origins = new HashMap<>();
    paintRepository.findAll().stream()
        .filter(link -> paint.getId().equals(link.getGameItemId()))
        .forEach(link -> origins.put(link.getShipTypeId(), link.getP4kValueOrigin()));
    return origins;
  }

  @NotNull
  private UUID shopId(@NotNull UUID guid) {
    return shopRepository.findAll().stream()
        .filter(shop -> guid.equals(shop.getP4kUuid()))
        .findFirst()
        .orElseThrow()
        .getId();
  }

  @NotNull
  private Map<UUID, @Nullable P4kValueOrigin> shopItemOrigins(@NotNull UUID shopId) {
    Map<UUID, @Nullable P4kValueOrigin> origins = new HashMap<>();
    shopItemRepository.findAllLinks().stream()
        .filter(link -> shopId.equals(link.getShopId()))
        .forEach(link -> origins.put(link.getGameItemId(), link.getP4kValueOrigin()));
    return origins;
  }

  @Nullable
  private ShipTypeP4kVariant variant(@NotNull UUID guid) {
    entityManager.flush();
    entityManager.clear();
    return variantRepository.findById(guid).orElse(null);
  }

  @NotNull
  private ShipType ship(@NotNull String name, @NotNull String className) {
    ShipType ship = new ShipType();
    ship.setName(name);
    ship.setClassName(className);
    return shipTypeRepository.save(ship);
  }

  @NotNull
  private GameItem item(@NotNull UUID guid, @NotNull String name) {
    GameItem item = new GameItem();
    item.setName(name);
    item.setP4kUuid(guid);
    item.setSourceSystems(GameItemSourceSystem.BOTH);
    return gameItemRepository.save(item);
  }
}
