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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemLoadoutOccupantDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemLoadoutPortDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortEditability;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortVisibility;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The P4K import stores the default loadout of every listed item as the item's own port tree with
 * each port's display name, rewrites only the trees whose digest changed, removes the trees of
 * unlisted items only when every loadout is listed, reports a loadout it could not read under its
 * item and keeps the trees through an item merge (REQ-P4K-101).
 */
@SpringBootTest
@Transactional
class P4kItemLoadoutImportTest {

  /** The gimbal mount the copied nose port holds by default. */
  private static final UUID GIMBAL = UUID.fromString("ea49d194-0c0b-43e1-82fb-d72f35c1af05");

  /** The gatling the gimbal holds; the fixture has no item row for it. */
  private static final UUID GATLING = UUID.fromString("df89e9ca-8a11-477c-8abd-f4837a277dbe");

  /** The display key of the gun port nested in the gimbal. */
  private static final String SLOT_KEY = "@itemport_slot";

  /** The ports of the copied tree, nested ones included. */
  private static final int TREE_PORTS = 6;

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private GameItemLoadoutPortRepository portRepository;
  @Autowired private GameItemLoadoutDigestRepository digestRepository;
  @Autowired private CatalogueItemReassignmentRepository reassignments;
  @Autowired private EntityManager entityManager;
  @Autowired private ItemCatalogueDetailsService detailsService;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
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
   * Builds the fixture with the Titan's loadout copied onto the shield as an item loadout and a
   * display text for the nested gun port.
   *
   * @return the catalogue tree
   */
  private static @NotNull ObjectNode withShieldLoadout() {
    ObjectNode root = withItemLoadout(P4kTestCatalogues.tree(), P4kTestCatalogues.SHIELD);
    P4kReducedRecords.gameText(root, SLOT_KEY, "Weapon Slot", "Waffenplatz");
    return root;
  }

  /**
   * Copies the Titan's loadout onto an item as the item's own loadout.
   *
   * @param root the catalogue tree
   * @param item the item's P4K GUID
   * @return the root
   */
  private static @NotNull ObjectNode withItemLoadout(@NotNull ObjectNode root, @NotNull UUID item) {
    P4kReducedRecords.copy(
            root,
            P4kReducedRecords.LOADOUTS,
            "entityGuid",
            P4kTestCatalogues.PLAYER_SHIP.toString(),
            item.toString())
        .put("entityKind", "item");
    return root;
  }

  /**
   * Returns the shield's copied loadout in a catalogue tree.
   *
   * @param root the catalogue tree
   * @return the loadout row
   */
  private static @NotNull ObjectNode shieldLoadout(@NotNull ObjectNode root) {
    return P4kReducedRecords.row(
        root, P4kReducedRecords.LOADOUTS, "entityGuid", P4kTestCatalogues.SHIELD.toString());
  }

  /**
   * Reads the stored ports of an item's own tree.
   *
   * @param item the item
   * @return its ports
   */
  private @NotNull List<GameItemLoadoutPort> ports(@NotNull GameItem item) {
    entityManager.flush();
    entityManager.clear();
    return portRepository.findByOwnerItemId(item.getId());
  }

  /**
   * Reads the row ids of an item's stored ports.
   *
   * @param item the item
   * @return the ids
   */
  private @NotNull Set<UUID> portIds(@NotNull GameItem item) {
    return ports(item).stream().map(GameItemLoadoutPort::getId).collect(Collectors.toSet());
  }

  /**
   * Finds a port by its name and parent.
   *
   * @param ports the ports
   * @param name the port name
   * @param parent the parent port, or {@code null} for a top-level port
   * @return the port
   */
  private static @NotNull GameItemLoadoutPort port(
      @NotNull List<GameItemLoadoutPort> ports,
      @NotNull String name,
      @Nullable GameItemLoadoutPort parent) {
    UUID parentId = parent == null ? null : parent.getId();
    return ports.stream()
        .filter(p -> name.equals(p.getName()))
        .filter(p -> parentId == null ? p.getParentId() == null : parentId.equals(p.getParentId()))
        .findFirst()
        .orElseThrow();
  }

  @Test
  void anItemsTreeIsStoredWithItsOccupantsAndTheDisplayNamesOfItsKeys() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "Shield");
    GameItem gimbal = item(GIMBAL, "Gimbal Mount S4");

    runs.apply(P4kTestCatalogues.bytes(withShieldLoadout()), false);
    List<GameItemLoadoutPort> ports = ports(shield);

    assertThat(ports).hasSize(TREE_PORTS);
    GameItemLoadoutPort nose = port(ports, "hardpoint_weapon_class2_nose", null);
    assertThat(nose.getOwnerItemId()).isEqualTo(shield.getId());
    assertThat(nose.getGameItemId()).isEqualTo(gimbal.getId());
    assertThat(nose.getTypes()).containsExactly("Turret.Gun", "Turret.GunTurret", "WeaponGun.Gun");
    assertThat(nose.getDisplayNameEn()).isNull();
    assertThat(nose.getMountEditability()).isEqualTo(P4kPortEditability.EDITABLE);
    assertThat(nose.getMountSwapOnly()).isFalse();
    assertThat(nose.getVisibility()).isEqualTo(P4kPortVisibility.VISIBLE);
    GameItemLoadoutPort gun = port(ports, "hardpoint_class_2", nose);
    assertThat(gun.getDisplayNameKey()).isEqualTo(SLOT_KEY);
    assertThat(gun.getDisplayNameEn()).isEqualTo("Weapon Slot");
    assertThat(gun.getDisplayNameDe()).isEqualTo("Waffenplatz");
    assertThat(gun.getP4kValueOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(digestRepository.existsById(shield.getId())).isTrue();
  }

  @Test
  void theItemPageShowsTheFittablePortsWithTheirOccupantsAndNames() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "Shield");
    GameItem gimbal = item(GIMBAL, "Gimbal Mount S4");
    runs.apply(P4kTestCatalogues.bytes(withShieldLoadout()), false);
    entityManager.flush();
    entityManager.clear();

    List<ItemLoadoutPortDto> ports = detailsService.get(shield.getId()).loadoutPorts();

    assertThat(ports)
        .extracting(ItemLoadoutPortDto::name)
        .doesNotContain("hardpoint_cooler_left")
        .contains("hardpoint_weapon_class2_nose");
    ItemLoadoutPortDto nose =
        ports.stream()
            .filter(p -> "hardpoint_weapon_class2_nose".equals(p.name()))
            .findFirst()
            .orElseThrow();
    assertThat(nose.minSize()).isEqualTo(4);
    assertThat(nose.occupant())
        .isEqualTo(new ItemLoadoutOccupantDto(GIMBAL, gimbal.getId(), "Gimbal Mount S4"));
    assertThat(nose.ports())
        .singleElement()
        .satisfies(gun -> {
          assertThat(gun.displayName()).isEqualTo("Weapon Slot");
          assertThat(gun.displayNameDe()).isEqualTo("Waffenplatz");
          assertThat(gun.occupant()).isEqualTo(new ItemLoadoutOccupantDto(GATLING, null, null));
        });
  }

  @Test
  void anEncryptedDisplayTextMakesItsPortEncrypted() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "Shield");
    ObjectNode root = withShieldLoadout();
    ArrayNode texts = P4kReducedRecords.rows(root, P4kReducedRecords.GAME_TEXTS);
    ((ObjectNode) texts.get(texts.size() - 1))
        .putObject("key")
        .put("state", "present")
        .put("value", SLOT_KEY)
        .put("containsEncryptedSource", true);

    runs.apply(P4kTestCatalogues.bytes(root), false);
    List<GameItemLoadoutPort> ports = ports(shield);

    GameItemLoadoutPort nose = port(ports, "hardpoint_weapon_class2_nose", null);
    assertThat(port(ports, "hardpoint_class_2", nose).getP4kValueOrigin())
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void anItemTheImportCannotMatchGetsNoTree() {
    runs.apply(P4kTestCatalogues.bytes(withShieldLoadout()), false);
    entityManager.flush();

    assertThat(portRepository.count()).isZero();
    assertThat(digestRepository.count()).isZero();
  }

  @Test
  void anUnchangedApplyKeepsTheTree_andAChangedDisplayTextRewritesIt() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "Shield");
    runs.apply(P4kTestCatalogues.bytes(withShieldLoadout()), false);
    Set<UUID> first = portIds(shield);

    runs.apply(P4kTestCatalogues.bytes(withShieldLoadout()), false);
    Set<UUID> kept = portIds(shield);
    ObjectNode renamed = withItemLoadout(P4kTestCatalogues.tree(), P4kTestCatalogues.SHIELD);
    P4kReducedRecords.gameText(renamed, SLOT_KEY, "Weapon Slot", "Waffensteckplatz");
    runs.apply(P4kTestCatalogues.bytes(renamed), false);
    List<GameItemLoadoutPort> rewritten = ports(shield);

    assertThat(first).hasSize(TREE_PORTS);
    assertThat(kept).isEqualTo(first);
    assertThat(rewritten)
        .hasSize(TREE_PORTS)
        .extracting(GameItemLoadoutPort::getId)
        .doesNotContainAnyElementsOf(first);
    GameItemLoadoutPort nose = port(rewritten, "hardpoint_weapon_class2_nose", null);
    assertThat(port(rewritten, "hardpoint_class_2", nose).getDisplayNameDe())
        .isEqualTo("Waffensteckplatz");
  }

  @Test
  void aShipOnlySelectionKeepsTheTreesOfUnlistedItems_everyLoadoutRemovesThem() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "Shield");
    GameItem cooler = item(P4kTestCatalogues.COOLER, "Cooler");
    runs.apply(P4kTestCatalogues.bytes(withShieldLoadout()), false);
    ObjectNode coolerOnly = withItemLoadout(P4kTestCatalogues.tree(), P4kTestCatalogues.COOLER);
    P4kTestCatalogues.withSelection(coolerOnly, P4kReducedRecords.LOADOUTS, "shipAndVehicleRoots");

    runs.apply(P4kTestCatalogues.bytes(coolerOnly), false);

    assertThat(ports(shield)).hasSize(TREE_PORTS);

    runs.apply(
        P4kTestCatalogues.bytes(
            P4kTestCatalogues.withSelection(coolerOnly, P4kReducedRecords.LOADOUTS, "all")),
        false,
        true);

    assertThat(ports(shield)).isEmpty();
    assertThat(digestRepository.existsById(shield.getId())).isFalse();
    assertThat(ports(cooler)).hasSize(TREE_PORTS);
  }

  @Test
  void aCompleteRunThatListsNoItemLoadoutRemovesNothing() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "Shield");
    runs.apply(P4kTestCatalogues.bytes(withShieldLoadout()), false);

    runs.apply(
        P4kTestCatalogues.bytes(
            P4kTestCatalogues.withSelection(
                P4kTestCatalogues.tree(), P4kReducedRecords.LOADOUTS, "all")),
        false);

    assertThat(ports(shield)).hasSize(TREE_PORTS);
  }

  @Test
  void aCompleteRunKeepsTheTreesOfTheItemsItLists() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "Shield");
    ObjectNode everyLoadout =
        P4kTestCatalogues.withSelection(withShieldLoadout(), P4kReducedRecords.LOADOUTS, "all");

    runs.apply(P4kTestCatalogues.bytes(everyLoadout), false);
    Set<UUID> first = portIds(shield);
    runs.apply(P4kTestCatalogues.bytes(everyLoadout), false);

    assertThat(first).hasSize(TREE_PORTS);
    assertThat(portIds(shield)).isEqualTo(first);
  }

  @Test
  void anItemLoadoutWithIssuesIsReportedUnderItsItem_andAPreviewStoresNothing() {
    item(P4kTestCatalogues.SHIELD, "Shield");
    ObjectNode root = withShieldLoadout();
    shieldLoadout(root).putArray("issues").add("unknown_class");

    List<P4kImportChange> changes = runs.previewWithReport(P4kTestCatalogues.bytes(root)).changes();

    assertThat(changes)
        .filteredOn(c -> c.getChangeType() == P4kChangeType.LOADOUT_ISSUES)
        .filteredOn(c -> P4kTestCatalogues.SHIELD.equals(c.getGuid()))
        .singleElement()
        .satisfies(c -> {
          assertThat(c.getKind()).isEqualTo(P4kKind.ITEM);
          assertThat(c.getOldValue()).isEqualTo("unknown_class");
        });
    entityManager.flush();
    assertThat(portRepository.count()).isZero();
    assertThat(digestRepository.count()).isZero();
  }

  @Test
  void aMergeRepointsTheOccupant_andLetsTheNextApplyRewriteTheTree() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "Shield");
    GameItem retired = item(GIMBAL, "Gimbal Mount S4");
    GameItem survivor = item(UUID.randomUUID(), "Gimbal Mount S4 (Wiki)");
    runs.apply(P4kTestCatalogues.bytes(withShieldLoadout()), false);
    entityManager.flush();

    reassignments.itemLoadoutPorts(retired.getId(), survivor.getId());

    assertThat(port(ports(shield), "hardpoint_weapon_class2_nose", null).getGameItemId())
        .isEqualTo(survivor.getId());
    assertThat(digestRepository.existsById(shield.getId())).isFalse();
  }

  @Test
  void aMergeMovesTheRetiredItemsTreeOntoASurvivorWithoutOne() {
    GameItem retired = item(P4kTestCatalogues.SHIELD, "Shield");
    GameItem survivor = item(UUID.randomUUID(), "Shield (Wiki)");
    runs.apply(P4kTestCatalogues.bytes(withShieldLoadout()), false);
    entityManager.flush();

    int moved = reassignments.itemLoadoutTree(retired.getId(), survivor.getId());

    assertThat(moved).isEqualTo(TREE_PORTS);
    assertThat(ports(survivor)).hasSize(TREE_PORTS);
    assertThat(ports(retired)).isEmpty();
    assertThat(digestRepository.existsById(survivor.getId())).isTrue();
    assertThat(digestRepository.existsById(retired.getId())).isFalse();
  }

  @Test
  void aMergeKeepsTheSurvivorsOwnTree() {
    GameItem retired = item(P4kTestCatalogues.SHIELD, "Shield");
    GameItem survivor = item(UUID.randomUUID(), "Shield (Wiki)");
    runs.apply(P4kTestCatalogues.bytes(withShieldLoadout()), false);
    entityManager.flush();
    GameItemLoadoutPort own = new GameItemLoadoutPort();
    own.setId(UUID.randomUUID());
    own.setOwnerItemId(survivor.getId());
    own.setPosition(0);
    own.setName("hardpoint_own");
    own.setTypes(List.of("Shield"));
    own.setFlags(List.of());
    own.setPortTags(List.of());
    own.setRequiredTags(List.of());
    entityManager.persist(own);
    entityManager.flush();

    int moved = reassignments.itemLoadoutTree(retired.getId(), survivor.getId());

    assertThat(moved).isZero();
    assertThat(ports(survivor))
        .extracting(GameItemLoadoutPort::getName)
        .containsExactly("hardpoint_own");
    assertThat(ports(retired)).hasSize(TREE_PORTS);
  }
}
