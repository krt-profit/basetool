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

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprint;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprintRepository;
import de.greluc.krt.profit.basetool.backend.blueprint.api.ProductKeys;
import de.greluc.krt.profit.basetool.backend.blueprint.api.ResolvedProduct;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintCatalogueMetadata;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintIdNameRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintMiningLaserDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintNameNormalizer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintProductRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementGroupDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementIngredientDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatBaseDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatUnit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintWeaponModeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemMiningLaser;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemMiningLaserRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStat;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatSource;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ValueAssumption;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponAmmunitionRole;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Unit tests for {@link BlueprintProductService}. */
@ExtendWith(MockitoExtension.class)
class BlueprintProductServiceTest {

  private static final UUID SUB = UUID.fromString("0e000001-0000-4000-8000-000000000001");

  @Mock private BlueprintRepository blueprintRepository;
  @Mock private PersonalBlueprintRepository personalBlueprintRepository;
  @Mock private BlueprintMapper blueprintMapper;
  @Mock private GameItemStatRepository gameItemStatRepository;
  @Mock private GameItemWeaponModeRepository gameItemWeaponModeRepository;
  @Mock private GameItemMiningLaserRepository gameItemMiningLaserRepository;
  @Mock private GameItemRepository gameItemRepository;

  private BlueprintProductService service;

  @BeforeEach
  void setUp() {
    service =
        new BlueprintProductService(
            blueprintRepository,
            personalBlueprintRepository,
            new ProductKeys(new BlueprintNameNormalizer()),
            blueprintMapper,
            new CraftedItemValueService(
                blueprintRepository, gameItemStatRepository, gameItemWeaponModeRepository),
            gameItemMiningLaserRepository,
            gameItemRepository);
  }

  private static BlueprintProductRow row(
      String outputName, String key, String manufacturer, UUID outputItemId) {
    return new BlueprintProductRow(outputName, key, manufacturer, outputItemId, null, null);
  }

  private static Blueprint blueprint(String outputName) {
    Blueprint blueprint = new Blueprint();
    blueprint.setOutputName(outputName);
    return blueprint;
  }

  private void noneOwned() {
    when(personalBlueprintRepository.findAllByOwnerUserIdAndProductKeyIn(
            eq(SUB), org.mockito.ArgumentMatchers.any()))
        .thenReturn(List.of());
  }

  @Test
  void searchProducts_dedupesMultiVariantNamesAndCountsThem() {
    UUID itemId = UUID.randomUUID();
    when(blueprintRepository.findOfferableProductRows(""))
        .thenReturn(
            List.of(
                row("Arclight Pistol", "BP_A", "Behring", itemId),
                row("Arclight Pistol", "BP_B", null, null)));
    noneOwned();

    List<BlueprintProductDto> result = service.searchProducts(null, 25, SUB);

    assertEquals(1, result.size());
    BlueprintProductDto dto = result.get(0);
    assertEquals("arclight pistol", dto.productKey());
    assertEquals("Arclight Pistol", dto.name());
    assertEquals(2, dto.variantCount());
    assertEquals("BP_A", dto.exampleKey());
    assertEquals("Behring", dto.manufacturerName());
    assertFalse(dto.ownedByCurrentUser());
  }

  @Test
  void searchProducts_leavesOutAProductWhoseItemAnAdminHidAsUnobtainable() {
    UUID hidden = UUID.randomUUID();
    UUID offered = UUID.randomUUID();
    when(blueprintRepository.findOfferableProductRows(""))
        .thenReturn(
            List.of(
                row("Hidden Rifle", "BP_H", null, hidden),
                row("Offered Rifle", "BP_O", null, offered),
                row("Unresolved Rifle", "BP_U", null, null)));
    when(gameItemRepository.findUnobtainableIds()).thenReturn(List.of(hidden));
    noneOwned();

    List<BlueprintProductDto> result = service.searchProducts(null, 25, SUB);

    assertEquals(
        List.of("Offered Rifle", "Unresolved Rifle"),
        result.stream().map(BlueprintProductDto::name).toList());
  }

  @Test
  void resolveByProductKey_stillResolvesAProductWhoseItemAnAdminHid() {
    UUID hidden = UUID.randomUUID();
    when(blueprintRepository.findOfferableProductRows(""))
        .thenReturn(List.of(row("Hidden Rifle", "BP_H", null, hidden)));

    Optional<ResolvedProduct> resolved = service.resolveByProductKey("hidden rifle");

    assertTrue(resolved.isPresent(), "imports and existing references keep the product");
    assertEquals(hidden, resolved.get().outputItemId());
  }

  @Test
  void searchProducts_passesTrimmedQueryToRepository() {
    when(blueprintRepository.findOfferableProductRows("pistol")).thenReturn(List.of());

    service.searchProducts("  pistol  ", 25, SUB);

    verify(blueprintRepository).findOfferableProductRows("pistol");
  }

  @Test
  void searchProducts_escapesLikeMetacharactersInTheQuery() {
    when(blueprintRepository.findOfferableProductRows("100\\%\\_a\\\\b")).thenReturn(List.of());

    service.searchProducts("100%_a\\b", 25, SUB);

    verify(blueprintRepository).findOfferableProductRows("100\\%\\_a\\\\b");
  }

  @Test
  void searchProducts_sortsAlphabeticallyAndCapsToLimit() {
    when(blueprintRepository.findOfferableProductRows(""))
        .thenReturn(
            List.of(
                row("Bravo", "B", null, null),
                row("Alpha", "A", null, null),
                row("Charlie", "C", null, null)));
    noneOwned();

    List<BlueprintProductDto> result = service.searchProducts("", 2, SUB);

    assertEquals(2, result.size());
    assertEquals("Alpha", result.get(0).name());
    assertEquals("Bravo", result.get(1).name());
  }

  @Test
  void searchProducts_clampsNonPositiveLimitToOne() {
    when(blueprintRepository.findOfferableProductRows(""))
        .thenReturn(List.of(row("Alpha", "A", null, null), row("Bravo", "B", null, null)));
    noneOwned();

    List<BlueprintProductDto> result = service.searchProducts("", 0, SUB);

    assertEquals(1, result.size());
  }

  @Test
  void searchProducts_marksProductsOwnedByCaller() {
    when(blueprintRepository.findOfferableProductRows(""))
        .thenReturn(List.of(row("Alpha", "A", null, null), row("Bravo", "B", null, null)));
    when(personalBlueprintRepository.findAllByOwnerUserIdAndProductKeyIn(
            eq(SUB), org.mockito.ArgumentMatchers.any()))
        .thenReturn(List.of(PersonalBlueprint.builder().productKey("alpha").build()));

    List<BlueprintProductDto> result = service.searchProducts("", 25, SUB);

    BlueprintProductDto alpha =
        result.stream().filter(d -> d.name().equals("Alpha")).findFirst().orElseThrow();
    BlueprintProductDto bravo =
        result.stream().filter(d -> d.name().equals("Bravo")).findFirst().orElseThrow();
    assertTrue(alpha.ownedByCurrentUser());
    assertFalse(bravo.ownedByCurrentUser());
  }

  @Test
  void resolveByProductKey_returnsCanonicalProductWithOutputItemId() {
    UUID itemId = UUID.randomUUID();
    when(blueprintRepository.findOfferableProductRows(""))
        .thenReturn(List.of(row("Arclight Pistol", "BP_A", "Behring", itemId)));

    Optional<ResolvedProduct> resolved = service.resolveByProductKey("arclight pistol");

    assertTrue(resolved.isPresent());
    assertEquals("arclight pistol", resolved.get().productKey());
    assertEquals("Arclight Pistol", resolved.get().productName());
    assertEquals(itemId, resolved.get().outputItemId());
  }

  @Test
  void resolveByProductKey_returnsEmptyForBlankKey() {
    assertTrue(service.resolveByProductKey("  ").isEmpty());
    verify(blueprintRepository, org.mockito.Mockito.never()).findOfferableProductRows(anyString());
  }

  @Test
  void resolveByProductKey_returnsEmptyForUnknownKey() {
    when(blueprintRepository.findOfferableProductRows("")).thenReturn(List.of());

    assertTrue(service.resolveByProductKey("does-not-exist").isEmpty());
  }

  @Test
  void resolveByGameItem_nullId_returnsEmpty() {
    assertTrue(service.resolveByGameItem(null).isEmpty());
    verify(blueprintRepository, org.mockito.Mockito.never()).findByOutputItemId(any());
  }

  @Test
  void resolveByGameItem_derivesProductFromTheRowsGameItem() {
    UUID gameItemId = UUID.randomUUID();
    UUID outputItemId = UUID.randomUUID();
    when(blueprintRepository.findByOutputItemId(gameItemId))
        .thenReturn(List.of(blueprint("Arclight Pistol")));
    when(blueprintRepository.findOfferableProductRows(""))
        .thenReturn(List.of(row("Arclight Pistol", "BP_A", "Behring", outputItemId)));

    Optional<ResolvedProduct> resolved = service.resolveByGameItem(gameItemId);

    assertTrue(resolved.isPresent());
    assertEquals("arclight pistol", resolved.get().productKey());
    assertEquals("Arclight Pistol", resolved.get().productName());
    assertEquals(outputItemId, resolved.get().outputItemId());
  }

  @Test
  void resolveByGameItem_multipleBlueprints_picksLowestKeyRegardlessOfRowOrder() {
    UUID itemForwardOrder = UUID.randomUUID();
    UUID itemReverseOrder = UUID.randomUUID();
    when(blueprintRepository.findByOutputItemId(itemForwardOrder))
        .thenReturn(List.of(blueprint("Zeta Widget"), blueprint("Alpha Widget")));
    when(blueprintRepository.findByOutputItemId(itemReverseOrder))
        .thenReturn(List.of(blueprint("Alpha Widget"), blueprint("Zeta Widget")));
    when(blueprintRepository.findOfferableProductRows(""))
        .thenReturn(
            List.of(
                row("Alpha Widget", "BP_ALPHA", null, null),
                row("Zeta Widget", "BP_ZETA", null, null)));

    Optional<ResolvedProduct> forward = service.resolveByGameItem(itemForwardOrder);
    Optional<ResolvedProduct> reverse = service.resolveByGameItem(itemReverseOrder);

    assertTrue(forward.isPresent());
    assertTrue(reverse.isPresent());
    assertEquals("alpha widget", forward.get().productKey());
    assertEquals(
        forward.get().productKey(),
        reverse.get().productKey(),
        "the derived product key is stable regardless of the DB row order");
  }

  @Test
  void resolveByGameItem_noProducingBlueprint_returnsEmpty() {
    UUID gameItemId = UUID.randomUUID();
    when(blueprintRepository.findByOutputItemId(gameItemId)).thenReturn(List.of());

    assertTrue(service.resolveByGameItem(gameItemId).isEmpty());
  }

  @Test
  void scwikiKeyToProductKeyIndex_mapsLowercasedKeyToProductKey() {
    when(blueprintRepository.findOfferableProductRows(""))
        .thenReturn(
            List.of(
                row("Arclight Pistol", "BP_CRAFT_AMRS_LaserCannon_S1", null, null),
                row("P8-AR Rifle", "BP_CRAFT_behr_rifle_ballistic_02_civilian", null, null)));

    Map<String, String> index = service.scwikiKeyToProductKeyIndex();

    assertEquals("arclight pistol", index.get("bp_craft_amrs_lasercannon_s1"));
    assertEquals("p8-ar rifle", index.get("bp_craft_behr_rifle_ballistic_02_civilian"));
    assertEquals(2, index.size());
  }

  @Test
  void scwikiKeyToProductKeyIndex_excludesAmbiguousKeys() {
    when(blueprintRepository.findOfferableProductRows(""))
        .thenReturn(
            List.of(
                row("Arclight Pistol", "BP_DUP", null, null),
                row("Different Product", "BP_DUP", null, null),
                row("P8-AR Rifle", "BP_UNIQUE", null, null)));

    Map<String, String> index = service.scwikiKeyToProductKeyIndex();

    assertFalse(index.containsKey("bp_dup"));
    assertEquals("p8-ar rifle", index.get("bp_unique"));
    assertEquals(1, index.size());
  }

  @Test
  void resolveRecipe_mapsRepresentativeRecipeAndCountsVariants() {
    UUID id1 = UUID.randomUUID();
    UUID id2 = UUID.randomUUID();
    when(blueprintRepository.findActiveIdNameRows())
        .thenReturn(
            List.of(
                new BlueprintIdNameRow(id1, "Arclight Pistol", null, false),
                new BlueprintIdNameRow(id2, "Arclight Pistol", null, false)));
    Blueprint recipe = new Blueprint();
    var metadata =
        new BlueprintCatalogueMetadata(
            BlueprintCatalogueMetadata.Source.SC_WIKI,
            "4.10.2-LIVE.12881860",
            java.util.Set.of(),
            List.of(),
            List.of(),
            null,
            List.of());
    recipe.setWikiMetadata(metadata);
    when(blueprintRepository.findById(id1)).thenReturn(Optional.of(recipe));
    List<BlueprintRequirementGroupDto> groups =
        List.of(
            new BlueprintRequirementGroupDto("Emitter", "EMITTER", 1, List.of(), List.of(), null));
    List<BlueprintRequirementIngredientDto> ingredients =
        List.of(
            new BlueprintRequirementIngredientDto(
                "RESOURCE", "Tin", 0.36, null, null, "SCU", null, null, null));
    when(blueprintMapper.toGroupDtos(any())).thenReturn(groups);
    when(blueprintMapper.toIngredientDtos(any())).thenReturn(ingredients);

    Optional<PersonalBlueprintRecipeResponse> result = service.resolveRecipe("arclight pistol");

    assertTrue(result.isPresent());
    assertEquals("Arclight Pistol", result.get().productName());
    assertEquals(2, result.get().variantCount());
    assertSame(groups, result.get().requirementGroups());
    assertSame(ingredients, result.get().ingredients());
    assertSame(metadata, result.get().wikiMetadata());
    assertTrue(result.get().baseStats().isEmpty());
  }

  @Test
  void resolveRecipe_countsOnlyTheLiveVariantsBesideALiveRepresentative() {
    UUID live = UUID.randomUUID();
    when(blueprintRepository.findActiveIdNameRows())
        .thenReturn(
            List.of(
                new BlueprintIdNameRow(live, "Arclight Pistol", null, false),
                new BlueprintIdNameRow(UUID.randomUUID(), "Arclight Pistol", null, true)));
    when(blueprintRepository.findById(live)).thenReturn(Optional.of(new Blueprint()));

    PersonalBlueprintRecipeResponse result = service.resolveRecipe("arclight pistol").orElseThrow();

    assertEquals(1, result.variantCount());
  }

  @Test
  void resolveRecipe_carriesTheOutputItemsStatBaseValuesWithTheirUnits() {
    UUID id = UUID.randomUUID();
    UUID itemId = UUID.randomUUID();
    when(blueprintRepository.findActiveIdNameRows())
        .thenReturn(List.of(new BlueprintIdNameRow(id, "Omnisky III Cannon", null, false)));
    GameItem item = new GameItem();
    item.setId(itemId);
    Blueprint recipe = new Blueprint();
    recipe.setOutputItem(item);
    when(blueprintRepository.findById(id)).thenReturn(Optional.of(recipe));
    when(gameItemStatRepository.findByGameItemId(itemId))
        .thenReturn(
            List.of(
                stat(BlueprintStatProperty.WEAPON_DAMAGE, 97.2, GameItemStatSource.SCWIKI),
                stat(BlueprintStatProperty.HEALTH_MAX_HEALTH, 550.0, GameItemStatSource.P4K)));

    PersonalBlueprintRecipeResponse result =
        service.resolveRecipe("omnisky iii cannon").orElseThrow();

    assertEquals(
        List.of(
            new BlueprintStatBaseDto(
                "health_maxhealth", 550.0, BlueprintStatUnit.NONE, GameItemStatSource.P4K),
            new BlueprintStatBaseDto(
                "weapon_damage", 97.2, BlueprintStatUnit.NONE, GameItemStatSource.SCWIKI)),
        result.baseStats());
  }

  @Test
  void resolveRecipe_carriesTheOutputItemsFireModesInListOrder() {
    UUID id = UUID.randomUUID();
    UUID itemId = UUID.randomUUID();
    when(blueprintRepository.findActiveIdNameRows())
        .thenReturn(List.of(new BlueprintIdNameRow(id, "Prism Shotgun", null, false)));
    GameItem item = new GameItem();
    item.setId(itemId);
    Blueprint recipe = new Blueprint();
    recipe.setOutputItem(item);
    when(blueprintRepository.findById(id)).thenReturn(Optional.of(recipe));
    when(gameItemWeaponModeRepository.findByGameItemIdOrderByPosition(itemId))
        .thenReturn(
            List.of(
                mode(0, WeaponFireModeKind.CONDITIONAL, WeaponAmmunitionRole.PRIMARY, 8, 5.75),
                mode(1, WeaponFireModeKind.CHARGED, null, null, null),
                beamMode(2)));

    PersonalBlueprintRecipeResponse result = service.resolveRecipe("prism shotgun").orElseThrow();

    assertEquals(List.of(), result.fireRateAssumptions());
    assertEquals(
        List.of(
            new BlueprintWeaponModeDto(
                0,
                WeaponFireModeKind.CONDITIONAL,
                WeaponAmmunitionRole.PRIMARY,
                8,
                5.75,
                385.0,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                46.0,
                46.0 * 385.0 / 60,
                List.of()),
            new BlueprintWeaponModeDto(
                1,
                WeaponFireModeKind.CHARGED,
                null,
                null,
                null,
                385.0,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                List.of()),
            new BlueprintWeaponModeDto(
                2,
                WeaponFireModeKind.BEAM,
                null,
                null,
                null,
                null,
                1750.0,
                60.0,
                180.0,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                List.of())),
        result.weaponModes());
  }

  @Test
  void resolveRecipe_carriesTheOutputItemsMiningLaser_withTheFilterAsTheInertMaterialChange() {
    UUID id = UUID.randomUUID();
    UUID itemId = UUID.randomUUID();
    when(blueprintRepository.findActiveIdNameRows())
        .thenReturn(List.of(new BlueprintIdNameRow(id, "Hofstede-S2 Mining Laser", null, false)));
    GameItem item = new GameItem();
    item.setId(itemId);
    Blueprint recipe = new Blueprint();
    recipe.setOutputItem(item);
    when(blueprintRepository.findById(id)).thenReturn(Optional.of(recipe));
    GameItemMiningLaser laser = new GameItemMiningLaser();
    laser.setGameItemId(itemId);
    laser.setThrottleMinimum(0.1);
    laser.setInstability(10.0);
    laser.setOptimalWindowSize(60.0);
    laser.setResistance(-30.0);
    laser.setCatastrophicWindowRate(0.0);
    laser.setInertFilter(40.0);
    when(gameItemMiningLaserRepository.findById(itemId)).thenReturn(Optional.of(laser));

    PersonalBlueprintRecipeResponse result =
        service.resolveRecipe("hofstede-s2 mining laser").orElseThrow();

    assertEquals(
        new BlueprintMiningLaserDto(0.1, 10.0, 60.0, null, -30.0, null, null, 0.0, -40.0),
        result.miningLaser());
  }

  @Test
  void resolveRecipe_carriesNoMiningLaser_forAnItemWithoutOne() {
    UUID id = UUID.randomUUID();
    UUID itemId = UUID.randomUUID();
    when(blueprintRepository.findActiveIdNameRows())
        .thenReturn(List.of(new BlueprintIdNameRow(id, "Prism Shotgun", null, false)));
    GameItem item = new GameItem();
    item.setId(itemId);
    Blueprint recipe = new Blueprint();
    recipe.setOutputItem(item);
    when(blueprintRepository.findById(id)).thenReturn(Optional.of(recipe));
    when(gameItemMiningLaserRepository.findById(itemId)).thenReturn(Optional.empty());

    PersonalBlueprintRecipeResponse result = service.resolveRecipe("prism shotgun").orElseThrow();

    assertNull(result.miningLaser());
  }

  private static GameItemWeaponMode beamMode(int modeIndex) {
    GameItemWeaponMode mode = new GameItemWeaponMode();
    mode.setModeIndex(modeIndex);
    mode.setModeKind(WeaponFireModeKind.BEAM);
    mode.setDamagePerSecond(1750.0);
    mode.setFullDamageRange(60.0);
    mode.setZeroDamageRange(180.0);
    return mode;
  }

  private static GameItemWeaponMode mode(
      int modeIndex,
      WeaponFireModeKind kind,
      WeaponAmmunitionRole role,
      Integer pellets,
      Double damagePerPellet) {
    GameItemWeaponMode mode = new GameItemWeaponMode();
    mode.setModeIndex(modeIndex);
    mode.setModeKind(kind);
    mode.setAmmunitionRole(role);
    mode.setPellets(pellets);
    mode.setDamagePerPellet(damagePerPellet);
    mode.setFireRate(385.0);
    return mode;
  }

  private static GameItemStat stat(
      BlueprintStatProperty property, double value, GameItemStatSource source) {
    GameItemStat stat = new GameItemStat();
    stat.setProperty(property);
    stat.setBaseValue(value);
    stat.setSource(source);
    return stat;
  }

  @Test
  void resolveRecipe_marksTheEffectOfQualityOnAShipWeaponsFireRateAsAssumed() {
    UUID id = UUID.randomUUID();
    when(blueprintRepository.findActiveIdNameRows())
        .thenReturn(List.of(new BlueprintIdNameRow(id, "Omnisky III Cannon", null, false)));
    GameItem weapon = new GameItem();
    weapon.setId(UUID.randomUUID());
    weapon.setKind(GameItemKind.VEHICLE_WEAPON);
    Blueprint recipe = new Blueprint();
    recipe.setOutputItem(weapon);
    when(blueprintRepository.findById(id)).thenReturn(Optional.of(recipe));

    assertEquals(
        List.of(ValueAssumption.SHIP_WEAPON_FIRE_RATE),
        service.resolveRecipe("omnisky iii cannon").orElseThrow().fireRateAssumptions());
  }

  @Test
  void resolveRecipe_returnsEmptyForBlankKey() {
    assertTrue(service.resolveRecipe("  ").isEmpty());
    verify(blueprintRepository, org.mockito.Mockito.never()).findActiveIdNameRows();
  }

  @Test
  void resolveRecipe_returnsEmptyForUnknownKey() {
    when(blueprintRepository.findActiveIdNameRows())
        .thenReturn(List.of(new BlueprintIdNameRow(UUID.randomUUID(), "Other Item", null, false)));

    assertTrue(service.resolveRecipe("ghost").isEmpty());
  }

  @Test
  void outputItemIdsByProductKey_resolvesTheWantedKeysInOneScan() {
    UUID shieldId = UUID.randomUUID();
    UUID pistolId = UUID.randomUUID();
    when(blueprintRepository.findActiveProductRows(""))
        .thenReturn(
            List.of(
                row("FR-66", "BP_FR66", null, shieldId),
                row("Arclight Pistol", "BP_A", null, pistolId),
                row("No Output", "BP_N", null, null)));

    Map<String, UUID> ids =
        service.outputItemIdsByProductKey(List.of("fr-66", "no output", "ghost"));

    assertEquals(Map.of("fr-66", shieldId), ids);
    verify(blueprintRepository).findActiveProductRows("");
  }

  @Test
  void outputItemIdsByProductKey_skipsTheScanWithoutAKey() {
    assertTrue(service.outputItemIdsByProductKey(List.of()).isEmpty());
    verify(blueprintRepository, org.mockito.Mockito.never()).findActiveProductRows(anyString());
  }
}
