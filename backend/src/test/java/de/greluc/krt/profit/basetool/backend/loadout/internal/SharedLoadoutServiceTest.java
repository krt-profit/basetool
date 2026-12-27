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

import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.NOSE;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.SHIELD;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareTarget;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingBans;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Covers what a share shows and when its open pages hear of a change (REQ-LOADOUT-038). */
@SpringBootTest
@Transactional
class SharedLoadoutServiceTest {

  private static final Set<String> PRIVATE_FIELDS =
      Set.of(
          "acquisition",
          "blueprintGuid",
          "blueprintGone",
          "blueprintOwned",
          "qualities",
          "erkulUrl",
          "note",
          "notes",
          "shipId",
          "shipName",
          "owner");

  private static final List<SlotAssignmentDto> OWN_GROUP =
      List.of(new SlotAssignmentDto(NOSE, WeaponAssignment.OWN_GROUP));

  @Autowired private SharedLoadoutService service;
  @Autowired private LoadoutShareService sharing;
  @Autowired private LoadoutService loadouts;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private LoadoutNoteService notes;
  @Autowired private LoadoutCalculationService calculation;
  @Autowired private ShareCodes shareCodes;
  @Autowired private SharingBans bans;
  @Autowired private JsonMapper json;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationContext context;
  @MockitoSpyBean private LiveSyncPublisher publisher;

  private final UUID reader = UUID.randomUUID();
  private HangarFixtures hangar;
  private EquipmentFixtures parts;
  private User member;
  private UUID ship;
  private UUID loadout;
  private String code;
  private UUID shieldBlueprint;

  @BeforeEach
  void seed() {
    hangar = HangarFixtures.of(context).withTag("Shared" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    member = hangar.user("member");
    ship = hangar.ship(member, parts.type).getId();
    loadout =
        loadouts
            .create(
                member.getId(),
                ship,
                new LoadoutCreateRequest("Escort", "https://www.erkul.games/loadout/geheim"))
            .id();
    code = sharing.share(member.getId(), loadout).code();
    shieldBlueprint =
        new RecipeFixtures(context)
            .recipe(
                parts.otherShield,
                1,
                null,
                BlueprintStatProperty.SHIELD_MAX_HEALTH.getPropertyKey())
            .getP4kUuid();
  }

  @Test
  void aShare_showsTheBuild_andNothingOfHowTheOwnerGotIt() {
    save(
        0,
        new SlotEntryRequest(
            SHIELD,
            parts.otherShield,
            Acquisition.CRAFTED,
            null,
            List.of(RecipeFixtures.quality(0, 900))));
    notes.create(member.getId(), loadout, new LoadoutNoteCreateRequest(SHIELD, "Geheimnis"));

    SharedLoadoutDto shared = read();

    assertThat(shared.name()).isEqualTo("Escort");
    assertThat(shared.shipTypeId()).isEqualTo(parts.type.getId());
    assertThat(slot(shared, SHIELD).entry().part().itemId()).isEqualTo(parts.otherShield);
    assertThat(slot(shared, NOSE).weaponAssignment()).isEqualTo(WeaponAssignment.PILOT);
    JsonNode answer = json.valueToTree(shared);
    assertThat(names(answer)).doesNotContainAnyElementsOf(PRIVATE_FIELDS);
    assertThat(answer.toString())
        .doesNotContain("geheim")
        .doesNotContain("Geheimnis")
        .doesNotContain("CRAFTED")
        .doesNotContainPattern("(?<![\\w-])900(?![\\w-])")
        .doesNotContain(member.getId().toString())
        .doesNotContain(ship.toString());
    assertThat(shared.toString()).doesNotContain(code);
  }

  @Test
  void theValues_areThoseOfAnUncraftedLoadout() {
    new PartValueFixtures(entityManager)
        .stat(parts.otherShield, BlueprintStatProperty.SHIELD_MAX_HEALTH, 5000.0);
    entityManager.flush();
    save(
        0,
        new SlotEntryRequest(
            SHIELD,
            parts.otherShield,
            Acquisition.CRAFTED,
            shieldBlueprint,
            List.of(RecipeFixtures.quality(0, 900))));

    LoadoutCalculationDto plain =
        calculation.calculate(
            member.getId(),
            ship,
            new LoadoutCalculationRequest(
                List.of(entry(SHIELD, parts.otherShield)), assignments()));

    SharedCalculationDto shared = Objects.requireNonNull(read().calculation());
    assertThat(shared.values()).isEqualTo(plain.values());
    assertThat(shared.formulaVersion()).isEqualTo(plain.formulaVersion());
  }

  @Test
  void theStandardValues_areThoseOfTheDefaultLoadout_withTheSameAssignment() {
    save(0, entry(SHIELD, parts.otherShield));

    LoadoutCalculationDto standard =
        calculation.calculate(
            member.getId(), ship, new LoadoutCalculationRequest(List.of(), assignments()));

    SharedCalculationDto shared = Objects.requireNonNull(read().calculation());
    assertThat(shared.standard()).isEqualTo(standard.values()).isNotEqualTo(shared.values());
  }

  @Test
  void aSlotDeviates_onlyWithAnotherPartThanTheFactoryOne() {
    assertThat(read().slots()).isNotEmpty().noneMatch(SharedSlotDto::deviates);

    save(0, entry(SHIELD, parts.shield));
    assertThat(slot(read(), SHIELD).deviates()).isFalse();

    save(1, entry(SHIELD, parts.otherShield));
    assertThat(slot(read(), SHIELD).deviates()).isTrue();
    assertThat(slot(read(), NOSE).deviates()).isFalse();

    save(2, entry(SHIELD, null));
    assertThat(slot(read(), SHIELD).deviates()).isTrue();
  }

  @Test
  void anOwnLoadoutOfTheType_isTheBasis_withoutItsQuality_atTheAssignmentOnView() {
    new PartValueFixtures(entityManager)
        .stat(parts.otherShield, BlueprintStatProperty.SHIELD_MAX_HEALTH, 5000.0);
    entityManager.flush();
    save(0, entry(SHIELD, null));
    User other = hangar.user("reader");
    UUID own =
        stored(
            other,
            parts.type,
            new SlotEntryRequest(
                SHIELD,
                parts.otherShield,
                Acquisition.CRAFTED,
                shieldBlueprint,
                List.of(RecipeFixtures.quality(0, 1000))),
            OWN_GROUP);
    entityManager.clear();

    SharedLoadoutDto shared = service.read(code, other.getId(), false, own);

    LoadoutCalculationDto plain =
        calculation.calculate(
            member.getId(),
            ship,
            new LoadoutCalculationRequest(
                List.of(entry(SHIELD, parts.otherShield)), assignments()));
    LoadoutValuesDto basis = Objects.requireNonNull(shared.basis());
    assertThat(basis).isEqualTo(plain.values());
    assertThat(basis.defence().shieldCapacity().value()).isEqualTo(5000.0);
    assertThat(read().basis()).isNull();
  }

  @Test
  void aLoadoutOfAnotherMemberOrType_isNoBasis_likeAnUnknownOne() {
    User other = hangar.user("reader");
    UUID foreign = stored(hangar.user("stranger"), parts.type, entry(SHIELD, null), OWN_GROUP);
    UUID otherType =
        stored(
            other,
            LoadoutFixtures.of(context).withPorts(hangar.shipType("Other type", true)),
            entry("hardpoint_shield", null),
            List.of());

    for (UUID none : List.of(foreign, otherType, loadout, UUID.randomUUID())) {
      SharedLoadoutDto shared = service.read(code, other.getId(), false, none);
      assertThat(shared.basis()).isNull();
      assertThat(shared.calculation()).isNotNull();
    }
  }

  @Test
  void onlyAnAdministrator_readsTheOwner() {
    SharedLoadoutDto shared = service.read(code, reader, true, null);

    assertThat(shared.owner())
        .isEqualTo(new SharedLoadoutOwnerDto(member.getId(), member.getEffectiveName(), 0));
    assertThat(read().owner()).isNull();
  }

  @Test
  void entriesWithoutASlot_showAsACountOnly() {
    save(0, entry(SHIELD, parts.otherShield));
    parts.dropPort(SHIELD);
    entityManager.clear();

    SharedLoadoutDto shared = read();

    assertThat(shared.entriesWithoutSlot()).isEqualTo(1);
    assertThat(json.valueToTree(shared).toString()).doesNotContain(parts.otherShield.toString());
  }

  @Test
  void aDormantLoadout_saysSo_andShowsNoSlot() {
    save(0, entry(SHIELD, parts.otherShield));
    LoadoutFixtures.of(context).dropPorts(parts.type);
    entityManager.clear();

    SharedLoadoutDto shared = read();

    assertThat(shared.dormant()).isTrue();
    assertThat(shared.slots()).isEmpty();
    assertThat(shared.entriesWithoutSlot()).isZero();
    assertThat(shared.calculation()).isNull();
    assertThat(shared.paint()).isNull();
  }

  @Test
  void theCodeOfARoute_answersLikeAnUnknownOne() {
    String route =
        shareCodes
            .share(new ShareTarget(ShareKind.ROUTE, UUID.randomUUID()), member.getId())
            .value();

    for (String unknown : List.of(route, "R0000000000", "")) {
      assertThatThrownBy(() -> service.read(unknown, reader, false, null))
          .isInstanceOf(NotFoundException.class)
          .hasMessage("Share not found");
    }
  }

  @Test
  void theRoom_admitsWhoReadTheCode_andRefusesEveryOtherIdAlike() {
    UUID shareId = read().shareId();
    ShareTarget route = new ShareTarget(ShareKind.ROUTE, UUID.randomUUID());
    shareCodes.share(route, member.getId());
    UUID routeShare =
        shareCodes.shareIdsOf(ShareKind.ROUTE, List.of(route.id())).values().iterator().next();

    assertThatCode(() -> service.requireRunning(shareId)).doesNotThrowAnyException();
    for (UUID other : List.of(loadout, routeShare, UUID.randomUUID())) {
      assertRefused(other);
    }
  }

  /** What ends a share. */
  private enum End {
    OWNER,
    DELETION,
    BAN
  }

  @ParameterizedTest
  @EnumSource
  void afterTheEnd_theRoomIsClosed_andHearsNothingOfALaterShare(End end) {
    UUID ended = read().shareId();
    UUID later =
        loadouts.create(member.getId(), ship, new LoadoutCreateRequest("Racing", null)).id();
    clearInvocations(publisher);

    switch (end) {
      case OWNER -> sharing.end(member.getId(), loadout);
      case DELETION -> loadouts.delete(member.getId(), loadout, null);
      case BAN -> bans.ban(member.getId());
    }

    verify(publisher).publishAfterCommit(eq(room(ended)), eq(List.of("share")));
    assertRefused(ended);
    clearInvocations(publisher);
    bans.lift(member.getId());
    UUID next = end == End.DELETION ? later : loadout;
    code = sharing.share(member.getId(), next).code();
    UUID running = read().shareId();
    equipment.save(
        member.getId(),
        next,
        new LoadoutEquipmentRequest(0L, List.of(entry(SHIELD, null)), null, assignments()));
    assertThat(running).isNotEqualTo(ended);
    verify(publisher).publishAfterCommit(eq(room(running)), eq(List.of("share")));
    verify(publisher, never()).publishAfterCommit(eq(room(ended)), any());
  }

  @Test
  void aChangeAndTheEnd_reachTheRoomOfTheShare_andNoOtherLoadouts() {
    UUID unshared =
        loadouts.create(member.getId(), ship, new LoadoutCreateRequest("Racing", null)).id();
    UUID room = read().shareId();
    clearInvocations(publisher);

    equipment.save(
        member.getId(),
        unshared,
        new LoadoutEquipmentRequest(0L, List.of(entry(SHIELD, null)), null, List.of()));
    verify(publisher, never())
        .publishAfterCommit(
            argThat(topic -> topic.topicClass() == LiveSyncTopicClass.LOADOUT_SHARE), any());

    save(0, entry(SHIELD, null));
    assertAnnounced(room);
    loadouts.changeLabel(member.getId(), loadout, new LoadoutLabelRequest("Convoy", null, 0L));
    assertAnnounced(room);
    sharing.end(member.getId(), loadout);
    assertAnnounced(room);
  }

  private @NotNull UUID stored(
      @NotNull User owner,
      @NotNull ShipType type,
      @NotNull SlotEntryRequest entry,
      @NotNull List<SlotAssignmentDto> assignments) {
    UUID stored =
        loadouts
            .create(
                owner.getId(),
                hangar.ship(owner, type).getId(),
                new LoadoutCreateRequest("Own", null))
            .id();
    equipment.save(
        owner.getId(), stored, new LoadoutEquipmentRequest(0L, List.of(entry), null, assignments));
    return stored;
  }

  private void assertAnnounced(@NotNull UUID shareId) {
    verify(publisher).publishAfterCommit(eq(room(shareId)), eq(List.of("share")));
    clearInvocations(publisher);
  }

  private void assertRefused(@NotNull UUID shareId) {
    assertThatThrownBy(() -> service.requireRunning(shareId))
        .isInstanceOf(NotFoundException.class)
        .hasMessage("Share not found");
  }

  private static @NotNull LiveSyncTopic room(@NotNull UUID shareId) {
    return LiveSyncTopic.of(LiveSyncTopicClass.LOADOUT_SHARE, shareId);
  }

  private @NotNull SharedLoadoutDto read() {
    return service.read(code, reader, false, null);
  }

  private void save(long seen, @NotNull SlotEntryRequest entry) {
    equipment.save(
        member.getId(),
        loadout,
        new LoadoutEquipmentRequest(seen, List.of(entry), null, assignments()));
  }

  private static @NotNull List<SlotAssignmentDto> assignments() {
    return List.of(new SlotAssignmentDto(NOSE, WeaponAssignment.PILOT));
  }

  private static @NotNull SharedSlotDto slot(
      @NotNull SharedLoadoutDto shared, @NotNull String path) {
    return shared.slots().stream()
        .filter(slot -> slot.path().equals(path))
        .findFirst()
        .orElseThrow();
  }

  private static @NotNull Set<String> names(@NotNull JsonNode node) {
    Set<String> names = new TreeSet<>(node.propertyNames());
    node.forEach(child -> names.addAll(names(child)));
    return names;
  }
}
