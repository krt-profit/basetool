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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCopyRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.sharing.api.OpenedShare;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareLookup;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareTarget;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingBans;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingRefusedException;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/** Covers sharing a loadout by code and what ends the share (REQ-LOADOUT-037, REQ-LOADOUT-040). */
@SpringBootTest
@Transactional
class LoadoutShareServiceTest {

  @Autowired private LoadoutShareService service;
  @Autowired private LoadoutService loadouts;
  @Autowired private ShipLoadoutEffects effects;
  @Autowired private LoadoutUserErasure erasure;
  @Autowired private SharedLoadoutOwner sharedLoadouts;
  @Autowired private ShareLookup lookup;
  @Autowired private ShareCodes shareCodes;
  @Autowired private SharingBans bans;
  @Autowired private SharingBanAdministration administration;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationContext context;

  private final UUID reader = UUID.randomUUID();
  private LoadoutFixtures fixtures;
  private ShipType type;
  private User member;
  private User other;
  private Ship ship;
  private LoadoutDto escort;

  @BeforeEach
  void seed() {
    fixtures = LoadoutFixtures.of(context);
    HangarFixtures hangar = HangarFixtures.of(context).withTag("Share" + UUID.randomUUID());
    type = fixtures.withPorts(hangar.shipType("Gladius", true));
    member = hangar.user("member");
    other = hangar.user("other");
    ship = hangar.ship(member, type);
    escort = create("Escort");
  }

  @Test
  void sharingTwice_givesTheSameCode_andOneAuditRowWithoutIt() {
    LoadoutShareDto share = service.share(member.getId(), escort.id());

    assertThat(service.share(member.getId(), escort.id())).isEqualTo(share);

    assertThat(lookup.open(share.code(), reader))
        .extracting(OpenedShare::target)
        .isEqualTo(new ShareTarget(ShareKind.LOADOUT, escort.id()));
    assertThat(events()).filteredOn("LOADOUT_SHARED"::equals).hasSize(1);
    assertThat(audits().toString()).doesNotContain(share.code()).doesNotContain("Escort");
    assertThat(share.toString()).doesNotContain(share.code());
  }

  @Test
  void anEndedShare_opensNothing_andSharingAgainGivesANewCode() {
    LoadoutShareDto first = service.share(member.getId(), escort.id());

    service.end(member.getId(), escort.id());
    service.end(member.getId(), escort.id());

    assertUnknown(first);
    assertThat(details("LOADOUT_SHARE_ENDED")).containsExactly("endedBy=OWNER");
    assertThat(service.share(member.getId(), escort.id()).code()).isNotEqualTo(first.code());
  }

  @Test
  void theShipsView_showsTheSharesAndTheBan() {
    create("Racing");
    LoadoutShareDto share = service.share(member.getId(), escort.id());

    assertThat(sharing()).isEqualTo(new LoadoutSharingDto(false, List.of(share)));

    bans.ban(member.getId());
    assertThat(sharing()).isEqualTo(new LoadoutSharingDto(true, List.of()));
  }

  @Test
  void anothersLoadout_isNotFound_andStaysAsItIs() {
    LoadoutShareDto share = service.share(member.getId(), escort.id());

    assertThatThrownBy(() -> service.share(other.getId(), escort.id()))
        .isInstanceOf(NotFoundException.class);
    assertThatThrownBy(() -> service.end(other.getId(), escort.id()))
        .isInstanceOf(NotFoundException.class);

    assertThat(lookup.open(share.code(), reader)).isNotNull();
  }

  @Test
  void aCopyOfASharedLoadout_isNotShared() {
    service.share(member.getId(), escort.id());

    LoadoutDto copy =
        loadouts
            .copy(member.getId(), escort.id(), new LoadoutCopyRequest("Copy"), NotesAccess.GRANTED)
            .loadout();

    assertThat(sharing().shares())
        .extracting(LoadoutShareDto::loadoutId)
        .containsExactly(escort.id())
        .doesNotContain(copy.id());
  }

  @Test
  void aBan_endsTheShares_andRefusesNewOnes() {
    LoadoutShareDto share = service.share(member.getId(), escort.id());

    assertThat(bans.ban(member.getId()).orElseThrow().of(ShareKind.LOADOUT)).isEqualTo(1);

    assertUnknown(share);
    assertThat(details("LOADOUT_SHARE_ENDED")).containsExactly("endedBy=BAN");
    assertThatThrownBy(() -> service.share(member.getId(), escort.id()))
        .isInstanceOf(SharingRefusedException.class);
  }

  @Test
  void aDormantLoadout_keepsItsShare_butStartsNone() {
    LoadoutDto racing = create("Racing");
    LoadoutShareDto share = service.share(member.getId(), escort.id());
    fixtures.dropPorts(type);
    entityManager.clear();

    assertThat(lookup.open(share.code(), reader)).isNotNull();
    assertThatThrownBy(() -> service.share(member.getId(), racing.id()))
        .isInstanceOf(LoadoutRefusedException.class);
    service.end(member.getId(), escort.id());
    assertUnknown(share);
  }

  @Test
  void deletingTheLoadout_endsItsShare() {
    LoadoutShareDto share = service.share(member.getId(), escort.id());

    loadouts.delete(member.getId(), escort.id(), null);

    assertUnknown(share);
    assertThat(shareCodes.codeOf(new ShareTarget(ShareKind.LOADOUT, escort.id()))).isEmpty();
    assertThat(details("LOADOUT_DELETED"))
        .containsExactly("entries=0 shared=true missionChoices=0");
    assertThat(details("LOADOUT_SHARE_ENDED")).isEmpty();
  }

  @Test
  void aTypeChangeAndALeavingShip_endTheShares_andCountThem() {
    LoadoutShareDto share = service.share(member.getId(), escort.id());

    assertThat(effects.typeChanged(ship.getId()).shares()).isEqualTo(1);

    assertUnknown(share);
    service.share(member.getId(), escort.id());
    assertThat(effects.shipsLeave(List.of(ship.getId())).get(ship.getId()).shares()).isEqualTo(1);
    assertThat(sharing().shares()).isEmpty();
  }

  @Test
  void anUndoneDeletion_bringsTheLoadoutBack_andNoShare() {
    LoadoutShareDto share = service.share(member.getId(), escort.id());
    JsonNode kept = effects.capture(ship.getId());
    effects.shipsLeave(List.of(ship.getId()));
    loadouts.delete(member.getId(), escort.id(), null);
    entityManager.flush();
    entityManager.clear();

    effects.shipRestored(ship.getId(), Objects.requireNonNull(kept));

    LoadoutSharingDto sharing = sharing();
    assertThat(loadouts.view(member.getId(), ship.getId()).loadouts()).hasSize(1);
    assertThat(sharing.shares()).isEmpty();
    assertUnknown(share);
  }

  @Test
  void anAccountsDeletion_countsTheShares() {
    service.share(member.getId(), escort.id());

    erasure.erase(member.getId(), other.getId());

    assertThat(details("LOADOUTS_PURGED_ON_USER_DELETION")).containsExactly("loadouts=1 shares=1");
  }

  /** A write that ends a share. */
  private enum End {
    OWNER,
    DELETION,
    BAN,
    ACCOUNT_DELETION
  }

  @ParameterizedTest
  @EnumSource
  void whatEndsAShare_leavesTheCallersEntitiesManaged_forItsLaterWrites(End end) {
    service.share(member.getId(), escort.id());
    Ship held = entityManager.find(Ship.class, ship.getId());

    switch (end) {
      case OWNER -> service.end(member.getId(), escort.id());
      case DELETION -> loadouts.delete(member.getId(), escort.id(), null);
      case BAN -> administration.set(member.getId());
      case ACCOUNT_DELETION -> erasure.erase(member.getId(), other.getId());
    }

    assertThat(entityManager.contains(held)).isTrue();
    held.setName("Written later");
    entityManager.flush();
    entityManager.clear();
    assertThat(entityManager.find(Ship.class, ship.getId()).getName()).isEqualTo("Written later");
  }

  @Test
  void endingAnOwnersShares_keepsTheChangeOfARowTheCallerReadBefore() {
    LoadoutShareDto share = service.share(member.getId(), escort.id());
    entityManager.flush();
    entityManager.clear();
    User account = entityManager.find(User.class, member.getId());

    assertThat(sharedLoadouts.endSharesOf(member.getId())).isEqualTo(1);
    account.setRank(7);

    entityManager.flush();
    entityManager.clear();
    assertUnknown(share);
    assertThat(entityManager.find(User.class, member.getId()).getRank()).isEqualTo(7);
  }

  private LoadoutDto create(String name) {
    return loadouts.create(member.getId(), ship.getId(), new LoadoutCreateRequest(name, null));
  }

  private LoadoutSharingDto sharing() {
    return loadouts.view(member.getId(), ship.getId()).sharing();
  }

  private void assertUnknown(LoadoutShareDto share) {
    assertThatThrownBy(() -> lookup.open(share.code(), reader))
        .isInstanceOf(NotFoundException.class)
        .hasMessage("Share not found");
  }

  private List<Map<String, Object>> audits() {
    entityManager.flush();
    return fixtures.audits(member.getId());
  }

  private List<String> events() {
    return audits().stream().map(row -> (String) row.get("event_type")).toList();
  }

  private List<String> details(String type) {
    return audits().stream()
        .filter(row -> type.equals(row.get("event_type")))
        .map(row -> (String) row.get("details"))
        .toList();
  }
}
