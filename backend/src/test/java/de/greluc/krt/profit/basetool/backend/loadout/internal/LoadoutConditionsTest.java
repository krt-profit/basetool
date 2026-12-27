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
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueApplied;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.events.LoadoutStatusesChanged;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/**
 * A loadout that needs attention is flagged, and an import tells its owner once (REQ-LOADOUT-022,
 * REQ-LOADOUT-053).
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class LoadoutConditionsTest {

  private static final Instant START = Instant.parse("2001-01-01T00:00:00Z");

  @Autowired private LoadoutConditions conditions;
  @Autowired private LoadoutImportObserver importObserver;
  @Autowired private LoadoutService loadouts;
  @Autowired private LoadoutMarksService marks;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private LoadoutRepository repository;
  @Autowired private ActiveLoadoutRepository activeMarks;
  @Autowired private ShareCodes shareCodes;
  @Autowired private LoadoutShareReportRepository shareReports;
  @Autowired private LoadoutValueReportRepository valueReports;
  @Autowired private DisputedValueRepository disputedValues;
  @Autowired private LoadoutCalculator calculator;
  @Autowired private ApplicationContext context;
  @Autowired private ApplicationEvents events;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;
  @MockitoSpyBean private LiveSyncPublisher publisher;

  private HangarFixtures hangar;
  private EquipmentFixtures parts;
  private User ada;
  private UUID ship;

  @BeforeEach
  void seed() {
    hangar = HangarFixtures.of(context).withTag("Attention" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    ada = hangar.user("ada");
    ship = hangar.ship(ada, parts.type).getId();
  }

  @Test
  void aLoadoutWhosePartsHold_carriesNoFlag() {
    loadout(ada, ship, "Empty", null);
    loadout(ada, ship, "Shield", parts.paint, entry(SHIELD, parts.otherShield));

    assertThat(flagged()).isEmpty();
    assertThat(shipFlagged()).isFalse();
  }

  @Test
  void aRetiredPart_flagsItsLoadoutAndItsShip_andNoOther() {
    UUID stale = loadout(ada, ship, "Shield", null, entry(SHIELD, parts.otherShield));
    loadout(ada, ship, "Empty", null);

    parts.retire(parts.otherShield);

    assertThat(flagged()).containsExactly(stale);
    assertThat(shipFlagged()).isTrue();
  }

  @Test
  void anEntryWithoutASlot_flagsItsLoadout() {
    UUID stale = loadout(ada, ship, "Shield", null, entry(SHIELD, parts.otherShield));

    parts.dropPort(SHIELD);

    assertThat(flagged()).containsExactly(stale);
  }

  @Test
  void aRetiredPaint_flagsItsLoadout() {
    UUID stale = loadout(ada, ship, "Painted", parts.paint);

    parts.retire(parts.paint);

    assertThat(flagged()).containsExactly(stale);
  }

  @Test
  void aQualityWithoutAPosition_flagsTheLoadout_thatIsNotStale() {
    Blueprint recipe = new RecipeFixtures(context).recipe(parts.otherShield, 1, null);
    UUID loadout =
        loadout(
            ada,
            ship,
            "Crafted",
            null,
            new SlotEntryRequest(
                SHIELD,
                parts.otherShield,
                Acquisition.CRAFTED,
                null,
                List.of(RecipeFixtures.quality(0, 900))));
    assertThat(flagged()).isEmpty();

    entityManager.find(Blueprint.class, recipe.getId()).clearRequirementGroups();
    entityManager.flush();

    assertThat(flagged()).containsExactly(loadout);
    assertThat(shipFlagged()).isTrue();
    assertThat(conditions.ofShips(List.of(ship)))
        .extracting(LoadoutCondition::stale, LoadoutCondition::qualityFlagged)
        .containsExactly(tuple(false, true));
  }

  @Test
  void aDormantLoadout_isCountedAsDormant_andCarriesNoFlag() {
    loadout(ada, ship, "Shield", null, entry(SHIELD, parts.otherShield));
    parts.retire(parts.otherShield);

    hangar.markConcept(parts.type);
    entityManager.flush();

    assertThat(flagged()).isEmpty();
    assertThat(shipFlagged()).isFalse();
    assertThat(conditions.ofShips(List.of(ship)))
        .extracting(LoadoutCondition::dormant)
        .containsExactly(true);
  }

  @Test
  void anImport_tellsEachMemberOnce_withTheShipsAndLoadoutsItMadeStale() {
    UUID second = hangar.ship(ada, parts.type).getId();
    User bob = hangar.user("bob");
    UUID bobShip = hangar.ship(bob, parts.type).getId();
    loadout(ada, ship, "One", null, entry(SHIELD, parts.otherShield));
    loadout(ada, ship, "Two", null, entry(SHIELD, parts.otherShield));
    loadout(ada, second, "Three", null, entry(SHIELD, parts.otherShield));
    loadout(ada, second, "Fine", null);
    loadout(bob, bobShip, "One", null, entry(SHIELD, parts.otherShield));

    duringAnImport(() -> parts.retire(parts.otherShield));

    assertThat(notices())
        .extracting(NoticeEvent::contextRecipientUserId, NoticeEvent::renderParams)
        .containsExactlyInAnyOrder(
            tuple(ada.getId(), Map.of("ships", "2", "loadouts", "3")),
            tuple(bob.getId(), Map.of("ships", "1", "loadouts", "1")));
  }

  @Test
  void anImportThatHealsALoadout_orPutsItToRest_tellsTheOwnersOpenPages_andSendsNoNotice() {
    User bob = hangar.user("bob");
    loadout(bob, hangar.ship(bob, parts.type).getId(), "Fine", null);
    loadout(ada, ship, "One", null, entry(SHIELD, parts.otherShield));
    parts.retire(parts.otherShield);
    clearInvocations(publisher);

    duringAnImport(() -> {});
    assertRefreshed(ada, 0);

    duringAnImport(() -> parts.offerAgain(parts.otherShield));
    assertRefreshed(ada, 1);
    assertRefreshed(bob, 0);

    duringAnImport(() -> hangar.markConcept(parts.type));
    assertRefreshed(ada, 2);
    assertRefreshed(bob, 1);
    assertThat(notices()).isEmpty();
  }

  @Test
  void anImport_namesTheLoadoutsOfWhichAnEntryStandsDifferently_andNoOther() {
    UUID both =
        loadout(
            ada,
            ship,
            "Both",
            null,
            entry(SHIELD, parts.otherShield),
            entry(EquipmentFixtures.NOSE, parts.otherTurret));
    UUID painted = loadout(ada, ship, "Painted", parts.paint);
    loadout(ada, ship, "Empty", null);
    parts.retire(parts.otherShield);

    duringAnImport(() -> parts.retire(parts.otherTurret));
    assertThat(changedStatuses()).containsExactly(both);

    duringAnImport(() -> {});
    assertThat(changedStatuses()).containsExactly(both);

    duringAnImport(() -> parts.retire(parts.paint));
    assertThat(changedStatuses()).containsExactly(both, painted);
    assertThat(notices())
        .extracting(NoticeEvent::renderParams)
        .containsExactly(Map.of("ships", "1", "loadouts", "1"));
  }

  @Test
  void aLoadoutCreatedDuringAnImport_isNamed() {
    AtomicReference<UUID> created = new AtomicReference<>();

    duringAnImport(
        () -> created.set(loadout(ada, ship, "Shield", null, entry(SHIELD, parts.otherShield))));

    assertThat(changedStatuses()).containsExactly(created.get());
  }

  @Test
  void aPartSwappedDuringAnImport_forOneThatStandsTheSameAfterwards_namesItsLoadout() {
    UUID swapped = loadout(ada, ship, "Shield", null, entry(SHIELD, parts.otherShield));
    loadout(ada, ship, "Untouched", null, entry(SHIELD, parts.otherShield));
    UUID bigger = parts.item("Bigger shield", "Shield", 4);
    parts.changePort(SHIELD, 4, parts.shield);

    duringAnImport(() -> {
      equipment.save(
          ada.getId(),
          swapped,
          new LoadoutEquipmentRequest(1L, List.of(entry(SHIELD, bigger)), null, List.of()));
      parts.changePort(SHIELD, 5, parts.shield);
    });

    assertThat(changedStatuses()).containsExactly(swapped);
  }

  @Test
  void anImportThatPutsLoadoutsToRest_namesThem_theEmptyOnesIncluded() {
    UUID empty = loadout(ada, ship, "Empty", null);

    duringAnImport(() -> hangar.markConcept(parts.type));

    assertThat(changedStatuses()).containsExactly(empty);
  }

  @Test
  void whatWasStaleBefore_isNotAnnouncedAgain() {
    loadout(ada, ship, "One", null, entry(SHIELD, parts.otherShield));
    duringAnImport(() -> parts.retire(parts.otherShield));
    loadout(ada, ship, "Painted", parts.paint);

    duringAnImport(() -> {});
    assertThat(notices()).hasSize(1);

    duringAnImport(() -> parts.retire(parts.paint));
    assertThat(notices())
        .extracting(NoticeEvent::renderParams)
        .containsExactly(
            Map.of("ships", "1", "loadouts", "1"), Map.of("ships", "1", "loadouts", "1"));
  }

  @Test
  void aStaleLoadout_thatWasDormantInBetween_isNotAnnouncedAgain() {
    loadout(ada, ship, "One", null, entry(SHIELD, parts.otherShield));
    duringAnImport(() -> parts.retire(parts.otherShield));
    duringAnImport(() -> hangar.markConcept(parts.type));

    duringAnImport(() -> {
      jdbc.update(
          "UPDATE ship_type SET concept_override = 'FLIGHT_READY' WHERE id = ?",
          parts.type.getId());
      entityManager.clear();
    });

    assertThat(conditions.ofShips(List.of(ship)))
        .extracting(LoadoutCondition::dormant, LoadoutCondition::stale)
        .containsExactly(tuple(false, true));
    assertThat(notices()).hasSize(1);
  }

  @Test
  void aLoadoutThatBecameStaleWhileDormant_isFlaggedWhenItWakesUp_andNotAnnounced() {
    loadout(ada, ship, "One", null, entry(SHIELD, parts.otherShield));
    duringAnImport(() -> hangar.markConcept(parts.type));
    duringAnImport(() -> parts.retire(parts.otherShield));

    duringAnImport(() -> {
      jdbc.update(
          "UPDATE ship_type SET concept_override = 'FLIGHT_READY' WHERE id = ?",
          parts.type.getId());
      entityManager.clear();
    });

    assertThat(conditions.ofShips(List.of(ship)))
        .extracting(LoadoutCondition::dormant, LoadoutCondition::stale)
        .containsExactly(tuple(false, true));
    assertThat(notices()).isEmpty();
  }

  @Test
  void judgingEveryLoadout_leavesNoneOfThemToTheNextFlush() {
    loadout(ada, ship, "One", parts.paint, entry(SHIELD, parts.otherShield));
    entityManager.flush();
    entityManager.clear();

    conditions.all();

    assertThat(managed(Loadout.class)).isZero();
    assertThat(managed(LoadoutEntry.class)).isZero();
  }

  @Test
  void anImport_writesNoLoadout() {
    UUID loadout = loadout(ada, ship, "One", null, entry(SHIELD, parts.otherShield));
    Map<String, Object> before = row(loadout);

    duringAnImport(() -> parts.retire(parts.otherShield));

    entityManager.flush();
    assertThat(row(loadout)).isEqualTo(before);
  }

  @Test
  void theNumberOfQueries_doesNotGrowWithTheLoadouts() throws Exception {
    loadout(ada, ship, "One", null, entry(SHIELD, parts.otherShield));
    long one = StatementCounter.preparedBy(() -> conditions.ofShips(List.of(ship)));
    LoadoutFixtures.names(5)
        .forEach(name -> loadout(ada, ship, name, null, entry(SHIELD, parts.otherShield)));

    assertThat(StatementCounter.preparedBy(() -> conditions.ofShips(List.of(ship)))).isEqualTo(one);
  }

  @Test
  void theGauge_countsTheStaleAndTheDormant_andCountsAgainAfterAWhile() {
    AtomicReference<Instant> now = new AtomicReference<>(START);
    InstantSource time = now::get;
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    LoadoutBusinessGauges gauges =
        new LoadoutBusinessGauges(
            repository,
            activeMarks,
            new LoadoutConditionCounts(conditions, time.withZone(ZoneOffset.UTC)),
            shareCodes,
            shareReports,
            valueReports,
            disputedValues,
            calculator,
            time.withZone(ZoneOffset.UTC));
    gauges.register(registry);
    assertThat(gauge(registry, LoadoutMetricNames.STATE_STALE)).isZero();
    gauges.sample();
    double staleBefore = gauge(registry, LoadoutMetricNames.STATE_STALE);
    double dormantBefore = gauge(registry, LoadoutMetricNames.STATE_DORMANT);

    loadout(ada, ship, "One", null, entry(SHIELD, parts.otherShield));
    parts.retire(parts.otherShield);
    gauges.sample();
    assertThat(gauge(registry, LoadoutMetricNames.STATE_STALE)).isEqualTo(staleBefore);

    now.set(START.plus(LoadoutConditionCounts.MAX_AGE));
    gauges.sample();
    assertThat(gauge(registry, LoadoutMetricNames.STATE_STALE)).isEqualTo(staleBefore + 1);

    hangar.markConcept(parts.type);
    entityManager.flush();
    now.set(START.plus(LoadoutConditionCounts.MAX_AGE.multipliedBy(2)));
    gauges.sample();
    assertThat(gauge(registry, LoadoutMetricNames.STATE_STALE)).isEqualTo(staleBefore);
    assertThat(gauge(registry, LoadoutMetricNames.STATE_DORMANT)).isEqualTo(dormantBefore + 1);
  }

  /**
   * Counts the entities of a class a flush would check.
   *
   * @param type the class
   * @return how many the persistence context manages
   */
  private long managed(@NotNull Class<?> type) {
    return entityManager
        .unwrap(SharedSessionContractImplementor.class)
        .getPersistenceContext()
        .getEntitiesByKey()
        .values()
        .stream()
        .filter(type::isInstance)
        .count();
  }

  private static double gauge(@NotNull SimpleMeterRegistry registry, @NotNull String state) {
    return registry
        .get(LoadoutMetricNames.LOADOUTS)
        .tag(LoadoutMetricNames.TAG_STATE, state)
        .gauge()
        .value();
  }

  /**
   * Changes the catalogue between the two calls of an import.
   *
   * @param change what the import writes
   */
  private void duringAnImport(@NotNull Runnable change) {
    CatalogueApplied applied = importObserver.beforeApply();
    change.run();
    applied.applied();
  }

  private void assertRefreshed(@NotNull User owner, int frames) {
    verify(publisher, frames == 0 ? never() : times(frames))
        .publishAfterCommit(
            eq(LiveSyncTopic.of(LiveSyncTopicClass.LOADOUTS_OWN, owner.getId())), any());
  }

  private @NotNull UUID loadout(
      @NotNull User owner,
      @NotNull UUID on,
      @NotNull String name,
      @Nullable UUID paint,
      SlotEntryRequest... entries) {
    UUID id = loadouts.create(owner.getId(), on, new LoadoutCreateRequest(name, null)).id();
    equipment.save(
        owner.getId(), id, new LoadoutEquipmentRequest(0L, List.of(entries), paint, List.of()));
    return id;
  }

  private @NotNull List<UUID> flagged() {
    return loadouts.view(ada.getId(), ship).needAttention();
  }

  private boolean shipFlagged() {
    return marks.of(ada.getId(), List.of(ship)).ships().getFirst().needsAttention();
  }

  private @NotNull Map<String, Object> row(@NotNull UUID loadout) {
    return jdbc.queryForMap("SELECT * FROM ship_loadout WHERE id = ?", loadout);
  }

  private @NotNull List<UUID> changedStatuses() {
    return events.stream(LoadoutStatusesChanged.class)
        .flatMap(event -> event.loadoutIds().stream())
        .toList();
  }

  private @NotNull List<NoticeEvent> notices() {
    return events.stream(NoticeEvent.class)
        .filter(notice -> notice.eventType() == NotificationEventType.LOADOUT_STALE_AFTER_IMPORT)
        .toList();
  }
}
