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
import static org.junit.jupiter.api.Assertions.assertAll;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The hold of a table ends only with the admin's box or with a run that judged every stored row and
 * removed no more than the guard allows of the rows before the held run (REQ-P4K-012). Each table
 * of {@link #tables} passes the same sequences of files.
 */
@SpringBootTest
@Transactional
class P4kTableHoldImportTest {

  /** The entries before the held run. */
  private static final int KNOWN = 15;

  /** The entries the held run would remove: 7 % of {@link #KNOWN}. */
  private static final int GONE = 1;

  /** The entries after the held run: {@link #GONE} is below 5 % of them. */
  private static final int ALL = 30;

  private static final String HELD = "SKIPPED_MASS_GUARD";
  private static final String HELD_BASE = "SKIPPED_MASS_GUARD_HELD_BASE";
  private static final String HOLD_STANDS = "MASS_GUARD_HOLD_STANDS";

  /** The entries of every file: items, or the vehicles an item is mounted on. */
  private static final List<UUID> ENTRIES = P4kSweepFixtures.guids(ALL);

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ShopRepository shopRepository;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private P4kImportRuns runs;

  /** The held run the checks of a table start from. */
  private P4kImportSavepoint savepoint;

  /** The bases of the holds on the table the last run left standing. */
  private List<Integer> standing = List.of();

  /**
   * A guarded table and its files.
   *
   * @param kind the kind the table belongs to
   * @param name the table's name in the report
   * @param file builds a complete file that states the table's rows for some entries
   * @param gaps what keeps a file from telling about every stored row
   */
  private record Table(
      @NotNull P4kKind kind,
      @NotNull String name,
      @NotNull Function<List<UUID>, ObjectNode> file,
      @NotNull List<Gap> gaps) {

    @Override
    @NotNull
    public String toString() {
      return name;
    }
  }

  /** What a file leaves open about the rows of a table. */
  private enum Gap {
    /** The owners of the rows are not complete. */
    PARTIAL((root, _) -> P4kReducedRecords.partial(root, P4kReducedRecords.ITEMS)),

    /** One dataset of the items has no row, so the items are no census. */
    EMPTY((root, _) -> P4kReducedRecords.rows(root, "configurations.clothing").removeAll()),

    /** The tags of a listed item cannot be read. */
    UNREADABLE_TAGS((root, item) ->
        P4kReducedRecords.attachment(root, item).set("tags", P4kCells.withState("unreadable"))),

    /** The mounts of the item cannot be read. */
    UNREADABLE_MOUNTS((root, _) ->
        P4kReducedRecords.item(root, P4kTestCatalogues.SHIELD)
            .set(MOUNTS_CELL, P4kCells.withState("unreadable"))),

    /** The stat sources of a listed item cannot be read. */
    UNREADABLE_STATS(P4kTableHoldImportTest::unreadableStats),

    /** A complete file does not list the item of some rows, which outlive it. */
    UNLISTED_ITEM(P4kReducedRecords::unlistItem),

    /** The paints are not complete. */
    PARTIAL_PAINTS((root, _) -> P4kReducedRecords.partial(root, P4kReducedRecords.PAINTS)),

    /** The file lists no paint. */
    NO_PAINTS((root, _) -> P4kReducedRecords.rows(root, P4kReducedRecords.PAINTS).removeAll()),

    /** The ships of the paint cannot be read. */
    UNREADABLE_PAINT_SHIPS(
        (root, _) -> paint(root).set(PAINT_SHIPS, P4kCells.withState("unreadable"))),

    /** One ship of the paint is named by a text that is no GUID. */
    MALFORMED_PAINT_SHIP((root, _) -> ((ArrayNode) paint(root).get(PAINT_SHIPS)).add("Aurora")),

    /** The shops are not complete. */
    PARTIAL_SHOPS((root, _) -> P4kReducedRecords.partial(root, P4kReducedRecords.SHOPS)),

    /** The file lists no shop. */
    NO_SHOPS((root, _) -> P4kShopFixtures.shops(root).removeAll()),

    /** One item of the shop cannot be read. */
    UNREADABLE_SHOP_ITEM((root, _) -> soldItems(root).add(P4kCells.withState("unreadable"))),

    /** One item of the shop is named by a text that is no GUID. */
    MALFORMED_SHOP_ITEM((root, _) -> soldItems(root).add("Aurora")),

    /** A complete file does not list the shop, whose rows outlive it. */
    UNLISTED_SHOP((root, _) ->
        P4kShopFixtures.shops(root)
            .removeIf(shop -> SHOP.equals(P4kReducedRecords.text(shop, "registryName")))),

    /** The ships are not complete. */
    PARTIAL_SHIPS((root, _) -> P4kReducedRecords.partial(root, P4kReducedRecords.SHIPS)),

    /** The file lists no variant. */
    NO_VARIANTS((root, _) ->
        P4kReducedRecords.keys(root, P4kReducedRecords.SHIPS, "guid")
            .forEach(ship -> P4kReducedRecords.ship(root, ship).putNull(VARIANT_OF))),

    /** The base of a listed ship cannot be read. */
    UNREADABLE_BASE((root, ship) ->
        P4kReducedRecords.ship(root, ship).set(VARIANT_OF, P4kCells.withState("unreadable"))),

    /** The base of a listed ship is named by a text that is no GUID. */
    MALFORMED_BASE((root, ship) -> P4kReducedRecords.ship(root, ship).put(VARIANT_OF, "Aurora")),

    /** The class name of a listed ship cannot be read. */
    UNREADABLE_CLASS_NAME((root, ship) ->
        P4kReducedRecords.ship(root, ship).set(CLASS_NAME, P4kCells.withState("unreadable"))),

    /** Two listed ships carry one class name. */
    REPEATED_CLASS_NAME((root, ship) ->
        P4kReducedRecords.ship(root, ship)
            .set(
                CLASS_NAME,
                P4kReducedRecords.ship(root, ENTRIES.getFirst()).get(CLASS_NAME).deepCopy())),

    /** The loadouts are not complete. */
    PARTIAL_LOADOUTS((root, _) -> P4kReducedRecords.partial(root, P4kReducedRecords.LOADOUTS)),

    /** The file lists no loadout. */
    NO_LOADOUTS((root, _) -> P4kReducedRecords.rows(root, P4kReducedRecords.LOADOUTS).removeAll()),

    /** One loadout does not say whose it is. */
    NAMELESS_LOADOUT(
        (root, owner) -> P4kReducedRecords.loadout(root, owner).put(ENTITY_GUID, "Aurora")),

    /** A port of one loadout names its item by a text that is no GUID. */
    MALFORMED_LOADOUT_ITEM((root, owner) ->
        P4kReducedRecords.addPort(P4kReducedRecords.loadout(root, owner), "krt")
            .put(ITEM, "Aurora"));

    private final BiConsumer<ObjectNode, UUID> change;

    Gap(@NotNull BiConsumer<ObjectNode, UUID> change) {
      this.change = change;
    }
  }

  /** The cell of an item's default mounts. */
  private static final String MOUNTS_CELL = "defaultMountEditability";

  /** The cell of a paint's ships. */
  private static final String PAINT_SHIPS = "shipGuids";

  /** The cell of a ship's base. */
  private static final String VARIANT_OF = "variantOf";

  /** The cell of a ship's class name. */
  private static final String CLASS_NAME = "className";

  /** The cell of a loadout's owner. */
  private static final String ENTITY_GUID = "entityGuid";

  /** The cell of a port's item. */
  private static final String ITEM = "itemGuid";

  /** The gaps of the loadouts, whoever owns them. */
  private static final List<Gap> LOADOUT_GAPS =
      List.of(
          Gap.PARTIAL_LOADOUTS, Gap.NO_LOADOUTS, Gap.NAMELESS_LOADOUT, Gap.MALFORMED_LOADOUT_ITEM);

  /** The gaps that leave out the owner of rows which outlive it. */
  private static final Set<Gap> OUTLIVING = Set.of(Gap.UNLISTED_ITEM, Gap.UNLISTED_SHOP);

  /** The Avenger paint of the fixture. */
  private static final UUID PAINT = UUID.fromString("05694347-4761-446b-8305-78e8af4b911a");

  /** The shop whose items change. */
  private static final String SHOP = P4kShopFixtures.DUMPERS_DEPOT;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
    savepoint = new P4kImportSavepoint(jdbc, entityManager);
    P4kSweepFixtures fixtures = new P4kSweepFixtures(gameItemRepository, shipTypeRepository);
    fixtures.knownItem(PAINT);
    fixtures.knownShips(ENTRIES);
  }

  /**
   * Lists the guarded tables.
   *
   * @return the tables
   */
  @NotNull
  static Stream<Table> tables() {
    return Stream.of(
        new Table(
            P4kKind.ITEM,
            "itemTags",
            P4kTableHoldImportTest::listing,
            List.of(Gap.PARTIAL, Gap.EMPTY, Gap.UNREADABLE_TAGS)),
        new Table(
            P4kKind.ITEM,
            "defaultMounts",
            P4kTableHoldImportTest::mountedOn,
            List.of(Gap.PARTIAL, Gap.EMPTY, Gap.UNREADABLE_MOUNTS)),
        new Table(
            P4kKind.ITEM,
            "itemStats",
            P4kTableHoldImportTest::withStats,
            List.of(Gap.PARTIAL, Gap.EMPTY, Gap.UNREADABLE_STATS, Gap.UNLISTED_ITEM)),
        new Table(
            P4kKind.ITEM,
            "itemFacts",
            P4kTableHoldImportTest::withStats,
            List.of(Gap.PARTIAL, Gap.EMPTY, Gap.UNREADABLE_STATS, Gap.UNLISTED_ITEM)),
        new Table(
            P4kKind.ITEM,
            "paints",
            P4kTableHoldImportTest::painted,
            List.of(
                Gap.PARTIAL_PAINTS,
                Gap.NO_PAINTS,
                Gap.UNREADABLE_PAINT_SHIPS,
                Gap.MALFORMED_PAINT_SHIP)),
        new Table(
            P4kKind.SHOP,
            "shopItems",
            P4kTableHoldImportTest::selling,
            List.of(
                Gap.PARTIAL_SHOPS,
                Gap.NO_SHOPS,
                Gap.UNREADABLE_SHOP_ITEM,
                Gap.MALFORMED_SHOP_ITEM,
                Gap.UNLISTED_SHOP)),
        new Table(
            P4kKind.SHIP,
            "shipVariants",
            P4kTableHoldImportTest::variants,
            List.of(
                Gap.PARTIAL_SHIPS,
                Gap.NO_VARIANTS,
                Gap.UNREADABLE_BASE,
                Gap.MALFORMED_BASE,
                Gap.UNREADABLE_CLASS_NAME,
                Gap.REPEATED_CLASS_NAME)),
        new Table(
            P4kKind.SHIP, "loadouts", P4kTableHoldImportTest::shipsWithLoadouts, LOADOUT_GAPS),
        new Table(
            P4kKind.ITEM, "itemLoadouts", P4kTableHoldImportTest::itemsWithLoadouts, LOADOUT_GAPS));
  }

  @ParameterizedTest
  @MethodSource("tables")
  void aHold_endsOnlyWithTheBox_orARunThatJudgesEveryRow(@NotNull Table table) {
    Hold held = hold(table);
    savepoint.set();

    assertAll(
        Stream.concat(
            Stream.of(fromTheHold("every row judged", () -> assertJudgedRunEndsTheHold(table))),
            table.gaps().stream().flatMap(gap -> ofGap(table, gap, held))));
  }

  @NotNull
  private Stream<Executable> ofGap(@NotNull Table table, @NotNull Gap gap, @NotNull Hold held) {
    Stream<Executable> any =
        Stream.of(
            fromTheHold(gap + " without the box", () -> assertHoldStands(table, gap, held)),
            fromTheHold(gap + " with the box", () -> assertBoxEndsTheHold(table, gap)));
    return OUTLIVING.contains(gap)
        ? Stream.concat(
            any,
            Stream.of(
                fromTheHold(
                    gap + " of a stamped owner",
                    () -> assertStampedOwnersRowsDoNotKeepTheHold(table, gap))))
        : any;
  }

  /** Makes a check start from the held run, whatever the checks before it stored. */
  @NotNull
  private Executable fromTheHold(@NotNull String name, @NotNull Executable check) {
    return () -> {
      savepoint.rollBack();
      assertAll(name, check);
    };
  }

  private void assertHoldStands(@NotNull Table table, @NotNull Gap gap, @NotNull Hold held) {
    List<String> between = rows(table, withGap(table, gap), false);

    assertThat(between).contains(HOLD_STANDS + " " + held.base() + " 0");
    assertThat(standing).containsExactly(held.base());
    assertThat(rows(table, goneFile(table), false))
        .containsExactly(HELD_BASE + " " + held.base() + " " + held.gone());
  }

  private void assertBoxEndsTheHold(@NotNull Table table, @NotNull Gap gap) {
    assertThat(rows(table, withGap(table, gap), true))
        .noneMatch(row -> row.startsWith(HOLD_STANDS));
    assertThat(standing).isEmpty();

    assertSwept(table);
  }

  private void assertJudgedRunEndsTheHold(@NotNull Table table) {
    assertThat(rows(table, P4kTestCatalogues.bytes(table.file().apply(ENTRIES)), false)).isEmpty();

    assertSwept(table);
  }

  private void assertStampedOwnersRowsDoNotKeepTheHold(@NotNull Table table, @NotNull Gap gap) {
    assertThat(rows(table, withGap(table, gap), false)).isNotEmpty();
    stampOwner(gap);

    assertThat(rows(table, withGap(table, gap), false)).isEmpty();
    assertThat(standing).isEmpty();
  }

  /**
   * Pairs each table whose rows outlive their owner with the gap that leaves the owner out.
   *
   * @return the pairs
   */
  @NotNull
  static Stream<Arguments> tablesOutlivingTheirOwner() {
    return tables()
        .flatMap(table ->
            table.gaps().stream().filter(OUTLIVING::contains).map(gap -> Arguments.of(table, gap)));
  }

  @ParameterizedTest
  @MethodSource("tablesOutlivingTheirOwner")
  void theRowsOfAStampedOwnerTheFileListsAgain_countInAPreviewAsInItsApply(
      @NotNull Table table, @NotNull Gap gap) {
    byte[] first = P4kTestCatalogues.bytes(table.file().apply(ENTRIES.subList(0, KNOWN)));
    runs.apply(first, true, true);
    List<String> held = rows(table, runs.previewWithReport(goneFile(table)).changes());
    stampOwner(gap);

    assertThat(rows(table, goneFile(table), false)).isNotEmpty().isEqualTo(held);
  }

  private void stampOwner(@NotNull Gap gap) {
    if (gap == Gap.UNLISTED_SHOP) {
      shopRepository.findAll().stream()
          .filter(shop -> SHOP.equals(shop.getRegistryName()))
          .forEach(shop -> shop.setP4kDeletedAt(Instant.EPOCH));
    } else {
      Stream.of(ENTRIES.getFirst(), ENTRIES.getLast())
          .map(guid -> gameItemRepository.findByP4kUuid(guid).orElseThrow())
          .forEach(item -> item.setP4kDeletedAt(Instant.EPOCH));
    }
  }

  /**
   * What the guard holds back.
   *
   * @param base the rows the share is taken of
   * @param gone the rows the held run would have removed
   */
  private record Hold(int base, int gone) {}

  @NotNull
  private Hold hold(@NotNull Table table) {
    runs.apply(P4kTestCatalogues.bytes(table.file().apply(ENTRIES.subList(0, KNOWN))), true, true);
    List<String> held = rows(table, goneFile(table), false);
    assertThat(held).singleElement().asString().startsWith(HELD + " ");
    String[] numbers = held.getFirst().split(" ");
    return new Hold(Integer.parseInt(numbers[1]), Integer.parseInt(numbers[2]));
  }

  private static byte @NotNull [] goneFile(@NotNull Table table) {
    return P4kTestCatalogues.bytes(table.file().apply(ENTRIES.subList(GONE, ALL)));
  }

  private static byte @NotNull [] withGap(@NotNull Table table, @NotNull Gap gap) {
    ObjectNode root = table.file().apply(ENTRIES);
    gap.change.accept(root, ENTRIES.getLast());
    return P4kTestCatalogues.bytes(root);
  }

  private void assertSwept(@NotNull Table table) {
    P4kImportResultDto result = runs.apply(goneFile(table), true);

    assertThat(result.sweeps())
        .filteredOn(sweep -> table.name().equals(sweep.dataset()))
        .singleElement()
        .satisfies(sweep -> {
          assertThat(sweep.outcome()).isEqualTo(P4kSweepOutcome.SWEPT);
          assertThat(sweep.toStamp()).isPositive();
          assertThat(sweep.stored()).isNull();
        });
  }

  /**
   * Applies a file and reads the report's rows about the sweep of a table; without the box, the
   * preview of the file has to report the same.
   *
   * @param table the table
   * @param file the file
   * @param box whether the admin ticks the mass guard's box
   * @return the reason, the base and the rows to remove, one line per row
   */
  @NotNull
  private List<String> rows(@NotNull Table table, byte @NotNull [] file, boolean box) {
    List<String> preview = box ? List.of() : rows(table, runs.previewWithReport(file).changes());
    P4kImportResultDto result = runs.apply(file, true, box);
    standing =
        Objects.requireNonNull(result.standingHolds()).stream()
            .filter(hold -> hold.kind() == table.kind() && table.name().equals(hold.dataset()))
            .map(P4kImportResultDto.Hold::known)
            .toList();
    List<String> applied = rows(table, P4kImportRuns.report(changeRepository, result.runId()));
    if (!box) {
      assertThat(applied).isEqualTo(preview);
    }
    return applied;
  }

  @NotNull
  private static List<String> rows(@NotNull Table table, @NotNull List<P4kImportChange> changes) {
    return changes.stream()
        .filter(change -> change.getChangeType() == P4kChangeType.SWEEP_SKIPPED)
        .filter(change -> change.getKind() == table.kind())
        .filter(change -> table.name().equals(change.getClassName()))
        .map(change ->
            change.getFieldName() + " " + change.getOldValue() + " " + change.getNewValue())
        .toList();
  }

  @NotNull
  private static ObjectNode listing(@NotNull List<UUID> items) {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kSweepFixtures.listOnlyItems(root, P4kTestCatalogues.SHIELD, items);
    return root;
  }

  @NotNull
  private static ObjectNode withStats(@NotNull List<UUID> items) {
    ObjectNode root = listing(ENTRIES);
    for (UUID item : ENTRIES) {
      if (!items.contains(item)) {
        P4kReducedRecords.ITEM_STATS.forEach(
            path -> P4kReducedRecords.remove(root, path, "ownerGuid", item.toString()));
      }
    }
    return root;
  }

  private static void unreadableStats(@NotNull ObjectNode root, @NotNull UUID item) {
    for (String path : P4kReducedRecords.ITEM_STATS) {
      for (JsonNode row : P4kReducedRecords.rows(root, path)) {
        if (item.toString().equals(P4kReducedRecords.text(row, "ownerGuid"))) {
          List<String> cells =
              row.properties().stream()
                  .filter(field -> field.getValue().has("state"))
                  .map(Map.Entry::getKey)
                  .filter(field -> !field.startsWith("owner"))
                  .toList();
          cells.forEach(cell -> ((ObjectNode) row).set(cell, P4kCells.withState("unreadable")));
        }
      }
    }
  }

  @NotNull
  private static ObjectNode paint(@NotNull ObjectNode root) {
    return P4kReducedRecords.row(root, P4kReducedRecords.PAINTS, "itemGuid", PAINT.toString());
  }

  @NotNull
  private static ObjectNode painted(@NotNull List<UUID> ships) {
    ObjectNode root = variants(ENTRIES);
    ArrayNode list = paint(root).putArray(PAINT_SHIPS);
    ships.forEach(ship -> list.add(ship.toString()));
    return root;
  }

  @NotNull
  private static ArrayNode soldItems(@NotNull ObjectNode root) {
    return P4kShopFixtures.itemGuids(root, SHOP);
  }

  @NotNull
  private static ObjectNode selling(@NotNull List<UUID> items) {
    ObjectNode root = listing(ENTRIES);
    P4kShopFixtures.withItems(P4kShopFixtures.shop(root, SHOP), items.toArray(UUID[]::new));
    return root;
  }

  @NotNull
  private static ObjectNode variants(@NotNull List<UUID> ships) {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kSweepFixtures.listOnlyShips(root, P4kTestCatalogues.AI_SHIP, ships);
    return root;
  }

  @NotNull
  private static ObjectNode shipsWithLoadouts(@NotNull List<UUID> ships) {
    return withLoadouts(variants(ENTRIES), "ship", ships);
  }

  @NotNull
  private static ObjectNode itemsWithLoadouts(@NotNull List<UUID> items) {
    return withLoadouts(listing(ENTRIES), "item", items);
  }

  @NotNull
  private static ObjectNode withLoadouts(
      @NotNull ObjectNode root, @NotNull String kind, @NotNull List<UUID> owners) {
    for (UUID owner : owners) {
      P4kReducedRecords.copy(
              root,
              P4kReducedRecords.LOADOUTS,
              ENTITY_GUID,
              P4kTestCatalogues.PLAYER_SHIP.toString(),
              owner.toString())
          .put("entityKind", kind);
    }
    return P4kTestCatalogues.withSelection(root, P4kReducedRecords.LOADOUTS, "all");
  }

  @NotNull
  private static ObjectNode mountedOn(@NotNull List<UUID> vehicles) {
    ObjectNode root = P4kTestCatalogues.tree();
    for (JsonNode item : P4kReducedRecords.rows(root, P4kReducedRecords.ITEMS)) {
      ((ObjectNode) item).remove(MOUNTS_CELL);
    }
    ObjectNode cell =
        P4kReducedRecords.item(root, P4kTestCatalogues.SHIELD)
            .putObject(MOUNTS_CELL)
            .put("state", "present")
            .put("containsEncryptedSource", false);
    ArrayNode mounts = cell.putObject("value").putArray("byVehicle");
    vehicles.forEach(vehicle ->
        mounts
            .addObject()
            .put("vehicleGuid", vehicle.toString())
            .put("editable", 1)
            .put("uneditable", 0));
    return root;
  }
}
