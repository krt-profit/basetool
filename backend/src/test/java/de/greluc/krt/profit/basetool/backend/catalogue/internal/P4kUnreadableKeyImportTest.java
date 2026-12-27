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
import static org.junit.jupiter.params.provider.Arguments.arguments;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStat;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponAmmunitionRole;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.assertj.core.groups.Tuple;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.StringNode;

/**
 * A row whose key cannot be read takes nothing away: what the import stored from it stays, its
 * dataset counts as not fully readable, and a preview and an APPLY report it; an attribute whose
 * own cell cannot be read stays and is reported as well (REQ-P4K-003).
 */
@SpringBootTest
@Transactional
class P4kUnreadableKeyImportTest {

  /** The fixture's SMG with two fire modes. */
  private static final UUID SMG = UUID.fromString("00335844-8889-4c40-b4c5-e4d8496838cf");

  private static final UUID PLANET = UUID.fromString("0f000000-0000-4000-8000-00000000b001");
  private static final UUID ORES = UUID.fromString("0f000000-0000-4000-8000-00000000b002");
  private static final UUID METAL = UUID.fromString("0f000000-0000-4000-8000-00000000b003");

  /** The fixture's Borase, a commodity. */
  private static final UUID BORASE = UUID.fromString("001c7bc6-2bb6-4f66-a8ef-a1c63e80ffc5");

  private static final String DURABILITY = "configurations.durability";
  private static final String COMBAT_BASES = "projections.weaponCombatBases";
  private static final String OWNER = "ownerGuid";
  private static final String GUID = "guid";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private GameItemStatRepository statRepository;
  @Autowired private GameItemWeaponModeRepository modeRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ShipTypeLoadoutPortRepository loadoutPortRepository;
  @Autowired private StarmapObjectRepository starmapObjectRepository;
  @Autowired private MaterialCategoryRepository categoryRepository;
  @Autowired private BlueprintRepository blueprintRepository;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anItemsStatStays_whenTheOwnerOfItsRowCannotBeRead() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "AllStop");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    hideKey(root, DURABILITY, OWNER, P4kTestCatalogues.SHIELD);

    assertReported(root, P4kKind.ITEM, DURABILITY, OWNER);

    assertThat(statRepository.findByGameItemId(shield.getId()))
        .extracting(GameItemStat::getProperty)
        .contains(BlueprintStatProperty.HEALTH_MAX_HEALTH);
  }

  @Test
  void aWeaponsFireModesStay_whenTheOwnerOfOneCannotBeRead() {
    GameItem smg = item(SMG, "Karna SMG");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    hideKey(root, COMBAT_BASES, OWNER, SMG);

    assertReported(root, P4kKind.ITEM, COMBAT_BASES, OWNER);

    assertThat(modeRepository.findByGameItemIdOrderByPosition(smg.getId()))
        .extracting(GameItemWeaponMode::getModeIndex)
        .containsExactly(0, 1);
  }

  @Test
  void anItemsP4kAttributesStay_whenTheKeyOfItsDefinitionCannotBeRead() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "AllStop");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    assertThat(shield.getP4kType()).isNotNull();
    P4kItemValues before = P4kItemValues.of(shield);
    ObjectNode root = P4kTestCatalogues.tree();
    hideKey(root, P4kReducedRecords.ITEM_DEFINITIONS, GUID, P4kTestCatalogues.SHIELD);

    assertReported(root, P4kKind.ITEM, P4kReducedRecords.ITEM_DEFINITIONS, GUID);

    assertThat(before.name()).isNotNull();
    assertThat(P4kItemValues.of(shield)).isEqualTo(before);
  }

  @Test
  void anItemsP4kAttributesStay_whenItsDefinitionDoesNotTellItsComponents() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "AllStop");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    final P4kItemValues before = P4kItemValues.of(shield);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.row(
            root, P4kReducedRecords.ITEM_DEFINITIONS, GUID, P4kTestCatalogues.SHIELD.toString())
        .remove("components");

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(before.name()).isNotNull();
    assertThat(P4kItemValues.of(shield)).isEqualTo(before);
  }

  @Test
  void theRolesOfAWeaponsAmmunitionStay_whenASelectionDoesNotTellItsAction() {
    GameItem smg = item(SMG, "Karna SMG");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    final List<WeaponAmmunitionRole> before = ammunitionRoles(smg);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.row(root, "projections.weaponProjectileAmmoSelections", OWNER, SMG.toString())
        .remove("actionSourceValueOrdinal");

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(before).isNotEmpty().doesNotContainNull();
    assertThat(ammunitionRoles(smg)).isEqualTo(before);
  }

  @NotNull
  private List<WeaponAmmunitionRole> ammunitionRoles(@NotNull GameItem item) {
    return modeRepository.findByGameItemIdOrderByPosition(item.getId()).stream()
        .map(GameItemWeaponMode::getAmmunitionRole)
        .toList();
  }

  @Test
  void anItemsP4kAttributeStays_andIsReported_whenItsCellCannotBeRead() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "AllStop");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    final P4kItemValues before = P4kItemValues.of(shield);
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode attachment = P4kReducedRecords.attachment(root, P4kTestCatalogues.SHIELD);
    attachment.set("itemSubtype", P4kCells.withState("unreadable"));
    attachment.set("size", P4kCells.withState("unreadable"));

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), false).runId();

    P4kItemValues after = P4kItemValues.of(shield);
    assertThat(before.subType()).isNotNull();
    assertThat(before.size()).isNotNull();
    assertThat(after.subType()).isEqualTo(before.subType());
    assertThat(after.size()).isEqualTo(before.size());
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> P4kTestCatalogues.SHIELD.equals(change.getGuid()))
        .extracting(P4kImportChange::getFieldName, P4kImportChange::getNewValue)
        .contains(tuple("subType", "unreadable"), tuple("size", "unreadable"));
  }

  @Test
  void anItemIsNotSweptAway_whenTheKeyOfARowCannotBeRead() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "AllStop");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    hideKey(root, P4kReducedRecords.ITEMS, GUID, P4kTestCatalogues.SHIELD);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), false, true).runId();

    assertThat(shield.getP4kDeletedAt()).isNull();
    assertThat(unreadKeys(P4kImportRuns.report(changeRepository, runId), P4kKind.ITEM))
        .contains(tuple(P4kReducedRecords.ITEMS, GUID, "1"));
  }

  @Test
  void aShipsPortTreeStays_whenTheOwnerOfItsLoadoutCannotBeRead() {
    assertPortTreeStays("entityGuid", P4kCells.withState("unreadable"));
  }

  @Test
  void aShipsPortTreeStays_whenTheOwnerOfItsLoadoutIsNoGuid() {
    assertPortTreeStays("entityGuid", StringNode.valueOf("Aurora"));
  }

  @Test
  void aShipsPortTreeStays_whenNobodyKnowsTheKindOfItsLoadout() {
    assertPortTreeStays("entityKind", StringNode.valueOf("station"));
  }

  @ParameterizedTest
  @MethodSource("unusablePortValues")
  void aShipsPortTreeStaysWithoutItsOrigins_whenAValueOfAPortCannotBeUsed(
      @NotNull String field, @NotNull String value) {
    ShipType titan = storedTitan();
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    final long ports = ports(titan);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.addPort(P4kReducedRecords.loadout(root, P4kTestCatalogues.PLAYER_SHIP), "krt")
        .set(field, JsonMapper.shared().readTree(value));

    P4kImportResultDto result = runs.apply(P4kTestCatalogues.bytes(root), true);

    assertThat(P4kImportRuns.report(changeRepository, result.runId()))
        .filteredOn(change -> ("ports." + field).equals(change.getFieldName()))
        .singleElement()
        .extracting(P4kImportChange::getKind, P4kImportChange::getNewValue)
        .containsExactly(P4kKind.SHIP, "unreadable");
    assertThat(ports).isPositive();
    assertThat(ports(titan)).isEqualTo(ports);
    assertThat(attestedPorts(titan)).isZero();

    runs.apply(P4kTestCatalogues.fixtureBytes(), true);

    assertThat(ports(titan)).isEqualTo(ports);
    assertThat(attestedPorts(titan)).isEqualTo(ports);
  }

  @NotNull
  private static Stream<Arguments> unusablePortValues() {
    return Stream.of(
        arguments("itemGuid", "\"Aurora\""),
        arguments("minSize", "\"big\""),
        arguments("types", "5"),
        arguments("flags", "[5]"),
        arguments("displayNameKey", "\"Weapon Slot\""),
        arguments("name", '"' + "x".repeat(256) + '"'));
  }

  private long attestedPorts(@NotNull ShipType ship) {
    entityManager.flush();
    entityManager.clear();
    return loadoutPortRepository.findAll().stream()
        .filter(port -> ship.getId().equals(port.getShipTypeId()))
        .filter(port -> port.getP4kValueOrigin() != null)
        .count();
  }

  @NotNull
  private ShipType storedTitan() {
    ShipType titan = new ShipType();
    titan.setName("Avenger Titan");
    titan.setClassName("AEGS_Avenger_Titan");
    return shipTypeRepository.save(titan);
  }

  private void assertPortTreeStays(@NotNull String key, @NotNull JsonNode value) {
    ShipType titan = storedTitan();
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    final long ports = ports(titan);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.loadout(root, P4kTestCatalogues.PLAYER_SHIP).set(key, value);

    assertReported(root, P4kKind.SHIP, P4kReducedRecords.LOADOUTS, key);

    assertThat(ports).isPositive();
    assertThat(ports(titan)).isEqualTo(ports);
  }

  @Test
  void aStarmapObjectKeepsItsPlace_whenTheKeyOfItsPlacementCannotBeRead() {
    ObjectNode root =
        P4kStarmapFixtures.catalogue(
            P4kStarmapFixtures.object(PLANET, "Planet", "Krt Hurston", null));
    runs.apply(P4kTestCatalogues.bytes(root), false);
    StarmapObject before = planet();
    assertThat(before.hasPosition()).isTrue();
    hideKey(root, P4kReducedRecords.STARMAP_PLACEMENTS, "objectGuid", PLANET);

    assertReported(
        root, P4kKind.STARMAP_OBJECT, P4kReducedRecords.STARMAP_PLACEMENTS, "objectGuid");

    assertThat(planet().hasPosition()).isTrue();
    assertThat(planet().getStarSystem()).isEqualTo(before.getStarSystem());
  }

  @Test
  void aResourceGroupKeepsItsParent_whenTheKeyOfTheParentRowCannotBeRead() {
    ObjectNode root = groups();
    runs.apply(P4kTestCatalogues.bytes(root), false);
    hideKey(root, P4kReducedRecords.RESOURCE_GROUP_PARENTS, GUID, ORES);

    assertReported(root, P4kKind.RESOURCE_GROUP, P4kReducedRecords.RESOURCE_GROUP_PARENTS, GUID);

    assertThat(categoryRepository.findByP4kUuid(ORES).orElseThrow().getParent())
        .isEqualTo(categoryRepository.findByP4kUuid(METAL).orElseThrow());
  }

  @Test
  void aResourceGroupKeepsItsParent_andReportsIt_whenTheParentCannotBeRead() {
    ObjectNode root = groups();
    runs.apply(P4kTestCatalogues.bytes(root), false);
    P4kReducedRecords.resourceGroupParent(root, ORES)
        .set("parent", P4kCells.withState("unreadable"));

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), false).runId();

    assertThat(categoryRepository.findByP4kUuid(ORES).orElseThrow().getParent())
        .isEqualTo(categoryRepository.findByP4kUuid(METAL).orElseThrow());
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> ORES.equals(change.getGuid()))
        .extracting(P4kImportChange::getFieldName, P4kImportChange::getNewValue)
        .contains(tuple(P4kReportColumns.PARENT_ID, "unreadable"));
  }

  @Test
  void twoBlueprintsKeepTheirValues_whenBothStateTheSameRecordNumber() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), true);
    final List<Tuple> before = storedBlueprints();
    ObjectNode root = P4kTestCatalogues.tree();
    ArrayNode rows = P4kReducedRecords.rows(root, P4kReducedRecords.BLUEPRINTS);
    ((ObjectNode) rows.get(1)).set("recordIndex", rows.get(0).get("recordIndex"));

    assertReported(root, P4kKind.BLUEPRINT, P4kReducedRecords.BLUEPRINTS, "recordIndex", "2");

    assertThat(before).hasSizeGreaterThan(1);
    assertThat(storedBlueprints()).isEqualTo(before);
  }

  @NotNull
  private List<Tuple> storedBlueprints() {
    entityManager.flush();
    entityManager.clear();
    return blueprintRepository.findAll().stream()
        .sorted(Comparator.comparing(Blueprint::getScwikiKey))
        .map(row ->
            tuple(
                row.getP4kUuid(),
                row.getOutputName(),
                row.getProducedItemGuid(),
                row.getCategoryUuid(),
                row.getCraftTimeSeconds(),
                row.getIngredients().size(),
                row.getP4kDeletedAt()))
        .toList();
  }

  /**
   * Previews and applies a catalogue and checks that both report the one row without a key.
   *
   * @param root the catalogue tree
   * @param kind the kind the dataset belongs to
   * @param dataset the dataset path
   * @param field the key field
   */
  private void assertReported(
      @NotNull ObjectNode root,
      @NotNull P4kKind kind,
      @NotNull String dataset,
      @NotNull String field) {
    assertReported(root, kind, dataset, field, "1");
  }

  /**
   * Previews and applies a catalogue and checks that both report the rows whose key is unusable.
   *
   * @param root the catalogue tree
   * @param kind the kind the dataset belongs to
   * @param dataset the dataset path
   * @param field the key field
   * @param rows how many rows
   */
  private void assertReported(
      @NotNull ObjectNode root,
      @NotNull P4kKind kind,
      @NotNull String dataset,
      @NotNull String field,
      @NotNull String rows) {
    byte[] catalogue = P4kTestCatalogues.bytes(root);

    assertThat(unreadKeys(runs.previewWithReport(catalogue).changes(), kind))
        .containsExactly(tuple(dataset, field, rows));
    UUID runId = runs.apply(catalogue, false, true).runId();

    assertThat(unreadKeys(P4kImportRuns.report(changeRepository, runId), kind))
        .containsExactly(tuple(dataset, field, rows));
    entityManager.flush();
  }

  @NotNull
  private static List<Tuple> unreadKeys(
      @NotNull List<P4kImportChange> changes, @NotNull P4kKind kind) {
    return changes.stream()
        .filter(change -> change.getKind() == kind)
        .filter(change -> change.getGuid() == null)
        .filter(change -> "unreadable".equals(change.getNewValue()))
        .map(change -> tuple(change.getClassName(), change.getFieldName(), change.getOldValue()))
        .toList();
  }

  /**
   * Makes the key of the first row that holds a GUID unreadable.
   *
   * @param root the catalogue tree
   * @param path the dataset path
   * @param field the key field
   * @param guid the GUID
   */
  private static void hideKey(
      @NotNull ObjectNode root, @NotNull String path, @NotNull String field, @NotNull UUID guid) {
    P4kReducedRecords.row(root, path, field, guid.toString())
        .set(field, P4kCells.withState("unreadable"));
  }

  /**
   * Builds a catalogue with a commodity of a group below another one.
   *
   * @return the catalogue tree
   */
  @NotNull
  private static ObjectNode groups() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kCommodityFixtures.resourceGroup(root, METAL, "KrtMetal", "Krt Metal", null, null);
    P4kCommodityFixtures.resourceGroup(root, ORES, "KrtOres", "Krt Ores", null, METAL);
    P4kReducedRecords.commodityPresentation(root, BORASE).put("typeGuid", ORES.toString());
    return root;
  }

  @NotNull
  private StarmapObject planet() {
    entityManager.flush();
    entityManager.clear();
    return starmapObjectRepository.findByP4kUuid(PLANET).orElseThrow();
  }

  private long ports(@NotNull ShipType ship) {
    entityManager.flush();
    entityManager.clear();
    return loadoutPortRepository.findAll().stream()
        .filter(port -> ship.getId().equals(port.getShipTypeId()))
        .count();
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
