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
import static de.greluc.krt.profit.basetool.backend.loadout.internal.RecipeFixtures.quality;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePositionDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintSlotStepDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.ErkulLink;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCopied;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCopyRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLimits;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutMoveDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutMoveRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteMoveRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPaintRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSeen;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSlotsRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.loadout.api.PartQualityDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every write of a loadout holds its limits and rules without a web request, and refuses with one
 * code and every slot concerned (REQ-LOADOUT-025).
 */
@SpringBootTest
@Transactional
class LoadoutCommandsTest {

  @Autowired private LoadoutCommands commands;
  @Autowired private LoadoutNoteCommands notes;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;

  private EquipmentFixtures parts;
  private RecipeFixtures recipes;
  private UUID member;
  private UUID ship;
  private UUID loadout;

  @BeforeEach
  void seed() {
    HangarFixtures hangar = HangarFixtures.of(context).withTag("Commands" + UUID.randomUUID());
    parts = new EquipmentFixtures(context, hangar);
    recipes = new RecipeFixtures(context);
    User owner = hangar.user("member");
    member = owner.getId();
    Ship held = hangar.ship(owner, parts.type);
    ship = held.getId();
    loadout = commands.create(member, ship, new LoadoutCreateRequest("Escort", null)).id();
  }

  static Stream<String> namesNoLoadoutHas() {
    return Stream.of(
        null,
        "",
        "  ",
        "x".repeat(LoadoutLimits.MAX_NAME + 1),
        "Es\u0000cort",
        "Es\ncort",
        "Es\u007fcort",
        "Es\u202ecort",
        "Es\u2066cort\u2069",
        "\u200b",
        "\u2060\u200d\ufe0f",
        "\u3164 \u2800");
  }

  @ParameterizedTest
  @ValueSource(strings = {"\ud83d\udc69\u200d\ud83d\ude80", "\u2764\ufe0f", "\u05d0\u200f1"})
  void aNameWithAJoinerAVariationOrADirectionMark_isTaken(String name) {
    assertThat(commands.create(member, ship, new LoadoutCreateRequest(name, null)).name())
        .isEqualTo(name);
  }

  @ParameterizedTest
  @MethodSource("namesNoLoadoutHas")
  void aNameOutOfBounds_isRefused(@Nullable String name) {
    LoadoutProblemCode code = LoadoutProblemCode.LOADOUT_NAME_NOT_ALLOWED;

    refused(code, () -> commands.create(member, ship, new LoadoutCreateRequest(name, null)));
    refused(code, () -> copy(name, NotesAccess.GRANTED));
    refused(
        code, () -> commands.changeLabel(member, loadout, new LoadoutLabelRequest(name, null, 0L)));
  }

  static Stream<String> linksElsewhere() {
    String erkul = "https://www.erkul.games/";
    return Stream.of(
        "http://www.erkul.games/loadout/a",
        "https://erkul.games.example.org/",
        erkul + "a b",
        erkul + "a".repeat(ErkulLink.MAX_LENGTH + 1 - erkul.length()));
  }

  @ParameterizedTest
  @MethodSource("linksElsewhere")
  void aLinkThatIsNoneOfErkul_isRefused(String link) {
    LoadoutProblemCode code = LoadoutProblemCode.LOADOUT_LINK_NOT_ALLOWED;

    refused(code, () -> commands.create(member, ship, new LoadoutCreateRequest("Racing", link)));
    refused(
        code,
        () -> commands.changeLabel(member, loadout, new LoadoutLabelRequest("Racing", link, 0L)));
  }

  static Stream<String> textsNoNoteHas() {
    return Stream.of(
        null, " ", "x".repeat(LoadoutLimits.MAX_NOTE + 1), "on\u0000ly mine", "on\u001bly mine");
  }

  @ParameterizedTest
  @MethodSource("textsNoNoteHas")
  void aNoteOutOfBounds_isRefused(@Nullable String text) {
    UUID note = note(NOSE);

    refused(
        LoadoutProblemCode.LOADOUT_NOTE_NOT_ALLOWED,
        () -> notes.create(member, loadout, new LoadoutNoteCreateRequest(SHIELD, text)));
    refused(
        LoadoutProblemCode.LOADOUT_NOTE_NOT_ALLOWED,
        () -> notes.change(member, loadout, note, new LoadoutNoteRequest(text, 0L)));
  }

  @Test
  void aNameAndANote_areStoredComposed_andANoteKeepsItsLines() {
    LoadoutDto created =
        commands.create(member, ship, new LoadoutCreateRequest(" Ko\u0308nig ", null));
    LoadoutNoteDto written =
        notes.create(
            member, loadout, new LoadoutNoteCreateRequest(SHIELD, "u\u0308ber\r\n\tzwei Zeilen"));

    assertThat(created.name()).isEqualTo("K\u00f6nig");
    assertThat(written.text()).isEqualTo("\u00fcber\r\n\tzwei Zeilen");
    refused(
        LoadoutProblemCode.LOADOUT_NAME_TAKEN,
        () -> commands.create(member, ship, new LoadoutCreateRequest("K\u00d6NIG", null)));
  }

  static Stream<LoadoutEquipmentRequest> savesThatLackAPart() {
    SlotAssignmentDto undecided = new SlotAssignmentDto(null, WeaponAssignment.PILOT);
    return Stream.of(
        new LoadoutEquipmentRequest(0L, null, null, List.of()),
        new LoadoutEquipmentRequest(0L, List.of(), null, null),
        new LoadoutEquipmentRequest(0L, Collections.singletonList(null), null, List.of()),
        new LoadoutEquipmentRequest(0L, List.of(), null, Collections.singletonList(null)),
        new LoadoutEquipmentRequest(
            0L, List.of(new SlotEntryRequest(null, null, null, null, null)), null, List.of()),
        new LoadoutEquipmentRequest(
            0L, List.of(new SlotEntryRequest(" ", null, null, null, null)), null, List.of()),
        new LoadoutEquipmentRequest(0L, List.of(), null, List.of(undecided)));
  }

  @ParameterizedTest
  @MethodSource("savesThatLackAPart")
  void aSaveThatLacksASlotOrItsPath_isRefused(LoadoutEquipmentRequest request) {
    refused(
        LoadoutProblemCode.LOADOUT_REQUEST_INCOMPLETE,
        () -> commands.saveEquipment(member, loadout, request));
  }

  @Test
  void anAssignmentThatDecidesNothing_isRefusedWithItsSlot() {
    refused(
        LoadoutProblemCode.LOADOUT_REQUEST_INCOMPLETE,
        () ->
            commands.saveEquipment(
                member,
                loadout,
                new LoadoutEquipmentRequest(
                    0L, List.of(), null, List.of(new SlotAssignmentDto(NOSE, null)))),
        NOSE);
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = " ")
  void aMoveOrANoteWithoutASlot_isRefused(@Nullable String slot) {
    UUID note = note(NOSE);
    LoadoutProblemCode code = LoadoutProblemCode.LOADOUT_REQUEST_INCOMPLETE;

    refused(code, () -> move(slot, SHIELD));
    refused(code, () -> move(NOSE, slot));
    refused(code, () -> notes.create(member, loadout, new LoadoutNoteCreateRequest(slot, "text")));
    refused(code, () -> notes.move(member, loadout, note, new LoadoutNoteMoveRequest(slot, 0L)));
  }

  @Test
  void aQualityWithoutItsPosition_isRefusedWithItsSlot() {
    PartQualityDto without = new PartQualityDto(null, 900);
    PartQualityDto step =
        new PartQualityDto(
            new BlueprintRecipePositionDto(0, List.of(new BlueprintSlotStepDto(null, null))), 900);
    for (List<PartQualityDto> qualities :
        List.of(List.of(without), List.of(step), Collections.<PartQualityDto>singletonList(null))) {
      refused(
          LoadoutProblemCode.LOADOUT_QUALITY_NOT_ALLOWED,
          () ->
              save(
                  0L,
                  List.of(
                      new SlotEntryRequest(
                          SHIELD, parts.otherShield, Acquisition.CRAFTED, null, qualities))),
          SHIELD);
    }
  }

  @Test
  void aChangeOfSingleSlots_leavesEveryOtherOneAsItIs() {
    commands.saveEquipment(
        member,
        loadout,
        new LoadoutEquipmentRequest(
            0L,
            List.of(got(SHIELD, parts.otherShield, Acquisition.LOOTED), entry(NOSE, null)),
            parts.paint,
            List.of()));
    parts.changePort(SHIELD, 4, parts.shield);
    entityManager.clear();

    LoadoutEquipmentDto changed =
        commands.changeSlots(
            member,
            loadout,
            new LoadoutSlotsRequest(
                1L,
                List.of(entry("NOSE", parts.otherTurret)),
                List.of(),
                List.of(),
                List.of(),
                null));

    assertThat(changed.equipmentVersion()).isEqualTo(2);
    assertThat(changed.paintItemId()).isEqualTo(parts.paint);
    assertThat(changed.entries())
        .extracting(SlotEntryDto::slot, SlotEntryDto::itemId, SlotEntryDto::acquisition)
        .containsExactlyInAnyOrder(
            tuple(NOSE, parts.otherTurret, Acquisition.UNKNOWN),
            tuple(SHIELD, parts.otherShield, Acquisition.LOOTED));
  }

  @Test
  void aReset_letsSlotsAndPaintFollowTheShipAgain() {
    commands.saveEquipment(
        member,
        loadout,
        new LoadoutEquipmentRequest(
            0L, List.of(entry(NOSE, null), entry(SHIELD, null)), parts.paint, List.of()));

    LoadoutEquipmentDto changed =
        commands.changeSlots(
            member,
            loadout,
            new LoadoutSlotsRequest(
                1L,
                List.of(),
                List.of("NOSE", "nose/left"),
                List.of(),
                List.of(NOSE),
                new LoadoutPaintRequest(null)));

    assertThat(changed.paintItemId()).isNull();
    assertThat(changed.entries()).extracting(SlotEntryDto::slot).containsExactly(SHIELD);
  }

  @Test
  void aChangeOfSingleSlots_holdsTheRulesOfASave() {
    refused(
        LoadoutProblemCode.LOADOUT_SLOT_NAMED_TWICE,
        () -> commands.changeSlots(member, loadout, slots(0L, "Shield", entry(SHIELD, null))),
        "Shield");
    refused(
        LoadoutProblemCode.LOADOUT_PART_DOES_NOT_FIT,
        () ->
            commands.changeSlots(
                member,
                loadout,
                slots(0L, NOSE_GUN, entry(NOSE, parts.shield), entry(SHIELD, parts.gun))),
        NOSE,
        SHIELD);
    refused(
        LoadoutProblemCode.LOADOUT_VERSION_MISSING,
        () -> commands.changeSlots(member, loadout, slots(null, NOSE)));
    refused(
        LoadoutProblemCode.LOADOUT_REQUEST_INCOMPLETE,
        () -> commands.changeSlots(member, loadout, slots(0L, null)));
    assertThatThrownBy(() -> commands.changeSlots(member, loadout, slots(4L, NOSE)))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
  }

  @Test
  void aDeletionThatNamesWhatItsCallerSaw_isRefusedWhenEitherPartChanged() {
    save(0L, List.of(entry(NOSE, null)));

    for (LoadoutSeen stale : List.of(new LoadoutSeen(0L, 0L), new LoadoutSeen(1L, 1L))) {
      assertThatThrownBy(() -> commands.deleteUnchanged(member, loadout, stale))
          .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }
    for (LoadoutSeen missing : List.of(new LoadoutSeen(null, 1L), new LoadoutSeen(0L, null))) {
      refused(
          LoadoutProblemCode.LOADOUT_VERSION_MISSING,
          () -> commands.deleteUnchanged(member, loadout, missing));
    }
    commands.deleteUnchanged(member, loadout, new LoadoutSeen(0L, 1L));

    assertThatThrownBy(() -> commands.deleteUnchanged(member, loadout, new LoadoutSeen(0L, 1L)))
        .isInstanceOf(NotFoundException.class);
  }

  @Test
  void theDeletionOfANote_needsTheCounterTheCallerSaw() {
    UUID note = note(NOSE);

    refused(
        LoadoutProblemCode.LOADOUT_VERSION_MISSING, () -> notes.delete(member, loadout, note, -1));
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(longs = -1)
  void aWriteWithoutTheCounterTheCallerSaw_isRefused(@Nullable Long counter) {
    UUID note = note(NOSE);
    LoadoutProblemCode code = LoadoutProblemCode.LOADOUT_VERSION_MISSING;

    refused(
        code,
        () ->
            commands.changeLabel(
                member, loadout, new LoadoutLabelRequest("Racing", null, counter)));
    refused(code, () -> save(counter, List.of()));
    refused(
        code,
        () ->
            commands.moveEntry(
                member,
                loadout,
                new LoadoutMoveRequest(counter, NOSE, SHIELD, false),
                NotesAccess.GRANTED));
    refused(
        code,
        () -> commands.changeActive(member, ship, new ActiveLoadoutRequest(loadout, counter)));
    refused(
        code, () -> notes.change(member, loadout, note, new LoadoutNoteRequest("text", counter)));
    refused(
        code, () -> notes.move(member, loadout, note, new LoadoutNoteMoveRequest(SHIELD, counter)));
  }

  @Test
  void aPathLongerThanAnySlotHas_isRefused() {
    String path = "x".repeat(LoadoutLimits.MAX_SLOT_PATH + 1);
    LoadoutProblemCode code = LoadoutProblemCode.LOADOUT_SLOT_NOT_SETTABLE;

    refused(code, () -> save(0L, List.of(entry(path, null))));
    refused(code, () -> move(NOSE, path));
    refused(code, () -> commands.changeSlots(member, loadout, slots(0L, path)));
    refused(
        code, () -> notes.create(member, loadout, new LoadoutNoteCreateRequest(path, "only mine")));
  }

  @Test
  void aChangeThatWouldLeaveMoreSlotsThanAnyShipHas_isRefused() {
    LoadoutEquipment full =
        LoadoutEquipment.of(
            IntStream.range(0, LoadoutLimits.MAX_ENTRIES)
                .mapToObj(slot -> new SlotEntry("slot" + slot, null, null))
                .toList(),
            List.of(),
            null);

    refused(
        LoadoutProblemCode.LOADOUT_TOO_MANY_SLOTS,
        () -> LoadoutRequests.changed(full, slots(0L, "other", entry("one more", null))));
    assertThat(LoadoutRequests.changed(full, slots(0L, "slot0", entry("one more", null))).entries())
        .hasSize(LoadoutLimits.MAX_ENTRIES);
  }

  @Test
  void moreSlotsThanAnyShipHas_areRefused() {
    int tooMany = LoadoutLimits.MAX_ENTRIES + 1;

    refused(
        LoadoutProblemCode.LOADOUT_TOO_MANY_SLOTS,
        () ->
            save(
                0L,
                IntStream.range(0, tooMany).mapToObj(slot -> entry("slot" + slot, null)).toList()));
    refused(
        LoadoutProblemCode.LOADOUT_TOO_MANY_SLOTS,
        () ->
            commands.saveEquipment(
                member,
                loadout,
                new LoadoutEquipmentRequest(
                    0L,
                    List.of(),
                    null,
                    Collections.nCopies(
                        tooMany, new SlotAssignmentDto(NOSE, WeaponAssignment.PILOT)))));
  }

  @Test
  void everySlotThatBreaksARuleOfTheAcquisition_isNamed() {
    refused(
        LoadoutProblemCode.LOADOUT_ACQUISITION_NOT_ALLOWED,
        () ->
            save(
                0L,
                List.of(
                    got(NOSE, null, Acquisition.PURCHASED),
                    entry(NOSE_GUN, parts.otherGun),
                    got(SHIELD, null, Acquisition.LOOTED))),
        NOSE,
        SHIELD);

    recipes.recipe(parts.otherGun, 1, null);
    recipes.recipe(parts.otherGun, 1, null);
    recipes.recipe(parts.otherShield, 1, null);
    recipes.recipe(parts.otherShield, 1, null);
    refused(
        LoadoutProblemCode.LOADOUT_BLUEPRINT_NOT_NAMED,
        () ->
            save(
                0L,
                List.of(
                    got(NOSE_GUN, parts.otherGun, Acquisition.CRAFTED),
                    got(SHIELD, parts.otherShield, Acquisition.CRAFTED))),
        NOSE_GUN,
        SHIELD);
  }

  @Test
  void theSlotsOfAnotherRule_areNotMixedIn() {
    refused(
        LoadoutProblemCode.LOADOUT_ACQUISITION_NOT_ALLOWED,
        () ->
            save(
                0L,
                List.of(
                    got(NOSE_GUN, null, Acquisition.PURCHASED),
                    got(SHIELD, parts.otherShield, Acquisition.CRAFTED, quality(0, 900)))),
        NOSE_GUN);
  }

  @Test
  void aQualityTheScaleDoesNotHave_andOnePositionNamedTwice_nameTheirSlots() {
    refused(
        LoadoutProblemCode.LOADOUT_QUALITY_NOT_ALLOWED,
        () ->
            save(
                0L,
                List.of(
                    got(NOSE_GUN, parts.otherGun, Acquisition.CRAFTED, quality(0, 1001)),
                    got(
                        SHIELD,
                        parts.otherShield,
                        Acquisition.CRAFTED,
                        quality(0, 900),
                        quality(0, 500)))),
        NOSE_GUN,
        SHIELD);
  }

  @Test
  void anItemTheCatalogueLacks_namesItsSlots_andAPaintNone() {
    refused(
        LoadoutProblemCode.LOADOUT_ITEM_UNKNOWN,
        () ->
            save(
                0L,
                List.of(
                    entry(NOSE_GUN, UUID.randomUUID()),
                    entry(NOSE, null),
                    entry(SHIELD, UUID.randomUUID()))),
        NOSE_GUN,
        SHIELD);
    refused(LoadoutProblemCode.LOADOUT_ITEM_UNKNOWN, () -> paint(UUID.randomUUID()));
  }

  @Test
  void aRetiredItem_namesItsSlots_andAPaintNone() {
    parts.retire(parts.otherGun);
    parts.retire(parts.otherShield);
    parts.retire(parts.paint);
    entityManager.clear();

    refused(
        LoadoutProblemCode.LOADOUT_ITEM_RETIRED,
        () -> save(0L, List.of(entry(NOSE_GUN, parts.otherGun), entry(SHIELD, parts.otherShield))),
        NOSE_GUN,
        SHIELD);
    refused(LoadoutProblemCode.LOADOUT_ITEM_RETIRED, () -> paint(parts.paint));
  }

  @Test
  void aSlotNamedTwice_isNamedAsItWasSpelledAgain() {
    refused(
        LoadoutProblemCode.LOADOUT_SLOT_NAMED_TWICE,
        () ->
            save(
                0L,
                List.of(
                    entry(SHIELD, null),
                    entry("Shield", null),
                    entry(NOSE, null),
                    entry("NOSE", null))),
        "Shield",
        "NOSE");
  }

  @Test
  void withoutTheRightToTheNotes_aMoveTellsNone_butTakesThemAlong() {
    save(0L, List.of(entry(NOSE, parts.otherTurret), entry("nose/left", parts.otherGun)));
    note("nose/left");

    LoadoutMoveDto moved =
        commands.moveEntry(
            member,
            loadout,
            new LoadoutMoveRequest(1L, "nose/left", "nose/right", false),
            NotesAccess.WITHHELD);

    assertThat(moved.notes()).isNull();
    assertThat(notes.view(member, loadout).notes())
        .extracting(LoadoutNoteDto::slot)
        .containsExactly("nose/right");
  }

  @Test
  void aCopy_tellsHowManyNotesCameAlong_onlyToACallerWithTheRightToThem() {
    note(NOSE);

    LoadoutCopied told = copy("Escort 2", NotesAccess.GRANTED);
    LoadoutCopied withheld = copy("Escort 3", NotesAccess.WITHHELD);

    assertThat(told.copiedNotes()).isEqualTo(1);
    assertThat(withheld.copiedNotes()).isNull();
    assertThat(notesOf(told.loadout())).isEqualTo(1);
    assertThat(notesOf(withheld.loadout())).isEqualTo(1);
  }

  private int notesOf(@NotNull LoadoutDto copied) {
    return notes.view(member, copied.id()).notes().size();
  }

  private @NotNull LoadoutCopied copy(@Nullable String name, @NotNull NotesAccess access) {
    return commands.copy(member, loadout, new LoadoutCopyRequest(name), access);
  }

  private static @NotNull LoadoutSlotsRequest slots(
      @Nullable Long counter, @Nullable String reset, @NotNull SlotEntryRequest... entries) {
    return new LoadoutSlotsRequest(
        counter, List.of(entries), Collections.singletonList(reset), List.of(), List.of(), null);
  }

  private void move(@Nullable String from, @Nullable String to) {
    commands.moveEntry(
        member, loadout, new LoadoutMoveRequest(0L, from, to, false), NotesAccess.GRANTED);
  }

  private @NotNull UUID note(@NotNull String slot) {
    return notes.create(member, loadout, new LoadoutNoteCreateRequest(slot, "only mine")).id();
  }

  private void save(@Nullable Long counter, @NotNull List<SlotEntryRequest> entries) {
    commands.saveEquipment(
        member, loadout, new LoadoutEquipmentRequest(counter, entries, null, List.of()));
  }

  private void paint(@NotNull UUID paint) {
    commands.saveEquipment(
        member, loadout, new LoadoutEquipmentRequest(0L, List.of(), paint, List.of()));
  }

  private static @NotNull SlotEntryRequest got(
      @NotNull String slot,
      @Nullable UUID item,
      @NotNull Acquisition acquisition,
      @NotNull PartQualityDto... qualities) {
    return new SlotEntryRequest(slot, item, acquisition, null, List.of(qualities));
  }

  private static void refused(
      @NotNull LoadoutProblemCode code, @NotNull ThrowingCallable call, @NotNull String... slots) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(
            LoadoutRefusedException.class,
            refusal -> {
              assertThat(refusal.getProblemCode()).isEqualTo(code);
              assertThat(refusal.getSlots()).containsExactly(slots);
            });
  }
}
