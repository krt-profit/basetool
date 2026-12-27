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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoGridValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemValuesReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PilotControlValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.UnstatedDrawValues;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * The P4K import stores what the catalogue states about the factory parts of player ships that are
 * no item, and nothing about any other part (REQ-P4K-123).
 */
@SpringBootTest
@Transactional
class P4kFactoryPartImportTest {

  /** The cooler the Titan's left cooler port holds, which the fixture defines. */
  private static final UUID BRACER = UUID.fromString("4ec3037b-4b6f-4837-b00d-cd9b4836a82a");

  /** The gimbal mount on the Titan's nose, which the fixture mounts without defining it. */
  private static final UUID GIMBAL = UUID.fromString("ea49d194-0c0b-43e1-82fb-d72f35c1af05");

  /** The gatling on the gimbal mount, which the fixture mounts without defining it. */
  private static final UUID GATLING = UUID.fromString("df89e9ca-8a11-477c-8abd-f4837a277dbe");

  /** The player ship of the reduced fixture. */
  private static final UUID REDUCED_PLAYER_SHIP =
      UUID.fromString("41ff82e7-ce4e-4dbc-ad7c-7ef52fbe569c");

  /** A laser cannon of the reduced fixture. */
  private static final UUID CANNON = UUID.fromString("00ab31a0-7de2-44f7-a567-7ff88fdbad49");

  /** A salvage head of the reduced fixture. */
  private static final UUID SALVAGE_HEAD = UUID.fromString("f8aabcb1-83b9-4b08-8846-acc77082cd4d");

  private static final String RESOURCES = "configurations.resourceComponents";
  private static final String TURRETS = "configurations.turretHealth";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private GameItemRepository items;
  @Autowired private LoadoutFactoryPartRepository parts;
  @Autowired private LoadoutItemValuesReader values;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anApply_storesTheDefinedAndTheUndefinedPartsOfAPlayerShip() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kValueRows.grid(root, BRACER, P4kCells.number(12), P4kCells.cell("false"));

    apply(root);

    assertThat(parts.findAll())
        .extracting(LoadoutFactoryPartRow::getItemGuid)
        .containsExactlyInAnyOrder(BRACER, GIMBAL, GATLING);
    LoadoutFactoryPartRow cooler = row(BRACER);
    assertThat(cooler.isDefined()).isTrue();
    assertThat(cooler.getType()).isEqualTo("Cooler");
    assertThat(cooler.getSize()).isEqualTo(1);
    assertThat(cooler.getP4kValueOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    LoadoutItemValues stated = cooler.getPartValues();
    assertThat(stated.cargoGrid()).isEqualTo(new CargoGridValues(12.0, false, null));
    assertThat(stated.output()).isNotNull();
    assertThat(stated.output().coolant()).isPositive();
    assertThat(stated.facts()).containsKey(GameItemFact.POWER_CONSUMPTION_SEGMENTS);
    LoadoutFactoryPartRow gimbal = row(GIMBAL);
    assertThat(gimbal.isDefined()).isFalse();
    assertThat(gimbal.getType()).isNull();
    assertThat(gimbal.getPartValues()).isEqualTo(LoadoutItemValues.NONE);
  }

  @Test
  void thePartsAnItemOfAShipSlotBrings_areStored_downToTheLast() {
    UUID gun = UUID.randomUUID();
    UUID barrel = UUID.randomUUID();
    UUID undefined = UUID.randomUUID();
    ObjectNode root = P4kTestCatalogues.tree();
    P4kItemsWithParts.playerItem(root, gun, "WeaponGun", 4);
    P4kItemsWithParts.part(root, barrel, "WeaponAttachment");
    P4kItemsWithParts.mounting(root, gun, List.of(barrel, undefined));

    runs.apply(P4kTestCatalogues.bytes(root), true);
    entityManager.clear();

    assertThat(row(barrel).getType()).isEqualTo("WeaponAttachment");
    assertThat(row(undefined).isDefined()).isFalse();
  }

  @Test
  void thePartsOfAnItemNoShipSlotTakes_andOfOneTheBasetoolDoesNotHold_haveNoRow() {
    UUID armour = UUID.randomUUID();
    UUID unheldGun = UUID.randomUUID();
    UUID pocket = UUID.randomUUID();
    UUID barrel = UUID.randomUUID();
    ObjectNode root = P4kTestCatalogues.tree();
    P4kItemsWithParts.playerItem(root, armour, "Char_Armor_Arms", 1);
    P4kItemsWithParts.part(root, unheldGun, "WeaponGun");
    P4kItemsWithParts.part(root, pocket, "WeaponAttachment");
    P4kItemsWithParts.part(root, barrel, "WeaponAttachment");
    P4kItemsWithParts.mounting(root, armour, List.of(pocket));
    P4kItemsWithParts.mounting(root, unheldGun, List.of(barrel));

    runs.apply(P4kTestCatalogues.bytes(root), true);

    assertThat(parts.findAll())
        .extracting(LoadoutFactoryPartRow::getItemGuid)
        .contains(GIMBAL)
        .doesNotContain(pocket, barrel);
  }

  @Test
  void theValuesOfAPart_areThoseItWouldHaveAsAnItem() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    List<ObjectNode> ports = slotsOf(P4kReducedRecords.loadout(root, REDUCED_PLAYER_SHIP));
    ports.getFirst().put("itemGuid", CANNON.toString());
    ports.getLast().put("itemGuid", SALVAGE_HEAD.toString());
    P4kReducedRecords.rows(root, "configurations.explosives").add(P4kValueRows.missile(CANNON));
    P4kReducedRecords.rows(root, RESOURCES).add(P4kValueRows.generator(CANNON));
    P4kReducedRecords.rows(root, RESOURCES).add(P4kValueRows.idleConsumer(SALVAGE_HEAD));
    P4kReducedRecords.rows(root, TURRETS).add(P4kValueRows.turret(CANNON, P4kCells.cell("false")));
    P4kReducedRecords.rows(root, "configurations.ifcs").add(P4kValueRows.controller(SALVAGE_HEAD));
    P4kValueRows.grid(root, SALVAGE_HEAD, P4kCells.number(46), P4kCells.cell("false"));

    apply(root);

    LoadoutItemValues cannon = values.readFactoryParts(Set.of(CANNON)).get(CANNON);
    assertThat(cannon.stats()).isNotEmpty();
    assertThat(cannon.fireModes()).isNotEmpty();
    assertThat(cannon.missile()).isNotNull();
    assertThat(cannon.output()).isNotNull();
    assertThat(cannon.signature()).isNotNull();
    assertThat(cannon.pilotControl()).isEqualTo(new PilotControlValues(false));
    LoadoutItemValues head = values.readFactoryParts(Set.of(SALVAGE_HEAD)).get(SALVAGE_HEAD);
    assertThat(head.flight()).isNotNull();
    assertThat(head.cargoGrid()).isNotNull();
    assertThat(head.unstatedDraw()).isEqualTo(new UnstatedDrawValues(true, false));
    UUID cannonItem = item(CANNON).getId();
    UUID headItem = item(SALVAGE_HEAD).getId();
    entityManager.flush();

    apply(root);

    assertThat(values.read(Set.of(cannonItem, headItem)))
        .containsEntry(cannonItem, cannon)
        .containsEntry(headItem, head);
  }

  /**
   * Lists the top ports of a loadout.
   *
   * @param loadout the loadout
   * @return the ports
   */
  private static @NotNull List<ObjectNode> slotsOf(@NotNull ObjectNode loadout) {
    return P4kReducedRecords.ports(loadout).valueStream().map(ObjectNode.class::cast).toList();
  }

  @Test
  void aPartThatIsAnItem_hasNoRow_andLosesOneItHad() {
    apply(P4kTestCatalogues.tree());
    item(BRACER);
    entityManager.flush();

    P4kImportResultDto result = runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    entityManager.clear();

    assertThat(skipped(result)).isEmpty();
    assertThat(parts.findAll())
        .extracting(LoadoutFactoryPartRow::getItemGuid)
        .containsExactlyInAnyOrder(GIMBAL, GATLING);
  }

  @Test
  void aMountedVehicle_andThePartsOfAShipNoPlayerFlies_haveNoRow() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.port(
            P4kReducedRecords.loadout(root, P4kTestCatalogues.PLAYER_SHIP),
            "hardpoint_weapon_class2_nose")
        .put("itemGuid", P4kTestCatalogues.SPECIAL_SHIP.toString());
    apply(root);
    assertThat(parts.findAll())
        .extracting(LoadoutFactoryPartRow::getItemGuid)
        .containsExactlyInAnyOrder(BRACER, GATLING);

    ObjectNode other = P4kTestCatalogues.tree();
    P4kReducedRecords.moveLoadout(
        other, P4kTestCatalogues.SPECIAL_SHIP, P4kTestCatalogues.MISSION_SHIP);
    P4kReducedRecords.moveLoadout(
        other, P4kTestCatalogues.PLAYER_SHIP, P4kTestCatalogues.SPECIAL_SHIP);

    P4kImportResultDto result = runs.apply(P4kTestCatalogues.bytes(other), false, true);

    assertThat(skipped(result)).containsExactly(P4kSweepOutcome.SKIPPED_EMPTY.name());
    assertThat(parts.count()).isEqualTo(2);
  }

  @Test
  void anIncompleteDataset_keepsTheRows_andTheReportSaysSo() {
    apply(P4kTestCatalogues.tree());
    ObjectNode partial = P4kTestCatalogues.tree();
    P4kReducedRecords.partial(partial, RESOURCES);
    resourceless(partial);

    P4kImportResultDto result = runs.apply(P4kTestCatalogues.bytes(partial), false);
    entityManager.clear();

    assertThat(skipped(result)).containsExactly(P4kSweepOutcome.SKIPPED_PARTIAL.name());
    assertThat(row(BRACER).getPartValues().output()).isNotNull();
    assertThat(row(BRACER).getP4kValueOrigin()).isNull();
    assertThat(row(GIMBAL).getP4kValueOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);

    apply(P4kTestCatalogues.tree());

    assertThat(row(BRACER).getP4kValueOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void aLoadoutThatDoesNotTellWhoseItIs_keepsTheRows_andTheReportSaysSo() {
    apply(P4kTestCatalogues.tree());
    ObjectNode anonymous = P4kTestCatalogues.tree();
    P4kReducedRecords.loadout(anonymous, P4kTestCatalogues.SPECIAL_SHIP).putNull("entityGuid");
    P4kReducedRecords.port(
            P4kReducedRecords.loadout(anonymous, P4kTestCatalogues.PLAYER_SHIP),
            "hardpoint_weapon_class2_nose")
        .putNull("itemGuid");

    P4kImportResultDto result = runs.apply(P4kTestCatalogues.bytes(anonymous), false, true);

    assertThat(skipped(result)).containsExactly(P4kSweepOutcome.SKIPPED_PARTIAL.name());
    assertThat(parts.count()).isEqualTo(3);
  }

  @ParameterizedTest
  @MethodSource("catalogueThatDoesNotTellEveryPart")
  void aCatalogueThatDoesNotTellEveryPart_keepsTheRows_andTheReportSaysSo(
      @NotNull Consumer<ObjectNode> change) {
    apply(P4kTestCatalogues.tree());
    ObjectNode untold = P4kTestCatalogues.tree();
    change.accept(untold);

    P4kImportResultDto result = runs.apply(P4kTestCatalogues.bytes(untold), false, true);

    assertThat(skipped(result)).containsExactly(P4kSweepOutcome.SKIPPED_PARTIAL.name());
    assertThat(parts.count()).isEqualTo(3);
  }

  private static @NotNull Stream<Consumer<ObjectNode>> catalogueThatDoesNotTellEveryPart() {
    return Stream.of(
        root -> weaponSlot(root).put("itemGuid", "no guid"),
        root -> weaponSlot(root).put("types", 5),
        root ->
            P4kReducedRecords.ship(root, P4kTestCatalogues.PLAYER_SHIP)
                .put("playability", "somewhere"));
  }

  private static @NotNull ObjectNode weaponSlot(@NotNull ObjectNode root) {
    return P4kReducedRecords.port(
        P4kReducedRecords.loadout(root, P4kTestCatalogues.PLAYER_SHIP),
        "hardpoint_weapon_class2_nose");
  }

  @Test
  void unreadableValuesOfAPart_keepTheStoredOnes_unattested() {
    apply(P4kTestCatalogues.tree());
    LoadoutFactoryPartRow before = row(BRACER);
    entityManager.clear();
    ObjectNode unreadable = P4kTestCatalogues.tree();
    P4kReducedRecords.attachment(unreadable, BRACER).put("size", "wide").put("itemType", 5);
    P4kReducedRecords.row(unreadable, RESOURCES, "ownerGuid", BRACER.toString()).put("states", 5);

    apply(unreadable);

    LoadoutFactoryPartRow kept = row(BRACER);
    assertThat(kept.getType()).isEqualTo("Cooler").isEqualTo(before.getType());
    assertThat(kept.getSize()).isEqualTo(1);
    assertThat(kept.getPartValues()).isEqualTo(before.getPartValues());
    assertThat(kept.getPartValues().output()).isNotNull();
    assertThat(kept.getP4kValueOrigin()).isNull();

    apply(P4kTestCatalogues.tree());

    assertThat(row(BRACER).getP4kValueOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void aChangedPart_isRewritten_andAnUnchangedOneStaysAsItIs() {
    apply(P4kTestCatalogues.tree());
    List<?> before = places();
    apply(P4kTestCatalogues.tree());
    assertThat(places()).isEqualTo(before);
    ObjectNode changed = P4kTestCatalogues.tree();
    resourceless(changed);

    apply(changed);

    assertThat(row(BRACER).getPartValues().output()).isNull();
    assertThat(places()).hasSize(3).isNotEqualTo(before);
  }

  @Test
  void whoFiresAPart_isAllowed_notAllowed_orNotStated() {
    apply(piloted(P4kCells.cell("true")));
    assertThat(row(BRACER).getPartValues().pilotControl()).isEqualTo(new PilotControlValues(true));

    apply(piloted(P4kCells.cell("false")));
    assertThat(row(BRACER).getPartValues().pilotControl()).isEqualTo(new PilotControlValues(false));

    apply(piloted(P4kCells.ABSENT));
    assertThat(row(BRACER).getPartValues().pilotControl()).isNull();
  }

  @Test
  void anUnreadableStatementOnWhoFires_keepsTheStoredOne_unattested_andIsReported() {
    apply(piloted(P4kCells.cell("false")));
    ObjectNode unreadable = piloted(P4kCells.UNREADABLE);

    P4kImportResultDto result = runs.apply(P4kTestCatalogues.bytes(unreadable), false);
    entityManager.clear();

    assertThat(row(BRACER).getPartValues().pilotControl()).isEqualTo(new PilotControlValues(false));
    assertThat(row(BRACER).getP4kValueOrigin()).isNull();
    assertThat(unreadPilotStatements(result)).containsExactly("pilotControl.allowVehiclePilot");
    List<?> before = places();
    apply(unreadable);
    assertThat(places()).isEqualTo(before);

    apply(piloted(P4kCells.cell("false")));

    assertThat(row(BRACER).getP4kValueOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void anUnreadableStatementNothingWasStoredFor_isNotStated_andIsReported() {
    P4kImportResultDto result =
        runs.apply(P4kTestCatalogues.bytes(piloted(P4kCells.UNREADABLE)), false);
    entityManager.clear();

    assertThat(row(BRACER).getPartValues().pilotControl()).isNull();
    assertThat(row(BRACER).getP4kValueOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(unreadPilotStatements(result)).containsExactly("pilotControl.allowVehiclePilot");
  }

  @Test
  void aRowStoredWithoutTheStatement_getsIt_thoughNothingElseChanged() {
    ObjectNode root = piloted(P4kCells.cell("false"));
    apply(root);
    LoadoutItemValues complete = row(BRACER).getPartValues();
    entityManager
        .createNativeQuery(
            "UPDATE loadout_factory_part SET part_values = part_values - 'pilotControl'")
        .executeUpdate();
    entityManager.clear();
    assertThat(row(BRACER).getPartValues().pilotControl()).isNull();
    entityManager.clear();

    apply(root);

    assertThat(row(BRACER).getPartValues()).isEqualTo(complete);
    assertThat(complete.pilotControl()).isEqualTo(new PilotControlValues(false));
  }

  @Test
  void anIncompleteTurretDataset_keepsTheStatement() {
    apply(piloted(P4kCells.cell("false")));
    ObjectNode partial = P4kTestCatalogues.tree();
    P4kReducedRecords.partial(partial, TURRETS);

    P4kImportResultDto result = runs.apply(P4kTestCatalogues.bytes(partial), false);
    entityManager.clear();

    assertThat(skipped(result)).containsExactly(P4kSweepOutcome.SKIPPED_PARTIAL.name());
    assertThat(row(BRACER).getPartValues().pilotControl()).isEqualTo(new PilotControlValues(false));
  }

  @Test
  void aPartTheRunCreatesAsAnItem_goesInThePreviewAsInTheApply() {
    apply(P4kTestCatalogues.tree());

    P4kImportResultDto preview = runs.preview(P4kTestCatalogues.fixtureBytes());
    P4kImportResultDto applied = runs.apply(P4kTestCatalogues.fixtureBytes(), true);

    assertThat(items.findByP4kUuid(BRACER)).isPresent();
    assertThat(sweep(applied).known()).isEqualTo(3);
    assertThat(sweep(applied).vanished()).isZero();
    assertThat(sweep(preview)).isEqualTo(sweep(applied));
  }

  @Test
  void aPartOnlyAnItemTheRunCreatesMounts_staysInThePreviewAsInTheApply() {
    UUID gun = UUID.randomUUID();
    UUID barrel = UUID.randomUUID();
    ObjectNode root = P4kTestCatalogues.tree();
    P4kItemsWithParts.playerItem(root, gun, "WeaponGun", 4);
    P4kItemsWithParts.mounting(root, gun, List.of(barrel));
    item(BRACER);
    parts.saveAndFlush(P4kFactoryPartFacts.undefined(barrel));

    P4kImportResultDto preview = runs.preview(P4kTestCatalogues.bytes(root));
    P4kImportResultDto applied = runs.apply(P4kTestCatalogues.bytes(root), true);

    assertThat(items.findByP4kUuid(gun)).isPresent();
    assertThat(sweep(applied).known()).isEqualTo(1);
    assertThat(sweep(applied).vanished()).isZero();
    assertThat(sweep(preview)).isEqualTo(sweep(applied));
  }

  private static @NotNull P4kImportResultDto.Sweep sweep(@NotNull P4kImportResultDto result) {
    return result.sweeps().stream()
        .filter(sweep -> P4kCatalogue.FACTORY_PARTS.equals(sweep.dataset()))
        .findFirst()
        .orElseThrow();
  }

  @Test
  void aPreview_storesNothing() {
    runs.preview(P4kTestCatalogues.fixtureBytes());

    assertThat(parts.count()).isZero();
  }

  @Test
  void moreRemovedPartsThanTheMassGuardAllows_stay_withoutTheOverride() {
    apply(P4kTestCatalogues.tree());
    ObjectNode unmounted = P4kTestCatalogues.tree();
    weaponSlot(unmounted).putNull("itemGuid");

    P4kImportResultDto result = runs.apply(P4kTestCatalogues.bytes(unmounted), false);
    entityManager.clear();

    assertThat(skipped(result)).containsExactly(P4kSweepOutcome.SKIPPED_MASS_GUARD.name());
    assertThat(parts.count()).isEqualTo(3);
    assertThat(row(GIMBAL).getP4kValueOrigin()).isNull();
  }

  /**
   * Applies a catalogue without creating items and clears the persistence context.
   *
   * @param root the catalogue
   */
  private void apply(@NotNull ObjectNode root) {
    runs.apply(P4kTestCatalogues.bytes(root), false);
    entityManager.flush();
    entityManager.clear();
  }

  private @NotNull LoadoutFactoryPartRow row(@NotNull UUID guid) {
    return parts.findById(guid).orElseThrow();
  }

  /**
   * Reads why the run kept the rows of the table.
   *
   * @param result the run
   * @return the reasons its report names
   */
  private @NotNull List<String> skipped(@NotNull P4kImportResultDto result) {
    return P4kImportRuns.report(changeRepository, result.runId()).stream()
        .filter(change ->
            change.getChangeType() == P4kChangeType.SWEEP_SKIPPED
                && P4kCatalogue.FACTORY_PARTS.equals(change.getClassName()))
        .map(P4kImportChange::getFieldName)
        .toList();
  }

  /**
   * Builds the catalogue with a turret component on a factory part.
   *
   * @param vehiclePilot the cell that says whether the pilot can fire it
   * @return the catalogue
   */
  private static @NotNull ObjectNode piloted(@NotNull String vehiclePilot) {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.rows(root, TURRETS).add(P4kValueRows.turret(BRACER, vehiclePilot));
    return root;
  }

  /**
   * Reads the unread pilot statements a run reports.
   *
   * @param result the run
   * @return the fields its report names
   */
  private @NotNull List<String> unreadPilotStatements(@NotNull P4kImportResultDto result) {
    return P4kImportRuns.report(changeRepository, result.runId()).stream()
        .filter(change -> change.getChangeType() == P4kChangeType.UNKNOWN_VALUE)
        .map(P4kImportChange::getFieldName)
        .filter(field -> field != null && field.startsWith(P4kCatalogue.PILOT_CONTROL))
        .toList();
  }

  /**
   * Reads the physical place of every row, which any write to a row changes.
   *
   * @return the places in GUID order
   */
  private @NotNull List<?> places() {
    return entityManager
        .createNativeQuery("SELECT CAST(ctid AS text) FROM loadout_factory_part ORDER BY item_guid")
        .getResultList();
  }

  private @NotNull GameItem item(@NotNull UUID guid) {
    GameItem item = new GameItem();
    item.setName("Krt Factory Part " + guid);
    item.setP4kUuid(guid);
    item.setSourceSystems(GameItemSourceSystem.BOTH);
    return items.save(item);
  }

  private static void resourceless(@NotNull ObjectNode root) {
    P4kReducedRecords.remove(root, RESOURCES, "ownerGuid", BRACER.toString());
  }
}
