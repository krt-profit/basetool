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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.saved;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditEvent;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventRepository;
import de.greluc.krt.profit.basetool.backend.audit.api.TradeRouteAuditEventType;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.privacy.api.DataExportService;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteUserErasure;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.ReopenedRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.StoredRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;

/** The routes a member keeps (REQ-TRADE-080 to REQ-TRADE-083). */
@SpringBootTest
@Transactional
class SavedRouteServiceTest {

  @Autowired private SavedRouteService service;
  @Autowired private SavedRouteRepository routes;
  @Autowired private TradeRouteUserErasure erasure;
  @Autowired private DataExportService export;
  @Autowired private RouteJobs jobs;
  @Autowired private AuditEventRepository audits;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private final RandomRoutes made = new RandomRoutes();
  private HangarFixtures accounts;
  private JobOwner owner;
  private UUID member;

  @BeforeEach
  void seed() {
    accounts = HangarFixtures.of(context).withTag("SavedRoute" + UUID.randomUUID());
    member = accounts.member("one").getId();
    owner = new JobOwner(member, RouteJobChannel.WEB);
  }

  @Test
  void aSavedRouteIsWhatTheJobFound_withoutTheMarksOfTheWorkingState() {
    TradeRoute found = made.route();

    SavedRouteSummary saved = service.save(owner, create(found, " Ore run ", "  "));

    entityManager.flush();
    entityManager.clear();
    SavedRoute stored = routes.findById(saved.id()).orElseThrow();
    RouteContent content = stored.getContent();
    assertThat(stored.getName()).isEqualTo("Ore run");
    assertThat(stored.getNote()).isNull();
    assertThat(content.getRoute()).isEqualTo(found.withMarks(List.of()).withChange(null));
    assertThat(content.getRequest()).isEqualTo(JobsForSaving.REQUEST);
    assertThat(content.getShips()).isEqualTo(JobsForSaving.SHIPS);
    assertThat(content.getDataVersion()).isEqualTo(JobsForSaving.DATA_VERSION);
    assertThat(saved.title()).isEqualTo(found.title());
    assertThat(saved.stops()).isEqualTo(found.stops().size() - 1);
    assertThat(saved.cautiousProfit()).isEqualTo(found.cautious().profit());
    assertThat(saved.cautiousProfitPerHour()).isEqualTo(found.cautious().profitPerHour());
    assertThat(service.list(member)).containsExactly(saved);
  }

  @Test
  void aSavedFilterWithoutACommodityLimitKeepsTheEntireCargo() {
    TradeRoute route = made.route();
    SavedRouteSummary saved = service.save(owner, create(route, "Unlimited", null));
    entityManager.flush();
    entityManager.clear();
    assertThat(
            jdbc.update(
                """
                UPDATE trade_route_saved SET request = request #- '{commodities,maxDistinctCommodities}'
                WHERE id = ? AND request #>> '{commodities,maxDistinctCommodities}' = '3'
                """,
                saved.id()))
        .isOne();

    RouteContent loaded = routes.findById(saved.id()).orElseThrow().getContent();

    assertThat(loaded.getRequest().commodities().maxDistinctCommodities()).isZero();
    assertThat(loaded.getRoute()).isEqualTo(route.withMarks(List.of()).withChange(null));
  }

  @Test
  void aSavedCopyOfAnothersShipTellsNothingOfItsLoadout() {
    RouteShipValues theirs = guessed(DriveEstimate.EMPTY_LOADOUT_SLOT);
    UUID type = JobsForSaving.SHIPS.getFirst().shipTypeId();
    RouteBase source =
        JobsForSaving.ended(
            jobs,
            owner,
            made.route(),
            JobsForSaving.REQUEST.withShips(
                List.of(new RouteShipEntry(type, null, null, null, 0, null, null, theirs))),
            List.of(new RouteJobShip(type, null, 96, theirs, null)));

    SavedRouteSummary saved =
        service.save(owner, new SavedRouteCreateRequest(source, "copy", null, null));

    RouteContent content = service.read(member, saved.id()).content();
    RouteShipValues told = guessed(DriveEstimate.FACTORY_DRIVE_ASSUMED);
    assertThat(content.getShips()).extracting(RouteJobShip::values).containsExactly(told);
    assertThat(content.getRequest().ships())
        .extracting(RouteShipEntry::values)
        .containsExactly(told);
  }

  @Test
  void aSavedCopyWithAChosenDriveNamesTheShipsOwnNeitherToTheMemberNorInTheirExport() {
    UUID type = JobsForSaving.SHIPS.getFirst().shipTypeId();
    UUID chosen = UUID.randomUUID();
    RouteShipDrive theirs = crafted(UUID.randomUUID(), TestDrives.TS_2);
    RouteShipValues brought = new RouteShipValues(96, List.of(), false, theirs);
    RouteShipValues flown =
        brought.withDrive(
            new RouteShipDrive(
                chosen, DriveSource.CHOSEN, false, Set.of(), TestDrives.BEACON, null));
    RouteBase source =
        JobsForSaving.ended(
            jobs,
            owner,
            made.route(),
            JobsForSaving.REQUEST.withShips(
                List.of(new RouteShipEntry(type, null, null, chosen, 0, null, null, brought))),
            List.of(new RouteJobShip(type, null, 96, flown, null)));

    SavedRouteSummary saved =
        service.save(owner, new SavedRouteCreateRequest(source, "copy", null, null));

    RouteContent content = service.read(member, saved.id()).content();
    assertThat(content.getRequest().ships())
        .containsExactly(
            new RouteShipEntry(type, null, null, chosen, 0, null, null, brought.withDrive(null)));
    assertThat(content.getShips()).extracting(RouteJobShip::values).containsExactly(flown);
    assertThat(exportedRoutes())
        .contains(chosen.toString())
        .doesNotContain(String.valueOf(theirs.itemId()));
  }

  @Test
  void theExportMarksNoEstimateWhoseReasonTheShipsConceal() {
    StoredRoute opened = service.read(member, saved("one").id());

    service.refresh(member, opened, snapshot(opened, made.route()));
    assertThat(exportedRoutes()).contains("\"estimated\": true");

    service.refresh(member, opened, snapshot(opened, made.routeWithoutReasons()));
    assertThat(exportedRoutes())
        .contains("\"estimated\": false")
        .doesNotContain("\"estimated\": true");
  }

  private String exportedRoutes() {
    entityManager.flush();
    return export.export(member).sections().stream()
        .filter(section -> section.key().equals("tradeRoutesSaved"))
        .findFirst()
        .orElseThrow()
        .rows()
        .toString();
  }

  private static RouteShipDrive crafted(UUID item, QuantumDrive values) {
    return new RouteShipDrive(item, DriveSource.LOADOUT, true, Set.of(), values, null);
  }

  private static RouteShipValues guessed(DriveEstimate reason) {
    return new RouteShipValues(
        96,
        List.of(),
        false,
        new RouteShipDrive(
            null, DriveSource.FACTORY, false, Set.of(reason), TestDrives.TS_2, null));
  }

  @Test
  void theListIsOrderedByTheLastOpening() {
    UUID first = saved("first").id();
    UUID second = saved("second").id();
    jdbc.update(
        "UPDATE trade_route_saved SET last_opened_at = now() + interval '1 day' WHERE id = ?",
        first);

    assertThat(service.list(member))
        .extracting(SavedRouteSummary::id)
        .containsExactly(first, second);
  }

  @Test
  void theFiftyFirstRouteIsRefusedAndAnotherMembersNot() {
    RouteBase source = JobsForSaving.ended(jobs, owner, made.route());
    for (int number = 0; number < SavedRouteService.MAX_PER_MEMBER; number++) {
      service.save(owner, new SavedRouteCreateRequest(source, "same name", null, null));
    }

    assertThatThrownBy(
            () -> service.save(owner, new SavedRouteCreateRequest(source, "one more", null, null)))
        .isInstanceOfSatisfying(
            TradeRouteProblemException.class,
            refusal -> assertThat(refusal.code()).isEqualTo("TRADE_ROUTE_SAVED_LIMIT_REACHED"));
    assertThat(service.list(member)).hasSize(50);
    JobOwner other = new JobOwner(accounts.member("two").getId(), RouteJobChannel.WEB);
    service.save(
        other,
        new SavedRouteCreateRequest(
            JobsForSaving.ended(jobs, other, made.route()), "theirs", null, null));
  }

  @Test
  void labelAndContentEachHaveACounterOfTheirOwn() {
    SavedRouteSummary seen = saved("before");
    RouteBase newer = JobsForSaving.ended(jobs, owner, made.route());

    SavedRouteSummary renamed = service.changeLabel(member, seen.id(), label("after", seen));
    SavedRouteSummary replaced =
        service.replaceContent(owner, seen.id(), content(newer, seen.contentVersion()));

    assertThat(renamed.labelVersion()).isEqualTo(seen.labelVersion() + 1);
    assertThat(renamed.contentVersion()).isEqualTo(seen.contentVersion());
    assertThat(replaced.labelVersion()).isEqualTo(renamed.labelVersion());
    assertThat(replaced.contentVersion()).isEqualTo(seen.contentVersion() + 1);
    assertThat(replaced.name()).isEqualTo("after");
    assertThat(replaced.lastOpenedAt()).isEqualTo(seen.lastOpenedAt());
  }

  @Test
  void aRefreshReplacesTheSnapshotAndMovesNoCounter() {
    SavedRouteSummary seen = saved("one");
    StoredRoute opened = service.read(member, seen.id());
    TradeRoute today = made.route();

    service.refresh(member, opened, snapshot(opened, today));

    assertThat(service.read(member, seen.id()).content().getRoute())
        .isEqualTo(today.withMarks(List.of()).withChange(null));
    assertThat(service.list(member))
        .singleElement()
        .returns(seen.labelVersion(), SavedRouteSummary::labelVersion)
        .returns(seen.contentVersion(), SavedRouteSummary::contentVersion)
        .returns(today.title(), SavedRouteSummary::title);
  }

  @Test
  void aContentReplacedSinceTheOpeningWinsAgainstItsRefreshAndItsState() {
    SavedRouteSummary seen = saved("one");
    StoredRoute opened = service.read(member, seen.id());
    TradeRoute newer = made.route();
    service.replaceContent(
        owner, seen.id(), content(JobsForSaving.ended(jobs, owner, newer), seen.contentVersion()));

    service.refresh(member, opened, snapshot(opened, made.route()));
    SavedRouteSummary marked =
        service.markOpened(member, opened, ReopenedRoute.State.NOT_COMPUTABLE);

    assertThat(marked.contentVersion()).isEqualTo(seen.contentVersion());
    assertThat(service.list(member))
        .singleElement()
        .returns(newer.title(), SavedRouteSummary::title)
        .returns(ReopenedRoute.State.COMPUTABLE, SavedRouteSummary::lastOpen);
  }

  @Test
  void anOpeningSetsItsTimeAndStateAndMovesNoCounter() {
    SavedRouteSummary seen = saved("one");
    jdbc.update("UPDATE trade_route_saved SET last_opened_at = now() - interval '1 day'");
    entityManager.clear();

    SavedRouteSummary marked =
        service.markOpened(
            member, service.read(member, seen.id()), ReopenedRoute.State.SHIP_AS_TYPE);

    assertThat(marked.lastOpenedAt()).isAfterOrEqualTo(seen.lastOpenedAt());
    assertThat(marked.lastOpen()).isEqualTo(ReopenedRoute.State.SHIP_AS_TYPE);
    assertThat(marked.contentVersion()).isEqualTo(seen.contentVersion());
    assertThat(marked.labelVersion()).isEqualTo(seen.labelVersion());
  }

  @Test
  void theSnapshotIsAsOldAsItsLastReplacement() {
    SavedRouteSummary seen = saved("one");
    Instant old = ageTheSnapshot();

    service.changeLabel(member, seen.id(), label("renamed", seen));
    service.markOpened(member, service.read(member, seen.id()), ReopenedRoute.State.NOT_COMPUTABLE);
    assertThat(snapshotAt()).isEqualTo(old);

    StoredRoute opened = service.read(member, seen.id());
    service.refresh(member, opened, snapshot(opened, made.route()));
    assertThat(snapshotAt()).isAfter(old);

    Instant oldAgain = ageTheSnapshot();
    service.replaceContent(
        owner,
        seen.id(),
        content(JobsForSaving.ended(jobs, owner, made.route()), seen.contentVersion()));
    assertThat(snapshotAt()).isAfter(oldAgain);
  }

  private Instant ageTheSnapshot() {
    entityManager.flush();
    jdbc.update("UPDATE trade_route_saved SET snapshot_at = snapshot_at - interval '1 day'");
    entityManager.clear();
    return snapshotAt();
  }

  private Instant snapshotAt() {
    return service.list(member).getFirst().snapshotAt();
  }

  @Test
  void aRefreshOfADeletedRouteIsDropped() {
    SavedRouteSummary seen = saved("one");
    StoredRoute opened = service.read(member, seen.id());
    service.delete(member, seen.id(), seen.contentVersion());

    service.refresh(member, opened, snapshot(opened, made.route()));

    assertThat(service.list(member)).isEmpty();
  }

  @Test
  void aStaleCounterIsRefusedAndChangesNothing() {
    SavedRouteSummary seen = saved("before");
    RouteBase newer = JobsForSaving.ended(jobs, owner, made.route());
    SavedRouteSummary current =
        service.replaceContent(owner, seen.id(), content(newer, seen.contentVersion()));
    SavedRouteSummary now = service.changeLabel(member, seen.id(), label("after", current));

    isStale(() -> service.changeLabel(member, seen.id(), label("late", seen)));
    isStale(() -> service.replaceContent(owner, seen.id(), content(newer, seen.contentVersion())));
    isStale(() -> service.delete(member, seen.id(), seen.contentVersion()));

    assertThat(service.list(member)).containsExactly(now);
  }

  @Test
  void anotherMembersRouteAnswersLikeAMissingOne() {
    SavedRouteSummary mine = saved("mine");
    JobOwner other = new JobOwner(accounts.member("two").getId(), RouteJobChannel.WEB);
    RouteBase theirs = JobsForSaving.ended(jobs, other, made.route());

    assertThat(service.list(other.memberId())).isEmpty();
    isMissing(() -> service.changeLabel(other.memberId(), mine.id(), label("theirs", mine)));
    isMissing(
        () -> service.replaceContent(other, mine.id(), content(theirs, mine.contentVersion())));
    isMissing(() -> service.delete(other.memberId(), mine.id(), mine.contentVersion()));
    isMissing(() -> service.read(other.memberId(), mine.id()));
    assertThatThrownBy(
            () -> service.save(owner, new SavedRouteCreateRequest(theirs, "x", null, null)))
        .isInstanceOfSatisfying(
            TradeRouteProblemException.class,
            refusal -> assertThat(refusal.code()).isEqualTo("TRADE_ROUTE_JOB_EXPIRED"));
    assertThat(service.list(member)).containsExactly(mine);
  }

  @Test
  void everyWriteIsAuditedOnceUnderItsStopsAndNeverUnderItsName() {
    SavedRouteSummary saved = service.save(owner, create(made.route(), "Handle", "of a friend"));
    SavedRouteSummary renamed =
        service.changeLabel(
            member, saved.id(), new SavedRouteLabelRequest("Handle two", "secret", 0L));
    service.changeLabel(member, saved.id(), label("Handle two", "secret", renamed));
    service.replaceContent(
        owner, saved.id(), content(JobsForSaving.ended(jobs, owner, made.route()), 0L));
    service.delete(member, saved.id(), 1L);

    List<AuditEvent> events = audited();
    assertThat(events)
        .extracting(event -> String.valueOf(event.getEventType()))
        .containsExactlyInAnyOrder(
            "SAVED_ROUTE_CREATED",
            "SAVED_ROUTE_LABEL_CHANGED",
            "SAVED_ROUTE_CONTENT_REPLACED",
            "SAVED_ROUTE_DELETED");
    assertThat(events)
        .allSatisfy(event -> {
          assertThat(event.getSubjectId()).isEqualTo(saved.id());
          assertThat(event.getSubjectLabel()).startsWith("Terminal ");
          assertThat(event.getSubjectLabel() + event.getDetails())
              .doesNotContain("Handle", "friend", "secret");
          assertThat(event.getDetails()).contains("stops=9", "ships=1", "version=");
        });
  }

  @Test
  void deletingAnAccountDeletesItsRoutesAndRecordsOneSummary() {
    saved("one");
    saved("two");
    entityManager.flush();
    entityManager.clear();

    erasure.erase(member, UUID.randomUUID());
    entityManager.flush();
    jdbc.update("DELETE FROM user_roles WHERE user_id = ?", member);
    jdbc.update("DELETE FROM app_user WHERE id = ?", member);

    assertThat(service.list(member)).isEmpty();
    assertThat(audited())
        .filteredOn(event ->
            event.getEventType() == TradeRouteAuditEventType.TRADE_ROUTES_PURGED_ON_USER_DELETION)
        .singleElement()
        .satisfies(event -> assertThat(event.getDetails()).contains("savedRoutes=2"));
  }

  @Test
  void anAccountWithoutRoutesLeavesNoSummary() {
    erasure.erase(member, UUID.randomUUID());

    assertThat(audited()).isEmpty();
  }

  private SavedRouteSummary saved(String name) {
    return service.save(owner, create(made.route(), name, null));
  }

  private SavedRouteCreateRequest create(TradeRoute found, String name, String note) {
    return new SavedRouteCreateRequest(JobsForSaving.ended(jobs, owner, found), name, note, null);
  }

  private static RouteContent snapshot(StoredRoute opened, TradeRoute today) {
    return new RouteContent(
        opened.content().getRequest(), opened.content().getShips(), today, "today");
  }

  private static SavedRouteLabelRequest label(String name, SavedRouteSummary seen) {
    return label(name, null, seen);
  }

  private static SavedRouteLabelRequest label(String name, String note, SavedRouteSummary seen) {
    return new SavedRouteLabelRequest(name, note, seen.labelVersion());
  }

  private static SavedRouteContentRequest content(RouteBase source, long version) {
    return new SavedRouteContentRequest(source, version, null);
  }

  private static void isStale(Runnable write) {
    assertThatThrownBy(write::run).isInstanceOf(ObjectOptimisticLockingFailureException.class);
  }

  private static void isMissing(Runnable write) {
    assertThatThrownBy(write::run).isInstanceOf(NotFoundException.class);
  }

  private List<AuditEvent> audited() {
    entityManager.flush();
    return audits.findAll().stream()
        .filter(event -> member.equals(event.getTargetUserId()))
        .toList();
  }
}
