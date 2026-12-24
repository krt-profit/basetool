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
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.NOSE_GUN;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.SHIELD;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.entry;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.stored;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.RetiredGameItemException;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCopyRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;

/**
 * Covers saving the slots and the paint of a loadout (REQ-LOADOUT-003, REQ-LOADOUT-004,
 * REQ-LOADOUT-005, REQ-LOADOUT-011, REQ-LOADOUT-013, REQ-LOADOUT-015, REQ-LOADOUT-045).
 */
@SpringBootTest
@Transactional
class LoadoutEquipmentServiceTest {

  private static final String LINK = "https://www.erkul.games/loadout/ZzzCodeZzz";

  @Autowired private LoadoutEquipmentService service;
  @Autowired private LoadoutService loadouts;
  @Autowired private ActiveLoadoutService activeLoadouts;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private EquipmentFixtures parts;
  private User member;
  private Ship ship;
  private LoadoutDto loadout;

  @BeforeEach
  void seed() {
    HangarFixtures hangar = HangarFixtures.of(context).withTag("Equipment" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    parts.importBuild("4.4.0-live.1");
    member = hangar.user("member");
    ship = hangar.ship(member, parts.type);
    loadout =
        loadouts.create(member.getId(), ship.getId(), new LoadoutCreateRequest("Escort", LINK));
  }

  @Test
  void aNewLoadout_setsNothing() {
    LoadoutEquipmentDto view = view();

    assertThat(view.entries()).isEmpty();
    assertThat(view.paintItemId()).isNull();
    assertThat(view.buildVersion()).isNull();
    assertThat(view.equipmentVersion()).isZero();
  }

  @Test
  void aSave_storesPartsEmptySlotsAndFactoryParts_inTheCataloguesSpelling() {
    LoadoutEquipmentDto saved =
        save(
            0,
            parts.paint,
            entry("NOSE", parts.turret),
            entry("Nose/Gun", parts.otherGun),
            entry(SHIELD, null));

    assertThat(saved.entries())
        .containsExactly(
            stored(NOSE, parts.turret), stored(NOSE_GUN, parts.otherGun), stored(SHIELD, null));
    assertThat(saved.paintItemId()).isEqualTo(parts.paint);
    assertThat(saved.equipmentVersion()).isEqualTo(1);
    assertThat(view()).isEqualTo(saved);
  }

  @Test
  void aSave_replacesEmptiesAndResets_andRecordsOnlyHowMany() {
    save(0, null, entry(NOSE, parts.turret), entry(NOSE_GUN, parts.gun));
    save(1, parts.paint, entry(NOSE_GUN, null), entry(SHIELD, parts.otherShield));

    assertThat(view().entries())
        .containsExactly(stored(NOSE_GUN, null), stored(SHIELD, parts.otherShield));
    List<Map<String, Object>> rows = audits("LOADOUT_EQUIPMENT_CHANGED");
    assertThat(rows)
        .extracting(row -> row.get("details"))
        .containsExactly(
            "set=2 emptied=0 reset=0 paintChanged=false assignmentChanged=false version=1",
            "set=1 emptied=1 reset=1 paintChanged=true assignmentChanged=false version=2");
    assertThat(rows)
        .allSatisfy(row ->
            assertThat(row)
                .containsEntry("subject_id", loadout.id())
                .containsEntry("target_user_id", member.getId())
                .containsEntry("subject_label", parts.type.getName()));
    assertThat(fixtures().audits(member.getId()).toString())
        .doesNotContain("Escort", "erkul", NOSE_GUN, parts.otherShield.toString());
  }

  @Test
  void aSaveThatChangesNothing_writesAndRecordsNothing() {
    LoadoutEquipmentDto saved = save(0, parts.paint, entry(SHIELD, parts.otherShield));
    parts.importBuild("4.4.1-live.2");

    assertThat(save(1, parts.paint, entry("SHIELD", parts.otherShield))).isEqualTo(saved);

    assertThat(audits("LOADOUT_EQUIPMENT_CHANGED")).hasSize(1);
  }

  @Test
  void aStaleCounter_isRefused_whileTheLabelHasItsOwn() {
    save(0, null, entry(SHIELD, null));

    assertThatThrownBy(() -> save(0, null, entry(SHIELD, parts.shield)))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    assertThat(relabel("Racing").labelVersion()).isEqualTo(1);
    assertThat(save(1, null).entries()).isEmpty();
  }

  @Test
  void onlyASaveOfTheEquipment_stampsTheBuild() {
    assertThat(save(0, null, entry(SHIELD, null)).buildVersion()).isEqualTo("4.4.0-live.1");
    parts.importBuild("4.4.1-live.2");

    relabel("Racing");
    activeLoadouts.change(member.getId(), ship.getId(), new ActiveLoadoutRequest(loadout.id(), 0L));

    assertThat(view().buildVersion()).isEqualTo("4.4.0-live.1");
    assertThat(save(1, parts.paint, entry(SHIELD, null)).buildVersion()).isEqualTo("4.4.1-live.2");
  }

  @Test
  void aPartThatDoesNotFit_isRefusedWithItsSlot_andNothingIsSaved() {
    refused(
        LoadoutProblemCode.LOADOUT_PART_DOES_NOT_FIT,
        List.of(NOSE_GUN),
        () -> save(0, null, entry(NOSE_GUN, parts.bigGun), entry(SHIELD, null)));
    refused(
        LoadoutProblemCode.LOADOUT_PART_DOES_NOT_FIT,
        List.of(SHIELD),
        () -> save(0, null, entry(SHIELD, parts.gun)));

    assertThat(view().entries()).isEmpty();
  }

  @Test
  void aPartWhoseFitIsNotCertain_isSaved() {
    jdbc.update("DELETE FROM game_item_tags WHERE game_item_id = ?", parts.otherShield);

    assertThat(save(0, null, entry(SHIELD, parts.otherShield)).entries()).hasSize(1);
  }

  @Test
  void belowASwappedPart_itsOwnPortsDecide() {
    refused(
        LoadoutProblemCode.LOADOUT_SLOT_NOT_SETTABLE,
        List.of(NOSE_GUN),
        () -> save(0, null, entry(NOSE, parts.otherTurret), entry(NOSE_GUN, parts.otherGun)));
    refused(
        LoadoutProblemCode.LOADOUT_PART_DOES_NOT_FIT,
        List.of("nose/left"),
        () -> save(0, null, entry(NOSE, parts.otherTurret), entry("nose/left", parts.bigGun)));

    assertThat(
            save(0, null, entry(NOSE, parts.otherTurret), entry("nose/left", parts.otherGun))
                .entries())
        .hasSize(2);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "wing",
        "WING",
        "tail",
        "seat",
        "display",
        "battery",
        "paint",
        "nowhere",
        "nose/nowhere"
      })
  void aPathThatIsNoSlotAMemberCanSet_isRefused(String slot) {
    refused(
        LoadoutProblemCode.LOADOUT_SLOT_NOT_SETTABLE,
        List.of(slot),
        () -> save(0, null, entry(slot, parts.otherGun)));
    refused(
        LoadoutProblemCode.LOADOUT_SLOT_NOT_SETTABLE,
        List.of(slot),
        () -> save(0, null, entry(slot, null)));
  }

  @Test
  void aFixedSlot_takesOnlyItsFactoryPart() {
    refused(
        LoadoutProblemCode.LOADOUT_PART_DOES_NOT_FIT,
        List.of("cooler"),
        () -> save(0, null, entry("cooler", null)));

    assertThat(save(0, null, entry("cooler", parts.cooler)).entries()).hasSize(1);
  }

  @Test
  void aStaleEntry_blocksNoOtherChange_butIsRefusedAnew() {
    save(0, parts.paint, entry(NOSE_GUN, parts.otherGun), entry(SHIELD, parts.otherShield));
    parts.retire(parts.otherGun);
    parts.retire(parts.paint);
    parts.changePort(SHIELD, 4, parts.shield);
    entityManager.clear();

    assertThat(
            save(
                    1,
                    parts.paint,
                    entry(NOSE_GUN, parts.otherGun),
                    entry(SHIELD, parts.otherShield),
                    entry(NOSE, parts.turret))
                .entries())
        .hasSize(3);
    save(2, null);
    assertThatThrownBy(() -> save(3, null, entry(NOSE_GUN, parts.otherGun)))
        .isInstanceOf(RetiredGameItemException.class);
    assertThatThrownBy(() -> save(3, parts.paint)).isInstanceOf(RetiredGameItemException.class);
  }

  @Test
  void aRetiredFactoryPart_canStillBeSet() {
    parts.retire(parts.shield);
    entityManager.clear();

    assertThat(save(0, null, entry(SHIELD, parts.shield)).entries()).hasSize(1);
  }

  @Test
  void aPaintOfAnotherShipType_isRefused() {
    refused(
        LoadoutProblemCode.LOADOUT_PAINT_NOT_OF_SHIP_TYPE,
        List.of(),
        () -> save(0, parts.foreignPaint));
    refused(
        LoadoutProblemCode.LOADOUT_PAINT_NOT_OF_SHIP_TYPE,
        List.of(),
        () -> save(0, parts.otherGun));
  }

  @Test
  void anItemTheCatalogueLacks_andASlotNamedTwice_areRefused() {
    assertThatThrownBy(() -> save(0, null, entry(SHIELD, UUID.randomUUID())))
        .isInstanceOf(NotFoundException.class);
    assertThatThrownBy(() -> save(0, UUID.randomUUID())).isInstanceOf(NotFoundException.class);
    assertThatThrownBy(() -> save(0, null, entry(SHIELD, null), entry("Shield", null)))
        .isInstanceOf(BadRequestException.class);
  }

  @Test
  void aCopy_takesTheEquipmentAlong_andADeletionRecordsItsSize() {
    LoadoutEquipmentDto source =
        save(0, parts.paint, entry(NOSE, parts.turret), entry(SHIELD, null));
    parts.importBuild("4.4.1-live.2");

    LoadoutDto copy =
        loadouts.copy(member.getId(), loadout.id(), new LoadoutCopyRequest("Escort 2"));

    LoadoutEquipmentDto copied = service.view(member.getId(), copy.id());
    assertThat(copied.entries()).isEqualTo(source.entries());
    assertThat(copied.paintItemId()).isEqualTo(parts.paint);
    assertThat(copied.buildVersion()).isEqualTo("4.4.0-live.1");
    assertThat(copied.equipmentVersion()).isZero();
    loadouts.delete(member.getId(), copy.id());
    assertThat(audits("LOADOUT_CREATED"))
        .extracting(row -> row.get("details"))
        .containsExactly("origin=CREATED entries=0", "origin=COPIED entries=2");
    assertThat(audits("LOADOUT_DELETED"))
        .extracting(row -> row.get("details"))
        .containsExactly("entries=2");
    assertThat(view()).isEqualTo(source);
  }

  @Test
  void aDormantLoadout_isReadButNotSaved() {
    LoadoutEquipmentDto saved = save(0, null, entry(SHIELD, null));
    jdbc.update("DELETE FROM ship_type_loadout_port WHERE ship_type_id = ?", parts.type.getId());

    assertThat(view()).isEqualTo(saved);
    refused(LoadoutProblemCode.LOADOUT_SHIP_TYPE_CARRIES_NONE, List.of(), () -> save(1, null));
  }

  private LoadoutEquipmentDto view() {
    return service.view(member.getId(), loadout.id());
  }

  private LoadoutEquipmentDto save(
      long version, @Nullable UUID paint, SlotEntryRequest... entries) {
    return service.save(
        member.getId(),
        loadout.id(),
        new LoadoutEquipmentRequest(version, Arrays.asList(entries), paint, List.of()));
  }

  private LoadoutDto relabel(String name) {
    return loadouts.changeLabel(
        member.getId(), loadout.id(), new LoadoutLabelRequest(name, LINK, 0L));
  }

  private static SlotEntryRequest entry(String slot, @Nullable UUID item) {
    return EquipmentFixtures.entry(slot, item);
  }

  private LoadoutFixtures fixtures() {
    return LoadoutFixtures.of(context);
  }

  private List<Map<String, Object>> audits(String eventType) {
    entityManager.flush();
    return fixtures().audits(member.getId()).stream()
        .filter(row -> eventType.equals(row.get("event_type")))
        .toList();
  }

  private static void refused(LoadoutProblemCode code, List<String> slots, ThrowingCallable call) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(
            LoadoutRefusedException.class,
            refusal -> {
              assertThat(refusal.getProblemCode()).isEqualTo(code);
              assertThat(refusal.extraProperties())
                  .isEqualTo(slots.isEmpty() ? Map.of() : Map.of("slots", slots));
            });
  }
}
