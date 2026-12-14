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

package de.greluc.krt.profit.basetool.backend.inventory.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.GameItemDefaultMount;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.GameItemDefaultMountRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.Shop;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShopItem;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShopItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShopRepository;
import de.greluc.krt.profit.basetool.backend.inventory.api.InventoryGameItemReferenceDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockItemCatalogue;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import de.greluc.krt.profit.basetool.backend.support.UexTestIds;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runs the Lager item picker read against PostgreSQL (REQ-INV-029, REQ-P4K-048): every listed
 * blueprint output, every listed item of a stocked type and every turret a listed shop sells or an
 * offered ship type mounts on an editable port (REQ-P4K-084) is bookable; consumables, clothing,
 * paints, other turrets, untyped rows, retired rows, rows an admin hid as not obtainable and rows
 * every source dropped (REQ-P4K-057) are not. The Materialbörse's read of the stocked items no
 * active recipe produces and its single-item check run here too (ADR-0372).
 */
@SpringBootTest
@Transactional
class InventoryBookableItemsTest {

  private static final String TAG = "Bookable" + UUID.randomUUID().toString().substring(0, 8);

  private static final Instant RETIRED = Instant.parse("2026-01-01T00:00:00Z");

  @Autowired private StockItemCatalogue catalogue;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private BlueprintRepository blueprintRepository;
  @Autowired private ShopRepository shopRepository;
  @Autowired private ShopItemRepository shopItemRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private GameItemDefaultMountRepository defaultMountRepository;
  @Autowired private EntityManager entityManager;

  @Test
  void stockedTypesAndBlueprintOutputsAreBookable_consumablesAndOtherTypesAreNot() {
    item("Railgun", "WeaponPersonal", "Large");
    item("Grenade", "WeaponPersonal", "Grenade");
    item("Magazine", "WeaponAttachment", "Magazine");
    crafted(item("Crafted Magazine", "WeaponAttachment", "Magazine"));
    item("Scope", "WeaponAttachment", "IronSight");
    item("Helmet", "Char_Armor_Helmet", "Heavy");
    item("Shield", "Shield", "UNDEFINED");
    item("Remote Turret", "Turret", "GunTurret");
    item("Artifact", "Misc", "UNDEFINED");
    item("Medal", "Misc", null);
    item("Comp-Board", "RemovableChip", "SystemAccess");
    item("Gem", "Misc", "Mineable");
    item("MedPen", "FPS_Consumable", "Medical");
    item("Shirt", "Char_Clothing_Torso_0", "UNDEFINED");
    item("Livery", "Paints", "UNDEFINED");
    item("Untyped", null, null);
    crafted(item("Untyped Crafted", null, null));
    gameItemRepository.flush();

    assertThat(bookable(TAG))
        .containsExactlyInAnyOrder(
            name("Railgun"),
            name("Crafted Magazine"),
            name("Scope"),
            name("Helmet"),
            name("Shield"),
            name("Artifact"),
            name("Medal"),
            name("Comp-Board"),
            name("Untyped Crafted"));
  }

  @Test
  void aRetiredOrHiddenItemAndAnOutputOfARetiredRecipeAreNotBookable() {
    item("Live Railgun", "WeaponPersonal", "Large");
    GameItem swept = item("Swept Railgun", "WeaponPersonal", "Large");
    swept.setP4kUuid(UUID.randomUUID());
    swept.setP4kDeletedAt(RETIRED);
    GameItem hidden = item("Hidden Helmet", "Char_Armor_Helmet", "Heavy");
    hidden.setP4kUuid(UUID.randomUUID());
    hidden.setP4kHiddenAt(RETIRED);
    crafted(item("Seat", "Seat", "UNDEFINED")).setP4kDeletedAt(RETIRED);
    gameItemRepository.flush();
    blueprintRepository.flush();

    assertThat(bookable(TAG)).containsExactly(name("Live Railgun"));
  }

  @Test
  void anItemAnAdminHidAsUnobtainableIsNotBookable_untilItIsOfferedAgain() {
    item("Offered Railgun", "WeaponPersonal", "Large");
    GameItem hidden = item("Unobtainable Railgun", "WeaponPersonal", "Large");
    hidden.setUnobtainableSince(RETIRED);
    crafted(item("Unobtainable Magazine", "WeaponAttachment", "Magazine"))
        .getOutputItem()
        .setUnobtainableSince(RETIRED);
    gameItemRepository.flush();

    assertThat(bookable(TAG)).containsExactly(name("Offered Railgun"));

    hidden.setUnobtainableSince(null);
    gameItemRepository.flush();

    assertThat(bookable(TAG))
        .containsExactlyInAnyOrder(name("Offered Railgun"), name("Unobtainable Railgun"));
  }

  @Test
  void anItemEverySourceDroppedIsNotBookable_aUexOnlyRowWhoseListingUexDeletedIncluded() {
    item("Unstamped Railgun", "WeaponPersonal", "Large");
    GameItem wikiDropped = item("Wiki Dropped Railgun", "WeaponPersonal", "Large");
    wikiDropped.setScwikiSyncedAt(RETIRED);
    wikiDropped.setScwikiDeletedAt(RETIRED);
    GameItem uexDropped = item("UEX Dropped Railgun", "WeaponPersonal", "Large");
    uexDropped.setUexItemId(UexTestIds.fresh());
    uexDropped.setUexDeletedAt(RETIRED);
    item("UEX Listed Railgun", "WeaponPersonal", "Large").setUexItemId(UexTestIds.fresh());
    GameItem wikiListed = item("Wiki Listed Railgun", "WeaponPersonal", "Large");
    wikiListed.setScwikiSyncedAt(RETIRED);
    wikiListed.setUexItemId(UexTestIds.fresh());
    wikiListed.setUexDeletedAt(RETIRED);
    gameItemRepository.flush();

    assertThat(bookable(TAG))
        .containsExactlyInAnyOrder(
            name("Unstamped Railgun"), name("UEX Listed Railgun"), name("Wiki Listed Railgun"));
  }

  @Test
  void theBoerseReadLeavesOutAnItemAnAdminHidAsUnobtainable() {
    item("Offered Railgun", "WeaponPersonal", "Large");
    item("Unobtainable Railgun", "WeaponPersonal", "Large").setUnobtainableSince(RETIRED);
    gameItemRepository.flush();

    assertThat(
            catalogue
                .findBookableItemsWithoutBlueprint(TAG, PageRequest.of(0, 100))
                .getContent()
                .stream()
                .map(InventoryGameItemReferenceDto::name)
                .toList())
        .containsExactly(name("Offered Railgun"));
  }

  @Test
  void theBoerseReadOffersOnlyStockedItemsNoActiveRecipeProduces() {
    item("Railgun", "WeaponPersonal", "Large");
    crafted(item("Crafted Scope", "WeaponAttachment", "IronSight"));
    crafted(item("Crafted Magazine", "WeaponAttachment", "Magazine"));
    crafted(item("Old Helmet", "Char_Armor_Helmet", "Heavy")).setP4kDeletedAt(RETIRED);
    item("Magazine", "WeaponAttachment", "Magazine");
    item("Shirt", "Char_Clothing_Torso_0", "UNDEFINED");
    GameItem swept = item("Swept Railgun", "WeaponPersonal", "Large");
    swept.setP4kUuid(UUID.randomUUID());
    swept.setP4kDeletedAt(RETIRED);
    gameItemRepository.flush();
    blueprintRepository.flush();

    assertThat(
            catalogue
                .findBookableItemsWithoutBlueprint(TAG, PageRequest.of(0, 100))
                .getContent()
                .stream()
                .map(InventoryGameItemReferenceDto::name)
                .toList())
        .containsExactlyInAnyOrder(name("Railgun"), name("Old Helmet"));
  }

  @Test
  void aTurretIsBookableWhileAListedShopSellsIt() {
    Shop shop = shop("Ship Weapons");
    Shop otherShop = shop("Second Ship Weapons");
    Shop swept = shop("Swept Shop");
    swept.setP4kDeletedAt(RETIRED);
    Shop hidden = shop("Hidden Shop");
    hidden.setP4kHiddenAt(RETIRED);
    GameItem soldGimbal = item("VariPuck S2 Gimbal Mount", "Turret", "GunTurret");
    sells(shop, soldGimbal);
    sells(otherShop, soldGimbal);
    sells(shop, item("Tractor Mount", "UtilityTurret", "UNDEFINED"));
    item("VariPuck S1 Gimbal Mount", "Turret", "GunTurret");
    item("PPB-116 Pepperbox", "Turret", "PDCTurret");
    item("Idris Remote Camera Turret", "Turret", "GunTurret");
    sells(swept, item("Swept Shop Turret", "Turret", "GunTurret"));
    sells(hidden, item("Hidden Shop Turret", "UtilityTurret", "UNDEFINED"));
    GameItem unobtainable = item("Unobtainable Turret", "Turret", "GunTurret");
    unobtainable.setUnobtainableSince(RETIRED);
    sells(shop, unobtainable);
    sells(shop, item("Sold Shirt", "Char_Clothing_Torso_0", "UNDEFINED"));
    sells(shop, item("Sold Grenade", "WeaponPersonal", "Grenade"));
    gameItemRepository.flush();

    assertThat(bookable(TAG))
        .containsExactlyInAnyOrder(name("VariPuck S2 Gimbal Mount"), name("Tractor Mount"));
  }

  @Test
  void theBoerseReadAndTheSingleItemCheckFollowThePickerRule() {
    Shop shop = shop("Ship Weapons");
    GameItem soldGimbal = item("VariPuck S3 Gimbal Mount", "Turret", "GunTurret");
    sells(shop, soldGimbal);
    GameItem unsoldGimbal = item("VariPuck S1 Gimbal Mount", "Turret", "GunTurret");
    GameItem helmet = item("Helmet", "Char_Armor_Helmet", "Heavy");
    GameItem grenade = item("Grenade", "WeaponPersonal", "Grenade");
    sells(shop, grenade);
    GameItem untyped = item("Untyped", null, null);
    sells(shop, untyped);
    gameItemRepository.flush();

    assertThat(
            catalogue
                .findBookableItemsWithoutBlueprint(TAG, PageRequest.of(0, 100))
                .getContent()
                .stream()
                .map(InventoryGameItemReferenceDto::name)
                .toList())
        .containsExactlyInAnyOrder(name("VariPuck S3 Gimbal Mount"), name("Helmet"));
    assertThat(catalogue.isStockedByGroup(soldGimbal)).isTrue();
    assertThat(catalogue.isStockedByGroup(helmet)).isTrue();
    assertThat(catalogue.isStockedByGroup(unsoldGimbal)).isFalse();
    assertThat(catalogue.isStockedByGroup(grenade)).isFalse();
    assertThat(catalogue.isStockedByGroup(untyped)).isFalse();
  }

  @Test
  void aTurretSeveralShopsSellIsOneRowOfEveryPageAndOfTheCount() throws Exception {
    List<Shop> shops = List.of(shop("First"), shop("Second"), shop("Third"));
    for (String size : List.of("S2", "S3", "S4")) {
      GameItem gimbal = item("VariPuck " + size + " Gimbal Mount", "Turret", "GunTurret");
      shops.forEach(shop -> sells(shop, gimbal));
    }
    item("Railgun A", "WeaponPersonal", "Large");
    item("Railgun B", "WeaponPersonal", "Large");
    gameItemRepository.flush();
    entityManager.clear();

    StatementCounter.Measured<Page<InventoryGameItemReferenceDto>> first =
        StatementCounter.measured(() -> catalogue.findBookableItems(TAG, byName(0)));
    List<String> names = new ArrayList<>(names(first.result()));
    names.addAll(names(catalogue.findBookableItems(TAG, byName(1))));
    names.addAll(names(catalogue.findBookableItems(TAG, byName(2))));

    assertThat(first.statements()).isEqualTo(2L);
    assertThat(first.result().getTotalElements()).isEqualTo(5L);
    assertThat(first.result().getTotalPages()).isEqualTo(3);
    assertThat(names)
        .containsExactly(
            name("Railgun A"),
            name("Railgun B"),
            name("VariPuck S2 Gimbal Mount"),
            name("VariPuck S3 Gimbal Mount"),
            name("VariPuck S4 Gimbal Mount"));
  }

  @Test
  void aTurretIsBookableWhileAnOfferedShipTypeMountsItOnAnEditablePort() {
    ShipType hornet = ship("Hornet");
    ShipType concept = ship("Concept Ship");
    ShipType hiddenShip = ship("Hidden Ship");
    hiddenShip.setHidden(true);
    ShipType sweptShip = ship("Swept Ship");
    sweptShip.setP4kDeletedAt(RETIRED);
    ShipType retiredShip = ship("Retired Ship");
    retiredShip.setP4kHiddenAt(RETIRED);
    mounts(item("VariPuck S1 Gimbal Mount", "Turret", "GunTurret"), hornet, 2, 0);
    mounts(item("Mining Gimbal", "UtilityTurret", "UNDEFINED"), hornet, 1, 3);
    mounts(item("Idris Remote Camera Turret", "Turret", "GunTurret"), hornet, 0, 26);
    GameItem spinal = item("Buccaneer Spinal Mount", "Turret", "GunTurret");
    defaultMountRepository.save(
        new GameItemDefaultMount(spinal.getId(), UUID.randomUUID(), 1, 0, null));
    mounts(item("Concept Ship Turret", "Turret", "GunTurret"), concept, 1, 0);
    mounts(item("Hidden Ship Turret", "Turret", "GunTurret"), hiddenShip, 1, 0);
    mounts(item("Swept Ship Turret", "Turret", "GunTurret"), sweptShip, 1, 0);
    mounts(item("Retired Ship Turret", "Turret", "GunTurret"), retiredShip, 1, 0);
    item("PPB-116 Pepperbox", "Turret", "PDCTurret");
    mounts(item("Mounted Shirt", "Char_Clothing_Torso_0", "UNDEFINED"), hornet, 1, 0);
    GameItem unobtainable = item("Unobtainable Turret", "Turret", "GunTurret");
    unobtainable.setUnobtainableSince(RETIRED);
    mounts(unobtainable, hornet, 1, 0);
    GameItem swept = item("Swept Turret", "Turret", "GunTurret");
    swept.setP4kUuid(UUID.randomUUID());
    swept.setP4kDeletedAt(RETIRED);
    mounts(swept, hornet, 1, 0);
    gameItemRepository.flush();
    markConceptShip(concept);

    assertThat(bookable(TAG))
        .containsExactlyInAnyOrder(name("VariPuck S1 Gimbal Mount"), name("Mining Gimbal"));
  }

  @Test
  void theBoerseReadAndTheSingleItemCheckCountAnEditableMount() {
    ShipType hornet = ship("Hornet");
    GameItem mounted = item("VariPuck S1 Gimbal Mount", "Turret", "GunTurret");
    mounts(mounted, hornet, 2, 0);
    GameItem fixed = item("Idris Remote Camera Turret", "Turret", "GunTurret");
    mounts(fixed, hornet, 0, 26);
    gameItemRepository.flush();

    assertThat(
            catalogue
                .findBookableItemsWithoutBlueprint(TAG, PageRequest.of(0, 100))
                .getContent()
                .stream()
                .map(InventoryGameItemReferenceDto::name)
                .toList())
        .containsExactly(name("VariPuck S1 Gimbal Mount"));
    assertThat(catalogue.isStockedByGroup(mounted)).isTrue();
    assertThat(catalogue.isStockedByGroup(fixed)).isFalse();
  }

  @Test
  void aTurretSoldAndMountedOnSeveralShipsIsOneRowOfEveryPageAndOfTheCount() throws Exception {
    List<Shop> shops = List.of(shop("First"), shop("Second"));
    List<ShipType> ships = List.of(ship("Hornet"), ship("Hornet Mk II"), ship("Reliant"));
    for (String size : List.of("S1", "S2", "S3")) {
      GameItem gimbal = item("VariPuck " + size + " Gimbal Mount", "Turret", "GunTurret");
      shops.forEach(shop -> sells(shop, gimbal));
      ships.forEach(ship -> mounts(gimbal, ship, 2, 1));
    }
    GameItem mountedOnly = item("TMSB-5 Ball Turret", "Turret", "BallTurret");
    ships.forEach(ship -> mounts(mountedOnly, ship, 1, 0));
    item("Railgun", "WeaponPersonal", "Large");
    gameItemRepository.flush();
    entityManager.clear();

    StatementCounter.Measured<Page<InventoryGameItemReferenceDto>> first =
        StatementCounter.measured(() -> catalogue.findBookableItems(TAG, byName(0)));
    List<String> names = new ArrayList<>(names(first.result()));
    names.addAll(names(catalogue.findBookableItems(TAG, byName(1))));
    names.addAll(names(catalogue.findBookableItems(TAG, byName(2))));

    assertThat(first.statements()).isEqualTo(2L);
    assertThat(first.result().getTotalElements()).isEqualTo(5L);
    assertThat(first.result().getTotalPages()).isEqualTo(3);
    assertThat(names)
        .containsExactly(
            name("Railgun"),
            name("TMSB-5 Ball Turret"),
            name("VariPuck S1 Gimbal Mount"),
            name("VariPuck S2 Gimbal Mount"),
            name("VariPuck S3 Gimbal Mount"));
  }

  @Test
  void theSearchMatchesPercentAndUnderscoreLiterally() {
    item("100% Railgun", "WeaponPersonal", "Large");
    item("_Railgun", "WeaponPersonal", "Large");
    item("X100x Railgunq", "WeaponPersonal", "Large");
    gameItemRepository.flush();

    assertThat(bookable("100% R")).containsExactly(name("100% Railgun"));
    assertThat(bookable(TAG + " _")).containsExactly(name("_Railgun"));
  }

  /**
   * Reads the names the Lager item picker offers for a search term.
   *
   * @param search the raw search term
   * @return the offered names
   */
  private List<String> bookable(String search) {
    return names(catalogue.findBookableItems(search, PageRequest.of(0, 100)));
  }

  /**
   * Reads the names of a page of picker references.
   *
   * @param page the page
   * @return the names in page order
   */
  private static List<String> names(Page<InventoryGameItemReferenceDto> page) {
    return page.getContent().stream().map(InventoryGameItemReferenceDto::name).toList();
  }

  /**
   * Requests a page of two items in name order.
   *
   * @param page the zero-based page index
   * @return the page request
   */
  private static PageRequest byName(int page) {
    return PageRequest.of(page, 2, Sort.by("name"));
  }

  /**
   * Saves a P4K shop under the test's tag.
   *
   * @param suffix the key after the tag
   * @return the saved shop, neither swept nor hidden
   */
  private Shop shop(String suffix) {
    Shop shop = new Shop();
    shop.setShopKey(name(suffix));
    shop.setP4kUuid(UUID.randomUUID());
    return shopRepository.save(shop);
  }

  /**
   * Saves a P4K ship type under the test's tag.
   *
   * @param suffix the name after the tag
   * @return the saved ship type, offered until a test changes it
   */
  private ShipType ship(String suffix) {
    ShipType ship = new ShipType();
    ship.setName(name(suffix));
    ship.setP4kUuid(UUID.randomUUID());
    return shipTypeRepository.save(ship);
  }

  /**
   * Stores the default mounts of an item on a ship type's vehicle.
   *
   * @param item the mounted item
   * @param ship the ship type whose P4K GUID names the vehicle
   * @param editable the mounts on a port flagged editable
   * @param fixed the mounts on a port flagged uneditable
   */
  private void mounts(GameItem item, ShipType ship, int editable, int fixed) {
    defaultMountRepository.save(
        new GameItemDefaultMount(item.getId(), ship.getP4kUuid(), editable, fixed, null));
  }

  /**
   * Gives a saved ship type the concept-ship override; clears the persistence context.
   *
   * @param ship the ship type
   */
  private void markConceptShip(ShipType ship) {
    assertThat(
            shipTypeRepository.changeConceptOverrideIfVersionMatches(
                ship.getId(), ConceptOverride.CONCEPT_SHIP, ship.getConceptOverrideVersion()))
        .isEqualTo(1);
  }

  /**
   * Puts an item on a shop's known item list.
   *
   * @param shop the shop
   * @param item the item the list names
   */
  private void sells(Shop shop, GameItem item) {
    shopItemRepository.save(new ShopItem(shop.getId(), item.getId(), null));
  }

  /**
   * Saves a game item under the test's tag.
   *
   * @param suffix the name after the tag
   * @param type the P4K item type, or {@code null}
   * @param subType the P4K sub-type, or {@code null}
   * @return the saved item
   */
  private GameItem item(String suffix, @Nullable String type, @Nullable String subType) {
    GameItem item = new GameItem();
    item.setName(name(suffix));
    item.setWikiType(type);
    item.setWikiSubType(subType);
    return gameItemRepository.save(item);
  }

  /**
   * Saves an active recipe that produces the item.
   *
   * @param item the produced item
   * @return the recipe
   */
  private Blueprint crafted(GameItem item) {
    Blueprint blueprint = new Blueprint();
    blueprint.setScwikiUuid(UUID.randomUUID());
    blueprint.setOutputName(item.getName());
    blueprint.setOutputItem(item);
    return blueprintRepository.save(blueprint);
  }

  /**
   * Prefixes a name with the test's tag.
   *
   * @param suffix the name after the tag
   * @return the tagged name
   */
  private static String name(String suffix) {
    return TAG + " " + suffix;
  }
}
