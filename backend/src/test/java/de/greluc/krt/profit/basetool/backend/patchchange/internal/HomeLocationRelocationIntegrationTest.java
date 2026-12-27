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

package de.greluc.krt.profit.basetool.backend.patchchange.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.LoanerCommands;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipCommands;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.OwnShipFilter;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.identity.internal.MemberHomeLocationService;
import de.greluc.krt.profit.basetool.backend.inventory.api.InventoryItemDto;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryAllocationDimension;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryAllocationWriteDto;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItemNoteUpdateRequest;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItemService;
import de.greluc.krt.profit.basetool.backend.kernel.AppException;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.CoreProblemCode;
import de.greluc.krt.profit.basetool.backend.livesync.api.LivesyncMetricNames;
import de.greluc.krt.profit.basetool.backend.patchchange.api.HomeLocationChoiceRefusedException;
import de.greluc.krt.profit.basetool.backend.patchchange.api.HomeLocationChoiceRefusedException.Reason;
import de.greluc.krt.profit.basetool.backend.patchchange.api.MemberRelocationState;
import de.greluc.krt.profit.basetool.backend.patchchange.api.PatchChangeMetricNames;
import de.greluc.krt.profit.basetool.backend.patchchange.api.PatchKind;
import de.greluc.krt.profit.basetool.backend.patchchange.api.RelocationPendingException;
import de.greluc.krt.profit.basetool.backend.platform.api.SubjectAuthentication;
import de.greluc.krt.profit.basetool.backend.support.ShipColumn;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Runs a home-location phase against PostgreSQL (REQ-PATCH-021…027): who is asked, the choice and
 * its once-only, in-place relocation, the lock on the web and the exchange, the end of a phase and
 * its supersession.
 *
 * <p>Its live times lie in 2000, before every other test's rows; the rows and ships it moves have
 * creation times set in 1999. Every patch change is removed afterwards, as in {@link
 * PatchChangeTriggerIntegrationTest}.
 */
@SpringBootTest
class HomeLocationRelocationIntegrationTest {

  private static final Instant LIVE_AT = Instant.parse("2000-01-01T00:00:00Z");
  private static final Instant LATER_LIVE_AT = Instant.parse("2000-06-01T00:00:00Z");
  private static final Instant BEFORE = Instant.parse("1999-06-01T00:00:00Z");

  /** The frontend's socket read timeout. */
  private static final Duration PAGE_GIVES_UP = Duration.ofSeconds(3);

  @Autowired private PatchChangeTrigger trigger;
  @Autowired private PatchChangeHistory history;
  @Autowired private HomeLocationPhases phases;
  @Autowired private HomeLocationPrompts prompts;
  @Autowired private MemberRelocations relocations;
  @Autowired private HomeLocationPhaseEnd phaseEnd;
  @Autowired private InventoryItemService inventory;
  @Autowired private HangarService hangar;
  @Autowired private LoanerCommands loanerCommands;
  @Autowired private ShipCommands shipCommands;
  @Autowired private UserRepository userRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private RelocationLocks locks;
  @Autowired private PatchChangeRepository patchChanges;
  @Autowired private MemberHomeLocationService preferences;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private PatchChangeBusinessGauges gauges;
  @Autowired private MeterRegistry meterRegistry;

  private final List<UUID> locations = new ArrayList<>();
  private final List<UUID> missions = new ArrayList<>();
  private UUID admin;
  private UUID member;
  private UUID newcomer;
  private UUID logistician;
  private UUID home;
  private UUID port;
  private UUID station;
  private UUID material;
  private UUID squadron;
  private UUID shipType;

  @BeforeEach
  void setUp() {
    admin = persistUser("reloc-admin-", null);
    member = persistUser("reloc-member-", BEFORE);
    newcomer = persistUser("reloc-newcomer-", null);
    logistician = persistUser("reloc-logistician-", null);
    home = location("Reloc home ", true);
    port = location("Reloc port ", false);
    station = location("Reloc station ", false);
    material = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO material (id, version, name, type, quantity_type, is_manual_raw_material,
                              is_job_order, is_visible, source_systems)
        VALUES (?, 0, ?, 'NO_REFINE', 'SCU', false, false, true, 'UEX_ONLY')
        """,
        material,
        "Reloc ore " + material);
    squadron = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO org_unit (id, kind, name, shorthand, active, is_profit_eligible,"
            + " parent_org_unit_id) VALUES (?, 'SQUADRON', ?, ?, TRUE, FALSE, NULL)",
        squadron,
        "Reloc squadron " + squadron,
        "R" + squadron.toString().substring(0, 8));
    ShipType type = new ShipType();
    type.setName("Reloc hull " + UUID.randomUUID());
    shipType = shipTypeRepository.saveAndFlush(type).getId();
    authenticate(admin, true);
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
    jdbc.update("DELETE FROM patch_change");
    for (UUID mission : missions) {
      jdbc.update("DELETE FROM inventory_item_mission_allocation WHERE mission_id = ?", mission);
      jdbc.update("DELETE FROM mission WHERE id = ?", mission);
    }
    List<UUID> users = List.of(admin, member, newcomer, logistician);
    for (UUID user : users) {
      jdbc.update("DELETE FROM inventory_item WHERE user_id = ?", user);
      jdbc.update("DELETE FROM ship WHERE owner_id = ?", user);
    }
    for (UUID user : users) {
      jdbc.update("DELETE FROM app_user WHERE id = ?", user);
    }
    jdbc.update("DELETE FROM ship_type WHERE id = ?", shipType);
    jdbc.update("DELETE FROM org_unit WHERE id = ?", squadron);
    jdbc.update("DELETE FROM material WHERE id = ?", material);
    for (UUID location : locations) {
      TestPlaces.deleteLocation(jdbc, location);
    }
  }

  @Test
  void theChoiceMovesWhatTheMemberHeldBeforeTheLiveTimeOnceAndInPlace() {
    UUID own = row(port, false, null, BEFORE);
    UUID pooled = row(port, false, squadron, BEFORE);
    UUID elsewhere = row(station, true, null, BEFORE);
    UUID atHome = row(home, true, null, BEFORE);
    UUID later = row(port, true, null, null);
    jdbc.update("UPDATE inventory_item SET created_at = now() WHERE id = ?", later);
    UUID shipAtPort = ship(port, BEFORE);
    UUID shipWithoutPlace = ship(null, BEFORE);
    UUID laterShip = ship(station, Instant.now());
    PatchChangeDto recorded = trigger("0.1", LIVE_AT);

    assertThat(phases.mustChoose(member)).isTrue();
    HomeLocationPromptDto prompt = prompts.promptFor(member);
    assertThat(prompt.state()).isEqualTo(MemberRelocationState.PENDING);
    assertThat(prompt.locations()).extracting(HomeLocationOptionDto::id).contains(home);
    assertThat(prompt.preview())
        .filteredOn(entry -> port.equals(entry.locationId()))
        .singleElement()
        .satisfies(entry -> {
          assertThat(entry.rows()).isEqualTo(2);
          assertThat(entry.ships()).isEqualTo(1);
          assertThat(entry.pools())
              .extracting(HomeLocationPoolRowsDto::orgUnitId)
              .containsExactly(squadron);
        });
    assertThat(prompt.preview())
        .filteredOn(entry -> entry.locationId() == null)
        .singleElement()
        .extracting(HomeLocationPreviewDto::ships)
        .isEqualTo(1L);

    long pendingBefore = phases.countPending();
    authenticate(member, false);
    RelocationResultDto result =
        relocations.relocate(member, recorded.id(), home, RelocationChooser.SELF);

    assertThat(pendingBefore).isPositive();
    assertThat(phases.countPending()).isEqualTo(pendingBefore - 1);

    assertThat(result.rows()).isEqualTo(3);
    assertThat(result.ships()).isEqualTo(2);
    assertThat(locationOf(own)).isEqualTo(home);
    assertThat(locationOf(pooled)).isEqualTo(home);
    assertThat(locationOf(elsewhere)).isEqualTo(home);
    assertThat(locationOf(later)).isEqualTo(port);
    assertThat(versionOf(own)).isEqualTo(1L);
    assertThat(versionOf(atHome)).isZero();
    assertThat(ShipColumn.LOCATION.read(jdbc, shipAtPort)).isEqualTo(home);
    assertThat(ShipColumn.LOCATION.read(jdbc, shipWithoutPlace)).isEqualTo(home);
    assertThat(ShipColumn.LOCATION.read(jdbc, laterShip)).isEqualTo(station);
    assertThat(ShipColumn.VERSION.read(jdbc, shipAtPort)).isEqualTo(1L);
    assertThat(
            jdbc.queryForObject(
                "SELECT chosen_by FROM patch_change_relocation WHERE user_id = ?",
                String.class,
                member))
        .isEqualTo("SELF");
    assertThat(auditCount("PATCH_CHANGE_RELOCATED", member)).isEqualTo(1L);
    assertThat(preferences.homeLocationOf(member).homeLocationId()).isEqualTo(home);
    assertThat(auditCount("HOME_LOCATION_PREFERENCE_SET", member)).isEqualTo(1L);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM exchange_change WHERE user_id = ?"
                    + " AND source_channel = 'patch' AND source_patch_change = ?",
                Long.class,
                member,
                recorded.id()))
        .isPositive();
    assertThat(phases.mustChoose(member)).isFalse();
    HomeLocationPromptDto done = prompts.promptFor(member);
    assertThat(done.state()).isEqualTo(MemberRelocationState.RELOCATED);
    assertThat(done.chosen()).isNotNull().extracting(HomeLocationOptionDto::id).isEqualTo(home);

    assertThatThrownBy(
            () -> relocations.relocate(member, recorded.id(), home, RelocationChooser.SELF))
        .isInstanceOfSatisfying(
            HomeLocationChoiceRefusedException.class,
            refused -> assertThat(refused.getReason()).isEqualTo(Reason.ALREADY_CHOSEN))
        .hasMessage("error.patch_change.already_relocated");
    assertThat(versionOf(own)).isEqualTo(1L);
  }

  @Test
  void anAccountYoungerThanTheLiveTimeIsNotAskedAndCannotChoose() {
    PatchChangeDto recorded = trigger("0.1", LIVE_AT);

    assertThat(phases.mustChoose(newcomer)).isFalse();
    assertThat(prompts.promptFor(newcomer).state()).isEqualTo(MemberRelocationState.NOT_ASKED);
    assertThatThrownBy(
            () -> relocations.relocate(newcomer, recorded.id(), home, RelocationChooser.SELF))
        .isInstanceOfSatisfying(
            HomeLocationChoiceRefusedException.class,
            refused -> assertThat(refused.getReason()).isEqualTo(Reason.NOT_ASKED));
  }

  @Test
  void onlyACuratedHomeLocationCanBeChosen() {
    PatchChangeDto recorded = trigger("0.1", LIVE_AT);

    assertThatThrownBy(
            () -> relocations.relocate(member, recorded.id(), port, RelocationChooser.SELF))
        .isInstanceOfSatisfying(
            HomeLocationChoiceRefusedException.class,
            refused -> assertThat(refused.getReason()).isEqualTo(Reason.NOT_OFFERED))
        .hasMessageContaining("home_location_not_offered");
    assertThat(phases.mustChoose(member)).isTrue();
    assertThat(preferences.homeLocationOf(member).homeLocationId()).isNull();
  }

  @Test
  void theLockRefusesOthersAndTheExchangeButNeitherTheHolderNorAnAdmin() {
    UUID locked = row(port, true, null, BEFORE);
    UUID later = row(port, true, null, null);
    jdbc.update("UPDATE inventory_item SET created_at = now() WHERE id = ?", later);
    UUID lockedShip = ship(port, BEFORE);
    PatchChangeDto recorded = trigger("0.1", LIVE_AT);

    authenticate(logistician, false);
    assertThatThrownBy(() -> note(locked, logistician, true))
        .isInstanceOf(RelocationPendingException.class);
    note(later, logistician, true);

    SecurityContextHolder.getContext().setAuthentication(new Relayed(member));
    assertThatThrownBy(() -> note(locked, member, false))
        .isInstanceOf(RelocationPendingException.class);
    assertThatThrownBy(() -> hangar.deleteShip(member, lockedShip))
        .isInstanceOf(RelocationPendingException.class);

    authenticate(member, false);
    note(locked, member, false);
    authenticate(admin, true);
    note(locked, admin, true);

    relocations.relocate(member, recorded.id(), home, RelocationChooser.ADMIN);
    authenticate(logistician, false);
    note(locked, logistician, true);
    assertThat(
            jdbc.queryForObject(
                "SELECT chosen_by FROM patch_change_relocation WHERE user_id = ?",
                String.class,
                member))
        .isEqualTo("ADMIN");
    assertThat(preferences.homeLocationOf(member).homeLocationId()).isEqualTo(home);
  }

  @Test
  void theLockHoldsALoanerFromBeforeTheLiveTimeForTheExchangeAsItHoldsAShip() {
    UUID lockedLoaner = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship (id, version, ship_type_id, owner_id, location_id, origin, created_at)"
            + " VALUES (?, 0, ?, ?, ?, 'LOANER', ?)",
        lockedLoaner,
        shipType,
        member,
        port,
        Timestamp.from(BEFORE));
    trigger("0.1", LIVE_AT);
    TransactionTemplate transaction = new TransactionTemplate(transactionManager);

    SecurityContextHolder.getContext().setAuthentication(new Relayed(member));
    assertThatThrownBy(() ->
            transaction.executeWithoutResult(
                _ -> loanerCommands.updateLoaner(member, lockedLoaner, station, true, 0L)))
        .isInstanceOf(RelocationPendingException.class);
    assertThatThrownBy(() ->
            transaction.executeWithoutResult(
                _ -> shipCommands.changeShipOrgUnit(member, lockedLoaner, squadron, 0L)))
        .isInstanceOf(RelocationPendingException.class);

    authenticate(member, false);
    transaction.executeWithoutResult(
        _ -> loanerCommands.updateLoaner(member, lockedLoaner, station, true, 0L));
    assertThat(ShipColumn.LOCATION.read(jdbc, lockedLoaner)).isEqualTo(station);
  }

  @Test
  void theLockRefusesAnotherMembersEarmarkEditButNotTheHolders() {
    UUID locked = row(port, false, null, BEFORE);
    UUID mission = mission();
    jdbc.update(
        """
        INSERT INTO inventory_item_mission_allocation (id, inventory_item_id, mission_id, amount,
                                                       version, created_at, updated_at)
        VALUES (?, ?, ?, 1, 0, now(), now())
        """,
        UUID.randomUUID(),
        locked,
        mission);
    trigger("0.1", LIVE_AT);

    authenticate(logistician, false);
    assertThatThrownBy(() -> changeEarmark(locked, mission, 0.5, logistician))
        .isInstanceOf(RelocationPendingException.class);
    assertThatThrownBy(() -> removeEarmark(locked, mission, logistician))
        .isInstanceOf(RelocationPendingException.class);
    assertThat(earmarkOf(locked, mission)).isEqualTo(1.0);

    authenticate(member, false);
    changeEarmark(locked, mission, 0.5, member);
    assertThat(earmarkOf(locked, mission)).isEqualTo(0.5);
  }

  @Test
  void aWriteJudgesTheLockByTheOpenPhaseAndNotByTheRequestsMemo() {
    UUID locked = row(port, true, null, BEFORE);
    UUID lockedShip = ship(port, BEFORE);
    RequestContextHolder.setRequestAttributes(
        new ServletRequestAttributes(new MockHttpServletRequest()));
    try {
      assertThat(phases.open()).isEmpty();
      trigger("0.1", LIVE_AT);

      authenticate(logistician, false);
      assertThatThrownBy(() -> note(locked, logistician, true))
          .isInstanceOf(RelocationPendingException.class);
      SecurityContextHolder.getContext().setAuthentication(new Relayed(member));
      assertThatThrownBy(() -> hangar.deleteShip(member, lockedShip))
          .isInstanceOf(RelocationPendingException.class);
    } finally {
      RequestContextHolder.resetRequestAttributes();
    }
  }

  @Test
  void aWriteThatJudgesTheLockIsRefusedWhileAnotherTransactionHoldsTheHistory()
      throws InterruptedException {
    UUID locked = row(port, true, null, BEFORE);
    UUID later = row(port, true, null, null);
    jdbc.update("UPDATE inventory_item SET created_at = now() WHERE id = ?", later);
    trigger("0.1", LIVE_AT);
    authenticate(logistician, false);

    try (HeldHistory _ = HeldHistory.hold(transactionManager, jdbc)) {
      assertThatThrownBy(() -> note(locked, logistician, true))
          .isInstanceOfSatisfying(
              AppException.class,
              refused ->
                  assertThat(refused.code()).isEqualTo(CoreProblemCode.PESSIMISTIC_LOCK.code()))
          .hasMessage("error.patch_change.history_busy");
    }
    assertThatThrownBy(() -> note(locked, logistician, true))
        .isInstanceOf(RelocationPendingException.class);
    note(later, logistician, true);
  }

  @Test
  void aBoundedLockWaitBehindAHeldHistoryEndsAsAPessimisticLockConflict()
      throws InterruptedException {
    TransactionTemplate waiting = new TransactionTemplate(transactionManager);

    try (HeldHistory _ = HeldHistory.hold(transactionManager, jdbc)) {
      assertThatThrownBy(() ->
              waiting.executeWithoutResult(_ -> {
                patchChanges.boundLockWaits("200ms");
                patchChanges.lockHistory();
              }))
          .isInstanceOf(PessimisticLockingFailureException.class);
    }
  }

  @Test
  void aChoiceBehindAHeldHistory_isRefusedWhileItsPageListens_andMovesNothing()
      throws InterruptedException {
    UUID own = row(port, true, null, BEFORE);
    PatchChangeDto recorded = trigger("0.1", LIVE_AT);
    authenticate(member, false);

    try (HeldHistory _ = HeldHistory.hold(transactionManager, jdbc)) {
      long asked = System.nanoTime();
      assertThatThrownBy(
              () -> relocations.relocate(member, recorded.id(), home, RelocationChooser.SELF))
          .isInstanceOfSatisfying(
              AppException.class,
              refused -> {
                assertThat(refused.status()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(refused.code()).isEqualTo(CoreProblemCode.PESSIMISTIC_LOCK.code());
              })
          .hasMessage("error.patch_change.history_busy");
      assertThat(Duration.ofNanos(System.nanoTime() - asked)).isLessThan(PAGE_GIVES_UP);
    }
    assertThat(locationOf(own)).isEqualTo(port);
    assertThat(phases.mustChoose(member)).isTrue();

    relocations.relocate(member, recorded.id(), home, RelocationChooser.SELF);
    assertThat(locationOf(own)).isEqualTo(home);
  }

  @Test
  void aChoiceForAPhaseThatIsNoLongerTheOpenOneIsRefusedAndMovesNothing() {
    UUID own = row(port, true, null, BEFORE);
    PatchChangeDto first = trigger("0.1", LIVE_AT);
    PatchChangeDto second = trigger("0.2", LATER_LIVE_AT);
    authenticate(member, false);

    assertThatThrownBy(() -> relocations.relocate(member, first.id(), home, RelocationChooser.SELF))
        .isInstanceOfSatisfying(
            HomeLocationChoiceRefusedException.class,
            refused -> assertThat(refused.getReason()).isEqualTo(Reason.PHASE_CHANGED))
        .hasMessage("error.patch_change.phase_changed");
    assertThat(locationOf(own)).isEqualTo(port);
    assertThat(phases.mustChoose(member)).isTrue();

    relocations.relocate(member, second.id(), home, RelocationChooser.SELF);
    assertThat(locationOf(own)).isEqualTo(home);
  }

  @Test
  void theGaugeCountsThePendingMembersOfTheOpenPhaseAndZeroWithoutOne() {
    MeterRegistry registry = new SimpleMeterRegistry();
    gauges.register(registry);
    gauges.sample();
    assertThat(pendingGauge(registry)).isZero();
    PatchChangeDto recorded = trigger("0.1", LIVE_AT);

    gauges.sample();
    long pending = phases.countPending();

    assertThat(pending).isPositive();
    assertThat(pendingGauge(registry)).isEqualTo(pending);
    phaseEnd.end(recorded.id());
    gauges.sample();
    assertThat(pendingGauge(registry)).isZero();
  }

  @Test
  void aRelocationAndAPhaseEndAnnounceTheirRoomsAfterTheCommit() {
    row(port, false, null, BEFORE);
    ship(port, BEFORE);
    PatchChangeDto recorded = trigger("0.1", LIVE_AT);
    double lager = frames("inventory_all");
    double board = frames("materialboard");
    double ownHangar = frames("hangar_own");
    double patchChangeRoom = frames("patch_change");

    authenticate(member, false);
    relocations.relocate(member, recorded.id(), home, RelocationChooser.SELF);

    assertThat(frames("inventory_all")).isGreaterThan(lager);
    assertThat(frames("materialboard")).isGreaterThan(board);
    assertThat(frames("hangar_own")).isGreaterThan(ownHangar);
    assertThat(frames("patch_change")).isGreaterThan(patchChangeRoom);
    double afterRelocation = frames("patch_change");
    authenticate(admin, true);
    phaseEnd.end(recorded.id());
    assertThat(frames("patch_change"))
        .as("a phase end announces the patch-change room")
        .isGreaterThan(afterRelocation);
  }

  @Test
  void anAdminEndsThePhaseEarlyAndTheLockEndsWithIt() {
    UUID locked = row(port, true, null, BEFORE);
    PatchChangeDto recorded = trigger("0.1", LIVE_AT);

    PatchChangeDto ended = phaseEnd.end(recorded.id());

    assertThat(ended.phase()).isNotNull();
    assertThat(ended.phase().state()).isEqualTo(PatchChangePhaseState.ENDED);
    assertThat(ended.version()).isEqualTo(recorded.version());
    assertThat(phases.mustChoose(member)).isFalse();
    assertThat(phases.countPending()).isZero();
    assertThat(prompts.promptFor(member).state()).isEqualTo(MemberRelocationState.PHASE_ENDED);
    assertThat(auditCount("PATCH_CHANGE_PHASE_ENDED", recorded.id())).isEqualTo(1L);
    assertThatThrownBy(() -> phaseEnd.end(recorded.id()))
        .isInstanceOf(BusinessConflictException.class);
    authenticate(logistician, false);
    note(locked, logistician, true);
  }

  @Test
  void aLaterPatchChangeWithThePromptSupersedesTheOpenPhaseAndCarriesTheLockOver() {
    PatchChangeDto first = trigger("0.1", LIVE_AT);
    PatchChangeDto second = trigger("0.2", LATER_LIVE_AT);

    assertThat(history.history())
        .extracting(dto -> dto.phase() == null ? null : dto.phase().state())
        .containsExactly(PatchChangePhaseState.OPEN, PatchChangePhaseState.SUPERSEDED);
    assertThat(phases.open()).map(HomeLocationPhase::id).contains(second.id());
    assertThat(phases.mustChoose(member)).isTrue();
    assertThat(second.counts())
        .filteredOn(count -> count.kind() == PatchCount.MEMBERS_ASKED)
        .singleElement()
        .extracting(PatchCountDto::value)
        .satisfies(value -> assertThat(value).isPositive());
    assertThatThrownBy(() -> phaseEnd.end(first.id()))
        .isInstanceOf(BusinessConflictException.class);
  }

  @Test
  void theMarkerFollowsTheLockOnOtherHoldersRowsAndShips() {
    UUID locked = row(port, false, null, BEFORE);
    UUID later = row(port, false, null, null);
    jdbc.update("UPDATE inventory_item SET created_at = now() WHERE id = ?", later);
    UUID lockedShip = ship(port, BEFORE);
    ship(port, Instant.now());
    PatchChangeDto recorded = trigger("0.1", LIVE_AT);

    assertThat(stackEntries(port))
        .filteredOn(entry -> entry.id().equals(locked))
        .singleElement()
        .satisfies(entry -> {
          assertThat(entry.relocationPending()).isTrue();
          assertThat(entry.relocationLocked()).isFalse();
        });
    assertThat(stackEntries(port))
        .filteredOn(entry -> entry.id().equals(later))
        .singleElement()
        .extracting(InventoryItemDto::relocationPending)
        .isEqualTo(false);
    assertThat(memberShipsPending()).containsExactly(lockedShip);
    authenticate(logistician, false);
    assertThat(locks.refusedAmong(List.of(member))).containsExactly(member);
    authenticate(member, false);
    assertThat(locks.refusedAmong(List.of(member))).isEmpty();

    relocations.relocate(member, recorded.id(), home, RelocationChooser.SELF);

    authenticate(admin, true);
    assertThat(stackEntries(home)).noneMatch(InventoryItemDto::relocationPending);
    assertThat(memberShipsPending()).isEmpty();
    authenticate(logistician, false);
    assertThat(locks.refusedAmong(List.of(member))).isEmpty();
  }

  /**
   * Reads the member's stack of the test's material at a location as an admin sees it.
   *
   * @param location the stack's location
   * @return the stack's rows
   */
  private @NotNull List<InventoryItemDto> stackEntries(@NotNull UUID location) {
    authenticate(admin, true);
    return inventory
        .getAllStackEntries(material, member, location, 500, false, null, PageRequest.of(0, 50))
        .getContent();
  }

  /**
   * Reads which of the member's ships carry the relocation marker.
   *
   * @return the marked ships
   */
  private @NotNull Set<UUID> memberShipsPending() {
    return hangar.relocationPendingShips(
        hangar
            .getMyShipsFiltered(
                member,
                new OwnShipFilter(null, null, null, null, null, null),
                PageRequest.of(0, 50))
            .getContent());
  }

  /**
   * Reads the pending-relocations gauge as last sampled.
   *
   * @param registry the registry the gauge was registered in
   * @return the gauge's value
   */
  private static double pendingGauge(@NotNull MeterRegistry registry) {
    return Objects.requireNonNull(registry.find(PatchChangeMetricNames.RELOCATIONS_PENDING).gauge())
        .value();
  }

  /**
   * Reads how many live-sync frames the backend published for one room class.
   *
   * @param topicClass the room class's metric label
   * @return the count so far
   */
  private double frames(@NotNull String topicClass) {
    Counter counter =
        meterRegistry
            .find(LivesyncMetricNames.LIVESYNC_PUBLISH_ACCEPTED)
            .tag(LivesyncMetricNames.TAG_TOPIC_CLASS, topicClass)
            .counter();
    return counter == null ? 0 : counter.count();
  }

  /**
   * Triggers a rebuild, whose preset asks for a home location.
   *
   * @param label the label
   * @param liveAt the live time
   * @return the recorded patch change
   */
  private @NotNull PatchChangeDto trigger(@NotNull String label, @NotNull Instant liveAt) {
    authenticate(admin, true);
    return trigger.trigger(
        new TriggerPatchChangeRequest(
            label,
            PatchKind.REBUILD,
            liveAt,
            PatchChangeOptions.presetFor(PatchKind.REBUILD),
            label));
  }

  /**
   * Edits a row's note on the web path, which the lock guards like every row write.
   *
   * @param row the row
   * @param caller the calling member
   * @param logisticianOfRow whether the caller acts as the row's logistician
   */
  private void note(@NotNull UUID row, @NotNull UUID caller, boolean logisticianOfRow) {
    Long version =
        jdbc.queryForObject("SELECT version FROM inventory_item WHERE id = ?", Long.class, row);
    inventory.updateNote(
        row,
        new InventoryItemNoteUpdateRequest("Note " + UUID.randomUUID(), version),
        caller,
        logisticianOfRow);
  }

  /**
   * Changes the amount of a row's mission earmark on the web path.
   *
   * @param row the row
   * @param mission the earmarked mission
   * @param amount the new amount
   * @param caller the calling member, acting as the row's logistician unless it holds the row
   */
  private void changeEarmark(
      @NotNull UUID row, @NotNull UUID mission, double amount, @NotNull UUID caller) {
    inventory.changeAllocation(
        row,
        new InventoryAllocationWriteDto(
            InventoryAllocationDimension.MISSION, mission, amount, versionOf(row), null),
        caller,
        !caller.equals(member));
  }

  /**
   * Removes a row's mission earmark on the web path.
   *
   * @param row the row
   * @param mission the earmarked mission
   * @param caller the calling member, acting as the row's logistician unless it holds the row
   */
  private void removeEarmark(@NotNull UUID row, @NotNull UUID mission, @NotNull UUID caller) {
    inventory.removeAllocation(
        row,
        new InventoryAllocationWriteDto(
            InventoryAllocationDimension.MISSION, mission, null, versionOf(row), null),
        caller,
        !caller.equals(member));
  }

  /**
   * Reads the amount of a row's mission earmark.
   *
   * @param row the row
   * @param mission the earmarked mission
   * @return the earmarked amount
   */
  private @Nullable Double earmarkOf(@NotNull UUID row, @NotNull UUID mission) {
    return jdbc.queryForObject(
        "SELECT amount FROM inventory_item_mission_allocation"
            + " WHERE inventory_item_id = ? AND mission_id = ?",
        Double.class,
        row,
        mission);
  }

  /**
   * Inserts a mission a row can be earmarked for.
   *
   * @return its id
   */
  private @NotNull UUID mission() {
    UUID id = UUID.randomUUID();
    jdbc.update("INSERT INTO mission (id, name, version) VALUES (?, 'Reloc op', 0)", id);
    missions.add(id);
    return id;
  }

  /**
   * Reads a stock row's version.
   *
   * @param row the row
   * @return its version
   */
  private @Nullable Long versionOf(@NotNull UUID row) {
    return jdbc.queryForObject("SELECT version FROM inventory_item WHERE id = ?", Long.class, row);
  }

  /**
   * Persists an active member.
   *
   * @param prefix the username's prefix
   * @param createdAt the account's creation time, or {@code null} for now
   * @return the member's id
   */
  private @NotNull UUID persistUser(@NotNull String prefix, @Nullable Instant createdAt) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(prefix + UUID.randomUUID());
    user.setApprovalStatus(ApprovalStatus.ACTIVE);
    user.setInKeycloak(true);
    UUID id = userRepository.saveAndFlush(user).getId();
    if (createdAt != null) {
      jdbc.update("UPDATE app_user SET created_at = ? WHERE id = ?", Timestamp.from(createdAt), id);
    }
    return id;
  }

  /**
   * Inserts a location on a city of its own.
   *
   * @param prefix the name's prefix
   * @param curatedHome whether it is a curated home location
   * @return its id
   */
  private @NotNull UUID location(@NotNull String prefix, boolean curatedHome) {
    UUID id = UUID.randomUUID();
    TestPlaces.insertLocation(jdbc, id, prefix + id);
    jdbc.update("UPDATE location SET is_home_location = ? WHERE id = ?", curatedHome, id);
    locations.add(id);
    return id;
  }

  /**
   * Inserts one of the member's stock rows.
   *
   * @param location the location
   * @param personal whether it is personal stock
   * @param pool the org unit it is held for, or {@code null}
   * @param createdAt its creation time, or {@code null}
   * @return its id
   */
  private @NotNull UUID row(
      @NotNull UUID location, boolean personal, @Nullable UUID pool, @Nullable Instant createdAt) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO inventory_item (id, version, user_id, material_id, location_id, quality,
                                    amount, personal, stolen, owning_org_unit_id, created_at)
        VALUES (?, 0, ?, ?, ?, 500, 1, ?, false, ?, ?)
        """,
        id,
        member,
        material,
        location,
        personal,
        pool,
        createdAt == null ? null : Timestamp.from(createdAt));
    return id;
  }

  /**
   * Inserts one of the member's ships.
   *
   * @param location its location, or {@code null}
   * @param createdAt its creation time
   * @return its id
   */
  private @NotNull UUID ship(@Nullable UUID location, @NotNull Instant createdAt) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship (id, version, name, ship_type_id, owner_id, location_id, insurance,"
            + " created_at) VALUES (?, 0, 'Reloc', ?, ?, ?, 'LTI', ?)",
        id,
        shipType,
        member,
        location,
        Timestamp.from(createdAt));
    return id;
  }

  /**
   * Reads a stock row's location.
   *
   * @param row the row
   * @return its location
   */
  private @Nullable UUID locationOf(@NotNull UUID row) {
    return jdbc.queryForObject(
        "SELECT location_id FROM inventory_item WHERE id = ?", UUID.class, row);
  }

  /**
   * Counts the audit events of a type about a subject.
   *
   * @param type the event type
   * @param subject the subject
   * @return the count
   */
  private long auditCount(@NotNull String type, @NotNull UUID subject) {
    Long count =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM audit_event WHERE event_type = ? AND subject_id = ?",
            Long.class,
            type,
            subject);
    return count == null ? 0 : count;
  }

  /**
   * Signs a member in on the web.
   *
   * @param user the member
   * @param asAdmin whether the member is an admin
   */
  private static void authenticate(@NotNull UUID user, boolean asAdmin) {
    Jwt jwt =
        Jwt.withTokenValue("t")
            .header("alg", "none")
            .subject(user.toString())
            .claim("azp", "basetool-frontend")
            .issuedAt(Instant.now())
            .build();
    Authentication auth =
        new JwtAuthenticationToken(
            jwt,
            asAdmin
                ? List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
                : List.of(new SimpleGrantedAuthority("ROLE_KRT_MEMBER")));
    SecurityContextHolder.getContext().setAuthentication(auth);
  }

  /**
   * Holds the patch-change history's lock exclusively in another transaction, as a trigger does.
   */
  private static final class HeldHistory implements AutoCloseable {

    private static final long WAIT_SECONDS = 30;

    private final CountDownLatch release = new CountDownLatch(1);
    private final Thread holder;

    /**
     * Starts the holding transaction.
     *
     * @param transactionManager opens the transaction on another connection
     * @param jdbc takes the lock in it
     */
    private HeldHistory(
        @NotNull PlatformTransactionManager transactionManager, @NotNull JdbcTemplate jdbc) {
      CountDownLatch held = new CountDownLatch(1);
      holder =
          Thread.ofPlatform()
              .start(() ->
                  new TransactionTemplate(transactionManager)
                      .executeWithoutResult(_ -> {
                        jdbc.queryForObject(
                            "SELECT 1 FROM pg_advisory_xact_lock(?, 0)",
                            Integer.class,
                            PatchChangeRepository.HISTORY_LOCK_SPACE);
                        held.countDown();
                        awaitQuietly(release);
                      }));
      awaitQuietly(held);
    }

    /**
     * Takes the history's lock in another transaction and returns once it holds it.
     *
     * @param transactionManager opens the transaction on another connection
     * @param jdbc takes the lock in it
     * @return the hold, released on close
     */
    private static @NotNull HeldHistory hold(
        @NotNull PlatformTransactionManager transactionManager, @NotNull JdbcTemplate jdbc) {
      return new HeldHistory(transactionManager, jdbc);
    }

    /**
     * Ends the holding transaction and waits for it.
     *
     * @throws InterruptedException when the wait is interrupted
     */
    @Override
    public void close() throws InterruptedException {
      release.countDown();
      holder.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
    }

    /**
     * Waits for a latch, keeping the interrupt flag.
     *
     * @param latch the latch
     */
    private static void awaitQuietly(@NotNull CountDownLatch latch) {
      try {
        assertThat(latch.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
      } catch (InterruptedException _) {
        Thread.currentThread().interrupt();
      }
    }
  }

  /** An exchange client's relayed request on the member's behalf. */
  private static final class Relayed extends AbstractAuthenticationToken
      implements SubjectAuthentication {

    private final UUID member;

    /**
     * Relays for a member.
     *
     * @param member the member
     */
    private Relayed(@NotNull UUID member) {
      super(List.of());
      this.member = member;
      setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
      return "";
    }

    @Override
    public Object getPrincipal() {
      return member.toString();
    }

    @Override
    public @NotNull String subject() {
      return member.toString();
    }

    @Override
    public String externalClient() {
      return "versekit";
    }
  }
}
