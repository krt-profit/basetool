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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCaller;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutNoteService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutShareService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutNoteChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutNotesChange;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutTakeOverRequest;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSharing;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipant;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.web.context.WebApplicationContext;

/** Checks the rooms that hear a committed Exchange write or undo (REQ-LXCH-013). */
@SpringBootTest
class ExchangeLoadoutLiveSyncTest {

  private static final List<String> LOADOUTS = List.of("loadouts");
  private static final LiveSyncTopic UNITS = LiveSyncTopic.global(LiveSyncTopicClass.HANGAR_UNITS);

  @Autowired private WebApplicationContext context;
  @Autowired private ShipRepository ships;
  @Autowired private MissionRepository missions;
  @Autowired private LoadoutSharing sharing;
  @Autowired private ExchangeLoadoutShareService shares;
  @Autowired private ExchangeLoadoutNoteService notes;
  @MockitoSpyBean private LiveSyncPublisher publisher;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private ExchangeLoadoutStage stage;
  private ExchangeLoadoutUndoScene scene;
  private ExchangeCaller caller;
  private LiveSyncTopic editor;
  private LiveSyncTopic hangar;
  private LiveSyncTopic circle;

  @BeforeEach
  void setUp() {
    stage = new ExchangeLoadoutStage(context, committed);
    User owner = HangarFixtures.of(context).withCommitted(committed).member("loadout-owner");
    scene = new ExchangeLoadoutUndoScene(context, stage, owner.getId());
    caller = new ExchangeCaller(scene.member, stage.client, ExchangeLoadoutStage.KEY);
    editor = LiveSyncTopic.of(LiveSyncTopicClass.LOADOUTS_OWN, scene.member);
    hangar = LiveSyncTopic.of(LiveSyncTopicClass.HANGAR_OWN, scene.member);
    Mission mission = new Mission();
    mission.setName("Live loadouts");
    mission.setStatus("PLANNED");
    mission.setIsInternal(false);
    MissionUnit unit = new MissionUnit();
    unit.setName("Alpha");
    unit.setShip(ships.findById(scene.ship).orElseThrow());
    mission.addAssignedUnit(unit);
    MissionParticipant participant = new MissionParticipant();
    participant.setUser(owner);
    mission.addParticipant(participant);
    UUID id = committed.mission(missions.saveAndFlush(mission).getId());
    circle = LiveSyncTopic.of(LiveSyncTopicClass.MISSION_LOADOUTS, id);
  }

  @AfterEach
  void restoreExchangeSwitch() {
    stage.close();
  }

  @Test
  void undoingRenamesOnTwoShips_refreshesTheActiveNameOncePerRoom() throws Exception {
    UUID escort = scene.memberCreates("Escort");
    scene.memberMarks(escort);
    UUID second = stage.armed(scene.member, stage.ship(scene.member, false), "Cargo", null);
    Instant since = scene.now();
    scene.changes(stage).rename(escort, "Scout").rename(second, "Hauler").send();
    clearInvocations(publisher);

    assertThat(scene.undo(since).restored()).isEqualTo(2);

    assertThat(scene.named("Escort")).isEqualTo(scene.active());
    verify(publisher).publishAfterCommit(circle, LOADOUTS);
    heardOnce();
  }

  @Test
  void takingOverAShare_refreshesTheAvailableLoadoutsOnceEvenOnReplay() {
    UUID owner = HangarFixtures.of(context).withCommitted(committed).member("sharer").getId();
    UUID source = stage.armed(owner, stage.ship(owner, false), "Cargo", stage.gun);
    String code = sharing.share(owner, source).code().value();
    ExchangeLoadoutTakeOverRequest request =
        new ExchangeLoadoutTakeOverRequest(code, scene.ship.toString(), null, null);
    String key = UUID.randomUUID().toString();
    clearInvocations(publisher);

    var copy = shares.takeOver(caller, request, key);
    assertThat(shares.takeOver(caller, request, key)).isEqualTo(copy);

    assertThat(scene.named("Cargo").toString()).isEqualTo(copy.loadoutId());
    heardOnce();
  }

  @Test
  void aNote_reachesOnlyTheEditor() {
    UUID loadout = scene.memberCreates("Escort");
    var note =
        new ExchangeLoadoutNoteChangeSet.Op(
            null,
            ExchangeLoadoutNoteChangeSet.SET,
            ExchangeLoadoutStage.NOSE,
            null,
            null,
            "Private");
    clearInvocations(publisher);

    assertThat(
            notes
                .apply(caller, new ExchangeLoadoutNotesChange(loadout, List.of(note), false))
                .applied())
        .isOne();

    verify(publisher).publish(editor, LOADOUTS);
    for (LiveSyncTopic room : List.of(hangar, UNITS, circle)) {
      verify(publisher, never()).publish(eq(room), any());
    }
  }

  private void heardOnce() {
    verify(publisher).publish(editor, LOADOUTS);
    verify(publisher).publish(hangar, LOADOUTS);
    verify(publisher).publish(UNITS, List.of("ships"));
    verify(publisher).publish(circle, LOADOUTS);
  }
}
