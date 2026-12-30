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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintOutputCategory;
import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftabilitySlice;
import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftabilityYieldSource;
import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftableStockSource;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprintResponse;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintIngredient;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintIngredientKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementModifier;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantityType;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

/** Unit tests for {@link BlueprintCraftabilityService} (REQ-INV-048). */
@ExtendWith(MockitoExtension.class)
class BlueprintCraftabilityServiceTest {

  private static final UUID USER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
  private static final UUID BP_ID = UUID.randomUUID();
  private static final UUID MAT_A = UUID.randomUUID();
  private static final UUID MAT_B = UUID.randomUUID();
  private static final UUID MAT_C = UUID.randomUUID();
  private static final UUID GI_A = UUID.randomUUID();

  @Mock private PersonalBlueprintService personalBlueprintService;
  @Mock private BlueprintProductService blueprintProductService;
  @Mock private CraftableStockSource craftableStockSource;
  @Mock private CraftabilityYieldSource refineryOrderService;
  @Mock private BlueprintRepository blueprintRepository;
  @Mock private GameItemRepository gameItemRepository;
  @Mock private MaterialRepository materialRepository;
  @InjectMocks private BlueprintCraftabilityService service;

  @Test
  void computeForOwner_craftableCountIsTheLimitingMaterialAndQualityExcludesDegradingStock() {
    stubOwned(owned("widget", "Widget"));
    when(blueprintProductService.resolveRepresentativeBlueprints(any()))
        .thenReturn(Map.of("widget", twoSlotBlueprint()));
    when(craftableStockSource.ownedStockSlices(USER_ID))
        .thenReturn(
            List.of(
                new CraftabilitySlice(MAT_A, 1000, 25.0),
                new CraftabilitySlice(MAT_A, 300, 100.0),
                new CraftabilitySlice(MAT_B, 600, 12.0)));

    BlueprintCraftabilityDto dto = only(service.computeForOwner(USER_ID, false));

    assertEquals(BP_ID, dto.blueprintId());
    assertTrue(dto.recipeResolved());
    assertTrue(dto.hasResourceIngredients());
    assertTrue(dto.hasItemIngredients());
    assertEquals(2, dto.craftable());
    assertEquals(2, dto.craftableWithRefinery());
    assertEquals("Tungsten", dto.limitingMaterialName());

    CraftabilityMaterialDto iron = material(dto, MAT_A);
    assertEquals(10.0, iron.requiredScu(), 1e-9);
    assertEquals(500, iron.qualityFloor());
    assertEquals(25.0, iron.availableScu(), 1e-9);
    assertEquals(1000.0, iron.effectiveQuality(), 1e-9);
    assertEquals(0.0, iron.missingScu(), 1e-9);
    assertEquals(2, iron.craftable());

    CraftabilityMaterialDto tungsten = material(dto, MAT_B);
    assertEquals(0, tungsten.qualityFloor());
    assertEquals(600.0, tungsten.effectiveQuality(), 1e-9);

    assertEquals(2, dto.groups().size());
    assertEquals(MAT_A, dto.groups().get(0).materialId());
    assertEquals(1000.0, dto.groups().get(0).effectiveQuality(), 1e-9);
    assertEquals(MAT_B, dto.groups().get(1).materialId());
    assertEquals(600.0, dto.groups().get(1).effectiveQuality(), 1e-9);
  }

  @Test
  void aRecipeWideModifier_setsNoSlotsQualityFloor() {
    Blueprint bp = twoSlotBlueprint();
    bp.addRecipeModifier(higher(0.5, 1.5));
    stubOwned(owned("widget", "Widget"));
    when(blueprintProductService.resolveRepresentativeBlueprints(any()))
        .thenReturn(Map.of("widget", bp));
    when(craftableStockSource.ownedStockSlices(USER_ID))
        .thenReturn(
            List.of(
                new CraftabilitySlice(MAT_A, 1000, 25.0),
                new CraftabilitySlice(MAT_A, 300, 100.0),
                new CraftabilitySlice(MAT_B, 400, 12.0)));

    BlueprintCraftabilityDto dto = only(service.computeForOwner(USER_ID, false));

    assertEquals(500, material(dto, MAT_A).qualityFloor());
    assertEquals(0, material(dto, MAT_B).qualityFloor());
    assertEquals(12.0, material(dto, MAT_B).availableScu(), 1e-9);
    assertEquals(2, dto.craftable());
  }

  /**
   * The LIVE choose-2-of-3 blueprint {@code BP_CRAFT_thp_light_legs_01_01_01} as the P4K import
   * stores it (see {@code p4k/blueprint-choose-2-of-3-live-reduced.json}): three option groups of
   * which a craft fills two (REQ-P4K-027).
   */
  private static Blueprint chooseTwoOfThreeLegs() {
    Blueprint bp = new Blueprint();
    bp.setRequiredGroupCount(2);
    String[] slots = {"SEGMENT PANELING", "INSULATIVE LINER", "PANEL COVERING"};
    UUID[] materials = {MAT_A, MAT_B, MAT_C};
    double[] scu = {0.03, 0.02, 0.03};
    for (int i = 0; i < 3; i++) {
      BlueprintRequirementGroup slot = new BlueprintRequirementGroup();
      slot.setOrderIndex(i);
      slot.setGroupKey(slots[i]);
      slot.setRequiredCount(1);
      bp.addRequirementGroup(slot);
      bp.addIngredient(
          resource(i, material(materials[i], "M" + i, QuantityType.SCU), scu[i], null, slot));
    }
    return bp;
  }

  @Test
  void aChooseTwoOfThreeRecipe_isCraftableFromTheTwoCoveredOptions_andCountsOnlyThem() {
    stubOwned(owned("legs", "Legs"));
    when(blueprintProductService.resolveRepresentativeBlueprints(any()))
        .thenReturn(Map.of("legs", chooseTwoOfThreeLegs()));
    when(craftableStockSource.ownedStockSlices(USER_ID))
        .thenReturn(
            List.of(
                new CraftabilitySlice(MAT_A, 500, 1.0), new CraftabilitySlice(MAT_C, 500, 0.1)));

    BlueprintCraftabilityDto dto = only(service.computeForOwner(USER_ID, false));

    assertEquals(3, dto.craftable());
    assertEquals(2, dto.materials().size());
    assertEquals(MAT_A, dto.materials().get(0).materialId());
    assertEquals(MAT_C, dto.materials().get(1).materialId());
  }

  @Test
  void aChooseTwoOfThreeRecipe_withOneCoveredOption_isShortOnlyTheCheapestSecondOption() {
    stubOwned(owned("legs", "Legs"));
    when(blueprintProductService.resolveRepresentativeBlueprints(any()))
        .thenReturn(Map.of("legs", chooseTwoOfThreeLegs()));
    when(craftableStockSource.ownedStockSlices(USER_ID))
        .thenReturn(List.of(new CraftabilitySlice(MAT_A, 500, 1.0)));

    BlueprintCraftabilityDto dto = only(service.computeForOwner(USER_ID, false));

    assertEquals(0, dto.craftable());
    assertEquals(2, dto.materials().size());
    assertEquals(0.02, material(dto, MAT_B).missingScu(), 1e-9);
    assertTrue(dto.materials().stream().noneMatch(m -> MAT_C.equals(m.materialId())));
  }

  @Test
  void aChooseTwoOfThreeRecipe_selectsItsOptionsAgainstTheRefineryInclusiveStockOnItsOwn() {
    stubOwned(owned("legs", "Legs"));
    when(blueprintProductService.resolveRepresentativeBlueprints(any()))
        .thenReturn(Map.of("legs", chooseTwoOfThreeLegs()));
    when(craftableStockSource.ownedStockSlices(USER_ID))
        .thenReturn(List.of(new CraftabilitySlice(MAT_A, 500, 1.0)));
    when(refineryOrderService.pendingYieldSlices(USER_ID))
        .thenReturn(List.of(new CraftabilitySlice(MAT_C, 500, 0.1)));

    BlueprintCraftabilityDto dto = only(service.computeForOwner(USER_ID, true));

    assertEquals(0, dto.craftable());
    assertEquals(3, dto.craftableWithRefinery());
    CraftabilityMaterialDto liner = material(dto, MAT_B);
    assertTrue(liner.counted());
    assertFalse(liner.countedWithRefinery());
    assertEquals(0.02, liner.missingScu(), 1e-9);
    CraftabilityMaterialDto covering = material(dto, MAT_C);
    assertFalse(covering.counted());
    assertTrue(covering.countedWithRefinery());
    assertEquals(3, covering.craftableWithRefinery());
    assertEquals(0.0, covering.missingScuWithRefinery(), 1e-9);
    assertTrue(material(dto, MAT_A).counted());
    assertTrue(material(dto, MAT_A).countedWithRefinery());
  }

  @Test
  void aChooseTwoOfThreeRecipe_measuresTheRefineryColumnsAgainstTheRefinerySelection() {
    Blueprint bp = new Blueprint();
    bp.setRequiredGroupCount(2);
    Material iron = material(MAT_A, "Iron");
    BlueprintRequirementGroup frame = slot(bp, 0, "FRAME");
    bp.addIngredient(resource(0, iron, 2.0, null, frame));
    BlueprintRequirementGroup liner = slot(bp, 1, "LINER");
    bp.addIngredient(resource(1, material(MAT_B, "Tungsten"), 1.0, null, liner));
    BlueprintRequirementGroup plating = slot(bp, 2, "PLATING");
    bp.addIngredient(resource(2, iron, 3.0, null, plating));
    bp.addIngredient(resource(3, material(MAT_C, "Copper"), 1.0, null, plating));
    stubOwned(owned("armor", "Armor"));
    when(blueprintProductService.resolveRepresentativeBlueprints(any()))
        .thenReturn(Map.of("armor", bp));
    when(craftableStockSource.ownedStockSlices(USER_ID))
        .thenReturn(
            List.of(
                new CraftabilitySlice(MAT_A, 500, 20.0), new CraftabilitySlice(MAT_B, 500, 4.0)));
    when(refineryOrderService.pendingYieldSlices(USER_ID))
        .thenReturn(List.of(new CraftabilitySlice(MAT_C, 500, 100.0)));

    BlueprintCraftabilityDto dto = only(service.computeForOwner(USER_ID, true));

    assertEquals(4, dto.craftable());
    assertEquals(4, dto.craftableWithRefinery());
    CraftabilityMaterialDto ironRow = material(dto, MAT_A);
    assertEquals(10, ironRow.craftable());
    assertEquals(4, ironRow.craftableWithRefinery());
  }

  private static BlueprintRequirementGroup slot(Blueprint bp, int order, String key) {
    BlueprintRequirementGroup slot = new BlueprintRequirementGroup();
    slot.setOrderIndex(order);
    slot.setGroupKey(key);
    slot.setRequiredCount(1);
    bp.addRequirementGroup(slot);
    return slot;
  }

  @Test
  void computeForOwner_belowFloorStockMakesTheBlueprintNotCraftable() {
    stubOwned(owned("widget", "Widget"));
    when(blueprintProductService.resolveRepresentativeBlueprints(any()))
        .thenReturn(Map.of("widget", twoSlotBlueprint()));
    when(craftableStockSource.ownedStockSlices(USER_ID))
        .thenReturn(
            List.of(
                new CraftabilitySlice(MAT_A, 300, 100.0), new CraftabilitySlice(MAT_B, 600, 50.0)));

    BlueprintCraftabilityDto dto = only(service.computeForOwner(USER_ID, false));

    assertEquals(0, dto.craftable());
    assertEquals("Iron", dto.limitingMaterialName());
    CraftabilityMaterialDto iron = material(dto, MAT_A);
    assertEquals(0.0, iron.availableScu(), 1e-9);
    assertEquals(10.0, iron.missingScu(), 1e-9);
    assertNull(iron.effectiveQuality());
  }

  @Test
  void computeForOwner_refineryYieldIsFoldedInAndShiftsTheEffectiveQuality() {
    stubOwned(owned("widget", "Widget"));
    when(blueprintProductService.resolveRepresentativeBlueprints(any()))
        .thenReturn(Map.of("widget", twoSlotBlueprint()));
    when(craftableStockSource.ownedStockSlices(USER_ID))
        .thenReturn(
            List.of(
                new CraftabilitySlice(MAT_A, 1000, 6.0), new CraftabilitySlice(MAT_B, 600, 50.0)));
    when(refineryOrderService.pendingYieldSlices(USER_ID))
        .thenReturn(List.of(new CraftabilitySlice(MAT_A, 900, 8.0)));

    BlueprintCraftabilityDto dto = only(service.computeForOwner(USER_ID, true));

    assertEquals(0, dto.craftable());
    assertEquals(1, dto.craftableWithRefinery());
    CraftabilityMaterialDto iron = material(dto, MAT_A);
    assertEquals(6.0, iron.availableScu(), 1e-9);
    assertEquals(14.0, iron.availableScuWithRefinery(), 1e-9);
    assertEquals(960.0, iron.effectiveQualityWithRefinery(), 1e-9);
  }

  @Test
  void computeForOwner_pieceMaterialCountsInWholePiecesAndRoundsTheRequirement() {
    stubOwned(owned("widget", "Widget"));
    Blueprint bp = new Blueprint();
    BlueprintRequirementGroup slot = new BlueprintRequirementGroup();
    slot.setOrderIndex(0);
    slot.setName("Frame");
    bp.addRequirementGroup(slot);
    bp.addIngredient(resource(0, material(MAT_A, "Hadanite", QuantityType.PIECE), 2.6, null, slot));
    when(blueprintProductService.resolveRepresentativeBlueprints(any()))
        .thenReturn(Map.of("widget", bp));
    when(craftableStockSource.ownedStockSlices(USER_ID))
        .thenReturn(List.of(new CraftabilitySlice(MAT_A, 400, 7.0)));

    BlueprintCraftabilityDto dto = only(service.computeForOwner(USER_ID, false));

    assertEquals(2, dto.craftable());
    assertEquals("Hadanite", dto.limitingMaterialName());
    CraftabilityMaterialDto hadanite = material(dto, MAT_A);
    assertEquals(QuantityType.PIECE, hadanite.quantityType());
    assertEquals(3.0, hadanite.requiredScu(), 1e-9);
    assertEquals(7.0, hadanite.availableScu(), 1e-9);
    assertEquals(0.0, hadanite.missingScu(), 1e-9);
    assertEquals(2, hadanite.craftable());
  }

  @Test
  void computeForOwner_pieceBridgedItemIngredientIsEvaluated() {
    stubOwned(owned("widget", "Widget"));
    Blueprint bp = new Blueprint();
    BlueprintRequirementGroup slot = new BlueprintRequirementGroup();
    slot.setOrderIndex(0);
    slot.setName("Frequency Controller");
    bp.addRequirementGroup(slot);
    GameItem beradom = gameItem(GI_A, "Beradom");
    bp.addIngredient(item(0, beradom, 2, null, slot));
    when(blueprintProductService.resolveRepresentativeBlueprints(any()))
        .thenReturn(Map.of("widget", bp));
    when(blueprintRepository.findCraftableOutputItemIds(any())).thenReturn(List.of());
    when(gameItemRepository.findAllById(any())).thenReturn(List.of(beradom));
    when(materialRepository.findByNameInIgnoreCase(any()))
        .thenReturn(List.of(material(MAT_A, "Beradom", QuantityType.PIECE)));
    when(craftableStockSource.ownedStockSlices(USER_ID))
        .thenReturn(List.of(new CraftabilitySlice(MAT_A, 400, 7.0)));

    BlueprintCraftabilityDto dto = only(service.computeForOwner(USER_ID, false));

    assertTrue(dto.recipeResolved());
    assertTrue(dto.hasResourceIngredients());
    assertFalse(dto.hasItemIngredients());
    assertEquals(3, dto.craftable());
    assertEquals("Beradom", dto.limitingMaterialName());

    CraftabilityMaterialDto beradomMat = material(dto, MAT_A);
    assertEquals(QuantityType.PIECE, beradomMat.quantityType());
    assertEquals(2.0, beradomMat.requiredScu(), 1e-9);
    assertEquals(7.0, beradomMat.availableScu(), 1e-9);
    assertEquals(0.0, beradomMat.missingScu(), 1e-9);
    assertEquals(3, beradomMat.craftable());

    assertEquals(1, dto.groups().size());
    assertEquals(MAT_A, dto.groups().get(0).materialId());
    assertEquals(400.0, dto.groups().get(0).effectiveQuality(), 1e-9);
  }

  @Test
  void computeForOwner_craftableItemIngredientStaysNotEvaluated() {
    stubOwned(owned("widget", "Widget"));
    Blueprint bp = new Blueprint();
    BlueprintRequirementGroup slot = new BlueprintRequirementGroup();
    slot.setOrderIndex(0);
    bp.addRequirementGroup(slot);
    bp.addIngredient(item(0, gameItem(GI_A, "Sub Widget"), 1, null, slot));
    when(blueprintProductService.resolveRepresentativeBlueprints(any()))
        .thenReturn(Map.of("widget", bp));
    when(blueprintRepository.findCraftableOutputItemIds(any())).thenReturn(List.of(GI_A));
    when(craftableStockSource.ownedStockSlices(USER_ID)).thenReturn(List.of());

    BlueprintCraftabilityDto dto = only(service.computeForOwner(USER_ID, false));

    assertTrue(dto.recipeResolved());
    assertTrue(dto.hasItemIngredients());
    assertFalse(dto.hasResourceIngredients());
    assertEquals(0, dto.craftable());
    assertTrue(dto.materials().isEmpty());
  }

  @Test
  void computeForOwner_scuMaterialReportsScuQuantityType() {
    stubOwned(owned("widget", "Widget"));
    when(blueprintProductService.resolveRepresentativeBlueprints(any()))
        .thenReturn(Map.of("widget", twoSlotBlueprint()));
    when(craftableStockSource.ownedStockSlices(USER_ID))
        .thenReturn(
            List.of(
                new CraftabilitySlice(MAT_A, 1000, 25.0), new CraftabilitySlice(MAT_B, 600, 12.0)));

    BlueprintCraftabilityDto dto = only(service.computeForOwner(USER_ID, false));

    assertEquals(QuantityType.SCU, material(dto, MAT_A).quantityType());
    assertEquals(QuantityType.SCU, material(dto, MAT_B).quantityType());
  }

  @Test
  void computeForOwner_itemOnlyRecipeIsNotAssessable() {
    stubOwned(owned("widget", "Widget"));
    Blueprint bp = new Blueprint();
    BlueprintRequirementGroup group = new BlueprintRequirementGroup();
    group.setOrderIndex(0);
    bp.addRequirementGroup(group);
    BlueprintIngredient item = new BlueprintIngredient();
    item.setOrderIndex(0);
    item.setKind(BlueprintIngredientKind.ITEM);
    item.setWikiNameSnapshot("Quantum Core");
    item.setQuantityUnits(1);
    item.setRequirementGroup(group);
    bp.addIngredient(item);
    when(blueprintProductService.resolveRepresentativeBlueprints(any()))
        .thenReturn(Map.of("widget", bp));

    BlueprintCraftabilityDto dto = only(service.computeForOwner(USER_ID, false));

    assertTrue(dto.recipeResolved());
    assertTrue(dto.hasItemIngredients());
    assertFalse(dto.hasResourceIngredients());
    assertEquals(0, dto.craftable());
    assertTrue(dto.materials().isEmpty());
  }

  @Test
  void computeForOwner_unresolvedRecipeIsReported() {
    stubOwned(owned("widget", "Widget"));
    when(blueprintProductService.resolveRepresentativeBlueprints(any())).thenReturn(Map.of());
    when(craftableStockSource.ownedStockSlices(USER_ID)).thenReturn(List.of());

    BlueprintCraftabilityDto dto = only(service.computeForOwner(USER_ID, false));

    assertFalse(dto.recipeResolved());
    assertFalse(dto.hasResourceIngredients());
    assertEquals(0, dto.craftable());
  }

  @Test
  void computeForOwner_returnsEmptyWhenNoBlueprintsOwned() {
    when(personalBlueprintService.listOwn(eq(USER_ID), isNull(), any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of()));

    assertTrue(service.computeForOwner(USER_ID, false).isEmpty());
  }

  private void stubOwned(PersonalBlueprintResponse... owned) {
    when(personalBlueprintService.listOwn(eq(USER_ID), isNull(), any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of(owned)));
  }

  private static PersonalBlueprintResponse owned(String key, String name) {
    return new PersonalBlueprintResponse(
        BP_ID,
        key,
        name,
        null,
        BlueprintOutputCategory.OTHER,
        null,
        null,
        true,
        0L,
        null,
        null,
        null,
        null,
        null);
  }

  /**
   * Builds a two-slot recipe: slot 0 needs 10 SCU Iron and carries a ×0.95→×1.05 "higher is better"
   * modifier (no-degradation floor 500) plus one ITEM line; slot 1 needs 5 SCU Tungsten with no
   * modifier.
   *
   * @return the blueprint
   */
  private static Blueprint twoSlotBlueprint() {
    Blueprint bp = new Blueprint();

    BlueprintRequirementGroup core = new BlueprintRequirementGroup();
    core.setOrderIndex(0);
    core.setName("Core");
    core.addModifier(higher(0.95, 1.05));
    bp.addRequirementGroup(core);
    bp.addIngredient(resource(0, material(MAT_A, "Iron"), 10.0, null, core));
    BlueprintIngredient item = new BlueprintIngredient();
    item.setOrderIndex(1);
    item.setKind(BlueprintIngredientKind.ITEM);
    item.setWikiNameSnapshot("Focusing Lens");
    item.setQuantityUnits(1);
    item.setRequirementGroup(core);
    bp.addIngredient(item);

    BlueprintRequirementGroup frame = new BlueprintRequirementGroup();
    frame.setOrderIndex(1);
    frame.setName("Frame");
    bp.addRequirementGroup(frame);
    bp.addIngredient(resource(2, material(MAT_B, "Tungsten"), 5.0, null, frame));

    return bp;
  }

  private static Material material(UUID id, String name) {
    return material(id, name, QuantityType.SCU);
  }

  private static Material material(UUID id, String name, QuantityType quantityType) {
    Material material = new Material();
    material.setId(id);
    material.setName(name);
    material.setQuantityType(quantityType);
    return material;
  }

  private static BlueprintRequirementModifier higher(double atMin, double atMax) {
    BlueprintRequirementModifier modifier = new BlueprintRequirementModifier();
    modifier.setOrderIndex(0);
    modifier.setPropertyKey("weapon_damage");
    modifier.setLabel("Damage");
    modifier.setBetterWhen("higher");
    modifier.setQualityMin(0.0);
    modifier.setQualityMax(1000.0);
    modifier.setModifierAtMinQuality(atMin);
    modifier.setModifierAtMaxQuality(atMax);
    return modifier;
  }

  private static BlueprintIngredient resource(
      int order, Material mat, double scu, Integer minQuality, BlueprintRequirementGroup group) {
    BlueprintIngredient ingredient = new BlueprintIngredient();
    ingredient.setOrderIndex(order);
    ingredient.setKind(BlueprintIngredientKind.RESOURCE);
    ingredient.setMaterial(mat);
    ingredient.setQuantityScu(scu);
    ingredient.setMinQuality(minQuality);
    ingredient.setRequirementGroup(group);
    ingredient.setWikiNameSnapshot(mat.getName());
    return ingredient;
  }

  private static BlueprintIngredient item(
      int order,
      GameItem gameItem,
      int units,
      Integer minQuality,
      BlueprintRequirementGroup group) {
    BlueprintIngredient ingredient = new BlueprintIngredient();
    ingredient.setOrderIndex(order);
    ingredient.setKind(BlueprintIngredientKind.ITEM);
    ingredient.setGameItem(gameItem);
    ingredient.setQuantityUnits(units);
    ingredient.setMinQuality(minQuality);
    ingredient.setRequirementGroup(group);
    ingredient.setWikiNameSnapshot(gameItem.getName());
    return ingredient;
  }

  private static GameItem gameItem(UUID id, String name) {
    GameItem gameItem = new GameItem();
    gameItem.setId(id);
    gameItem.setName(name);
    return gameItem;
  }

  private static BlueprintCraftabilityDto only(List<BlueprintCraftabilityDto> list) {
    assertEquals(1, list.size());
    return list.get(0);
  }

  private static CraftabilityMaterialDto material(BlueprintCraftabilityDto dto, UUID materialId) {
    return dto.materials().stream()
        .filter(m -> materialId.equals(m.materialId()))
        .findFirst()
        .orElseThrow();
  }
}
