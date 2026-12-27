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

package de.greluc.krt.profit.basetool.backend.joborder.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintIngredient;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintIngredientKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemReferenceDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemOrderRecipeFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QualityTier;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QualityTierMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QualityTierSelection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QualityTierService;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantityType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RetiredBlueprintException;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RetiredGameItemException;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipComponentClass;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderItemPlanReads;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderItemPlans;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderItemServiceImpl;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.support.GrantedLocks;
import de.greluc.krt.profit.basetool.backend.support.HeldGameItems;
import de.greluc.krt.profit.basetool.backend.support.QualityTierFixtures;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.MessageSource;

/**
 * Unit tests for {@link JobOrderItemService}: blueprint-driven material derivation (amount scaling,
 * quality default vs override, quantity-type rounding, ignoring sub-assembly and unresolved
 * ingredients), the blueprint/item consistency check, and the per-order material aggregation.
 */
@ExtendWith(MockitoExtension.class)
class JobOrderItemServiceTest {

  @Mock private JobOrderItemPlanReads keptReads;
  @Mock private de.greluc.krt.profit.basetool.backend.catalogue.api.QualityTierRepository tiers;
  @Mock private BlueprintRepository blueprintRepository;
  @Mock private GameItemRepository gameItemRepository;
  @Mock private MaterialRepository materialRepository;
  @Mock private MaterialMapper materialMapper;
  @Mock private QualityTierService qualityTierService;
  @Mock private MessageSource messageSource;
  private JobOrderItemService service;
  private final Map<UUID, Blueprint> recipeFixtures = new LinkedHashMap<>();
  private final Map<UUID, GameItem> itemFixtures = new LinkedHashMap<>();
  private final Map<UUID, Material> materialFixtures = new LinkedHashMap<>();
  private final Map<UUID, QualityTier> tierFixtures = new LinkedHashMap<>();
  private final Map<UUID, List<Blueprint>> outputFixtures = new LinkedHashMap<>();
  private final Map<String, Material> bridgeFixtures = new LinkedHashMap<>();

  @BeforeEach
  void setUp() {
    HeldGameItems.holdableIn(gameItemRepository);
    service =
        new JobOrderItemServiceImpl(
            blueprintRepository,
            materialRepository,
            materialMapper,
            Mappers.getMapper(QualityTierMapper.class),
            new JobOrderItemPlans(
                blueprintRepository,
                materialRepository,
                qualityTierService,
                gameItemRepository,
                tiers,
                keptReads,
                new GrantedLocks()),
            messageSource);
    givenQuality(QualityTierFixtures.none());
    givenQuality(QualityTierFixtures.good());
    lenient()
        .when(qualityTierService.selection())
        .thenAnswer(_ ->
            new QualityTierSelection(
                tierFixtures.values().stream().map(JobOrderItemServiceTest::tierFact).toList()));
    lenient()
        .when(
            qualityTierService.resolveForRequirement(
                any(QualityTierSelection.class), any(), any(), any()))
        .thenAnswer(inv ->
            ((QualityTierSelection) inv.getArgument(0))
                .requirement(inv.getArgument(1), inv.getArgument(2), inv.getArgument(3)));
    lenient()
        .when(blueprintRepository.findItemOrderRecipes(any()))
        .thenAnswer(inv ->
            recipes(inv.getArgument(0)).stream()
                .map(recipe ->
                    new ItemOrderRecipeFacts.Recipe(
                        recipe.getId(),
                        recipe.getOutputItem() == null ? null : recipe.getOutputItem().getId(),
                        recipe.getOutputName(),
                        recipe.getScwikiKey(),
                        recipe.getRequiredGroupCount(),
                        recipe.isP4kRetired(),
                        recipe.getVersion()))
                .toList());
    lenient()
        .when(blueprintRepository.findItemOrderGroups(any()))
        .thenAnswer(inv ->
            recipes(inv.getArgument(0)).stream()
                .flatMap(recipe -> recipe.getRequirementGroups().stream())
                .map(group ->
                    new ItemOrderRecipeFacts.Group(
                        group.getId(),
                        group.getBlueprint().getId(),
                        group.getOrderIndex(),
                        group.isOptional(),
                        group.getVersion()))
                .toList());
    lenient()
        .when(blueprintRepository.findItemOrderIngredients(any()))
        .thenAnswer(inv ->
            recipes(inv.getArgument(0)).stream()
                .flatMap(recipe -> recipe.getIngredients().stream())
                .map(JobOrderItemServiceTest::ingredientFact)
                .toList());
    lenient()
        .when(blueprintRepository.findItemOrderOutputs(any()))
        .thenAnswer(inv -> outputFacts(inv.getArgument(0)));
    lenient()
        .when(blueprintRepository.findItemOrderDirectItems(any()))
        .thenAnswer(inv ->
            ids(inv.getArgument(0)).stream()
                .map(itemFixtures::get)
                .filter(Objects::nonNull)
                .map(item ->
                    new ItemOrderRecipeFacts.OrderedItem(
                        item.getId(), item.getId(), !item.isSelectable(), item.getVersion()))
                .toList());
    lenient().when(blueprintRepository.findItemOrderRetainedItems(any())).thenReturn(List.of());
    lenient()
        .when(materialRepository.findItemOrderBridges(any()))
        .thenAnswer(inv -> bridgeFacts(inv.getArgument(0)));
    lenient()
        .when(materialRepository.findItemOrderReferences(any()))
        .thenAnswer(inv ->
            ids(inv.getArgument(0)).stream()
                .map(materialFixtures::get)
                .filter(Objects::nonNull)
                .toList());
    lenient()
        .when(blueprintRepository.findAllById(any()))
        .thenAnswer(inv -> recipes(inv.getArgument(0)));
    lenient()
        .when(gameItemRepository.findAllById(any()))
        .thenAnswer(inv ->
            ids(inv.getArgument(0)).stream()
                .map(itemFixtures::get)
                .filter(Objects::nonNull)
                .toList());
    lenient()
        .when(tiers.findAllById(any()))
        .thenAnswer(inv ->
            ids(inv.getArgument(0)).stream()
                .map(tierFixtures::get)
                .filter(Objects::nonNull)
                .toList());
  }

  @Test
  void requiredMaterialIdsCollectsMaterialLinesForMaterialOrderAndDerivedForItemOrder() {
    Material steel = new Material();
    steel.setId(UUID.randomUUID());
    Material gold = new Material();
    gold.setId(UUID.randomUUID());

    JobOrder materialOrder = new JobOrder();
    materialOrder.addMaterial(
        JobOrderMaterial.builder()
            .material(steel)
            .qualityTier(QualityTierFixtures.none())
            .amount(5.0)
            .build());
    materialOrder.addMaterial(
        JobOrderMaterial.builder()
            .material(gold)
            .qualityTier(QualityTierFixtures.none())
            .amount(1.0)
            .build());

    assertThat(service.requiredMaterialIds(materialOrder))
        .containsExactlyInAnyOrder(steel.getId(), gold.getId());

    Material iron = new Material();
    iron.setId(UUID.randomUUID());
    JobOrderItemMaterial req =
        JobOrderItemMaterial.builder()
            .material(iron)
            .requiredQuantity(2.0)
            .qualityTier(QualityTierFixtures.good())
            .build();
    JobOrderItem item = new JobOrderItem();
    item.addMaterial(req);
    JobOrder itemOrder = new JobOrder();
    itemOrder.setType(JobOrderType.ITEM);
    itemOrder.addItem(item);

    assertThat(service.requiredMaterialIds(itemOrder)).containsExactly(iron.getId());
  }

  @Test
  void requiredGameItemIdsCollectsDistinctLineGameItemsForItemOrder() {
    GameItem weapon = gameItem("Ballista", GameItemKind.WEAPON);
    GameItem scope = gameItem("Scope", GameItemKind.WEAPON_ATTACHMENT);

    JobOrder itemOrder = new JobOrder();
    itemOrder.setType(JobOrderType.ITEM);
    itemOrder.addItem(line(weapon));
    itemOrder.addItem(line(weapon));
    itemOrder.addItem(line(scope));
    itemOrder.addItem(line(null));

    assertThat(service.requiredGameItemIds(itemOrder))
        .containsExactly(weapon.getId(), scope.getId());
  }

  @Test
  void requiredGameItemIdsIsEmptyForMaterialOrder() {
    Material steel = new Material();
    steel.setId(UUID.randomUUID());
    JobOrder materialOrder = new JobOrder();
    materialOrder.addMaterial(
        JobOrderMaterial.builder()
            .material(steel)
            .qualityTier(QualityTierFixtures.none())
            .amount(5.0)
            .build());

    assertThat(service.requiredGameItemIds(materialOrder)).isEmpty();
  }

  /**
   * Builds a bare ordered item line for the given game item — enough for the requested-game-item
   * collection, which reads only the line's {@code gameItem} reference.
   *
   * @param gameItem the ordered game item, or {@code null} for an unresolved line
   * @return the assembled line
   */
  private static JobOrderItem line(GameItem gameItem) {
    JobOrderItem line = new JobOrderItem();
    line.setGameItem(gameItem);
    return line;
  }

  @Test
  void buildItemLineDerivesResourceMaterialsScalingByAmountWithQualityDefaultAndOverride() {
    GameItem weapon = gameItem("Ballista", GameItemKind.WEAPON);
    Material steel = material("Steel", QuantityType.SCU);
    Material screws = material("Screws", QuantityType.PIECE);
    Blueprint blueprint = blueprint(weapon);
    blueprint.addIngredient(resource(steel, 2.5, 650));
    blueprint.addIngredient(resource(screws, 4.0, null));
    blueprint.addIngredient(itemIngredient(gameItem("Scope", GameItemKind.WEAPON_ATTACHMENT), 1));
    blueprint.addIngredient(unresolvedResource(9.0));

    givenGameItem(weapon);
    givenRecipe(blueprint);

    CreateJobOrderItemLineDto line =
        new CreateJobOrderItemLineDto(
            null,
            weapon.getId(),
            blueprint.getId(),
            3,
            List.of(new CreateJobOrderItemMaterialDto(screws.getId(), "GOOD")),
            null,
            null);
    JobOrderItem built = service.buildItemLine(line);

    assertThat(built.getAmount()).isEqualTo(3);
    assertThat(built.getDeliveredAmount()).isZero();
    assertThat(built.getMaterials()).hasSize(2);

    JobOrderItemMaterial steelReq = requirementFor(built, steel);
    assertThat(steelReq.getRequiredQuantity()).isEqualTo(7.5);
    assertThat(steelReq.getQualityTier().getId()).isEqualTo(QualityTierFixtures.GOOD_ID);

    JobOrderItemMaterial screwsReq = requirementFor(built, screws);
    assertThat(screwsReq.getRequiredQuantity()).isEqualTo(12.0);
    assertThat(screwsReq.getQualityTier().getId()).isEqualTo(QualityTierFixtures.GOOD_ID);
  }

  @Test
  void buildItemLineDefaultsAnIngredientMinQualityToTheTierTheCatalogueReturns() {
    GameItem weapon = gameItem("Ballista", GameItemKind.WEAPON);
    Material steel = material("Steel", QuantityType.SCU);
    Blueprint blueprint = blueprint(weapon);
    blueprint.addIngredient(resource(steel, 1.0, 700));
    QualityTier fine = QualityTierFixtures.tier("FINE", 700);

    givenGameItem(weapon);
    givenRecipe(blueprint);
    givenQuality(fine);

    JobOrderItem built =
        service.buildItemLine(
            new CreateJobOrderItemLineDto(
                null, weapon.getId(), blueprint.getId(), 1, List.of(), null, null));

    assertThat(requirementFor(built, steel).getQualityTier()).isSameAs(fine);
  }

  @Test
  void applyItemLineResolvesAnExplicitChoiceKeepingTheTiersTheLineAlreadyUsed() {
    GameItem weapon = gameItem("Ballista", GameItemKind.WEAPON);
    Material steel = material("Steel", QuantityType.SCU);
    Blueprint blueprint = blueprint(weapon);
    blueprint.addIngredient(resource(steel, 2.0, null));
    QualityTier legacy = QualityTierFixtures.tier("LEGACY", 800);
    legacy.setActive(false);

    JobOrderItem existing = JobOrderItem.builder().amount(1).build();
    existing.setId(UUID.randomUUID());
    existing.setGameItem(weapon);
    existing.addMaterial(
        JobOrderItemMaterial.builder()
            .material(steel)
            .requiredQuantity(2.0)
            .qualityTier(legacy)
            .build());

    givenGameItem(weapon);
    givenRecipe(blueprint);
    givenQuality(legacy);

    service.applyItemLine(
        existing,
        new CreateJobOrderItemLineDto(
            existing.getId(),
            weapon.getId(),
            blueprint.getId(),
            1,
            List.of(new CreateJobOrderItemMaterialDto(steel.getId(), "LEGACY")),
            null,
            null));

    assertThat(requirementFor(existing, steel).getQualityTier()).isSameAs(legacy);
  }

  @Test
  void buildItemLineRoundsPieceQuantitiesToWholeNumbers() {
    GameItem item = gameItem("Crate", GameItemKind.GENERIC);
    Material bolts = material("Bolts", QuantityType.PIECE);
    Blueprint blueprint = blueprint(item);
    blueprint.addIngredient(resource(bolts, 2.5, null));

    givenGameItem(item);
    givenRecipe(blueprint);

    JobOrderItem built =
        service.buildItemLine(
            new CreateJobOrderItemLineDto(
                null, item.getId(), blueprint.getId(), 3, List.of(), null, null));

    assertThat(requirementFor(built, bolts).getRequiredQuantity()).isEqualTo(8.0);
  }

  @Test
  void buildItemLineRoundsScuQuantitiesAwayFromFloatingPointNoise() {
    GameItem weapon = gameItem("Longsword", GameItemKind.WEAPON);
    Material iron = material("Iron", QuantityType.SCU);
    Blueprint blueprint = blueprint(weapon);
    blueprint.addIngredient(resource(iron, 0.36, null));

    givenGameItem(weapon);
    givenRecipe(blueprint);

    JobOrderItem built =
        service.buildItemLine(
            new CreateJobOrderItemLineDto(
                null, weapon.getId(), blueprint.getId(), 5, List.of(), null, null));

    assertThat(requirementFor(built, iron).getRequiredQuantity()).isEqualTo(1.8);
  }

  @Test
  void buildItemLineRejectsBlueprintThatDoesNotProduceTheItem() {
    GameItem ordered = gameItem("Ballista", GameItemKind.WEAPON);
    GameItem other = gameItem("Other", GameItemKind.WEAPON);
    Blueprint blueprint = blueprint(other);

    givenGameItem(ordered);
    givenRecipe(blueprint);

    CreateJobOrderItemLineDto line =
        new CreateJobOrderItemLineDto(
            null, ordered.getId(), blueprint.getId(), 1, List.of(), null, null);

    assertThatThrownBy(() -> service.buildItemLine(line))
        .isInstanceOf(BadRequestException.class)
        .hasMessageContaining("does not produce");
  }

  @Test
  void buildItemLineRefusesAnItemTheP4kRetired() {
    GameItem retired = gameItem("Ballista", GameItemKind.WEAPON);
    retired.setP4kDeletedAt(Instant.now());
    givenGameItem(retired);

    CreateJobOrderItemLineDto line =
        new CreateJobOrderItemLineDto(
            null, retired.getId(), UUID.randomUUID(), 1, List.of(), null, null);

    assertThatThrownBy(() -> service.buildItemLine(line))
        .isInstanceOf(RetiredGameItemException.class);
  }

  @Test
  void buildItemLineRefusesAnItemAnAdminHidAsUnobtainable() {
    GameItem unobtainable = gameItem("Ballista", GameItemKind.WEAPON);
    unobtainable.setUnobtainableSince(Instant.now());
    givenGameItem(unobtainable);

    CreateJobOrderItemLineDto line =
        new CreateJobOrderItemLineDto(
            null, unobtainable.getId(), UUID.randomUUID(), 1, List.of(), null, null);

    assertThatThrownBy(() -> service.buildItemLine(line))
        .isInstanceOf(RetiredGameItemException.class);
  }

  @Test
  void buildItemLineRefusesABlueprintTheP4kRetired() {
    GameItem weapon = gameItem("Ballista", GameItemKind.WEAPON);
    Blueprint retired = blueprint(weapon);
    retired.setP4kDeletedAt(Instant.now());
    givenGameItem(weapon);
    givenRecipe(retired);

    CreateJobOrderItemLineDto line =
        new CreateJobOrderItemLineDto(
            null, weapon.getId(), retired.getId(), 1, List.of(), null, null);

    assertThatThrownBy(() -> service.buildItemLine(line))
        .isInstanceOf(RetiredBlueprintException.class);
  }

  @Test
  void applyItemLineRefusesToKeepABlueprintTheP4kHidSinceTheLineWasOrdered() {
    GameItem weapon = gameItem("Ballista", GameItemKind.WEAPON);
    Blueprint hidden = blueprint(weapon);
    JobOrderItem existing = JobOrderItem.builder().amount(2).build();
    existing.setId(UUID.randomUUID());
    existing.setGameItem(weapon);
    existing.setBlueprint(hidden);
    hidden.setP4kHiddenAt(Instant.now());
    givenGameItem(weapon);
    givenRecipe(hidden);

    assertThatThrownBy(() ->
            service.applyItemLine(
                existing,
                new CreateJobOrderItemLineDto(
                    existing.getId(), weapon.getId(), hidden.getId(), 3, List.of(), null, null)))
        .isInstanceOf(RetiredBlueprintException.class);
    assertThat(existing.getAmount()).isEqualTo(2);
  }

  @Test
  void applyItemLineRefusesToKeepAnItemTheP4kHidSinceTheLineWasOrdered() {
    GameItem hidden = gameItem("Ballista", GameItemKind.WEAPON);
    Blueprint blueprint = blueprint(hidden);
    JobOrderItem existing = JobOrderItem.builder().amount(2).build();
    existing.setId(UUID.randomUUID());
    existing.setGameItem(hidden);
    existing.setBlueprint(blueprint);
    hidden.setP4kHiddenAt(Instant.now());
    givenGameItem(hidden);

    assertThatThrownBy(() ->
            service.applyItemLine(
                existing,
                new CreateJobOrderItemLineDto(
                    existing.getId(), hidden.getId(), blueprint.getId(), 3, List.of(), null, null)))
        .isInstanceOf(RetiredGameItemException.class);
    assertThat(existing.getAmount()).isEqualTo(2);
  }

  @Test
  void aggregateMaterialsGroupsByMaterialAndQualitySummingAcrossLines() {
    Material steel = material("Steel", QuantityType.SCU);
    stubMapper(steel);

    JobOrder order = JobOrder.builder().type(JobOrderType.ITEM).build();
    order.addItem(itemLine(steel, 5.0, QualityTierFixtures.good()));
    order.addItem(itemLine(steel, 3.0, QualityTierFixtures.good()));
    order.addItem(itemLine(steel, 2.0, QualityTierFixtures.none()));

    List<AggregatedMaterialDto> aggregated = service.aggregateMaterials(order);

    assertThat(aggregated).hasSize(2);
    AggregatedMaterialDto good =
        aggregated.stream()
            .filter(a -> "GOOD".equals(a.qualityRequirement()))
            .findFirst()
            .orElseThrow();
    AggregatedMaterialDto none =
        aggregated.stream()
            .filter(a -> "NONE".equals(a.qualityRequirement()))
            .findFirst()
            .orElseThrow();
    assertThat(good.totalQuantity()).isEqualTo(8.0);
    assertThat(none.totalQuantity()).isEqualTo(2.0);
  }

  @Test
  void aggregateMaterialsRoundsSummedScuQuantitiesAwayFromFloatingPointNoise() {
    Material steel = material("Steel", QuantityType.SCU);
    stubMapper(steel);

    JobOrder order = JobOrder.builder().type(JobOrderType.ITEM).build();
    order.addItem(itemLine(steel, 0.1, QualityTierFixtures.none()));
    order.addItem(itemLine(steel, 0.2, QualityTierFixtures.none()));

    List<AggregatedMaterialDto> aggregated = service.aggregateMaterials(order);

    assertThat(aggregated).hasSize(1);
    assertThat(aggregated.get(0).totalQuantity()).isEqualTo(0.3);
  }

  @Test
  void aggregateMaterialsReducesOutstandingDemandByManufacturedUnits() {
    Material steel = material("Steel", QuantityType.SCU);
    stubMapper(steel);

    JobOrderItem line = JobOrderItem.builder().amount(4).manufacturedAmount(1).build();
    line.addMaterial(
        JobOrderItemMaterial.builder()
            .material(steel)
            .requiredQuantity(160.0)
            .qualityTier(QualityTierFixtures.none())
            .build());
    JobOrder order = JobOrder.builder().type(JobOrderType.ITEM).build();
    order.addItem(line);

    List<AggregatedMaterialDto> aggregated = service.aggregateMaterials(order);

    assertThat(aggregated).hasSize(1);
    assertThat(aggregated.get(0).totalQuantity()).isEqualTo(120.0);
  }

  @Test
  void aggregateMaterialsIsZeroForAFullyManufacturedLine() {
    Material steel = material("Steel", QuantityType.SCU);
    stubMapper(steel);

    JobOrderItem line = JobOrderItem.builder().amount(2).manufacturedAmount(2).build();
    line.addMaterial(
        JobOrderItemMaterial.builder()
            .material(steel)
            .requiredQuantity(80.0)
            .qualityTier(QualityTierFixtures.none())
            .build());
    JobOrder order = JobOrder.builder().type(JobOrderType.ITEM).build();
    order.addItem(line);

    List<AggregatedMaterialDto> aggregated = service.aggregateMaterials(order);

    assertThat(aggregated).hasSize(1);
    assertThat(aggregated.get(0).totalQuantity()).isEqualTo(0.0);
  }

  @Test
  void aggregateMaterialsKeepsTheOrderedDemandAndCountsManufacturedUnitsSeparately() {
    Material steel = material("Steel", QuantityType.SCU);
    stubMapper(steel);

    JobOrderItem partly =
        JobOrderItem.builder().amount(4).manufacturedAmount(1).deliveredAmount(1).build();
    partly.addMaterial(
        JobOrderItemMaterial.builder()
            .material(steel)
            .requiredQuantity(160.0)
            .qualityTier(QualityTierFixtures.none())
            .build());
    JobOrderItem done = JobOrderItem.builder().amount(2).manufacturedAmount(2).build();
    done.addMaterial(
        JobOrderItemMaterial.builder()
            .material(steel)
            .requiredQuantity(80.0)
            .qualityTier(QualityTierFixtures.none())
            .build());
    JobOrder order = JobOrder.builder().type(JobOrderType.ITEM).build();
    order.addItem(partly);
    order.addItem(done);

    List<AggregatedMaterialDto> aggregated = service.aggregateMaterials(order);

    assertThat(aggregated).hasSize(1);
    AggregatedMaterialDto row = aggregated.get(0);
    assertThat(row.orderedQuantity()).isEqualTo(240.0);
    assertThat(row.manufacturedQuantity()).isEqualTo(120.0);
    assertThat(row.totalQuantity()).isEqualTo(120.0);
  }

  @Test
  void deriveForPreviewReturnsResolvedMaterialsSubAssembliesAndUnresolvedNames() {
    GameItem weapon = gameItem("Ballista", GameItemKind.WEAPON);
    Material steel = material("Steel", QuantityType.SCU);
    stubMapper(steel);
    GameItem scope = gameItem("Scope", GameItemKind.WEAPON_ATTACHMENT);
    Blueprint blueprint = blueprint(weapon);
    blueprint.addIngredient(resource(steel, 2.0, 650));
    blueprint.addIngredient(itemIngredient(scope, 2));
    blueprint.addIngredient(unresolvedResource(5.0));

    givenRecipe(blueprint);
    givenOutputs(scope, List.of());

    ItemDerivationDto preview = service.deriveForPreview(blueprint.getId(), 3);

    assertThat(preview.amount()).isEqualTo(3);
    assertThat(preview.materials()).hasSize(1);
    assertThat(preview.materials().get(0).requiredQuantity()).isEqualTo(6.0);
    assertThat(preview.materials().get(0).defaultQuality()).isEqualTo("GOOD");
    assertThat(preview.subAssemblies()).hasSize(1);
    assertThat(preview.subAssemblies().get(0).quantity()).isEqualTo(6);
    assertThat(preview.subAssemblies().get(0).gameItem().name()).isEqualTo("Scope");
    assertThat(preview.unresolvedIngredients()).containsExactly("Unknownium");
  }

  @Test
  void buildItemLineSnapshotsOnlyTheTwoChosenOptionsOfAChooseTwoOfThreeRecipe() {
    GameItem legs = gameItem("Legs", GameItemKind.WEAPON);
    Material paneling = material("Segment Paneling", QuantityType.SCU);
    Material liner = material("Insulative Liner", QuantityType.SCU);
    Material covering = material("Panel Covering", QuantityType.SCU);
    Material extra = material("Optional Plating", QuantityType.SCU);
    Blueprint blueprint = chooseTwoOfThreeLegs(legs, paneling, liner, covering, extra);
    givenGameItem(legs);
    givenRecipe(blueprint);

    JobOrderItem built =
        service.buildItemLine(
            new CreateJobOrderItemLineDto(
                null, legs.getId(), blueprint.getId(), 2, List.of(), null, null));

    assertThat(built.getMaterials())
        .extracting(m -> m.getMaterial().getName())
        .containsExactlyInAnyOrder("Segment Paneling", "Insulative Liner");
    assertThat(requirementFor(built, paneling).getRequiredQuantity()).isEqualTo(0.06);
    assertThat(requirementFor(built, liner).getRequiredQuantity()).isEqualTo(0.04);
  }

  @Test
  void deriveForPreviewShowsOnlyTheChosenOptionsAndNoOptionalCost() {
    GameItem legs = gameItem("Legs", GameItemKind.WEAPON);
    Material paneling = material("Segment Paneling", QuantityType.SCU);
    Material liner = material("Insulative Liner", QuantityType.SCU);
    Material covering = material("Panel Covering", QuantityType.SCU);
    Material extra = material("Optional Plating", QuantityType.SCU);
    stubMapper(paneling);
    stubMapper(liner);
    Blueprint blueprint = chooseTwoOfThreeLegs(legs, paneling, liner, covering, extra);
    givenRecipe(blueprint);

    ItemDerivationDto preview = service.deriveForPreview(blueprint.getId(), 1);

    assertThat(preview.materials())
        .extracting(DerivedMaterialDto::requiredQuantity)
        .containsExactly(0.03, 0.02);
  }

  /**
   * The LIVE choose-2-of-3 blueprint {@code BP_CRAFT_thp_light_legs_01_01_01} as the P4K import
   * stores it (three option groups, a craft fills two), plus one optional cost (REQ-P4K-027).
   */
  private static Blueprint chooseTwoOfThreeLegs(
      GameItem output, Material paneling, Material liner, Material covering, Material extra) {
    Blueprint blueprint = blueprint(output);
    blueprint.setRequiredGroupCount(2);
    Material[] materials = {paneling, liner, covering};
    double[] scu = {0.03, 0.02, 0.03};
    for (int i = 0; i < materials.length; i++) {
      blueprint.addIngredient(inGroup(blueprint, resource(materials[i], scu[i], null), i, false));
    }
    blueprint.addIngredient(inGroup(blueprint, resource(extra, 0.01, null), 3, true));
    return blueprint;
  }

  /**
   * Puts a line into a new requirement group of its own.
   *
   * @param blueprint the recipe the group joins
   * @param line the line
   * @param index the group's position
   * @param optional whether the group is an optional cost
   * @return the line
   */
  private static BlueprintIngredient inGroup(
      Blueprint blueprint, BlueprintIngredient line, int index, boolean optional) {
    BlueprintRequirementGroup group = new BlueprintRequirementGroup();
    group.setOrderIndex(index);
    group.setRequiredCount(1);
    group.setOptional(optional);
    blueprint.addRequirementGroup(group);
    line.setRequirementGroup(group);
    return line;
  }

  @Test
  void deriveForPreviewRoundsScuQuantitiesAwayFromFloatingPointNoise() {
    GameItem weapon = gameItem("Longsword", GameItemKind.WEAPON);
    Material iron = material("Iron", QuantityType.SCU);
    stubMapper(iron);
    Blueprint blueprint = blueprint(weapon);
    blueprint.addIngredient(resource(iron, 0.36, null));

    givenRecipe(blueprint);

    ItemDerivationDto preview = service.deriveForPreview(blueprint.getId(), 5);

    assertThat(preview.materials()).hasSize(1);
    assertThat(preview.materials().get(0).requiredQuantity()).isEqualTo(1.8);
  }

  @Test
  void deriveForPreviewBridgesNonCraftableItemIngredientIntoMaterials() {
    GameItem weapon = gameItem("Palisade", GameItemKind.WEAPON);
    GameItem beradomItem = gameItem("Beradom", GameItemKind.GENERIC);
    Material beradomMaterial = material("Beradom", QuantityType.PIECE);
    stubMapper(beradomMaterial);
    Blueprint blueprint = blueprint(weapon);
    blueprint.addIngredient(itemIngredient(beradomItem, 20));

    givenRecipe(blueprint);
    givenOutputs(beradomItem, List.of());
    givenBridge("Beradom", beradomMaterial);

    ItemDerivationDto preview = service.deriveForPreview(blueprint.getId(), 3);

    assertThat(preview.subAssemblies()).isEmpty();
    assertThat(preview.materials()).hasSize(1);
    assertThat(preview.materials().get(0).material().name()).isEqualTo("Beradom");
    assertThat(preview.materials().get(0).requiredQuantity()).isEqualTo(60.0);
    assertThat(preview.materials().get(0).defaultQuality()).isEqualTo("NONE");
  }

  @Test
  void deriveForPreviewKeepsCraftableItemAsSubAssemblyAndDoesNotBridge() {
    GameItem rifle = gameItem("Rifle", GameItemKind.WEAPON);
    GameItem scope = gameItem("Scope", GameItemKind.WEAPON_ATTACHMENT);
    Blueprint blueprint = blueprint(rifle);
    blueprint.addIngredient(itemIngredient(scope, 1));

    givenRecipe(blueprint);
    givenOutputs(scope, List.of(blueprint(scope)));

    ItemDerivationDto preview = service.deriveForPreview(blueprint.getId(), 1);

    assertThat(preview.materials()).isEmpty();
    assertThat(preview.subAssemblies()).hasSize(1);
    assertThat(preview.subAssemblies().get(0).gameItem().name()).isEqualTo("Scope");
  }

  @Test
  void buildItemLineSnapshotsBridgedItemIngredientAsPieceMaterial() {
    GameItem weapon = gameItem("Palisade", GameItemKind.WEAPON);
    Material riccite = material("Riccite", QuantityType.SCU);
    GameItem beradomItem = gameItem("Beradom", GameItemKind.GENERIC);
    Material beradomMaterial = material("Beradom", QuantityType.PIECE);
    Blueprint blueprint = blueprint(weapon);
    blueprint.addIngredient(resource(riccite, 1.5, 0));
    blueprint.addIngredient(itemIngredient(beradomItem, 20));

    givenGameItem(weapon);
    givenRecipe(blueprint);
    givenOutputs(beradomItem, List.of());
    givenBridge("Beradom", beradomMaterial);

    JobOrderItem built =
        service.buildItemLine(
            new CreateJobOrderItemLineDto(
                null, weapon.getId(), blueprint.getId(), 2, List.of(), null, null));

    assertThat(built.getMaterials()).hasSize(2);
    JobOrderItemMaterial ricciteReq = requirementFor(built, riccite);
    assertThat(ricciteReq.getRequiredQuantity()).isEqualTo(3.0);
    JobOrderItemMaterial beradomReq = requirementFor(built, beradomMaterial);
    assertThat(beradomReq.getRequiredQuantity()).isEqualTo(40.0);
    assertThat(beradomReq.getQualityTier().getId()).isEqualTo(QualityTierFixtures.NONE_ID);
  }

  @Test
  void applyItemLineReDerivesMaterialsInPlaceAndKeepsBookedProduction() {
    GameItem weapon = gameItem("Ballista", GameItemKind.WEAPON);
    Material screws = material("Screws", QuantityType.PIECE);
    Material steel = material("Steel", QuantityType.SCU);
    Blueprint corrected = blueprint(weapon);
    corrected.addIngredient(resource(steel, 1.5, null));

    JobOrderItem existing = JobOrderItem.builder().amount(10).build();
    existing.setId(UUID.randomUUID());
    existing.setGameItem(weapon);
    existing.setManufacturedAmount(6);
    existing.setDeliveredAmount(2);
    existing.addMaterial(
        JobOrderItemMaterial.builder()
            .material(screws)
            .requiredQuantity(40.0)
            .qualityTier(QualityTierFixtures.none())
            .build());

    givenGameItem(weapon);
    givenRecipe(corrected);

    service.applyItemLine(
        existing,
        new CreateJobOrderItemLineDto(
            existing.getId(), weapon.getId(), corrected.getId(), 10, List.of(), null, null));

    assertThat(existing.getMaterials()).hasSize(1);
    assertThat(requirementFor(existing, steel).getRequiredQuantity()).isEqualTo(15.0);
    assertThat(existing.getBlueprint()).isSameAs(corrected);
    assertThat(existing.getManufacturedAmount()).isEqualTo(6);
    assertThat(existing.getDeliveredAmount()).isEqualTo(2);
    verify(gameItemRepository, never()).holdAgainstMerge(any());
  }

  @Test
  void buildItemLineRefusesAnItemAMergeRetiredSinceThePlan() {
    GameItem weapon = gameItem("Ballista", GameItemKind.WEAPON);
    Blueprint blueprint = blueprint(weapon);
    givenGameItem(weapon);
    givenRecipe(blueprint);
    when(gameItemRepository.holdAgainstMerge(Set.of(weapon.getId()))).thenReturn(List.of());

    assertThatThrownBy(() ->
            service.buildItemLine(
                new CreateJobOrderItemLineDto(
                    null, weapon.getId(), blueprint.getId(), 1, List.of(), null, null)))
        .isInstanceOf(BusinessConflictException.class)
        .hasMessage("error.inventory.concurrent_scope_changed");
  }

  @Test
  void toItemDtosFlagsLinesWhoseBlueprintNoLongerProducesTheOrderedItem() {
    GameItem cooler = gameItem("Cryo-Star SL", GameItemKind.VEHICLE_ITEM);
    GameItem heatSink = gameItem("HeatSink", GameItemKind.VEHICLE_ITEM);

    JobOrderItem consistent = JobOrderItem.builder().amount(1).build();
    consistent.setId(UUID.randomUUID());
    consistent.setGameItem(cooler);
    consistent.setBlueprint(blueprint(cooler));

    JobOrderItem drifted = JobOrderItem.builder().amount(3).build();
    drifted.setId(UUID.randomUUID());
    drifted.setGameItem(cooler);
    drifted.setBlueprint(blueprint(heatSink));

    JobOrder order = new JobOrder();
    order.setType(JobOrderType.ITEM);
    order.addItem(consistent);
    order.addItem(drifted);

    assertThat(service.toItemDtos(order))
        .extracting(dto -> dto.id() + ":" + dto.blueprintStale())
        .containsExactlyInAnyOrder(consistent.getId() + ":false", drifted.getId() + ":true");
  }

  @Test
  void toItemDtosCarryAComponentsTypeSizeGradeAndClass() {
    GameItem shield = gameItem("FR-66", GameItemKind.VEHICLE_ITEM);
    shield.setWikiType("Shield");
    shield.setSizeClass(1);
    shield.setGrade("A");
    shield.setItemClass(ShipComponentClass.MILITARY);
    GameItem paint = gameItem("Paint", GameItemKind.VEHICLE_ITEM);
    paint.setWikiType("Paints");
    paint.setGrade("A");

    JobOrder order = new JobOrder();
    order.setType(JobOrderType.ITEM);
    for (GameItem item : List.of(shield, paint)) {
      JobOrderItem line = JobOrderItem.builder().amount(1).build();
      line.setId(UUID.randomUUID());
      line.setGameItem(item);
      line.setBlueprint(blueprint(item));
      order.addItem(line);
    }

    assertThat(service.toItemDtos(order))
        .extracting(JobOrderItemDto::gameItem)
        .containsExactlyInAnyOrder(
            new GameItemReferenceDto(
                shield.getId(), "FR-66", "VEHICLE_ITEM", "SHIELD", 1, "A", "MILITARY"),
            new GameItemReferenceDto(paint.getId(), "Paint", "VEHICLE_ITEM"));
  }

  private void givenRecipe(Blueprint recipe) {
    recipeFixtures.put(recipe.getId(), recipe);
    if (recipe.getOutputItem() != null) {
      itemFixtures.put(recipe.getOutputItem().getId(), recipe.getOutputItem());
    }
    for (BlueprintRequirementGroup group : recipe.getRequirementGroups()) {
      if (group.getId() == null) {
        group.setId(UUID.randomUUID());
      }
    }
    for (int index = 0; index < recipe.getIngredients().size(); index++) {
      BlueprintIngredient line = recipe.getIngredients().get(index);
      if (line.getId() == null) {
        line.setId(UUID.randomUUID());
      }
      line.setOrderIndex(index);
      if (line.getMaterial() != null) {
        materialFixtures.put(line.getMaterial().getId(), line.getMaterial());
      }
      if (line.getGameItem() != null) {
        itemFixtures.put(line.getGameItem().getId(), line.getGameItem());
      }
    }
  }

  private void givenGameItem(GameItem item) {
    itemFixtures.put(item.getId(), item);
  }

  private void givenQuality(QualityTier tier) {
    tierFixtures.put(tier.getId(), tier);
  }

  private void givenOutputs(GameItem item, List<Blueprint> recipes) {
    outputFixtures.put(item.getId(), recipes);
  }

  private void givenBridge(String name, Material material) {
    bridgeFixtures.put(name, material);
    materialFixtures.put(material.getId(), material);
  }

  private List<Blueprint> recipes(Iterable<UUID> ids) {
    return ids(ids).stream().map(recipeFixtures::get).filter(Objects::nonNull).toList();
  }

  private static List<UUID> ids(Iterable<UUID> values) {
    List<UUID> result = new ArrayList<>();
    values.forEach(result::add);
    return result;
  }

  private static QualityTierSelection.Tier tierFact(QualityTier tier) {
    return new QualityTierSelection.Tier(
        tier.getId(),
        tier.getCode(),
        tier.getMinQuality(),
        tier.getLabelDe(),
        tier.getLabelEn(),
        tier.getSortOrder(),
        tier.isActive(),
        tier.getVersion());
  }

  private static ItemOrderRecipeFacts.Ingredient ingredientFact(BlueprintIngredient line) {
    return new ItemOrderRecipeFacts.Ingredient(
        line.getId(),
        line.getBlueprint().getId(),
        line.getOrderIndex(),
        line.getKind(),
        line.getRequirementGroup() == null ? null : line.getRequirementGroup().getId(),
        line.getMaterial() == null ? null : line.getMaterial().getId(),
        line.getMaterial() == null ? null : line.getMaterial().getQuantityType(),
        line.getGameItem() == null ? null : line.getGameItem().getId(),
        line.getGameItem() == null ? null : line.getGameItem().getName(),
        line.getWikiNameSnapshot(),
        line.getQuantityScu(),
        line.getQuantityUnits(),
        line.getMinQuality(),
        line.getVersion());
  }

  private List<ItemOrderRecipeFacts.Output> outputFacts(Iterable<UUID> ids) {
    List<ItemOrderRecipeFacts.Output> result = new ArrayList<>();
    for (Blueprint recipe : recipes(ids)) {
      for (BlueprintIngredient line : recipe.getIngredients()) {
        if (line.getGameItem() != null) {
          for (Blueprint output :
              outputFixtures.getOrDefault(line.getGameItem().getId(), List.of())) {
            result.add(
                new ItemOrderRecipeFacts.Output(
                    line.getId(),
                    output.getId(),
                    output.getOutputName(),
                    output.getScwikiKey(),
                    output.getVersion()));
          }
        }
      }
    }
    return result;
  }

  private List<ItemOrderRecipeFacts.MaterialBridge> bridgeFacts(Iterable<UUID> ids) {
    List<ItemOrderRecipeFacts.MaterialBridge> result = new ArrayList<>();
    for (Blueprint recipe : recipes(ids)) {
      for (BlueprintIngredient line : recipe.getIngredients()) {
        if (line.getGameItem() != null) {
          String name =
              line.getGameItem().getName() != null
                  ? line.getGameItem().getName()
                  : line.getWikiNameSnapshot();
          Material material = bridgeFixtures.get(name);
          if (material != null) {
            result.add(
                new ItemOrderRecipeFacts.MaterialBridge(
                    line.getId(),
                    material.getId(),
                    material.getQuantityType(),
                    material.getVersion()));
          }
        }
      }
    }
    return result;
  }

  private void stubMapper(Material material) {
    lenient()
        .when(materialMapper.toDto(material))
        .thenReturn(
            new MaterialDto(
                material.getId(),
                material.getName(),
                null,
                material.getQuantityType().name(),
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
                null));
  }

  private JobOrderItem itemLine(Material material, double quantity, QualityTier quality) {
    JobOrderItem item = JobOrderItem.builder().amount(1).build();
    item.addMaterial(
        JobOrderItemMaterial.builder()
            .material(material)
            .requiredQuantity(quantity)
            .qualityTier(quality)
            .build());
    return item;
  }

  private static JobOrderItemMaterial requirementFor(JobOrderItem item, Material material) {
    return item.getMaterials().stream()
        .filter(m -> m.getMaterial().getId().equals(material.getId()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no requirement for material " + material.getName()));
  }

  private static GameItem gameItem(String name, GameItemKind kind) {
    GameItem item = new GameItem();
    item.setId(UUID.randomUUID());
    item.setName(name);
    item.setKind(kind);
    return item;
  }

  private static Material material(String name, QuantityType quantityType) {
    Material material = new Material();
    material.setId(UUID.randomUUID());
    material.setName(name);
    material.setQuantityType(quantityType);
    return material;
  }

  private static Blueprint blueprint(GameItem output) {
    Blueprint blueprint = new Blueprint();
    blueprint.setId(UUID.randomUUID());
    blueprint.setOutputItem(output);
    blueprint.setOutputName(output.getName());
    blueprint.setScwikiKey(output.getName().toLowerCase());
    return blueprint;
  }

  private static BlueprintIngredient resource(
      Material material, double quantityScu, Integer minQuality) {
    BlueprintIngredient ingredient = new BlueprintIngredient();
    ingredient.setKind(BlueprintIngredientKind.RESOURCE);
    ingredient.setMaterial(material);
    ingredient.setQuantityScu(quantityScu);
    ingredient.setMinQuality(minQuality);
    return ingredient;
  }

  private static BlueprintIngredient unresolvedResource(double quantityScu) {
    BlueprintIngredient ingredient = new BlueprintIngredient();
    ingredient.setKind(BlueprintIngredientKind.RESOURCE);
    ingredient.setQuantityScu(quantityScu);
    ingredient.setWikiNameSnapshot("Unknownium");
    return ingredient;
  }

  private static BlueprintIngredient itemIngredient(GameItem gameItem, int quantityUnits) {
    BlueprintIngredient ingredient = new BlueprintIngredient();
    ingredient.setKind(BlueprintIngredientKind.ITEM);
    ingredient.setGameItem(gameItem);
    ingredient.setQuantityUnits(quantityUnits);
    return ingredient;
  }
}
