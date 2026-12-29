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
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.stored;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCounters;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEntryStatus;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEntryView;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutState;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutStateReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.MemberLoadout;
import de.greluc.krt.profit.basetool.backend.loadout.api.MemberLoadoutPage;
import de.greluc.krt.profit.basetool.backend.loadout.api.MemberLoadoutReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesMark;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Covers the reads of many of a member's loadouts at once (REQ-LXCH-003, REQ-LXCH-008). */
@SpringBootTest
@Transactional
class MemberLoadoutServiceTest {

  private static final SlotAssignmentDto NOSE_ALONE =
      new SlotAssignmentDto(NOSE, WeaponAssignment.OWN_GROUP);

  @Autowired private MemberLoadoutReader reader;
  @Autowired private LoadoutStateReader states;
  @Autowired private LoadoutService loadouts;
  @Autowired private LoadoutEquipmentService equipment;
  @Autowired private ActiveLoadoutService marks;
  @Autowired private LoadoutNoteService notes;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private HangarFixtures hangar;
  private EquipmentFixtures parts;
  private User member;
  private User stranger;
  private UUID ship;

  @BeforeEach
  void seed() {
    hangar = HangarFixtures.of(context).withTag("Many" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    member = hangar.user("member");
    stranger = hangar.user("stranger");
    ship = hangar.ship(member, parts.type).getId();
  }

  @Test
  void thePages_answerEveryLoadoutOfTheMemberOnce_andNoOther() {
    UUID second = hangar.ship(member, parts.type).getId();
    List<UUID> own = new ArrayList<>();
    for (String name : List.of("One", "Two", "Three")) {
      own.add(create(member, ship, name));
      own.add(create(member, second, name));
    }
    create(stranger, hangar.ship(stranger, parts.type).getId(), "Foreign");

    List<UUID> read = new ArrayList<>();
    MemberLoadoutPage page = reader.page(member.getId(), null, 4, NotesAccess.WITHHELD);
    page.loadouts().forEach(loadout -> read.add(loadout.id()));
    assertThat(read).hasSize(4);
    while (page.more()) {
      page = reader.page(member.getId(), read.getLast(), 4, NotesAccess.WITHHELD);
      page.loadouts().forEach(loadout -> read.add(loadout.id()));
    }

    assertThat(read).containsExactlyInAnyOrderElementsOf(own).doesNotHaveDuplicates();
  }

  @Test
  void aForeignLoadout_andAnUnknownOne_areBothAbsent() {
    UUID own = create(member, ship, "Own");
    UUID foreign = create(stranger, hangar.ship(stranger, parts.type).getId(), "Foreign");

    assertThat(
            reader.byIds(
                member.getId(), List.of(own, foreign, UUID.randomUUID()), NotesAccess.GRANTED))
        .extracting(MemberLoadout::id)
        .containsExactly(own);
    assertThat(states.of(member.getId(), List.of(own, foreign, UUID.randomUUID())))
        .containsOnlyKeys(own);
  }

  @Test
  void aLoadout_isReadAsItIsStored_withTheThreeCountersAndTheMark() {
    UUID loadout = create(member, ship, "Escort");
    UUID other = create(member, ship, "Other");
    save(loadout, 0, parts.paint, List.of(NOSE_ALONE), entry(SHIELD, parts.otherShield));
    ActiveLoadoutDto mark =
        marks.change(member.getId(), ship, new ActiveLoadoutRequest(loadout, 0L));

    MemberLoadout read = read(loadout);

    assertThat(read.shipId()).isEqualTo(ship);
    assertThat(read.name()).isEqualTo("Escort");
    assertThat(read.erkulUrl()).isNull();
    assertThat(read.dormant()).isFalse();
    assertThat(read.counters()).isEqualTo(new LoadoutCounters(0, 1, mark.activeVersion()));
    assertThat(read.activeSince()).isNotNull();
    assertThat(read.entries())
        .containsExactly(
            new LoadoutEntryView(stored(SHIELD, parts.otherShield), LoadoutEntryStatus.FITS));
    assertThat(read.assignments()).containsExactly(NOSE_ALONE);
    assertThat(read.paint().part().itemId()).isEqualTo(parts.paint);
    assertThat(read.paint().status()).isEqualTo(LoadoutEntryStatus.FITS);
    assertThat(read.notes()).isNull();
    assertThat(read(other).activeSince()).isNull();
    assertThat(read(other).counters()).isEqualTo(new LoadoutCounters(0, 0, mark.activeVersion()));
    assertThat(read(other).paint()).isNull();
  }

  @Test
  void everyEntry_namesHowItStands() {
    UUID loadout = create(member, ship, "Escort");
    save(
        loadout,
        0,
        null,
        List.of(),
        entry(NOSE, parts.otherTurret),
        entry("nose/left", parts.otherGun),
        entry("nose/right", null),
        entry(SHIELD, parts.otherShield));
    assertThat(statusesOf(loadout).values()).containsOnly(LoadoutEntryStatus.FITS);

    jdbc.update("DELETE FROM game_item_tags WHERE game_item_id = ?", parts.otherShield);
    parts.resizeItemPort(parts.otherTurret, "left", 5);
    entityManager.clear();
    assertThat(statusesOf(loadout))
        .containsEntry(SHIELD, LoadoutEntryStatus.UNVERIFIED)
        .containsEntry("nose/left", LoadoutEntryStatus.NO_LONGER_FITS)
        .containsEntry("nose/right", LoadoutEntryStatus.FITS);

    parts.retire(parts.otherTurret);
    entityManager.clear();
    assertThat(statusesOf(loadout))
        .containsEntry(NOSE, LoadoutEntryStatus.ITEM_RETIRED)
        .containsEntry("nose/left", LoadoutEntryStatus.SLOT_GONE)
        .containsEntry("nose/right", LoadoutEntryStatus.SLOT_GONE);
  }

  @Test
  void aPaint_namesHowItStands() {
    UUID loadout = create(member, ship, "Painted");
    save(loadout, 0, parts.paint, List.of());

    jdbc.update("DELETE FROM ship_type_paint WHERE game_item_id = ?", parts.paint);
    entityManager.clear();
    assertThat(read(loadout).paint().status()).isEqualTo(LoadoutEntryStatus.NO_LONGER_FITS);

    parts.retire(parts.paint);
    entityManager.clear();
    assertThat(read(loadout).paint().status()).isEqualTo(LoadoutEntryStatus.ITEM_RETIRED);
  }

  @Test
  void aDormantLoadout_keepsItsEntries_andJudgesNone() {
    UUID loadout = create(member, ship, "Resting");
    save(loadout, 0, parts.paint, List.of(), entry(SHIELD, parts.otherShield));

    hangar.markConcept(parts.type);
    entityManager.flush();
    entityManager.clear();

    MemberLoadout read = read(loadout);
    assertThat(read.dormant()).isTrue();
    assertThat(read.entries())
        .containsExactly(new LoadoutEntryView(stored(SHIELD, parts.otherShield), null));
    assertThat(read.paint().status()).isNull();
  }

  @Test
  void theNotes_areKnownOnlyWithTheRightToThem_andEachWriteChangesTheRevision() {
    UUID loadout = create(member, ship, "Escort");
    MemberLoadout without = read(loadout);
    List<NotesMark> seen = new ArrayList<>();
    seen.add(notesOf(loadout));

    LoadoutNoteDto first = note(loadout, SHIELD);
    seen.add(notesOf(loadout));
    LoadoutNoteDto changed =
        notes.change(
            member.getId(), loadout, first.id(), new LoadoutNoteRequest("Other", first.version()));
    seen.add(notesOf(loadout));
    note(loadout, "cooler");
    seen.add(notesOf(loadout));
    notes.delete(member.getId(), loadout, changed.id(), changed.version());
    seen.add(notesOf(loadout));

    assertThat(seen).extracting(NotesMark::count).containsExactly(0, 1, 1, 2, 1);
    assertThat(seen).extracting(NotesMark::revision).doesNotHaveDuplicates();
    assertThat(read(loadout)).isEqualTo(without);
  }

  @Test
  void aState_holdsTheWritesOfItsOwnTransaction_andNoNote() {
    UUID loadout = create(member, ship, "Escort");
    save(loadout, 0, parts.paint, List.of(NOSE_ALONE), entry(SHIELD, parts.otherShield));
    LoadoutState before = states.of(member.getId(), List.of(loadout)).get(loadout);

    note(loadout, SHIELD);
    assertThat(states.of(member.getId(), List.of(loadout))).containsEntry(loadout, before);
    save(loadout, 1, null, List.of(), entry(SHIELD, null));
    LoadoutState after = states.of(member.getId(), List.of(loadout)).get(loadout);

    assertThat(before.paintItemId()).isEqualTo(parts.paint);
    assertThat(before.entries()).containsExactly(stored(SHIELD, parts.otherShield));
    assertThat(before.assignments()).containsExactly(NOSE_ALONE);
    assertThat(before.counters()).isEqualTo(new LoadoutCounters(0, 1, 0));
    assertThat(after.paintItemId()).isNull();
    assertThat(after.entries()).containsExactly(stored(SHIELD, null));
    assertThat(after.assignments()).isEmpty();
    assertThat(after.counters()).isEqualTo(new LoadoutCounters(0, 2, 0));
  }

  @Test
  void theNumberOfQueries_doesNotGrowWithTheLoadouts() throws Exception {
    fill(create(member, ship, "One"));
    long page = StatementCounter.preparedBy(this::firstPage);
    long state = StatementCounter.preparedBy(this::allStates);

    LoadoutFixtures.names(5).forEach(name -> fill(create(member, ship, name)));
    UUID second = hangar.ship(member, parts.type).getId();
    LoadoutFixtures.names(3).forEach(name -> fill(create(member, second, name)));
    entityManager.flush();

    assertThat(firstPage()).hasSize(9);
    assertThat(StatementCounter.preparedBy(this::firstPage)).isEqualTo(page);
    assertThat(StatementCounter.preparedBy(this::allStates)).isEqualTo(state);
  }

  @Test
  void aReadBeyondItsBounds_isRefused() {
    List<UUID> tooMany =
        Stream.generate(UUID::randomUUID).limit(MemberLoadoutReader.MAX_LOADOUTS + 1L).toList();

    assertThatThrownBy(() ->
            reader.page(
                member.getId(), null, MemberLoadoutReader.MAX_LOADOUTS + 1, NotesAccess.WITHHELD))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> reader.page(member.getId(), null, 0, NotesAccess.WITHHELD))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> reader.byIds(member.getId(), tooMany, NotesAccess.WITHHELD))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> states.of(member.getId(), tooMany))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void theMark_theCount_andAName_areReadForTheMemberOnly() {
    UUID escort = create(member, ship, "Escort");
    create(member, hangar.ship(member, parts.type).getId(), "Escort");
    UUID strangerShip = hangar.ship(stranger, parts.type).getId();
    UUID foreign = create(stranger, strangerShip, "Foreign");
    marks.change(member.getId(), ship, new ActiveLoadoutRequest(escort, 0L));
    marks.change(stranger.getId(), strangerShip, new ActiveLoadoutRequest(foreign, 0L));

    assertThat(reader.count(member.getId())).isEqualTo(2);
    assertThat(states.idNamed(member.getId(), ship, "ESCORT")).contains(escort);
    assertThat(states.idNamed(member.getId(), ship, "Other")).isEmpty();
    assertThat(states.idNamed(member.getId(), strangerShip, "Foreign")).isEmpty();
    assertThat(states.activeOf(member.getId(), ship).loadoutId()).isEqualTo(escort);
    assertThat(states.activeOf(member.getId(), strangerShip).loadoutId()).isNull();
  }

  private @NotNull List<MemberLoadout> firstPage() {
    return reader
        .page(member.getId(), null, MemberLoadoutReader.MAX_LOADOUTS, NotesAccess.GRANTED)
        .loadouts();
  }

  private void allStates() {
    states.of(
        member.getId(),
        jdbc.queryForList("SELECT id FROM ship_loadout WHERE ship_id = ?", UUID.class, ship));
  }

  private void fill(@NotNull UUID loadout) {
    save(loadout, 0, parts.paint, List.of(NOSE_ALONE), entry(SHIELD, parts.otherShield));
    note(loadout, SHIELD);
  }

  private @NotNull MemberLoadout read(@NotNull UUID loadout) {
    return reader.byIds(member.getId(), List.of(loadout), NotesAccess.WITHHELD).getFirst();
  }

  private @NotNull NotesMark notesOf(@NotNull UUID loadout) {
    return reader.byIds(member.getId(), List.of(loadout), NotesAccess.GRANTED).getFirst().notes();
  }

  private @NotNull Map<String, LoadoutEntryStatus> statusesOf(@NotNull UUID loadout) {
    return read(loadout).entries().stream()
        .collect(Collectors.toMap(view -> view.entry().slot(), LoadoutEntryView::status));
  }

  private @NotNull UUID create(@NotNull User owner, @NotNull UUID on, @NotNull String name) {
    return loadouts.create(owner.getId(), on, new LoadoutCreateRequest(name, null)).id();
  }

  private void save(
      @NotNull UUID loadout,
      long seen,
      @Nullable UUID paint,
      @NotNull List<SlotAssignmentDto> assignments,
      SlotEntryRequest... entries) {
    equipment.save(
        member.getId(),
        loadout,
        new LoadoutEquipmentRequest(seen, List.of(entries), paint, assignments));
  }

  private @NotNull LoadoutNoteDto note(@NotNull UUID loadout, @NotNull String slot) {
    return notes.create(member.getId(), loadout, new LoadoutNoteCreateRequest(slot, "Bought"));
  }
}
