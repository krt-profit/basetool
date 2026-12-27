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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPatchReset;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutResetCount;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/**
 * The reset of the active loadouts by a patch change against Postgres (REQ-LOADOUT-023): only marks
 * set before the live time go, the loadouts and the fitted flags stay, one summary event records it
 * and each affected member hears once (REQ-LOADOUT-047).
 *
 * <p>The fixture's marks are dated decades back, so marks other classes leave behind lie after the
 * live time and stay out of the counts.
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class LoadoutPatchResetServiceTest {

  private static final String TAG = "Reset" + UUID.randomUUID().toString().substring(0, 8);
  private static final Instant BEFORE = Instant.parse("2001-06-01T00:00:00Z");
  private static final Instant LIVE_AT = Instant.parse("2002-01-01T00:00:00Z");
  private static final Instant AFTER = Instant.parse("2003-06-01T00:00:00Z");
  private static final String LABEL = "4.4";
  private static final String EVENT = "LOADOUT_ACTIVE_CLEARED_BY_PATCH";

  @Autowired private LoadoutPatchReset reset;
  @Autowired private LoadoutService loadouts;
  @Autowired private ActiveLoadoutService activeLoadouts;
  @Autowired private ApplicationContext context;
  @Autowired private ApplicationEvents events;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;
  @MockitoSpyBean private LiveSyncPublisher publisher;

  private HangarFixtures hangar;
  private ShipType type;
  private User ada;
  private User bob;
  private UUID adaFirst;
  private UUID adaSecond;
  private UUID adaLater;
  private UUID bobShip;

  @BeforeEach
  void seed() {
    hangar = HangarFixtures.of(context).withTag(TAG);
    type = LoadoutFixtures.of(context).withPorts(hangar.shipType("Gladius", true));
    ada = hangar.user("ada");
    bob = hangar.user("bob");
    adaFirst = markedShip(ada, BEFORE);
    adaSecond = markedShip(ada, BEFORE);
    adaLater = markedShip(ada, AFTER);
    bobShip = markedShip(bob, BEFORE);
  }

  @Test
  void theCount_takesOnlyTheMarksSetBeforeTheLiveTime_andWritesNothing() {
    assertThat(reset.countResettable(LIVE_AT, Set.of())).isEqualTo(new LoadoutResetCount(3, 2));
    assertThat(marked(adaFirst)).isTrue();
  }

  @Test
  void theCount_leavesOutTheShipsTheSamePatchChangeEnds() {
    assertThat(reset.countResettable(LIVE_AT, Set.of(bobShip)))
        .isEqualTo(new LoadoutResetCount(2, 1));
    assertThat(reset.countResettable(LIVE_AT, Set.of())).isEqualTo(new LoadoutResetCount(3, 2));
  }

  @Test
  void theReset_clearsTheEarlierMarks_andKeepsTheLaterOnes_theLoadoutsAndTheFittedFlags() {
    jdbc.update("UPDATE ship SET fitted = true WHERE id = ?", adaFirst);

    assertThat(reset.reset(LIVE_AT, UUID.randomUUID(), LABEL))
        .isEqualTo(new LoadoutResetCount(3, 2));

    entityManager.flush();
    assertThat(List.of(marked(adaFirst), marked(adaSecond), marked(bobShip))).containsOnly(false);
    assertThat(marked(adaLater)).as("marked after the live time").isTrue();
    assertThat(loadouts.view(ada.getId(), adaFirst).loadouts()).hasSize(1);
    assertThat(jdbc.queryForObject("SELECT fitted FROM ship WHERE id = ?", Boolean.class, adaFirst))
        .isTrue();
  }

  @Test
  void theReset_tellsTheOpenPagesOfEveryMemberItTouched() {
    reset.reset(LIVE_AT, UUID.randomUUID(), LABEL);

    ArgumentCaptor<LiveSyncTopic> rooms = ArgumentCaptor.captor();
    verify(publisher, atLeastOnce()).publishAfterCommit(rooms.capture(), eq(List.of("loadouts")));
    assertThat(rooms.getAllValues())
        .filteredOn(room -> room.topicClass() == LiveSyncTopicClass.LOADOUTS_OWN)
        .extracting(LiveSyncTopic::canonical)
        .containsExactlyInAnyOrder("loadouts:" + ada.getId(), "loadouts:" + bob.getId());
  }

  @Test
  void theReset_raisesTheCounter_soAMemberActingOnTheOldStateIsRefused() {
    ActiveLoadoutDto seen = activeLoadouts.of(adaFirst);

    reset.reset(LIVE_AT, UUID.randomUUID(), LABEL);

    assertThatThrownBy(() ->
            activeLoadouts.change(
                ada.getId(),
                adaFirst,
                new ActiveLoadoutRequest(seen.loadoutId(), seen.activeVersion())))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
  }

  @Test
  void theReset_recordsOneSummary_andTellsEachMemberOnceWithTheirShips() {
    UUID patchChange = UUID.randomUUID();

    reset.reset(LIVE_AT, patchChange, LABEL);

    entityManager.flush();
    assertThat(summaries(patchChange))
        .singleElement()
        .satisfies(row -> {
          assertThat(row).containsEntry("subject_label", LABEL);
          assertThat(row.get("details").toString())
              .contains("ships=3", "members=2", "patchChange=" + patchChange);
        });
    assertThat(notices())
        .extracting(NoticeEvent::contextRecipientUserId, NoticeEvent::renderParams)
        .containsExactlyInAnyOrder(
            tuple(ada.getId(), Map.of("patch", LABEL, "count", "2")),
            tuple(bob.getId(), Map.of("patch", LABEL, "count", "1")));
  }

  @Test
  void aResetWithoutAMarkBeforeTheLiveTime_recordsTheSummaryAndTellsNobody() {
    UUID patchChange = UUID.randomUUID();

    assertThat(reset.reset(BEFORE, patchChange, LABEL)).isEqualTo(new LoadoutResetCount(0, 0));

    entityManager.flush();
    assertThat(summaries(patchChange)).hasSize(1);
    assertThat(notices()).isEmpty();
  }

  /**
   * Stores a ship with one loadout marked active at a chosen time.
   *
   * @param owner the ship's owner
   * @param markedAt when the loadout was marked
   * @return the ship
   */
  private @NotNull UUID markedShip(@NotNull User owner, @NotNull Instant markedAt) {
    UUID ship = hangar.ship(owner, type).getId();
    LoadoutDto loadout =
        loadouts.create(owner.getId(), ship, new LoadoutCreateRequest("Escort", null));
    activeLoadouts.change(owner.getId(), ship, new ActiveLoadoutRequest(loadout.id(), 0L));
    entityManager.flush();
    jdbc.update(
        "UPDATE ship_active_loadout SET marked_at = ? WHERE ship_id = ?",
        Timestamp.from(markedAt),
        ship);
    entityManager.clear();
    return ship;
  }

  private boolean marked(@NotNull UUID ship) {
    return activeLoadouts.of(ship).loadoutId() != null;
  }

  private @NotNull List<Map<String, Object>> summaries(@NotNull UUID patchChange) {
    return jdbc.queryForList(
        "SELECT subject_label, details FROM audit_event WHERE event_type = ? AND subject_id = ?",
        EVENT,
        patchChange);
  }

  private @NotNull List<NoticeEvent> notices() {
    return events.stream(NoticeEvent.class)
        .filter(
            notice -> notice.eventType() == NotificationEventType.LOADOUT_ACTIVE_CLEARED_BY_PATCH)
        .toList();
  }
}
