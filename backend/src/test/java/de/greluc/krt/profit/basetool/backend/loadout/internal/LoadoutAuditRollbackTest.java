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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.SHIELD;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCopyRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** A loadout write whose audit row fails is rolled back as a whole (REQ-LOADOUT-045). */
@SpringBootTest
class LoadoutAuditRollbackTest {

  private static final String FAILURE = "audit row";
  private static final String LOADOUTS_OF_SHIP = "SELECT id FROM ship_loadout WHERE ship_id = ?";

  @Autowired private ApplicationContext context;
  @Autowired private LoadoutCommandService commands;
  @Autowired private LoadoutShareService shares;
  @Autowired private LoadoutShareReportService reporting;
  @Autowired private SharingBanAdministration banning;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;

  /** Removes the member, the ship type and the parts with everything that refers to them. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private UUID member;
  private UUID banned;
  private UUID ship;
  private UUID shared;
  private UUID plain;
  private ReportedValue reported;

  @BeforeEach
  void seed() {
    HangarFixtures hangar =
        HangarFixtures.of(context)
            .withTag("AuditRollback" + UUID.randomUUID())
            .withCommitted(committed);
    EquipmentFixtures parts = new EquipmentFixtures(context, hangar);
    parts.recordIn(committed);
    User owner = hangar.user("member");
    member = owner.getId();
    ship = hangar.ship(owner, parts.type).getId();
    shared = commands.create(member, ship, new LoadoutCreateRequest("Shared", null)).id();
    plain = commands.create(member, ship, new LoadoutCreateRequest("Plain", null)).id();
    String code = shares.share(member, shared).code();
    commands.changeActive(member, ship, new ActiveLoadoutRequest(shared, 0L));
    banned = hangar.user("banned").getId();
    reporting.report(banned, new LoadoutShareReportRequest(code, null));
    banning.set(banned);
    reported = new ReportedValue(parts.type.getId(), LoadoutValueKind.ALPHA, "4.4.0-live.1", 1);
    jdbc.update(
        """
        INSERT INTO loadout_value_report
            (id, ship_type_id, ship_type_name, value_kind, build_version, formula_version,
             calculated, shown, setup, reporter_id, reported_at)
        VALUES (?, ?, 'Gladius', ?, ?, ?, 24, 30, '{"parts": [], "assignments": {}}', ?, now())
        """,
        UUID.randomUUID(),
        reported.shipTypeId(),
        reported.value().name(),
        reported.buildVersion(),
        reported.formulaVersion(),
        banned);
  }

  /** The writes of a member and an administrator that leave a row of the area. */
  private enum Write {
    CREATE,
    COPY,
    LABEL,
    EQUIPMENT,
    ACTIVE,
    DELETE,
    SHARE,
    SHARE_END,
    SHARE_END_BY_ADMIN,
    SHARE_REPORTS_CLOSED,
    VALUE_REPORTS_CLOSED,
    BAN,
    BAN_LIFTED
  }

  @ParameterizedTest
  @EnumSource
  void aWriteWhoseAuditRowFails_changesNothing(Write write) {
    AuditRecorder failing = mock(AuditRecorder.class);
    doThrow(new IllegalStateException(FAILURE))
        .when(failing)
        .record(any(), any(), any(), any(), any());
    List<List<String>> before = stored();

    // A bean of the same name in the child context hides the parent's.
    try (GenericApplicationContext child = new GenericApplicationContext(context)) {
      child.registerBean("auditService", AuditRecorder.class, () -> failing);
      child.registerBean("loadoutService", LoadoutService.class);
      child.registerBean("activeLoadoutService", ActiveLoadoutService.class);
      child.registerBean("loadoutEquipmentWriter", LoadoutEquipmentWriter.class);
      child.registerBean("loadoutEquipmentService", LoadoutEquipmentService.class);
      child.registerBean("loadoutShareService", LoadoutShareService.class);
      child.registerBean("loadoutShareModeration", LoadoutShareModeration.class);
      child.registerBean("loadoutValueModeration", LoadoutValueModeration.class);
      child.registerBean("sharingBanAdministration", SharingBanAdministration.class);
      child.refresh();
      assertThatThrownBy(() -> transactions.executeWithoutResult(_ -> perform(write, child)))
          .isInstanceOf(IllegalStateException.class)
          .hasMessage(FAILURE);
    }

    assertThat(stored()).isEqualTo(before);
  }

  private void perform(Write write, ApplicationContext failing) {
    LoadoutService loadouts = failing.getBean(LoadoutService.class);
    switch (write) {
      case CREATE -> loadouts.create(member, ship, new LoadoutCreateRequest("New", null));
      case COPY ->
          loadouts.copy(member, shared, new LoadoutCopyRequest("Copy"), NotesAccess.GRANTED);
      case LABEL ->
          loadouts.changeLabel(member, shared, new LoadoutLabelRequest("Renamed", null, 0L));
      case EQUIPMENT ->
          failing
              .getBean(LoadoutEquipmentService.class)
              .save(
                  member,
                  shared,
                  new LoadoutEquipmentRequest(0L, List.of(entry(SHIELD, null)), null, List.of()));
      case ACTIVE ->
          failing
              .getBean(ActiveLoadoutService.class)
              .change(member, ship, new ActiveLoadoutRequest(plain, 1L));
      case DELETE -> loadouts.delete(member, shared, null);
      case SHARE -> failing.getBean(LoadoutShareService.class).share(member, plain);
      case SHARE_END -> failing.getBean(LoadoutShareService.class).end(member, shared);
      case SHARE_END_BY_ADMIN -> failing.getBean(LoadoutShareModeration.class).endShare(shared);
      case SHARE_REPORTS_CLOSED ->
          failing
              .getBean(LoadoutShareModeration.class)
              .close(shared, new LoadoutReportsCloseRequest(LoadoutReportOutcome.REJECTED, 1));
      case VALUE_REPORTS_CLOSED ->
          failing
              .getBean(LoadoutValueModeration.class)
              .close(new ValueReportsCloseRequest(reported, LoadoutReportOutcome.REJECTED, 1));
      case BAN -> failing.getBean(SharingBanAdministration.class).set(member);
      case BAN_LIFTED -> failing.getBean(SharingBanAdministration.class).lift(banned);
    }
  }

  private List<List<String>> stored() {
    return List.of(
        rows("SELECT r::text FROM ship_loadout r WHERE ship_id = ? ORDER BY 1", ship),
        rows(
            "SELECT r::text FROM ship_loadout_entry r WHERE loadout_id IN ("
                + LOADOUTS_OF_SHIP
                + ") ORDER BY 1",
            ship),
        rows("SELECT r::text FROM ship_active_loadout r WHERE ship_id = ?", ship),
        rows("SELECT r::text FROM share_code r WHERE owner_id = ? ORDER BY 1", member),
        rows("SELECT r::text FROM sharing_ban r WHERE user_id = ?", member),
        rows("SELECT r::text FROM sharing_ban r WHERE user_id = ?", banned),
        rows("SELECT r::text FROM loadout_share_report r WHERE loadout_id = ?", shared),
        rows("SELECT r::text FROM loadout_value_report r WHERE reporter_id = ?", banned),
        rows("SELECT r::text FROM audit_event r WHERE target_user_id = ? ORDER BY 1", member),
        rows("SELECT r::text FROM audit_event r WHERE target_user_id = ? ORDER BY 1", banned));
  }

  private List<String> rows(String query, UUID id) {
    return jdbc.queryForList(query, String.class, id);
  }
}
