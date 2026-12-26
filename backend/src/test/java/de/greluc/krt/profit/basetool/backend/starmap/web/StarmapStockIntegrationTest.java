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

package de.greluc.krt.profit.basetool.backend.starmap.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarSystem;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryCatalog;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItem;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.MembershipRole;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembership;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipId;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.personalinventory.internal.PersonalInventoryItem;
import de.greluc.krt.profit.basetool.backend.platform.api.OrgUnitContextualAuthority;
import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryOrderStatus;
import de.greluc.krt.profit.basetool.backend.refinery.internal.RefineryGood;
import de.greluc.krt.profit.basetool.backend.refinery.internal.RefineryOrder;
import de.greluc.krt.profit.basetool.backend.scope.api.RequestScopeResolver;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockBlock;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockSection;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.hibernate.engine.spi.SessionImplementor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The map shows stock under the rights of the stock's own pages and leaks none (REQ-MAP-020). */
@SpringBootTest
@Transactional
class StarmapStockIntegrationTest {

  private static final String STOCK = "/api/v1/starmap/places/stock";
  private static final String PLACES = "/api/v1/starmap/matches/stock";
  private static final String SYSTEM = "Stocktest";

  @Autowired private WebApplicationContext context;
  @Autowired private SquadronRepository squadrons;
  @Autowired private OrgUnitRepository orgUnits;
  @Autowired private LocationRepository locations;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entities;

  private final JsonMapper json = JsonMapper.builder().build();

  private MockMvc mockMvc;
  private HangarFixtures hangar;
  private ShipType shipType;
  private GameItem rifle;
  private Squadron alpha;
  private Squadron beta;
  private Material gold;
  private Material silver;
  private Location place;
  private Map<Caller, User> users;

  /** Who asks. All but the last three belong to the squadron alpha. */
  private enum Caller {
    MEMBER,
    LOGISTICIAN,
    OFFICER,
    ADMIN,
    STRANGER,
    WITHOUT_UNIT,
    WITHOUT_ROLE
  }

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    hangar = HangarFixtures.of(context).withTag("Stock" + UUID.randomUUID());
    shipType = hangar.shipType("Hauler", false);
    rifle = new GameItem();
    rifle.setName("Stock Rifle");
    entities.persist(rifle);
    alpha = OrgUnitFixtures.persistedProfitSquadron(squadrons, orgUnits, "Stock Alpha", "SKA");
    beta = OrgUnitFixtures.persistedProfitSquadron(squadrons, orgUnits, "Stock Beta", "SKB");
    gold = material("Stock Gold");
    silver = material("Stock Silver");
    StarSystem system = new StarSystem();
    system.setName(SYSTEM);
    system.setIsAvailableLive(true);
    entities.persist(system);
    place = place("Stock Harbor");
    users = new TreeMap<>();
    for (Caller caller : Caller.values()) {
      users.put(caller, hangar.user(caller.name()));
    }
    join(Caller.MEMBER, alpha, MembershipRole.MEMBER);
    join(Caller.LOGISTICIAN, alpha, MembershipRole.MEMBER);
    join(Caller.OFFICER, alpha, MembershipRole.STAFFELLEITER);
    join(Caller.STRANGER, beta, MembershipRole.MEMBER);
  }

  @ParameterizedTest
  @EnumSource(Caller.class)
  @DisplayName("each section shows exactly what its page shows the caller at the place")
  void eachSectionMatchesItsPage(Caller caller) throws Exception {
    stockEverything(place);
    stockEverything(place("Stock Elsewhere"));
    entities.flush();
    entities.clear();

    for (UUID pin : Arrays.asList(null, alpha.getId())) {
      JsonNode stock = stock(caller, pin, place);

      assertThat(names(stock, "OWN_LAGER"))
          .as("own Lager, pin %s", pin)
          .isEqualTo(lagerPage(caller, pin, "/api/v1/inventory/my-inventory/grouped"));
      assertThat(names(stock, "UNIT_LAGER"))
          .as("unit Lager, pin %s", pin)
          .isEqualTo(
              caller == Caller.WITHOUT_ROLE
                  ? Map.of()
                  : lagerPage(caller, pin, "/api/v1/inventory/all/grouped"));
      assertThat(entries(stock, "OWN_SHIPS"))
          .isEqualTo(pageTotal(caller, pin, "/api/v1/hangar/my-ships"));
      assertThat(entries(stock, "OWN_INVENTORY"))
          .isEqualTo(pageTotal(caller, pin, "/api/v1/personal-inventory"));
      assertThat(entries(stock, "OWN_REFINERY_ORDERS"))
          .isEqualTo(
              pageTotal(caller, pin, "/api/v1/refinery-orders/my-orders?status=OPEN,IN_PROGRESS"));
      assertThat(entries(stock, "UNIT_REFINERY_ORDERS"))
          .isEqualTo(pageTotal(caller, pin, "/api/v1/refinery-orders/all?status=OPEN,IN_PROGRESS"));
    }
  }

  @ParameterizedTest
  @EnumSource(Caller.class)
  @DisplayName("each source names exactly the places and entries its section shows the caller")
  void thePlacesMatchTheSections(Caller caller) throws Exception {
    final Location elsewhere = place("Stock Elsewhere");
    final Location empty = place("Stock Empty");
    stockEverything(place);
    stockEverything(elsewhere);
    stockEverything(elsewhere);
    entities.flush();
    entities.clear();

    for (UUID pin : Arrays.asList(null, alpha.getId())) {
      Map<String, Map<String, Long>> expected = new TreeMap<>();
      for (Location at : List.of(place, elsewhere, empty)) {
        stock(caller, pin, at)
            .get("sections")
            .valueStream()
            .forEach(section ->
                expected
                    .computeIfAbsent(section.get("section").asString(), _ -> new TreeMap<>())
                    .put(at.getId().toString(), section.get("entries").asLong()));
      }

      assertThat(places(caller, pin)).as("pin %s", pin).isEqualTo(expected);
    }
  }

  @ParameterizedTest
  @EnumSource(MapStockBlock.class)
  @DisplayName("the places cost the same statements and load no entry, however much lies there")
  void thePlacesAreCountedInTheDatabase(MapStockBlock block) throws Exception {
    stockEverything(place);
    final StatementCounter.Measured<Long> few = loadedByThePlaces(block);
    stockEverything(place("Stock Elsewhere"));
    stockEverything(place("Stock Yonder"));

    StatementCounter.Measured<Long> many = loadedByThePlaces(block);

    assertThat(many.statements()).isEqualTo(few.statements());
    assertThat(many.result()).as("Lager entries loaded for an admin without a pin").isZero();
  }

  @ParameterizedTest
  @EnumSource(Source.class)
  @DisplayName("what a caller may not see marks no place, for an officer and an admin neither")
  void nothingUnseenMarksAPlace(Source source) throws Exception {
    source.store(this);

    for (Caller caller : source.excluded) {
      for (UUID pin : Arrays.asList(null, alpha.getId())) {
        assertThat(places(caller, pin)).as("%s, pin %s", caller, pin).isEmpty();
      }
    }
    assertThat(places(Caller.MEMBER, null)).containsKey(source.section);
  }

  /** One entry of the member per stock source, and who must learn nothing of it. */
  private enum Source {
    OWN_LAGER(
        "OWN_LAGER",
        test -> test.lager(Caller.MEMBER, test.gold, 5, null, true),
        Caller.LOGISTICIAN,
        Caller.OFFICER,
        Caller.ADMIN,
        Caller.STRANGER,
        Caller.WITHOUT_UNIT,
        Caller.WITHOUT_ROLE),
    OWN_INVENTORY(
        "OWN_INVENTORY",
        test -> test.personal(Caller.MEMBER, "Medpen"),
        Caller.LOGISTICIAN,
        Caller.OFFICER,
        Caller.ADMIN,
        Caller.STRANGER,
        Caller.WITHOUT_UNIT,
        Caller.WITHOUT_ROLE),
    OWN_SHIPS(
        "OWN_SHIPS",
        test -> test.ship(Caller.MEMBER, test.alpha),
        Caller.LOGISTICIAN,
        Caller.OFFICER,
        Caller.ADMIN,
        Caller.STRANGER,
        Caller.WITHOUT_UNIT,
        Caller.WITHOUT_ROLE),
    REFINERY_ORDERS(
        "OWN_REFINERY_ORDERS",
        test ->
            test.order(
                Caller.MEMBER, test.alpha, RefineryOrderStatus.IN_PROGRESS, Duration.ofHours(2)),
        Caller.STRANGER,
        Caller.WITHOUT_UNIT,
        Caller.WITHOUT_ROLE),
    UNIT_LAGER(
        "UNIT_LAGER",
        test -> test.lager(Caller.MEMBER, test.gold, 5, test.alpha, false),
        Caller.STRANGER,
        Caller.WITHOUT_UNIT,
        Caller.WITHOUT_ROLE);

    private final String section;
    private final Consumer<StarmapStockIntegrationTest> store;
    private final List<Caller> excluded;

    Source(String section, Consumer<StarmapStockIntegrationTest> store, Caller... excluded) {
      this.section = section;
      this.store = store;
      this.excluded = List.of(excluded);
    }

    private void store(StarmapStockIntegrationTest test) {
      store.accept(test);
    }
  }

  @Test
  @DisplayName("a hidden loaner and a finished refinery order mark no place")
  void whatThePagesLeaveOutMarksNoPlace() throws Exception {
    hiddenLoaner(Caller.MEMBER);
    order(Caller.MEMBER, alpha, RefineryOrderStatus.COMPLETED, Duration.ofHours(-1));
    hangar.ship(users.get(Caller.MEMBER), shipType, HangarFixtures.ownedBy(alpha));

    assertThat(places(Caller.MEMBER, null)).isEmpty();
  }

  @Test
  @DisplayName("an own shared entry stands in both blocks and counts once")
  void anOwnSharedEntryCountsOnce() throws Exception {
    lager(Caller.MEMBER, gold, 100, alpha, false);
    lager(Caller.MEMBER, gold, 7, null, true);
    lager(Caller.OFFICER, gold, 50, alpha, false);
    order(Caller.MEMBER, alpha, RefineryOrderStatus.IN_PROGRESS, Duration.ofHours(2));

    JsonNode stock = stock(Caller.MEMBER, null, place);

    assertThat(sections(stock))
        .containsExactly("OWN_LAGER", "OWN_REFINERY_ORDERS", "UNIT_LAGER", "UNIT_REFINERY_ORDERS");
    assertThat(stock.get("entries").asLong()).isEqualTo(4);
    JsonNode own = section(stock, "OWN_LAGER").get("rows").get(0);
    assertThat(own.get("amount").asDouble()).isEqualTo(107);
    assertThat(own.get("orgUnit").isNull()).isTrue();
    JsonNode shared = section(stock, "UNIT_LAGER").get("rows").get(0);
    assertThat(shared.get("amount").asDouble()).isEqualTo(150);
    assertThat(shared.get("ownAmount").asDouble()).isEqualTo(100);
    assertThat(shared.get("orgUnit").asString()).isEqualTo("SKA");
    assertThat(shared.get("unit").asString()).isEqualTo("SCU");
  }

  @Test
  @DisplayName("an entry marked stolen and an item count, a loaner its holder hid does not")
  void aHiddenLoanerStaysHidden() throws Exception {
    stored(Caller.MEMBER, gold, alpha, item -> item.setStolen(true));
    stored(Caller.MEMBER, null, alpha, item -> item.setGameItem(rifle));
    hiddenLoaner(Caller.MEMBER);

    JsonNode stock = stock(Caller.MEMBER, null, place);

    assertThat(sections(stock)).containsExactly("OWN_LAGER", "UNIT_LAGER");
    assertThat(names(stock, "OWN_LAGER")).isEqualTo(Map.of("Stock Gold", 1.0, "Stock Rifle", 1.0));
    assertThat(stock.toString()).doesNotContainIgnoringCase("stolen");
  }

  @Test
  @DisplayName("without an active unit the rows of all units are shown, one per unit")
  void withoutAnActiveUnitEachRowNamesItsUnit() throws Exception {
    join(Caller.MEMBER, beta, MembershipRole.MEMBER);
    lager(Caller.OFFICER, gold, 50, alpha, false);
    lager(Caller.STRANGER, gold, 20, beta, false);

    JsonNode all = section(stock(Caller.MEMBER, null, place), "UNIT_LAGER");
    assertThat(all.get("allUnits").asBoolean()).isTrue();
    assertThat(all.get("rows").valueStream().map(row -> row.get("orgUnit").asString()))
        .containsExactly("SKA", "SKB");

    JsonNode one = section(stock(Caller.MEMBER, beta.getId(), place), "UNIT_LAGER");
    assertThat(one.get("allUnits").asBoolean()).isFalse();
    assertThat(one.get("rows").valueStream().map(row -> row.get("amount").asDouble()))
        .containsExactly(20.0);
  }

  @ParameterizedTest
  @EnumSource(
      value = Caller.class,
      names = {"MEMBER", "LOGISTICIAN", "OFFICER", "ADMIN"})
  @DisplayName("another member's ship and personal items change nothing, for an officer neither")
  void aForeignShipChangesNothing(Caller caller) throws Exception {
    lager(Caller.MEMBER, gold, 5, alpha, false);
    String before = stock(caller, alpha.getId(), place).toString();

    ship(Caller.STRANGER, alpha);
    personal(Caller.STRANGER, "Hidden thing");
    lager(Caller.STRANGER, silver, 3, null, true);

    assertThat(stock(caller, alpha.getId(), place)).hasToString(before);
    assertThat(stock(caller, null, place).toString()).doesNotContain("Hidden", "Silver", "SHIPS");
  }

  @ParameterizedTest
  @EnumSource(
      value = Caller.class,
      names = {"STRANGER", "WITHOUT_UNIT", "WITHOUT_ROLE"})
  @DisplayName("a place with nothing in the caller's reach looks like an empty one")
  void aPlaceOutOfReachLooksEmpty(Caller caller) throws Exception {
    lager(Caller.MEMBER, gold, 100, alpha, false);
    ship(Caller.MEMBER, alpha);
    personal(Caller.MEMBER, "Medpen");
    order(Caller.MEMBER, alpha, RefineryOrderStatus.IN_PROGRESS, Duration.ofHours(2));

    JsonNode stock = stock(caller, null, place);

    assertThat(stock).isEqualTo(stock(caller, null, place("Stock Empty")));
    assertThat(stock.get("entries").asLong()).isZero();
    assertThat(stock.get("sections")).isEmpty();
    mockMvc
        .perform(as(caller, null, get(STOCK + "/UNIT_LAGER?id={id}", place.getId())))
        .andExpect(status().isNotFound());
  }

  @Test
  @DisplayName("a refinery order shows its materials, how far it is and no owner")
  void aRefineryOrderShowsHowFarItIs() throws Exception {
    order(Caller.OFFICER, alpha, RefineryOrderStatus.IN_PROGRESS, Duration.ofHours(2));
    order(Caller.OFFICER, alpha, RefineryOrderStatus.IN_PROGRESS, Duration.ofHours(-1));
    order(Caller.OFFICER, alpha, RefineryOrderStatus.COMPLETED, Duration.ofHours(-1));

    JsonNode stock = stock(Caller.MEMBER, null, place);

    JsonNode orders = section(stock, "UNIT_REFINERY_ORDERS").get("rows");
    assertThat(orders.valueStream().map(row -> row.get("state").asString()))
        .containsExactly("READY", "RUNNING");
    assertThat(orders.get(0).get("name").asString()).isEqualTo("Stock Gold");
    assertThat(stock.toString())
        .doesNotContain(users.get(Caller.OFFICER).getUsername())
        .doesNotContain(users.get(Caller.OFFICER).getId().toString());
  }

  @Test
  @DisplayName("a long section comes page by page")
  void aLongSectionIsPaged() throws Exception {
    for (int i = 0; i < 25; i++) {
      personal(Caller.MEMBER, "Item %02d".formatted(i));
    }

    JsonNode first = section(stock(Caller.MEMBER, null, place), "OWN_INVENTORY");
    assertThat(first.get("totalRows").asInt()).isEqualTo(25);
    assertThat(first.get("rows")).hasSize(20);
    JsonNode second =
        read(as(Caller.MEMBER, null, get(STOCK + "/OWN_INVENTORY?id={id}&page=1", place.getId())));
    assertThat(second.get("rows").valueStream().map(row -> row.get("name").asString()))
        .containsExactly("Item 20", "Item 21", "Item 22", "Item 23", "Item 24");
  }

  /** Puts an entry of every kind and owner at a place. */
  private void stockEverything(Location at) {
    Location before = place;
    place = at;
    for (Caller owner : Caller.values()) {
      OrgUnit unit = owner == Caller.STRANGER ? beta : alpha;
      lager(owner, gold, 10 + owner.ordinal(), unit, false);
      lager(owner, silver, 1, null, true);
      ship(owner, unit);
      personal(owner, "Medpen of " + owner);
      order(owner, unit, RefineryOrderStatus.IN_PROGRESS, Duration.ofHours(2));
      order(owner, unit, RefineryOrderStatus.COMPLETED, Duration.ofHours(-2));
      stored(owner, gold, unit, item -> item.setStolen(true));
      stored(
          owner,
          null,
          unit,
          item -> {
            item.setGameItem(rifle);
            item.setAmount(2.0);
          });
      hiddenLoaner(owner);
    }
    place = before;
  }

  private Location place(String name) {
    Location location = new Location();
    location.setName(name);
    Location saved = locations.saveAndFlush(TestPlaces.onOwnObject(location, jdbc));
    jdbc.update(
        "UPDATE starmap_object SET star_system = lower(?) WHERE id = ?", SYSTEM, saved.getId());
    return saved;
  }

  private Material material(String name) {
    Material material = new Material();
    material.setName(name);
    material.setType(MaterialType.REFINED);
    entities.persist(material);
    return material;
  }

  private void join(Caller caller, OrgUnit unit, MembershipRole role) {
    OrgUnitMembership membership = new OrgUnitMembership();
    membership.setId(new OrgUnitMembershipId(users.get(caller).getId(), unit.getId()));
    membership.setUser(users.get(caller));
    membership.setRole(role);
    membership.setJoinedAt(Instant.now());
    entities.persist(membership);
  }

  private void lager(
      Caller owner, Material material, double amount, @Nullable OrgUnit unit, boolean personal) {
    stored(
        owner,
        material,
        unit,
        item -> {
          item.setAmount(amount);
          item.setPersonal(personal);
        });
  }

  private void stored(
      Caller owner,
      @Nullable Material material,
      @Nullable OrgUnit unit,
      Consumer<InventoryItem> details) {
    InventoryItem item = new InventoryItem();
    item.setUser(users.get(owner));
    item.setMaterial(material);
    item.setLocation(place);
    item.setQuality(material == null ? null : 500);
    item.setAmount(1.0);
    item.setOwningOrgUnit(unit);
    details.accept(item);
    entities.persist(item);
  }

  /** Puts a loaner at the place that its holder hid. */
  private void hiddenLoaner(Caller owner) {
    User holder = users.get(owner);
    ShipType loanerType = hangar.shipType("Loaner " + UUID.randomUUID(), false);
    hangar.ship(
        holder,
        loanerType,
        ship -> {
          ship.setOrigin(ShipOrigin.LOANER);
          ship.setInsurance(null);
          ship.setName(null);
          ship.setLocation(place);
        });
    entities.flush();
    jdbc.update(
        "INSERT INTO hangar_loaner_hidden (owner_id, ship_type_id, hidden_at)"
            + " VALUES (?, ?, now()) ON CONFLICT DO NOTHING",
        holder.getId(),
        loanerType.getId());
  }

  private void ship(Caller owner, OrgUnit unit) {
    Consumer<Ship> there = ship -> ship.setLocation(place);
    hangar.ship(users.get(owner), shipType, HangarFixtures.ownedBy(unit).andThen(there));
  }

  private void personal(Caller owner, String name) {
    PersonalInventoryItem item = new PersonalInventoryItem();
    item.setOwnerUserId(users.get(owner).getId());
    item.setName(name);
    item.setLocation(place);
    item.setLocationNameSnapshot(place.getName());
    item.setQuantity(3);
    entities.persist(item);
  }

  private void order(Caller owner, OrgUnit unit, RefineryOrderStatus status, Duration left) {
    Duration run = Duration.ofHours(4);
    RefineryOrder order = new RefineryOrder();
    order.setOwner(users.get(owner));
    order.setLocation(place);
    order.setOwningOrgUnit(unit);
    order.setStatus(status);
    order.setStartedAt(Instant.now().plus(left).minus(run));
    order.setDurationMinutes(run.toMinutes());
    RefineryGood good = new RefineryGood();
    good.setInputMaterial(gold);
    good.setInputQuantity(100);
    good.setOutputMaterial(gold);
    good.setOutputQuantity(250);
    good.setQuality(500);
    order.addGood(good);
    entities.persist(order);
  }

  private JsonNode stock(Caller caller, @Nullable UUID pin, Location at) throws Exception {
    entities.flush();
    entities.clear();
    return read(as(caller, pin, get(STOCK + "?id={id}", at.getId())));
  }

  /** Reads the places of a block as an admin and counts the Lager entries that loads. */
  private StatementCounter.Measured<Long> loadedByThePlaces(MapStockBlock block) throws Exception {
    entities.flush();
    entities.clear();
    return StatementCounter.measured(() -> {
      read(as(Caller.ADMIN, null, get(PLACES).param("block", block.name())));
      return entities
          .unwrap(SessionImplementor.class)
          .getPersistenceContext()
          .getEntitiesByKey()
          .values()
          .stream()
          .filter(InventoryItem.class::isInstance)
          .count();
    });
  }

  /** Reads the places of both blocks with their number of entries, by section. */
  private Map<String, Map<String, Long>> places(Caller caller, @Nullable UUID pin)
      throws Exception {
    entities.flush();
    entities.clear();
    Map<String, Map<String, Long>> bySection = new TreeMap<>();
    for (MapStockBlock block : MapStockBlock.values()) {
      read(as(caller, pin, get(PLACES).param("block", block.name())))
          .get("sections")
          .valueStream()
          .forEach(section -> {
            String name = section.get("section").asString();
            assertThat(MapStockSection.valueOf(name).getBlock()).isEqualTo(block);
            Map<String, Long> entries = new TreeMap<>();
            section
                .get("places")
                .valueStream()
                .forEach(
                    at -> entries.put(at.get("placeId").asString(), at.get("entries").asLong()));
            bySection.put(name, entries);
          });
    }
    return bySection;
  }

  /** Reads the amounts a Lager page shows at the place, by material and game item. */
  private Map<String, Double> lagerPage(Caller caller, @Nullable UUID pin, String page)
      throws Exception {
    Map<String, Double> amounts = new TreeMap<>();
    for (InventoryCatalog catalog : InventoryCatalog.values()) {
      String subject = catalog == InventoryCatalog.ITEM ? "gameItem" : "material";
      read(as(
              caller,
              pin,
              get(page)
                  .param("catalog", catalog.name())
                  .param("locationIds", place.getId().toString())))
          .valueStream()
          .forEach(group ->
              amounts.merge(
                  group.get(subject).get("name").asString(),
                  group.get("totalAmount").asDouble(),
                  Double::sum));
    }
    return amounts;
  }

  private long pageTotal(Caller caller, @Nullable UUID pin, String page) throws Exception {
    return read(as(caller, pin, get(page).param("locationId", place.getId().toString())))
        .get("totalElements")
        .asLong();
  }

  private JsonNode read(MockHttpServletRequestBuilder request) throws Exception {
    return json.readTree(
        mockMvc
            .perform(request)
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString());
  }

  private MockHttpServletRequestBuilder as(
      Caller caller, @Nullable UUID pin, @NotNull MockHttpServletRequestBuilder request) {
    if (pin != null) {
      request.header(RequestScopeResolver.ACTIVE_ORG_UNIT_HEADER, pin.toString());
    }
    return request.with(
        jwt()
            .jwt(token -> token.subject(users.get(caller).getId().toString()))
            .authorities(authorities(caller)));
  }

  private List<GrantedAuthority> authorities(Caller caller) {
    List<GrantedAuthority> held = new ArrayList<>();
    if (caller == Caller.ADMIN) {
      held.add(new SimpleGrantedAuthority(Roles.authority(Roles.ADMIN)));
    }
    if (caller != Caller.WITHOUT_ROLE) {
      held.add(new SimpleGrantedAuthority(Roles.authority(Roles.KRT_MEMBER)));
    }
    if (caller == Caller.LOGISTICIAN) {
      held.add(new SimpleGrantedAuthority(Roles.authority(Roles.LOGISTICIAN)));
      held.add(new OrgUnitContextualAuthority(Roles.LOGISTICIAN, alpha.getId()));
    }
    return held;
  }

  private static Map<String, Double> names(JsonNode stock, String section) {
    Map<String, Double> amounts = new TreeMap<>();
    rows(stock, section)
        .forEach(row ->
            amounts.merge(row.get("name").asString(), row.get("amount").asDouble(), Double::sum));
    return amounts;
  }

  private static Stream<JsonNode> rows(JsonNode stock, String section) {
    JsonNode found = section(stock, section);
    return found == null ? Stream.empty() : found.get("rows").valueStream();
  }

  private static long entries(JsonNode stock, String section) {
    JsonNode found = section(stock, section);
    return found == null ? 0 : found.get("entries").asLong();
  }

  private static List<String> sections(JsonNode stock) {
    return stock.get("sections").valueStream().map(one -> one.get("section").asString()).toList();
  }

  private static @Nullable JsonNode section(JsonNode stock, String section) {
    return stock
        .get("sections")
        .valueStream()
        .filter(one -> one.get("section").asString().equals(section))
        .findFirst()
        .orElse(null);
  }
}
