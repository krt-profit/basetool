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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexItemDto;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * A UEX-only row without a game UUID merges into its game row on PostgreSQL, whether the fetch
 * still lists its UEX item id or not (REQ-DATA-044).
 */
@SpringBootTest
@Transactional
class UexItemTwinMergeIntegrationTest {

  /** The P4K GUID of the game's placeholder manufacturer "Unknown". */
  private static final UUID UNKNOWN_GUID = UUID.fromString("587a3cae-5e66-4f22-b0fc-1a47d41cafef");

  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private GameItemRepository items;
  @Autowired private GameItemRedirectRepository redirects;
  @Autowired private ItemReconciliationService reconciliation;
  @Autowired private UexItemTwinMerger twinMerger;

  @Test
  void aTwinWhoseListingCarriesTheGameRowsUuidMergesAndMovesItsReferences() {
    String name = uniqueName();
    UUID uuid = UUID.randomUUID();
    int targetUex = uexId();
    int twinUex = uexId();
    UUID target = gameRow(name, uuid, null, null, targetUex);
    UUID twin = twin(name, twinUex);
    UUID recipe = blueprint(twin);
    UUID personal =
        insert(
            "INSERT INTO personal_blueprint (id, owner_user_id, product_key, product_name,"
                + " output_item_id) VALUES (?, ?, ?, 'Twin Product', ?)",
            member(),
            "twin-" + UUID.randomUUID(),
            twin);

    merge(
        List.of(listing(targetUex, name, uuid), listing(twinUex, name, uuid)),
        twin,
        target,
        UexItemTwinRule.GAME_UUID);

    assertThat(outputOf(Recipe.BLUEPRINT, recipe)).isEqualTo(target);
    assertThat(outputOf(Recipe.PERSONAL_BLUEPRINT, personal)).isEqualTo(target);
    assertThat(count("SELECT count(*) FROM game_item WHERE id = ?", twin)).isZero();
    assertThat(items.findById(twin)).map(GameItem::getId).contains(target);
    assertThat(
            jdbc.queryForObject(
                "SELECT uex_item_id FROM game_item WHERE id = ?", Integer.class, target))
        .isEqualTo(targetUex);
    assertThat(redirects.isMergedUexItemId(twinUex)).isTrue();
    assertThat(redirects.isMergedUexItemId(targetUex)).isFalse();
    assertThat(
            jdbc.queryForList(
                "SELECT details FROM audit_event WHERE event_type = 'CATALOGUE_ITEM_MERGED'"
                    + " AND subject_id = ?",
                String.class,
                target))
        .singleElement()
        .asString()
        .contains("retiredItem=" + twin, "rule=GAME_UUID", "uexItemId=" + twinUex, "references=2");
  }

  @Test
  void aTwinWithoutAGameUuidMergesIntoTheOnlyGameRowOfItsName() {
    String name = uniqueName();
    int targetUex = uexId();
    int twinUex = uexId();
    UUID target = gameRow(name, null, UUID.randomUUID(), null, targetUex);
    UUID twin = twin(name, twinUex);
    UUID recipe = blueprint(twin);

    merge(
        List.of(listing(targetUex, name, null), listing(twinUex, name, null)),
        twin,
        target,
        UexItemTwinRule.UNIQUE_NAME);

    assertThat(outputOf(Recipe.BLUEPRINT, recipe)).isEqualTo(target);
    assertThat(redirects.isMergedUexItemId(twinUex)).isTrue();
  }

  @Test
  void aTwinOfTwoGsPairedRowsMergesIntoTheGsRow() {
    String name = uniqueName();
    String className = "TWN_Pistol_" + UUID.randomUUID().toString().substring(0, 8);
    int oldUex = uexId();
    int gsUex = uexId();
    int twinUex = uexId();
    gameRow(name, null, UUID.randomUUID(), className, oldUex);
    UUID gs = gameRow(name, null, UUID.randomUUID(), className + "_GS", gsUex);
    UUID twin = twin(name, twinUex);
    UUID recipe = blueprint(twin);

    merge(
        List.of(
            listing(oldUex, name, null), listing(gsUex, name, null), listing(twinUex, name, null)),
        twin,
        gs,
        UexItemTwinRule.GS_RECORD);

    assertThat(outputOf(Recipe.BLUEPRINT, recipe)).isEqualTo(gs);
  }

  @Test
  void aGameUuidOnARowOfAnotherNameMergesNothing() {
    String name = uniqueName();
    UUID uuid = UUID.randomUUID();
    int rifleUex = uexId();
    int namesakeUex = uexId();
    int twinUex = uexId();
    gameRow(name + " Rifle", uuid, null, null, rifleUex);
    gameRow(name, UUID.randomUUID(), null, null, namesakeUex);
    UUID twin = twin(name, twinUex);
    List<UexItemDto> listings =
        List.of(
            listing(rifleUex, name + " Rifle", uuid),
            listing(namesakeUex, name, null),
            listing(twinUex, name, uuid));

    assertThat(twinMerger.findTwins(listings, census(listings)))
        .noneMatch(found -> found.twinId().equals(twin));
  }

  @Test
  void theGameRowKeepsItsOwnPriceAndTakesTheTwinsOtherTerminals() {
    String name = uniqueName();
    UUID uuid = UUID.randomUUID();
    int targetUex = uexId();
    int twinUex = uexId();
    UUID target = gameRow(name, uuid, null, null, targetUex);
    UUID twin = twin(name, twinUex);
    UUID shared = insert("INSERT INTO terminal (id, name) VALUES (?, 'Twin Shared Terminal')");
    UUID twinOnly = insert("INSERT INTO terminal (id, name) VALUES (?, 'Twin Only Terminal')");
    price(target, shared, 10, 1);
    price(twin, shared, 99, 9);
    price(twin, twinOnly, 30, 3);

    merge(
        List.of(listing(targetUex, name, uuid), listing(twinUex, name, uuid)),
        twin,
        target,
        UexItemTwinRule.GAME_UUID);

    assertThat(
            jdbc.queryForList(
                "SELECT price_buy FROM game_item_price WHERE game_item_id = ? AND terminal_id = ?",
                Double.class,
                target,
                shared))
        .containsExactly(10d);
    assertThat(
            jdbc.queryForList(
                "SELECT price_buy FROM game_item_price WHERE game_item_id = ? AND terminal_id = ?",
                Double.class,
                target,
                twinOnly))
        .containsExactly(30d);
    assertThat(count("SELECT count(*) FROM game_item_price WHERE game_item_id = ?", twin)).isZero();
  }

  @Test
  void aGameRowWithoutAUexListingTakesOverTheTwinItsGameUuidNamesBesideAnotherNamesake() {
    String name = uniqueName();
    UUID uuid = UUID.randomUUID();
    int variantUex = uexId();
    int twinUex = uexId();
    UUID target = wikiRow(name, uuid, "TWN_Repeater_S5");
    gameRow(name, null, UUID.randomUUID(), "TWN_Repeater_S5_Idris_M", variantUex);
    UUID twin = twin(name, twinUex);
    UUID recipe = blueprint(twin);
    UUID terminal = insert("INSERT INTO terminal (id, name) VALUES (?, 'Twin Takeover Terminal')");
    price(twin, terminal, 30, 3);

    merge(
        List.of(listing(variantUex, name, UUID.randomUUID()), listing(twinUex, name, uuid)),
        twin,
        target,
        UexItemTwinRule.GAME_UUID);

    assertThat(outputOf(Recipe.BLUEPRINT, recipe)).isEqualTo(target);
    assertThat(count("SELECT count(*) FROM game_item WHERE id = ?", twin)).isZero();
    assertThat(
            jdbc.queryForMap(
                "SELECT uex_item_id, uex_name, source_systems FROM game_item WHERE id = ?", target))
        .containsEntry("uex_item_id", twinUex)
        .containsEntry("uex_name", name)
        .containsEntry("source_systems", "BOTH");
    assertThat(
            jdbc.queryForList(
                "SELECT price_buy FROM game_item_price WHERE game_item_id = ? AND terminal_id = ?",
                Double.class,
                target,
                terminal))
        .containsExactly(30d);
    assertThat(
            jdbc.queryForList(
                "SELECT uex_item_id FROM game_item_redirect WHERE id = ?", Integer.class, twin))
        .containsExactly((Integer) null);
    assertThat(redirects.isMergedUexItemId(twinUex)).isFalse();
    assertThat(
            jdbc.queryForList(
                "SELECT details FROM audit_event WHERE event_type = 'CATALOGUE_ITEM_MERGED'"
                    + " AND subject_id = ?",
                String.class,
                target))
        .singleElement()
        .asString()
        .contains("rule=GAME_UUID", "uexItemId=" + twinUex, "takeover=true", "references=1");
  }

  @Test
  void aGameRowWhoseListingLeftUexTakesTheTwinOverAndItsOldIdStaysOnTheRedirect() {
    String name = uniqueName();
    int deadUex = uexId();
    int twinUex = uexId();
    UUID target = gameRow(name, null, UUID.randomUUID(), null, deadUex);
    UUID twin = twin(name, twinUex);

    merge(List.of(listing(twinUex, name, null)), twin, target, UexItemTwinRule.UNIQUE_NAME);

    assertThat(
            jdbc.queryForObject(
                "SELECT uex_item_id FROM game_item WHERE id = ?", Integer.class, target))
        .isEqualTo(twinUex);
    assertThat(redirects.isMergedUexItemId(deadUex)).isTrue();
    assertThat(redirects.isMergedUexItemId(twinUex)).isFalse();
    assertThat(items.findById(twin)).map(GameItem::getId).contains(target);
  }

  @Test
  void aGameRowWithoutAUexListingTakesNoTwinWhenTwoTwinsNameIt() {
    String name = uniqueName();
    UUID target = wikiRow(name, UUID.randomUUID(), null);
    int firstUex = uexId();
    int secondUex = uexId();
    UUID first = twin(name, firstUex);
    UUID second = twin(name, secondUex);
    List<UexItemDto> both = List.of(listing(firstUex, name, null), listing(secondUex, name, null));
    List<UexItemDto> firstOnly = List.of(listing(firstUex, name, null));

    assertThat(twinMerger.findTwins(both, census(both)))
        .noneMatch(found -> found.twinId().equals(first) || found.twinId().equals(second));
    assertThat(twinMerger.findTwins(firstOnly, census(firstOnly)))
        .contains(new UexItemTwins.Twin(first, target, UexItemTwinRule.UNIQUE_NAME));
  }

  @Test
  void anUnlistedTwinMergesIntoItsNamesakeWhichKeepsItsListingAndItsDeadIdStaysOnTheRedirect() {
    String name = uniqueName();
    int targetUex = uexId();
    int deadUex = uexId();
    UUID target = gameRow(name, null, UUID.randomUUID(), null, targetUex);
    UUID twin = unlisted(twin(name, deadUex));
    UUID recipe = blueprint(twin);

    merge(List.of(listing(targetUex, name, null)), twin, target, UexItemTwinRule.UNIQUE_NAME);

    assertThat(outputOf(Recipe.BLUEPRINT, recipe)).isEqualTo(target);
    assertThat(count("SELECT count(*) FROM game_item WHERE id = ?", twin)).isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT uex_item_id FROM game_item WHERE id = ?", Integer.class, target))
        .isEqualTo(targetUex);
    assertThat(redirects.isMergedUexItemId(deadUex)).isTrue();
    assertThat(items.findById(twin)).map(GameItem::getId).contains(target);
    assertThat(
            jdbc.queryForList(
                "SELECT details FROM audit_event WHERE event_type = 'CATALOGUE_ITEM_MERGED'"
                    + " AND subject_id = ?",
                String.class,
                target))
        .singleElement()
        .asString()
        .contains(
            "rule=UNIQUE_NAME",
            "uexItemId=" + deadUex,
            "listed=false",
            "takeover=false",
            "references=1");
  }

  @Test
  void anUnlistedTwinMergesIntoANamesakeWithoutAUexListingAndHandsItNoId() {
    String name = uniqueName();
    int deadUex = uexId();
    UUID target = wikiRow(name, UUID.randomUUID(), null);
    UUID twin = unlisted(twin(name, deadUex));

    merge(List.of(), twin, target, UexItemTwinRule.UNIQUE_NAME);

    assertThat(
            jdbc.queryForList(
                "SELECT uex_item_id FROM game_item WHERE id = ?", Integer.class, target))
        .containsExactly((Integer) null);
    assertThat(redirects.isMergedUexItemId(deadUex)).isTrue();
  }

  @Test
  void anUnlistedTwinWhoseUexManufacturerDiffersFromTheGameFilesMergesAndTheGameRowKeepsItsOwn() {
    String name = uniqueName();
    int liveUex = uexId();
    int deadUex = uexId();
    UUID aegis = manufacturer(null);
    UUID target = p4kRow(name, "VEHICLE_WEAPON", aegis, aegis);
    jdbc.update(
        "UPDATE game_item SET uex_item_id = ?, source_systems = 'BOTH', uex_synced_at = now()"
            + " WHERE id = ?",
        liveUex,
        target);
    UUID twin = unlisted(twin(name, deadUex, "VEHICLE_WEAPON", manufacturer(null)));

    merge(List.of(listing(liveUex, name, null)), twin, target, UexItemTwinRule.UNIQUE_NAME);

    assertThat(
            jdbc.queryForMap(
                "SELECT uex_item_id, manufacturer_id FROM game_item WHERE id = ?", target))
        .containsEntry("uex_item_id", liveUex)
        .containsEntry("manufacturer_id", aegis);
    assertThat(redirects.isMergedUexItemId(deadUex)).isTrue();
  }

  @Test
  void aTwinWhoseUexManufacturerDiffersFromTheGameFilesMergesAndTheGameRowKeepsItsOwn() {
    String name = uniqueName();
    int twinUex = uexId();
    UUID hardin = manufacturer(null);
    UUID target = p4kRow(name, "ARMOR", hardin, hardin);
    UUID twin = twin(name, twinUex, "CLOTHING", manufacturer(null));

    merge(List.of(listing(twinUex, name, null)), twin, target, UexItemTwinRule.UNIQUE_NAME);

    assertThat(
            jdbc.queryForMap(
                "SELECT uex_item_id, manufacturer_id, kind FROM game_item WHERE id = ?", target))
        .containsEntry("uex_item_id", twinUex)
        .containsEntry("manufacturer_id", hardin)
        .containsEntry("kind", "ARMOR");
  }

  @Test
  void aGameRowCarryingTheUnknownManufacturerTakesTheTwinsManufacturer() {
    String name = uniqueName();
    int twinUex = uexId();
    UUID rsi = manufacturer(null);
    UUID target = p4kRow(name, "VEHICLE_ITEM", unknownManufacturer(), null);
    UUID twin = twin(name, twinUex, "VEHICLE_ITEM", rsi);

    merge(List.of(listing(twinUex, name, null)), twin, target, UexItemTwinRule.UNIQUE_NAME);

    assertThat(
            jdbc.queryForMap(
                "SELECT uex_item_id, manufacturer_id FROM game_item WHERE id = ?", target))
        .containsEntry("uex_item_id", twinUex)
        .containsEntry("manufacturer_id", rsi);
  }

  @ParameterizedTest
  @CsvSource({"CLOTHING, ARMOR, ARMOR", "VEHICLE_WEAPON, VEHICLE_ITEM, VEHICLE_WEAPON"})
  void aTwinUexFilesUnderAnotherKindMergesIntoTheGameRowOfItsName(
      String uexKind, String gameKind, String mergedKind) {
    String name = uniqueName();
    int twinUex = uexId();
    UUID target = p4kRow(name, gameKind, null, null);
    UUID twin = twin(name, twinUex, uexKind, null);
    UUID recipe = blueprint(twin);

    merge(List.of(listing(twinUex, name, null)), twin, target, UexItemTwinRule.UNIQUE_NAME);

    assertThat(outputOf(Recipe.BLUEPRINT, recipe)).isEqualTo(target);
    assertThat(jdbc.queryForObject("SELECT kind FROM game_item WHERE id = ?", String.class, target))
        .isEqualTo(mergedKind);
  }

  private void merge(
      List<UexItemDto> listings, UUID twin, UUID target, UexItemTwinRule expectedRule) {
    UexIdentityCensus census = census(listings);
    UexItemTwins.Twin pair = new UexItemTwins.Twin(twin, target, expectedRule);
    assertThat(twinMerger.findTwins(listings, census)).contains(pair);
    assertThat(reconciliation.mergeUexTwin(pair, census, UUID.randomUUID())).isTrue();
    entityManager.flush();
    entityManager.clear();
  }

  private UUID wikiRow(String name, UUID gameUuid, @Nullable String className) {
    return insert(
        "INSERT INTO game_item (id, name, kind, external_uuid, p4k_uuid, class_name,"
            + " source_systems, scwiki_synced_at) VALUES (?, ?, 'GENERIC', ?, ?, ?, 'WIKI_ONLY',"
            + " now())",
        name,
        gameUuid,
        gameUuid,
        className);
  }

  private static UexIdentityCensus census(List<UexItemDto> listings) {
    return UexIdentityCensus.of(listings, UexItemDto::id, UexItemDto::uuid, UexItemDto::name, true);
  }

  private UUID gameRow(
      String name,
      @Nullable UUID externalUuid,
      @Nullable UUID p4kUuid,
      @Nullable String className,
      int uexItemId) {
    return insert(
        "INSERT INTO game_item (id, name, uex_name, kind, external_uuid, p4k_uuid, class_name,"
            + " uex_item_id, source_systems, scwiki_synced_at, uex_synced_at)"
            + " VALUES (?, ?, ?, 'GENERIC', ?, ?, ?, ?, 'BOTH', now(), now())",
        name,
        name,
        externalUuid,
        p4kUuid,
        className,
        uexItemId);
  }

  private UUID p4kRow(
      String name, String kind, @Nullable UUID manufacturer, @Nullable UUID p4kManufacturer) {
    return insert(
        "INSERT INTO game_item (id, name, kind, p4k_uuid, manufacturer_id, p4k_manufacturer_id,"
            + " source_systems, p4k_synced_at) VALUES (?, ?, ?, ?, ?, ?, 'P4K', now())",
        name,
        kind,
        UUID.randomUUID(),
        manufacturer,
        p4kManufacturer);
  }

  private UUID twin(String name, int uexItemId) {
    return twin(name, uexItemId, "GENERIC", null);
  }

  private UUID twin(String name, int uexItemId, String kind, @Nullable UUID manufacturer) {
    return insert(
        "INSERT INTO game_item (id, name, uex_name, kind, manufacturer_id, uex_item_id,"
            + " source_systems, uex_synced_at) VALUES (?, ?, ?, ?, ?, ?, 'UEX_ONLY', now())",
        name,
        name,
        kind,
        manufacturer,
        uexItemId);
  }

  private UUID unlisted(UUID twin) {
    jdbc.update("UPDATE game_item SET uex_deleted_at = now() WHERE id = ?", twin);
    return twin;
  }

  private UUID manufacturer(@Nullable UUID p4kUuid) {
    String name = "Twin Test Maker " + UUID.randomUUID();
    return insert(
        "INSERT INTO manufacturer (id, version, created_at, updated_at, name, abbreviation,"
            + " hidden, p4k_uuid) VALUES (?, 0, now(), now(), ?, 'TTM', false, ?)",
        name,
        p4kUuid);
  }

  private UUID unknownManufacturer() {
    return jdbc
        .queryForList("SELECT id FROM manufacturer WHERE p4k_uuid = ?", UUID.class, UNKNOWN_GUID)
        .stream()
        .findFirst()
        .orElseGet(() -> manufacturer(UNKNOWN_GUID));
  }

  private UUID blueprint(UUID item) {
    return insert(
        "INSERT INTO blueprint (id, scwiki_uuid, output_item_id) VALUES (?, ?, ?)",
        UUID.randomUUID(),
        item);
  }

  private UUID member() {
    return insert(
        "INSERT INTO app_user (id, username, version) VALUES (?, ?, 0)",
        "twin-" + UUID.randomUUID());
  }

  private void price(UUID item, UUID terminal, double price, long modified) {
    insert(
        "INSERT INTO game_item_price (id, game_item_id, terminal_id, price_buy,"
            + " date_modified, uex_synced_at) VALUES (?, ?, ?, ?, ?, now())",
        item,
        terminal,
        price,
        modified);
  }

  private UUID outputOf(Recipe table, UUID id) {
    return jdbc.queryForObject(table.outputQuery, UUID.class, id);
  }

  private UUID insert(String sql, Object... values) {
    UUID id = UUID.randomUUID();
    Object[] arguments = new Object[values.length + 1];
    arguments[0] = id;
    System.arraycopy(values, 0, arguments, 1, values.length);
    jdbc.update(sql, arguments);
    return id;
  }

  private int count(String sql, UUID id) {
    Integer found = jdbc.queryForObject(sql, Integer.class, id);
    return found == null ? 0 : found;
  }

  private static String uniqueName() {
    return "Twin Test Pistol " + UUID.randomUUID();
  }

  private static int uexId() {
    return Math.floorMod(UUID.randomUUID().hashCode(), 1_000_000_000) + 100_000;
  }

  private static UexItemDto listing(int id, String name, @Nullable UUID uuid) {
    return new UexItemDto(
        id,
        0,
        3,
        1,
        0,
        name,
        "twin-" + id,
        uuid == null ? "" : uuid.toString(),
        "1",
        null,
        null,
        0,
        null,
        "Personal Weapons",
        "Pistols",
        "Klaus & Werner",
        null,
        null,
        0,
        0,
        0,
        0,
        0,
        "4.8.0-LIVE",
        0L,
        0L,
        null);
  }

  /** A recipe table whose output item a merge repoints, read through a fixed query by id. */
  @RequiredArgsConstructor
  private enum Recipe {
    BLUEPRINT("SELECT output_item_id FROM blueprint WHERE id = ?"),
    PERSONAL_BLUEPRINT("SELECT output_item_id FROM personal_blueprint WHERE id = ?");

    /** The query selecting the output item of the row whose id it binds. */
    private final String outputQuery;
  }
}
