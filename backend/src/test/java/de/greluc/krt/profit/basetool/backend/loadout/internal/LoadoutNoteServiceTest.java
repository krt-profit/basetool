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

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCopyRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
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

/** Covers the private notes on the slots of a loadout (REQ-LOADOUT-009, REQ-LOADOUT-046). */
@SpringBootTest
@Transactional
class LoadoutNoteServiceTest {

  private static final String TEXT = "Von Zzz gekauft";

  @Autowired private LoadoutNoteService service;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private LoadoutService loadouts;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private EquipmentFixtures parts;
  private User member;
  private LoadoutDto loadout;

  @BeforeEach
  void seed() {
    HangarFixtures hangar = HangarFixtures.of(context).withTag("Noted" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    member = hangar.user("member");
    loadout =
        loadouts.create(
            member.getId(),
            hangar.ship(member, parts.type).getId(),
            new LoadoutCreateRequest("Escort", null));
  }

  @Test
  void aNote_isWrittenChangedAndDeleted_inTheCataloguesSpelling() {
    LoadoutNoteDto written = write("Shield", TEXT);

    assertThat(written.slot()).isEqualTo(SHIELD);
    assertThat(written.text()).isEqualTo(TEXT);
    assertThat(written.withoutSlot()).isFalse();
    assertThat(notes()).containsExactly(written);

    LoadoutNoteDto changed = change(written, "Neu");
    assertThat(changed.text()).isEqualTo("Neu");
    assertThat(changed.version()).isEqualTo(written.version() + 1);
    assertThat(notes()).containsExactly(changed);

    service.delete(member.getId(), loadout.id(), changed.id(), changed.version());
    assertThat(notes()).isEmpty();
  }

  @Test
  void aSlotWithoutAnEntry_anEmptiedOne_andAFixedOne_canCarryANote() {
    equip(0, entry(NOSE_GUN, null));

    write(NOSE_GUN, TEXT);
    write(SHIELD, TEXT);
    write("cooler", TEXT);

    assertThat(notes()).hasSize(3).noneMatch(LoadoutNoteDto::withoutSlot);
  }

  @ParameterizedTest
  @ValueSource(strings = {"wing", "tail", "seat", "nowhere", "nose/nowhere"})
  void aPathThatIsNoSettableSlot_takesNoNote(String slot) {
    assertThatThrownBy(() -> write(slot, TEXT))
        .isInstanceOfSatisfying(
            LoadoutRefusedException.class,
            refusal -> {
              assertThat(refusal.getProblemCode())
                  .isEqualTo(LoadoutProblemCode.LOADOUT_SLOT_NOT_SETTABLE);
              assertThat(refusal.getSlots()).containsExactly(slot);
            });
  }

  @Test
  void aNote_staysThroughASwapOfThePart_andAReset() {
    LoadoutNoteDto note = write(NOSE, TEXT);

    equip(0, entry(NOSE, parts.otherTurret));
    assertThat(notes()).containsExactly(note);
    equip(1);

    assertThat(notes()).containsExactly(note);
  }

  @Test
  void aNoteWhoseSlotIsGone_isKeptWithoutASlot_untilTheSlotReturns() {
    LoadoutNoteDto note = write(NOSE_GUN, TEXT);

    equip(0, entry(NOSE, parts.otherTurret));
    assertThat(notes()).singleElement().matches(LoadoutNoteDto::withoutSlot);
    assertThat(change(notes().getFirst(), "Ohne Slot").withoutSlot()).isTrue();

    equip(1);
    assertThat(notes())
        .containsExactly(new LoadoutNoteDto(note.id(), NOSE_GUN, "Ohne Slot", 1, false));
  }

  @Test
  void aNote_staysThroughABuildThatRemovesTheSlot_andCanBeDeleted() {
    LoadoutNoteDto note = write(SHIELD, TEXT);
    parts.dropPort(SHIELD);

    assertThat(notes())
        .containsExactly(new LoadoutNoteDto(note.id(), SHIELD, TEXT, note.version(), true));

    service.delete(member.getId(), loadout.id(), note.id(), note.version());
    assertThat(notes()).isEmpty();
  }

  @Test
  void aStaleWrite_andASecondNoteOnASlot_areRefused_andOtherNotesAreNot() {
    LoadoutNoteDto shield = write(SHIELD, TEXT);
    LoadoutNoteDto nose = write(NOSE, TEXT);
    change(shield, "Neu");

    assertThatThrownBy(() -> change(shield, "Alt"))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    assertThatThrownBy(
            () -> service.delete(member.getId(), loadout.id(), shield.id(), shield.version()))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    assertThatThrownBy(() -> write("SHIELD", TEXT))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    assertThat(change(nose, "Neu").text()).isEqualTo("Neu");
  }

  @Test
  void noWriteOfANote_changesTheLoadout_orLeavesAnAuditRow() {
    entityManager.flush();
    int rows = LoadoutFixtures.of(context).audits(member.getId()).size();
    LoadoutEquipmentDto before = equipment.view(member.getId(), loadout.id());

    LoadoutNoteDto note = change(write(SHIELD, TEXT), "Neu");
    service.delete(member.getId(), loadout.id(), note.id(), note.version());
    entityManager.flush();

    assertThat(LoadoutFixtures.of(context).audits(member.getId())).hasSize(rows);
    assertThat(equipment.view(member.getId(), loadout.id())).isEqualTo(before);
  }

  @Test
  void noOtherAnswerAndNoAuditRow_carriesTheText() {
    write(SHIELD, TEXT);
    LoadoutEquipmentDto saved = equip(0, entry(SHIELD, null));
    loadouts
        .copy(member.getId(), loadout.id(), new LoadoutCopyRequest("Escort 2"), NotesAccess.GRANTED)
        .loadout();
    entityManager.flush();

    assertThat(saved.toString()).doesNotContain(TEXT);
    assertThat(loadouts.view(member.getId(), loadout(loadout.id())).toString())
        .doesNotContain(TEXT);
    assertThat(LoadoutFixtures.of(context).audits(member.getId()).toString()).doesNotContain(TEXT);
  }

  @Test
  void aCopy_takesTheNotesAlong_andADeletionRemovesOnlyItsOwn() {
    write(SHIELD, TEXT);

    LoadoutDto copy =
        loadouts
            .copy(
                member.getId(),
                loadout.id(),
                new LoadoutCopyRequest("Escort 2"),
                NotesAccess.GRANTED)
            .loadout();
    List<LoadoutNoteDto> copied = service.view(member.getId(), copy.id()).notes();
    assertThat(copied)
        .extracting(LoadoutNoteDto::slot, LoadoutNoteDto::text)
        .containsExactly(org.assertj.core.groups.Tuple.tuple(SHIELD, TEXT));

    loadouts.delete(member.getId(), copy.id(), null);
    entityManager.flush();
    assertThat(count(copy.id())).isZero();
    assertThat(count(loadout.id())).isEqualTo(1);
  }

  @Test
  void aDormantLoadout_listsItsNotesWithoutASlot_andRefusesEveryWrite() {
    LoadoutNoteDto note = write(SHIELD, TEXT);
    jdbc.update("DELETE FROM ship_type_loadout_port WHERE ship_type_id = ?", parts.type.getId());

    assertThat(notes()).singleElement().matches(LoadoutNoteDto::withoutSlot);
    List.<Runnable>of(
            () -> write(NOSE, TEXT),
            () -> change(note, "Neu"),
            () -> service.delete(member.getId(), loadout.id(), note.id(), note.version()))
        .forEach(write ->
            assertThatThrownBy(write::run)
                .isInstanceOfSatisfying(
                    LoadoutRefusedException.class,
                    refusal ->
                        assertThat(refusal.getProblemCode())
                            .isEqualTo(LoadoutProblemCode.LOADOUT_SHIP_TYPE_CARRIES_NONE)));
  }

  @Test
  void aNoteOfAnotherLoadout_isNotFound() {
    LoadoutNoteDto note = write(SHIELD, TEXT);
    LoadoutDto copy =
        loadouts
            .copy(
                member.getId(),
                loadout.id(),
                new LoadoutCopyRequest("Escort 2"),
                NotesAccess.GRANTED)
            .loadout();

    assertThatThrownBy(() -> service.delete(member.getId(), copy.id(), note.id(), note.version()))
        .isInstanceOf(NotFoundException.class);
    assertThatThrownBy(() ->
            service.change(
                member.getId(),
                copy.id(),
                note.id(),
                new LoadoutNoteRequest("Neu", note.version())))
        .isInstanceOf(NotFoundException.class);
  }

  private UUID loadout(UUID loadoutId) {
    return jdbc.queryForObject(
        "SELECT ship_id FROM ship_loadout WHERE id = ?", UUID.class, loadoutId);
  }

  private long count(UUID loadoutId) {
    Long found =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM ship_loadout_note WHERE loadout_id = ?", Long.class, loadoutId);
    return found == null ? 0 : found;
  }

  private List<LoadoutNoteDto> notes() {
    return service.view(member.getId(), loadout.id()).notes();
  }

  private LoadoutNoteDto write(String slot, String text) {
    return service.create(member.getId(), loadout.id(), new LoadoutNoteCreateRequest(slot, text));
  }

  private LoadoutNoteDto change(LoadoutNoteDto note, String text) {
    return service.change(
        member.getId(), loadout.id(), note.id(), new LoadoutNoteRequest(text, note.version()));
  }

  private LoadoutEquipmentDto equip(long version, SlotEntryRequest... entries) {
    return equipment.save(
        member.getId(),
        loadout.id(),
        new LoadoutEquipmentRequest(version, Arrays.asList(entries), null, List.of()));
  }
}
