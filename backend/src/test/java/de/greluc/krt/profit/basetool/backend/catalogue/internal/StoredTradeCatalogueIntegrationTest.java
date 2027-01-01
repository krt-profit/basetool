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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoBoxValue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoLoadingFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialPrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PriceRowAges;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStation;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCommodityFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeOfferFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePlaceKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeTerminalFacts;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.assertj.core.api.recursive.comparison.RecursiveComparisonConfiguration;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads terminals, resource groups and commodities for trade routes from the Flyway-built schema
 * (REQ-TRADE-023, REQ-TRADE-025).
 */
@SpringBootTest
@Transactional
class StoredTradeCatalogueIntegrationTest {

  private static final String SYSTEM = "Trade-Test-System";
  private static final String STATION = "Trade-Test-Station";
  private static final String MOON = "Trade-Test-Moon";

  @Autowired private TradeCatalogueReader reader;
  @Autowired private TerminalRepository terminals;
  @Autowired private SpaceStationRepository stations;
  @Autowired private MoonRepository moons;
  @Autowired private StarSystemRepository starSystems;
  @Autowired private MaterialCategoryRepository categories;
  @Autowired private MaterialRepository materials;
  @Autowired private CargoLoadingRuleRepository loadingRules;
  @Autowired private MaterialPriceRepository prices;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private StarSystem system;

  @BeforeEach
  void setUp() {
    system = new StarSystem();
    system.setIdSystem(992_001);
    system.setName(SYSTEM);
    system.setIsAvailableLive(true);
    starSystems.save(system);
  }

  @Test
  @DisplayName("a star system reads with its name, an unknown id is left out")
  void aStarSystemReadsWithItsName() {
    assertThat(reader.starSystemNames(Set.of(system.getId(), UUID.randomUUID())))
        .isEqualTo(Map.of(system.getId(), SYSTEM));
  }

  @Test
  @DisplayName("the prices date from the last run that stored or confirmed all of them")
  void thePricesDateFromTheLastSuccessfulRun() {
    jdbc.update("DELETE FROM external_sync_run WHERE aggregate = 'COMMODITY_PRICE'");
    assertThat(reader.pricesSyncedAt()).isNull();

    Instant first = Instant.parse("2954-06-15T10:00:00Z");
    run(SyncAggregate.COMMODITY_PRICE, SyncRunStatus.SUCCESS, first);
    run(SyncAggregate.COMMODITY_PRICE, SyncRunStatus.UNCHANGED, first.plusSeconds(3_600));
    run(SyncAggregate.COMMODITY_PRICE, SyncRunStatus.PARTIAL, first.plusSeconds(7_200));
    run(SyncAggregate.COMMODITY_PRICE, SyncRunStatus.FAILED, first.plusSeconds(10_800));
    run(SyncAggregate.COMMODITY_PRICE, SyncRunStatus.RUNNING, first.plusSeconds(14_400));
    run(SyncAggregate.ORBIT_DISTANCE, SyncRunStatus.SUCCESS, first.plusSeconds(14_400));

    assertThat(reader.pricesSyncedAt()).isEqualTo(first.plusSeconds(3_609));
  }

  private void run(SyncAggregate aggregate, SyncRunStatus status, Instant startedAt) {
    ExternalSyncRun run = new ExternalSyncRun();
    run.setId(UUID.randomUUID());
    run.setSourceSystem(SyncSourceSystem.UEX);
    run.setAggregate(aggregate);
    run.setStatus(status);
    run.setSweepOutcome(SyncSweepOutcome.NOT_REQUIRED);
    run.setStartedAt(startedAt);
    run.setFinishedAt(status == SyncRunStatus.RUNNING ? null : startedAt.plusSeconds(9));
    entityManager.persist(run);
    entityManager.flush();
  }

  @Test
  @DisplayName("a terminal below a linked station reads as a stop at that station")
  void aTerminalReadsWithItsPlace() {
    UUID stationObject = starmapObject(null);
    UUID roomObject = starmapObject(stationObject);
    UUID station = station().getId();
    UUID terminal =
        terminal(row -> {
          row.setIsAutoLoad(true);
          row.setHasFreightElevator(true);
          row.setMaxContainerSize(24);
        });
    link("space_station", station, stationObject);
    link("terminal", terminal, roomObject);

    assertThat(facts(terminal))
        .contains(
            new TradeTerminalFacts(
                terminal,
                system.getId(),
                roomObject,
                TradePlaceKind.SPACE_STATION,
                24,
                true,
                false,
                true,
                true,
                true,
                false));
  }

  @Test
  @DisplayName("a stored container size of zero reads as unknown")
  void aContainerSizeOfZeroIsUnknown() {
    link("space_station", station().getId(), starmapObject(null));
    UUID terminal =
        terminal(row -> {
          row.setSpaceStationName(STATION);
          row.setMaxContainerSize(0);
        });

    assertThat(facts(terminal)).get().extracting(TradeTerminalFacts::maxContainerScu).isNull();
  }

  @Test
  @DisplayName("a terminal without a link of its own is at the linked station UEX names")
  void aTerminalIsAtItsLinkedParent() {
    link("space_station", station().getId(), starmapObject(null));
    UUID terminal = terminal(row -> row.setSpaceStationName(STATION));

    assertThat(facts(terminal))
        .get()
        .extracting(TradeTerminalFacts::placeKind, TradeTerminalFacts::armistice)
        .containsExactly(TradePlaceKind.SPACE_STATION, true);
  }

  @Test
  @DisplayName("a terminal whose station has no link hangs on the linked moon and is elsewhere")
  void aTerminalOfAnUnlinkedStationIsElsewhere() {
    station();
    Moon moon = new Moon();
    moon.setName(MOON);
    moon.setStarSystemName(SYSTEM);
    link("moon", moons.save(moon).getId(), starmapObject(null));
    UUID terminal =
        terminal(row -> {
          row.setSpaceStationName(STATION);
          row.setMoonName(MOON);
        });

    assertThat(facts(terminal))
        .get()
        .extracting(TradeTerminalFacts::placeKind, TradeTerminalFacts::armistice)
        .containsExactly(TradePlaceKind.OTHER, null);
  }

  @Test
  @DisplayName("terminals of one station share its starmap object as their place")
  void terminalsOfOneStationShareItsObject() {
    UUID stationObject = starmapObject(null);
    link("space_station", station().getId(), stationObject);
    UUID first = terminal(row -> row.setSpaceStationName(STATION));
    UUID second = terminal(row -> row.setSpaceStationName(STATION));

    assertThat(List.of(facts(first).orElseThrow(), facts(second).orElseThrow()))
        .extracting(TradeTerminalFacts::placeObjectId)
        .containsExactly(stationObject, stationObject);
  }

  @Test
  @DisplayName(
      "a terminal hanging on a moon alone has no place, whichever of them carries the link")
  void aBodyIsNeverAPlace() {
    station();
    Moon moon = new Moon();
    moon.setName(MOON);
    moon.setStarSystemName(SYSTEM);
    UUID moonObject = starmapObject(null);
    link("moon", moons.save(moon).getId(), moonObject);
    UUID below =
        terminal(row -> {
          row.setSpaceStationName(STATION);
          row.setMoonName(MOON);
        });
    UUID linked = terminal(_ -> {});
    link("terminal", linked, moonObject);

    assertThat(List.of(facts(below).orElseThrow(), facts(linked).orElseThrow()))
        .extracting(TradeTerminalFacts::placeObjectId)
        .containsOnlyNulls();
  }

  @ParameterizedTest
  @CsvSource(
      textBlock =
          """
          true,  true,  true
          true,  false, true
          true,       , true
          false, true,  true
               , true,  true
          false, false, false
          false,      , false
               , false, false
               ,      , false
          """)
  @DisplayName("a stop has refuelling when the terminal or its place says so")
  void theTerminalOrItsPlaceOffersRefuelling(
      @Nullable Boolean own, @Nullable Boolean place, boolean expected) {
    station().setHasRefuel(place);
    UUID terminal =
        terminal(row -> {
          row.setSpaceStationName(STATION);
          row.setIsRefuel(own);
        });

    assertThat(facts(terminal))
        .get()
        .extracting(TradeTerminalFacts::refuelling)
        .isEqualTo(expected);
  }

  @Test
  @DisplayName("only live, visible commodity terminals no admin hid are stops")
  void onlyOfferedCommodityTerminalsAreStops() {
    UUID item = terminal(row -> row.setType("item"));
    UUID hidden = terminal(row -> row.setHidden(true));
    UUID gone = terminal(row -> row.setIsAvailableLive(false));
    UUID invisible = terminal(row -> row.setIsVisible(false));
    UUID offered = terminal(_ -> {});

    assertThat(reader.terminals())
        .extracting(TradeTerminalFacts::id)
        .contains(offered)
        .doesNotContain(item, hidden, gone, invisible);
    assertThat(reader.liveStarSystemIds()).contains(system.getId());
  }

  @Test
  @DisplayName("a terminal or commodity no longer offered is still known, a foreign id is not")
  void withdrawnRowsAreStillKnown() {
    UUID hidden = terminal(row -> row.setHidden(true));
    UUID swept = commodity("Trade-Test-Swept", material -> material.setP4kDeletedAt(Instant.EPOCH));
    UUID foreign = UUID.randomUUID();

    assertThat(reader.knownTerminalIds(Set.of(hidden, foreign))).containsExactly(hidden);
    assertThat(reader.knownCommodityIds(Set.of(swept, foreign))).containsExactly(swept);
  }

  @Test
  @DisplayName("a commodity reads with its group, every group above it and its flags")
  void aCommodityReadsWithItsGroupsAndFlags() {
    MaterialCategory root = group("Trade-Test-Root", null);
    MaterialCategory leaf = group("Trade-Test-Leaf", root);
    UUID commodity =
        commodity(
            "Trade-Test-Commodity",
            material -> {
              material.setCategory(leaf);
              material.setIsIllegal(1);
              material.setIsExplosive(1);
              material.setIsVolatileQt(0);
            });

    assertThat(reader.commodities())
        .contains(
            new TradeCommodityFacts(
                commodity, Set.of(root.getId(), leaf.getId()), true, false, false, true, false));
    assertThat(reader.resourceGroupIds()).contains(root.getId(), leaf.getId());
  }

  @Test
  @DisplayName("the loading values come from every live record that states them")
  void theLoadingValuesComeFromTheLiveRecords() {
    loadingRule(rule -> {
      rule.setBaseLoadingSeconds(120.0);
      rule.setBoxLoadingSeconds(List.of(new CargoBoxValue(1, 2)));
    });
    loadingRule(rule -> rule.setBaseFee(150.0));
    loadingRule(rule -> {
      rule.setBaseUnloadingSeconds(7.0);
      rule.setP4kDeletedAt(Instant.parse("2954-06-15T12:00:00Z"));
    });

    assertThat(reader.cargoLoading())
        .isEqualTo(
            new CargoLoadingFacts(
                120.0, null, List.of(new CargoBoxValue(1, 2)), null, 150.0, null));
  }

  private void loadingRule(Consumer<CargoLoadingRule> values) {
    CargoLoadingRule rule = new CargoLoadingRule();
    rule.setP4kUuid(UUID.randomUUID());
    rule.setClassName("Trade-Test-" + rule.getP4kUuid());
    values.accept(rule);
    loadingRules.saveAndFlush(rule);
  }

  @Test
  @DisplayName("a price row reads with both sides, and a row without a price is left out")
  void aPriceRowReadsWithBothSides() {
    UUID terminal = terminal(_ -> {});
    UUID traded = commodity("Trade-Test-Traded", _ -> {});
    UUID unpriced = commodity("Trade-Test-Unpriced", _ -> {});
    Instant reportedAt = Instant.parse("2954-06-15T12:00:00Z");
    price(
        terminal,
        traded,
        row -> {
          row.setPriceBuy(new BigDecimal("12.50"));
          row.setPriceBuyAvg(new BigDecimal("11.75"));
          row.setScuBuy(40L);
          row.setInventoryGradeBuy(4);
          row.setPriceSell(new BigDecimal("20.00"));
          row.setScuSell(90L);
          row.setScuSellStock(70L);
          row.setInventoryGradeSell(2);
          row.setDateModified(reportedAt);
          row.setContainerSizes(List.of(8, 16));
        });
    price(terminal, unpriced, row -> row.setScuBuy(40L));

    assertThat(reader.offers())
        .filteredOn(offer -> offer.terminalId().equals(terminal))
        .usingRecursiveFieldByFieldElementComparator(
            RecursiveComparisonConfiguration.builder()
                .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .build())
        .containsExactly(
            new TradeOfferFacts(
                terminal,
                traded,
                new TradePrice(new BigDecimal("11.75"), new BigDecimal("12.50")),
                40L,
                4,
                new TradePrice(new BigDecimal("20.00"), new BigDecimal("20.00")),
                90L,
                70L,
                2,
                reportedAt,
                List.of(8, 16)));
  }

  @Test
  @DisplayName("price rows count by their report time, a limit belonging to the younger band")
  void priceRowsCountByTheirReportTime() {
    Instant freshSince = Instant.parse("2954-06-15T12:00:00Z");
    Instant staleSince = freshSince.minusSeconds(3600);
    PriceRowAges before = reader.priceRowAges(freshSince, staleSince);
    priceReportedAt(freshSince);
    priceReportedAt(freshSince.minusSeconds(1));
    priceReportedAt(staleSince);
    priceReportedAt(staleSince.minusSeconds(1));
    priceReportedAt(null);
    price(
        terminal(_ -> {}),
        commodity("Trade-Test-Unpriced", _ -> {}),
        row -> row.setDateModified(freshSince));

    PriceRowAges after = reader.priceRowAges(freshSince, staleSince);

    assertThat(after)
        .isEqualTo(new PriceRowAges(before.fresh() + 1, before.stale() + 2, before.expired() + 2));
  }

  private void priceReportedAt(@Nullable Instant reportedAt) {
    price(
        terminal(_ -> {}),
        commodity("Trade-Test-" + UUID.randomUUID(), _ -> {}),
        row -> {
          row.setPriceBuy(BigDecimal.TEN);
          row.setDateModified(reportedAt);
        });
  }

  @Test
  @DisplayName("what a terminal had on average stands in for no unknown stock or demand")
  void theAveragesOfAPriceRowAreNoStock() {
    UUID terminal = terminal(_ -> {});
    price(
        terminal,
        commodity("Trade-Test-Averaged", _ -> {}),
        row -> {
          row.setPriceBuy(BigDecimal.ONE);
          row.setPriceSell(BigDecimal.TEN);
          row.setScuBuyAvg(900L);
          row.setScuSellAvg(900L);
          row.setScuSellStockAvg(900L);
        });

    assertThat(reader.offers())
        .filteredOn(offer -> offer.terminalId().equals(terminal))
        .singleElement()
        .returns(null, TradeOfferFacts::stock)
        .returns(null, TradeOfferFacts::demand)
        .returns(null, TradeOfferFacts::saleStock);
  }

  private void price(UUID terminal, UUID commodity, Consumer<MaterialPrice> attributes) {
    MaterialPrice row = new MaterialPrice();
    row.setTerminal(terminals.getReferenceById(terminal));
    row.setMaterial(materials.getReferenceById(commodity));
    attributes.accept(row);
    prices.saveAndFlush(row);
  }

  @Test
  @DisplayName("a retired group is no filter value and a hidden commodity is not offered")
  void retiredRowsAreNotOffered() {
    MaterialCategory retired = group("Trade-Test-Retired", null);
    retired.setP4kDeletedAt(Instant.EPOCH);
    UUID hidden = commodity("Trade-Test-Hidden", material -> material.setIsVisible(false));

    assertThat(reader.resourceGroupIds()).doesNotContain(retired.getId());
    assertThat(reader.commodities()).extracting(TradeCommodityFacts::id).doesNotContain(hidden);
  }

  private Optional<TradeTerminalFacts> facts(UUID terminal) {
    return reader.terminals().stream().filter(facts -> facts.id().equals(terminal)).findFirst();
  }

  private UUID terminal(Consumer<Terminal> changes) {
    Terminal terminal = new Terminal();
    terminal.setName("Trade-Test-Terminal-" + UUID.randomUUID());
    terminal.setType("commodity");
    terminal.setIsAvailableLive(true);
    terminal.setIsVisible(true);
    terminal.setStarSystemName(SYSTEM);
    changes.accept(terminal);
    return terminals.save(terminal).getId();
  }

  private SpaceStation station() {
    SpaceStation station = new SpaceStation();
    station.setName(STATION);
    station.setStarSystemName(SYSTEM);
    station.setIsArmistice(true);
    station.setIsMonitored(false);
    station.setHasRefuel(true);
    return stations.save(station);
  }

  private MaterialCategory group(String name, @Nullable MaterialCategory parent) {
    MaterialCategory group = new MaterialCategory();
    group.setName(name);
    group.setP4kUuid(UUID.randomUUID());
    group.setParent(parent);
    return categories.save(group);
  }

  private UUID commodity(String name, Consumer<Material> changes) {
    Material material = new Material();
    material.setName(name);
    material.setType(MaterialType.REFINED);
    changes.accept(material);
    return materials.save(material).getId();
  }

  private UUID starmapObject(@Nullable UUID parent) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO starmap_object (id, p4k_uuid, class_name, parent_id, version)"
            + " VALUES (?, ?, ?, ?, 0)",
        id,
        UUID.randomUUID(),
        "trade_test_" + id,
        parent);
    return id;
  }

  private void link(String table, UUID row, UUID object) {
    entityManager.flush();
    jdbc.update("UPDATE " + table + " SET starmap_object_id = ? WHERE id = ?", object, row);
  }
}
