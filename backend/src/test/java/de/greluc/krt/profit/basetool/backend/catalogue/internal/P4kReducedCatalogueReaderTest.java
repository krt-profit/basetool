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

import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin.UNENCRYPTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.sun.management.ThreadMXBean;
import de.greluc.krt.profit.basetool.backend.catalogue.api.DamageByType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintPoolDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintPoolSlot;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintRewardSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormat;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContentTooLargeException;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractScenarioDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kFactionReputationDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kFriendlyFireOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameFactionDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemTags;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPledgeSnapshot;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationContextDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationPerk;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationPerkListDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationScopeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationStandingDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kResourceTypeCargoContainer;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kResourceTypeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStorePledge;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStorePledges;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStarmapObjectDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStorageRegistration;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStreamedRowLimit;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kUnreadKey;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedCatalogueReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The head of the reduced catalogue: which files it recognises, which kinds a reduced export lists
 * completely (REQ-P4K-001, REQ-P4K-003), how it reads the storage registrations (REQ-P4K-083), the
 * items' attachment tags (REQ-P4K-102) and the reputation records with the fields it keeps of the
 * contracts (REQ-P4K-089).
 */
class P4kReducedCatalogueReaderTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** The fixture's countermeasure launcher. */
  private static final String CHAFF_LAUNCHER = "8eed19d9-064d-4f69-b985-919fbf84f2b0";

  /** The fixture's laser cannon, whose attachment carries tags and required tags. */
  private static final UUID LASER_CANNON = UUID.fromString("00ab31a0-7de2-44f7-a567-7ff88fdbad49");

  /** The record index of the ammunition the countermeasure launcher selects. */
  private static final long CHAFF_AMMUNITION = 79_764L;

  /** The contracts, of which the reader keeps the reputation gains and the release flags. */
  private static final String CONTRACTS = "projections.contracts";

  /** The text a padded field holds until {@link #padded} replaces it. */
  private static final String PADDING_MARK = "padding-mark";

  /** The GUID of the Foxwell patrol contract, which has one sub contract. */
  private static final String FOXWELL_CONTRACT = "501df9ce-0359-4492-80aa-cf5a746bbf9b";

  /** The sub-contract GUID of the Foxwell patrol's sub contract. */
  private static final String FOXWELL_SUB_CONTRACT = "8f5ed9e1-04e9-4f26-b127-90d909bee025";

  /** The GUID of a contract with blueprint rewards, two reputation gains and a requirement. */
  private static final String BATTAGLIA = "b74ed677-1f03-4e8e-abed-8896d3bc0e2d";

  /** A field of a contract row that no part keeps. */
  private static final String SKIPPED_CONTRACT_FIELD = "cooldownLayers";

  private static final String STANDINGS = "definitions.reputationStandings";
  private static final String SCOPES = "definitions.reputationScopes";
  private static final String FACTION_REPUTATIONS = "definitions.factionReputations";
  private static final String FACTIONS = "definitions.factions";
  private static final String PERK_LISTS = "definitions.reputationPerks";
  private static final String GUID = "guid";
  private static final String GUILD = "6fe6526a-4ae0-44ec-a5b7-4a1a7f8bdc97";
  private static final String GUILD_STEWARD = "177eb8d1-729a-4867-a164-a083153b30af";
  private static final String GUILD_SCOPE = "d1eb915e-95c8-43a7-b5c7-a612bb7a16c9";
  private static final String GUILD_CONTEXT = "72566f62-dff6-41d7-9267-974c0498abe8";
  private static final String WAYFARERS = "f9a36b95-12b8-4fe3-a465-cec1d548c94b";
  private static final String DEFENSE_FORCE = "c618bb17-61cb-462c-8b51-8d4dfcb527de";
  private static final String BLACJAC = "01bcfe41-40d7-48a6-bab2-eac7d902e9b2";
  private static final String WIKELO = "3d1543be-bfb7-471e-b985-ef34a7a711b0";

  private static final String ORE_TUNGSTEN = "addc9aa4-5d2d-4c0d-b01b-ad2b2e50a5d6";
  private static final String ENCRYPTED_MARKER = "containsEncryptedSource";

  /** The zeros of a padding array: 16 MiB of JSON, an array of eight million nodes as a tree. */
  private static final int PADDING_ELEMENTS = 8 * 1024 * 1024;

  private final P4kReducedCatalogueReader reader = P4kTestCatalogues.reader();

  @NotNull
  private P4kCatalogueHead head(@NotNull JsonNode root) {
    return reader.readHead(new ByteArrayInputStream(P4kTestCatalogues.bytes(root)));
  }

  @NotNull
  private P4kCatalogue read(@NotNull JsonNode root) {
    return reader.read(new ByteArrayInputStream(P4kTestCatalogues.bytes(root)), Long.MAX_VALUE);
  }

  @Test
  void aReducedExport_isRecognised_aVersion2CatalogueIsNot() {
    ObjectNode version2 = MAPPER.createObjectNode().put("schemaVersion", 2);
    version2.putObject("source").put("channel", "LIVE");
    version2.putArray("items");

    assertThat(head(P4kTestCatalogues.reducedTree()).format())
        .isEqualTo(P4kCatalogueFormat.REDUCED_V1);
    assertThat(head(version2).format()).isNull();
  }

  @Test
  void aCompleteReducedExport_listsEveryKindCompletely() {
    P4kCatalogueHead head = read(P4kTestCatalogues.reducedTree()).head();

    assertThat(head.exportComplete()).isTrue();
    assertThat(P4kKind.values())
        .allSatisfy(kind -> assertThat(head.isComplete(kind)).as(kind.name()).isTrue());
    assertThat(head.isComplete(P4kCatalogue.LOADOUTS)).isTrue();
    assertThat(head.isComplete(P4kCatalogue.PAINTS)).isTrue();
    assertThat(head.isComplete(P4kCatalogue.STORAGE_REGISTRATIONS)).isTrue();
    assertThat(head.isComplete(P4kCatalogue.EARNED_SCOPES)).isTrue();
  }

  @Test
  void aRestrictedInventorySelection_leavesOnlyTheStorageRegistrationsPartial() {
    ObjectNode root =
        P4kTestCatalogues.withSelection(
            P4kTestCatalogues.reducedTree(), "placements.locationInventories", "explicit");

    P4kCatalogueHead head = read(root).head();

    assertThat(head.isComplete(P4kCatalogue.STORAGE_REGISTRATIONS)).isFalse();
    assertThat(P4kKind.values())
        .allSatisfy(kind -> assertThat(head.isComplete(kind)).as(kind.name()).isTrue());
  }

  @Test
  void theSlotsOfAnObject_foldIntoOneRegistration_andARedirectNamesItsInventory() {
    ObjectNode root =
        P4kStorageRows.withInventories(
            P4kTestCatalogues.reducedTree(),
            P4kStorageRows.inventory(
                P4kStorageRows.slots(
                    P4kStorageRows.slot(P4kStorageRows.REST_STOP, false, false, false),
                    P4kStorageRows.slot(UUID.randomUUID(), true, true, false)),
                P4kStorageRows.redirects(
                    P4kStorageRows.redirect(P4kStorageRows.PYRO_STAR, P4kStorageRows.REST_STOP))),
            P4kStorageRows.inventory(
                P4kStorageRows.slots(
                    P4kStorageRows.slot(P4kStorageRows.REST_STOP, true, null, false)),
                P4kStorageRows.redirects()));

    Map<String, P4kStarmapObjectDto> objects =
        read(root).starmapObjects().stream()
            .collect(Collectors.toMap(P4kStarmapObjectDto::guid, object -> object));

    P4kStarmapObjectDto restStop = objects.get(P4kStorageRows.REST_STOP.toString());
    P4kStarmapObjectDto star = objects.get(P4kStorageRows.PYRO_STAR.toString());
    assertThat(restStop.storage().value())
        .isEqualTo(new P4kStorageRegistration(2, true, null, false));
    assertThat(restStop.storageInventoryGuid().value()).isNull();
    assertThat(star.storage().value()).isNull();
    assertThat(star.parsedStorageInventoryGuid()).isEqualTo(P4kStorageRows.REST_STOP);
  }

  @Test
  void aRestrictedSelection_makesOnlyTheKindsBuiltFromItPartial() {
    ObjectNode root =
        P4kTestCatalogues.withSelection(
            P4kTestCatalogues.reducedTree(), "configurations.weaponActions", "explicit");

    P4kCatalogueHead head = read(root).head();

    assertThat(head.isComplete(P4kKind.ITEM)).isFalse();
    assertThat(P4kKind.values())
        .filteredOn(kind -> kind != P4kKind.ITEM)
        .allSatisfy(kind -> assertThat(head.isComplete(kind)).as(kind.name()).isTrue());
  }

  @ParameterizedTest
  @ValueSource(strings = {"available", "absent", "unavailable"})
  void aDatasetWithoutRows_isEmpty_whateverItsSelectionSays(String availability) {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.rows(root, "configurations.ifcs").removeAll();
    P4kReducedRecords.available(root, "configurations.ifcs", availability);

    P4kCatalogueHead head = read(root).head();

    assertThat(head.isComplete(P4kCatalogue.FLIGHT_CONTROLLERS)).isFalse();
    assertThat(head.isComplete(P4kCatalogue.PILOT_CONTROL)).isTrue();
  }

  @Test
  void aDatasetTheExportCouldNotRead_isNotComplete_evenWithRows() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.available(root, "configurations.ifcs", "unavailable");

    assertThat(read(root).head().isComplete(P4kCatalogue.FLIGHT_CONTROLLERS)).isFalse();
  }

  @Test
  void aKindWithAnEmptySource_isNotComplete() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.rows(root, "configurations.quantumDrives").removeAll();

    P4kCatalogueHead head = read(root).head();

    assertThat(head.isComplete(P4kKind.ITEM)).isFalse();
    assertThat(head.isComplete(P4kKind.SHIP)).isTrue();
  }

  @Test
  void loadoutsWithoutARow_areNotComplete() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.rows(root, P4kReducedRecords.LOADOUTS).removeAll();

    P4kCatalogueHead head = read(root).head();

    assertThat(head.isComplete(P4kCatalogue.LOADOUTS)).isFalse();
    assertThat(head.isComplete(P4kCatalogue.DEFAULT_MOUNTS)).isFalse();
  }

  @Test
  void theLoadoutsOfShipAndVehicleRoots_areComplete_anyOtherRestrictionIsNot() {
    assertThat(
            read(P4kTestCatalogues.withSelection(
                    P4kTestCatalogues.reducedTree(), "loadouts", "shipAndVehicleRoots"))
                .head()
                .isComplete(P4kCatalogue.LOADOUTS))
        .isTrue();
    assertThat(
            read(P4kTestCatalogues.withSelection(
                    P4kTestCatalogues.reducedTree(), "loadouts", "explicit"))
                .head()
                .isComplete(P4kCatalogue.LOADOUTS))
        .isFalse();
  }

  @Test
  void theItemLoadouts_areCompleteOnlyWhenEveryLoadoutIsListed() {
    P4kCatalogueHead every =
        read(P4kTestCatalogues.withSelection(P4kTestCatalogues.reducedTree(), "loadouts", "all"))
            .head();
    P4kCatalogueHead shipRoots =
        read(P4kTestCatalogues.withSelection(
                P4kTestCatalogues.reducedTree(), "loadouts", "shipAndVehicleRoots"))
            .head();

    assertThat(every.isComplete(P4kCatalogue.ITEM_LOADOUTS)).isTrue();
    assertThat(every.isComplete(P4kCatalogue.LOADOUTS)).isTrue();
    assertThat(shipRoots.isComplete(P4kCatalogue.ITEM_LOADOUTS)).isFalse();
    assertThat(shipRoots.isComplete(P4kCatalogue.LOADOUTS)).isTrue();
  }

  @Test
  void anIncompleteExport_listsNoKindCompletely() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ((ObjectNode) root.get("catalog").get("source")).put("encryptedEntriesUnread", 1);

    P4kCatalogueHead head = read(root).head();

    assertThat(head.exportComplete()).isFalse();
    assertThat(P4kKind.values())
        .allSatisfy(kind -> assertThat(head.isComplete(kind)).as(kind.name()).isFalse());
  }

  @Test
  void thePledgeDataset_isReadWithItsSnapshot_andCompleteForReviewedCandidates() {
    P4kCatalogue catalogue = read(P4kTestCatalogues.reducedTree());

    P4kShipStorePledges pledges = catalogue.shipStorePledges();
    assertThat(pledges.snapshot())
        .isEqualTo(
            new P4kPledgeSnapshot(
                "https://robertsspaceindustries.com/ship-matrix/index",
                "ebd0549ca188d5c233b7cd82d79ccc8ebfc6f1bc7fd586b33a376780194a33d6",
                "2026-10-28",
                "2026-11-24",
                1,
                "reviewedCandidates"));
    assertThat(pledges.rows())
        .hasSize(27)
        .startsWith(new P4kShipStorePledge(36, "Merchantman", "Merchantman", "BANU", "in-concept"))
        .contains(new P4kShipStorePledge(86, "Hull-D", "Hull D", "MISC", "in-concept"));
    assertThat(catalogue.records(P4kKind.SHIP_PLEDGE)).isEqualTo(pledges.rows());
    assertThat(catalogue.head().isComplete(P4kKind.SHIP_PLEDGE)).isTrue();
  }

  @Test
  void aSnapshotOfAnotherScope_leavesOnlyThePledgeDatasetPartial() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ((ObjectNode) pledgeDataset(root).get("snapshot")).put("scope", "sampledCandidates");

    P4kCatalogue catalogue = read(root);

    assertThat(catalogue.shipStorePledges().rows()).hasSize(27);
    assertThat(catalogue.head().isComplete(P4kKind.SHIP_PLEDGE)).isFalse();
    assertThat(P4kKind.values())
        .filteredOn(kind -> kind != P4kKind.SHIP_PLEDGE)
        .allSatisfy(kind -> assertThat(catalogue.head().isComplete(kind)).as(kind.name()).isTrue());
  }

  @Test
  void aCatalogueWithoutThePledgeDataset_holdsNone_andItIsNotComplete() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ((ObjectNode) root.get("catalog")).remove("shipStorePledges");

    P4kCatalogue catalogue = read(root);

    assertThat(catalogue.shipStorePledges()).isSameAs(P4kShipStorePledges.ABSENT);
    assertThat(catalogue.records(P4kKind.SHIP_PLEDGE)).isEmpty();
    assertThat(catalogue.head().isComplete(P4kKind.SHIP_PLEDGE)).isFalse();
    assertThat(catalogue.head().isComplete(P4kKind.SHIP)).isTrue();
  }

  @Test
  void aPledgeDatasetWithoutSnapshot_isNoDataset() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    pledgeDataset(root).remove("snapshot");

    P4kCatalogue catalogue = read(root);

    assertThat(catalogue.shipStorePledges()).isSameAs(P4kShipStorePledges.ABSENT);
    assertThat(catalogue.head().isComplete(P4kKind.SHIP_PLEDGE)).isFalse();
  }

  @Test
  void thePledgeRowsBeforeTheSnapshot_readAlike() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ObjectNode dataset = pledgeDataset(root);
    ObjectNode reordered = MAPPER.createObjectNode();
    reordered.set("rows", dataset.get("rows"));
    reordered.set("snapshot", dataset.get("snapshot"));
    ((ObjectNode) root.get("catalog")).set("shipStorePledges", reordered);

    assertThat(read(root).shipStorePledges())
        .isEqualTo(read(P4kTestCatalogues.reducedTree()).shipStorePledges());
  }

  @Test
  void aRepeatedAmmunitionRow_keepsTheDamageOfTheFirst() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ArrayNode rows = rows(root, "definitions.ammoDefinitions");
    ObjectNode first = null;
    for (JsonNode row : rows) {
      if (row.path("recordIndex").path("value").asLong() == CHAFF_AMMUNITION) {
        first = ((ObjectNode) row).set("projectileParams", bullet(10));
      }
    }
    assertThat(first).isNotNull();
    rows.add(first.deepCopy().set("projectileParams", bullet(99)));

    P4kItemStats.Weapon weapon =
        read(root).items().stream()
            .filter(item -> CHAFF_LAUNCHER.equals(item.guid()))
            .map(item -> Objects.requireNonNull(item.stats()).weapon())
            .findFirst()
            .orElseThrow();

    assertThat(Objects.requireNonNull(weapon).ammo())
        .isEqualTo(new P4kItemStats.Ammo(new DamageByType(10.0, null, null, null, null, null)));
  }

  @Test
  void theAttachmentsTags_areReadAsTheCatalogueSpellsThem() {
    assertThat(item(read(P4kTestCatalogues.reducedTree()), LASER_CANNON).tags())
        .isEqualTo(
            new P4kSourced<>(
                new P4kItemTags(
                    List.of("VNCL", "LaserCannon", "flightReady", "weaponMountUsable"),
                    List.of("VNCL_Scythe_Base"),
                    P4kValueOrigin.UNENCRYPTED),
                P4kValueOrigin.UNENCRYPTED));
  }

  @Test
  void aTagText_isSplitAtItsWhitespace_withoutRepeats_andABlankOneHoldsNoTag() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ObjectNode attachment = P4kReducedRecords.attachment(root, LASER_CANNON);
    cell(attachment, "tags").put("value", " VNCL  LaserCannon\tVNCL flightReady ");
    cell(attachment, "requiredTags").put("value", "");

    P4kItemTags tags = item(read(root), LASER_CANNON).tags().value();

    assertThat(tags).isNotNull();
    assertThat(tags.tags()).containsExactly("VNCL", "LaserCannon", "flightReady");
    assertThat(tags.requiredTags()).isEmpty();
  }

  @Test
  void anEncryptedTagText_marksTheTagsEncrypted() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    cell(P4kReducedRecords.attachment(root, LASER_CANNON), "requiredTags")
        .put("containsEncryptedSource", true);

    P4kItemTags tags = item(read(root), LASER_CANNON).tags().value();

    assertThat(tags).isNotNull();
    assertThat(tags.origin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @ParameterizedTest
  @ValueSource(strings = {"tags", "requiredTags"})
  void aTagTextWithoutValue_statesNoTags(String field) {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    cell(P4kReducedRecords.attachment(root, LASER_CANNON), field)
        .put("state", "absent")
        .putNull("value");

    assertThat(item(read(root), LASER_CANNON).tags()).isEqualTo(P4kSourced.missing(P4kGap.UNKNOWN));
  }

  @ParameterizedTest
  @ValueSource(strings = {"tags", "requiredTags"})
  void aTagTextNobodyCanRead_makesTheTagsUnreadable(String field) {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    P4kReducedRecords.attachment(root, LASER_CANNON).put(field, 5);

    assertThat(item(read(root), LASER_CANNON).tags())
        .isEqualTo(P4kSourced.missing(P4kGap.UNREADABLE));
  }

  @ParameterizedTest
  @CsvSource({
    "definitions.damageResistanceMacros, source",
    "definitions.starmapTypes, guid",
    "placements.starmapPlacements, objectGuid"
  })
  void aRowRepeatedForTheSameKey_changesNothing(String path, String key) {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ArrayNode rows = rows(root, path);
    assertThat(rows).as(path).isNotEmpty();
    List<JsonNode> repeats = new ArrayList<>();
    for (JsonNode row : rows) {
      ObjectNode repeat = MAPPER.createObjectNode();
      row.propertyNames().forEach(repeat::putNull);
      repeats.add(repeat.set(key, row.get(key).deepCopy()));
    }
    rows.addAll(repeats);

    assertThat(read(root))
        .usingRecursiveComparison()
        .isEqualTo(read(P4kTestCatalogues.reducedTree()));
  }

  @ParameterizedTest
  @EnumSource(mode = EnumSource.Mode.EXCLUDE, names = "SHIP_PLEDGE")
  void ofSeveralRecordsOfOneGuid_theFirstCounts_andTheHeadCountsTheOthers(P4kKind kind) {
    ObjectNode root = P4kTestCatalogues.tree();
    int listed = read(root).records(kind).size();
    int repeats = P4kRepeatedRecords.repeat(root, kind);

    P4kCatalogue catalogue = read(root);

    assertThat(catalogue.head().repeatedRecords()).isEqualTo(Map.of(kind, repeats));
    assertThat(catalogue.records(kind))
        .hasSize(listed)
        .isNotEmpty()
        .noneMatch(
            record -> String.valueOf(record.className()).endsWith(P4kRepeatedRecords.SECOND));
  }

  @Test
  void theFactionReputations_earnTheScopesOfTheirReleasedContractsOnly() {
    P4kReputationCatalogue reputation = read(P4kTestCatalogues.reducedTree()).reputation();

    assertThat(reputation.standings()).hasSize(16);
    assertThat(reputation.scopes()).hasSize(2);
    assertThat(reputation.contexts()).hasSize(2);
    assertThat(reputation.factionReputations())
        .extracting(
            P4kFactionReputationDto::className, faction -> faction.earnedScopeGuids().value())
        .containsExactlyInAnyOrder(
            tuple("FactionReputation_Lawful_BountyHuntersGuild", List.of()),
            tuple("FactionReputation_CDF", List.of()),
            tuple(
                "FactionReputation_Lawful_UnitedWayfarersClub",
                List.of("d31bd373-35ab-4ea4-b0a7-0ccc867ef082")));
  }

  @Test
  void aContractThatDoesNotTellItsGains_leavesEveryFactionsEarnedScopesUnknown() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ((ObjectNode) P4kReducedRecords.rows(root, CONTRACTS).get(0)).remove("reputationGains");

    assertThat(read(root).reputation().factionReputations())
        .extracting(faction -> faction.earnedScopeGuids().gap())
        .containsOnly(P4kGap.UNKNOWN);
  }

  @Test
  void theFactionsAndThePerkLists_areReadWithTheirLinksTextsAndPerks() {
    P4kReputationCatalogue reputation = read(P4kTestCatalogues.reducedTree()).reputation();

    assertThat(reputation.gameFactions()).hasSize(5);
    P4kGameFactionDto blacJac =
        reputation.gameFactions().stream()
            .filter(faction -> "Faction_LawfulSecurity_BlacJac".equals(faction.className()))
            .findFirst()
            .orElseThrow();
    assertThat(blacJac.nameEn()).isEqualTo("BlacJac");
    assertThat(blacJac.factionType().value()).isEqualTo("PrivateSecurity");
    assertThat(blacJac.defaultReaction().value()).isEqualTo("Neutral");
    assertThat(blacJac.ableToArrest().value()).isTrue();
    assertThat(blacJac.noLegalRights().value()).isFalse();
    assertThat(blacJac.allyGuids().value()).containsExactly("ab3bd2c5-60c2-4763-8589-0b0a318cf9b8");
    assertThat(blacJac.enemyGuids().value())
        .containsExactly("06f294ce-5a79-49c3-88b9-e6ba023887a4");
    assertThat(blacJac.friendlyFire().value())
        .containsExactly(new P4kFriendlyFireOverride("Neutral", false, UNENCRYPTED));
    assertThat(blacJac.factionReputationGuid().value()).isNull();

    assertThat(reputation.perkLists())
        .extracting(
            P4kReputationPerkListDto::className,
            list -> Objects.requireNonNull(list.perks().value()).size())
        .containsExactlyInAnyOrder(
            tuple("PerkReputationList_TEMPLATE", 0), tuple("PerkReputationList_Wikelo", 5));
    P4kReputationPerk helmet =
        reputation.perkLists().stream()
            .filter(list -> "PerkReputationList_Wikelo".equals(list.className()))
            .findFirst()
            .orElseThrow()
            .perks()
            .map(List::getFirst)
            .value();
    assertThat(helmet.scopeGuid()).isEqualTo("041cce33-d883-4d0b-8ae6-2f4928f2e590");
    assertThat(helmet.standingGuid()).isEqualTo("c7709b23-ddf7-4f3a-8ac9-fb4e0821d6b8");
    assertThat(helmet.perkType()).isEqualTo("SPerkParamsItem");
    assertThat(helmet.perkName()).isEqualTo("Helmet");
    assertThat(P4kLocalisedText.enOf(helmet.name())).isEqualTo("Expo-hall Day 01");
    assertThat(P4kLocalisedText.enOf(helmet.description())).isNull();
    assertThat(helmet.rewardItemGuid()).isEqualTo("6e0b78ef-3bab-49d1-abb0-aa8f092918de");
    assertThat(helmet.origin()).isEqualTo(UNENCRYPTED);
  }

  @Test
  void aPerksOrigin_leavesOutAMissingReward_andAnUnreadableOneMakesTheListUnreadable() {
    assertThat(wikelosPerksWithReward(encryptedCell("absent")).map(List::getFirst).value())
        .extracting(P4kReputationPerk::rewardItemGuid, P4kReputationPerk::origin)
        .containsExactly(null, UNENCRYPTED);
    P4kSourced<List<P4kReputationPerk>> unread =
        wikelosPerksWithReward(encryptedCell("unreadable"));
    assertThat(unread.value()).isNull();
    assertThat(unread.gap()).isEqualTo(P4kGap.UNREADABLE);
  }

  /**
   * Builds a cell without a value whose source is encrypted.
   *
   * @param state the cell's state
   * @return the cell
   */
  private static ObjectNode encryptedCell(String state) {
    return P4kCells.withState(state).put("containsEncryptedSource", true);
  }

  /**
   * Reads the perks of Wikelo's list with another reward cell on the first.
   *
   * @param reward the reward cell
   * @return the perks
   */
  private P4kSourced<List<P4kReputationPerk>> wikelosPerksWithReward(ObjectNode reward) {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ObjectNode list =
        P4kReducedRecords.row(
            root, "definitions.reputationPerks", "className", "PerkReputationList_Wikelo");
    ObjectNode entry =
        (ObjectNode) P4kReducedRecords.value(P4kReducedRecords.value(list.get("perks")).get(0));
    ((ObjectNode) P4kReducedRecords.value(entry.get("perk")).get("details"))
        .set("rewardItem", reward);
    return read(root).reputation().perkLists().stream()
        .filter(perks -> "PerkReputationList_Wikelo".equals(perks.className()))
        .findFirst()
        .orElseThrow()
        .perks();
  }

  @Test
  void theReputationRecords_carryTheOriginsTheirCellsState() {
    P4kReputationCatalogue reputation = read(P4kTestCatalogues.reducedTree()).reputation();

    P4kReputationStandingDto steward = standing(reputation, GUILD_STEWARD);
    assertThat(steward.identityOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(steward.recordName())
        .isEqualTo(new P4kSourced<>("BountyHunter_MasterAgent_BountyHuntersGuild", UNENCRYPTED));
    assertThat(steward.minReputation()).isEqualTo(new P4kSourced<>(480_000L, UNENCRYPTED));
    assertThat(steward.gated()).isEqualTo(new P4kSourced<>(false, UNENCRYPTED));
    assertThat(steward.driftTimeHours()).isEqualTo(new P4kSourced<>(0.0, UNENCRYPTED));
    P4kReputationScopeDto scope = scope(reputation, GUILD_SCOPE);
    assertThat(scope.standingGuids().value()).hasSize(8);
    assertThat(scope.standingGuids().origin()).isEqualTo(UNENCRYPTED);
    assertThat(scope.initialReputation()).isEqualTo(new P4kSourced<>(0L, UNENCRYPTED));
    P4kReputationContextDto context = context(reputation, GUILD_CONTEXT);
    assertThat(context.scopeGuids().origin()).isEqualTo(UNENCRYPTED);
    assertThat(context.primaryScopeGuid())
        .isEqualTo(new P4kSourced<>("f340b011-c40c-4229-b9c1-ce6a3eb1df77", UNENCRYPTED));
    assertThat(faction(reputation, WAYFARERS).earnedScopeGuids().origin())
        .as("every gain naming the faction and its contract's flags are marked unencrypted")
        .isEqualTo(UNENCRYPTED);
    assertThat(faction(reputation, DEFENSE_FORCE).earnedScopeGuids().origin())
        .as("no gain names the faction, so nothing marks its earned scopes")
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
    P4kFactionReputationDto guild = faction(reputation, GUILD);
    assertThat(guild.lawful()).isEqualTo(new P4kSourced<>(true, UNENCRYPTED));
    assertThat(guild.contextGuid().origin()).isEqualTo(UNENCRYPTED);
    assertThat(guild.hostility().origin()).isEqualTo(UNENCRYPTED);
    assertThat(guild.allyGuids().origin()).isEqualTo(UNENCRYPTED);
    assertThat(guild.perkListGuids().origin()).isEqualTo(UNENCRYPTED);
    P4kGameFactionDto blacJac = gameFaction(reputation, BLACJAC);
    assertThat(blacJac.identityOrigin()).isEqualTo(UNENCRYPTED);
    assertThat(blacJac.factionType()).isEqualTo(new P4kSourced<>("PrivateSecurity", UNENCRYPTED));
    assertThat(blacJac.allyGuids().origin()).isEqualTo(UNENCRYPTED);
    assertThat(blacJac.enemyGuids().origin()).isEqualTo(UNENCRYPTED);
    assertThat(reputation.perkLists())
        .extracting(P4kReputationPerkListDto::identityOrigin)
        .containsOnly(UNENCRYPTED);
  }

  @Test
  void anEncryptedReputationCell_marksItsValueEntryOrListEncrypted_andNoNeighbour() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ObjectNode steward = P4kReducedRecords.row(root, STANDINGS, GUID, GUILD_STEWARD);
    ((ObjectNode) steward.get("minReputation")).put(ENCRYPTED_MARKER, true);
    ObjectNode guildScope = P4kReducedRecords.row(root, SCOPES, GUID, GUILD_SCOPE);
    ObjectNode map = (ObjectNode) P4kReducedRecords.value(guildScope.get("standingMap"));
    ArrayNode ladder = (ArrayNode) P4kReducedRecords.value(map.get("standings"));
    ((ObjectNode) ladder.get(2)).put(ENCRYPTED_MARKER, true);
    ObjectNode guild = P4kReducedRecords.row(root, FACTION_REPUTATIONS, GUID, GUILD);
    ((ObjectNode) guild.get("hostilityParams")).put(ENCRYPTED_MARKER, true);
    ObjectNode blacJac = P4kReducedRecords.row(root, FACTIONS, GUID, BLACJAC);
    ArrayNode friendlyFire =
        (ArrayNode) P4kReducedRecords.value(blacJac.get("friendlyFireBehaviorOverrides"));
    ObjectNode override = (ObjectNode) P4kReducedRecords.value(friendlyFire.get(0));
    ((ObjectNode) override.get("shouldAllowFriendlyFire")).put(ENCRYPTED_MARKER, true);
    ObjectNode wikelo = P4kReducedRecords.row(root, PERK_LISTS, GUID, WIKELO);
    ArrayNode perks = (ArrayNode) P4kReducedRecords.value(wikelo.get("perks"));
    ObjectNode core = (ObjectNode) P4kReducedRecords.value(perks.get(1));
    ObjectNode corePerk = (ObjectNode) P4kReducedRecords.value(core.get("perk"));
    ((ObjectNode) corePerk.get("name")).put(ENCRYPTED_MARKER, true);
    JsonNode wayfarersGain = contractGain(root);
    ((ObjectNode) wayfarersGain.get("scopeGuid")).put(ENCRYPTED_MARKER, true);

    P4kReputationCatalogue reputation = read(root).reputation();

    P4kReputationStandingDto standing = standing(reputation, GUILD_STEWARD);
    assertThat(standing.minReputation().origin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(standing.gated().origin()).isEqualTo(UNENCRYPTED);
    assertThat(scope(reputation, GUILD_SCOPE).standingGuids().origin())
        .as("one encrypted ladder entry makes the whole ladder encrypted")
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(scope(reputation, GUILD_SCOPE).reputationCeiling().origin()).isEqualTo(UNENCRYPTED);
    P4kFactionReputationDto guildFaction = faction(reputation, GUILD);
    assertThat(guildFaction.hostility().origin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(guildFaction.allied().origin()).isEqualTo(UNENCRYPTED);
    assertThat(faction(reputation, WAYFARERS).earnedScopeGuids().origin())
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(gameFaction(reputation, BLACJAC).friendlyFire().value())
        .extracting(P4kFriendlyFireOverride::origin)
        .containsExactly(P4kValueOrigin.ENCRYPTED);
    assertThat(gameFaction(reputation, BLACJAC).factionType().origin()).isEqualTo(UNENCRYPTED);
    assertThat(
            reputation.perkLists().stream()
                .filter(list -> WIKELO.equals(list.guid()))
                .findFirst()
                .orElseThrow()
                .perks()
                .value())
        .extracting(P4kReputationPerk::perkName, P4kReputationPerk::origin)
        .startsWith(
            tuple("Helmet", UNENCRYPTED),
            tuple("Core", P4kValueOrigin.ENCRYPTED),
            tuple("Arms", UNENCRYPTED));
  }

  @Test
  void aLocationEntryWrittenInCells_carriesTheOriginOfItsCells() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ObjectNode sub =
        P4kReducedRecords.row(root, CONTRACTS, "subContractGuid", FOXWELL_SUB_CONTRACT);
    ArrayNode prerequisites = (ArrayNode) sub.get("locationPrerequisites");
    ObjectNode plain = (ObjectNode) prerequisites.get(0);
    ObjectNode fields = MAPPER.createObjectNode();
    plain.properties().forEach(field -> fields.set(field.getKey(), wrapped(field.getValue())));
    prerequisites.set(0, wrapped(fields));

    P4kContractDto contract = contract(read(root).contracts().contracts(), FOXWELL_SUB_CONTRACT);

    assertThat(contract.locationPrerequisites().value())
        .containsExactly(
            new P4kContractDto.LocationPrerequisite(
                "InvisibleTimer_MissionLocation_BP", null, "handler", "LocalSystem", UNENCRYPTED));
  }

  /**
   * Wraps a value in a sourced cell marked unencrypted.
   *
   * @param value the value
   * @return the cell
   */
  @NotNull
  private static ObjectNode wrapped(@NotNull JsonNode value) {
    ObjectNode cell = MAPPER.createObjectNode();
    cell.put("state", value.isNull() ? "null" : "present");
    cell.set("value", value);
    cell.put(ENCRYPTED_MARKER, false);
    return cell;
  }

  /**
   * Finds a standing of the reputation records.
   *
   * @param reputation the reputation records
   * @param guid the standing's GUID
   * @return the standing
   */
  @NotNull
  private static P4kReputationStandingDto standing(
      @NotNull P4kReputationCatalogue reputation, @NotNull String guid) {
    return reputation.standings().stream()
        .filter(standing -> guid.equals(standing.guid()))
        .findFirst()
        .orElseThrow();
  }

  /**
   * Finds a scope of the reputation records.
   *
   * @param reputation the reputation records
   * @param guid the scope's GUID
   * @return the scope
   */
  @NotNull
  private static P4kReputationScopeDto scope(
      @NotNull P4kReputationCatalogue reputation, @NotNull String guid) {
    return reputation.scopes().stream()
        .filter(scope -> guid.equals(scope.guid()))
        .findFirst()
        .orElseThrow();
  }

  /**
   * Finds a context of the reputation records.
   *
   * @param reputation the reputation records
   * @param guid the context's GUID
   * @return the context
   */
  @NotNull
  private static P4kReputationContextDto context(
      @NotNull P4kReputationCatalogue reputation, @NotNull String guid) {
    return reputation.contexts().stream()
        .filter(context -> guid.equals(context.guid()))
        .findFirst()
        .orElseThrow();
  }

  /**
   * Finds a faction reputation of the reputation records.
   *
   * @param reputation the reputation records
   * @param guid the faction reputation's GUID
   * @return the faction reputation
   */
  @NotNull
  private static P4kFactionReputationDto faction(
      @NotNull P4kReputationCatalogue reputation, @NotNull String guid) {
    return reputation.factionReputations().stream()
        .filter(faction -> guid.equals(faction.guid()))
        .findFirst()
        .orElseThrow();
  }

  /**
   * Finds a faction of the reputation records.
   *
   * @param reputation the reputation records
   * @param guid the faction's GUID
   * @return the faction
   */
  @NotNull
  private static P4kGameFactionDto gameFaction(
      @NotNull P4kReputationCatalogue reputation, @NotNull String guid) {
    return reputation.gameFactions().stream()
        .filter(faction -> guid.equals(faction.guid()))
        .findFirst()
        .orElseThrow();
  }

  @Test
  void theResourceTypes_areReadWithTheirCargoBoxCheckAndContainersInOrder() {
    P4kResourceTypeDto ore = oreTungsten(P4kTestCatalogues.reducedTree());

    assertThat(ore.className()).isEqualTo("Ore_Tungsten");
    assertThat(ore.validateDefaultCargoBox())
        .isEqualTo(new P4kSourced<>(true, P4kValueOrigin.UNENCRYPTED));
    List<P4kResourceTypeCargoContainer> containers =
        Objects.requireNonNull(ore.cargoContainers().value());
    assertThat(containers)
        .extracting(container -> container.slot().value())
        .containsExactly(
            "one_eighthSCU",
            "one_quarterSCU",
            "one_halfSCU",
            "oneSCU",
            "twoSCU",
            "fourSCU",
            "eightSCU",
            "sixteenSCU",
            "twentyFourSCU",
            "thirtyTwoSCU");
    assertThat(containers.getFirst().entityClassGuid().value())
        .as("a slot the catalogue states without an entity class reads without one")
        .isNull();
    assertThat(containers.getFirst().origin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(containers.get(3).entityClassGuid().value())
        .isEqualTo("ffea8c03-60a0-4d6f-b2ee-d847e084a8f6");
    assertThat(containers.get(3).origin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void anEncryptedCargoBoxCheckOrContainerSlot_isReadWithTheEncryptedOrigin() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ObjectNode row = oreTungstenRow(root);
    ((ObjectNode) row.get("validateDefaultCargoBox")).put(ENCRYPTED_MARKER, true);
    JsonNode oneScu = row.get("defaultCargoContainers").get("value").get(3);
    ((ObjectNode) oneScu.get("value").get("slot")).put(ENCRYPTED_MARKER, true);

    P4kResourceTypeDto ore = oreTungsten(root);

    assertThat(ore.validateDefaultCargoBox().origin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
    List<P4kResourceTypeCargoContainer> containers =
        Objects.requireNonNull(ore.cargoContainers().value());
    assertThat(containers.get(3).origin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(containers.get(4).origin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void aResourceTypeWithoutAContainerList_readsNone() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ObjectNode row = oreTungstenRow(root);
    row.remove("defaultCargoContainers");
    row.remove("validateDefaultCargoBox");

    P4kResourceTypeDto ore = oreTungsten(root);

    assertThat(ore.cargoContainers()).isEqualTo(P4kSourced.missing(P4kGap.UNKNOWN));
    assertThat(ore.validateDefaultCargoBox().value()).isNull();
  }

  /**
   * Reads the resource type {@code Ore_Tungsten} of a catalogue.
   *
   * @param root the envelope
   * @return the type as read
   */
  private P4kResourceTypeDto oreTungsten(@NotNull JsonNode root) {
    return read(root).resourceTypes().stream()
        .filter(type -> ORE_TUNGSTEN.equals(type.guid()))
        .findFirst()
        .orElseThrow();
  }

  /**
   * Finds the row of the resource type {@code Ore_Tungsten}.
   *
   * @param root the envelope
   * @return the mutable row
   */
  private static ObjectNode oreTungstenRow(@NotNull ObjectNode root) {
    return P4kReducedRecords.row(root, P4kReducedRecords.RESOURCE_TYPES, "guid", ORE_TUNGSTEN);
  }

  @Test
  void theBlueprintPools_areReadWithTheirSlotsWeightsAndRewardSources() {
    List<P4kBlueprintPoolDto> pools = read(P4kTestCatalogues.reducedTree()).blueprintPools();

    assertThat(pools)
        .extracting(
            P4kBlueprintPoolDto::className,
            pool -> Objects.requireNonNull(pool.slots().value()).size(),
            pool -> pool.totalWeight().value(),
            pool -> Objects.requireNonNull(pool.rewardSources().value()).size())
        .containsExactly(
            tuple("BP_MISSIONREWARD_ASD2C", 16, 16.0, 1),
            tuple("BP_MISSIONREWARD_VaughnGenerator_EliminateBoss", 11, 11.0, 2),
            tuple("BP_REWARD_qrt_utility_heavy_legs_01_04_01", 1, 1.0, 1));
    P4kBlueprintPoolDto asd = pools.getFirst();
    assertThat(asd.identityOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(asd.totalWeight().origin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    P4kBlueprintPoolSlot empty = Objects.requireNonNull(asd.slots().value()).get(13);
    assertThat(empty.blueprintGuid().value()).isNull();
    assertThat(empty.weight().value()).isEqualTo(1.0);
    assertThat(empty.origin())
        .as("an empty slot keeps the origin of the cell that states it")
        .isEqualTo(P4kValueOrigin.UNENCRYPTED);
    P4kBlueprintRewardSource source =
        Objects.requireNonNull(asd.rewardSources().value()).getFirst();
    assertThat(source.generatorGuid().value()).isEqualTo("eae5ec36-856b-48ef-8e70-faff1940a12a");
    assertThat(source.contractId().value()).isEqualTo("89376110-728c-40f1-b489-8ef4ff95e4f9");
    assertThat(source.chance().value()).isEqualTo(1.0);
    assertThat(P4kLocalisedText.enOf(source.title()))
        .isEqualTo("Jorrit Dossier: Updated Seismic Data");
    assertThat(source.origin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @ParameterizedTest
  @ValueSource(strings = {"guid", "contractId"})
  void aRewardSourceWithAnIdThatIsNoGuid_leavesItsPoolsSourcesUnread(@NotNull String id) {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ((ObjectNode) root.at("/catalog/declarations/blueprintRewardSources/rows/0")).put(id, "first");

    assertThat(read(root).blueprintPools())
        .filteredOn(pool -> pool.rewardSources().gap() == P4kGap.UNREADABLE)
        .hasSize(1);
  }

  @Test
  void theContracts_areReadByTheirOwnGuid_aSubContractByItsSubContractGuid() {
    List<P4kContractDto> contracts = read(P4kTestCatalogues.reducedTree()).contracts().contracts();

    assertThat(contracts).hasSize(8);
    assertThat(contracts)
        .filteredOn(contract -> FOXWELL_CONTRACT.equals(contract.contractGuid().value()))
        .extracting(P4kContractDto::guid, contract -> contract.subContractGuid().value())
        .containsExactly(
            tuple(FOXWELL_CONTRACT, null), tuple(FOXWELL_SUB_CONTRACT, FOXWELL_SUB_CONTRACT));
    P4kContractDto sub = contract(contracts, FOXWELL_SUB_CONTRACT);
    assertThat(sub.className()).isEqualTo("FoxwellEnforcement_Patrol_Stanton_Easy");
    assertThat(sub.identityOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(sub.locationPrerequisites().value())
        .containsExactly(
            new P4kContractDto.LocationPrerequisite(
                "InvisibleTimer_MissionLocation_BP",
                null,
                "handler",
                "LocalSystem",
                P4kValueOrigin.ENCRYPTED));
  }

  @Test
  void aContract_isReadWithItsTextsRewardsAndRequirements_inEnglish() {
    P4kContractDto battaglia =
        contract(read(P4kTestCatalogues.reducedTree()).contracts().contracts(), BATTAGLIA);

    assertThat(P4kLocalisedText.enOf(battaglia.title())).isEqualTo("Blackbox Retrieval");
    assertThat(P4kLocalisedText.enOf(battaglia.missionType())).isEqualTo("Battaglia");
    assertThat(P4kLocalisedText.enOf(battaglia.contractor())).isEqualTo("Recco Battaglia");
    assertThat(P4kLocalisedText.enOf(battaglia.description()))
        .startsWith("*********** People's Alliance ***********");
    assertThat(battaglia.handler().value()).isEqualTo("Battaglia_RecoverItem_Rank2");
    assertThat(battaglia.handler().origin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(battaglia.release().notForRelease().value()).isFalse();
    assertThat(battaglia.blueprintRewards().value())
        .containsExactly(
            new P4kContractDto.BlueprintReward(
                "a866fb96-3a32-4028-b8bf-aa1e4ca3cb09", "result", 1.0, P4kValueOrigin.ENCRYPTED));
    assertThat(battaglia.reputationGains().value())
        .extracting(P4kContractDto.ReputationGain::amount, P4kContractDto.ReputationGain::origin)
        .containsExactly(
            tuple(200L, P4kValueOrigin.UNENCRYPTED), tuple(40L, P4kValueOrigin.UNENCRYPTED));
    assertThat(battaglia.standingRequirements().value())
        .containsExactly(
            new P4kContractDto.StandingRequirement(
                "contract",
                false,
                false,
                "f4cc3bfe-ee9d-41d1-818b-fdb55c979d09",
                "3d5342a7-c3da-4ca0-872b-4b184efe5a07",
                "ed57ef3d-fc4c-4615-ad2f-1a5c8a5b3ead",
                "cf6b1540-1d1a-4634-a25e-fe7ca7be8784",
                P4kValueOrigin.UNENCRYPTED));
    List<P4kContractDto.Place> pickups = Objects.requireNonNull(battaglia.pickupPlaces().value());
    assertThat(pickups).hasSize(5);
    assertThat(pickups.getFirst().starmapObjectGuid())
        .isEqualTo("17092f34-d9c8-4d50-89f6-a92940b9cd52");
    assertThat(P4kLocalisedText.enOf(pickups.getFirst().name())).isEqualTo("Nyx System");
    assertThat(battaglia.rules().canBeShared().value().value()).isFalse();
    assertThat(battaglia.rules().canBeShared().layer().value()).isEqualTo("contract");
    assertThat(battaglia.timeToComplete().value()).isEqualTo(12.0);
  }

  @Test
  void aPlainValueWithoutAMarker_keepsTheEncryptedOrigin() {
    P4kContractDto battaglia =
        contract(read(P4kTestCatalogues.reducedTree()).contracts().contracts(), BATTAGLIA);

    assertThat(battaglia.generatorGuid().value()).isEqualTo("0a42dd4d-6ad2-4970-bd3f-ac2e500e3abc");
    assertThat(battaglia.generatorGuid().origin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(battaglia.factions().factionGuid().origin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(battaglia.templateGuid().origin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void anUnreleasedContract_isReadWithItsFlags_andAnUnreadableTitleStaysAbsent() {
    List<P4kContractDto> contracts = read(P4kTestCatalogues.reducedTree()).contracts().contracts();

    P4kContractDto cfp = contract(contracts, "b993b59a-fc1e-406e-8bda-d1166afb8805");
    assertThat(cfp.release().notForRelease().value()).isTrue();
    assertThat(P4kLocalisedText.enOf(cfp.title())).isNull();
    assertThat(cfp.offer().places().value())
        .extracting(P4kContractDto.Place::objectType, place -> P4kLocalisedText.enOf(place.name()))
        .containsExactly(tuple("Star", "Pyro"));
    P4kContractDto racing = contract(contracts, "4b81da93-cc6b-04f2-4557-d5417582ad90");
    assertThat(racing.release().handlerNotForRelease().value()).isTrue();
    assertThat(racing.buyInAmount().value()).isEqualTo(400L);
    assertThat(racing.fixedRewards().value())
        .containsExactly(
            new P4kContractDto.FixedReward("UEC", 0L, 4500L, true, P4kValueOrigin.UNENCRYPTED));
  }

  @Test
  void theContractScenarios_areReadWithTheirFactionTiers() {
    List<P4kContractScenarioDto> scenarios =
        read(P4kTestCatalogues.reducedTree()).contracts().scenarios();

    assertThat(scenarios)
        .extracting(P4kContractScenarioDto::className)
        .containsExactly("RoX_ScenarioProgress", "ORS_ScenarioProgress");
    P4kContractScenarioDto.FactionTiers rox =
        Objects.requireNonNull(scenarios.getFirst().factionTiers().value()).getFirst();
    assertThat(rox.factionReputationGuid()).isEqualTo("016c2950-0292-468c-a408-a5283b52f158");
    P4kContractScenarioDto.Progression progression = rox.progressions().getFirst();
    assertThat(progression.completionType()).isEqualTo("CompletionType_GlobalProgression");
    assertThat(progression.tiers())
        .extracting(P4kContractScenarioDto.Tier::minPoints)
        .containsExactly(18000L, 30000L, 60000L, 72000L, 102000L, 120000L);
    assertThat(progression.tiers().getLast().blueprintPoolGuids())
        .containsExactly(
            "f638ceff-38a2-442f-9233-389619957104",
            "4d724371-4658-4a22-828a-0b077b163e1a",
            "1bcdf005-1192-4b2f-b8c1-86e48e084f97");
    assertThat(progression.tiers().getLast().origin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    P4kContractScenarioDto.Tier pistol =
        Objects.requireNonNull(scenarios.getLast().factionTiers().value())
            .getFirst()
            .progressions()
            .getFirst()
            .tiers()
            .getFirst();
    assertThat(pistol.badgeToAward()).isEqualTo("ORS_Pistol");
    assertThat(pistol.blueprintPoolGuids()).isEmpty();
  }

  @Test
  void aRestrictedContractSelection_leavesOnlyTheEarnedScopesAndTheContractsPartial() {
    ObjectNode root =
        P4kTestCatalogues.withSelection(P4kTestCatalogues.reducedTree(), CONTRACTS, "explicit");

    P4kCatalogueHead head = read(root).head();

    assertThat(head.isComplete(P4kCatalogue.EARNED_SCOPES)).isFalse();
    assertThat(head.isComplete(P4kKind.CONTRACT)).isFalse();
    assertThat(P4kKind.values())
        .filteredOn(kind -> kind != P4kKind.CONTRACT)
        .allSatisfy(kind -> assertThat(head.isComplete(kind)).as(kind.name()).isTrue());
  }

  @Test
  void aKeptContractField_countsAgainstTheHeldBudget_aSkippedOneDoesNot() {
    long limit = P4kTestCatalogues.bytes(P4kTestCatalogues.reducedTree()).length;
    ObjectNode skipped = P4kTestCatalogues.reducedTree();
    ((ObjectNode) rows(skipped, CONTRACTS).get(0)).put(SKIPPED_CONTRACT_FIELD, PADDING_MARK);
    ObjectNode kept = P4kTestCatalogues.reducedTree();
    ((ObjectNode) contractGain(kept)).put("padding", PADDING_MARK);

    assertThat(
            reader
                .read(new ByteArrayInputStream(padded(P4kTestCatalogues.bytes(skipped))), limit)
                .reputation()
                .factionReputations())
        .hasSize(3);
    assertThatThrownBy(() ->
            reader.read(new ByteArrayInputStream(padded(P4kTestCatalogues.bytes(kept))), limit))
        .isInstanceOf(P4kContentTooLargeException.class);
  }

  @Test
  void theDrain_countsAKeptContractField_andNotASkippedOne() throws IOException {
    long limit = P4kTestCatalogues.bytes(P4kTestCatalogues.reducedTree()).length;
    ObjectNode skipped = P4kTestCatalogues.reducedTree();
    ((ObjectNode) rows(skipped, CONTRACTS).get(0)).put(SKIPPED_CONTRACT_FIELD, PADDING_MARK);
    ObjectNode kept = P4kTestCatalogues.reducedTree();
    ((ObjectNode) contractGain(kept)).put("padding", PADDING_MARK);
    P4kStreamedRowLimit loadoutRows = new P4kStreamedRowLimit(Long.MAX_VALUE);

    reader.drain(
        new ByteArrayInputStream(padded(P4kTestCatalogues.bytes(skipped))), limit, loadoutRows);
    assertThatThrownBy(() ->
            reader.drain(
                new ByteArrayInputStream(padded(P4kTestCatalogues.bytes(kept))),
                limit,
                loadoutRows))
        .isInstanceOf(P4kContentTooLargeException.class);
  }

  @Test
  void aContractFieldItDoesNotKeep_isSkippedWithoutBuildingIt() throws IOException {
    ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    assumeTrue(
        threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ((ObjectNode) rows(root, CONTRACTS).get(0)).put(SKIPPED_CONTRACT_FIELD, PADDING_MARK);
    byte[] padded = padded(P4kTestCatalogues.bytes(root));
    drain(P4kTestCatalogues.bytes(P4kTestCatalogues.reducedTree()));

    long before = threads.getCurrentThreadAllocatedBytes();
    drain(padded);
    long allocated = threads.getCurrentThreadAllocatedBytes() - before;

    assertThat(allocated).isLessThan(PADDING_ELEMENTS / 2L);
  }

  @ParameterizedTest
  @ValueSource(strings = {"source", "exportHealth", "completeness"})
  void aHeadFieldItDoesNotRead_isSkippedWithoutBuildingIt(String field) throws IOException {
    ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    assumeTrue(
        threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
    ObjectNode root = P4kTestCatalogues.reducedTree();
    JsonNode value = root.get("catalog").get(field);
    ((ObjectNode) (value.isArray() ? value.get(0) : value)).put("padding", PADDING_MARK);
    byte[] padded = padded(P4kTestCatalogues.bytes(root));
    drain(P4kTestCatalogues.bytes(P4kTestCatalogues.reducedTree()));

    long before = threads.getCurrentThreadAllocatedBytes();
    drain(padded);
    long allocated = threads.getCurrentThreadAllocatedBytes() - before;

    assertThat(allocated).isLessThan(PADDING_ELEMENTS / 2L);
  }

  /**
   * Finds a contract by its own GUID.
   *
   * @param contracts the contracts read
   * @param guid the contract's own GUID
   * @return the contract
   */
  @NotNull
  private static P4kContractDto contract(
      @NotNull List<P4kContractDto> contracts, @NotNull String guid) {
    return contracts.stream()
        .filter(contract -> guid.equals(contract.guid()))
        .findFirst()
        .orElseThrow();
  }

  /**
   * Builds the projectile parameters of a bullet with only physical damage.
   *
   * @param physical the physical damage
   * @return the sourced cell
   */
  @NotNull
  private static ObjectNode bullet(double physical) {
    ObjectNode cell =
        MAPPER.createObjectNode().put("state", "present").put("containsEncryptedSource", false);
    cell.putObject("value")
        .putObject("kind")
        .put("type", "bullet")
        .putObject("value")
        .putObject("damage")
        .put("physical", physical);
    return cell;
  }

  /**
   * Finds an item of a catalogue.
   *
   * @param catalogue the catalogue
   * @param guid the item's GUID
   * @return the item
   */
  @NotNull
  private static P4kItemDto item(@NotNull P4kCatalogue catalogue, @NotNull UUID guid) {
    return catalogue.items().stream()
        .filter(item -> guid.toString().equals(item.guid()))
        .findFirst()
        .orElseThrow();
  }

  /**
   * Returns a sourced cell of an object.
   *
   * @param holder the object
   * @param field the cell's field
   * @return the cell, mutable
   */
  @NotNull
  private static ObjectNode cell(@NotNull ObjectNode holder, @NotNull String field) {
    return (ObjectNode) holder.get(field);
  }

  private void drain(byte @NotNull [] content) throws IOException {
    reader.drain(
        new ByteArrayInputStream(content), Long.MAX_VALUE, new P4kStreamedRowLimit(Long.MAX_VALUE));
  }

  /**
   * Returns the rows of a dataset of the reduced fixture.
   *
   * @param root the reduced fixture
   * @param path the dataset path, {@code family.child}
   * @return the rows, written directly or as the child's {@code rows}
   */
  @NotNull
  private static ArrayNode rows(@NotNull ObjectNode root, @NotNull String path) {
    String[] parts = path.split("\\.", 2);
    JsonNode dataset = root.get("catalog").get(parts[0]).get(parts[1]);
    return (ArrayNode) (dataset.isArray() ? dataset : dataset.get("rows"));
  }

  /**
   * Returns the first reputation gain of the fixture's first contract that lists one.
   *
   * @param root the reduced fixture
   * @return the gain, mutable
   */
  @NotNull
  private static JsonNode contractGain(@NotNull ObjectNode root) {
    for (JsonNode contract : rows(root, CONTRACTS)) {
      JsonNode gains = contract.get("reputationGains").get("value");
      if (!gains.isEmpty()) {
        return gains.get(0);
      }
    }
    throw new IllegalStateException("No contract of the fixture grants reputation");
  }

  @ParameterizedTest
  @ValueSource(strings = {"5", "[5]", "\"KRT\""})
  void aPledgeStampThatIsNoObject_isCounted_andStatesNoDataset(@NotNull String stamp) {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    pledgeDataset(root).set("snapshot", MAPPER.readTree(stamp));

    P4kCatalogue catalogue = read(root);

    assertThat(catalogue.shipStorePledges().isPresent()).isFalse();
    assertThat(catalogue.head().unreadKeys())
        .extracting(P4kUnreadKey::dataset)
        .contains("shipStorePledges.snapshot");
  }

  /**
   * Returns the pledge dataset of the reduced fixture.
   *
   * @param root the reduced fixture
   * @return {@code catalog.shipStorePledges}, holding its {@code snapshot} and {@code rows}
   */
  @NotNull
  private static ObjectNode pledgeDataset(@NotNull ObjectNode root) {
    return (ObjectNode) root.get("catalog").get("shipStorePledges");
  }

  /**
   * Replaces the padding mark with an array of {@link #PADDING_ELEMENTS} zeros.
   *
   * @param content the catalogue holding the mark once
   * @return the padded catalogue
   */
  private static byte @NotNull [] padded(byte @NotNull [] content) {
    String text = new String(content, StandardCharsets.UTF_8);
    String mark = '"' + PADDING_MARK + '"';
    int at = text.indexOf(mark);
    assertThat(at).isNotNegative();
    StringBuilder out = new StringBuilder(text.length() + 2 * PADDING_ELEMENTS);
    out.append(text, 0, at).append("[0");
    out.append(",0".repeat(PADDING_ELEMENTS - 1));
    out.append(']').append(text, at + mark.length(), text.length());
    return out.toString().getBytes(StandardCharsets.UTF_8);
  }
}
