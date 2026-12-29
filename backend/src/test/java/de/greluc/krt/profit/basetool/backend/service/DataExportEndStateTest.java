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

package de.greluc.krt.profit.basetool.backend.service;

import static de.greluc.krt.profit.basetool.backend.orgunit.api.ProfitHierarchyFixtures.persistedProfitArea;
import static de.greluc.krt.profit.basetool.backend.orgunit.api.ProfitHierarchyFixtures.withinProfit;
import static de.greluc.krt.profit.basetool.backend.support.JobOrderParticipationFixtures.persistedParticipation;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditEvent;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventRepository;
import de.greluc.krt.profit.basetool.backend.audit.api.JobOrderAuditEventType;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprint;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QualityTier;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QualityTierRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantityType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ManufacturerRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.Role;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItem;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItemRepository;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrder;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderMaterial;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderRepository;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderStatus;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderType;
import de.greluc.krt.profit.basetool.backend.joborder.api.MaterialClaim;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderParticipationRepository;
import de.greluc.krt.profit.basetool.backend.joborder.internal.MaterialClaimRepository;
import de.greluc.krt.profit.basetool.backend.kernel.UuidArrayLiteral;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SpecialCommand;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SpecialCommandRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.personalinventory.internal.PersonalInventoryItem;
import de.greluc.krt.profit.basetool.backend.personalinventory.internal.PersonalInventoryItemRepository;
import de.greluc.krt.profit.basetool.backend.privacy.api.DataExportService;
import de.greluc.krt.profit.basetool.backend.refinery.internal.RefineryOrder;
import de.greluc.krt.profit.basetool.backend.refinery.internal.RefineryOrderRepository;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Real-Postgres characterisation of the whole Art. 15 / Art. 20 export (REQ-SEC-058): a member who
 * has a row in every store the export reads, next to a second member whose rows and handle must not
 * appear, exported to JSON and compared with a committed document.
 *
 * <p>Ids, timestamps and database-assigned numbers are replaced by placeholders before the
 * comparison, so the document pins what the export says and in which order and not when it ran. The
 * test is the safety net for moving the sections into the owning modules: it states the observable
 * result, not the way it is reached.
 */
@SpringBootTest
@Transactional
class DataExportEndStateTest {

  @Autowired private OrgUnitRepository orgUnitRepository;

  private static final String GOLDEN = "/privacy/personal-data-export-end-state.json";
  private static final String RATED_ROUTE =
      """
      {"stops": [{"danger": {"members": 3}, "bugs": null, "violations": ["DANGER", "EXCLUDED"],
        "trades": [{"scu": 5, "availability": {"members": 2}}]}]}
      """;

  private static final String SUBJECT = "ZzzExportSubjectZzz";
  private static final String OTHER = "ZzzExportOtherZzz";
  private static final String EXTERNAL = "ZzzExportExternalZzz";
  private static final String HIDDEN = "ZzzExportHiddenZzz";

  @Autowired private DataExportService dataExportService;

  @Autowired private JsonMapper jsonMapper;
  @Autowired private UserRepository userRepository;
  @Autowired private RoleRepository roleRepository;
  @Autowired private SquadronRepository squadronRepository;
  @Autowired private SpecialCommandRepository specialCommandRepository;
  @Autowired private LocationRepository locationRepository;
  @Autowired private MaterialRepository materialRepository;
  @Autowired private ManufacturerRepository manufacturerRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ShipRepository shipRepository;
  @Autowired private InventoryItemRepository inventoryItemRepository;
  @Autowired private PersonalInventoryItemRepository personalInventoryItemRepository;
  @Autowired private PersonalBlueprintRepository personalBlueprintRepository;
  @Autowired private RefineryOrderRepository refineryOrderRepository;
  @Autowired private JobOrderRepository jobOrderRepository;
  @Autowired private JobOrderParticipationRepository participations;
  @Autowired private MaterialClaimRepository materialClaimRepository;
  @Autowired private QualityTierRepository qualityTierRepository;
  @Autowired private AuditEventRepository auditEventRepository;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;

  /** The key thumbprint of the subject's seeded installation. */
  private static final String THUMBPRINT = "A".repeat(43);

  private User subject;
  private User other;
  private Squadron squadron;
  private Location location;
  private Material material;
  private ShipType shipType;
  private Ship ship;
  private InventoryItem subjectItem;
  private RefineryOrder subjectRefineryOrder;
  private UUID subjectUnit;
  private OwnActSeeds ownActs;

  @Test
  void aMemberWithRowsInEveryStoreExportsTheCommittedDocument() throws IOException {
    seedMembers();
    seedIdentityAndOrganisation();
    seedHoldings();
    seedExchange();
    seedNotifications();
    seedMissions();
    seedOrders();
    seedMarket();
    seedBank();
    seedAudit();
    seedImportNamesAndPayouts();
    seedReputation();
    seedLoadout();
    seedLoadoutReports();
    seedShare();
    entityManager.flush();
    entityManager.clear();

    DataExportService.DataExport export = dataExportService.export(subject.getId());

    String json = normalise(jsonMapper.writerWithDefaultPrettyPrinter().writeValueAsString(export));
    Files.writeString(Path.of("build/personal-data-export-end-state.actual.json"), json);

    assertThat(json).doesNotContain(OTHER).doesNotContain(HIDDEN);
    assertThat(export.thirdPartyHandlesRemoved()).isTrue();
    assertThat(export.sections())
        .as("every store seeded for the subject answers with at least one row")
        .allSatisfy(section -> assertThat(section.rows()).as(section.key()).isNotEmpty());
    assertThat(json).isEqualTo(golden());
  }

  private String golden() throws IOException {
    try (InputStream in = DataExportEndStateTest.class.getResourceAsStream(GOLDEN)) {
      assertThat(in).as("the committed document " + GOLDEN).isNotNull();
      return normalise(new String(in.readAllBytes(), StandardCharsets.UTF_8));
    }
  }

  private static String normalise(String json) {
    return json.replaceAll("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", "<uuid>")
        .replaceAll("\\d{4}-\\d{2}-\\d{2}T[0-9:.]+Z", "<instant>")
        .replaceAll("\"display_id\" : \\d+", "\"display_id\" : <n>")
        .replaceAll("\"job_order\" : \\d+", "\"job_order\" : <n>")
        .replaceAll("\"deal_no\" : \\d+", "\"deal_no\" : <n>")
        .replace("\r\n", "\n");
  }

  private void seedMembers() {
    subject = member(SUBJECT);
    subject.setDescription("Fliegt oft mit " + OTHER + " und " + EXTERNAL);
    subject.setDisplayName("Zzz Subject Display");
    subject = userRepository.save(subject);
    other = member(OTHER);
    ownActs = new OwnActSeeds(jdbc, subject, other);
    squadron = squadronRepository.findById(Squadron.IRIDIUM_ID).orElseThrow();
    location = new Location();
    location.setName("Zzz Export Hub");
    locationRepository.save(TestPlaces.onOwnObject(location, jdbc));
    material = new Material();
    material.setName("Zzz Export Ore");
    material.setType(MaterialType.RAW);
    material.setQuantityType(QuantityType.SCU);
    materialRepository.save(material);
    Manufacturer manufacturer = new Manufacturer();
    manufacturer.setName("Zzz Export Works");
    manufacturer.setAbbreviation("ZXW");
    manufacturerRepository.save(manufacturer);
    shipType = new ShipType();
    shipType.setName("Zzz Export Hull");
    shipType.setManufacturer(manufacturer);
    shipTypeRepository.save(shipType);
  }

  /**
   * Applies a one-row loaner matrix in which the members' hull grants a flight-ready loaner, gives
   * both members that loaner as the reconciler would, and lets both hide it (REQ-HANGAR-044).
   */
  private void seedLoaners() {
    ShipType loanerType = new ShipType();
    loanerType.setName("Zzz Export Loaner");
    loanerType.setManufacturer(shipType.getManufacturer());
    shipTypeRepository.save(loanerType);
    entityManager.flush();
    jdbc.update(
        "UPDATE ship_type SET p4k_uuid = ? WHERE id = ?", UUID.randomUUID(), loanerType.getId());
    jdbc.update("UPDATE ship_type SET loaner_matrix_grants = TRUE WHERE id = ?", shipType.getId());
    UUID revision = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO loaner_matrix_revision (id, version, first_read_at, last_read_at,"
            + " article_updated_at, content_hash, raw_body, row_count)"
            + " VALUES (?, 0, now(), now(), now(), ?, '<table></table>', 1)",
        revision,
        (UUID.randomUUID() + "" + UUID.randomUUID()).replace("-", ""));
    UUID row = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO loaner_matrix_row (id, revision_id, position, ship_text, marked)"
            + " VALUES (?, ?, 0, ?, FALSE)",
        row,
        revision,
        shipType.getName());
    jdbc.update(
        "INSERT INTO loaner_matrix_row_loaner (row_id, position, loaner_text) VALUES (?, 0, ?)",
        row,
        loanerType.getName());
    mappedText("SHIP", shipType);
    mappedText("LOANER", loanerType);
    jdbc.update(
        "INSERT INTO loaner_matrix_application (id, revision_id, applied_at, mode)"
            + " VALUES (?, ?, '2999-01-01T00:00:00Z', 'AUTOMATIC')",
        UUID.randomUUID(),
        revision);
    for (User owner : new User[] {subject, other}) {
      jdbc.update(
          "INSERT INTO ship (id, version, created_at, updated_at, ship_type_id, location_id,"
              + " fitted, owner_id, owning_org_unit_id, owning_org_unit_version, origin,"
              + " origin_locked, loaner_granting_types) VALUES (?, 0, now(), now(), ?, ?, FALSE, ?,"
              + " ?, 0, 'LOANER', FALSE, CAST(? AS uuid[]))",
          UUID.randomUUID(),
          loanerType.getId(),
          location.getId(),
          owner.getId(),
          squadron.getId(),
          UuidArrayLiteral.of(List.of(shipType.getId())));
      jdbc.update(
          "INSERT INTO hangar_loaner_hidden (owner_id, ship_type_id, hidden_at) VALUES (?, ?,"
              + " now())",
          owner.getId(),
          loanerType.getId());
    }
  }

  /**
   * Confirms one loaner matrix text onto one ship type.
   *
   * @param kind {@code SHIP} or {@code LOANER}
   * @param target the ship type the text maps to, whose name is the text
   */
  private void mappedText(String kind, ShipType target) {
    UUID text = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO loaner_matrix_text (id, version, kind, text, resolution)"
            + " VALUES (?, 1, ?, ?, 'CONFIRMED')",
        text,
        kind,
        target.getName());
    jdbc.update(
        "INSERT INTO loaner_matrix_text_ship_type (text_id, ship_type_id) VALUES (?, ?)",
        text,
        target.getId());
  }

  private User member(String username) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(username);
    user.setRank(1);
    user.setInKeycloak(false);
    return userRepository.save(user);
  }

  private void seedIdentityAndOrganisation() {
    entityManager.flush();
    UUID s = subject.getId();
    jdbc.update(
        "INSERT INTO terms_acceptance (id, user_id, terms_version, accepted_at)"
            + " VALUES (?, ?, '2026-01', '2026-01-05T10:00:00Z')",
        UUID.randomUUID(),
        s);
    jdbc.update(
        "INSERT INTO user_approval_event (id, user_id, decision, reason, decided_by_id)"
            + " VALUES (?, ?, 'APPROVED', ?, ?)",
        UUID.randomUUID(),
        s,
        "Freigabe nach Absprache mit " + OTHER,
        other.getId());
    jdbc.update(
        "INSERT INTO deletion_request (id, user_id, status, erase_history_requested)"
            + " VALUES (?, ?, 'PENDING', FALSE)",
        UUID.randomUUID(),
        s);
    for (User owner : new User[] {subject, other}) {
      jdbc.update(
          "INSERT INTO member_home_location (user_id, location_id) VALUES (?, ?)",
          owner.getId(),
          location.getId());
    }
    jdbc.update(
        "INSERT INTO org_unit_membership (user_id, org_unit_id, kind, role)"
            + " VALUES (?, ?, 'SQUADRON', 'MEMBER')",
        s,
        Squadron.IRIDIUM_ID);
    jdbc.update(
        "INSERT INTO org_unit_membership (user_id, org_unit_id, kind, role)"
            + " VALUES (?, ?, 'SQUADRON', 'MEMBER')",
        other.getId(),
        Squadron.IRIDIUM_ID);
    jdbc.update(
        "INSERT INTO member_active_org_unit (user_id, org_unit_id) VALUES (?, ?)",
        s,
        Squadron.IRIDIUM_ID);
    jdbc.update(
        "INSERT INTO member_active_org_unit (user_id, org_unit_id) VALUES (?, NULL)",
        other.getId());

    jdbc.update(
        "INSERT INTO trade_route_stop_overheads (user_id, city_overhead_minutes) VALUES (?, 7)", s);
    jdbc.update(
        "INSERT INTO trade_route_stop_overheads (user_id, city_overhead_minutes) VALUES (?, 9)",
        other.getId());
    UUID ratedTerminal = UUID.randomUUID();
    jdbc.update("INSERT INTO terminal (id, name) VALUES (?, 'Rated Terminal')", ratedTerminal);
    for (UUID keeper : List.of(s, other.getId())) {
      jdbc.update(
          "INSERT INTO trade_route_saved (id, user_id, name, note, last_opened_at, snapshot_at,"
              + " request, ships, route, data_version, title, stop_count, ship_count, profit,"
              + " cautious_profit) VALUES (?, ?, 'Saved run', 'Saved note', now(), now(), '{}',"
              + " '[]', CAST(? AS jsonb), 'v1', 'A → B', 2, 1, 1500, 1350)",
          UUID.randomUUID(),
          keeper,
          RATED_ROUTE);
      jdbc.update(
          "INSERT INTO trade_route_shared (id, user_id, name, request, ships, route,"
              + " data_version, title, stop_count, ship_count, profit, cautious_profit) VALUES (?,"
              + " ?, 'Shared run', '{}', '[]', '{}', 'v1', 'A → B', 2, 1, 1500, 1350)",
          UUID.randomUUID(),
          keeper);
      jdbc.update(
          "INSERT INTO trade_route_unit (id, owning_org_unit_id, contributor_id, name, note,"
              + " snapshot_at, request, ships, route, data_version, title, stop_count, ship_count,"
              + " profit, cautious_profit) VALUES (?, ?, ?, 'Unit run', 'Unit note', now(), '{}',"
              + " '[]', '{}', 'v1', 'A → B', 2, 1, 1500, 1350)",
          UUID.randomUUID(),
          Squadron.IRIDIUM_ID,
          keeper);
      jdbc.update(
          "INSERT INTO trade_route_stop_rating (id, user_id, scale, terminal_id, rating,"
              + " reported_at, report_day, origin) VALUES (?, ?, 'BUGS', ?, 2,"
              + " TIMESTAMP '2954-03-01 12:00:00', DATE '2954-03-01', 'web')",
          UUID.randomUUID(),
          keeper,
          ratedTerminal);
      UUID flight = UUID.randomUUID();
      jdbc.update(
          "INSERT INTO trade_route_flight (id, user_id, source_kind, source_id, source_name,"
              + " started_at, last_write_at, last_device, position_step, request, ships, route,"
              + " data_version, planned_profit, start_id, start_job_id, start_route_index)"
              + " VALUES (?, ?, 'SAVED', ?, 'Own run', now(), now(), 'PHONE', 1, '{}', '[]',"
              + " '{\"marks\": []}', 'v1', 1500, ?, ?, 0)",
          flight,
          keeper,
          UUID.randomUUID(),
          UUID.randomUUID(),
          UUID.randomUUID());
      jdbc.update(
          "INSERT INTO trade_route_flight_loading (id, flight_id, stop_index, ship_index,"
              + " commodity_id, side, planned_scu, planned_price, actual_scu, actual_price)"
              + " VALUES (?, ?, 0, 0, ?, 'PURCHASE', 10, 5000, 8, 5100)",
          UUID.randomUUID(),
          flight,
          UUID.randomUUID());
      jdbc.update(
          "INSERT INTO trade_route_flight_plan (id, flight_id, edit_step, route_counter, request,"
              + " route, data_version) VALUES (?, ?, 0, 1, '{}', '{}', 'v1')",
          UUID.randomUUID(),
          flight);
      jdbc.update(
          "INSERT INTO trade_route_flight_history (id, user_id, source_kind, outcome,"
              + " stop_reached, stop_count, ship_count, title, earned_profit, planned_profit,"
              + " ended_at, request, ships, route, loading_jobs, data_version, start_id) VALUES"
              + " (?, ?, 'COMPUTED', 'FINISHED', 2, 2, 1, 'A → B', 1400, 1500, now(), '{}', '[]',"
              + " '{}', '[]', 'v1', ?)",
          UUID.randomUUID(),
          keeper,
          UUID.randomUUID());
      seedMissionFlightTick(keeper);
    }

    Role role = new Role();
    role.setName("ZZZ Export Role");
    role.setCode("ZZZ_EXPORT_ROLE");
    role = roleRepository.save(role);
    subject.addRole(role);
    userRepository.save(subject);
    jdbc.update(
        "INSERT INTO org_unit (id, kind, name, shorthand, active,"
            + " is_profit_eligible, grand_admiral_user_id)"
            + " VALUES (?, 'ORGANISATIONSLEITUNG', ?, ?, TRUE, FALSE, ?)",
        UUID.randomUUID(),
        "Zzz Export Leitung",
        "ZXL",
        s);
    ownActs.identity();
  }

  /** Seeds the running flight of a mission's fleet with one job a member ticked. */
  private void seedMissionFlightTick(UUID member) {
    UUID mission = UUID.randomUUID();
    UUID route = UUID.randomUUID();
    UUID flight = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO mission (id, name, version, status) VALUES (?, 'Fleet haul', 0, 'PLANNED')",
        mission);
    jdbc.update(
        "INSERT INTO trade_route_mission (id, mission_id, order_index, name, snapshot_at, fleet,"
            + " request, ships, route, data_version, title, stop_count, ship_count, profit,"
            + " cautious_profit) VALUES (?, ?, 0, 'Haul', now(), '[]', '{}', '[]', '{}', 'v1', 'A →"
            + " B', 2, 1, 10, 9)",
        route,
        mission);
    jdbc.update(
        "INSERT INTO trade_route_flight (id, mission_route_id, source_kind,"
            + " started_at, last_write_at, position_step, request, ships, route, data_version,"
            + " planned_profit) VALUES (?, ?, 'MISSION', now(), now(), 0, '{}', '[]', '{}',"
            + " 'v1', 10)",
        flight,
        route);
    jdbc.update(
        "INSERT INTO trade_route_flight_loading (id, flight_id, stop_index, ship_index,"
            + " commodity_id, side, planned_scu, planned_price, actual_scu, actual_price,"
            + " ticked_by) VALUES (?, ?, 0, 0, ?, 'PURCHASE', 20, 7000, 19, 7100, ?)",
        UUID.randomUUID(),
        flight,
        UUID.randomUUID(),
        member);
  }

  /**
   * Seeds one faction, scope and standing and a standing of the subject and of the other member.
   */
  private void seedReputation() {
    entityManager.flush();
    UUID faction = UUID.randomUUID();
    UUID scope = UUID.randomUUID();
    UUID standing = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO faction_reputation (id, p4k_uuid, class_name, name) VALUES (?, ?, ?, ?)",
        faction,
        UUID.randomUUID(),
        "ZzzExportFactionZzz",
        "Export Test Guild");
    jdbc.update(
        "INSERT INTO reputation_scope (id, p4k_uuid, class_name, name) VALUES (?, ?, ?, ?)",
        scope,
        UUID.randomUUID(),
        "ZzzExportScopeZzz",
        "Export Test Scope");
    jdbc.update(
        "INSERT INTO reputation_standing (id, p4k_uuid, class_name, name) VALUES (?, ?, ?, ?)",
        standing,
        UUID.randomUUID(),
        "ZzzExportStandingZzz",
        "Export Test Friendly");
    for (User owner : new User[] {subject, other}) {
      jdbc.update(
          "INSERT INTO member_reputation (id, user_id, faction_reputation_id, scope_id,"
              + " standing_id) VALUES (?, ?, ?, ?, ?)",
          UUID.randomUUID(),
          owner.getId(),
          faction,
          scope,
          standing);
      jdbc.update(
          "INSERT INTO member_reputation_sharing (user_id, share_globally) VALUES (?, TRUE)",
          owner.getId());
    }
  }

  /** Seeds one active loadout of the subject's ship whose texts name another person. */
  private void seedLoadout() {
    entityManager.flush();
    UUID loadout = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship_loadout (id, ship_id, place, name, erkul_url) VALUES (?, ?, 1, ?, ?)",
        loadout,
        ship.getId(),
        "Loadout von " + OTHER,
        "https://www.erkul.games/loadout/" + OTHER);
    jdbc.update(
        "INSERT INTO ship_loadout_entry (id, loadout_id, slot_path) VALUES (?, ?, ?)",
        UUID.randomUUID(),
        loadout,
        "hardpoint_shield");
    jdbc.update(
        "INSERT INTO ship_loadout_note (id, loadout_id, slot_path, note) VALUES (?, ?, ?, ?)",
        UUID.randomUUID(),
        loadout,
        "hardpoint_shield",
        "Gekauft von " + OTHER);
    jdbc.update(
        "INSERT INTO ship_loadout_weapon_assignment (id, loadout_id, slot_path, assignment)"
            + " VALUES (?, ?, ?, ?)",
        UUID.randomUUID(),
        loadout,
        "hardpoint_nose",
        "PILOT");
    jdbc.update(
        "INSERT INTO ship_active_loadout (ship_id, loadout_id, marked_at) VALUES (?, ?, now())",
        ship.getId(),
        loadout);
    jdbc.update(
        "INSERT INTO exchange_loadout_link (id, user_id, client_id, installation_key, external_id,"
            + " loadout_id) VALUES (?, ?, 'zzz-export-client', ?, 'ext-loadout-1', ?)",
        UUID.randomUUID(),
        subject.getId(),
        THUMBPRINT,
        loadout);
    jdbc.update(
        "INSERT INTO exchange_loadout_take_over (loadout_id, user_id, client_id, idempotency_key,"
            + " created_at) VALUES (?, ?, 'zzz-export-client', 'take-over-key-1', now())",
        loadout,
        subject.getId());
    jdbc.update("UPDATE mission_unit SET ship_id = ? WHERE id = ?", ship.getId(), subjectUnit);
    jdbc.update(
        "INSERT INTO mission_unit_loadout_choice (mission_unit_id, ship_id, loadout_id)"
            + " VALUES (?, ?, ?)",
        subjectUnit,
        ship.getId(),
        loadout);
  }

  /** Seeds a report the subject made, one about the subject's share and one about a value. */
  private void seedLoadoutReports() {
    String shareReport =
        "INSERT INTO loadout_share_report (id, loadout_id, reported_name, ship_type_name, owner_id,"
            + " reporter_id, report_text, reported_at, closed_at, outcome)"
            + " VALUES (?, ?, ?, 'Zzz Export Hull', ?, ?, ?, now(), ";
    jdbc.update(
        shareReport + "NULL, NULL)",
        UUID.randomUUID(),
        UUID.randomUUID(),
        "Loadout von " + OTHER,
        other.getId(),
        subject.getId(),
        "Gemeldet von einem Freund von " + OTHER);
    jdbc.update(
        shareReport + "now(), 'CONFIRMED')",
        UUID.randomUUID(),
        UUID.randomUUID(),
        "Loadout für " + OTHER,
        subject.getId(),
        other.getId(),
        "Text von " + HIDDEN);
    jdbc.update(
        "INSERT INTO loadout_value_report (id, ship_type_id, ship_type_name, value_kind,"
            + " build_version, formula_version, calculated, shown, setup, report_text, reporter_id,"
            + " reported_at, closed_at, outcome) VALUES (?, ?, 'Zzz Export Hull', 'NOMINAL_DPS',"
            + " '4.8.0-live.1', 2, 100, 90, '{}', ?, ?, now(), now(), 'REJECTED')",
        UUID.randomUUID(),
        shipType.getId(),
        "Gemessen mit " + OTHER,
        subject.getId());
  }

  /** Seeds a running share and a sharing ban of the subject and of the other member. */
  private void seedShare() {
    Map.of("R1KQ2M9X0D", subject.getId(), "7ZZZZZZZZZ", other.getId())
        .forEach((code, owner) -> {
          UUID share = UUID.randomUUID();
          jdbc.update("INSERT INTO issued_share_code (code) VALUES (?)", code);
          jdbc.update(
              "INSERT INTO share_code (id, code, kind, target_id, owner_id)"
                  + " VALUES (?, ?, 'LOADOUT', ?, ?)",
              share,
              code,
              UUID.randomUUID(),
              owner);
          jdbc.update(
              "INSERT INTO exchange_share_origin (share_id, user_id, client_id, installation_key,"
                  + " created_at) VALUES (?, ?, 'zzz-export-client', ?, now())",
              share,
              owner,
              THUMBPRINT);
          jdbc.update("INSERT INTO sharing_ban (user_id) VALUES (?)", owner);
        });
  }

  private void seedHoldings() {
    entityManager.flush();
    UUID patchChange = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO patch_change (id, version, label, kind, live_at, triggered_at, triggered_by,"
            + " cancel_refinery_orders, currency_wipe, home_location_prompt)"
            + " VALUES (?, 0, '0.9', 'REBUILD', ?, ?, ?, true, false, true)",
        patchChange,
        Timestamp.from(Instant.parse("2000-01-01T00:00:00Z")),
        Timestamp.from(Instant.parse("2000-01-02T00:00:00Z")),
        subject.getId());
    for (User owner : new User[] {subject, other}) {
      jdbc.update(
          "INSERT INTO patch_change_relocation (patch_change_id, user_id, home_location_id,"
              + " chosen_by, relocated_at, rows_moved, ships_moved)"
              + " VALUES (?, ?, ?, 'SELF', now(), 3, 1)",
          patchChange,
          owner.getId(),
          location.getId());
    }
    for (User owner : new User[] {subject, other}) {
      InventoryItem item = new InventoryItem();
      item.setUser(owner);
      item.setMaterial(material);
      item.setLocation(location);
      item.setOwningOrgUnit(squadron);
      item.setQuality(500);
      item.setAmount(40.0);
      item.setNote("Lager von " + owner.getUsername() + " fuer " + OTHER);
      InventoryItem savedItem = inventoryItemRepository.save(item);
      if (owner == subject) {
        subjectItem = savedItem;
      }
      Ship owned = new Ship();
      owned.setName("Schiff von " + owner.getUsername() + " und " + OTHER);
      owned.setShipType(shipType);
      owned.setInsurance("LTI");
      owned.setLocation(location);
      owned.setOwner(owner);
      shipRepository.save(owned);
      if (owner == subject) {
        ship = owned;
      }
      personalInventoryItemRepository.save(
          PersonalInventoryItem.builder()
              .ownerUserId(owner.getId())
              .name("Probe " + OTHER)
              .note("Uebergabe an " + OTHER + " erledigt")
              .locationNameSnapshot("Export City")
              .quantity(1)
              .build());
      personalBlueprintRepository.save(
          PersonalBlueprint.builder()
              .ownerUserId(owner.getId())
              .productKey("export-" + owner.getUsername())
              .productName("Export Product")
              .note("Plan von " + OTHER)
              .build());
    }
    entityManager.flush();
    seedLoaners();
    for (User owner : new User[] {subject, other}) {
      jdbc.update(
          "INSERT INTO supply_donation (id, donor_user_id, receiving_org_unit_id,"
              + " material_id, quality, pledged_amount, received_amount, status, received_by,"
              + " received_at) VALUES (?, ?, ?, ?, 500, 4, 4, 'RECEIVED', ?, now())",
          UUID.randomUUID(),
          owner.getId(),
          squadron.getId(),
          material.getId(),
          (owner == subject ? other : subject).getId());
      jdbc.update("INSERT INTO navigation_preferences (user_id) VALUES (?)", owner.getId());
      jdbc.update(
          "INSERT INTO navigation_favourite (preferences_id, order_index, entry_key)"
              + " VALUES (?, 0, ?)",
          owner.getId(),
          "missions.list");
      jdbc.update(
          "INSERT INTO navigation_hidden (preferences_id, entry_key) VALUES (?, ?)",
          owner.getId(),
          "bank.dashboard");
      jdbc.update(
          "INSERT INTO navigation_order (preferences_id, order_index, mode, scope, entry_key)"
              + " VALUES (?, 0, 'member', 'groups', ?)",
          owner.getId(),
          "logistics");
      jdbc.update(
          "INSERT INTO navigation_tab_bar (preferences_id, mode, slot_index, entry_key)"
              + " VALUES (?, 'MEMBER', 1, ?)",
          owner.getId(),
          "storage.overview");
      jdbc.update(
          "INSERT INTO navigation_appearance (preferences_id, desktop_mode) VALUES (?, 'RAIL')",
          owner.getId());
      UUID layoutId = UUID.randomUUID();
      jdbc.update(
          "INSERT INTO navigation_dashboard_layout (id, preferences_id, mode, layout_version,"
              + " customised) VALUES (?, ?, 'MEMBER', 1, TRUE)",
          layoutId,
          owner.getId());
      jdbc.update(
          "INSERT INTO navigation_dashboard_widget (id, layout_id, widget_type, column_side,"
              + " position, range_days, row_count) VALUES (?, ?, 'UPCOMING_DAYS', 'WIDE', 0, 7, 5)",
          UUID.randomUUID(),
          layoutId);
    }
    UUID partner = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO purchasing_partner (id, kind, name, channel, contact_via, status, created_by)"
            + " VALUES (?, 'ORG', 'Zzz Export Partner', 'OTHER', 'OTHER', 'ACTIVE', ?)",
        partner,
        subject.getId());
    for (User owner : new User[] {subject, other}) {
      UUID deal = UUID.randomUUID();
      jdbc.update(
          "INSERT INTO purchasing_deal (id, need_id, raising_org_unit_id, partner_id,"
              + " delegate_user_id, material_id, amount, unit_price, total, payment_model,"
              + " risk_class, status) VALUES (?, ?, ?, ?, ?, ?, 4, 100, 400, 'ADVANCE', 'A',"
              + " 'SETTLED')",
          deal,
          UUID.randomUUID(),
          squadron.getId(),
          partner,
          owner.getId(),
          material.getId());
      seedDealFollowUps(deal, owner);
      jdbc.update(
          "INSERT INTO purchasing_delegate (id, user_id, appointed_by, appointed_at)"
              + " VALUES (?, ?, ?, now())",
          UUID.randomUUID(),
          owner.getId(),
          (owner == subject ? other : subject).getId());
    }
    ownActs.purchasingAndSupply(squadron.getId(), material.getId());
  }

  private void seedDealFollowUps(UUID deal, User delegate) {
    User acceptor = delegate == subject ? other : subject;
    jdbc.update(
        "INSERT INTO purchasing_deal_delivery (id, deal_id, amount, location_id, recorded_by,"
            + " status, accepted_amount, rejected_amount, reject_reason, measured_quality,"
            + " accepted_by, accepted_at) VALUES (?, ?, 4, ?, ?, 'PARTIALLY_ACCEPTED', 3, 1,"
            + " 'DAMAGED', 500, ?, now())",
        UUID.randomUUID(),
        deal,
        location.getId(),
        delegate.getId(),
        acceptor.getId());
    jdbc.update(
        "INSERT INTO purchasing_deal_settlement (id, deal_id, money_received, money_paid,"
            + " remainder, loss_amount, loss_reason, recorded_by, settled_at)"
            + " VALUES (?, ?, 400, 300, 100, 100, 'QUALITY', ?, now())",
        UUID.randomUUID(),
        deal,
        subject.getId());
    jdbc.update(
        "INSERT INTO purchasing_deal_tranche (id, deal_id, kind, amount, state, decided_at)"
            + " VALUES (?, ?, 'ADVANCE', 300, 'CONFIRMED', now())",
        UUID.randomUUID(),
        deal);
  }

  private void seedImportNamesAndPayouts() {
    entityManager.flush();
    UUID operation = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO operation (id, name, status) VALUES (?, ?, 'COMPLETED')",
        operation,
        "Operation mit " + OTHER);
    for (User member : new User[] {subject, other}) {
      jdbc.update(
          "INSERT INTO operation_payout_status (id, operation_id, participant_key, paid_out,"
              + " paid_out_at, paid_out_by_user_id) VALUES (?, ?, ?, TRUE, now(), ?)",
          UUID.randomUUID(),
          operation,
          member.getId().toString(),
          (member == subject ? other : subject).getId());
      jdbc.update(
          "INSERT INTO blueprint_external_alias (id, source_system, external_name, product_key,"
              + " product_name, note, created_by, submitted_by) VALUES (?, 'SCMDB', ?, ?, 'Export"
              + " Product', ?, ?, ?)",
          UUID.randomUUID(),
          "Fremdname von " + member.getUsername(),
          "export-" + member.getUsername(),
          "Gelernt mit " + OTHER,
          member.getId().toString(),
          member.getId());
      jdbc.update(
          "INSERT INTO material_external_alias (id, material_id, source_system, external_name,"
              + " note, created_by) VALUES (?, ?, 'UEX', ?, ?, ?)",
          UUID.randomUUID(),
          material.getId(),
          "Erzname von " + member.getUsername(),
          "Angelegt mit " + OTHER,
          member.getId().toString());
    }
    ownActs.catalogue();
  }

  private void seedExchange() {
    entityManager.flush();
    UUID client = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO exchange_client (id, client_id, display_name, status, created_at)"
            + " VALUES (?, 'zzz-export-client', 'Zzz Export Client', 'ACTIVE', now())",
        client);
    UUID installation = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO exchange_installation (id, exchange_client_id, user_id, key_thumbprint, label,"
            + " first_seen_at, last_seen_at, created_at) VALUES (?, ?, ?, ?, ?, now(), now(),"
            + " now())",
        installation,
        client,
        subject.getId(),
        THUMBPRINT,
        "Rechner von " + OTHER);
    jdbc.update(
        "INSERT INTO exchange_client_revocation (exchange_client_id, user_id, revoked_at)"
            + " VALUES (?, ?, now())",
        client,
        subject.getId());
    jdbc.update(
        "INSERT INTO exchange_journal (id, user_id, client_id, installation_key, batch_id,"
            + " resource, entity_key, action, removal, before_state, after_state)"
            + " VALUES (?, ?, 'zzz-export-client', ?, ?, 'STOCK', 'stock-1', 'STOCK_SET_QUANTITY',"
            + " FALSE, ?, ?)",
        UUID.randomUUID(),
        subject.getId(),
        THUMBPRINT,
        UUID.randomUUID(),
        "{\"von\":\"" + OTHER + "\"}",
        "{\"an\":\"" + OTHER + "\"}");
    UUID run = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO exchange_bulk_undo_run (id, exchange_client_id, client_id, status,"
            + " members_total, since, started_at, requested_by)"
            + " VALUES (?, ?, 'zzz-export-client', 'COMPLETED', 1, now(), now(), ?)",
        run,
        client,
        subject.getId());
    jdbc.update(
        "INSERT INTO exchange_bulk_undo_skip (id, run_id, user_id, resource, reason)"
            + " VALUES (?, ?, ?, 'STOCK', 'GONE')",
        UUID.randomUUID(),
        run,
        subject.getId());
    jdbc.update(
        "INSERT INTO exchange_ship_link (id, user_id, client_id, installation_key, external_id,"
            + " ship_id) VALUES (?, ?, 'zzz-export-client', ?, 'ext-1', ?)",
        UUID.randomUUID(),
        subject.getId(),
        THUMBPRINT,
        ship.getId());
    jdbc.update(
        "INSERT INTO exchange_refinery_order_link (id, user_id, client_id, client_key,"
            + " refinery_order_id) VALUES (?, ?, 'zzz-export-client', 'key-1', ?)",
        UUID.randomUUID(),
        subject.getId(),
        UUID.randomUUID());
    jdbc.update(
        "INSERT INTO exchange_keyed_write (id, user_id, client_id, idempotency_key, content_hash,"
            + " result) VALUES (?, ?, 'zzz-export-client', 'request-1', ?, ?)",
        UUID.randomUUID(),
        subject.getId(),
        "a".repeat(64),
        "{\"applied\":1}");
    jdbc.update(
        "INSERT INTO exchange_name_withholding (user_id, withhold_name) VALUES (?, TRUE)",
        subject.getId());
    jdbc.update(
        "INSERT INTO exchange_name_withholding (user_id, withhold_name) VALUES (?, FALSE)",
        other.getId());
  }

  private void seedNotifications() {
    entityManager.flush();
    UUID rule = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO notification_rule (id, event_type, notification_type, description)"
            + " VALUES (?, 'JOB_ORDER_CREATED', 'JOB_ORDER_CREATED', ?)",
        rule,
        "Regel fuer " + OTHER);
    for (User recipient : new User[] {subject, other}) {
      jdbc.update(
          "INSERT INTO notification (id, recipient_user_id, type, params)"
              + " VALUES (?, ?, 'JOB_ORDER_CREATED', ?)",
          UUID.randomUUID(),
          recipient.getId(),
          "{\"actor\":\"" + OTHER + "\"}");
      jdbc.update(
          "INSERT INTO notification_mute (id, user_id, notification_type)"
              + " VALUES (?, ?, 'JOB_ORDER_CREATED')",
          UUID.randomUUID(),
          recipient.getId());
      jdbc.update(
          "INSERT INTO notification_rule_selector (id, rule_id, kind, user_id)"
              + " VALUES (?, ?, 'SPECIFIC_USER', ?)",
          UUID.randomUUID(),
          rule,
          recipient.getId());
    }
  }

  private void seedMissions() {
    entityManager.flush();
    UUID owned = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO mission (id, name, version, owner_id, description, status, meeting_point)"
            + " VALUES (?, ?, 0, ?, ?, 'PLANNED', ?)",
        owned,
        "Konvoi mit " + OTHER,
        subject.getId(),
        "Absprache mit " + EXTERNAL + " und " + OTHER,
        "Treffpunkt " + OTHER);
    UUID participation = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO mission_participant (id, mission_id, user_id, comment, payout_preference)"
            + " VALUES (?, ?, ?, ?, 'PERSONAL')",
        participation,
        owned,
        subject.getId(),
        "Dabei mit " + OTHER);
    jdbc.update(
        "INSERT INTO mission_participant (id, mission_id, user_id, comment, payout_preference)"
            + " VALUES (?, ?, ?, 'Fremder Kommentar', 'PERSONAL')",
        UUID.randomUUID(),
        owned,
        other.getId());
    jdbc.update(
        "INSERT INTO member_payout_setting (user_id, default_payout_preference) VALUES (?,"
            + " 'DONATE')",
        subject.getId());
    jdbc.update(
        "INSERT INTO member_blueprint_sharing (user_id, share_globally) VALUES (?, TRUE)",
        subject.getId());
    jdbc.update(
        "INSERT INTO member_sale_value_setting (user_id, sale_price_basis) VALUES (?, 'LOWEST')",
        subject.getId());
    jdbc.update(
        "INSERT INTO mission_managers (mission_id, user_id) VALUES (?, ?)", owned, subject.getId());
    jdbc.update(
        "INSERT INTO mission_managers (mission_id, user_id) VALUES (?, ?)", owned, other.getId());
    UUID unit = UUID.randomUUID();
    subjectUnit = unit;
    jdbc.update(
        "INSERT INTO mission_unit (id, mission_id, name, high_value_unit, version,"
            + " responsible_user_id, ship_type_id, note) VALUES (?, ?, ?, TRUE, 0, ?, ?, ?)",
        unit,
        owned,
        "Hornet von " + OTHER,
        subject.getId(),
        shipType.getId(),
        "Absprache mit " + HIDDEN);
    jdbc.update(
        "INSERT INTO mission_crew (id, version, created_at, updated_at, mission_ship_id,"
            + " mission_participant_id) VALUES (?, 0, now(), now(), ?, ?)",
        UUID.randomUUID(),
        unit,
        participation);
    jdbc.update(
        "INSERT INTO mission_finance_entry (id, version, created_at, updated_at, note, type,"
            + " amount, mission_id, mission_participant_id)"
            + " VALUES (?, 0, now(), now(), ?, 'EXPENSE', 250, ?, ?)",
        UUID.randomUUID(),
        "Treibstoff mit " + OTHER,
        owned,
        participation);
    jdbc.update(
        "INSERT INTO mission_unit (id, mission_id, name, high_value_unit, version,"
            + " responsible_user_id) VALUES (?, ?, 'Fremde Einheit', FALSE, 0, ?)",
        UUID.randomUUID(),
        owned,
        other.getId());
    jdbc.update(
        "INSERT INTO mission (id, name, version, party_lead_user_id, status) VALUES (?, ?, 0, ?,"
            + " 'PLANNED')",
        UUID.randomUUID(),
        "Bergung mit " + OTHER,
        subject.getId());
  }

  private void seedOrders() {
    entityManager.flush();
    for (User owner : new User[] {subject, other}) {
      RefineryOrder order = new RefineryOrder();
      order.setOwner(owner);
      order.setLocation(location);
      order.setDurationMinutes(60L);
      order.setExpenses(100.0);
      RefineryOrder savedOrder = refineryOrderRepository.save(order);
      if (owner == subject) {
        subjectRefineryOrder = savedOrder;
      }
    }
    JobOrder jobOrder = jobOrder("export-subject");
    JobOrder otherOrder = jobOrder("export-other");
    entityManager.flush();
    jdbc.update(
        "INSERT INTO refinery_good (id, version, created_at, updated_at, input_quantity,"
            + " refinery_order_id, input_material_id, output_material_id, output_quantity,"
            + " quality) VALUES (?, 0, now(), now(), 120, ?, ?, ?, 90, 700)",
        UUID.randomUUID(),
        subjectRefineryOrder.getId(),
        material.getId(),
        material.getId());
    jdbc.update(
        "INSERT INTO inventory_item_job_order_allocation (id, inventory_item_id, job_order_id,"
            + " amount, delivered, created_at, updated_at) VALUES (?, ?, ?, 5, FALSE, now(),"
            + " now())",
        UUID.randomUUID(),
        subjectItem.getId(),
        jobOrder.getId());
    jdbc.update(
        "INSERT INTO job_order_assignees (id, job_order_id, user_id, note) VALUES (?, ?, ?, ?)",
        UUID.randomUUID(),
        jobOrder.getId(),
        subject.getId(),
        "Uebernommen von " + OTHER);
    jdbc.update(
        "INSERT INTO job_order_assignees (id, job_order_id, user_id, note) VALUES (?, ?, ?, ?)",
        UUID.randomUUID(),
        otherOrder.getId(),
        other.getId(),
        "Fremde Notiz");
    QualityTier good = qualityTierRepository.findByCode("GOOD").orElseThrow();
    materialClaimRepository.save(
        MaterialClaim.builder()
            .jobOrder(jobOrder)
            .material(material)
            .qualityTier(good)
            .claimingOrgUnit(squadron)
            .participation(persistedParticipation(participations, jobOrder, squadron))
            .amount(5.0)
            .claimedByUser(subject)
            .build());
    ownActs.handovers(jobOrder.getId());
    seedMoneyOrder(jobOrder);
  }

  private void seedMoneyOrder(JobOrder reference) {
    UUID orderId =
        jobOrderRepository
            .saveAndFlush(
                JobOrder.builder()
                    .responsibleOrgUnit(reference.getResponsibleOrgUnit())
                    .requestingOrgUnit(reference.getRequestingOrgUnit())
                    .handle("export-money")
                    .type(JobOrderType.AUEC)
                    .status(JobOrderStatus.IN_PROGRESS)
                    .build())
            .getId();
    UUID holderId = UUID.randomUUID();
    UUID provisionId = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO job_order_money_target (order_id, amount, version) VALUES (?, 80, 0)",
        orderId);
    jdbc.update(
        "UPDATE job_order SET created_by_client_id = 'zzz-export-client', created_by_member_id = ?,"
            + " create_idempotency_key = 'export-key-1' WHERE id = ?",
        subject.getId(),
        orderId);
    jdbc.update(
        "INSERT INTO job_order_money_holder (id, order_id, user_id, revision) VALUES (?, ?, ?, 4)",
        holderId,
        orderId,
        subject.getId());
    jdbc.update(
        """
        INSERT INTO job_order_money_operation
            (id, order_id, operation_id, holder_id, actor_id, selection_kind,
             selected_accountless_name, bank_handling, amount, recorded_at)
        VALUES (?, ?, ?, ?, ?, 'ACCOUNTLESS', ?, false, 17, now())
        """,
        UUID.randomUUID(),
        orderId,
        provisionId,
        holderId,
        other.getId(),
        SUBJECT);
    seedMoneyHolderLink(orderId, holderId);
    UUID recipientId = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO job_order_money_recipient (id, order_id, user_id, active) VALUES (?, ?, ?,"
            + " true)",
        recipientId,
        orderId,
        subject.getId());
    jdbc.update(
        """
        INSERT INTO job_order_money_operation
            (id, order_id, operation_id, holder_id, actor_id, selection_kind,
             bank_handling, amount, recorded_at, kind, recipient_id, new_provision, fee_rate, fee)
        VALUES (?, ?, ?, ?, ?, 'EXISTING', false, 3, now() + interval '2 seconds',
             'PURPOSE_HANDOVER', ?, 0, 0, 0)
        """,
        UUID.randomUUID(),
        orderId,
        UUID.randomUUID(),
        holderId,
        subject.getId(),
        recipientId);
    seedMoneyCorrection(orderId, holderId, provisionId);
    seedLinkedMoneyAttempt(orderId, holderId);
    jdbc.update(
        """
        INSERT INTO job_order_money_target_change
            (id, order_id, actor_id, previous_target, target, recorded_at)
        VALUES (?, ?, ?, 85, 80, now())
        """,
        UUID.randomUUID(),
        orderId,
        subject.getId());
  }

  private JobOrder jobOrder(String handle) {
    String unique = UUID.randomUUID().toString().substring(0, 8);
    SpecialCommand sk = new SpecialCommand();
    sk.setName("Export-SK-" + unique);
    sk.setShorthand("X" + unique);
    withinProfit(sk, persistedProfitArea(orgUnitRepository));
    specialCommandRepository.save(sk);
    JobOrder order =
        JobOrder.builder()
            .responsibleOrgUnit(sk)
            .requestingOrgUnit(squadron)
            .handle(handle)
            .status(JobOrderStatus.OPEN)
            .build();
    QualityTier good = qualityTierRepository.findByCode("GOOD").orElseThrow();
    order.addMaterial(
        JobOrderMaterial.builder().material(material).qualityTier(good).amount(10.0).build());
    return jobOrderRepository.save(order);
  }

  private void seedLinkedMoneyAttempt(UUID orderId, UUID holderId) {
    UUID attempt = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO job_order_linked_money_attempt
          (id, order_id, operation_id, purpose_ref, revision, active, version, kind,
           actor_id, holder_id, selection_kind, selected_ref, amount, provision, rate,
           actual_fee, fee_funding, source_binding, actual_payment, bank_type,
           bank_account_id, bank_custodian_id, counterparty_name,
           state, request_id, submitted_at, updated_at)
        VALUES (?, ?, ?, ?, 1, true, 0, 'PROVISION',
                ?, ?, 'EXISTING', ?, 21, 21, 0.005,
                0, 'DEPOSITOR', 0, true, 'DEPOSIT',
                ?, ?, ?, 'WAITING', ?, now(), now())
        """,
        attempt,
        orderId,
        UUID.randomUUID(),
        attempt,
        other.getId(),
        holderId,
        holderId,
        UUID.randomUUID(),
        UUID.randomUUID(),
        OTHER,
        UUID.randomUUID());
  }

  private void seedMoneyHolderLink(UUID orderId, UUID holderId) {
    jdbc.update(
        """
        INSERT INTO job_order_money_holder_change
            (id, order_id, holder_id, kind, actor_id, user_id, previous_name, recorded_at)
        VALUES (?, ?, ?, 'LINK', ?, ?, ?, now() + interval '1 second')
        """,
        UUID.randomUUID(),
        orderId,
        holderId,
        other.getId(),
        subject.getId(),
        SUBJECT);
  }

  private void seedMoneyCorrection(UUID orderId, UUID holderId, UUID provisionId) {
    UUID correctionId = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO job_order_money_operation
            (id, order_id, operation_id, holder_id, actor_id, selection_kind,
             bank_handling, amount, recorded_at, kind, correction_reason)
        VALUES (?, ?, ?, ?, ?, 'EXISTING', false, 0, now() + interval '3 seconds', 'CORRECTION',
                ?)
        """,
        UUID.randomUUID(),
        orderId,
        correctionId,
        holderId,
        other.getId(),
        "Korrigiert nach Hinweis von " + OTHER);
    jdbc.update(
        """
        INSERT INTO job_order_money_correction_entry
            (order_id, correction_operation_id, original_operation_id,
             previous_amount, previous_provision, previous_fee, amount, provision, fee)
        VALUES (?, ?, ?, 17, 17, 0, 16, 16, 0)
        """,
        orderId,
        correctionId,
        provisionId);
  }

  private void seedMarket() {
    entityManager.flush();
    UUID offer = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO material_exchange_offer (id, offer_kind, item_product_key, item_name,"
            + " item_quantity, owner_id, remark, status, released_at, version, created_at,"
            + " updated_at) VALUES (?, 'ITEM', 'zzz-offer', 'Zzz Angebot', 3, ?, ?, 'ACTIVE',"
            + " now(), 0, now(), now())",
        offer,
        subject.getId(),
        "Abholung bei " + OTHER);
    UUID othersOffer = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO material_exchange_offer (id, offer_kind, item_product_key, item_name,"
            + " item_quantity, owner_id, remark, status, released_at, version, created_at,"
            + " updated_at) VALUES (?, 'ITEM', 'zzz-other-offer', 'Zzz Fremdes Angebot', 1, ?, ?,"
            + " 'ACTIVE', now(), 0, now(), now())",
        othersOffer,
        other.getId(),
        "Fremde Anmerkung");
    jdbc.update(
        "INSERT INTO material_exchange_interest (id, offer_id, interested_user_id, version,"
            + " created_at, updated_at) VALUES (?, ?, ?, 0, now(), now())",
        UUID.randomUUID(),
        othersOffer,
        subject.getId());
    UUID request = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO material_exchange_request (id, request_kind, item_product_key, item_name,"
            + " item_quantity, owner_id, remark, status, posted_at, version, created_at,"
            + " updated_at) VALUES (?, 'ITEM', 'zzz-request', 'Zzz Gesuch', 2, ?, ?, 'ACTIVE',"
            + " now(), 0, now(), now())",
        request,
        subject.getId(),
        "Melden bei " + OTHER);
    UUID othersRequest = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO material_exchange_request (id, request_kind, item_product_key, item_name,"
            + " item_quantity, owner_id, remark, status, posted_at, version, created_at,"
            + " updated_at) VALUES (?, 'ITEM', 'zzz-other-request', 'Zzz Fremdes Gesuch', 2, ?, ?,"
            + " 'ACTIVE', now(), 0, now(), now())",
        othersRequest,
        other.getId(),
        "Fremde Anmerkung");
    jdbc.update(
        "INSERT INTO material_exchange_request_interest (id, request_id, interested_user_id,"
            + " version, created_at, updated_at) VALUES (?, ?, ?, 0, now(), now())",
        UUID.randomUUID(),
        othersRequest,
        subject.getId());
  }

  private void seedBank() {
    entityManager.flush();
    UUID account = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO bank_account (id, account_no, name, type, status)"
            + " VALUES (?, ?, ?, 'SPECIAL', 'ACTIVE')",
        account,
        "ZZZ-EXPORT-1",
        "Kasse von " + OTHER);
    UUID holder = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO bank_holder (id, user_id, handle, active, role_managed)"
            + " VALUES (?, ?, ?, TRUE, FALSE)",
        holder,
        subject.getId(),
        SUBJECT);
    UUID attempt = UUID.randomUUID();
    UUID purpose = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO bank_linked_attempt (id, purpose_kind, purpose_ref, fee_rate, fee)
        VALUES (?, 'AUEC_ORDER', ?, 0.005, 0)
        """,
        attempt,
        purpose);
    jdbc.update(
        """
        INSERT INTO bank_authorisation (id, account_id, holder_id, amount, authorised_by,
                                        authorised_at)
        VALUES (?, ?, ?, 6000000, ?, now())
        """,
        attempt,
        account,
        holder,
        other.getId());
    jdbc.update(
        """
        INSERT INTO bank_booking_request (id, account_id, type, amount, status, requested_by,
                                          requester_handle, purpose_kind, purpose_ref,
                                          linked_attempt_id, requested_holder_id, holder_id,
                                          authorisation_id, decided_at, staff_note)
        VALUES (?, ?, 'AUTHORISATION', 6000000, 'CONFIRMED', ?, ?, 'AUEC_ORDER', ?,
                ?, ?, ?, ?, now(), ?)
        """,
        UUID.randomUUID(),
        account,
        other.getId(),
        OTHER,
        purpose,
        attempt,
        holder,
        holder,
        attempt,
        HIDDEN);
    jdbc.update(
        "INSERT INTO bank_account_view_grant (id, account_id, grantee_kind, grantee_user_id)"
            + " VALUES (?, ?, 'USER', ?)",
        UUID.randomUUID(),
        account,
        subject.getId());
    jdbc.update(
        "INSERT INTO bank_account_grant (user_id, account_id, can_deposit, can_withdraw,"
            + " can_transfer, granted_by) VALUES (?, ?, TRUE, FALSE, TRUE, ?)",
        subject.getId(),
        account,
        other.getId());
    jdbc.update(
        "INSERT INTO bank_account_approval_limit (id, account_id, grantee_kind, grantee_user_id,"
            + " limit_amount) VALUES (?, ?, 'USER', ?, 5000)",
        UUID.randomUUID(),
        account,
        subject.getId());
    UUID transaction = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO bank_transaction (id, type, initiated_by, note, justification,"
            + " counterparty_user_id, counterparty_handle, created_at)"
            + " VALUES (?, 'DEPOSIT', ?, ?, ?, ?, ?, now())",
        transaction,
        other.getId(),
        "Einzahlung von " + OTHER,
        "Abgesprochen mit " + EXTERNAL,
        subject.getId(),
        SUBJECT);
    jdbc.update(
        "INSERT INTO bank_posting (id, transaction_id, account_id, amount, created_at)"
            + " VALUES (?, ?, ?, 1500, now())",
        UUID.randomUUID(),
        transaction,
        account);
    jdbc.update(
        "INSERT INTO bank_holder_posting (id, transaction_id, holder_id, amount, created_at)"
            + " VALUES (?, ?, ?, 1500, now())",
        UUID.randomUUID(),
        transaction,
        holder);
    bookingRequest(account, subject, other);
    bookingRequest(account, other, subject);
    jdbc.update(
        "INSERT INTO bank_audit_event (id, occurred_at, actor_user_id, actor_handle, event_type,"
            + " target_user_id, details) VALUES (?, now(), ?, ?, 'ACCOUNT_CREATED', ?, ?)",
        UUID.randomUUID(),
        subject.getId(),
        SUBJECT,
        other.getId(),
        "Konto fuer " + OTHER);
    jdbc.update(
        "INSERT INTO bank_audit_event (id, occurred_at, actor_user_id, actor_handle, event_type,"
            + " target_user_id, details) VALUES (?, now(), ?, ?, 'ACCOUNT_CREATED', ?, ?)",
        UUID.randomUUID(),
        other.getId(),
        OTHER,
        subject.getId(),
        "Konto fuer " + SUBJECT);
    ownActs.bank(account);
  }

  private void bookingRequest(UUID account, User requester, User counterparty) {
    jdbc.update(
        "INSERT INTO bank_booking_request (id, account_id, type, amount, note, justification,"
            + " requested_by, requester_handle, counterparty_user_id, counterparty_handle,"
            + " staff_note, reject_reason, status)"
            + " VALUES (?, ?, 'DEPOSIT', 1500, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING')",
        UUID.randomUUID(),
        account,
        "Einzahlung von " + OTHER,
        "Abgesprochen mit " + OTHER,
        requester.getId(),
        requester.getUsername(),
        counterparty.getId(),
        counterparty.getUsername(),
        "Intern: " + HIDDEN,
        "Abgelehnt wegen " + HIDDEN);
  }

  private void seedAudit() {
    auditEvent(subject.getId(), null);
    auditEvent(other.getId(), subject.getId());
  }

  private void auditEvent(UUID actor, UUID target) {
    auditEventRepository.save(
        AuditEvent.builder()
            .occurredAt(Instant.parse("2026-02-01T10:00:00Z"))
            .domain(JobOrderAuditEventType.JOB_ORDER_CREATED.domain())
            .eventType(JobOrderAuditEventType.JOB_ORDER_CREATED)
            .actorUserId(actor)
            .actorHandle(actor.equals(subject.getId()) ? SUBJECT : OTHER)
            .subjectLabel("#1 '" + HIDDEN + "'")
            .targetUserId(target)
            .build());
  }
}
