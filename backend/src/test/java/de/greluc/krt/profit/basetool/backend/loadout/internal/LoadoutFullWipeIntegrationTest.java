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
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixFixture;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.patchchange.api.PatchKind;
import de.greluc.krt.profit.basetool.backend.patchchange.internal.PatchChangeOptions;
import de.greluc.krt.profit.basetool.backend.patchchange.internal.PatchChangePreviewRequest;
import de.greluc.krt.profit.basetool.backend.patchchange.internal.PatchChangeTrigger;
import de.greluc.krt.profit.basetool.backend.patchchange.internal.PatchCount;
import de.greluc.krt.profit.basetool.backend.patchchange.internal.PatchCountDto;
import de.greluc.krt.profit.basetool.backend.patchchange.internal.TriggerPatchChangeRequest;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/**
 * A full wipe removes the in-game ships and resets the active loadouts in one patch change
 * (REQ-LOADOUT-023): a mark that goes with its ship, or with a loaner the wiped ship granted, is
 * counted neither by the preview nor by the patch change, and its owner is not told of it.
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
@WithMockUser(roles = "ADMIN")
class LoadoutFullWipeIntegrationTest {

  private static final String TAG = "FullWipe" + UUID.randomUUID().toString().substring(0, 8);
  private static final String LABEL = "0.1";
  private static final Instant LIVE_AT = Instant.parse("2000-01-01T00:00:00Z");
  private static final Instant BEFORE = Instant.parse("1999-06-01T00:00:00Z");
  private static final PatchChangeOptions PRESET =
      PatchChangeOptions.presetFor(PatchKind.FULL_WIPE);

  @Autowired private PatchChangeTrigger trigger;
  @Autowired private LoadoutService loadouts;
  @Autowired private ActiveLoadoutService activeLoadouts;
  @Autowired private ShipRepository ships;
  @Autowired private ApplicationContext context;
  @Autowired private ApplicationEvents events;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void theMarksOfWipedShipsAndTheirLoaners_areCountedByNeitherThePreviewNorTheReset() {
    LoanerMatrixFixture matrix = LoanerMatrixFixture.reset(context);
    HangarFixtures hangar = HangarFixtures.of(context).withTag(TAG);
    LoadoutFixtures fixtures = LoadoutFixtures.of(context);
    TestPlaces.insertHomeLocation(jdbc, "Home " + TAG);
    ShipType kraken = hangar.shipType("Kraken", false);
    ShipType polaris = fixtures.withPorts(hangar.shipType("Polaris", true));
    ShipType gladius = fixtures.withPorts(hangar.shipType("Gladius", true));
    User ada = hangar.user("ada");
    User bob = hangar.user("bob");
    Ship krakenShip = hangar.ship(ada, kraken);
    UUID adasGladius = marked(ada, hangar.ship(ada, gladius).getId());
    UUID bobsGladius = marked(bob, inGame(hangar.ship(bob, gladius)));
    matrix.apply(
        new String[][] {{"Kraken", "Polaris"}},
        Map.of("Kraken", List.of(kraken), "Polaris", List.of(polaris)));
    UUID adasKraken = inGame(krakenShip);
    UUID adasLoaner =
        marked(
            ada,
            ships.findByOwnerId(ada.getId()).stream()
                .filter(Ship::isLoaner)
                .findFirst()
                .orElseThrow()
                .getId());

    List<PatchCountDto> preview =
        trigger.preview(new PatchChangePreviewRequest(LIVE_AT, PRESET)).counts();
    List<PatchCountDto> counts =
        trigger
            .trigger(
                new TriggerPatchChangeRequest(LABEL, PatchKind.FULL_WIPE, LIVE_AT, PRESET, LABEL))
            .counts();

    entityManager.flush();
    entityManager.clear();
    assertThat(ships.findAllById(List.of(adasKraken, bobsGladius))).isEmpty();
    assertThat(ships.findById(adasLoaner)).isEmpty();
    assertThat(activeLoadouts.of(adasGladius).loadoutId()).isNull();
    assertThat(loadouts.view(ada.getId(), adasGladius).loadouts()).hasSize(1);
    assertThat(List.of(preview, counts))
        .allSatisfy(kinds ->
            assertThat(kinds)
                .contains(
                    new PatchCountDto(PatchCount.ACTIVE_LOADOUTS_CLEARED, 1),
                    new PatchCountDto(PatchCount.ACTIVE_LOADOUT_MEMBERS_AFFECTED, 1)));
    assertThat(
            events.stream(NoticeEvent.class)
                .filter(notice ->
                    notice.eventType() == NotificationEventType.LOADOUT_ACTIVE_CLEARED_BY_PATCH))
        .extracting(NoticeEvent::contextRecipientUserId, NoticeEvent::renderParams)
        .containsExactly(tuple(ada.getId(), Map.of("patch", LABEL, "count", "1")));
  }

  /**
   * Marks a ship as bought in-game before the live time, with its origin open.
   *
   * @param ship the ship
   * @return its id
   */
  private @NotNull UUID inGame(@NotNull Ship ship) {
    entityManager.flush();
    jdbc.update(
        "UPDATE ship SET origin = 'IN_GAME', origin_locked = false, created_at = ? WHERE id = ?",
        Timestamp.from(BEFORE),
        ship.getId());
    entityManager.clear();
    return ship.getId();
  }

  /**
   * Stores a loadout of a ship that has been active since before the live time.
   *
   * @param owner the ship's owner
   * @param ship the ship
   * @return the ship
   */
  private @NotNull UUID marked(@NotNull User owner, @NotNull UUID ship) {
    entityManager.flush();
    LoadoutDto loadout =
        loadouts.create(owner.getId(), ship, new LoadoutCreateRequest("Escort", null));
    activeLoadouts.change(owner.getId(), ship, new ActiveLoadoutRequest(loadout.id(), 0L));
    entityManager.flush();
    jdbc.update(
        "UPDATE ship_active_loadout SET marked_at = ? WHERE ship_id = ?",
        Timestamp.from(BEFORE),
        ship);
    entityManager.clear();
    return ship;
  }
}
