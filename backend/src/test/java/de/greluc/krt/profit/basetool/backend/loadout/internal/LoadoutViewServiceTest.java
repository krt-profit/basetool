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
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitReason;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFitVerdict;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPartDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import jakarta.persistence.EntityManager;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Covers a loadout read against the current Build (REQ-LOADOUT-003, REQ-LOADOUT-004,
 * REQ-LOADOUT-016, REQ-LOADOUT-024, REQ-LOADOUT-029).
 */
@SpringBootTest
@Transactional
class LoadoutViewServiceTest {

  @Autowired private LoadoutViewService service;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private LoadoutService loadouts;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private HangarFixtures hangar;
  private EquipmentFixtures parts;
  private User member;
  private LoadoutDto loadout;
  private UUID shipId;

  @BeforeEach
  void seed() {
    hangar = HangarFixtures.of(context).withTag("View" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    member = hangar.user("member");
    Ship ship = hangar.ship(member, parts.type);
    shipId = ship.getId();
    loadout =
        loadouts.create(member.getId(), ship.getId(), new LoadoutCreateRequest("Escort", null));
  }

  @Test
  void aLoadoutWithoutEntries_readsAsTheDefaultLoadout_andListsOnlyEquipment() {
    LoadoutViewDto view = view();

    assertThat(view.slots())
        .extracting(ResolvedSlotDto::path)
        .containsExactly(NOSE, NOSE_GUN, SHIELD, "cooler", "wing", "Wing");
    assertThat(view.slots())
        .allSatisfy(slot -> {
          assertThat(slot.origin()).isEqualTo(PartOrigin.DEFAULT);
          assertThat(slot.entry()).isNull();
        });
    assertThat(partAt(NOSE)).isEqualTo(parts.turret);
    assertThat(partAt(NOSE_GUN)).isEqualTo(parts.gun);
    assertThat(slot(NOSE_GUN).parentPath()).isEqualTo(NOSE);
    assertThat(slot(NOSE).parentPath()).isNull();
    assertThat(slot(SHIELD).name().kind()).isEqualTo(LoadoutSlotKind.SHIELD);
    assertThat(slot("cooler").fixed()).isTrue();
    assertThat(view.withoutSlot()).isEmpty();
    assertThat(view.paint()).isNull();
    assertThat(view.dormant()).isFalse();
  }

  @Test
  void portsThatShareAPath_bothShowTheirFactoryPart() {
    assertThat(view().slots())
        .filteredOn(ResolvedSlotDto::pathShared)
        .extracting(slot -> slot.part() == null ? null : slot.part().itemId())
        .containsExactly(null, parts.gun);
  }

  @Test
  void anEmptiedSlot_readsAsEmpty_andNothingBelowItIsLeft() {
    save(entry(NOSE, null), entry(SHIELD, null));

    assertThat(slot(NOSE).part()).isNull();
    assertThat(slot(NOSE).origin()).isEqualTo(PartOrigin.ENTRY);
    assertThat(slot(SHIELD).part()).isNull();
    assertThat(view().slots()).extracting(ResolvedSlotDto::path).doesNotContain(NOSE_GUN);
  }

  @Test
  void belowASwappedPart_itsOwnPortsAreRead() {
    save(entry(NOSE, parts.otherTurret), entry("nose/left", parts.otherGun));

    assertThat(view().slots())
        .extracting(ResolvedSlotDto::path)
        .containsSubsequence(NOSE, "nose/left", "nose/right", SHIELD)
        .doesNotContain(NOSE_GUN);
    assertThat(partAt("nose/left")).isEqualTo(parts.otherGun);
    assertThat(slot("nose/right").part()).isNull();
    assertThat(slot("nose/right").origin()).isEqualTo(PartOrigin.DEFAULT);
  }

  @Test
  void anEntryWithTheFactoryPart_staysWhenANewBuildChangesTheFactoryPart() {
    save(entry(SHIELD, parts.shield));

    parts.changePort(SHIELD, 1, parts.otherShield);
    entityManager.clear();

    assertThat(partAt(SHIELD)).isEqualTo(parts.shield);
    assertThat(slot(SHIELD).origin()).isEqualTo(PartOrigin.ENTRY);
  }

  @Test
  void aPartWhoseFitIsNotCertain_isMarked_andCounts() {
    save(entry(SHIELD, parts.otherShield));
    jdbc.update("DELETE FROM game_item_tags WHERE game_item_id = ?", parts.otherShield);

    ResolvedEntryDto entry = slot(SHIELD).entry();

    assertThat(entry.verdict()).isEqualTo(LoadoutFitVerdict.UNVERIFIED);
    assertThat(entry.reasons()).containsExactly(LoadoutFitReason.ITEM_TAGS_UNKNOWN);
    assertThat(entry.stale()).isFalse();
    assertThat(partAt(SHIELD)).isEqualTo(parts.otherShield);
  }

  @Test
  void aPartThatStoppedFitting_isFlagged_andTheFactoryPartStandsIn() {
    save(entry(SHIELD, parts.otherShield));

    parts.changePort(SHIELD, 4, parts.shield);
    entityManager.clear();

    ResolvedSlotDto slot = slot(SHIELD);
    assertThat(slot.origin()).isEqualTo(PartOrigin.STAND_IN);
    assertThat(slot.part().itemId()).isEqualTo(parts.shield);
    assertThat(slot.entry().stale()).isTrue();
    assertThat(slot.entry().retired()).isFalse();
    assertThat(slot.entry().part().itemId()).isEqualTo(parts.otherShield);
    assertThat(slot.entry().reasons()).containsExactly(LoadoutFitReason.SIZE_OUT_OF_RANGE);
  }

  @Test
  void belowARetiredPart_theFactoryPartsPortsCount_andItsOwnEntriesHaveNoSlot() {
    save(entry(NOSE, parts.otherTurret), entry("nose/left", parts.otherGun));

    parts.retire(parts.otherTurret);
    entityManager.clear();

    assertThat(slot(NOSE).entry().retired()).isTrue();
    assertThat(slot(NOSE).origin()).isEqualTo(PartOrigin.STAND_IN);
    assertThat(partAt(NOSE)).isEqualTo(parts.turret);
    assertThat(partAt(NOSE_GUN)).isEqualTo(parts.gun);
    assertThat(view().withoutSlot())
        .singleElement()
        .satisfies(entry -> {
          assertThat(entry.slot()).isEqualTo("nose/left");
          assertThat(entry.part().itemId()).isEqualTo(parts.otherGun);
        });
  }

  @Test
  void anEntryWhoseSlotIsGone_isListedApart_andCountsAgainWhenTheSlotReturns() {
    LoadoutEquipmentDto saved = save(entry(SHIELD, parts.otherShield));

    parts.dropPort(SHIELD);
    entityManager.clear();
    LoadoutViewDto without = view();
    parts.shipPort(null, SHIELD, "Shield", 1, parts.shield);
    entityManager.clear();

    assertThat(without.slots()).extracting(ResolvedSlotDto::path).doesNotContain(SHIELD);
    assertThat(without.withoutSlot()).extracting(SlotPartDto::slot).containsExactly(SHIELD);
    assertThat(partAt(SHIELD)).isEqualTo(parts.otherShield);
    assertThat(view().withoutSlot()).isEmpty();
    assertThat(equipment.view(member.getId(), loadout.id())).isEqualTo(saved);
  }

  @Test
  void aPaintThatIsRetiredOrLeftTheShipType_isFlagged() {
    savePainted();
    assertThat(view().paint().stale()).isFalse();
    assertThat(view().paint().part().itemId()).isEqualTo(parts.paint);

    parts.retire(parts.paint);
    entityManager.clear();
    assertThat(view().paint().stale()).isTrue();

    jdbc.update("UPDATE game_item SET p4k_hidden_at = NULL WHERE id = ?", parts.paint);
    jdbc.update("DELETE FROM ship_type_paint WHERE game_item_id = ?", parts.paint);
    entityManager.clear();
    assertThat(view().paint().stale()).isTrue();
  }

  @Test
  void aNewBuild_writesNoLoadout() {
    save(entry(SHIELD, parts.otherShield));
    Map<String, Object> before = row();

    parts.importBuild("4.9.0-live.9");
    parts.changePort(SHIELD, 4, parts.shield);
    entityManager.clear();
    view();
    entityManager.flush();

    assertThat(row()).isEqualTo(before);
  }

  @Test
  void aDormantLoadout_readsWithoutSlots() {
    save(entry(SHIELD, parts.otherShield));
    hangar.markConcept(parts.type);
    entityManager.clear();

    LoadoutViewDto view = view();

    assertThat(view.dormant()).isTrue();
    assertThat(view.slots()).isEmpty();
    assertThat(view.withoutSlot()).extracting(SlotPartDto::slot).containsExactly(SHIELD);
  }

  @Test
  void aPreviewWithoutEntries_isTheDefaultLoadout() {
    LoadoutPreviewDto preview = preview(null, List.of());

    assertThat(preview.slots()).isEqualTo(view().slots()).isNotEmpty();
    assertThat(preview.shipTypeId()).isEqualTo(parts.type.getId());
    assertThat(preview.dormant()).isFalse();
    assertThat(preview.paint()).isNull();
    assertThat(preview.withoutSlot()).isEmpty();
  }

  @Test
  void aPreviewOfUnsavedSlots_showsThem_andStoresNothing() {
    LoadoutPreviewDto preview =
        preview(
            parts.paint,
            List.of(new SlotAssignmentDto(NOSE, WeaponAssignment.PILOT)),
            entry(NOSE, parts.otherTurret),
            entry(SHIELD, parts.gun),
            entry("gone", parts.gun));

    assertThat(preview.slots())
        .extracting(ResolvedSlotDto::path)
        .containsSubsequence(NOSE, "nose/left", "nose/right", SHIELD);
    ResolvedSlotDto nose = preview.slots().getFirst();
    assertThat(nose.part().itemId()).isEqualTo(parts.otherTurret);
    assertThat(nose.weaponAssignment()).isEqualTo(WeaponAssignment.PILOT);
    assertThat(preview.slots())
        .filteredOn(slot -> slot.path().equals(SHIELD))
        .singleElement()
        .satisfies(slot -> {
          assertThat(slot.origin()).isEqualTo(PartOrigin.STAND_IN);
          assertThat(slot.entry().stale()).isTrue();
        });
    assertThat(preview.withoutSlot()).extracting(SlotPartDto::slot).containsExactly("gone");
    assertThat(preview.paint().part().itemId()).isEqualTo(parts.paint);
    assertThat(equipment.view(member.getId(), loadout.id()).entries()).isEmpty();
  }

  @Test
  void aPreviewWithAnItemTheCatalogueLacks_isRefusedWithItsSlot() {
    assertThatThrownBy(() -> preview(null, List.of(), entry(SHIELD, UUID.randomUUID())))
        .isInstanceOfSatisfying(
            LoadoutRefusedException.class,
            refusal -> {
              assertThat(refusal.getProblemCode())
                  .isEqualTo(LoadoutProblemCode.LOADOUT_ITEM_UNKNOWN);
              assertThat(refusal.getSlots()).containsExactly(SHIELD);
            });
  }

  @Test
  void aPreviewOfADormantShip_listsEveryEntryWithoutASlot() {
    hangar.markConcept(parts.type);
    entityManager.clear();

    LoadoutPreviewDto preview = preview(null, List.of(), entry(SHIELD, parts.otherShield));

    assertThat(preview.dormant()).isTrue();
    assertThat(preview.slots()).isEmpty();
    assertThat(preview.withoutSlot()).extracting(SlotPartDto::slot).containsExactly(SHIELD);
  }

  @Test
  void aSlot_carriesTheGroupItIsListedUnder() {
    assertThat(slot(NOSE).group()).isEqualTo(LoadoutSlotGroup.WEAPONS);
    assertThat(slot(SHIELD).group()).isEqualTo(LoadoutSlotGroup.DEFENCE);
    assertThat(slot("cooler").group()).isEqualTo(LoadoutSlotGroup.POWER_AND_COOLING);
  }

  @Test
  void theNumberOfQueries_doesNotGrowWithTheSlots() throws Exception {
    save(entry(NOSE, parts.otherTurret));
    long few = queries();

    for (int extra = 0; extra < 20; extra++) {
      parts.shipPort(null, "extra" + extra, "WeaponGun", 2, parts.gun);
    }
    save(
        entry(NOSE, parts.otherTurret),
        entry("nose/left", parts.otherGun),
        entry("nose/right", parts.gun),
        entry("extra1", parts.otherGun),
        entry("extra2", null));

    assertThat(queries()).isEqualTo(few);
  }

  private LoadoutPreviewDto preview(
      @Nullable UUID paint, List<SlotAssignmentDto> assignments, SlotEntryRequest... entries) {
    return service.preview(
        member.getId(),
        shipId,
        new LoadoutPreviewRequest(Arrays.asList(entries), paint, assignments));
  }

  private long queries() throws Exception {
    entityManager.flush();
    entityManager.clear();
    return StatementCounter.preparedBy(this::view);
  }

  private Map<String, Object> row() {
    return jdbc.queryForMap("SELECT * FROM ship_loadout WHERE id = ?", loadout.id());
  }

  private UUID partAt(String path) {
    return slot(path).part().itemId();
  }

  private ResolvedSlotDto slot(String path) {
    return view().slots().stream()
        .filter(slot -> slot.path().equals(path))
        .findFirst()
        .orElseThrow();
  }

  private LoadoutViewDto view() {
    return service.view(member.getId(), loadout.id());
  }

  private LoadoutEquipmentDto save(SlotEntryRequest... entries) {
    return save(null, entries);
  }

  private void savePainted() {
    save(parts.paint);
  }

  private LoadoutEquipmentDto save(@Nullable UUID paint, SlotEntryRequest... entries) {
    LoadoutEquipmentDto saved =
        equipment.save(
            member.getId(),
            loadout.id(),
            new LoadoutEquipmentRequest(
                view().equipmentVersion(), Arrays.asList(entries), paint, List.of()));
    entityManager.flush();
    entityManager.clear();
    return saved;
  }

  private static SlotEntryRequest entry(String slot, @Nullable UUID item) {
    return EquipmentFixtures.entry(slot, item);
  }
}
