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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

  private static final String RESOURCES = "configurations.resourceComponents";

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
    grid(root, BRACER);

    apply(root);

    assertThat(parts.findAll())
        .extracting(LoadoutFactoryPartRow::getItemGuid)
        .containsExactlyInAnyOrder(BRACER, GIMBAL, GATLING);
    LoadoutFactoryPartRow cooler = row(BRACER);
    assertThat(cooler.isDefined()).isTrue();
    assertThat(cooler.getType()).isEqualTo("Cooler");
    assertThat(cooler.getSize()).isEqualTo(1);
    assertThat(cooler.getValueOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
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
  void theValuesOfAPart_areThoseItWouldHaveAsAnItem() {
    apply(P4kTestCatalogues.tree());
    LoadoutItemValues ofPart = values.readFactoryParts(Set.of(BRACER)).get(BRACER);
    UUID item = item(BRACER).getId();
    entityManager.flush();

    apply(P4kTestCatalogues.tree());

    assertThat(ofPart).isEqualTo(values.read(Set.of(item)).get(item));
  }

  @Test
  void aPartThatIsAnItem_hasNoRow_andLosesOneItHad() {
    apply(P4kTestCatalogues.tree());
    item(BRACER);
    entityManager.flush();

    runs.apply(P4kTestCatalogues.fixtureBytes(), false, true);
    entityManager.clear();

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
  void aPreview_storesNothing() {
    runs.preview(P4kTestCatalogues.fixtureBytes());

    assertThat(parts.count()).isZero();
  }

  @Test
  void moreRemovedPartsThanTheMassGuardAllows_stay_withoutTheOverride() {
    apply(P4kTestCatalogues.tree());
    item(BRACER);
    entityManager.flush();

    P4kImportResultDto result = runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(skipped(result)).containsExactly(P4kSweepOutcome.SKIPPED_MASS_GUARD.name());
    assertThat(parts.count()).isEqualTo(3);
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

  private static void grid(@NotNull ObjectNode root, @NotNull UUID owner) {
    P4kReducedRecords.rows(root, P4kReducedRecords.FACILITIES)
        .add(
            P4kCells.component(
                owner.toString(),
                1,
                "kind",
                "\"cargoGrid\"",
                "capacity",
                P4kCells.object("scu", P4kCells.number(12), "status", "\"available\""),
                "miningOnly",
                P4kCells.cell("false")));
  }
}
