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

import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin.ENCRYPTED;
import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin.UNENCRYPTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kDefaultMounts;
import jakarta.persistence.EntityManager;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * An APPLY stores the origin of each link row it writes — a shop's item, a paint's ship type, an
 * item's default mounts and a ship variant — and moves it with the catalogue; a preview changes
 * none (REQ-P4K-085).
 */
@SpringBootTest
@Transactional
class P4kLinkValueOriginImportTest {

  /** A {@code player} laser cannon of the reduced fixture with default mounts. */
  private static final UUID LASER = UUID.fromString("00ab31a0-7de2-44f7-a567-7ff88fdbad49");

  /** The reduced fixture's only shop. */
  private static final String RESUPPLY = "CryAstro_Resupply_All";

  /** The Avenger paint of the import fixture. */
  private static final UUID PAINT = UUID.fromString("05694347-4761-446b-8305-78e8af4b911a");

  /** The base the import fixture's AI Hornet names as its {@code variantOf}. */
  private static final UUID HORNET_BASE = UUID.fromString("fb231ba1-dba1-4c9f-823a-746c772ae92f");

  /** The marker p4kx writes on each sourced cell and in each {@code fieldOrigins} entry. */
  private static final String MARKER = "containsEncryptedSource";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ShopRepository shopRepository;
  @Autowired private ShopItemRepository shopItemRepository;
  @Autowired private ShipTypePaintRepository paintRepository;
  @Autowired private GameItemDefaultMountRepository mountRepository;
  @Autowired private ShipTypeP4kVariantRepository variantRepository;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void aShopItem_keepsTheOriginOfItsGuid_andAKeptRowTakesAChangedOne() {
    runs.apply(P4kTestCatalogues.bytes(sellingTheLaser(true)), true);

    assertThat(shopItemOrigins()).containsOnly(entry(itemId(LASER), ENCRYPTED));

    runs.apply(P4kTestCatalogues.bytes(sellingTheLaser(false)), true);

    assertThat(shopItemOrigins()).containsOnly(entry(itemId(LASER), UNENCRYPTED));
  }

  @Test
  void aPaintLink_takesTheStricterOriginOfThePaintAndTheShipGuid_andFollowsAChange() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    ShipType hornet = ship("Hornet AI", P4kTestCatalogues.AI_SHIP_CLASS);
    GameItem paint = paint();

    runs.apply(P4kTestCatalogues.bytes(paintFitting(true)), false);

    assertThat(paintOrigins(paint))
        .containsOnly(entry(titan.getId(), UNENCRYPTED), entry(hornet.getId(), ENCRYPTED));

    runs.apply(P4kTestCatalogues.bytes(paintFitting(false)), false);

    assertThat(paintOrigins(paint))
        .containsOnly(entry(titan.getId(), UNENCRYPTED), entry(hornet.getId(), UNENCRYPTED));
  }

  @Test
  void defaultMounts_takeTheOriginOfTheirCell_andAChangedOriginRewritesThem() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    runs.apply(P4kTestCatalogues.bytes(root), true);

    assertThat(mountOrigins(LASER)).isNotEmpty().containsOnly(ENCRYPTED);

    mountsCell(root).put(MARKER, false);
    runs.apply(P4kTestCatalogues.bytes(root), true);

    assertThat(mountOrigins(LASER)).isNotEmpty().containsOnly(UNENCRYPTED);
  }

  @Test
  void aVariant_takesTheStricterOriginOfItsIdentityAndItsVariantOf() {
    ObjectNode root = P4kTestCatalogues.tree();
    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(variant().getBaseUuid()).isEqualTo(HORNET_BASE);
    assertThat(variant().getP4kValueOrigin()).isEqualTo(UNENCRYPTED);

    variantOfGuid(root).put(MARKER, true);
    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(variant().getP4kValueOrigin()).isEqualTo(ENCRYPTED);
  }

  @Test
  void aPreview_changesNoOrigin() {
    runs.apply(P4kTestCatalogues.bytes(sellingTheLaser(true)), true);
    ObjectNode unencrypted = sellingTheLaser(false);
    mountsCell(unencrypted).put(MARKER, false);

    runs.preview(P4kTestCatalogues.bytes(unencrypted));

    assertThat(shopItemOrigins()).containsOnly(entry(itemId(LASER), ENCRYPTED));
    assertThat(mountOrigins(LASER)).isNotEmpty().containsOnly(ENCRYPTED);
  }

  /**
   * Builds the reduced fixture with its shop selling the laser cannon only.
   *
   * @param encrypted the marker of the laser's GUID cell
   * @return the catalogue tree
   */
  @NotNull
  private static ObjectNode sellingTheLaser(boolean encrypted) {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ObjectNode shop =
        P4kReducedRecords.row(root, P4kReducedRecords.SHOPS, "registryName", RESUPPLY);
    ArrayNode guids = ((ObjectNode) shop.get("itemGuids")).putArray("value");
    guids.addObject().put("state", "present").put("value", LASER.toString()).put(MARKER, encrypted);
    return root;
  }

  /**
   * Builds the import fixture with its paint fitting the Avenger Titan, by an unencrypted GUID, and
   * the AI Hornet.
   *
   * @param hornetEncrypted the marker of the Hornet's GUID
   * @return the catalogue tree
   */
  @NotNull
  private static ObjectNode paintFitting(boolean hornetEncrypted) {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode paint =
        P4kReducedRecords.row(root, P4kReducedRecords.PAINTS, "itemGuid", PAINT.toString());
    ArrayNode ships = paint.putArray("shipGuids");
    ships.add(P4kTestCatalogues.PLAYER_SHIP.toString());
    ships.add(P4kTestCatalogues.AI_SHIP.toString());
    ObjectNode origins = paint.putObject("fieldOrigins");
    origins.putObject("/itemGuid").put(MARKER, false);
    origins.putObject("/shipGuids/0").put(MARKER, false);
    origins.putObject("/shipGuids/1").put(MARKER, hornetEncrypted);
    return root;
  }

  /**
   * Returns the laser cannon's {@value P4kDefaultMounts#FIELD} cell in a reduced tree.
   *
   * @param root the envelope
   * @return the cell
   */
  @NotNull
  private static ObjectNode mountsCell(@NotNull ObjectNode root) {
    return (ObjectNode) P4kReducedRecords.item(root, LASER).get(P4kDefaultMounts.FIELD);
  }

  /**
   * Returns the GUID cell of the AI Hornet's {@code variantOf} link in the import fixture.
   *
   * @param root the envelope
   * @return the cell
   */
  @NotNull
  private static ObjectNode variantOfGuid(@NotNull ObjectNode root) {
    return (ObjectNode)
        P4kReducedRecords.ship(root, P4kTestCatalogues.AI_SHIP)
            .get("variantOf")
            .get("value")
            .get("guid");
  }

  /**
   * Stores a ship type the catalogue matches by class name.
   *
   * @param name the name
   * @param className the class name
   * @return the stored ship type
   */
  @NotNull
  private ShipType ship(@NotNull String name, @NotNull String className) {
    ShipType ship = new ShipType();
    ship.setName(name);
    ship.setClassName(className);
    return shipTypeRepository.save(ship);
  }

  /**
   * Stores the paint item the catalogue knows by GUID.
   *
   * @return the stored item
   */
  @NotNull
  private GameItem paint() {
    GameItem item = new GameItem();
    item.setName("Avenger Copernicus Paint");
    item.setP4kUuid(PAINT);
    item.setSourceSystems(GameItemSourceSystem.BOTH);
    return gameItemRepository.save(item);
  }

  @NotNull
  private UUID itemId(@NotNull UUID guid) {
    return gameItemRepository.findByP4kUuid(guid).orElseThrow().getId();
  }

  /**
   * Reads the origins of the fixture shop's item rows.
   *
   * @return the origin per item id
   */
  @NotNull
  private Map<UUID, P4kValueOrigin> shopItemOrigins() {
    UUID shopId =
        shopRepository.findAll().stream()
            .filter(shop -> RESUPPLY.equals(shop.getRegistryName()))
            .findFirst()
            .orElseThrow()
            .getId();
    Map<UUID, P4kValueOrigin> origins = new HashMap<>();
    shopItemRepository.findAllLinks().stream()
        .filter(link -> shopId.equals(link.getShopId()))
        .forEach(link -> origins.put(link.getGameItemId(), link.getP4kValueOrigin()));
    return origins;
  }

  /**
   * Reads the origins of a paint's ship links.
   *
   * @param paint the paint item
   * @return the origin per ship type id
   */
  @NotNull
  private Map<UUID, P4kValueOrigin> paintOrigins(@NotNull GameItem paint) {
    entityManager.flush();
    entityManager.clear();
    Map<UUID, P4kValueOrigin> origins = new HashMap<>();
    paintRepository.findAll().stream()
        .filter(link -> paint.getId().equals(link.getGameItemId()))
        .forEach(link -> origins.put(link.getShipTypeId(), link.getP4kValueOrigin()));
    return origins;
  }

  /**
   * Reads the origins of an item's default mount rows.
   *
   * @param guid the item's GUID
   * @return one origin per row
   */
  @NotNull
  private List<P4kValueOrigin> mountOrigins(@NotNull UUID guid) {
    UUID itemId = itemId(guid);
    return mountRepository.findAllMounts().stream()
        .filter(row -> itemId.equals(row.getGameItemId()))
        .map(GameItemDefaultMountRepository.StoredMount::getP4kValueOrigin)
        .toList();
  }

  @NotNull
  private ShipTypeP4kVariant variant() {
    entityManager.flush();
    entityManager.clear();
    return variantRepository.findById(P4kTestCatalogues.AI_SHIP).orElseThrow();
  }
}
