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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.rating;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEvent;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventRepository;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.TradeRouteAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeOfferFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePrice;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.RateLimitExceededException;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LatestPatchChange;
import de.greluc.krt.profit.basetool.backend.traderoute.api.OwnStopRating;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingScale;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingShare;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopRatingRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteData;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** The members' reports about stops (REQ-TRADE-115 to REQ-TRADE-123, REQ-TRADE-127). */
@SpringBootTest
@Transactional
class StopRatingServiceTest {

  private static final String DESK = "Trade desk";
  private static final String ORE = "Ore";
  private static final Instant NOW = Instant.parse("2954-06-15T12:30:00Z");
  private static final TradeRouteProperties PROPERTIES =
      BoundProperties.defaults(TradeRouteProperties.class);

  /** Two members make an aggregate. */
  private static final TradeRouteProperties TWO_ARE_ENOUGH =
      BoundProperties.bind(TradeRouteProperties.class, "ratings.min-members.value", 2);

  private static final List<RatingShare> SHARES = List.of(new RatingShare(1, BigDecimal.TEN));

  @Autowired private StopRatingRepository reports;
  @Autowired private StopRatingNames names;
  @Autowired private StopRatingReset reset;
  @Autowired private LatestPatchChange patches;
  @Autowired private TradeRouteLiveSync liveSync;
  @Autowired private AuditEventRepository audits;
  @Autowired private AuditRecorder recorder;
  @Autowired private SystemSettings settings;
  @Autowired private ApplicationContext context;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private SquadronRepository squadrons;
  @Autowired private OrgUnitMembershipRepository memberships;
  @Autowired private UserRepository users;
  @Autowired private TransactionTemplate transaction;

  private final UUID terminal = RouteWorld.id(DESK);
  private final UUID ore = RouteWorld.id(ORE);
  private final RatingObject bugs = RatingObject.bugs(terminal);
  private final RouteData data =
      new RouteWorld()
          .terminals(DESK)
          .sells(DESK, ORE, 100)
          .reports(
              new TradeOfferFacts(
                  RouteWorld.id(DESK),
                  RouteWorld.id(ORE),
                  null,
                  null,
                  null,
                  TradePrice.of(BigDecimal.TEN, null),
                  null,
                  null,
                  0,
                  NOW))
          .data();
  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final StopReportMetrics metrics = new StopReportMetrics(meters);
  private final StopRatingBudget budget = new StopRatingBudget(PROPERTIES, metrics);

  private UUID member;
  private UUID other;
  private UUID third;
  private UUID fourth;
  private UUID fifth;

  @BeforeEach
  void seed() {
    HangarFixtures accounts = HangarFixtures.of(context).withTag("Rating" + UUID.randomUUID());
    member = accounts.member("one").getId();
    other = accounts.member("two").getId();
    third = accounts.member("three").getId();
    fourth = accounts.member("four").getId();
    fifth = accounts.member("five").getId();
    settings.putSettingValue("traderoutes.enabled", "true");
    jdbc.update("INSERT INTO terminal (id, name) VALUES (?, ?)", terminal, DESK);
    jdbc.update(
        """
        INSERT INTO material (id, name, type, quantity_type, is_manual_raw_material,
                              is_job_order, is_visible, source_systems)
        VALUES (?, ?, 'NO_REFINE', 'SCU', false, false, true, 'UEX_ONLY')
        """,
        ore,
        ORE + ore);
  }

  @Test
  void aSecondReportOfTheSameUtcDayReplacesTheFirstAndOneOfTheNextDayDoesNot() {
    at("2954-06-14T22:00:00Z").report(member, new StopRatingRequest(bugs, 2));
    at("2954-06-14T23:59:59Z").report(member, new StopRatingRequest(bugs, 4));
    assertThat(valuesOf(member)).containsExactly(4);

    at("2954-06-15T00:00:00Z").report(member, new StopRatingRequest(bugs, 1));
    at("2954-06-15T00:00:00Z")
        .report(
            member,
            new StopRatingRequest(
                RatingObject.availability(terminal, ore, TradeSide.PURCHASE), 50));

    assertThat(valuesOf(member)).containsExactlyInAnyOrder(4, 1, 50);
    assertThat(valuesOf(other)).isEmpty();
  }

  @Test
  void onlyWhatTheRouteToolTradesCanBeRated() {
    StopRatingService service = at(NOW.toString());
    UUID unknown = UUID.randomUUID();

    for (RatingObject object :
        List.of(
            RatingObject.danger(unknown),
            RatingObject.bugs(unknown),
            RatingObject.availability(unknown, ore, TradeSide.PURCHASE),
            RatingObject.availability(terminal, unknown, TradeSide.PURCHASE))) {
      assertThatThrownBy(() -> service.report(member, new StopRatingRequest(object, 50)))
          .isInstanceOf(TradeRouteProblemException.class);
    }
    assertThatThrownBy(() ->
            service.report(
                member,
                new StopRatingRequest(
                    RatingObject.availability(terminal, ore, TradeSide.SALE), 50)))
        .isInstanceOf(BadRequestException.class);
    assertThat(valuesOf(member)).isEmpty();
  }

  @Test
  void theSixtyFirstReportOfAnHourIsRefused() {
    StopRatingService service = at(NOW.toString());
    for (int report = 0; report < 60; report++) {
      service.report(member, new StopRatingRequest(bugs, 1));
    }

    assertThatThrownBy(() -> service.report(member, new StopRatingRequest(bugs, 5)))
        .isInstanceOf(RateLimitExceededException.class);
    service.report(other, new StopRatingRequest(bugs, 5));
    assertThat(valuesOf(member)).containsExactly(1);
    assertThat(counted("bugs", "stored")).isEqualTo(61);
    assertThat(counted("bugs", "budget")).isEqualTo(1);
    assertThat(counted("danger", "budget")).isZero();
  }

  @Test
  void theReportsOfTheWebAndOfAClientShareTheHour() {
    StopRatingService service = at(NOW.toString());
    for (int report = 0; report < 30; report++) {
      service.report(member, new StopRatingRequest(bugs, 1));
      service.report(member, new StopRatingRequest(bugs, 1), "some-client");
    }

    assertThatThrownBy(() -> service.report(member, new StopRatingRequest(bugs, 5)))
        .isInstanceOf(RateLimitExceededException.class);
    assertThatThrownBy(() -> service.report(member, new StopRatingRequest(bugs, 5), "some-client"))
        .isInstanceOf(RateLimitExceededException.class);
    assertThat(counted("bugs", "stored")).isEqualTo(60);
    assertThat(counted("bugs", "budget")).isEqualTo(2);
  }

  @Test
  void aMemberListsAndDeletesOnlyTheirOwnCountingReports() {
    at("2954-01-01T00:00:00Z").report(member, new StopRatingRequest(bugs, 5));
    at("2954-05-16T12:30:00Z").report(member, new StopRatingRequest(bugs, 3));
    at("2954-06-15T12:00:00Z").report(other, new StopRatingRequest(bugs, 1));
    StopRatingService service = at(NOW.toString());

    List<OwnStopRating> own = service.own(member);

    assertThat(own)
        .singleElement()
        .satisfies(report -> {
          assertThat(report.value()).isEqualTo(3);
          assertThat(report.weightPercent()).isEqualTo(50);
          assertThat(report.objectName()).isEqualTo(DESK);
          assertThat(report.commodityName()).isNull();
          assertThat(report.countsUntil())
              .isEqualTo(Instant.parse("2954-05-16T12:30:00Z").plus(Duration.ofDays(120)));
        });
    UUID id = own.getFirst().id();
    assertThatThrownBy(() -> service.delete(other, id)).isInstanceOf(NotFoundException.class);
    service.delete(member, id);
    assertThat(service.own(member)).isEmpty();
    assertThat(service.own(other)).hasSize(1);
  }

  @Test
  void aReportItsReplacementAndItsDeletionLeaveNoAuditRow() {
    StopRatingService service = at(NOW.toString());
    long before = audits.count();

    service.report(member, new StopRatingRequest(bugs, 4));
    service.report(member, new StopRatingRequest(bugs, 2));
    service.delete(member, service.own(member).getFirst().id());

    assertThat(audits.count()).isEqualTo(before);
  }

  @Test
  void aNewReportEntersTheAggregateWithTheNextHour() {
    at("2954-06-15T11:10:00Z").report(other, new StopRatingRequest(bugs, 4));
    at("2954-06-15T12:10:00Z").report(member, new StopRatingRequest(bugs, 4));

    assertThat(ratingsAt("2954-06-15T12:59:00Z").byObject()).isEmpty();
    assertThat(ratingsAt("2954-06-15T13:00:00Z").byObject()).containsOnlyKeys(bugs);
    assertThat(ratingsAt("2954-06-15T13:00:00Z")).isEqualTo(ratingsAt("2954-06-15T13:59:59Z"));
  }

  @Test
  void aNewReportShowsAtOnceBesideTheUnchangedAggregates() {
    at("2954-06-14T00:00:00Z").report(member, new StopRatingRequest(bugs, 2));
    at("2954-06-14T00:00:00Z").report(third, new StopRatingRequest(bugs, 2));
    RouteRatings before = ratingsAt("2954-06-15T12:59:00Z");

    at(NOW.toString()).report(member, new StopRatingRequest(bugs, 5));

    assertThat(at(NOW.toString()).show(member, Set.of()).own())
        .containsExactly(new OwnLatestRating(bugs, 5, NOW));
    assertThat(at(NOW.toString()).show(other, Set.of()).own()).isEmpty();
    assertThat(before.byObject()).containsOnlyKeys(bugs);
    assertThat(ratingsAt("2954-06-15T12:59:00Z")).isEqualTo(before);

    at("2954-06-15T12:40:00Z").report(member, new StopRatingRequest(bugs, 1));

    assertThat(ratingsAt("2954-06-15T12:59:00Z")).isEqualTo(before);
    assertThat(ratingsAt("2954-06-15T13:00:00Z")).isNotEqualTo(before);
  }

  @Test
  void aReplacedReportCountsUntilTheNextFullHour() {
    at("2954-06-15T09:30:00Z").report(other, new StopRatingRequest(bugs, 1));
    at("2954-06-15T09:30:00Z").report(member, new StopRatingRequest(bugs, 4));
    RouteRatings before = ratingsAt("2954-06-15T10:19:00Z");

    at("2954-06-15T10:20:00Z").report(member, new StopRatingRequest(bugs, 2));
    at("2954-06-15T10:40:00Z").report(member, new StopRatingRequest(bugs, 1));

    assertThat(before.byObject()).containsOnlyKeys(bugs);
    assertThat(ratingsAt("2954-06-15T10:59:00Z")).isEqualTo(before);
    assertThat(ratingsAt("2954-06-15T11:00:00Z").bugsOf(terminal))
        .extracting(RatingAggregate::value)
        .isEqualTo(new BigDecimal("1.0"));
  }

  @Test
  void aReplacedReportThatNeverCountedDoesNotCountLater() {
    for (UUID reporter : List.of(member, other)) {
      at("2954-06-15T10:05:00Z").report(reporter, new StopRatingRequest(bugs, 4));
      at("2954-06-15T10:20:00Z").report(reporter, new StopRatingRequest(bugs, 2));
    }

    assertThat(ratingsAt("2954-06-15T10:59:00Z").byObject()).isEmpty();
  }

  @Test
  void aPatchChangeEndsTheBugReportsFromBeforeIt() {
    RatingObject stock = RatingObject.availability(terminal, ore, TradeSide.PURCHASE);
    at("2954-06-10T00:00:00Z").report(member, new StopRatingRequest(bugs, 4));
    at("2954-06-10T00:00:00Z").report(member, new StopRatingRequest(stock, 0));
    at("2954-06-10T00:00:00Z").report(other, new StopRatingRequest(stock, 0));
    at("2954-06-12T00:00:00Z").report(other, new StopRatingRequest(bugs, 2));
    at("2954-06-12T00:00:00Z").report(third, new StopRatingRequest(bugs, 2));
    patch("2954-06-11T00:00:00Z");
    patch("2954-07-01T00:00:00Z");

    RouteRatings ratings = ratingsAt("2954-06-15T13:00:00Z");

    assertThat(ratings.byObject()).containsOnlyKeys(bugs);
    assertThat(ratings.bugsOf(terminal)).extracting(RatingAggregate::members).isEqualTo(2);
    assertThat(at("2954-06-15T13:00:00Z").own(member)).isEmpty();
  }

  @Test
  void anAggregateIsShownWhileItsLeastNumberOfMembersCount() {
    RatingObject stock = RatingObject.availability(terminal, ore, TradeSide.PURCHASE);
    for (UUID reporter : List.of(member, other)) {
      at("2954-06-01T00:00:00Z").report(reporter, new StopRatingRequest(bugs, 4));
      at("2954-06-02T00:00:00Z").report(reporter, new StopRatingRequest(bugs, 5));
      at("2954-06-01T00:00:00Z").report(reporter, new StopRatingRequest(stock, 0));
    }

    assertThat(shownAt("2954-06-15T13:00:00Z", bugs, 3)).isNull();
    assertThat(shownAt("2954-06-15T13:00:00Z", stock, 3)).isNull();

    at("2954-06-15T12:00:00Z").report(third, new StopRatingRequest(bugs, 1));
    at("2954-06-12T00:00:00Z").report(third, new StopRatingRequest(stock, 0));
    assertThat(shownAt("2954-06-15T13:00:00Z", bugs, 3)).isNotNull();
    assertThat(shownAt("2954-06-15T13:00:00Z", stock, 3)).isNotNull();
    assertThat(shownAt("2954-06-15T13:00:00Z", stock, 2))
        .as("an aggregate that stands for two members")
        .isNull();
    assertThat(shownAt("2954-09-29T23:59:59Z", bugs, 3)).isNotNull();
    assertThat(shownAt("2954-09-30T00:00:01Z", bugs, 3)).as("two reports ended by age").isNull();

    patch("2954-06-14T00:00:00Z");
    assertThat(shownAt("2954-06-15T13:00:00Z", bugs, 3)).isNull();
    assertThat(shownAt("2954-06-15T13:00:00Z", stock, 3)).isNull();
  }

  @Test
  void aDistributionIsShownOnlyWhileFiveMembersCountAndStandBehindIt() {
    for (UUID reporter : List.of(member, other, third, fourth, fifth)) {
      at("2954-06-15T11:00:00Z").report(reporter, new StopRatingRequest(bugs, 4));
    }

    assertThat(shownAt("2954-06-15T13:00:00Z", bugs, 5))
        .isEqualTo(new RatingAggregate(bugs, BigDecimal.ONE, 5, 0, SHARES));
    assertThat(shownAt("2954-06-15T13:00:00Z", bugs, 4))
        .as("an aggregate that stands for four members")
        .isEqualTo(new RatingAggregate(bugs, BigDecimal.ONE, 4, 0, null));

    StopRatingService service = at("2954-06-15T13:00:00Z");
    service.delete(fifth, service.own(fifth).getFirst().id());
    assertThat(shownAt("2954-06-15T13:00:00Z", bugs, 5))
        .isEqualTo(new RatingAggregate(bugs, BigDecimal.ONE, 5, 0, null));
  }

  private RatingAggregate shownAt(String time, RatingObject object, int members) {
    return new StoredRatingReporters(reports, patches, PROPERTIES, clock(Instant.parse(time)))
        .cutFor(Set.of(object))
        .of(new RatingAggregate(object, BigDecimal.ONE, members, 0, SHARES));
  }

  @Test
  void theAggregatesAreShownWithTheAvailabilityOfTheNamedTerminalsOnly() {
    for (UUID reporter : List.of(member, other)) {
      at("2954-06-15T00:00:00Z").report(reporter, new StopRatingRequest(bugs, 4));
      at("2954-06-15T00:00:00Z")
          .report(
              reporter,
              new StopRatingRequest(
                  RatingObject.availability(terminal, ore, TradeSide.PURCHASE), 100));
    }
    StopRatingService service = service(NOW, rated());

    assertThat(service.show(member, Set.of()).ratings())
        .extracting(rating -> rating.object().scale())
        .containsExactly(RatingScale.BUGS);
    assertThat(service.show(member, Set.of(terminal)).ratings())
        .extracting(rating -> rating.object().scale())
        .containsExactly(RatingScale.BUGS, RatingScale.AVAILABILITY);
    assertThat(service.show(member, Set.of()).dataVersion()).isEqualTo("rated");
    assertThat(service.show(member, Set.of()).places())
        .containsExactly(data.catalogue().terminals().get(terminal).placeId());
    assertThat(service.show(member, Set.of(terminal, UUID.randomUUID())).terminals())
        .containsExactly(terminal);
  }

  @Test
  void membersOfDifferentUnitsSeeTheSameAggregate() {
    for (UUID reader : List.of(member, other)) {
      String tag = UUID.randomUUID().toString().substring(0, 8);
      OrgUnitFixtures.persistedMembership(
          memberships,
          users.findById(reader).orElseThrow(),
          OrgUnitFixtures.persistedSquadron(squadrons, "Unit " + tag, tag, null).getId());
    }
    at("2954-06-15T00:00:00Z").report(member, new StopRatingRequest(bugs, 4));
    at("2954-06-15T00:00:00Z").report(other, new StopRatingRequest(bugs, 2));
    StopRatingService service = service(NOW, rated());

    List<RatingAggregate> seen = service.show(member, Set.of()).ratings();

    assertThat(seen)
        .singleElement()
        .satisfies(rating -> {
          assertThat(rating.object()).isEqualTo(bugs);
          assertThat(rating.members()).isEqualTo(2);
        });
    assertThat(service.show(other, Set.of()).ratings()).isEqualTo(seen);
  }

  @Test
  void theCommoditySidesATerminalTradesCanBeReported() {
    StopRatingService service = at(NOW.toString());

    assertThat(service.show(member, Set.of()).reportable()).isEmpty();
    assertThat(service.show(member, Set.of(terminal, UUID.randomUUID())).reportable())
        .containsExactly(RatingObject.availability(terminal, ore, TradeSide.PURCHASE));
  }

  @Test
  void theRulesOfEachScaleAreShownWithTheMembersAValueAndADistributionTake() {
    StopRatings shown = at(NOW.toString()).show(member, Set.of());

    assertThat(shown.rules())
        .containsExactly(
            new RatingRule(RatingScale.DANGER, 14 * 24),
            new RatingRule(RatingScale.BUGS, 30 * 24),
            new RatingRule(RatingScale.AVAILABILITY, 7 * 24));
    assertThat(shown.minimumMembers()).isEqualTo(3);
    assertThat(shown.distributionMembers()).isEqualTo(5);
  }

  @Test
  void aResetRemovesTheReportsOfOneObjectAndIsAudited() {
    RatingObject stock = RatingObject.availability(terminal, ore, TradeSide.PURCHASE);
    at("2954-06-14T12:00:00Z").report(member, new StopRatingRequest(bugs, 4));
    for (UUID reporter : List.of(member, other, third)) {
      at(NOW.toString()).report(reporter, new StopRatingRequest(bugs, 5));
    }
    at(NOW.toString()).report(member, new StopRatingRequest(stock, 0));

    assertThat(reset.reset(bugs)).isEqualTo(4);

    assertThat(valuesOf(member)).containsExactly(0);
    assertThat(eventsOf(TradeRouteAuditEventType.STOP_RATINGS_RESET))
        .singleElement()
        .satisfies(event -> {
          assertThat(event.getSubjectLabel()).isEqualTo(DESK);
          assertThat(event.getDetails())
              .contains("scale=BUGS", "objectKind=TERMINAL", "removed=4", terminal.toString())
              .doesNotContain(member.toString(), other.toString());
        });
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 1, 2})
  void aResetReadsAlikeWithNoneOrTooFewReporters(int reporters) {
    for (UUID reporter : List.of(member, other).subList(0, reporters)) {
      at("2954-06-14T12:00:00Z").report(reporter, new StopRatingRequest(bugs, 4));
      at(NOW.toString()).report(reporter, new StopRatingRequest(bugs, 5));
    }

    assertThat(reset.reset(bugs)).isNull();

    assertThat(valuesOf(member)).isEmpty();
    assertThat(valuesOf(other)).isEmpty();
    assertThat(eventsOf(TradeRouteAuditEventType.STOP_RATINGS_RESET))
        .singleElement()
        .satisfies(event ->
            assertThat(event.getDetails())
                .isEqualTo("scale=BUGS objectKind=TERMINAL terminalId=" + terminal));
  }

  @Test
  void aResetTellsEachMemberWhoseListLosesAReportOnce() {
    at("2954-06-14T12:00:00Z").report(member, new StopRatingRequest(bugs, 4));
    at(NOW.toString()).report(member, new StopRatingRequest(bugs, 3));
    at(NOW.toString())
        .report(
            other,
            new StopRatingRequest(RatingObject.availability(terminal, ore, TradeSide.PURCHASE), 0));
    TradeRouteLiveSync told = mock(TradeRouteLiveSync.class);

    new StopRatingReset(reports, names, recorder, told, PROPERTIES).reset(bugs);

    verify(told).reportsChanged(member);
    verifyNoMoreInteractions(told);
  }

  @Test
  void theCleanupDeletesExactlyWhatStoppedCountingAndCountsBothKinds() {
    RatingObject stock = RatingObject.availability(terminal, ore, TradeSide.PURCHASE);
    at("2954-01-01T00:00:00Z").report(member, new StopRatingRequest(bugs, 5));
    at("2954-05-01T00:00:00Z").report(member, new StopRatingRequest(stock, 0));
    at("2954-06-10T00:00:00Z").report(member, new StopRatingRequest(bugs, 4));
    at("2954-06-12T00:00:00Z").report(member, new StopRatingRequest(bugs, 3));
    patch("2954-06-11T00:00:00Z");
    StopRatingCleanup cleanup =
        new StopRatingCleanup(reports, patches, PROPERTIES, recorder, clock(NOW));

    assertThat(cleanup.run()).isEqualTo(3);
    assertThat(cleanup.run()).isZero();

    assertThat(valuesOf(member)).containsExactly(3);
    assertThat(eventsOf(TradeRouteAuditEventType.STOP_RATING_CLEANUP_FINISHED))
        .singleElement()
        .satisfies(
            event -> assertThat(event.getDetails()).contains("endedByAge=2", "endedByPatch=1"));
  }

  @Test
  void theReportsGoWithTheAccountAndWithTheTerminal() {
    at(NOW.toString()).report(member, new StopRatingRequest(bugs, 4));
    at(NOW.toString()).report(other, new StopRatingRequest(bugs, 4));

    jdbc.update("DELETE FROM user_roles WHERE user_id = ?", member);
    jdbc.update("DELETE FROM app_user WHERE id = ?", member);
    assertThat(valuesOf(member)).isEmpty();
    assertThat(valuesOf(other)).hasSize(1);

    jdbc.update("DELETE FROM terminal WHERE id = ?", terminal);
    assertThat(valuesOf(other)).isEmpty();
  }

  private double counted(String scale, String outcome) {
    return meters
        .get("basetool.traderoute.stop.reports")
        .tags("scale", scale, "outcome", outcome)
        .counter()
        .count();
  }

  /** The data of the route tool with the ratings that count now. */
  private RouteData rated() {
    return new RouteData(
        data.catalogue(),
        data.geometry(),
        data.priceRules(),
        ratingsAt(NOW.toString()),
        "rated",
        NOW);
  }

  private StopRatingService at(String time) {
    return service(Instant.parse(time), data);
  }

  private StopRatingService service(Instant time, RouteData current) {
    return new StopRatingService(
        reports,
        () -> current,
        budget,
        metrics,
        names,
        patches,
        PROPERTIES,
        liveSync,
        clock(time),
        transaction);
  }

  private RouteRatings ratingsAt(String time) {
    return new StoredRouteRatings(reports, patches, TWO_ARE_ENOUGH).at(Instant.parse(time));
  }

  private static Clock clock(Instant time) {
    return Clock.fixed(time, ZoneOffset.UTC);
  }

  private List<Integer> valuesOf(UUID reporter) {
    return jdbc.queryForList(
        "SELECT rating FROM trade_route_stop_rating WHERE user_id = ?", Integer.class, reporter);
  }

  private List<AuditEvent> eventsOf(TradeRouteAuditEventType type) {
    return audits.findAll().stream().filter(event -> event.getEventType() == type).toList();
  }

  private void patch(String liveAt) {
    jdbc.update(
        """
        INSERT INTO patch_change (id, version, label, kind, live_at, triggered_at, triggered_by,
                                  cancel_refinery_orders, currency_wipe, home_location_prompt)
        VALUES (?, 0, ?, 'REBUILD', ?::timestamptz, ?::timestamptz, ?, false, false, false)
        """,
        UUID.randomUUID(),
        liveAt.substring(5, 10).replace('-', '.'),
        liveAt,
        liveAt,
        other);
  }
}
