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

import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.ErkulLink;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCopyRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLimits;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutMoveRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteMoveRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.PartQualityDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Covers the checks on a loadout's name and Erkul link (REQ-LOADOUT-001, REQ-LOADOUT-012). */
class LoadoutRequestValidationTest {

  private static ValidatorFactory factory;
  private static Validator validator;

  @BeforeAll
  static void open() {
    factory = Validation.buildDefaultValidatorFactory();
    validator = factory.getValidator();
  }

  @AfterAll
  static void close() {
    factory.close();
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"   ", "\t"})
  void aMissingName_isRefusedByEveryRequest(String name) {
    assertThat(validator.validate(new LoadoutCreateRequest(name, null))).hasSize(1);
    assertThat(validator.validate(new LoadoutCopyRequest(name))).hasSize(1);
    assertThat(validator.validate(new LoadoutLabelRequest(name, null, 0L))).hasSize(1);
  }

  @Test
  void aNameOverSixtyCharacters_isRefused_andOneOfSixtyIsNot() {
    String sixty = "x".repeat(60);

    assertThat(validator.validate(new LoadoutCreateRequest(" " + sixty + " ", null))).isEmpty();
    assertThat(validator.validate(new LoadoutCreateRequest(sixty + "x", null))).hasSize(1);
    assertThat(validator.validate(new LoadoutCopyRequest(sixty + "x"))).hasSize(1);
    assertThat(validator.validate(new LoadoutLabelRequest(sixty + "x", null, 0L))).hasSize(1);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "https://erkul.games",
        "https://www.erkul.games/loadout/abc",
        "HTTPS://WWW.Erkul.Games/live/calculator?ship=1#x",
        "https://erkul.games?loadout=abc"
      })
  void anAddressOnErkul_isTaken(String link) {
    assertThat(validator.validate(new LoadoutCreateRequest("Escort", link))).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "http://www.erkul.games/loadout/abc",
        "javascript:alert(1)//https://erkul.games",
        "https://erkul.games.example.org/loadout",
        "https://example.org/erkul.games",
        "https://sub.erkul.games/loadout",
        "https://user@erkul.games/loadout",
        "https://erkul.games@example.org/",
        "https://erkul.games:443/loadout",
        "https://erkul.games\\@example.org",
        "https://erkul.games/a b",
        "https://erkul.games/a\nb",
        "erkul.games/loadout"
      })
  void anyOtherAddress_isRefused(String link) {
    assertThat(validator.validate(new LoadoutCreateRequest("Escort", link))).hasSize(1);
    assertThat(validator.validate(new LoadoutLabelRequest("Escort", link, 0L))).hasSize(1);
  }

  @Test
  void aLinkOverFiveHundredCharacters_isRefused() {
    String link = "https://erkul.games/" + "x".repeat(ErkulLink.MAX_LENGTH);

    assertThat(validator.validate(new LoadoutCreateRequest("Escort", link))).hasSize(1);
  }

  @Test
  void anEquipmentSave_isBoundedInSlotsAndPathLength_andNeedsItsCounter() {
    SlotEntryRequest slot = EquipmentFixtures.entry("nose", null);
    int most = LoadoutLimits.MAX_ENTRIES;

    assertThat(validator.validate(equipment(0L, Collections.nCopies(most, slot)))).isEmpty();
    assertThat(validator.validate(equipment(0L, Collections.nCopies(most + 1, slot)))).hasSize(1);
    assertThat(validator.validate(equipment(null, List.of(slot)))).hasSize(1);
    assertThat(validator.validate(equipment(0L, null))).hasSize(1);
    assertThat(validator.validate(equipment(0L, Collections.singletonList(null)))).hasSize(1);
    for (String path : new String[] {null, " ", "x".repeat(LoadoutLimits.MAX_SLOT_PATH + 1)}) {
      assertThat(
              validator.validate(
                  equipment(0L, List.of(new SlotEntryRequest(path, null, null, null, null)))))
          .hasSize(1);
    }
  }

  @Test
  void aNote_hasOneTo2000Characters_andAChangeNamesItsVersion() {
    String longest = "n".repeat(LoadoutLimits.MAX_NOTE);

    assertThat(longest).hasSize(2000);
    assertThat(validator.validate(new LoadoutNoteCreateRequest("nose", longest))).isEmpty();
    assertThat(validator.validate(new LoadoutNoteRequest(longest, 0L))).isEmpty();
    for (String refused : new String[] {null, " ", longest + "n"}) {
      assertThat(validator.validate(new LoadoutNoteCreateRequest("nose", refused))).hasSize(1);
      assertThat(validator.validate(new LoadoutNoteRequest(refused, 0L))).hasSize(1);
    }
    assertThat(validator.validate(new LoadoutNoteRequest("Text", null))).hasSize(1);
    assertThat(validator.validate(new LoadoutNoteCreateRequest(" ", "Text"))).hasSize(1);
  }

  @Test
  void aSwapAndAMove_nameTheirSlots_andAreBounded() {
    SlotEntryRequest swap = EquipmentFixtures.entry("nose", null);
    int most = LoadoutLimits.MAX_ENTRIES;

    assertThat(validator.validate(new LoadoutSwapRequest(Collections.nCopies(most, swap), swap)))
        .isEmpty();
    assertThat(
            validator.validate(new LoadoutSwapRequest(Collections.nCopies(most + 1, swap), swap)))
        .hasSize(1);
    assertThat(validator.validate(new LoadoutSwapRequest(null, null))).hasSize(2);
    assertThat(validator.validate(new LoadoutMoveRequest(0L, "nose", "tail", false))).isEmpty();
    assertThat(validator.validate(new LoadoutMoveRequest(null, " ", null, false))).hasSize(3);
    assertThat(validator.validate(new LoadoutNoteMoveRequest(" ", null))).hasSize(2);
  }

  @Test
  void aNotesText_isNotInTheTextFormOfItsRecords() {
    assertThat(
            List.of(
                    new LoadoutNoteCreateRequest("nose", "Zzz"),
                    new LoadoutNoteRequest("Zzz", 0L),
                    new LoadoutNoteDto(new UUID(0, 1), "nose", "Zzz", 0, false))
                .toString())
        .doesNotContain("Zzz");
  }

  @Test
  void aCraftingQuality_isAnIntegerFrom0To1000_andOneSlotTakesSixtyFour() {
    int most = LoadoutLimits.MAX_QUALITIES;

    assertThat(validator.validate(crafted(Collections.nCopies(most, quality(0))))).isEmpty();
    assertThat(validator.validate(crafted(List.of(quality(1000))))).isEmpty();
    assertThat(validator.validate(crafted(Collections.nCopies(most + 1, quality(0))))).hasSize(1);
    for (Integer refused : new Integer[] {null, -1, 1001}) {
      assertThat(validator.validate(crafted(List.of(quality(refused))))).hasSize(1);
    }
  }

  private static PartQualityDto quality(Integer quality) {
    return new PartQualityDto(RecipeFixtures.quality(0, 0).position(), quality);
  }

  private static LoadoutEquipmentRequest crafted(List<PartQualityDto> qualities) {
    return equipment(
        0L,
        List.of(
            new SlotEntryRequest("nose", new UUID(0, 1), Acquisition.CRAFTED, null, qualities)));
  }

  private static LoadoutEquipmentRequest equipment(Long version, List<SlotEntryRequest> entries) {
    return new LoadoutEquipmentRequest(version, entries, null, List.of());
  }

  @Test
  void aLabelChangeWithoutACounter_isRefused() {
    assertThat(validator.validate(new LoadoutLabelRequest("Escort", null, null))).hasSize(1);
  }
}
