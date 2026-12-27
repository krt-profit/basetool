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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEvent;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventRepository;
import de.greluc.krt.profit.basetool.backend.audit.api.TradeRouteAuditEventType;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCode;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKindOwner;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareLookup;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteLoadoutKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteUserErasure;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteContentRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteSummary;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** The routes a member shares (REQ-TRADE-087, REQ-TRADE-091, REQ-TRADE-092). */
@SpringBootTest
@Transactional
class SharedRouteServiceTest {

  private static final UUID HANGAR_SHIP = UUID.randomUUID();
  private static final UUID LOADOUT = UUID.randomUUID();

  @Autowired private SharedRouteService service;
  @Autowired private SavedRouteService saved;
  @Autowired private ShareLookup lookup;
  @Autowired private List<ShareKindOwner> kindOwners;
  @Autowired private TradeRouteUserErasure erasure;
  @Autowired private RouteJobs jobs;
  @Autowired private SystemSettings settings;
  @Autowired private AuditEventRepository audits;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private final RandomRoutes made = new RandomRoutes();
  private JobOwner owner;
  private JobOwner other;
  private UUID member;

  @BeforeEach
  void seed() {
    HangarFixtures accounts = HangarFixtures.of(context).withTag("Shared" + UUID.randomUUID());
    member = accounts.member("one").getId();
    owner = new JobOwner(member, RouteJobChannel.WEB);
    other = new JobOwner(accounts.member("two").getId(), RouteJobChannel.WEB);
    settings.putSettingValue("traderoutes.enabled", "true");
  }

  @Test
  void aShareOfAConvoyWithAHangarShipStoresOnlyTypesWithTheirEffectiveValues() {
    UUID type = UUID.randomUUID();
    RouteShipValues crafted =
        new RouteShipValues(
            72,
            List.of(1, 8),
            false,
            new RouteShipDrive(
                UUID.randomUUID(), DriveSource.LOADOUT, true, Set.of(), TestDrives.BEACON, null));
    RouteBase source =
        JobsForSaving.ended(
            jobs,
            owner,
            made.route(),
            JobsForSaving.REQUEST.withShips(
                List.of(
                    new RouteShipEntry(
                        null,
                        null,
                        HANGAR_SHIP,
                        null,
                        8,
                        9_000L,
                        new RouteShipLoadout(RouteLoadoutKind.STORED, LOADOUT),
                        null))),
            List.of(
                new RouteJobShip(
                    type,
                    HANGAR_SHIP,
                    64,
                    crafted,
                    new RouteJobLoadout(LOADOUT, false, List.of()))));

    SharedRouteSummary shared =
        service.share(owner, new SharedRouteCreateRequest(source, null, " Ore run ", null));

    RouteContent content = contentOf(shared);
    assertThat(shared.name()).isEqualTo("Ore run");
    assertThat(content.getRequest().ships())
        .containsExactly(new RouteShipEntry(type, null, null, null, 8, null, null, crafted));
    assertThat(content.getShips()).containsExactly(new RouteJobShip(type, null, 64, crafted, null));
    assertThat(
            jdbc.queryForObject(
                "SELECT request::text || ships::text || route::text FROM trade_route_shared"
                    + " WHERE id = ?",
                String.class,
                shared.id()))
        .doesNotContain(HANGAR_SHIP.toString(), LOADOUT.toString(), member.toString());
    assertThat(service.list(member)).containsExactly(shared);
    assertThat(lookup.open(shared.code(), other.memberId()).target().id()).isEqualTo(shared.id());
  }

  @Test
  void updatingAndDeletingTheSourceLeavesTheShareUnchanged() {
    TradeRoute found = made.route();
    SavedRouteSummary source = saveRoute(found);
    SharedRouteSummary shared = shareSaved(source);

    SavedRouteSummary replaced =
        saved.replaceContent(
            owner,
            source.id(),
            new SavedRouteContentRequest(
                JobsForSaving.ended(jobs, owner, made.route()), source.contentVersion(), null));
    saved.delete(member, source.id(), replaced.contentVersion());

    assertThat(contentOf(shared).getRoute()).isEqualTo(found.withMarks(List.of()).withChange(null));
    assertThat(service.list(member)).containsExactly(shared);
  }

  @Test
  void everyShareIsACopyWithACodeOfItsOwn() {
    SavedRouteSummary source = saveRoute(made.route());

    SharedRouteSummary first = shareSaved(source);
    SharedRouteSummary second = shareSaved(source);

    assertThat(first.code()).isNotEqualTo(second.code()).hasSize(ShareCode.LENGTH);
    assertThat(first.id()).isNotEqualTo(second.id());
    assertThat(service.list(member)).containsExactlyInAnyOrder(first, second);
  }

  @Test
  void aRevokedCodeOpensNothing() {
    SharedRouteSummary shared = shareSaved(saveRoute(made.route()));

    service.revoke(member, shared.id());

    assertThat(service.list(member)).isEmpty();
    isMissing(() -> lookup.open(shared.code(), other.memberId()));
    isMissing(() -> service.read(shared.id()));
    isMissing(() -> service.revoke(member, shared.id()));
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM share_code WHERE target_id = ?", Long.class, shared.id()))
        .isZero();
  }

  @Test
  void anotherMembersRoutesAndSharesAnswerLikeMissingOnes() {
    SavedRouteSummary source = saveRoute(made.route());
    SharedRouteSummary shared = shareSaved(source);

    isMissing(() -> service.revoke(other.memberId(), shared.id()));
    isMissing(
        () -> service.share(other, new SharedRouteCreateRequest(null, source.id(), "x", null)));
    assertThatThrownBy(() ->
            service.share(
                other,
                new SharedRouteCreateRequest(
                    JobsForSaving.ended(jobs, owner, made.route()), null, "x", null)))
        .isInstanceOfSatisfying(
            TradeRouteProblemException.class,
            refusal -> assertThat(refusal.code()).isEqualTo("TRADE_ROUTE_JOB_EXPIRED"));
    assertThat(service.list(other.memberId())).isEmpty();
    assertThat(service.list(member)).containsExactly(shared);
  }

  @Test
  void aCodeOpensNothingWhileTheToolIsOffAndOpensAgainAfterwards() {
    SharedRouteSummary shared = shareSaved(saveRoute(made.route()));

    settings.putSettingValue("traderoutes.enabled", "false");
    isMissing(() -> lookup.open(shared.code(), other.memberId()));

    settings.putSettingValue("traderoutes.enabled", "true");
    assertThat(lookup.open(shared.code(), other.memberId()).target().id()).isEqualTo(shared.id());
  }

  @Test
  void aSharingBanEndsEveryShareOfItsMemberOnly() {
    SharedRouteSummary first = shareSaved(saveRoute(made.route()));
    shareSaved(saveRoute(made.route()));
    SharedRouteSummary theirs =
        service.share(
            other,
            new SharedRouteCreateRequest(
                JobsForSaving.ended(jobs, other, made.route()), null, "theirs", null));

    int ended =
        kindOwners.stream()
            .filter(kind -> kind.kind() == ShareKind.ROUTE)
            .mapToInt(kind -> kind.endSharesOf(member))
            .sum();

    assertThat(ended).isEqualTo(2);
    assertThat(service.list(member)).isEmpty();
    assertThat(service.list(other.memberId())).containsExactly(theirs);
    isMissing(() -> lookup.open(first.code(), other.memberId()));
    assertThat(audited())
        .filteredOn(event -> event.getEventType() == TradeRouteAuditEventType.SHARED_ROUTE_REVOKED)
        .hasSize(2)
        .allSatisfy(event -> assertThat(event.getDetails()).contains("cause=SHARING_BAN"));
  }

  @Test
  void sharingAndRevokingAreAuditedWithoutNameAndCode() {
    SharedRouteSummary shared =
        service.share(
            owner,
            new SharedRouteCreateRequest(
                JobsForSaving.ended(jobs, owner, made.route()), null, "Handle", null));
    service.revoke(member, shared.id());

    List<AuditEvent> events = audited();
    assertThat(events)
        .extracting(event -> String.valueOf(event.getEventType()))
        .containsExactlyInAnyOrder("SHARED_ROUTE_CREATED", "SHARED_ROUTE_REVOKED");
    assertThat(events)
        .allSatisfy(event -> {
          assertThat(event.getSubjectId()).isEqualTo(shared.id());
          assertThat(event.getSubjectLabel()).startsWith("Terminal ");
          assertThat(event.getDetails())
              .contains("stops=9", "ships=1")
              .doesNotContain("Handle", shared.code(), "cause");
        });
  }

  @Test
  void revokingAShareKeepsTheCopyOfTheRecipient() {
    SharedRouteSummary shared = shareSaved(saveRoute(made.route()));
    SavedRouteSummary copy = copyOf(shared);

    service.revoke(member, shared.id());
    entityManager.flush();
    entityManager.clear();

    isMissing(() -> lookup.open(shared.code(), other.memberId()));
    assertThat(saved.list(other.memberId())).containsExactly(copy);
  }

  @Test
  void deletingAnAccountDeletesItsSharesAndKeepsTheCopiesOfTheRecipients() {
    SharedRouteSummary shared = shareSaved(saveRoute(made.route()));
    SavedRouteSummary copy = copyOf(shared);
    entityManager.flush();
    entityManager.clear();

    erasure.erase(member, UUID.randomUUID());
    entityManager.flush();
    jdbc.update("DELETE FROM user_roles WHERE user_id = ?", member);
    jdbc.update("DELETE FROM app_user WHERE id = ?", member);

    assertThat(service.list(member)).isEmpty();
    isMissing(() -> lookup.open(shared.code(), other.memberId()));
    assertThat(saved.list(other.memberId())).containsExactly(copy);
    assertThat(audited())
        .filteredOn(event ->
            event.getEventType() == TradeRouteAuditEventType.TRADE_ROUTES_PURGED_ON_USER_DELETION)
        .singleElement()
        .satisfies(event ->
            assertThat(event.getDetails())
                .isEqualTo("savedRoutes=1 shares=1 unitRoutesUncredited=0"));
  }

  /** Lets the other member open a share and save what they see as their own route. */
  private SavedRouteSummary copyOf(SharedRouteSummary shared) {
    return saved.save(
        other,
        new SavedRouteCreateRequest(
            JobsForSaving.ended(jobs, other, contentOf(shared).getRoute()), "copy", null, null));
  }

  private RouteContent contentOf(SharedRouteSummary shared) {
    entityManager.flush();
    entityManager.clear();
    return service.read(shared.id()).stored().content();
  }

  private SavedRouteSummary saveRoute(TradeRoute found) {
    return saved.save(
        owner,
        new SavedRouteCreateRequest(JobsForSaving.ended(jobs, owner, found), "source", null, null));
  }

  private SharedRouteSummary shareSaved(SavedRouteSummary source) {
    return service.share(owner, new SharedRouteCreateRequest(null, source.id(), "shared", null));
  }

  private static void isMissing(Runnable call) {
    assertThatThrownBy(call::run).isInstanceOf(NotFoundException.class);
  }

  private List<AuditEvent> audited() {
    entityManager.flush();
    return audits.findAll().stream()
        .filter(event -> member.equals(event.getTargetUserId()))
        .filter(event -> !String.valueOf(event.getEventType()).startsWith("SAVED_"))
        .toList();
  }
}
