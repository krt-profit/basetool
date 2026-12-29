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
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantityType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ManufacturerRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakService;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.events.UserRolesChangedEvent;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SpecialCommand;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SpecialCommandRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserAccountMergeService;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import jakarta.persistence.EntityManager;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/**
 * Real-Postgres characterisation of the whole account merge ({@link UserAccountMergeService#merge},
 * REQ-SEC-045): which table of which module is re-pointed, which duplicate the target already holds
 * is dropped, which row of a bystander and which row recording an act stays, and the {@code
 * USER_MERGED} audit row with its exact details and key order.
 *
 * <p>The source account owns rows in every one of the 28 followed columns, the target holds the
 * same key in every table with a unique constraint, and a bystander owns a row of each kind. The
 * expectation list is spelled out here, independent of the code under test, so the steps can move
 * into the owning modules.
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class UserAccountMergeEndStateTest {

  @Autowired private OrgUnitRepository orgUnitRepository;

  @Autowired private UserAccountMergeService mergeService;

  @Autowired private UserRepository userRepository;
  @Autowired private LocationRepository locationRepository;
  @Autowired private MaterialRepository materialRepository;
  @Autowired private ManufacturerRepository manufacturerRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private SpecialCommandRepository specialCommandRepository;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationEvents events;

  @MockitoBean private KeycloakService keycloakService;

  private String tag;
  private UUID location;
  private UUID material;
  private UUID shipType;
  private UUID skUnit;
  private UUID rule;
  private UUID exchangeClient;

  @Test
  void merging_movesEveryBelongingOfEveryModule_dropsTheTargetsDuplicates_andLeavesTheRest() {
    tag = UUID.randomUUID().toString().substring(0, 8);
    UUID source = member("merge-src-" + tag);
    UUID target = member("merge-tgt-" + tag);
    UUID bystander = member("merge-by-" + tag);
    UUID admin = member("merge-adm-" + tag);
    fixtures();

    seedSource(source, target, bystander);
    seedTarget(target);
    seedBystander(bystander);
    UUID stayingAudit = auditEventBy(source);
    UUID stayingTransaction = bankTransactionBy(source);
    jdbc.update("UPDATE app_user SET approved_by_id = ? WHERE id = ?", source, bystander);
    entityManager.flush();

    Map<Followed, Integer> targetBefore = counts(target);
    Map<Followed, Integer> bystanderBefore = counts(bystander);
    long sourceRolesVersion = rolesVersion(source);
    long targetRolesVersion = rolesVersion(target);
    long bystanderRolesVersion = rolesVersion(bystander);
    Map<Followed, Integer> sourceBefore = counts(source);
    assertThat(sourceBefore).as("the source owns rows in every followed column").hasSize(34);
    assertThat(sourceBefore.values()).doesNotContain(0);

    mergeService.merge(source, target, admin);
    entityManager.flush();
    entityManager.clear();

    Map<Followed, Integer> targetAfter = counts(target);
    for (Followed column : Followed.values()) {
      assertThat(count(column, source)).as("source rows left in %s", column.label).isZero();
      assertThat(targetAfter.get(column))
          .as("target rows in %s", column.label)
          .isEqualTo(targetBefore.get(column) + column.moved);
    }
    assertThat(counts(bystander)).as("the bystander's rows").isEqualTo(bystanderBefore);
    assertThat(rolesVersion(source))
        .as("the emptied role set's counter")
        .isGreaterThan(sourceRolesVersion);
    assertThat(rolesVersion(target))
        .as("the joined role set's counter")
        .isGreaterThan(targetRolesVersion);
    assertThat(rolesVersion(bystander)).isEqualTo(bystanderRolesVersion);
    assertThat(events.stream(UserRolesChangedEvent.class).map(UserRolesChangedEvent::userId))
        .as("both accounts' cached authorities are evicted")
        .containsExactlyInAnyOrder(source, target);

    assertThat(auditRowsActedBy(source)).isGreaterThanOrEqualTo(1);
    assertThat(text(ActReference.AUDIT_ACTOR, stayingAudit)).isEqualTo(source.toString());
    assertThat(text(ActReference.TRANSACTION_INITIATOR, stayingTransaction))
        .isEqualTo(source.toString());
    assertThat(text(ActReference.ACCOUNT_APPROVER, bystander)).isEqualTo(source.toString());

    assertThat(
            jdbc.queryForList(
                "SELECT details FROM audit_event WHERE event_type = 'USER_MERGED'"
                    + " AND target_user_id = ?",
                String.class,
                target))
        .containsExactly(expectedDetails(source, sourceBefore));
  }

  @Test
  void personalAliasChoicesFollowTheSurvivorWhileTheSubmitterStaysWithTheAct() {
    UUID source = member("alias-source");
    UUID target = member("alias-target");
    UUID admin = member("alias-admin");
    entityManager.flush();
    jdbc.update(
        """
        INSERT INTO blueprint_external_alias
          (id, source_system, external_name, product_key, product_name, created_by, submitted_by)
        VALUES (gen_random_uuid(), 'SCMDB', 'shared', 's', 'Source', ?, ?),
               (gen_random_uuid(), 'SCMDB', 'SHARED', 't', 'Target', ?, ?),
               (gen_random_uuid(), 'SCMDB', 'other', 'u', 'Unique', ?, ?)
        """,
        source.toString(),
        source,
        target.toString(),
        target,
        source.toString(),
        source);

    mergeService.merge(source, target, admin);

    assertThat(
            jdbc.queryForList(
                "SELECT product_key FROM blueprint_external_alias WHERE created_by = ? ORDER BY"
                    + " product_key",
                String.class,
                target.toString()))
        .containsExactly("t", "u");
    assertThat(
            jdbc.queryForList(
                "SELECT product_key FROM blueprint_external_alias WHERE submitted_by = ?",
                String.class,
                source))
        .containsExactly("u");
  }

  @Test
  void merging_anAccountThatOwnsNothing_writesTheAuditRowWithZeroRows() {
    tag = UUID.randomUUID().toString().substring(0, 8);
    UUID source = member("merge-src-" + tag);
    UUID target = member("merge-tgt-" + tag);
    UUID admin = member("merge-adm-" + tag);
    entityManager.flush();

    mergeService.merge(source, target, admin);
    entityManager.flush();

    assertThat(
            jdbc.queryForList(
                "SELECT details FROM audit_event WHERE event_type = 'USER_MERGED'"
                    + " AND target_user_id = ?",
                String.class,
                target))
        .containsExactly("fromUser=" + source + " rows=0");
  }

  @Test
  void merging_keepsTheMovingOrdersClientKey_whereTheTargetsKeyNamesAGoneOrder() {
    tag = UUID.randomUUID().toString().substring(0, 8);
    UUID source = member("merge-src-" + tag);
    UUID target = member("merge-tgt-" + tag);
    UUID admin = member("merge-adm-" + tag);
    fixtures();
    UUID order = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO refinery_order (id, version, created_at, updated_at, owner_id, location_id,"
            + " last_changed_at) VALUES (?, 0, now(), now(), ?, ?, now())",
        order,
        source,
        location);
    UUID moving = UUID.randomUUID();
    UUID dead = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO exchange_refinery_order_link (id, user_id, client_id, client_key,"
            + " refinery_order_id) VALUES (?, ?, 'merge-client', 'k', ?), (?, ?, 'merge-client',"
            + " 'k', ?)",
        moving,
        source,
        order,
        dead,
        target,
        UUID.randomUUID());
    entityManager.flush();

    mergeService.merge(source, target, admin);
    entityManager.flush();
    entityManager.clear();

    assertThat(
            jdbc.queryForList(
                "SELECT id FROM exchange_refinery_order_link WHERE user_id = ? AND client_key = 'k'"
                    + " AND retired_at IS NULL",
                UUID.class,
                target))
        .containsExactly(moving);
    assertThat(
            jdbc.queryForObject(
                "SELECT retired_at IS NOT NULL FROM exchange_refinery_order_link WHERE id = ?",
                Boolean.class,
                dead))
        .isTrue();
  }

  @Test
  void merging_twoLedgers_isRefusedBeforeAnythingMoves() {
    tag = UUID.randomUUID().toString().substring(0, 8);
    UUID source = member("merge-src-" + tag);
    UUID target = member("merge-tgt-" + tag);
    UUID admin = member("merge-adm-" + tag);
    jdbc.update(
        "INSERT INTO bank_holder (id, user_id, handle) VALUES (?, ?, ?)",
        UUID.randomUUID(),
        source,
        "holder-s-" + tag);
    jdbc.update(
        "INSERT INTO bank_holder (id, user_id, handle) VALUES (?, ?, ?)",
        UUID.randomUUID(),
        target,
        "holder-t-" + tag);
    jdbc.update(
        "INSERT INTO notification (id, recipient_user_id, type) VALUES (?, ?, 'JOB_ORDER_CREATED')",
        UUID.randomUUID(),
        source);
    entityManager.flush();

    assertThatThrownBy(() -> mergeService.merge(source, target, admin))
        .isInstanceOf(BusinessConflictException.class)
        .hasMessage("error.account_merge.two_bank_ledgers");

    assertThat(count(Followed.NOTIFICATION_RECIPIENT, source)).isEqualTo(1);
    assertThat(count(Followed.NOTIFICATION_RECIPIENT, target)).isZero();
    assertThat(count(Followed.BANK_HOLDER, source)).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM audit_event WHERE event_type = 'USER_MERGED'"
                    + " AND target_user_id = ?",
                Integer.class,
                target))
        .isZero();
  }

  private String expectedDetails(UUID source, Map<Followed, Integer> sourceBefore) {
    StringBuilder details = new StringBuilder("fromUser=" + source + " rows=40");
    for (Followed column : Followed.values()) {
      details.append(' ').append(column.label).append('=').append(column.moved);
      int dropped = sourceBefore.get(column) - column.moved;
      if (dropped > 0) {
        details.append(' ').append(column.label).append(".dropped=").append(dropped);
      }
    }
    return details.toString();
  }

  private Map<Followed, Integer> counts(UUID user) {
    Map<Followed, Integer> counts = new EnumMap<>(Followed.class);
    for (Followed column : Followed.values()) {
      counts.put(column, count(column, user));
    }
    return counts;
  }

  private int count(Followed column, UUID user) {
    Integer rows = jdbc.queryForObject(column.countQuery, Integer.class, user);
    return rows == null ? 0 : rows;
  }

  private int auditRowsActedBy(UUID user) {
    Integer rows =
        jdbc.queryForObject(
            "SELECT count(*) FROM audit_event WHERE actor_user_id = ?", Integer.class, user);
    return rows == null ? 0 : rows;
  }

  private String text(ActReference reference, UUID id) {
    return jdbc.queryForObject(reference.query, String.class, id);
  }

  private UUID member(String username) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(username);
    user.setRank(1);
    user.setInKeycloak(false);
    return userRepository.saveAndFlush(user).getId();
  }

  private void fixtures() {
    Location place = new Location();
    place.setName("Merge Hub " + tag);
    location = locationRepository.save(TestPlaces.onOwnObject(place, jdbc)).getId();
    Material ore = new Material();
    ore.setName("Merge Ore " + tag);
    ore.setType(MaterialType.RAW);
    ore.setQuantityType(QuantityType.SCU);
    material = materialRepository.save(ore).getId();
    Manufacturer manufacturer = new Manufacturer();
    manufacturer.setName("Merge Works " + tag);
    manufacturer.setAbbreviation("MW" + tag.substring(0, 3));
    manufacturerRepository.save(manufacturer);
    ShipType hull = new ShipType();
    hull.setName("Merge Hull " + tag);
    hull.setManufacturer(manufacturer);
    shipType = shipTypeRepository.save(hull).getId();
    SpecialCommand sk = new SpecialCommand();
    sk.setName("Merge-SK-" + tag);
    sk.setShorthand("M" + tag);
    withinProfit(sk, persistedProfitArea(orgUnitRepository));
    skUnit = specialCommandRepository.save(sk).getId();
    rule = jdbc.queryForObject("SELECT id FROM notification_rule LIMIT 1", UUID.class);
    exchangeClient = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO exchange_client (id, client_id, display_name, status, created_at)"
            + " VALUES (?, ?, ?, 'ACTIVE', now())",
        exchangeClient,
        "merge-" + tag,
        "Merge Client " + tag);
    entityManager.flush();
  }

  private UUID orgUnitWithGrandAdmiral(String name, UUID admiral) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO org_unit (id, kind, name, shorthand, active,"
            + " is_profit_eligible, grand_admiral_user_id)"
            + " VALUES (?, 'ORGANISATIONSLEITUNG', ?, ?, TRUE, FALSE, ?)",
        id,
        name,
        "G" + id.toString().substring(0, 6),
        admiral);
    return id;
  }

  private void seedSource(UUID source, UUID target, UUID bystander) {
    orgUnitWithGrandAdmiral("Merge-OL2-" + tag, source);

    inventoryItem(source);
    inventoryItem(source);
    ship(source, "S1");
    ship(source, "S2");
    refineryOrder(source);
    refineryOrder(source);
    personalItem(source);
    blueprint(source, "shared-" + tag);
    blueprint(source, "own-" + tag);
    membership(source, Squadron.IRIDIUM_ID, "SQUADRON");
    membership(source, skUnit, "SPECIAL_COMMAND");

    UUID m1 = mission("M1", source, null);
    UUID m2 = mission("M2", bystander, source);
    ownership(m1, source);
    unit(m1, source);
    manager(m1, source);
    manager(m1, target);
    manager(m2, source);
    participant(m1, source);
    participant(m1, target);
    participant(m2, source);

    UUID j1 = jobOrder();
    UUID j2 = jobOrder();
    assignee(j1, source);
    assignee(j1, target);
    assignee(j2, source);

    offer(source);
    request(source);
    UUID o1 = offer(bystander);
    UUID o2 = offer(bystander);
    interest(Interest.OFFER, o1, source);
    interest(Interest.OFFER, o1, target);
    interest(Interest.OFFER, o2, source);
    UUID r1 = request(bystander);
    UUID r2 = request(bystander);
    interest(Interest.REQUEST, r1, source);
    interest(Interest.REQUEST, r1, target);
    interest(Interest.REQUEST, r2, source);

    UUID a1 = bankAccount("A1");
    UUID a2 = bankAccount("A2");
    accountGrant(source, a1, bystander);
    accountGrant(target, a1, bystander);
    accountGrant(source, a2, bystander);
    viewGrant(a1, source);
    viewGrant(a1, target);
    viewGrant(a2, source);
    approvalLimit(a1, source);
    approvalLimit(a1, target);
    approvalLimit(a2, source);
    bankHolder(source);

    notification(source);
    notification(source);
    selector(source);
    mute(source, "TYPE_X");
    mute(source, "TYPE_Y");
    mute(target, "TYPE_X");

    installation(source, "a");
    installation(source, "b");
    shipLink(source, "ext1", shipOf(source, "S1"));
    shipLink(source, "ext2", shipOf(source, "S2"));

    role(source, Roles.KRT_MEMBER);
    role(source, Roles.ADMIN);
  }

  private void seedTarget(UUID target) {
    blueprint(target, "shared-" + tag);
    membership(target, Squadron.IRIDIUM_ID, "SQUADRON");
    installation(target, "a");
    shipLink(target, "ext1", ship(target, "T1"));
    role(target, Roles.KRT_MEMBER);
  }

  private void seedBystander(UUID by) {
    inventoryItem(by);
    ship(by, "B1");
    refineryOrder(by);
    personalItem(by);
    blueprint(by, "shared-" + tag);
    membership(by, Squadron.IRIDIUM_ID, "SQUADRON");
    orgUnitWithGrandAdmiral("Merge-OL3-" + tag, by);
    UUID m3 = mission("M3", by, by);
    ownership(m3, by);
    unit(m3, by);
    manager(m3, by);
    participant(m3, by);
    assignee(jobOrder(), by);
    offer(by);
    request(by);
    bankHolder(by);
    UUID a3 = bankAccount("A3");
    accountGrant(by, a3, by);
    viewGrant(a3, by);
    approvalLimit(a3, by);
    notification(by);
    selector(by);
    mute(by, "TYPE_X");
    installation(by, "a");
    role(by, Roles.KRT_MEMBER);
  }

  private void role(UUID user, String code) {
    jdbc.update(
        "INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM role WHERE code = ?",
        user,
        code);
  }

  private long rolesVersion(UUID user) {
    Long version =
        jdbc.queryForObject("SELECT roles_version FROM app_user WHERE id = ?", Long.class, user);
    return version == null ? 0L : version;
  }

  private void inventoryItem(UUID user) {
    jdbc.update(
        "INSERT INTO inventory_item (id, version, created_at, updated_at, user_id, material_id,"
            + " location_id, quality, amount) VALUES (?, 0, now(), now(), ?, ?, ?, 500, 10)",
        UUID.randomUUID(),
        user,
        material,
        location);
  }

  private UUID ship(UUID owner, String name) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship (id, version, created_at, updated_at, name, ship_type_id, insurance,"
            + " owner_id) VALUES (?, 0, now(), now(), ?, ?, 'LTI', ?)",
        id,
        name + "-" + tag,
        shipType,
        owner);
    return id;
  }

  private UUID shipOf(UUID owner, String name) {
    return jdbc.queryForObject(
        "SELECT id FROM ship WHERE owner_id = ? AND name = ?", UUID.class, owner, name + "-" + tag);
  }

  private void refineryOrder(UUID owner) {
    jdbc.update(
        "INSERT INTO refinery_order (id, version, created_at, updated_at, owner_id, location_id,"
            + " last_changed_at) VALUES (?, 0, now(), now(), ?, ?, now())",
        UUID.randomUUID(),
        owner,
        location);
  }

  private void personalItem(UUID owner) {
    jdbc.update(
        "INSERT INTO personal_inventory_item (id, version, created_at, updated_at, owner_user_id,"
            + " name, location_name_snapshot, quantity)"
            + " VALUES (?, 0, now(), now(), ?, ?, 'Area18', 1)",
        UUID.randomUUID(),
        owner,
        "Item " + tag);
  }

  private void blueprint(UUID owner, String productKey) {
    jdbc.update(
        "INSERT INTO personal_blueprint (id, owner_user_id, product_key, product_name)"
            + " VALUES (?, ?, ?, ?)",
        UUID.randomUUID(),
        owner,
        productKey,
        productKey);
  }

  private void membership(UUID user, UUID orgUnit, String kind) {
    jdbc.update(
        "INSERT INTO org_unit_membership (user_id, org_unit_id, kind) VALUES (?, ?, ?)",
        user,
        orgUnit,
        kind);
  }

  private UUID mission(String name, UUID owner, UUID partyLead) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO mission (id, name, version, owner_id, party_lead_user_id)"
            + " VALUES (?, ?, 0, ?, ?)",
        id,
        name + "-" + tag,
        owner,
        partyLead);
    return id;
  }

  private void ownership(UUID mission, UUID owner) {
    jdbc.update(
        "INSERT INTO mission_ownership (id, version, mission_id, owner_id) VALUES (?, 0, ?, ?)",
        UUID.randomUUID(),
        mission,
        owner);
  }

  private void unit(UUID mission, UUID responsible) {
    jdbc.update(
        "INSERT INTO mission_unit (id, version, mission_id, name, responsible_user_id)"
            + " VALUES (?, 0, ?, ?, ?)",
        UUID.randomUUID(),
        mission,
        "Unit " + tag,
        responsible);
  }

  private void manager(UUID mission, UUID user) {
    jdbc.update("INSERT INTO mission_managers (mission_id, user_id) VALUES (?, ?)", mission, user);
  }

  private void participant(UUID mission, UUID user) {
    jdbc.update(
        "INSERT INTO mission_participant (id, version, mission_id, user_id) VALUES (?, 0, ?, ?)",
        UUID.randomUUID(),
        mission,
        user);
  }

  private UUID jobOrder() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO job_order (id, created_at, updated_at, version, requesting_org_unit_id,"
            + " responsible_org_unit_id) VALUES (?, now(), now(), 0, ?, ?)",
        id,
        Squadron.IRIDIUM_ID,
        Squadron.IRIDIUM_ID);
    return id;
  }

  private void assignee(UUID order, UUID user) {
    jdbc.update(
        "INSERT INTO job_order_assignees (id, job_order_id, user_id) VALUES (?, ?, ?)",
        UUID.randomUUID(),
        order,
        user);
  }

  private UUID offer(UUID owner) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO material_exchange_offer (id, owner_id, status, released_at, created_at,"
            + " updated_at, offer_kind, item_product_key, item_name, item_quantity)"
            + " VALUES (?, ?, 'ACTIVE', now(), now(), now(), 'ITEM', ?, 'Probe', 1)",
        id,
        owner,
        "k-" + id);
    return id;
  }

  private UUID request(UUID owner) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO material_exchange_request (id, request_kind, item_product_key, item_name,"
            + " item_quantity, owner_id, status, posted_at, version, created_at, updated_at)"
            + " VALUES (?, 'ITEM', ?, 'Probe', 2, ?, 'ACTIVE', now(), 0, now(), now())",
        id,
        "k-" + id,
        owner);
    return id;
  }

  private void interest(Interest kind, UUID parent, UUID user) {
    jdbc.update(kind.insert, UUID.randomUUID(), parent, user);
  }

  private UUID bankAccount(String name) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO bank_account (id, account_no, name, type) VALUES (?, ?, ?, 'SPECIAL')",
        id,
        "M" + ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999),
        name + " " + tag);
    return id;
  }

  private void accountGrant(UUID user, UUID account, UUID grantedBy) {
    jdbc.update(
        "INSERT INTO bank_account_grant (user_id, account_id, granted_by) VALUES (?, ?, ?)",
        user,
        account,
        grantedBy);
  }

  private void viewGrant(UUID account, UUID user) {
    jdbc.update(
        "INSERT INTO bank_account_view_grant (id, account_id, grantee_kind, grantee_user_id)"
            + " VALUES (?, ?, 'USER', ?)",
        UUID.randomUUID(),
        account,
        user);
  }

  private void approvalLimit(UUID account, UUID user) {
    jdbc.update(
        "INSERT INTO bank_account_approval_limit (id, account_id, grantee_kind, grantee_user_id,"
            + " limit_amount) VALUES (?, ?, 'USER', ?, 100)",
        UUID.randomUUID(),
        account,
        user);
  }

  private void bankHolder(UUID user) {
    jdbc.update(
        "INSERT INTO bank_holder (id, user_id, handle) VALUES (?, ?, ?)",
        UUID.randomUUID(),
        user,
        "holder-" + user);
  }

  private void notification(UUID user) {
    jdbc.update(
        "INSERT INTO notification (id, recipient_user_id, type) VALUES (?, ?, 'JOB_ORDER_CREATED')",
        UUID.randomUUID(),
        user);
  }

  private void selector(UUID user) {
    jdbc.update(
        "INSERT INTO notification_rule_selector (id, rule_id, kind, user_id)"
            + " VALUES (?, ?, 'SPECIFIC_USER', ?)",
        UUID.randomUUID(),
        rule,
        user);
  }

  private void mute(UUID user, String type) {
    jdbc.update(
        "INSERT INTO notification_mute (id, user_id, notification_type) VALUES (?, ?, ?)",
        UUID.randomUUID(),
        user,
        type);
  }

  private void installation(UUID user, String key) {
    jdbc.update(
        "INSERT INTO exchange_installation (id, exchange_client_id, user_id, key_thumbprint,"
            + " first_seen_at, last_seen_at, created_at) VALUES (?, ?, ?, ?, now(), now(), now())",
        UUID.randomUUID(),
        exchangeClient,
        user,
        key.repeat(43));
  }

  private void shipLink(UUID user, String external, UUID ship) {
    jdbc.update(
        "INSERT INTO exchange_ship_link (id, user_id, client_id, installation_key, external_id,"
            + " ship_id) VALUES (?, ?, 'merge-client', 'inst', ?, ?)",
        UUID.randomUUID(),
        user,
        external,
        ship);
    UUID loadout = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship_loadout (id, ship_id, place, name) VALUES (?, ?, 1, 'Merge')",
        loadout,
        ship);
    jdbc.update(
        "INSERT INTO exchange_loadout_link (id, user_id, client_id, installation_key, external_id,"
            + " loadout_id) VALUES (?, ?, 'merge-client', 'inst', ?, ?)",
        UUID.randomUUID(),
        user,
        external,
        loadout);
    UUID share = UUID.randomUUID();
    String code = share.toString().replace("-", "").substring(0, 10).toUpperCase(Locale.ROOT);
    jdbc.update("INSERT INTO issued_share_code (code) VALUES (?)", code);
    jdbc.update(
        "INSERT INTO share_code (id, code, kind, target_id, owner_id)"
            + " VALUES (?, ?, 'LOADOUT', ?, ?)",
        share,
        code,
        loadout,
        user);
    jdbc.update(
        "INSERT INTO exchange_share_origin (share_id, user_id, client_id, installation_key,"
            + " created_at) VALUES (?, ?, 'merge-client', 'inst', now())",
        share,
        user);
    jdbc.update(
        "INSERT INTO exchange_loadout_take_over (loadout_id, user_id, client_id, idempotency_key,"
            + " created_at) VALUES (?, ?, 'merge-client', ?, now())",
        loadout,
        user,
        external);
    jdbc.update(
        "INSERT INTO exchange_refinery_order_link (id, user_id, client_id, client_key,"
            + " refinery_order_id) VALUES (?, ?, 'merge-client', ?, ?)",
        UUID.randomUUID(),
        user,
        external,
        UUID.randomUUID());
    jdbc.update(
        "INSERT INTO exchange_keyed_write (id, user_id, client_id, idempotency_key, content_hash,"
            + " result) VALUES (?, ?, 'merge-client', ?, 'hash', '{}')",
        UUID.randomUUID(),
        user,
        external);
  }

  private UUID auditEventBy(UUID actor) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO audit_event (id, occurred_at, domain, event_type, actor_user_id,"
            + " actor_handle) VALUES (?, now(), 'INVENTORY', 'INVENTORY_ADDED', ?, 'Probe')",
        id,
        actor);
    return id;
  }

  private UUID bankTransactionBy(UUID initiator) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO bank_transaction (id, type, initiated_by, created_at)"
            + " VALUES (?, 'DEPOSIT', ?, now())",
        id,
        initiator);
    return id;
  }

  /**
   * A followed column in the order the merge reports it: its label in the audit details, the fixed
   * query counting an account's rows in it, and the rows the merge moves.
   */
  @RequiredArgsConstructor
  private enum Followed {
    INVENTORY_ITEM_USER(
        "inventory_item.user_id", "SELECT count(*) FROM inventory_item WHERE user_id = ?", 2),
    SHIP_OWNER("ship.owner_id", "SELECT count(*) FROM ship WHERE owner_id = ?", 2),
    REFINERY_ORDER_OWNER(
        "refinery_order.owner_id", "SELECT count(*) FROM refinery_order WHERE owner_id = ?", 2),
    PERSONAL_INVENTORY_ITEM_OWNER(
        "personal_inventory_item.owner_user_id",
        "SELECT count(*) FROM personal_inventory_item WHERE owner_user_id = ?",
        1),
    PERSONAL_BLUEPRINT_OWNER(
        "personal_blueprint.owner_user_id",
        "SELECT count(*) FROM personal_blueprint WHERE owner_user_id = ?",
        1),
    ORG_UNIT_MEMBERSHIP_USER(
        "org_unit_membership.user_id",
        "SELECT count(*) FROM org_unit_membership WHERE user_id = ?",
        1),
    ORG_UNIT_GRAND_ADMIRAL(
        "org_unit.grand_admiral_user_id",
        "SELECT count(*) FROM org_unit WHERE grand_admiral_user_id = ?",
        1),
    MISSION_OWNER("mission.owner_id", "SELECT count(*) FROM mission WHERE owner_id = ?", 1),
    MISSION_OWNERSHIP_OWNER(
        "mission_ownership.owner_id",
        "SELECT count(*) FROM mission_ownership WHERE owner_id = ?",
        1),
    MISSION_PARTY_LEAD(
        "mission.party_lead_user_id",
        "SELECT count(*) FROM mission WHERE party_lead_user_id = ?",
        1),
    MISSION_UNIT_RESPONSIBLE(
        "mission_unit.responsible_user_id",
        "SELECT count(*) FROM mission_unit WHERE responsible_user_id = ?",
        1),
    MISSION_MANAGER(
        "mission_managers.user_id", "SELECT count(*) FROM mission_managers WHERE user_id = ?", 1),
    MISSION_PARTICIPANT(
        "mission_participant.user_id",
        "SELECT count(*) FROM mission_participant WHERE user_id = ?",
        1),
    JOB_ORDER_ASSIGNEE(
        "job_order_assignees.user_id",
        "SELECT count(*) FROM job_order_assignees WHERE user_id = ?",
        1),
    EXCHANGE_OFFER_OWNER(
        "material_exchange_offer.owner_id",
        "SELECT count(*) FROM material_exchange_offer WHERE owner_id = ?",
        1),
    EXCHANGE_REQUEST_OWNER(
        "material_exchange_request.owner_id",
        "SELECT count(*) FROM material_exchange_request WHERE owner_id = ?",
        1),
    EXCHANGE_OFFER_INTEREST(
        "material_exchange_interest.interested_user_id",
        "SELECT count(*) FROM material_exchange_interest WHERE interested_user_id = ?",
        1),
    EXCHANGE_REQUEST_INTEREST(
        "material_exchange_request_interest.interested_user_id",
        "SELECT count(*) FROM material_exchange_request_interest WHERE interested_user_id = ?",
        1),
    BANK_ACCOUNT_GRANT(
        "bank_account_grant.user_id",
        "SELECT count(*) FROM bank_account_grant WHERE user_id = ?",
        1),
    BANK_ACCOUNT_VIEW_GRANT(
        "bank_account_view_grant.grantee_user_id",
        "SELECT count(*) FROM bank_account_view_grant WHERE grantee_user_id = ?",
        1),
    BANK_ACCOUNT_APPROVAL_LIMIT(
        "bank_account_approval_limit.grantee_user_id",
        "SELECT count(*) FROM bank_account_approval_limit WHERE grantee_user_id = ?",
        1),
    BANK_HOLDER("bank_holder.user_id", "SELECT count(*) FROM bank_holder WHERE user_id = ?", 1),
    NOTIFICATION_RECIPIENT(
        "notification.recipient_user_id",
        "SELECT count(*) FROM notification WHERE recipient_user_id = ?",
        2),
    NOTIFICATION_RULE_SELECTOR(
        "notification_rule_selector.user_id",
        "SELECT count(*) FROM notification_rule_selector WHERE user_id = ?",
        1),
    NOTIFICATION_MUTE(
        "notification_mute.user_id", "SELECT count(*) FROM notification_mute WHERE user_id = ?", 1),
    EXCHANGE_INSTALLATION(
        "exchange_installation.user_id",
        "SELECT count(*) FROM exchange_installation WHERE user_id = ?",
        1),
    EXCHANGE_SHIP_LINK(
        "exchange_ship_link.user_id",
        "SELECT count(*) FROM exchange_ship_link WHERE user_id = ?",
        1),
    EXCHANGE_LOADOUT_LINK(
        "exchange_loadout_link.user_id",
        "SELECT count(*) FROM exchange_loadout_link WHERE user_id = ?",
        1),
    EXCHANGE_SHARE_ORIGIN(
        "exchange_share_origin.user_id",
        "SELECT count(*) FROM exchange_share_origin WHERE user_id = ?",
        2),
    EXCHANGE_LOADOUT_TAKE_OVER(
        "exchange_loadout_take_over.user_id",
        "SELECT count(*) FROM exchange_loadout_take_over WHERE user_id = ?",
        1),
    EXCHANGE_REFINERY_ORDER_LINK(
        "exchange_refinery_order_link.user_id",
        "SELECT count(*) FROM exchange_refinery_order_link WHERE user_id = ?",
        1),
    EXCHANGE_KEYED_WRITE(
        "exchange_keyed_write.user_id",
        "SELECT count(*) FROM exchange_keyed_write WHERE user_id = ?",
        1),
    USER_ROLE("user_roles.user_id", "SELECT count(*) FROM user_roles WHERE user_id = ?", 1),
    SHARE_CODE("share_code.owner_id", "SELECT count(*) FROM share_code WHERE owner_id = ?", 2);

    /** The column as the merge's audit details name it, {@code table.column}. */
    private final String label;

    /** The query counting the rows of the account whose id it binds. */
    private final String countQuery;

    /** The rows the merge moves from the source. */
    private final int moved;
  }

  /** A column that records an act of the source and stays, read as text by row id. */
  @RequiredArgsConstructor
  private enum ActReference {
    AUDIT_ACTOR("SELECT actor_user_id::text FROM audit_event WHERE id = ?"),
    TRANSACTION_INITIATOR("SELECT initiated_by::text FROM bank_transaction WHERE id = ?"),
    ACCOUNT_APPROVER("SELECT approved_by_id::text FROM app_user WHERE id = ?");

    /** The query selecting the column of the row whose id it binds. */
    private final String query;
  }

  /** An exchange interest table, each written through a fixed insert. */
  @RequiredArgsConstructor
  private enum Interest {
    OFFER(
        "INSERT INTO material_exchange_interest (id, offer_id, interested_user_id, version,"
            + " created_at, updated_at) VALUES (?, ?, ?, 0, now(), now())"),
    REQUEST(
        "INSERT INTO material_exchange_request_interest (id, request_id, interested_user_id,"
            + " version, created_at, updated_at) VALUES (?, ?, ?, 0, now(), now())");

    /** The insert binding id, the offer or request, and the interested account. */
    private final String insert;
  }
}
