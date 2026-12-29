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
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemPorts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogItemRows;
import de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.ExchangeCatalogVariant;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogItemDto;
import java.io.IOException;
import java.io.InputStream;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The P4K import stores the ports each item's definition declares while the catalogue lists the
 * port containers of every item, keeps them on an unreadable reading and moves them on an item
 * merge (REQ-P4K-112).
 */
@SpringBootTest
@Transactional
class P4kItemPortImportTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** The dataset of the port definitions. */
  private static final String PORTS = "configurations.itemPorts";

  /** A {@code player} laser cannon of the reduced fixture. */
  private static final UUID LASER = UUID.fromString("00ab31a0-7de2-44f7-a567-7ff88fdbad49");

  /** The record index of {@link #LASER} in the reduced fixture. */
  private static final long LASER_RECORD = 105559;

  /** The text id the fixture row's first port names its display name by. */
  private static final String DISPLAY_NAME_ID = "name:12:@item_port_weapon";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private P4kCorrectionRepository correctionRepository;
  @Autowired private P4kReviewCaseRepository caseRepository;
  @Autowired private GameItemPortRepository portRepository;
  @Autowired private ExchangeCatalogItemRows exchange;
  @Autowired private CatalogueItemReassignmentRepository reassignments;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anApply_storesTheDeclaredPorts_withDisplayNamesSizesTypesTagsAndOrigin() throws IOException {
    ObjectNode root = withPorts();

    runs.apply(P4kTestCatalogues.bytes(root), true);

    assertThat(stored(LASER))
        .extracting(
            GameItemPort::getContainer,
            GameItemPort::getOrdinal,
            GameItemPort::getName,
            GameItemPort::getDisplayNameKey,
            GameItemPort::getDisplayNameEn,
            GameItemPort::getDisplayNameDe,
            GameItemPort::getMinSize,
            GameItemPort::getMaxSize,
            GameItemPort::getTypes,
            GameItemPort::getFlags,
            GameItemPort::getPortTags,
            GameItemPort::getRequiredTags,
            GameItemPort::getP4kValueOrigin)
        .containsExactly(
            tuple(
                1,
                0,
                "hardpoint_weapon",
                "@item_port_weapon",
                "Weapon",
                "Waffe",
                1,
                3,
                List.of("WeaponGun.Gun", "WeaponGun.Rocket", "Missile"),
                List.of("uneditable", "invisible"),
                List.of("$tagA", "tagB"),
                List.of(),
                P4kValueOrigin.ENCRYPTED),
            tuple(
                1,
                1,
                "hardpoint_weapon",
                null,
                null,
                null,
                2,
                null,
                List.of("Turret"),
                List.of(),
                List.of(),
                List.of("$compatible"),
                P4kValueOrigin.UNENCRYPTED));
  }

  @Test
  void aRowOfAnotherRecordSharingTheGuid_isNotTheItems() throws IOException {
    ObjectNode root = withPortsTable();
    addRow(root, LASER, LASER_RECORD + 1);

    runs.apply(P4kTestCatalogues.bytes(root), true);

    assertThat(stored(LASER)).isEmpty();
  }

  @Test
  void aSecondApply_replacesChangedPorts_andAnItemWithoutRowsLosesThemPastTheGuard()
      throws IOException {
    runs.apply(P4kTestCatalogues.bytes(withPorts()), true);
    ObjectNode changed = withPortsTable();
    ObjectNode row = addRow(changed, LASER, LASER_RECORD);
    ((ObjectNode) row.at("/ports/value/1/value/restrictions"))
        .set("maxSize", json(cell("{'type':'int32','value':4}")));

    runs.apply(P4kTestCatalogues.bytes(changed), true);

    assertThat(stored(LASER)).extracting(GameItemPort::getMaxSize).containsExactly(3, 4);

    runs.apply(P4kTestCatalogues.bytes(withPortsTable()), true);

    assertThat(stored(LASER))
        .hasSize(2)
        .extracting(GameItemPort::getP4kValueOrigin)
        .containsOnlyNulls();

    runs.apply(P4kTestCatalogues.bytes(withPortsTable()), true, true);

    assertThat(stored(LASER)).isEmpty();
  }

  @Test
  void aCorrectedPortKeepsItsMarkerWhenTheMassGuardRetainsAnEarlierPort() throws IOException {
    runs.apply(P4kTestCatalogues.bytes(withPorts()), true);
    String path = "ports.ports[0].maxSize";
    correctionRepository.saveAndFlush(
        P4kTestCorrections.curators(P4kKind.ITEM, LASER, path, null, "4"));
    ObjectNode changed = withPortsTable();
    ObjectNode row = addRow(changed, LASER, LASER_RECORD);
    ((ArrayNode) row.at("/ports/value")).remove(0);

    runs.apply(P4kTestCatalogues.bytes(changed), true);

    var item =
        exchange.rows(ExchangeCatalogVariant.MEMBER).stream()
            .map(ExchangeCatalogItemDto.class::cast)
            .filter(candidate -> LASER.equals(candidate.guid()))
            .findFirst()
            .orElseThrow();
    assertThat(item.ports())
        .extracting(port -> port.ordinal(), port -> port.maxSize())
        .containsExactly(tuple(0, 3), tuple(1, 4));
    assertThat(item.corrections())
        .singleElement()
        .satisfies(marker -> {
          assertThat(marker.exportPath()).isEqualTo(path);
          assertThat(marker.pointer()).isEqualTo("/ports/1/maxSize");
        });
  }

  @Test
  void anUnreadableValue_isReportedOnTheItem_keepsTheStoredPorts_andAPreviewWritesNothing()
      throws IOException {
    runs.apply(P4kTestCatalogues.bytes(withPorts()), true);
    ObjectNode broken = withPortsTable();
    ObjectNode row = addRow(broken, LASER, LASER_RECORD);
    ((ObjectNode) row.at("/ports/value/0/value/restrictions"))
        .set("minSize", json(cell("{'sourceText':'big'}")));

    runs.preview(P4kTestCatalogues.bytes(broken));
    UUID runId = runs.apply(P4kTestCatalogues.bytes(broken), true).runId();

    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> P4kItemPorts.FIELD.equals(change.getFieldName()))
        .extracting(
            P4kImportChange::getKind,
            P4kImportChange::getChangeType,
            P4kImportChange::getClassName,
            P4kImportChange::getNewValue)
        .containsExactly(
            tuple(P4kKind.ITEM, P4kChangeType.UNKNOWN_VALUE, "VNCL_LaserCannon_S1", "minSize"));
    assertThat(stored(LASER))
        .extracting(GameItemPort::getMinSize, GameItemPort::getP4kValueOrigin)
        .containsExactly(tuple(1, null), tuple(2, null));
  }

  @Test
  void aDisplayNameWhoseTextTheTablesLack_isReportedOnTheItem_andKeepsTheStoredName()
      throws IOException {
    runs.apply(P4kTestCatalogues.bytes(withPorts()), true);
    ObjectNode unlisted = withPorts();
    P4kReducedRecords.rows(unlisted, P4kReducedRecords.PUBLIC_NAMES)
        .removeIf(text -> DISPLAY_NAME_ID.equals(P4kReducedRecords.text(text, "id")));

    UUID runId = runs.apply(P4kTestCatalogues.bytes(unlisted), true).runId();

    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> P4kItemPorts.FIELD.equals(change.getFieldName()))
        .extracting(
            P4kImportChange::getChangeType,
            P4kImportChange::getClassName,
            P4kImportChange::getNewValue)
        .containsExactly(tuple(P4kChangeType.UNKNOWN_VALUE, "VNCL_LaserCannon_S1", "displayName"));
    assertThat(stored(LASER))
        .extracting(
            GameItemPort::getDisplayNameEn,
            GameItemPort::getDisplayNameDe,
            GameItemPort::getP4kValueOrigin)
        .containsExactly(tuple("Weapon", "Waffe", null), tuple(null, null, null));
  }

  @ParameterizedTest
  @CsvSource({
    "ports.ports[1].maxSize,true",
    "ports.ports[name=hardpoint_right].maxSize,false",
    "ports.ports[ordinal=1].maxSize,false"
  })
  void aCorrectedPortKeepsItsMarkerAfterAListChange(String path, boolean remove)
      throws IOException {
    String replacement =
        remove
            ? "null"
            : """
            {"container":1,"ordinal":2,"name":"hardpoint_other","types":[],
             "flags":[],"portTags":[],"requiredTags":[],"origin":"UNENCRYPTED"}
            """;
    correctionRepository.saveAndFlush(
        P4kTestCorrections.curators(P4kKind.ITEM, LASER, path, null, "4"));
    correctionRepository.saveAndFlush(
        P4kTestCorrections.curators(P4kKind.ITEM, LASER, "ports.ports", 0, replacement));

    ObjectNode catalogue = withPortsTable();
    ObjectNode row = addRow(catalogue, LASER, LASER_RECORD);
    ((ObjectNode) row.at("/ports/value/1/value/name")).put("value", "hardpoint_right");
    runs.apply(P4kTestCatalogues.bytes(catalogue), true);

    List<GameItemPort> ports = stored(LASER);
    assertThat(ports).hasSize(remove ? 1 : 2);
    assertThat(ports.getFirst().getMaxSize()).isEqualTo(4);
    var markers =
        exchange.rows(ExchangeCatalogVariant.MEMBER).stream()
            .map(ExchangeCatalogItemDto.class::cast)
            .flatMap(item -> item.corrections().stream())
            .filter(marker -> marker.exportPath().equals(path))
            .toList();
    assertThat(markers)
        .singleElement()
        .satisfies(marker -> assertThat(marker.pointer()).isEqualTo("/ports/0/maxSize"));
  }

  @Test
  void aCorrectionOfAPort_isStored_besideAnUnreadableSize() throws IOException {
    runs.apply(P4kTestCatalogues.bytes(withPorts()), true);
    ObjectNode broken = withPortsTable();
    ObjectNode row = addRow(broken, LASER, LASER_RECORD);
    ((ObjectNode) row.at("/ports/value/0/value/restrictions"))
        .set("minSize", json(cell("{'sourceText':'big'}")));
    correctionRepository.saveAndFlush(
        P4kTestCorrections.curators(P4kKind.ITEM, LASER, "ports.ports[1].maxSize", null, "4"));

    runs.apply(P4kTestCatalogues.bytes(broken), true);

    assertThat(stored(LASER))
        .extracting(GameItemPort::getOrdinal, GameItemPort::getMinSize, GameItemPort::getMaxSize)
        .containsExactly(tuple(0, 1, 3), tuple(1, 2, 4));
  }

  @Test
  void aCorrectionOfThePortWithTheUnreadableSize_changesOnlyItsOwnValue() throws IOException {
    runs.apply(P4kTestCatalogues.bytes(withPorts()), true);
    final GameItemPort before = stored(LASER).getFirst();
    ObjectNode broken = withPortsTable();
    ObjectNode row = addRow(broken, LASER, LASER_RECORD);
    ((ObjectNode) row.at("/ports/value/0/value/restrictions"))
        .set("minSize", json(cell("{'sourceText':'big'}")));
    correctionRepository.saveAndFlush(
        P4kTestCorrections.curators(P4kKind.ITEM, LASER, "ports.ports[0].maxSize", null, "5"));

    runs.apply(P4kTestCatalogues.bytes(broken), true);

    assertThat(stored(LASER))
        .extracting(GameItemPort::getOrdinal, GameItemPort::getMinSize, GameItemPort::getMaxSize)
        .containsExactly(tuple(0, 1, 5), tuple(1, 2, null));
    assertThat(stored(LASER).getFirst())
        .usingRecursiveComparison()
        .ignoringFields("id", "maxSize", "p4kValueOrigin")
        .isEqualTo(before);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "ports.ports[1].name | null",
        "ports.ports[1].minSize | -1",
        "ports.ports[1].maxSize | -1"
      })
  void aPortValueTheTableRefuses_changesNothing_andOpensTargetMissing(String path, String value)
      throws IOException {
    P4kCorrection correction =
        correctionRepository.saveAndFlush(
            P4kTestCorrections.curators(P4kKind.ITEM, LASER, path, null, value));

    runs.apply(P4kTestCatalogues.bytes(withPorts()), true);

    assertUncorrected(correction);
  }

  @Test
  void aPortAtThePlaceOfAnother_changesNothing_andOpensTargetMissing() throws IOException {
    P4kCorrection correction =
        correctionRepository.saveAndFlush(
            P4kTestCorrections.curators(
                P4kKind.ITEM,
                LASER,
                "ports.ports",
                1,
                "{\"container\":1,\"ordinal\":0,\"name\":\"hardpoint_other\",\"types\":[],"
                    + "\"flags\":[],\"portTags\":[],\"requiredTags\":[],"
                    + "\"origin\":\"UNENCRYPTED\"}"));

    runs.apply(P4kTestCatalogues.bytes(withPorts()), true);

    assertUncorrected(correction);
  }

  private void assertUncorrected(@NotNull P4kCorrection correction) {
    assertThat(stored(LASER))
        .extracting(
            GameItemPort::getOrdinal,
            GameItemPort::getName,
            GameItemPort::getMinSize,
            GameItemPort::getMaxSize)
        .containsExactly(tuple(0, "hardpoint_weapon", 1, 3), tuple(1, "hardpoint_weapon", 2, null));
    assertThat(caseRepository.findByReasonIn(P4kReviewReason.CORRECTION_REASONS))
        .filteredOn(reviewCase -> correction.getId().equals(reviewCase.getCorrectionId()))
        .extracting(P4kReviewCase::getReason)
        .containsExactly(P4kReviewReason.CORRECTION_TARGET_MISSING);
  }

  @Test
  void aPreview_writesNothing() throws IOException {
    runs.preview(P4kTestCatalogues.bytes(withPorts()));

    assertThat(stored(LASER)).isEmpty();
  }

  @Test
  void aPartialSelection_keepsTheStoredPorts_andOnlyThoseItStatesAttested() throws IOException {
    runs.apply(P4kTestCatalogues.bytes(withPorts()), true);
    ObjectNode partial = withPortsTable();
    P4kReducedRecords.partial(partial, PORTS);
    ObjectNode stating = withPorts();
    P4kReducedRecords.partial(stating, PORTS);

    runs.apply(P4kTestCatalogues.bytes(stating), true);

    assertThat(stored(LASER))
        .hasSize(2)
        .extracting(GameItemPort::getP4kValueOrigin)
        .doesNotContainNull();

    runs.apply(P4kTestCatalogues.bytes(partial), true);

    assertThat(stored(LASER))
        .hasSize(2)
        .extracting(GameItemPort::getP4kValueOrigin)
        .containsOnlyNulls();
  }

  @Test
  void aCompleteItemKind_dropsThePortsOfAnItemItNoLongerLists() throws IOException {
    GameItem unlisted = item("Krt Unlisted Turret");
    portRepository.save(port(unlisted.getId(), 0));

    runs.apply(P4kTestCatalogues.bytes(withPorts()), true, true);

    assertThat(storedById(unlisted.getId())).isEmpty();
    assertThat(stored(LASER)).hasSize(2);
  }

  @Test
  void anItemMerge_movesThePortsOntoASurvivorWithoutPorts_andKeepsASurvivorsOwn() {
    GameItem retired = item("Krt Retired Turret");
    GameItem bare = item("Krt Bare Turret");
    GameItem equipped = item("Krt Equipped Turret");
    portRepository.save(port(retired.getId(), 0));
    portRepository.save(port(retired.getId(), 1));
    portRepository.save(port(equipped.getId(), 5));
    portRepository.flush();

    assertThat(reassignments.itemPorts(retired.getId(), equipped.getId())).isZero();
    assertThat(reassignments.itemPorts(retired.getId(), bare.getId())).isEqualTo(2);

    assertThat(storedById(bare.getId())).extracting(GameItemPort::getOrdinal).containsExactly(0, 1);
    assertThat(storedById(equipped.getId()))
        .extracting(GameItemPort::getOrdinal)
        .containsExactly(5);
    assertThat(storedById(retired.getId())).isEmpty();
  }

  /**
   * Reads the stored ports of a catalogue item.
   *
   * @param guid the item's P4K GUID
   * @return the ports in the order of container and ordinal
   */
  @NotNull
  private List<GameItemPort> stored(@NotNull UUID guid) {
    return gameItemRepository
        .findByP4kUuid(guid)
        .map(item -> storedById(item.getId()))
        .orElse(List.of());
  }

  /**
   * Reads the stored ports of an item row.
   *
   * @param itemId the item's id
   * @return the ports in the order of container and ordinal
   */
  @NotNull
  private List<GameItemPort> storedById(@NotNull UUID itemId) {
    return portRepository.findAll().stream()
        .filter(port -> itemId.equals(port.getGameItemId()))
        .sorted(
            Comparator.comparingInt(GameItemPort::getContainer)
                .thenComparingInt(GameItemPort::getOrdinal))
        .toList();
  }

  /**
   * Saves an item no catalogue lists.
   *
   * @param name the name
   * @return the saved item
   */
  @NotNull
  private GameItem item(@NotNull String name) {
    GameItem item = new GameItem();
    item.setName(name);
    return gameItemRepository.save(item);
  }

  /**
   * Builds a stored port no catalogue attests.
   *
   * @param itemId the item
   * @param ordinal the port's ordinal in container 0
   * @return the unsaved port
   */
  @NotNull
  private static GameItemPort port(@NotNull UUID itemId, int ordinal) {
    return new GameItemPort(
        itemId,
        0,
        ordinal,
        "hardpoint_" + ordinal,
        null,
        null,
        null,
        1,
        1,
        List.of("Turret"),
        List.of(),
        List.of(),
        List.of(),
        null);
  }

  /**
   * Builds the reduced fixture with the port rows of the laser and the text of its display name.
   *
   * @return the envelope
   * @throws IOException when the row fixture cannot be read
   */
  @NotNull
  private static ObjectNode withPorts() throws IOException {
    ObjectNode root = withPortsTable();
    addRow(root, LASER, LASER_RECORD);
    return root;
  }

  /**
   * Builds the reduced fixture with the display name's text and no port row.
   *
   * @return the envelope
   */
  @NotNull
  private static ObjectNode withPortsTable() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ObjectNode text =
        P4kReducedRecords.rows(root, P4kReducedRecords.PUBLIC_NAMES)
            .addObject()
            .put("id", DISPLAY_NAME_ID)
            .put("key", "@item_port_weapon");
    ObjectNode translations = text.putObject("translations");
    translations.putObject("en").put("displayText", "Weapon");
    translations.putObject("de").put("displayText", "Waffe");
    return root;
  }

  /**
   * Adds the fixture row {@code p4k/item-ports-row.json} for an owner record.
   *
   * @param root the envelope
   * @param owner the owner's GUID
   * @param recordIndex the owner's record index
   * @return the added row
   * @throws IOException when the row fixture cannot be read
   */
  @NotNull
  private static ObjectNode addRow(@NotNull ObjectNode root, @NotNull UUID owner, long recordIndex)
      throws IOException {
    ObjectNode row;
    try (InputStream in =
        P4kItemPortImportTest.class.getResourceAsStream("/p4k/item-ports-row.json")) {
      row = (ObjectNode) MAPPER.readTree(Objects.requireNonNull(in, "item-ports-row.json"));
    }
    row.set("ownerGuid", json(cell("'" + owner + "'")));
    row.set("ownerRecordIndex", json(cell(Long.toString(recordIndex))));
    P4kReducedRecords.rows(root, PORTS).add(row);
    return row;
  }

  /**
   * Wraps a JSON value in an unencrypted present cell.
   *
   * @param value the value, JSON with single quotes
   * @return the cell
   */
  @NotNull
  private static String cell(@NotNull String value) {
    return "{'state':'present','value':" + value + ",'containsEncryptedSource':false}";
  }

  /**
   * Parses JSON written with single quotes.
   *
   * @param text the JSON with single quotes for double quotes
   * @return the tree
   */
  @NotNull
  private static JsonNode json(@NotNull String text) {
    return MAPPER.readTree(text.replace('\'', '"'));
  }
}
