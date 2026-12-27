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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintNameNormalizer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCapability;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClient;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientStatus;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeSettings;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeSettingsRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.KnownExchangeClients;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LostLoadouts;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockCommands;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockLot;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockQuantityFragment;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockQuantityFragments;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockQuantityProvenance;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockReads;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.platform.api.ActingMemberHeader;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Future;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/**
 * The member undoes a client's writes from the connected-apps page: entries go back to their state
 * before the client's first write in the span, an entry changed afterwards is skipped and reported,
 * and only the member's browser session may do it (REQ-XCH-022). The change-log retention is 30
 * days here, so the undo's reach follows it. Writes commit.
 */
@SpringBootTest
@RecordApplicationEvents
@TestPropertySource(properties = "app.exchange.change-retention.max-age=P30D")
class ExchangeUndoControllerTest {

  private static final String GATEWAY = "55555555-5555-5555-5555-555555555555";
  private static final String KEY = "Ux9_" + "u".repeat(39);

  @Autowired private WebApplicationContext context;
  @Autowired private UserRepository userRepository;
  @Autowired private RoleRepository roleRepository;
  @Autowired private ExchangeClientRepository clientRepository;
  @Autowired private ExchangeSettingsRepository settingsRepository;
  @Autowired private ExchangeUndoService undoService;
  @Autowired private BlueprintRepository blueprintRepository;
  @Autowired private BlueprintNameNormalizer normalizer;
  @Autowired private KnownExchangeClients knownClients;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ApplicationEvents events;
  @Autowired private StockReads stock;
  @Autowired private StockCommands commands;
  @Autowired private StockQuantityProvenance provenance;
  @Autowired private TransactionTemplate transactions;

  private MockMvc mockMvc;
  private UUID member;
  private UUID other;
  private String client;
  private boolean wasEnabled;
  private final List<UUID> blueprints = new ArrayList<>();
  private final List<UUID> materials = new ArrayList<>();
  private final List<UUID> locations = new ArrayList<>();
  private final List<UUID> shipTypes = new ArrayList<>();
  private final List<UUID> orgUnits = new ArrayList<>();
  private final List<UUID> linkedOrders = new ArrayList<>();

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername("undo-" + UUID.randomUUID());
    user.setApprovalStatus(ApprovalStatus.ACTIVE);
    user.setInKeycloak(true);
    user.setRoles(new HashSet<>(Set.of(roleRepository.findByCode(Roles.KRT_MEMBER).orElseThrow())));
    member = userRepository.saveAndFlush(user).getId();
    User second = new User();
    second.setId(UUID.randomUUID());
    second.setUsername("undo-other-" + UUID.randomUUID());
    second.setApprovalStatus(ApprovalStatus.ACTIVE);
    second.setInKeycloak(true);
    second.setRoles(
        new HashSet<>(Set.of(roleRepository.findByCode(Roles.KRT_MEMBER).orElseThrow())));
    other = userRepository.saveAndFlush(second).getId();
    client = "vk-" + UUID.randomUUID().toString().substring(0, 8);
    ExchangeClient registered = new ExchangeClient();
    registered.setClientId(client);
    registered.setDisplayName("VerseKit");
    registered.setStatus(ExchangeClientStatus.ACTIVE);
    registered.setCapabilities(
        EnumSet.of(
            ExchangeCapability.CONNECT,
            ExchangeCapability.BLUEPRINTS_WRITE,
            ExchangeCapability.STOCK_WRITE,
            ExchangeCapability.HANGAR_WRITE));
    clientRepository.saveAndFlush(registered);
    knownClients.invalidate();
    ExchangeSettings settings =
        settingsRepository.findById(ExchangeSettings.SINGLETON_ID).orElseThrow();
    wasEnabled = settings.isEnabled();
    settings.setEnabled(true);
    settingsRepository.saveAndFlush(settings);
  }

  @AfterEach
  void tearDown() {
    jdbc.update("DELETE FROM exchange_client WHERE client_id = ?", client);
    jdbc.update("DELETE FROM personal_blueprint WHERE owner_user_id = ?", member);
    jdbc.update("DELETE FROM inventory_item WHERE user_id = ?", member);
    linkedOrders.forEach(id -> jdbc.update("DELETE FROM job_order WHERE id = ?", id));
    for (UUID id : List.of(member, other)) {
      jdbc.update("DELETE FROM ship WHERE owner_id = ?", id);
      jdbc.update("DELETE FROM org_unit_membership WHERE user_id = ?", id);
      jdbc.update("DELETE FROM user_roles WHERE user_id = ?", id);
      jdbc.update("DELETE FROM app_user WHERE id = ?", id);
    }
    orgUnits.forEach(id -> jdbc.update("DELETE FROM org_unit WHERE id = ?", id));
    blueprints.forEach(id -> jdbc.update("DELETE FROM blueprint WHERE id = ?", id));
    materials.forEach(id -> jdbc.update("DELETE FROM material WHERE id = ?", id));
    locations.forEach(id -> TestPlaces.deleteLocation(jdbc, id));
    shipTypes.forEach(id -> jdbc.update("DELETE FROM ship_type WHERE id = ?", id));
    ExchangeSettings settings =
        settingsRepository.findById(ExchangeSettings.SINGLETON_ID).orElseThrow();
    settings.setEnabled(wasEnabled);
    settingsRepository.saveAndFlush(settings);
  }

  @Test
  void undoingANewQuantityPreservesTheOlderOriginalPhysicalIntervals() throws Exception {
    UUID material = material("Original Undo quantity");
    UUID place = location();
    UUID originalRow = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO inventory_item (id, user_id, material_id, location_id, quality,"
            + " amount, personal, stolen, version, created_at, updated_at)"
            + " VALUES (?, ?, ?, ?, 500, 2, true, false, 0, now() - interval '2 days', now())",
        originalRow,
        member,
        material,
        place);
    List<StockQuantityFragment> original = provenance.quantityOf(originalRow);
    assertThat(original).containsExactly(new StockQuantityFragment(originalRow, 0L, 2000L));
    StockLot physical =
        transactions.execute(_ -> {
          var row = stock.findRow(originalRow).orElseThrow();
          return new StockLot(row.getMaterial(), null, row.getLocation(), row.getQuality(), false);
        });
    write("stock", "{\"ops\":[" + lot(material, locationName(place), "3", "2") + "]}")
        .andExpect(jsonPath("$.applied").value(1));
    assertThat(total(material)).isEqualTo(3.0);

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.restored").value(1))
        .andExpect(jsonPath("$.skipped.length()").value(0));

    List<StockQuantityFragment> after =
        transactions.execute(_ ->
            stock.lotRows(member, List.of(physical)).get(physical.key()).stream()
                .flatMap(row -> provenance.quantityOf(row.getId()).stream())
                .toList());
    assertThat(total(material)).isEqualTo(2.0);
    assertThat(StockQuantityFragments.total(after)).isEqualTo(2000L);
    assertThat(StockQuantityFragments.subtract(original, after)).isEmpty();
    assertThat(StockQuantityFragments.subtract(after, original)).isEmpty();
  }

  @Test
  void multipleSameLotWritesUndoToTheFirstAdmittedStepDespiteJournalUuidTies() throws Exception {
    UUID material = material("Ordered Undo quantity");
    UUID place = location();
    UUID originalRow = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO inventory_item (id, user_id, material_id, location_id, quality,"
            + " amount, personal, stolen, version, created_at, updated_at)"
            + " VALUES (?, ?, ?, ?, 500, 2, true, false, 0, now() - interval '2 days', now())",
        originalRow,
        member,
        material,
        place);
    List<StockQuantityFragment> original = provenance.quantityOf(originalRow);
    assertThat(original).containsExactly(new StockQuantityFragment(originalRow, 0L, 2000L));
    StockLot physical =
        transactions.execute(_ -> {
          var row = stock.findRow(originalRow).orElseThrow();
          return new StockLot(row.getMaterial(), null, row.getLocation(), row.getQuality(), false);
        });
    write(
            "stock",
            "{\"ops\":["
                + lot(material, locationName(place), "3", "2")
                + ","
                + lot(material, locationName(place), "4", "3")
                + "]}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(2));
    assertThat(total(material)).isEqualTo(4.0);
    var admittedQuantity =
        transactions.execute(_ ->
            stock.lotRows(member, List.of(physical)).get(physical.key()).stream()
                .flatMap(row -> provenance.quantityOf(row.getId()).stream())
                .toList());
    assertThat(StockQuantityFragments.total(admittedQuantity)).isEqualTo(4000L);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(DISTINCT (tx, recorded_at)) FROM exchange_journal"
                    + " WHERE user_id = ? AND client_id = ? AND resource = 'STOCK'",
                Integer.class,
                member,
                client))
        .isEqualTo(1);
    UUID journalFamily = UUID.randomUUID();
    UUID firstStepJournal = new UUID(journalFamily.getMostSignificantBits(), 2L);
    UUID secondStepJournal = new UUID(journalFamily.getMostSignificantBits(), 1L);
    assertThat(
            jdbc.update(
                "UPDATE exchange_journal SET id = ? WHERE user_id = ? AND client_id = ? AND"
                    + " resource = 'STOCK' AND (CAST(before_state AS jsonb)->>'quantity')::numeric"
                    + " = 2",
                firstStepJournal,
                member,
                client))
        .isEqualTo(1);
    assertThat(
            jdbc.update(
                "UPDATE exchange_journal SET id = ? WHERE user_id = ? AND client_id = ? AND"
                    + " resource = 'STOCK' AND (CAST(before_state AS jsonb)->>'quantity')::numeric"
                    + " = 3",
                secondStepJournal,
                member,
                client))
        .isEqualTo(1);

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.restored").value(1))
        .andExpect(jsonPath("$.skipped.length()").value(0));
    assertThat(total(material)).isEqualTo(2.0);
    var after =
        transactions.execute(_ ->
            stock.lotRows(member, List.of(physical)).get(physical.key()).stream()
                .flatMap(row -> provenance.quantityOf(row.getId()).stream())
                .toList());
    assertThat(StockQuantityFragments.total(after)).isEqualTo(2000L);
    assertThat(StockQuantityFragments.subtract(original, after)).isEmpty();
    assertThat(StockQuantityFragments.subtract(after, original)).isEmpty();
  }

  @Test
  void anIndependentScuUndoLeavesAnUnmutatedInvalidOrdersStockAlone() throws Exception {
    UUID material = material("Independent undo");
    UUID place = location();
    UUID unit = orgUnit("SPECIAL_COMMAND");
    UUID order = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO job_order (id, priority, version, status, requesting_org_unit_id,"
            + " responsible_org_unit_id, type, created_at, updated_at)"
            + " VALUES (?, 1, 0, 'OPEN', ?, ?, 'MATERIAL', now(), now())",
        order,
        unit,
        unit);
    linkedOrders.add(order);
    UUID unrelated = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO inventory_item (id, user_id, material_id, location_id, quality,"
            + " amount, personal, stolen, owning_org_unit_id, version, created_at, updated_at)"
            + " VALUES (?, ?, ?, ?, 500, 2, false, false, ?, 0, now(), now())",
        unrelated,
        member,
        material,
        place,
        unit);
    jdbc.update(
        "INSERT INTO inventory_item_job_order_allocation (id, inventory_item_id, job_order_id,"
            + " amount, delivered, version, created_at, updated_at)"
            + " VALUES (?, ?, ?, 2, false, 0, now(), now())",
        UUID.randomUUID(),
        unrelated,
        order);
    String rise = lot(material, locationName(place), "5", "2");
    write("stock", "{\"ops\":[" + rise + "]}").andExpect(jsonPath("$.applied").value(1));

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(result ->
            assertThat(result.getResponse().getStatus())
                .as(result.getResponse().getContentAsString())
                .isEqualTo(200))
        .andExpect(jsonPath("$.restored").value(1))
        .andExpect(jsonPath("$.skipped.length()").value(0));

    assertThat(total(material)).isEqualTo(2.0);
    assertThat(
            jdbc.queryForObject(
                "SELECT amount FROM inventory_item WHERE id = ?", Double.class, unrelated))
        .isEqualTo(2.0);
    assertThat(
            jdbc.queryForObject(
                "SELECT version FROM inventory_item WHERE id = ?", Long.class, unrelated))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT amount FROM inventory_item_job_order_allocation"
                    + " WHERE inventory_item_id = ? AND job_order_id = ?",
                Double.class,
                unrelated,
                order))
        .isEqualTo(2.0);
  }

  @Test
  void blueprintsGoBackToTheirStateBeforeTheClientsWrites() throws Exception {
    String rifle = product("Arrowhead Rifle");
    String pistol = product("Arclight Pistol");
    owns(pistol);
    write(
            "blueprints",
            "{\"ops\":[{\"op\":\"add\",\"ref\":{\"bt\":\"%s\"}},{\"op\":\"remove\",\"key\":\"%s\"}]}"
                .formatted(rifle, pistol))
        .andExpect(jsonPath("$.applied").value(2));

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.restored").value(2))
        .andExpect(jsonPath("$.skipped.length()").value(0));

    assertThat(owned()).containsExactly(pistol);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM exchange_journal WHERE user_id = ? AND undone_at IS NULL",
                Integer.class,
                member))
        .isZero();
    assertThat(undosAudited()).isEqualTo(1);
  }

  @Test
  void aLotChangedInTheWebAfterwardsIsSkippedAndReported() throws Exception {
    UUID laranite = material("Laranite");
    UUID agricium = material("Agricium");
    String place = locationName(location());
    write(
            "stock",
            "{\"ops\":[" + lot(laranite, place, "5") + "," + lot(agricium, place, "3") + "]}")
        .andExpect(jsonPath("$.applied").value(2));
    transactions.executeWithoutResult(_ -> {
      UUID rowId =
          jdbc.queryForObject(
              "SELECT id FROM inventory_item WHERE user_id = ? AND material_id = ?",
              UUID.class,
              member,
              agricium);
      var row = stock.findRow(Objects.requireNonNull(rowId)).orElseThrow();
      commands.bookIn(
          member,
          new StockLot(
              row.getMaterial(), null, row.getLocation(), row.getQuality(), row.getStolen()),
          4.0);
    });

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(jsonPath("$.restored").value(1))
        .andExpect(jsonPath("$.skipped[0].resource").value("STOCK"))
        .andExpect(jsonPath("$.skipped[0].reason").value("CHANGED_AFTERWARDS"))
        .andExpect(jsonPath("$.skipped[0].label").value(materialName(agricium)));

    assertThat(total(laranite)).isZero();
    assertThat(total(agricium)).isEqualTo(7.0);
  }

  @Test
  void aLotWhosePlaceIsGoneIsSkippedAndReported() throws Exception {
    UUID laranite = material("Laranite");
    UUID place = location();
    String name = locationName(place);
    write("stock", "{\"ops\":[" + lot(laranite, name, "5") + "]}")
        .andExpect(jsonPath("$.applied").value(1));
    write(
            "stock",
            """
            {"ops":[{"op":"set-quantity","material":{"bt":"%s"},"location":{"name":"%s"},
                     "quality":500,"stolen":false,"quantity":{"amount":0,"unit":"SCU"},
                     "expectedQuantity":{"amount":5,"unit":"SCU"}}]}
            """
                .formatted(laranite, name))
        .andExpect(jsonPath("$.applied").value(1));
    TestPlaces.deleteLocation(jdbc, place);
    locations.remove(place);

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(jsonPath("$.restored").value(0))
        .andExpect(jsonPath("$.skipped[0].resource").value("STOCK"))
        .andExpect(jsonPath("$.skipped[0].reason").value("GONE"));

    assertThat(total(laranite)).isZero();
  }

  @Test
  void shipsAreRemovedRenamedBackAndRecreated() throws Exception {
    UUID cutlass = shipType("Cutlass Black");
    UUID renamed = ship("Old name", cutlass);
    UUID removed = ship("Retired", cutlass);
    write(
            "ships",
            "{\"ops\":[{\"op\":\"link\",\"externalId\":\"vk-1\",\"shipId\":\"%s\"},"
                    .formatted(renamed)
                + ("{\"op\":\"upsert\",\"externalId\":\"vk-1\",\"shipId\":\"%s\",\"version\":0,"
                        + "\"shipType\":{\"bt\":\"%s\"},\"name\":\"New name\","
                        + "\"insurance\":{\"kind\":\"LTI\"}},")
                    .formatted(renamed, cutlass)
                + ("{\"op\":\"upsert\",\"externalId\":\"vk-2\",\"shipType\":{\"bt\":\"%s\"},"
                        + "\"insurance\":{\"kind\":\"LTI\"}},")
                    .formatted(cutlass)
                + "{\"op\":\"remove\",\"shipId\":\"%s\",\"version\":0}]}".formatted(removed))
        .andExpect(jsonPath("$.applied").value(4));
    assertThat(names()).containsExactlyInAnyOrder("New name", null);

    undo(Instant.now().minus(1, ChronoUnit.HOURS)).andExpect(jsonPath("$.restored").value(3));

    assertThat(names()).containsExactlyInAnyOrder("Old name", "Retired");
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM exchange_ship_link WHERE user_id = ?", Integer.class, member))
        .isZero();
  }

  @Test
  void anAdministratorsRunBesideAMembersUndo_bringsARemovedShipBackOnce() throws Exception {
    UUID removed = ship("Retired", shipType("Cutlass Black"));
    write(
            "ships",
            "{\"ops\":[{\"op\":\"remove\",\"shipId\":\"%s\",\"version\":0}]}".formatted(removed))
        .andExpect(jsonPath("$.applied").value(1));
    Instant since = Instant.now().minus(1, ChronoUnit.HOURS);
    ExchangeClient registered =
        clientRepository.findWithCapabilitiesByClientId(client).orElseThrow();

    try (LockRace race = new LockRace(transactions, jdbc)) {
      LockRace.Held<ExchangeUndoResultDto> own =
          race.hold(null, () -> undoService.undo(member, client, since));
      Future<ExchangeUndoService.Outcome> administrator =
          race.startWaiting(
              null, () -> transactions.execute(_ -> withinRun(registered, since)));

      assertThat(own.commit().restored()).isEqualTo(1);
      assertThat(LockRace.finish(administrator).restored()).isZero();
    }

    assertThat(names()).containsExactly("Retired");
  }

  @Test
  void aMembersUndoBesideAnotherOne_isRefused_andChangesNothingLaterEither() throws Exception {
    UUID removed = ship("Retired", shipType("Cutlass Black"));
    write(
            "ships",
            "{\"ops\":[{\"op\":\"remove\",\"shipId\":\"%s\",\"version\":0}]}".formatted(removed))
        .andExpect(jsonPath("$.applied").value(1));
    Instant since = Instant.now().minus(1, ChronoUnit.HOURS);
    ExchangeClient registered =
        clientRepository.findWithCapabilitiesByClientId(client).orElseThrow();

    try (LockRace race = new LockRace(transactions, jdbc)) {
      LockRace.Held<ExchangeUndoService.Outcome> administrator =
          race.hold(null, () -> withinRun(registered, since));

      undo(since)
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("EXCHANGE_UNDO_RUNNING"))
          .andExpect(jsonPath("$.restored").doesNotExist());

      assertThat(administrator.commit().restored()).isEqualTo(1);
    }

    assertThat(names()).containsExactly("Retired");
    assertThat(undosAudited()).isEqualTo(1);
    undo(since).andExpect(jsonPath("$.restored").value(0));
  }

  /** Undoes the client's writes to the member's entries as an administrator's run does. */
  private ExchangeUndoService.Outcome withinRun(
      @NotNull ExchangeClient registered, @NotNull Instant since) {
    return undoService.undoWithinRun(
        member, registered, since, null, null, UUID.randomUUID());
  }

  private @Nullable Integer undosAudited() {
    return jdbc.queryForObject(
        "SELECT COUNT(*) FROM audit_event WHERE event_type = 'EXCHANGE_CHANGES_UNDONE'"
            + " AND target_user_id = ?",
        Integer.class,
        member);
  }

  @Test
  void aDeletedShipComesBackWithItsLoadoutsAndTheActiveMark_butWithoutNotes() throws Exception {
    UUID removed = ship("Retired", shipType("Cutlass"));
    UUID escort = loadout(removed, 1, "Escort");
    loadout(removed, 2, "Racing");
    jdbc.update(
        "INSERT INTO ship_active_loadout (ship_id, loadout_id, marked_at)"
            + " VALUES (?, ?, TIMESTAMPTZ '2026-01-02 03:04:05Z')",
        removed,
        escort);
    jdbc.update(
        "INSERT INTO ship_loadout_entry (id, loadout_id, slot_path)"
            + " VALUES (gen_random_uuid(), ?, 'nose')",
        escort);
    jdbc.update(
        "INSERT INTO ship_loadout_weapon_assignment (id, loadout_id, slot_path, assignment)"
            + " VALUES (gen_random_uuid(), ?, 'wing', 'PILOT')",
        escort);
    jdbc.update(
        "INSERT INTO ship_loadout_note (id, loadout_id, slot_path, note)"
            + " VALUES (gen_random_uuid(), ?, 'nose', 'only mine')",
        escort);

    write(
            "ships",
            "{\"ops\":[{\"op\":\"remove\",\"shipId\":\"%s\",\"version\":0}]}".formatted(removed))
        .andExpect(jsonPath("$.applied").value(1));
    assertThat(
            jdbc.queryForObject(
                "SELECT before_state FROM exchange_journal WHERE user_id = ?",
                String.class,
                member))
        .contains("Escort")
        .doesNotContain("only mine");

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(jsonPath("$.restored").value(1))
        .andExpect(jsonPath("$.leftOut").isEmpty())
        .andExpect(jsonPath("$.leftOutTotal").value(0));

    assertThat(
            jdbc.queryForList(
                "SELECT l.name || ':' || (a.loadout_id IS NOT NULL) || ':' || (SELECT COUNT(*) FROM"
                    + " ship_loadout_entry e WHERE e.loadout_id = l.id) || ':' || (SELECT COUNT(*)"
                    + " FROM ship_loadout_weapon_assignment w WHERE w.loadout_id = l.id) || ':' ||"
                    + " (SELECT COUNT(*) FROM ship_loadout_note n WHERE n.loadout_id = l.id)"
                    + " FROM ship_loadout l JOIN ship s ON s.id = l.ship_id"
                    + " LEFT JOIN ship_active_loadout a ON a.loadout_id = l.id"
                    + " WHERE s.owner_id = ? ORDER BY l.place",
                String.class,
                member))
        .containsExactly("Escort:true:1:1:0", "Racing:false:0:0:0");
    assertThat(
            jdbc.queryForObject(
                "SELECT a.marked_at = TIMESTAMPTZ '2026-01-02 03:04:05Z' FROM ship_active_loadout a"
                    + " JOIN ship s ON s.id = a.ship_id WHERE s.owner_id = ?",
                Boolean.class,
                member))
        .isTrue();
    assertThat(
            jdbc.queryForList(
                "SELECT details FROM audit_event WHERE event_type = 'LOADOUT_CREATED'"
                    + " AND target_user_id = ? ORDER BY details",
                String.class,
                member))
        .containsExactly("origin=RESTORED entries=0", "origin=RESTORED entries=1");
  }

  @Test
  void undoingAnAddedShip_leavesItWithTheMembersOwnLoadouts_withoutANotice() throws Exception {
    write(
            "ships",
            ("{\"ops\":[{\"op\":\"upsert\",\"externalId\":\"vk-1\",\"shipType\":{\"bt\":\"%s\"},"
                    + "\"insurance\":{\"kind\":\"LTI\"}}]}")
                .formatted(shipType("Cutlass")))
        .andExpect(jsonPath("$.applied").value(1));
    UUID added = jdbc.queryForObject("SELECT id FROM ship WHERE owner_id = ?", UUID.class, member);
    LostLoadouts.give(jdbc, added, 2);

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(jsonPath("$.restored").value(0))
        .andExpect(jsonPath("$.skipped.length()").value(1))
        .andExpect(jsonPath("$.skipped[0].resource").value("SHIP"))
        .andExpect(jsonPath("$.skipped[0].reason").value("HOLDS_OWN_LOADOUTS"));

    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM ship_loadout WHERE ship_id = ?", Integer.class, added))
        .isEqualTo(2);
    assertThat(LostLoadouts.told(events)).isEmpty();
  }

  private UUID loadout(UUID ship, int place, String name) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship_loadout (id, ship_id, place, name, created_at)"
            + " VALUES (?, ?, ?, ?, now() - make_interval(mins => ?))",
        id,
        ship,
        place,
        name,
        10 - place);
    return id;
  }

  @Test
  void aShipWhoseTypeChangedItsStatusAfterTheClientsWriteIsSkippedAsChangedAfterwards()
      throws Exception {
    UUID newcomer = shipType("Newcomer");
    UUID renamed = ship("Old name", newcomer);
    write(
            "ships",
            ("{\"ops\":[{\"op\":\"upsert\",\"externalId\":\"vk-1\",\"shipId\":\"%s\","
                    + "\"version\":0,\"shipType\":{\"bt\":\"%s\"},\"name\":\"New name\","
                    + "\"insurance\":{\"kind\":\"LTI\"}}]}")
                .formatted(renamed, newcomer))
        .andExpect(jsonPath("$.applied").value(1));

    jdbc.update("UPDATE ship_type SET p4k_uuid = NULL WHERE id = ?", newcomer);

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.restored").value(0))
        .andExpect(jsonPath("$.skipped[0].resource").value("SHIP"))
        .andExpect(jsonPath("$.skipped[0].reason").value("CHANGED_AFTERWARDS"));
    assertThat(names()).containsExactly("New name");
  }

  @Test
  void aRemovedShipWhoseTypeBecameAConceptShipComesBackPledgedAndCountsAsRestored()
      throws Exception {
    UUID newcomer = shipType("Newcomer");
    UUID removed = ship("Bought", newcomer);
    jdbc.update("UPDATE ship SET origin = 'IN_GAME' WHERE id = ?", removed);
    write(
            "ships",
            "{\"ops\":[{\"op\":\"remove\",\"shipId\":\"%s\",\"version\":0}]}".formatted(removed))
        .andExpect(jsonPath("$.applied").value(1));

    jdbc.update("UPDATE ship_type SET concept_override = 'CONCEPT_SHIP' WHERE id = ?", newcomer);

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.restored").value(1));
    assertThat(
            jdbc.queryForList(
                "SELECT origin FROM ship WHERE owner_id = ? AND name = 'Bought'",
                String.class,
                member))
        .containsExactly("PLEDGE");
  }

  @Test
  void onlyTheWritesSinceThePointInTimeAreUndone() throws Exception {
    String rifle = product("Arrowhead Rifle");
    String pistol = product("Arclight Pistol");
    write("blueprints", "{\"ops\":[{\"op\":\"add\",\"ref\":{\"bt\":\"%s\"}}]}".formatted(rifle));
    jdbc.update(
        "UPDATE exchange_journal SET recorded_at = ? WHERE user_id = ?",
        Timestamp.from(Instant.now().minus(2, ChronoUnit.HOURS)),
        member);
    write("blueprints", "{\"ops\":[{\"op\":\"add\",\"ref\":{\"bt\":\"%s\"}}]}".formatted(pistol));

    undo(Instant.now().minus(1, ChronoUnit.HOURS)).andExpect(jsonPath("$.restored").value(1));

    assertThat(owned()).containsExactly(rifle);
  }

  @Test
  void anEntryWhoseChangeLogEntryIsMissingIsSkippedAsChangedAfterwards() throws Exception {
    String rifle = product("Arrowhead Rifle");
    write("blueprints", "{\"ops\":[{\"op\":\"add\",\"ref\":{\"bt\":\"%s\"}}]}".formatted(rifle));
    jdbc.update("DELETE FROM exchange_change WHERE user_id = ?", member);

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.restored").value(0))
        .andExpect(jsonPath("$.skipped[0].resource").value("BLUEPRINT"))
        .andExpect(jsonPath("$.skipped[0].reason").value("CHANGED_AFTERWARDS"));

    assertThat(owned()).containsExactly(rifle);
  }

  @Test
  void theUndoReachesOnlyAsFarBackAsTheConfiguredRetention() throws Exception {
    String rifle = product("Arrowhead Rifle");
    write("blueprints", "{\"ops\":[{\"op\":\"add\",\"ref\":{\"bt\":\"%s\"}}]}".formatted(rifle));
    jdbc.update(
        "UPDATE exchange_journal SET recorded_at = ? WHERE user_id = ?",
        Timestamp.from(Instant.now().minus(40, ChronoUnit.DAYS)),
        member);

    undo(Instant.now().minus(60, ChronoUnit.DAYS)).andExpect(jsonPath("$.restored").value(0));

    assertThat(owned()).containsExactly(rifle);
  }

  @Test
  void aShipRemovedFromAMemberOfSeveralUnitsComesBackWithoutAUnit() throws Exception {
    UUID cutlass = shipType("Cutlass Black");
    UUID removed = ship("Retired", cutlass);
    joins(orgUnit("SQUADRON"));
    joins(orgUnit("SPECIAL_COMMAND"));
    String rifle = product("Arrowhead Rifle");
    write("blueprints", "{\"ops\":[{\"op\":\"add\",\"ref\":{\"bt\":\"%s\"}}]}".formatted(rifle));
    write(
            "ships",
            "{\"ops\":[{\"op\":\"remove\",\"shipId\":\"%s\",\"version\":0}]}".formatted(removed))
        .andExpect(jsonPath("$.applied").value(1));

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.restored").value(2));

    assertThat(names()).containsExactly("Retired");
    assertThat(
            jdbc.queryForList(
                "SELECT owning_org_unit_id FROM ship WHERE owner_id = ?", UUID.class, member))
        .containsExactly((UUID) null);
    assertThat(owned()).isEmpty();
  }

  @Test
  void aClientsUnitChangeIsUndoneBehindTheUnitCounter() throws Exception {
    UUID cutlass = shipType("Cutlass Black");
    UUID squadron = orgUnit("SQUADRON");
    UUID command = orgUnit("SPECIAL_COMMAND");
    joins(squadron);
    joins(command);
    UUID moved = ship("Moved", cutlass, squadron);
    UUID second = ship("Second", cutlass, squadron);
    write("ships", "{\"ops\":[" + move(moved, cutlass, "Moved", command) + "]}")
        .andExpect(jsonPath("$.applied").value(1));
    write("ships", "{\"ops\":[" + move(second, cutlass, "Second", command) + "]}")
        .andExpect(jsonPath("$.applied").value(1));
    long version = version(moved);

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.restored").value(2))
        .andExpect(jsonPath("$.skipped.length()").value(0));

    assertThat(unitOf(moved)).isEqualTo(squadron);
    assertThat(unitOf(second)).isEqualTo(squadron);
    assertThat(version(moved)).isEqualTo(version);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE event_type ="
                    + " 'HANGAR_SHIP_ORG_UNIT_CHANGED' AND subject_id = ?",
                Integer.class,
                moved))
        .isEqualTo(2);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM exchange_journal WHERE user_id = ? AND undone_at IS NULL",
                Integer.class,
                member))
        .isZero();
  }

  @Test
  void aShipRemovedByTheClientComesBackInItsEarlierUnit() throws Exception {
    UUID cutlass = shipType("Cutlass Black");
    UUID squadron = orgUnit("SQUADRON");
    joins(squadron);
    joins(orgUnit("SPECIAL_COMMAND"));
    UUID removed = ship("Retired", cutlass, squadron);
    write(
            "ships",
            "{\"ops\":[{\"op\":\"remove\",\"shipId\":\"%s\",\"version\":0}]}".formatted(removed))
        .andExpect(jsonPath("$.applied").value(1));

    undo(Instant.now().minus(1, ChronoUnit.HOURS)).andExpect(jsonPath("$.restored").value(1));

    assertThat(
            jdbc.queryForList(
                "SELECT owning_org_unit_id FROM ship WHERE owner_id = ?", UUID.class, member))
        .containsExactly(squadron);
  }

  @Test
  void aFormerMembersShipComesBackWithoutItsEarlierUnit() throws Exception {
    UUID cutlass = shipType("Cutlass Black");
    UUID squadron = orgUnit("SQUADRON");
    joins(squadron);
    UUID removed = ship("Retired", cutlass, squadron);
    Instant since = Instant.now().minus(1, ChronoUnit.MINUTES);
    write(
            "ships",
            "{\"ops\":[{\"op\":\"remove\",\"shipId\":\"%s\",\"version\":0}]}".formatted(removed))
        .andExpect(jsonPath("$.applied").value(1));
    jdbc.update("DELETE FROM user_roles WHERE user_id = ?", member);

    var result = undoService.undo(member, client, since);

    assertThat(result.restored()).isOne();
    assertThat(result.skipped()).isEmpty();
    assertThat(
            jdbc.queryForMap(
                "SELECT name, owning_org_unit_id FROM ship WHERE owner_id = ?", member))
        .containsEntry("name", "Retired")
        .containsEntry("owning_org_unit_id", null);
  }

  @Test
  void anEarlierUnitTheMemberHasLeftIsNotRestored() throws Exception {
    UUID cutlass = shipType("Cutlass Black");
    UUID squadron = orgUnit("SQUADRON");
    UUID command = orgUnit("SPECIAL_COMMAND");
    joins(squadron);
    joins(command);
    UUID moved = ship("Moved", cutlass, squadron);
    UUID removed = ship("Retired", cutlass, squadron);
    write(
            "ships",
            "{\"ops\":["
                + move(moved, cutlass, "Moved", command)
                + ",{\"op\":\"remove\",\"shipId\":\"%s\",\"version\":0}]}".formatted(removed))
        .andExpect(jsonPath("$.applied").value(2));
    jdbc.update(
        "DELETE FROM org_unit_membership WHERE user_id = ? AND org_unit_id = ?", member, squadron);

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.restored").value(2))
        .andExpect(jsonPath("$.skipped.length()").value(0));

    assertThat(unitOf(moved)).isEqualTo(command);
    assertThat(
            jdbc.queryForList(
                "SELECT owning_org_unit_id FROM ship WHERE owner_id = ? AND id <> ?",
                UUID.class,
                member,
                moved))
        .containsExactly(command);
  }

  @Test
  void aShareWhoseRetainedJournalOmitsItsPoolIsGoneWithoutChangingStock() throws Exception {
    UUID material = material("Missing pool");
    UUID place = location();
    UUID pool = orgUnit("SQUADRON");
    joins(pool);
    personalRow(material, place, 10.0);
    write("stock", "{\"ops\":[" + share(material, locationName(place), pool, "4", "10") + "]}")
        .andExpect(jsonPath("$.applied").value(1));
    assertThat(total(material)).isEqualTo(10.0);
    assertThat(pooled(pool)).isEqualTo(4.0);
    assertThat(
            jdbc.update(
                "UPDATE exchange_journal SET after_state = CAST((CAST(after_state AS jsonb) -"
                    + " 'orgUnit') AS text) WHERE user_id = ? AND client_id = ? AND action ="
                    + " 'STOCK_SHARE'",
                member,
                client))
        .isEqualTo(1);

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(jsonPath("$.restored").value(0))
        .andExpect(jsonPath("$.skipped.length()").value(1))
        .andExpect(jsonPath("$.skipped[0].resource").value("STOCK"))
        .andExpect(jsonPath("$.skipped[0].reason").value("GONE"));

    assertThat(total(material)).isEqualTo(10.0);
    assertThat(pooled(pool)).isEqualTo(4.0);
    assertThat(
            jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM inventory_item"
                    + " WHERE user_id = ? AND material_id = ? AND location_id = ? AND personal",
                Double.class,
                member,
                material,
                place))
        .isEqualTo(6.0);
  }

  @Test
  void aShareMixedWithASetIsTakenBackToPersonalAndTheLotSetBack() throws Exception {
    UUID laranite = material("Laranite");
    UUID place = location();
    UUID squadron = orgUnit("SQUADRON");
    joins(squadron);
    personalRow(laranite, place, 10);
    write(
            "stock",
            "{\"ops\":["
                + share(laranite, locationName(place), squadron, "4", "10")
                + ","
                + lot(laranite, locationName(place), "12", "10")
                + "]}")
        .andExpect(jsonPath("$.applied").value(2));

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(jsonPath("$.restored").value(1))
        .andExpect(jsonPath("$.skipped.length()").value(0));

    assertThat(total(laranite)).isEqualTo(10.0);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM inventory_item WHERE user_id = ? AND NOT personal",
                Integer.class,
                member))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE event_type = 'INVENTORY_ITEM_PERSONALIZED'"
                    + " AND actor_user_id = ?",
                Integer.class,
                member))
        .isPositive();
  }

  @Test
  void aShareThatTookSharedStockWithoutAUnitIsTakenBackToPersonal() throws Exception {
    UUID laranite = material("Laranite");
    UUID place = location();
    UUID squadron = orgUnit("SQUADRON");
    joins(squadron);
    personalRow(laranite, place, 4);
    sharedRow(laranite, place, 3, squadron);
    jdbc.update(
        "INSERT INTO inventory_item (id, user_id, material_id, location_id, quality, amount,"
            + " personal, stolen, created_at, version) VALUES (?, ?, ?, ?, 500, 3, false, false,"
            + " now(), 0)",
        UUID.randomUUID(),
        member,
        laranite,
        place);
    write("stock", "{\"ops\":[" + share(laranite, locationName(place), squadron, "6", "7") + "]}")
        .andExpect(jsonPath("$.applied").value(1));
    assertThat(pooled(squadron)).isEqualTo(9.0);

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(jsonPath("$.restored").value(1))
        .andExpect(jsonPath("$.skipped.length()").value(0));

    assertThat(total(laranite)).isEqualTo(10.0);
    assertThat(pooled(squadron)).isEqualTo(3.0);
    assertThat(
            jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM inventory_item WHERE user_id = ?"
                    + " AND (personal OR owning_org_unit_id IS NULL)",
                Double.class,
                member))
        .isEqualTo(7.0);
  }

  @Test
  void aShareWhosePoolStockTheClientBookedOutIsSkippedAsGone() throws Exception {
    UUID laranite = material("Laranite");
    UUID place = location();
    UUID squadron = orgUnit("SQUADRON");
    joins(squadron);
    personalRow(laranite, place, 10);
    write("stock", "{\"ops\":[" + share(laranite, locationName(place), squadron, "10", "10") + "]}")
        .andExpect(jsonPath("$.applied").value(1));
    write("stock", "{\"ops\":[" + lot(laranite, locationName(place), "0", "10") + "]}")
        .andExpect(jsonPath("$.applied").value(1));

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(jsonPath("$.restored").value(0))
        .andExpect(jsonPath("$.skipped[0].resource").value("STOCK"))
        .andExpect(jsonPath("$.skipped[0].reason").value("GONE"));

    assertThat(total(laranite)).isZero();
  }

  @Test
  void anUnshareIsSharedBackIntoItsPool() throws Exception {
    UUID laranite = material("Laranite");
    UUID place = location();
    UUID squadron = orgUnit("SQUADRON");
    joins(squadron);
    sharedRow(laranite, place, 10, squadron);
    write(
            "stock",
            "{\"ops\":["
                + rebook("unshare", laranite, locationName(place), squadron, "4", "10")
                + "]}")
        .andExpect(jsonPath("$.applied").value(1));

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(jsonPath("$.restored").value(1))
        .andExpect(jsonPath("$.skipped.length()").value(0));

    assertThat(total(laranite)).isEqualTo(10.0);
    assertThat(pooled(squadron)).isEqualTo(10.0);
  }

  @Test
  void aShareAndAnUnshareOfOneLotAreBothUndone() throws Exception {
    UUID laranite = material("Laranite");
    UUID place = location();
    UUID squadron = orgUnit("SQUADRON");
    UUID wing = orgUnit("SQUADRON");
    joins(squadron);
    joins(wing);
    personalRow(laranite, place, 10);
    sharedRow(laranite, place, 5, wing);
    String name = locationName(place);
    write(
            "stock",
            "{\"ops\":["
                + share(laranite, name, squadron, "6", "10")
                + ","
                + rebook("unshare", laranite, name, squadron, "2", "6")
                + ","
                + rebook("unshare", laranite, name, wing, "5", "5")
                + "]}")
        .andExpect(jsonPath("$.applied").value(3));
    assertThat(pooled(squadron)).isEqualTo(4.0);
    assertThat(pooled(wing)).isZero();

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(jsonPath("$.restored").value(1))
        .andExpect(jsonPath("$.skipped.length()").value(0));

    assertThat(total(laranite)).isEqualTo(15.0);
    assertThat(pooled(squadron)).isZero();
    assertThat(pooled(wing)).isEqualTo(5.0);
  }

  @Test
  void anUnshareFromAUnitTheMemberHasLeftIsSkippedAsGone() throws Exception {
    UUID laranite = material("Laranite");
    UUID place = location();
    UUID left = orgUnit("SQUADRON");
    sharedRow(laranite, place, 10, left);
    write(
            "stock",
            "{\"ops\":["
                + rebook("unshare", laranite, locationName(place), left, "10", "10")
                + "]}")
        .andExpect(jsonPath("$.applied").value(1));

    undo(Instant.now().minus(1, ChronoUnit.HOURS))
        .andExpect(jsonPath("$.restored").value(0))
        .andExpect(jsonPath("$.skipped[0].resource").value("STOCK"))
        .andExpect(jsonPath("$.skipped[0].reason").value("GONE"));

    assertThat(pooled(left)).isZero();
    assertThat(total(laranite)).isEqualTo(10.0);
  }

  /**
   * Seeds a shared row of the member at quality 500.
   *
   * @param material the material
   * @param location the location
   * @param amount the amount
   * @param unit the pool's unit
   */
  private void sharedRow(
      @NotNull UUID material, @NotNull UUID location, double amount, @NotNull UUID unit) {
    jdbc.update(
        "INSERT INTO inventory_item (id, user_id, material_id, location_id, quality, amount,"
            + " personal, stolen, owning_org_unit_id, created_at, version) VALUES (?, ?, ?, ?,"
            + " 500, ?, false, false, ?, now(), 0)",
        UUID.randomUUID(),
        member,
        material,
        location,
        amount,
        unit);
  }

  /**
   * Sums the member's own stock in a pool.
   *
   * @param unit the pool's unit
   * @return the amount
   */
  private double pooled(@NotNull UUID unit) {
    Double sum =
        jdbc.queryForObject(
            "SELECT COALESCE(SUM(amount), 0) FROM inventory_item WHERE user_id = ?"
                + " AND NOT personal AND owning_org_unit_id = ?",
            Double.class,
            member,
            unit);
    return sum == null ? 0 : sum;
  }

  /**
   * Seeds a personal row of the member without an org unit at quality 500.
   *
   * @param material the material
   * @param location the location
   * @param amount the amount
   * @return the row
   */
  private @NotNull UUID personalRow(@NotNull UUID material, @NotNull UUID location, double amount) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO inventory_item (id, user_id, material_id, location_id, quality, amount,"
            + " personal, stolen, created_at, version) VALUES (?, ?, ?, ?, 500, ?, true, false,"
            + " now(), 0)",
        id,
        member,
        material,
        location,
        amount);
    return id;
  }

  /**
   * Builds a share op of a not-stolen SCU lot at quality 500.
   *
   * @param material the material
   * @param place the location name
   * @param unit the receiving org unit
   * @param quantity the amount to move
   * @param expected the personal amount the client last saw
   * @return the op as JSON
   */
  private static @NotNull String share(
      @NotNull UUID material,
      @NotNull String place,
      @NotNull UUID unit,
      @NotNull String quantity,
      @NotNull String expected) {
    return rebook("share", material, place, unit, quantity, expected);
  }

  /**
   * Builds a share or unshare op of a not-stolen SCU lot at quality 500.
   *
   * @param op the op's name
   * @param material the material
   * @param place the location name
   * @param unit the pool's unit
   * @param quantity the amount to move
   * @param expected the amount the client last saw at the source
   * @return the op as JSON
   */
  private static @NotNull String rebook(
      @NotNull String op,
      @NotNull UUID material,
      @NotNull String place,
      @NotNull UUID unit,
      @NotNull String quantity,
      @NotNull String expected) {
    return """
    {"op":"%s","material":{"bt":"%s"},"location":{"name":"%s"},"quality":500,"stolen":false,
     "orgUnit":{"id":"%s"},"quantity":{"amount":%s,"unit":"SCU"},
     "expectedQuantity":{"amount":%s,"unit":"SCU"}}\
    """
        .formatted(op, material, place, unit, quantity, expected);
  }

  /**
   * Builds a set-quantity op of a not-stolen SCU lot at quality 500 the client last saw at an
   * amount.
   *
   * @param material the material
   * @param place the location name
   * @param quantity the new quantity
   * @param expected the quantity the client last saw
   * @return the op as JSON
   */
  private static @NotNull String lot(
      @NotNull UUID material,
      @NotNull String place,
      @NotNull String quantity,
      @NotNull String expected) {
    return """
    {"op":"set-quantity","material":{"bt":"%s"},"location":{"name":"%s"},"quality":500,
     "stolen":false,"quantity":{"amount":%s,"unit":"SCU"},
     "expectedQuantity":{"amount":%s,"unit":"SCU"}}\
    """
        .formatted(material, place, quantity, expected);
  }

  @Test
  void anEntryJournaledWithoutAUnitLeavesTheUnitAlone() throws Exception {
    UUID cutlass = shipType("Cutlass Black");
    UUID squadron = orgUnit("SQUADRON");
    UUID command = orgUnit("SPECIAL_COMMAND");
    joins(squadron);
    joins(command);
    UUID moved = ship("Moved", cutlass, squadron);
    write("ships", "{\"ops\":[" + move(moved, cutlass, "Moved", command) + "]}")
        .andExpect(jsonPath("$.applied").value(1));
    jdbc.update(
        "UPDATE exchange_journal SET before_state = (before_state::jsonb - 'orgUnit')::text"
            + " WHERE user_id = ?",
        member);

    undo(Instant.now().minus(1, ChronoUnit.HOURS)).andExpect(jsonPath("$.restored").value(1));

    assertThat(unitOf(moved)).isEqualTo(command);
  }

  @Test
  void aRemovalJournaledWithoutAUnitIsStampedAsAClientCreate() throws Exception {
    UUID cutlass = shipType("Cutlass Black");
    UUID squadron = orgUnit("SQUADRON");
    UUID removed = ship("Retired", cutlass);
    joins(squadron);
    write(
            "ships",
            "{\"ops\":[{\"op\":\"remove\",\"shipId\":\"%s\",\"version\":0}]}".formatted(removed))
        .andExpect(jsonPath("$.applied").value(1));
    jdbc.update(
        "UPDATE exchange_journal SET before_state = (before_state::jsonb - 'orgUnit')::text"
            + " WHERE user_id = ?",
        member);

    undo(Instant.now().minus(1, ChronoUnit.HOURS)).andExpect(jsonPath("$.restored").value(1));

    assertThat(
            jdbc.queryForList(
                "SELECT owning_org_unit_id FROM ship WHERE owner_id = ?", UUID.class, member))
        .containsExactly(squadron);
  }

  @Test
  void aReplacedLinkIsNotPutBackOnAShipGivenToAnotherMember() throws Exception {
    UUID cutlass = shipType("Cutlass Black");
    UUID given = ship("Given away", cutlass);
    write(
            "ships",
            "{\"ops\":[{\"op\":\"link\",\"externalId\":\"vk-new\",\"shipId\":\"%s\"}]}"
                .formatted(given))
        .andExpect(jsonPath("$.applied").value(1));
    jdbc.update(
        "UPDATE exchange_journal SET before_state = '{\"externalId\":\"vk-old\"}'"
            + " WHERE user_id = ? AND action = 'SHIP_LINK'",
        member);
    jdbc.update("UPDATE ship SET owner_id = ? WHERE id = ?", other, given);

    undo(Instant.now().minus(1, ChronoUnit.HOURS)).andExpect(status().isOk());

    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM exchange_ship_link WHERE user_id = ?", Integer.class, member))
        .isZero();
  }

  @Test
  void onlyTheMembersBrowserSessionMayUndo() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/connected-apps/" + client + "/undo")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"since\":\"" + Instant.now() + "\"}")
                .with(jwt().jwt(t -> t.subject(GATEWAY).claim("azp", "test-ingest-gateway")))
                .header(ActingMemberHeader.ON_BEHALF_OF_HEADER, member.toString())
                .header(ActingMemberHeader.EXCHANGE_CLIENT_HEADER, client)
                .header(ActingMemberHeader.EXCHANGE_CAPABILITIES_HEADER, "exchange.connect")
                .header(ActingMemberHeader.EXCHANGE_INSTALLATION_HEADER, KEY))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            post("/api/v1/connected-apps/unknown-client/undo")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"since\":\"" + Instant.now() + "\"}")
                .with(browser()))
        .andExpect(status().isNotFound());
  }

  private ResultActions undo(@NotNull Instant since) throws Exception {
    return mockMvc.perform(
        post("/api/v1/connected-apps/" + client + "/undo")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"since\":\"" + since + "\"}")
            .with(browser()));
  }

  private org.springframework.test.web.servlet.request.RequestPostProcessor browser() {
    return jwt().jwt(t -> t.subject(member.toString()).claim("azp", "basetool-frontend"));
  }

  /**
   * Posts a change set as the test client.
   *
   * @param resource {@code blueprints}, {@code stock} or {@code ships}
   * @param json the change set
   * @return the result
   * @throws Exception if the request fails
   */
  private ResultActions write(@NotNull String resource, @NotNull String json) throws Exception {
    String capability =
        switch (resource) {
          case "blueprints" -> "exchange.blueprints.write";
          case "stock" -> "exchange.stock.write";
          default -> "exchange.hangar.write";
        };
    return mockMvc
        .perform(
            post("/api/v1/exchange/me/" + resource + "/changes")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json)
                .with(jwt().jwt(t -> t.subject(GATEWAY).claim("azp", "test-ingest-gateway")))
                .header(ActingMemberHeader.ON_BEHALF_OF_HEADER, member.toString())
                .header(ActingMemberHeader.EXCHANGE_CLIENT_HEADER, client)
                .header(ActingMemberHeader.EXCHANGE_CAPABILITIES_HEADER, capability)
                .header(ActingMemberHeader.EXCHANGE_INSTALLATION_HEADER, KEY))
        .andExpect(status().isOk());
  }

  private static @NotNull String lot(
      @NotNull UUID material, @NotNull String place, @NotNull String quantity) {
    return """
    {"op":"set-quantity","material":{"bt":"%s"},"location":{"name":"%s"},"quality":500,
     "stolen":false,"quantity":{"amount":%s,"unit":"SCU"},
     "expectedQuantity":{"amount":0,"unit":"SCU"}}\
    """
        .formatted(material, place, quantity);
  }

  private @NotNull String product(@NotNull String name) {
    Blueprint blueprint = new Blueprint();
    blueprint.setScwikiUuid(UUID.randomUUID());
    blueprint.setScwikiKey("bp_" + UUID.randomUUID());
    blueprint.setOutputName(name + " " + UUID.randomUUID().toString().substring(0, 8));
    blueprint.setIsAvailableByDefault(false);
    Blueprint saved = blueprintRepository.saveAndFlush(blueprint);
    blueprints.add(saved.getId());
    return normalizer.normalize(saved.getOutputName());
  }

  private void owns(@NotNull String productKey) {
    jdbc.update(
        "INSERT INTO personal_blueprint (id, owner_user_id, product_key, product_name)"
            + " VALUES (?, ?, ?, ?)",
        UUID.randomUUID(),
        member,
        productKey,
        productKey);
  }

  private @NotNull List<String> owned() {
    return jdbc.queryForList(
        "SELECT product_key FROM personal_blueprint WHERE owner_user_id = ?", String.class, member);
  }

  private @NotNull UUID material(@NotNull String name) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO material (id, name, type, quantity_type, is_manual_raw_material,"
            + " is_job_order, is_visible, source_systems)"
            + " VALUES (?, ?, 'REFINED', 'SCU', false, false, true, 'UEX_ONLY')",
        id,
        name + " " + id);
    materials.add(id);
    return id;
  }

  private @NotNull String materialName(@NotNull UUID material) {
    return jdbc.queryForObject("SELECT name FROM material WHERE id = ?", String.class, material);
  }

  private @NotNull UUID location() {
    UUID id = UUID.randomUUID();
    TestPlaces.insertLocation(jdbc, id, "Place " + id);
    locations.add(id);
    return id;
  }

  private @NotNull String locationName(@NotNull UUID location) {
    return jdbc.queryForObject("SELECT name FROM location WHERE id = ?", String.class, location);
  }

  private double total(@NotNull UUID material) {
    Double sum =
        jdbc.queryForObject(
            "SELECT COALESCE(SUM(amount), 0) FROM inventory_item WHERE user_id = ?"
                + " AND material_id = ?",
            Double.class,
            member,
            material);
    return sum == null ? 0 : sum;
  }

  private @NotNull UUID shipType(@NotNull String name) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship_type (id, name, p4k_uuid) VALUES (?, ?, ?)",
        id,
        name + " " + id,
        UUID.randomUUID());
    shipTypes.add(id);
    return id;
  }

  private @NotNull UUID ship(@NotNull String name, @NotNull UUID type) {
    return ship(name, type, null);
  }

  private @NotNull UUID ship(@NotNull String name, @NotNull UUID type, @Nullable UUID orgUnit) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship (id, version, name, ship_type_id, insurance, fitted, owner_id,"
            + " owning_org_unit_id) VALUES (?, 0, ?, ?, 'LTI', false, ?, ?)",
        id,
        name,
        type,
        member,
        orgUnit);
    return id;
  }

  /**
   * Builds an upsert that keeps a ship's fields and moves it to another unit.
   *
   * @param ship the ship
   * @param type its type
   * @param name its name
   * @param orgUnit the unit to move it to
   * @return the op
   */
  private static @NotNull String move(
      @NotNull UUID ship, @NotNull UUID type, @NotNull String name, @NotNull UUID orgUnit) {
    return ("{\"op\":\"upsert\",\"externalId\":\"vk-%s\",\"shipId\":\"%s\",\"version\":0,"
            + "\"shipType\":{\"bt\":\"%s\"},\"name\":\"%s\",\"insurance\":{\"kind\":\"LTI\"},"
            + "\"orgUnit\":\"%s\",\"orgUnitVersion\":0}")
        .formatted(ship, ship, type, name, orgUnit);
  }

  private @Nullable UUID unitOf(@NotNull UUID ship) {
    return jdbc.queryForObject(
        "SELECT owning_org_unit_id FROM ship WHERE id = ?", UUID.class, ship);
  }

  private long version(@NotNull UUID ship) {
    return Objects.requireNonNull(
        jdbc.queryForObject("SELECT version FROM ship WHERE id = ?", Long.class, ship));
  }

  /**
   * Seeds an active org unit.
   *
   * @param kind its kind
   * @return its id
   */
  private @NotNull UUID orgUnit(@NotNull String kind) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO org_unit (id, kind, name, shorthand, active,"
            + " is_profit_eligible) VALUES (?, ?, ?, ?, TRUE, FALSE)",
        id,
        kind,
        "Unit " + id,
        "U" + id.toString().substring(0, 6));
    orgUnits.add(id);
    return id;
  }

  /**
   * Makes the member a direct member of an org unit.
   *
   * @param orgUnit the org unit
   */
  private void joins(@NotNull UUID orgUnit) {
    jdbc.update(
        "INSERT INTO org_unit_membership (user_id, org_unit_id) VALUES (?, ?)", member, orgUnit);
  }

  private @NotNull List<String> names() {
    return jdbc.queryForList("SELECT name FROM ship WHERE owner_id = ?", String.class, member);
  }
}
