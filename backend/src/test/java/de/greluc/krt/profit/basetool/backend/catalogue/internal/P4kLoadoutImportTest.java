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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortEditability;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortVisibility;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import jakarta.persistence.EntityManager;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.assertj.core.groups.Tuple;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The P4K import stores the default loadout of every listed ship type as its port tree with each
 * port's origin, rewrites only the trees whose digest changed on the next APPLY, keeps the trees of
 * unlisted ships under a partial kind and counts the ports it could not read in the change report
 * (REQ-P4K-040, REQ-P4K-085).
 */
@SpringBootTest
@Transactional
class P4kLoadoutImportTest {

  /**
   * The statements one batch of rewritten trees prepares: the deletes of the old ports and digests
   * and one batched insert each of the new ports and digests.
   */
  private static final long TREE_REWRITE_STATEMENTS = 4;

  /** The gimbal mount the Titan's nose port holds by default. */
  private static final UUID GIMBAL = UUID.fromString("ea49d194-0c0b-43e1-82fb-d72f35c1af05");

  /** The gatling the gimbal holds; the fixture has no item row for it. */
  private static final UUID GATLING = UUID.fromString("df89e9ca-8a11-477c-8abd-f4837a277dbe");

  /** The cooler the Titan's left cooler port holds; the fixture has no item row for it. */
  private static final UUID BRACER = UUID.fromString("4ec3037b-4b6f-4837-b00d-cd9b4836a82a");

  /** The port fields whose value comes from a closed set. */
  private static final Set<String> CLOSED_PORT_FIELDS =
      Set.of("source", "mountFlags.editability", "visibility");

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportRunRepository runRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private ShipTypeLoadoutPortRepository portRepository;
  @Autowired private ShipTypeLoadoutDigestRepository digestRepository;
  @Autowired private CatalogueItemReassignmentRepository reassignments;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  /**
   * Stores a ship type the catalogue matches by class name.
   *
   * @param name the name
   * @param className the class name
   * @return the stored ship type
   */
  private @NotNull ShipType ship(@NotNull String name, @NotNull String className) {
    ShipType ship = new ShipType();
    ship.setName(name);
    ship.setClassName(className);
    return shipTypeRepository.save(ship);
  }

  /**
   * Stores an item the catalogue knows by GUID.
   *
   * @param guid the P4K GUID
   * @param name the name
   * @return the stored item
   */
  private @NotNull GameItem item(@NotNull UUID guid, @NotNull String name) {
    GameItem item = new GameItem();
    item.setName(name);
    item.setP4kUuid(guid);
    item.setSourceSystems(GameItemSourceSystem.BOTH);
    return gameItemRepository.save(item);
  }

  /**
   * Reads the stored ports of a ship type in sibling order.
   *
   * @param ship the ship type
   * @return its ports
   */
  private @NotNull List<ShipTypeLoadoutPort> ports(@NotNull ShipType ship) {
    entityManager.flush();
    entityManager.clear();
    return portRepository.findAll().stream()
        .filter(p -> ship.getId().equals(p.getShipTypeId()))
        .sorted(Comparator.comparingInt(ShipTypeLoadoutPort::getPosition))
        .toList();
  }

  /**
   * Reads the row ids of a ship type's stored ports.
   *
   * @param ship the ship type
   * @return the ids
   */
  private @NotNull Set<UUID> portIds(@NotNull ShipType ship) {
    return ports(ship).stream().map(ShipTypeLoadoutPort::getId).collect(Collectors.toSet());
  }

  /**
   * Finds a port by its name and parent.
   *
   * @param ports the ports
   * @param name the port name
   * @param parent the parent port, or {@code null} for a top-level port
   * @return the port
   */
  private static @NotNull ShipTypeLoadoutPort port(
      @NotNull List<ShipTypeLoadoutPort> ports,
      @NotNull String name,
      @Nullable ShipTypeLoadoutPort parent) {
    UUID parentId = parent == null ? null : parent.getId();
    return ports.stream()
        .filter(p -> name.equals(p.getName()))
        .filter(p -> parentId == null ? p.getParentId() == null : parentId.equals(p.getParentId()))
        .findFirst()
        .orElseThrow();
  }

  /**
   * Returns a top-level port of the Titan's loadout in a catalogue tree.
   *
   * @param root the catalogue tree
   * @param name the port name
   * @return the port
   */
  private static @NotNull ObjectNode titanPort(@NotNull ObjectNode root, @NotNull String name) {
    return P4kReducedRecords.port(
        P4kReducedRecords.loadout(root, P4kTestCatalogues.PLAYER_SHIP), name);
  }

  @Test
  void aShipPortCarriesTheDisplayNamesOfItsKey_andTheirOriginJoinsThePorts() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.gameText(root, "@itemport_slot", "Weapon Slot", null);

    runs.apply(P4kTestCatalogues.bytes(root), false);
    List<ShipTypeLoadoutPort> ports = ports(titan);

    ShipTypeLoadoutPort nose = port(ports, "hardpoint_weapon_class2_nose", null);
    assertThat(nose.getDisplayNameEn()).isNull();
    assertThat(nose.getDisplayNameDe()).isNull();
    ShipTypeLoadoutPort gun = port(ports, "hardpoint_class_2", nose);
    assertThat(gun.getDisplayNameEn()).isEqualTo("Weapon Slot");
    assertThat(gun.getDisplayNameDe()).isNull();
    assertThat(gun.getP4kValueOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void aChangedDisplayText_rewritesTheShipsTree() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    Set<UUID> before = portIds(titan);
    ObjectNode named = P4kTestCatalogues.tree();
    P4kReducedRecords.gameText(named, "@itemport_slot", "Weapon Slot", "Waffenplatz");

    runs.apply(P4kTestCatalogues.bytes(named), false);

    List<ShipTypeLoadoutPort> after = ports(titan);
    assertThat(after).extracting(ShipTypeLoadoutPort::getId).doesNotContainAnyElementsOf(before);
    ShipTypeLoadoutPort nose = port(after, "hardpoint_weapon_class2_nose", null);
    assertThat(port(after, "hardpoint_class_2", nose).getDisplayNameDe()).isEqualTo("Waffenplatz");
  }

  @Test
  void aShipsTreeIsStoredWithNestedPortsAndDefaultItems() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    GameItem gimbal = item(GIMBAL, "Gimbal Mount S4");

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    List<ShipTypeLoadoutPort> ports = ports(titan);

    assertThat(ports).hasSize(6);
    assertThat(
            ports.stream().filter(p -> p.getParentId() == null).map(ShipTypeLoadoutPort::getName))
        .containsExactly(
            "hardpoint_paint",
            "hardpoint_cooler_left",
            "hardpoint_weapon_class2_nose",
            "hardpoint_scanner");
    ShipTypeLoadoutPort nose = port(ports, "hardpoint_weapon_class2_nose", null);
    assertThat(nose.getMinSize()).isEqualTo(4);
    assertThat(nose.getMaxSize()).isEqualTo(4);
    assertThat(nose.getTypes()).containsExactly("Turret.Gun", "Turret.GunTurret", "WeaponGun.Gun");
    assertThat(nose.getSource()).isEqualTo(LoadoutPortSource.LOADOUT);
    assertThat(nose.getPortTags()).containsExactly("$AEGS_Avenger_Base");
    assertThat(nose.getRequiredTags()).isEmpty();
    assertThat(nose.getItemGuid()).isEqualTo(GIMBAL);
    assertThat(nose.getGameItemId()).isEqualTo(gimbal.getId());
    ShipTypeLoadoutPort gun = port(ports, "hardpoint_class_2", nose);
    assertThat(gun.getTypes()).containsExactly("WeaponGun.Gun");
    assertThat(gun.getSource()).isEqualTo(LoadoutPortSource.OVERRIDE);
    assertThat(gun.getDisplayNameKey()).isEqualTo("@itemport_slot");
    assertThat(gun.getItemGuid()).isEqualTo(GATLING);
    ShipTypeLoadoutPort barrel = port(ports, "BAR1", gun);
    assertThat(barrel.getSource()).isEqualTo(LoadoutPortSource.UNSET);
    assertThat(barrel.getFlags()).containsExactly("uneditable");
    assertThat(barrel.getItemGuid()).isNull();
    ShipTypeLoadoutPort paint = port(ports, "hardpoint_paint", null);
    assertThat(paint.getRequiredTags()).containsExactly("Paint_Avenger");
    assertThat(paint.getPortTags()).containsExactly("Paint_Avenger");
    assertThat(barrel.getPortTags()).isEmpty();
    assertThat(port(ports, "hardpoint_scanner", null).getSource())
        .isEqualTo(LoadoutPortSource.VEHICLE);
  }

  @Test
  void anItemGuidWithoutAnItemRowStoresThePortWithoutAnItemReference() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ShipTypeLoadoutPort cooler = port(ports(titan), "hardpoint_cooler_left", null);

    assertThat(cooler.getItemGuid()).isEqualTo(BRACER);
    assertThat(cooler.getGameItemId()).isNull();
    assertThat(cooler.getFlags()).containsExactly("left", "invisible", "editable");
  }

  @Test
  void aPortWhoseItemTheExportNamesWithoutAGuid_isStoredAsUnresolved() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    ShipType javelin = ship("Javelin", "AEGS_Javelin");

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(ports(javelin)).extracting(ShipTypeLoadoutPort::isItemUnresolved).contains(true);
    assertThat(ports(titan)).extracting(ShipTypeLoadoutPort::isItemUnresolved).containsOnly(false);
  }

  @Test
  void anItemLoadoutAndUnmatchedShipsStoreNoShipTree() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.copy(
            root,
            P4kReducedRecords.LOADOUTS,
            "entityGuid",
            P4kTestCatalogues.PLAYER_SHIP.toString(),
            P4kTestCatalogues.SHIELD.toString())
        .put("entityKind", "item");

    runs.apply(P4kTestCatalogues.bytes(root), false);
    entityManager.flush();

    assertThat(portRepository.count()).isZero();
    assertThat(digestRepository.count()).isZero();
  }

  @Test
  void anUnchangedApplyRewritesNoTreeAndAMissingDigestRewritesIt() throws Exception {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    Set<UUID> first = portIds(titan);

    long unchanged =
        StatementCounter.preparedBy(() -> runs.apply(P4kTestCatalogues.fixtureBytes(), false));
    Set<UUID> kept = portIds(titan);
    digestRepository.deleteDigests(List.of(titan.getId()));
    long rewriting =
        StatementCounter.preparedBy(() -> runs.apply(P4kTestCatalogues.fixtureBytes(), false));
    Set<UUID> rewritten = portIds(titan);

    assertThat(first).hasSize(6);
    assertThat(kept).isEqualTo(first);
    assertThat(rewritten).hasSize(6).doesNotContainAnyElementsOf(first);
    assertThat(digestRepository.existsById(titan.getId())).isTrue();
    assertThat(unchanged).isPositive();
    assertThat(rewriting - unchanged).isEqualTo(TREE_REWRITE_STATEMENTS);
  }

  @Test
  void aChangedPortRewritesOnlyTheTreeOfItsShip() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    ShipType javelin = ship("Javelin", "AEGS_Javelin");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    Set<UUID> titanBefore = portIds(titan);
    Set<UUID> javelinBefore = portIds(javelin);
    ObjectNode root = P4kTestCatalogues.tree();
    titanPort(root, "hardpoint_weapon_class2_nose").put("maxSize", 5);

    runs.apply(P4kTestCatalogues.bytes(root), false);
    List<ShipTypeLoadoutPort> titanAfter = ports(titan);

    assertThat(javelinBefore).isNotEmpty();
    assertThat(portIds(javelin)).isEqualTo(javelinBefore);
    assertThat(titanAfter)
        .hasSize(6)
        .extracting(ShipTypeLoadoutPort::getId)
        .doesNotContainAnyElementsOf(titanBefore);
    assertThat(port(titanAfter, "hardpoint_weapon_class2_nose", null).getMaxSize()).isEqualTo(5);
  }

  @Test
  void aShipListedAgainAfterACompleteKindDroppedItGetsItsTreeBack() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    ShipType javelin = ship("Javelin", "AEGS_Javelin");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode withoutJavelin = P4kTestCatalogues.tree();
    P4kReducedRecords.remove(
        withoutJavelin,
        P4kReducedRecords.LOADOUTS,
        "entityGuid",
        P4kTestCatalogues.SPECIAL_SHIP.toString());

    runs.apply(P4kTestCatalogues.bytes(withoutJavelin), false, true);

    assertThat(ports(javelin)).isEmpty();
    assertThat(digestRepository.existsById(javelin.getId())).isFalse();

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(ports(javelin)).hasSize(1);
    assertThat(ports(titan)).hasSize(6);
  }

  @Test
  void aSecondApplyReplacesTheTree() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    List<UUID> first = ports(titan).stream().map(ShipTypeLoadoutPort::getId).toList();
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.ports(P4kReducedRecords.loadout(root, P4kTestCatalogues.PLAYER_SHIP))
        .remove(3);

    runs.apply(P4kTestCatalogues.bytes(root), false);
    List<ShipTypeLoadoutPort> second = ports(titan);

    assertThat(second).hasSize(5);
    assertThat(second).extracting(ShipTypeLoadoutPort::getName).doesNotContain("hardpoint_scanner");
    assertThat(second).extracting(ShipTypeLoadoutPort::getId).doesNotContainAnyElementsOf(first);
  }

  @Test
  void aPartialKindKeepsTheTreesOfUnlistedShipsAndACompleteKindRemovesThem() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    ShipType other = ship("Unlisted Ship", "TEST_Unlisted_Ship");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ShipTypeLoadoutPort kept = new ShipTypeLoadoutPort();
    kept.setId(UUID.randomUUID());
    kept.setShipTypeId(other.getId());
    kept.setPosition(0);
    kept.setName("hardpoint_kept");
    kept.setTypes(List.of());
    kept.setFlags(List.of());
    kept.setPortTags(List.of());
    kept.setRequiredTags(List.of());
    entityManager.persist(kept);
    ObjectNode partial = P4kTestCatalogues.tree();
    P4kReducedRecords.partial(partial, P4kReducedRecords.LOADOUTS);

    runs.apply(P4kTestCatalogues.bytes(partial), false);

    assertThat(ports(other))
        .extracting(ShipTypeLoadoutPort::getName)
        .containsExactly("hardpoint_kept");
    assertThat(ports(titan)).hasSize(6);

    runs.apply(P4kTestCatalogues.fixtureBytes(), false, true);

    assertThat(ports(other)).isEmpty();
    assertThat(ports(titan)).hasSize(6);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void aTreeTheRunKeepsWithoutListingIt_losesItsOrigins_untilARunListsItAgain(boolean partial) {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    ShipType javelin = ship("Javelin", "AEGS_Javelin");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    final List<P4kValueOrigin> attested = origins(javelin);
    ObjectNode withoutJavelin = P4kTestCatalogues.tree();
    P4kReducedRecords.remove(
        withoutJavelin,
        P4kReducedRecords.LOADOUTS,
        "entityGuid",
        P4kTestCatalogues.SPECIAL_SHIP.toString());
    if (partial) {
      P4kReducedRecords.partial(withoutJavelin, P4kReducedRecords.LOADOUTS);
    }

    runs.apply(P4kTestCatalogues.bytes(withoutJavelin), false);

    assertThat(attested).isNotEmpty().doesNotContainNull();
    assertThat(origins(javelin)).hasSameSizeAs(attested).containsOnlyNulls();
    assertThat(origins(titan)).isNotEmpty().doesNotContainNull();

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(origins(javelin)).isEqualTo(attested);
  }

  private @NotNull List<P4kValueOrigin> origins(@NotNull ShipType ship) {
    return ports(ship).stream().map(ShipTypeLoadoutPort::getP4kValueOrigin).toList();
  }

  @Test
  void aLoadoutWithIssuesAndUnresolvedPortsIsCountedInTheReport() {
    ship("Javelin", "AEGS_Javelin");

    List<P4kImportChange> changes =
        runs.previewWithReport(P4kTestCatalogues.fixtureBytes()).changes();

    assertThat(changes)
        .filteredOn(c -> c.getChangeType() == P4kChangeType.LOADOUT_ISSUES)
        .singleElement()
        .satisfies(c -> {
          assertThat(c.getGuid()).isEqualTo(P4kTestCatalogues.SPECIAL_SHIP);
          assertThat(c.getOldValue()).isEqualTo("unknown_class");
          assertThat(c.getNewValue()).isEqualTo("1");
        });
    assertThat(portRepository.count()).isZero();
  }

  @Test
  void aPreviewReportsTheIssuesOfAShipTheApplyWouldCreate_asTheApplyDoes() {
    List<P4kImportChange> preview =
        runs.previewWithReport(P4kTestCatalogues.fixtureBytes()).changes();
    UUID runId = runs.apply(P4kTestCatalogues.fixtureBytes(), true).runId();

    assertThat(loadoutIssues(preview))
        .containsExactly(tuple(P4kTestCatalogues.SPECIAL_SHIP, "unknown_class", "1"));
    assertThat(loadoutIssues(P4kImportRuns.report(changeRepository, runId)))
        .isEqualTo(loadoutIssues(preview));
  }

  /**
   * Lists the ship loadouts a report says were not read in full.
   *
   * @param changes the report's rows
   * @return the owner, the issues and the unresolved ports of each row
   */
  private static @NotNull List<Tuple> loadoutIssues(@NotNull List<P4kImportChange> changes) {
    return changes.stream()
        .filter(c -> c.getChangeType() == P4kChangeType.LOADOUT_ISSUES)
        .filter(c -> c.getKind() == P4kKind.SHIP)
        .map(c -> tuple(c.getGuid(), c.getOldValue(), c.getNewValue()))
        .toList();
  }

  @Test
  void anUnknownPortSourceIsStoredAsNullAndCounted() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    ObjectNode root = P4kTestCatalogues.tree();
    titanPort(root, "hardpoint_paint").put("source", "inherited");

    List<P4kImportChange> changes = runs.previewWithReport(P4kTestCatalogues.bytes(root)).changes();
    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(changes)
        .filteredOn(c -> c.getChangeType() == P4kChangeType.UNKNOWN_VALUE)
        .filteredOn(c -> P4kTestCatalogues.PLAYER_SHIP.equals(c.getGuid()))
        .filteredOn(c -> "source".equals(c.getFieldName()))
        .singleElement()
        .satisfies(c -> assertThat(c.getNewValue()).isEqualTo("inherited"));
    assertThat(port(ports(titan), "hardpoint_paint", null).getSource()).isNull();
  }

  @Test
  void aShipPortStoresItsMountFlagsAndVisibility() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    ObjectNode root = P4kTestCatalogues.tree();
    ((ObjectNode) titanPort(root, "hardpoint_paint").get("mountFlags").get("value"))
        .put("editability", "conflicting")
        .put("swapOnly", true);

    runs.apply(P4kTestCatalogues.bytes(root), false);
    List<ShipTypeLoadoutPort> ports = ports(titan);

    ShipTypeLoadoutPort paint = port(ports, "hardpoint_paint", null);
    assertThat(paint.getMountEditability()).isEqualTo(P4kPortEditability.CONFLICTING);
    assertThat(paint.getMountSwapOnly()).isTrue();
    assertThat(paint.getVisibility()).isEqualTo(P4kPortVisibility.VISIBLE);
    ShipTypeLoadoutPort scanner = port(ports, "hardpoint_scanner", null);
    assertThat(scanner.getMountEditability()).isEqualTo(P4kPortEditability.UNEDITABLE);
    assertThat(scanner.getMountSwapOnly()).isFalse();
    assertThat(scanner.getVisibility()).isEqualTo(P4kPortVisibility.INVISIBLE);
    ShipTypeLoadoutPort nose = port(ports, "hardpoint_weapon_class2_nose", null);
    ShipTypeLoadoutPort gun = port(ports, "hardpoint_class_2", nose);
    assertThat(gun.getMountEditability()).isEqualTo(P4kPortEditability.EDITABLE);
    assertThat(gun.getVisibility()).isEqualTo(P4kPortVisibility.UNSPECIFIED);
  }

  @Test
  void theVisibilityKeepsAnOriginOfItsOwn_apartFromThePorts() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    List<ShipTypeLoadoutPort> ports = ports(titan);

    ShipTypeLoadoutPort nose = port(ports, "hardpoint_weapon_class2_nose", null);
    ShipTypeLoadoutPort gun = port(ports, "hardpoint_class_2", nose);
    assertThat(gun.getP4kValueOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(gun.getVisibilityValueOrigin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void aPortWithoutMountFlagsAndVisibilityStoresNeither() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    ObjectNode root = P4kTestCatalogues.tree();
    titanPort(root, "hardpoint_paint").remove(List.of("mountFlags", "visibility"));

    runs.apply(P4kTestCatalogues.bytes(root), false);

    ShipTypeLoadoutPort paint = port(ports(titan), "hardpoint_paint", null);
    assertThat(paint.getMountEditability()).isNull();
    assertThat(paint.getMountSwapOnly()).isNull();
    assertThat(paint.getVisibility()).isNull();
    assertThat(paint.getVisibilityValueOrigin()).isNull();
  }

  @Test
  void anUnknownEditabilityAndVisibilityAreStoredAsNoneAndReported() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode port = titanPort(root, "hardpoint_paint");
    ((ObjectNode) port.get("mountFlags").get("value")).put("editability", "someday");
    ((ObjectNode) port.get("visibility")).put("value", "blurred");

    List<P4kImportChange> changes = runs.previewWithReport(P4kTestCatalogues.bytes(root)).changes();
    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(changes)
        .filteredOn(c -> c.getChangeType() == P4kChangeType.UNKNOWN_VALUE)
        .filteredOn(c -> P4kTestCatalogues.PLAYER_SHIP.equals(c.getGuid()))
        .extracting(P4kImportChange::getFieldName, P4kImportChange::getNewValue)
        .contains(tuple("mountFlags.editability", "someday"), tuple("visibility", "blurred"));
    ShipTypeLoadoutPort paint = port(ports(titan), "hardpoint_paint", null);
    assertThat(paint.getMountEditability()).isNull();
    assertThat(paint.getVisibility()).isNull();
  }

  @Test
  void aFlagP4kxDoesNotInterpretIsReportedOncePerRunWithItsPorts() {
    ship("Avenger Titan", "AEGS_Avenger_Titan");
    ObjectNode root = P4kTestCatalogues.tree();
    ((ObjectNode) titanPort(root, "hardpoint_scanner").get("mountFlags").get("value"))
        .putArray("unknownWords")
        .addObject()
        .put("word", "krt_flag");

    List<P4kImportChange> changes = runs.previewWithReport(P4kTestCatalogues.bytes(root)).changes();

    assertThat(changes)
        .filteredOn(c -> P4kImportReport.PORT_FLAG_FIELD.equals(c.getFieldName()))
        .singleElement()
        .satisfies(c -> {
          assertThat(c.getChangeType()).isEqualTo(P4kChangeType.UNKNOWN_VALUE);
          assertThat(c.getGuid()).isEqualTo(P4kTestCatalogues.PLAYER_SHIP);
          assertThat(c.getNewValue()).isEqualTo("krt_flag");
          assertThat(c.getOldValue()).isEqualTo("1");
        });
  }

  @Test
  void aPreviewReportsTheUnknownFlagsOfAShipTheApplyWouldCreate_butNoneTheGameIsKnownToUse() {
    ObjectNode root = P4kTestCatalogues.tree();
    ArrayNode words =
        ((ObjectNode) titanPort(root, "hardpoint_scanner").get("mountFlags").get("value"))
            .putArray("unknownWords");
    for (String word : List.of("left", "Hanging", "+Z", "\uFFFDuneditable")) {
      words.addObject().put("word", word);
    }

    List<P4kImportChange> changes = runs.previewWithReport(P4kTestCatalogues.bytes(root)).changes();

    assertThat(changes)
        .filteredOn(c -> P4kImportReport.PORT_FLAG_FIELD.equals(c.getFieldName()))
        .extracting(P4kImportChange::getGuid, P4kImportChange::getNewValue)
        .containsExactly(tuple(P4kTestCatalogues.PLAYER_SHIP, "\uFFFDuneditable"));
  }

  @Test
  void aPreviewReportsTheUnknownPortValuesOfAShipTheApplyWouldCreate_asTheApplyDoes() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode port = titanPort(root, "hardpoint_paint");
    port.put("source", "inherited");
    ((ObjectNode) port.get("mountFlags").get("value")).put("editability", "someday");
    ((ObjectNode) port.get("visibility")).put("value", "blurred");

    List<P4kImportChange> preview = runs.previewWithReport(P4kTestCatalogues.bytes(root)).changes();
    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), true).runId();

    assertThat(unknownClosedValues(preview))
        .containsExactlyInAnyOrder(
            tuple(P4kTestCatalogues.PLAYER_SHIP, "source", "inherited"),
            tuple(P4kTestCatalogues.PLAYER_SHIP, "mountFlags.editability", "someday"),
            tuple(P4kTestCatalogues.PLAYER_SHIP, "visibility", "blurred"));
    assertThat(unknownClosedValues(P4kImportRuns.report(changeRepository, runId)))
        .containsExactlyInAnyOrderElementsOf(unknownClosedValues(preview));
  }

  @Test
  void anUnknownPortValueIsReportedOncePerShip() {
    ObjectNode root = P4kTestCatalogues.tree();
    titanPort(root, "hardpoint_paint").put("source", "inherited");
    titanPort(root, "hardpoint_scanner").put("source", "inherited");

    List<P4kImportChange> preview = runs.previewWithReport(P4kTestCatalogues.bytes(root)).changes();

    assertThat(unknownClosedValues(preview))
        .containsExactly(tuple(P4kTestCatalogues.PLAYER_SHIP, "source", "inherited"));
  }

  /**
   * Lists the unknown closed-set values a report holds for ports.
   *
   * @param changes the report's rows
   * @return the owner, the field and the value of each row
   */
  private static @NotNull List<Tuple> unknownClosedValues(@NotNull List<P4kImportChange> changes) {
    return changes.stream()
        .filter(c -> c.getChangeType() == P4kChangeType.UNKNOWN_VALUE)
        .filter(c -> CLOSED_PORT_FIELDS.contains(c.getFieldName()))
        .map(c -> tuple(c.getGuid(), c.getFieldName(), c.getNewValue()))
        .toList();
  }

  @Test
  void aPortTypeOnNeitherListIsReportedByNameAndCounted() {
    ship("Avenger Titan", "AEGS_Avenger_Titan");
    ObjectNode root = P4kTestCatalogues.tree();
    ((ObjectNode) titanPort(root, "hardpoint_paint").at("/types/value/0/type"))
        .put("value", "HoloEmitter");

    runs.apply(P4kTestCatalogues.bytes(root), false);

    UUID runId = runRepository.findTop2ByOrderByAppliedAtDesc().getFirst().getId();
    assertThat(changeRepository.findAll())
        .filteredOn(c -> P4kImportReport.PORT_TYPE_FIELD.equals(c.getFieldName()))
        .singleElement()
        .satisfies(c -> {
          assertThat(c.getChangeType()).isEqualTo(P4kChangeType.UNKNOWN_VALUE);
          assertThat(c.getGuid()).isEqualTo(P4kTestCatalogues.PLAYER_SHIP);
          assertThat(c.getNewValue()).isEqualTo("HoloEmitter");
          assertThat(c.getOldValue()).isEqualTo("1");
        });
    assertThat(
            changeRepository.countDistinctNewValues(
                runId, P4kChangeType.UNKNOWN_VALUE, P4kImportReport.PORT_TYPE_FIELD))
        .isEqualTo(1L);
  }

  @Test
  void aNegativePortSizeIsStoredAsNoneAndTheApplySucceeds() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    ObjectNode root = P4kTestCatalogues.tree();
    titanPort(root, "hardpoint_weapon_class2_nose").put("minSize", -1).put("maxSize", -4);

    runs.apply(P4kTestCatalogues.bytes(root), false);
    List<ShipTypeLoadoutPort> ports = ports(titan);

    assertThat(ports).hasSize(6);
    ShipTypeLoadoutPort nose = port(ports, "hardpoint_weapon_class2_nose", null);
    assertThat(nose.getMinSize()).isNull();
    assertThat(nose.getMaxSize()).isNull();
  }

  @Test
  void aMergedItemKeepsTheDefaultItemOfItsPorts() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    GameItem retired = item(GIMBAL, "Gimbal Mount S4");
    GameItem survivor = item(UUID.randomUUID(), "Gimbal Mount S4 (Wiki)");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    entityManager.flush();

    reassignments.loadoutPorts(retired.getId(), survivor.getId());

    assertThat(port(ports(titan), "hardpoint_weapon_class2_nose", null).getGameItemId())
        .isEqualTo(survivor.getId());
  }

  @Test
  void aMergeThatRepointsAPortLetsTheNextApplyRewriteTheTree() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    GameItem retired = item(GIMBAL, "Gimbal Mount S4");
    GameItem survivor = item(UUID.randomUUID(), "Gimbal Mount S4 (Wiki)");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    entityManager.flush();
    reassignments.loadoutPorts(retired.getId(), survivor.getId());

    assertThat(digestRepository.existsById(titan.getId())).isFalse();

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(port(ports(titan), "hardpoint_weapon_class2_nose", null).getGameItemId())
        .isEqualTo(retired.getId());
    assertThat(digestRepository.existsById(titan.getId())).isTrue();
  }

  @Test
  void eachPortKeepsTheStrictestOriginOfItsOwnValues_whateverItsNestedPortsHold() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    List<ShipTypeLoadoutPort> ports = ports(titan);

    ShipTypeLoadoutPort nose = port(ports, "hardpoint_weapon_class2_nose", null);
    ShipTypeLoadoutPort gun = port(ports, "hardpoint_class_2", nose);
    assertThat(nose.getP4kValueOrigin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(gun.getP4kValueOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(port(ports, "BAR1", gun).getP4kValueOrigin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void aPortWhoseOriginChanges_getsItsTreeRewritten() {
    ShipType titan = ship("Avenger Titan", "AEGS_Avenger_Titan");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode gun =
        P4kReducedRecords.port(
            titanPort(root, "hardpoint_weapon_class2_nose"), "hardpoint_class_2");
    ((ObjectNode) gun.get("maxSize")).put("containsEncryptedSource", true);

    runs.apply(P4kTestCatalogues.bytes(root), false);
    List<ShipTypeLoadoutPort> ports = ports(titan);

    ShipTypeLoadoutPort nose = port(ports, "hardpoint_weapon_class2_nose", null);
    assertThat(port(ports, "hardpoint_class_2", nose).getP4kValueOrigin())
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
  }
}
