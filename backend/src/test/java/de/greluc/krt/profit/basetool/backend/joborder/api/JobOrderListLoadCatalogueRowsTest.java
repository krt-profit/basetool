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

import static de.greluc.krt.profit.basetool.backend.support.StatementCounter.preparedBy;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QualityTier;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QualityTierRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.hibernate.Hibernate;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * Verifies that the job-order list loads fetch an order's lines but none of the game items,
 * blueprints and materials the lines reference, and that reading those rows costs one batched
 * statement per type (REQ-DATA-003).
 */
@SpringBootTest
@Transactional
class JobOrderListLoadCatalogueRowsTest {

  private static final UUID NO_CALLER = new UUID(0L, 0L);

  private static final List<JobOrderStatus> ACTIVE =
      List.of(JobOrderStatus.OPEN, JobOrderStatus.IN_PROGRESS);

  @Autowired private JobOrderRepository jobOrderRepository;
  @Autowired private SquadronRepository squadronRepository;
  @Autowired private MaterialRepository materialRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private BlueprintRepository blueprintRepository;
  @Autowired private QualityTierRepository qualityTierRepository;
  @PersistenceContext private EntityManager entityManager;

  /** The seeded rows, by id. */
  private Fixture fixture;

  /**
   * One seeded responsible and requesting org unit with an {@code ITEM} and a {@code MATERIAL}
   * order on it.
   *
   * @param unit the org unit both orders belong to
   * @param itemOrder the {@code ITEM} order, two lines on two game items and two blueprints
   * @param materialOrder the {@code MATERIAL} order, two lines on the item order's two materials
   * @param gameItems the game items of the item lines
   * @param blueprints the blueprints of the item lines
   * @param materials the materials of both orders' lines
   */
  private record Fixture(
      UUID unit,
      UUID itemOrder,
      UUID materialOrder,
      Set<UUID> gameItems,
      Set<UUID> blueprints,
      Set<UUID> materials) {}

  /** The job-order list loads that fetch both kinds' lines. */
  @RequiredArgsConstructor
  private enum ListLoad {
    ALL_ACTIVE((repository, f) -> repository.findAllActiveWithMaterials()),
    READABLE_ACTIVE((repository, f) ->
        repository.findReadableActiveWithMaterials(false, f.unit(), Set.of(f.unit()), NO_CALLER)),
    EXCHANGE_DEMAND(
        (repository, f) -> repository.findOpenForExchangeDemand(ACTIVE, Set.of(f.unit()))),
    REQUESTED_BY((repository, f) -> repository.findRequestedBy(ACTIVE, Set.of(f.unit()))),
    BY_IDS((repository, f) ->
        repository.findAllWithMaterialRequirements(Set.of(f.itemOrder(), f.materialOrder()))),
    SCOPED_DEMAND((repository, f) ->
        repository.findScopedOrdersWithMaterialRequirements(
            ACTIVE, false, f.unit(), Set.of(f.unit()), NO_CALLER));

    /** Runs the load for the seeded fixture. */
    private final BiFunction<JobOrderRepository, Fixture, List<JobOrder>> load;
  }

  /** Seeds both orders and clears the persistence context, so a load starts from the database. */
  @BeforeEach
  void seed() {
    String tag = UUID.randomUUID().toString().substring(0, 8);
    OrgUnit unit =
        OrgUnitFixtures.persistedSquadron(
            squadronRepository, "Catalogue-Rows-" + tag, "CR" + tag, null);
    QualityTier none = qualityTierRepository.findByCode("NONE").orElseThrow();
    Material first = newMaterial("CatalogueRowsMatA-" + tag);
    Material second = newMaterial("CatalogueRowsMatB-" + tag);
    GameItem helmet = newGameItem("CatalogueRowsHelmet-" + tag);
    GameItem armor = newGameItem("CatalogueRowsArmor-" + tag);
    Blueprint helmetPrint = newBlueprint("CatalogueRowsHelmetOutput-" + tag);
    Blueprint armorPrint = newBlueprint("CatalogueRowsArmorOutput-" + tag);

    JobOrder itemOrder = newOrder(unit, JobOrderType.ITEM);
    itemOrder.addItem(newItemLine(helmet, helmetPrint, first, none));
    itemOrder.addItem(newItemLine(armor, armorPrint, second, none));
    UUID itemOrderId = jobOrderRepository.saveAndFlush(itemOrder).getId();
    JobOrder materialOrder = newOrder(unit, JobOrderType.MATERIAL);
    materialOrder.addMaterial(
        JobOrderMaterial.builder().material(first).qualityTier(none).amount(10.0).build());
    materialOrder.addMaterial(
        JobOrderMaterial.builder().material(second).qualityTier(none).amount(5.0).build());
    UUID materialOrderId = jobOrderRepository.saveAndFlush(materialOrder).getId();

    fixture =
        new Fixture(
            unit.getId(),
            itemOrderId,
            materialOrderId,
            Set.of(helmet.getId(), armor.getId()),
            Set.of(helmetPrint.getId(), armorPrint.getId()),
            Set.of(first.getId(), second.getId()));
    entityManager.clear();
  }

  /**
   * Each load fetches both orders' lines, while the game items, blueprints and materials they
   * reference stay uninitialised proxies whose ids are readable without a load.
   *
   * @param listLoad the load under test
   */
  @ParameterizedTest
  @EnumSource(ListLoad.class)
  void loadFetchesTheLinesButNoCatalogueRow(ListLoad listLoad) {
    List<JobOrder> loaded = load(listLoad);

    JobOrder itemOrder = single(loaded, fixture.itemOrder());
    assertThat(Hibernate.isInitialized(itemOrder.getItems())).isTrue();
    assertThat(itemOrder.getItems())
        .allSatisfy(line -> assertThat(Hibernate.isInitialized(line.getMaterials())).isTrue());
    assertThat(itemOrder.getItems().stream().map(line -> line.getGameItem().getId()))
        .containsExactlyInAnyOrderElementsOf(fixture.gameItems());
    assertThat(itemOrder.getItems().stream().map(line -> line.getBlueprint().getId()))
        .containsExactlyInAnyOrderElementsOf(fixture.blueprints());
    assertThat(itemMaterials(itemOrder).map(Material::getId))
        .containsExactlyInAnyOrderElementsOf(fixture.materials());
    assertThat(itemOrder.getItems())
        .allSatisfy(line -> {
          assertThat(Hibernate.isInitialized(line.getGameItem())).isFalse();
          assertThat(Hibernate.isInitialized(line.getBlueprint())).isFalse();
        });
    assertThat(itemMaterials(itemOrder))
        .allSatisfy(material -> assertThat(Hibernate.isInitialized(material)).isFalse());

    JobOrder materialOrder = single(loaded, fixture.materialOrder());
    assertThat(Hibernate.isInitialized(materialOrder.getMaterials())).isTrue();
    assertThat(materialOrder.getMaterials().stream().map(line -> line.getMaterial().getId()))
        .containsExactlyInAnyOrderElementsOf(fixture.materials());
    assertThat(materialOrder.getMaterials())
        .allSatisfy(line -> assertThat(Hibernate.isInitialized(line.getMaterial())).isFalse());
  }

  /**
   * Reading the catalogue rows of every line after a load costs one statement for all game items,
   * one for all blueprints and one for all materials, not one per line.
   *
   * @throws Exception when a measured read fails
   */
  @Test
  void readingTheCatalogueRowsCostsOneStatementPerType() throws Exception {
    List<JobOrder> loaded = load(ListLoad.EXCHANGE_DEMAND);
    JobOrder itemOrder = single(loaded, fixture.itemOrder());
    JobOrder materialOrder = single(loaded, fixture.materialOrder());
    Set<String> names = new HashSet<>();

    long gameItemStatements =
        preparedBy(() -> itemOrder.getItems().forEach(l -> names.add(l.getGameItem().getName())));
    long blueprintStatements =
        preparedBy(
            () -> itemOrder.getItems().forEach(l -> names.add(l.getBlueprint().getOutputName())));
    long materialStatements =
        preparedBy(() -> {
          itemMaterials(itemOrder).forEach(m -> names.add(m.getName()));
          materialOrder.getMaterials().forEach(l -> names.add(l.getMaterial().getName()));
        });

    assertThat(gameItemStatements).isEqualTo(1);
    assertThat(blueprintStatements).isEqualTo(1);
    assertThat(materialStatements).isEqualTo(1);
    assertThat(names).hasSize(6);
  }

  /**
   * Runs a load and keeps only the fixture's orders, since other tests leave orders behind.
   *
   * @param listLoad the load to run
   * @return the fixture's orders among the loaded ones
   */
  private List<JobOrder> load(ListLoad listLoad) {
    Set<UUID> mine = Set.of(fixture.itemOrder(), fixture.materialOrder());
    return listLoad.load.apply(jobOrderRepository, fixture).stream()
        .filter(order -> mine.contains(order.getId()))
        .toList();
  }

  /**
   * Streams the materials of an {@code ITEM} order's derived item-line requirements.
   *
   * @param itemOrder the loaded item order
   * @return the referenced materials, one per requirement row
   */
  private static Stream<Material> itemMaterials(@NotNull JobOrder itemOrder) {
    return itemOrder.getItems().stream()
        .flatMap(line -> line.getMaterials().stream())
        .map(JobOrderItemMaterial::getMaterial);
  }

  /**
   * Returns the one loaded order with the given id.
   *
   * @param loaded the fixture's loaded orders
   * @param id the order to find
   * @return the order, which must occur exactly once
   */
  private static JobOrder single(List<JobOrder> loaded, UUID id) {
    List<JobOrder> matches = loaded.stream().filter(order -> order.getId().equals(id)).toList();
    assertThat(matches).hasSize(1);
    return matches.getFirst();
  }

  /**
   * Builds an {@code OPEN} stock order of the given kind on the unit.
   *
   * @param unit the responsible and requesting org unit
   * @param type the order kind
   * @return the unsaved order
   */
  private static JobOrder newOrder(OrgUnit unit, JobOrderType type) {
    return JobOrder.builder()
        .responsibleOrgUnit(unit)
        .requestingOrgUnit(unit)
        .handle("catalogue-rows")
        .status(JobOrderStatus.OPEN)
        .type(type)
        .build();
  }

  /**
   * Builds an item line for one unit of the game item, with one derived material requirement.
   *
   * @param gameItem the requested item
   * @param blueprint the recipe
   * @param material the derived material
   * @param tier the requirement's quality tier
   * @return the unattached line
   */
  private static JobOrderItem newItemLine(
      GameItem gameItem, Blueprint blueprint, Material material, QualityTier tier) {
    JobOrderItem line =
        JobOrderItem.builder().gameItem(gameItem).blueprint(blueprint).amount(1).build();
    line.addMaterial(
        JobOrderItemMaterial.builder()
            .material(material)
            .requiredQuantity(1.0)
            .qualityTier(tier)
            .build());
    return line;
  }

  /**
   * Persists a raw material.
   *
   * @param name the unique material name
   * @return the persisted material
   */
  private Material newMaterial(String name) {
    Material material = new Material();
    material.setName(name);
    material.setType(MaterialType.RAW);
    return materialRepository.save(material);
  }

  /**
   * Persists a game item with a name only.
   *
   * @param name the unique item name
   * @return the persisted game item
   */
  private GameItem newGameItem(String name) {
    GameItem gameItem = new GameItem();
    gameItem.setName(name);
    return gameItemRepository.save(gameItem);
  }

  /**
   * Persists a blueprint with its mandatory wiki id and an output name.
   *
   * @param outputName the name of the item the blueprint makes
   * @return the persisted blueprint
   */
  private Blueprint newBlueprint(String outputName) {
    Blueprint blueprint = new Blueprint();
    blueprint.setScwikiUuid(UUID.randomUUID());
    blueprint.setOutputName(outputName);
    return blueprintRepository.save(blueprint);
  }
}
