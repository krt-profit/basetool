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
import static de.greluc.krt.profit.basetool.backend.support.HangarFixtures.ownedBy;
import static de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures.persistedSquadron;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;

/** Covers which writes the hangar room hears, which administrators may join (REQ-LOADOUT-048). */
@SpringBootTest
@Transactional
class LoadoutRoomsTest {

  private static final List<String> LOADOUTS = List.of("loadouts");

  @Autowired private LoadoutCommandService commands;
  @Autowired private LoadoutNoteService notes;
  @Autowired private LoadoutShareService sharing;
  @Autowired private LoadoutShares shares;
  @Autowired private LoadoutValueModeration moderation;
  @Autowired private SquadronRepository squadrons;
  @Autowired private ApplicationContext context;
  @MockitoSpyBean private LiveSyncPublisher publisher;

  private HangarFixtures hangar;
  private EquipmentFixtures parts;
  private User owner;
  private UUID member;
  private UUID ship;
  private UUID loadout;

  @BeforeEach
  void seed() {
    hangar = HangarFixtures.of(context).withTag("Rooms" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    owner = hangar.user("member");
    member = owner.getId();
    ship = hangar.ship(owner, parts.type).getId();
    loadout = commands.create(member, ship, new LoadoutCreateRequest("Escort", null)).id();
    clearInvocations(publisher);
  }

  @Test
  void aWriteOfALoadout_reachesTheHangarRoom() {
    commands.create(member, ship, new LoadoutCreateRequest("Racing", null));
    heard();
    commands.saveEquipment(
        member,
        loadout,
        new LoadoutEquipmentRequest(
            0L,
            List.of(new SlotEntryRequest(SHIELD, parts.otherShield, null, null, List.of())),
            null,
            List.of()));
    heard();
    commands.delete(member, loadout);
    heard();
  }

  @Test
  void aWriteOfALoadout_reachesTheOverviewOfTheShipsUnit_andAWriteOfANoteDoesNot() {
    Squadron unit = persistedSquadron(squadrons, "Rooms " + UUID.randomUUID(), null);
    hangar.ship(owner, parts.type, ownedBy(unit));
    clearInvocations(publisher);
    LiveSyncTopic overview = LiveSyncTopic.of(LiveSyncTopicClass.HANGAR_UNIT, unit.getId());

    commands.delete(member, loadout);
    verify(publisher).publishAfterCommit(eq(overview), any());

    UUID other = commands.create(member, ship, new LoadoutCreateRequest("Racing", null)).id();
    clearInvocations(publisher);
    notes.create(member, other, new LoadoutNoteCreateRequest(SHIELD, "Secret"));
    verify(publisher, never()).publishAfterCommit(eq(overview), any());
  }

  @Test
  void aWriteOfANote_doesNotReachTheHangarRoom() {
    LoadoutNoteDto note =
        notes.create(member, loadout, new LoadoutNoteCreateRequest(SHIELD, "Secret"));
    notes.delete(member, loadout, note.id(), note.version());

    verify(publisher, never()).publishAfterCommit(eq(hangar()), any());
  }

  @Test
  void aValueThatBecomesDisputedOrIsSettled_reachesThePagesOfItsShipType_onceEach() {
    ValuedLoadout valued = ValuedLoadout.of(context);
    ValuedLoadout.Held first = valued.held("first");
    ValuedLoadout.Held bystander = valued.held("bystander");
    sharing.share(bystander.member().getId(), bystander.id());
    LiveSyncTopic share =
        LiveSyncTopic.of(
            LiveSyncTopicClass.LOADOUT_SHARE, shares.shareIdOf(bystander.id()).orElseThrow());
    valued.report(first, 30.0, null);
    valued.report(valued.held("second"), 30.0, null);
    clearInvocations(publisher);

    valued.report(valued.held("third"), 30.0, null);
    heardOnce(own(first), own(bystander), share);
    valued.report(valued.held("fourth"), 30.0, null);
    verify(publisher, never()).publishAfterCommit(eq(share), any());

    moderation.close(
        new ValueReportsCloseRequest(valued.alpha(), LoadoutReportOutcome.REJECTED, 4));
    heardOnce(own(first), own(bystander), share);
  }

  private void heardOnce(LiveSyncTopic... rooms) {
    for (LiveSyncTopic room : rooms) {
      verify(publisher).publishAfterCommit(eq(room), any());
    }
    clearInvocations(publisher);
  }

  private static LiveSyncTopic own(ValuedLoadout.Held held) {
    return LiveSyncTopic.of(LiveSyncTopicClass.LOADOUTS_OWN, held.member().getId());
  }

  private void heard() {
    verify(publisher).publishAfterCommit(eq(hangar()), eq(LOADOUTS));
    clearInvocations(publisher);
  }

  private LiveSyncTopic hangar() {
    return LiveSyncTopic.of(LiveSyncTopicClass.HANGAR_OWN, member);
  }
}
