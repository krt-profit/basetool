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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionOverlay;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionOverlay.Effect;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionOverlay.Outcome;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionValues;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

/** Checks the order and effect of applied corrections (REQ-P4K-092, REQ-P4K-108). */
class P4kCorrectionOverlayTest {

  private static final UUID ARMS = UUID.fromString("0037f308-adfc-4c4e-994f-cd477e895aab");
  private static final String SLOTS = "tiers[0].mandatory.options";
  private static final String MODIFIERS = SLOTS + "[1].modifiers";
  private static final String LINER_PROPERTY = "6c186289-6db8-4820-a367-5292f4ea1c61";

  @ParameterizedTest
  @ValueSource(strings = {"CASING", "LINER"})
  void aRenamedSlotReportsTheOriginalValueOfTheEntryItReaches(String name) {
    var changed =
        correction(SLOTS + "[slot=" + name + "].modifiers[0].ranges[0].atStart", null, "0.7");
    changed.setRawValue("0.8");
    var result =
        overlay(
            List.of(
                correction(SLOTS + "[0].slot", null, "\"SHELL\""),
                correction(SLOTS + "[1].slot", null, "\"" + name + "\""),
                changed));

    var outcome = result.outcomes().getLast();
    assertThat(outcome.seenRaw()).isEqualTo("0.8");
    assertThat(outcome.reason()).isNull();
    assertThat(result.report().getLast().rawValue()).isEqualTo("0.8");
    assertThat(slots(result).get(1).modifiers().getFirst().ranges().getFirst().atStart())
        .isEqualTo(0.7);
  }

  @Test
  void removingANestedEntryByItsShiftedPositionReportsTheRemovedEntry() {
    var result =
        overlay(
            List.of(correction(SLOTS, 0, "null"), correction(SLOTS + "[0].modifiers", 0, "null")));

    assertThat(result.outcomes().getLast().seenRaw()).contains(LINER_PROPERTY);
    assertThat(result.report().getLast().rawValue()).contains(LINER_PROPERTY);
    assertThat(slots(result).getFirst().modifiers()).hasSize(1);
  }

  @Test
  void aPositionallyCorrectedRangeBeatsTheSameRangeNamedLaterByScmdb() {
    var curator = correction(MODIFIERS + "[0].ranges[0].atStart", null, "0.7");
    var scmdb = linerFromScmdb();

    var result = overlay(List.of(curator, scmdb));

    assertThat(result.resting()).containsExactly(scmdb);
    assertThat(result.outcomes()).extracting(Outcome::correction).containsExactly(curator);
    assertThat(result.report().getFirst().reason())
        .isEqualTo(P4kReviewReason.SCMDB_CURATOR_DIFFERS);
    assertThat(result.caseCorrections().values()).containsExactly(curator.getId());
    assertThat(slots(result).get(1).modifiers().getFirst().ranges().getFirst().atStart())
        .isEqualTo(0.7);
  }

  @Test
  void aCuratorSelectingTheScmdbValueKeepsTheResolvedRangeAndExportValue() {
    var scmdb = linerFromScmdb();
    String path = MODIFIERS + "[0].ranges[atStart=0.9].atStart";
    var curator = correction(path, null, "0.7");

    var result = overlay(List.of(scmdb, curator));

    assertThat(slots(result).get(1).modifiers().getFirst().ranges().getFirst().atStart())
        .isEqualTo(0.7);
    assertThat(result.resting()).containsExactly(scmdb);
    assertThat(result.outcomes())
        .singleElement()
        .satisfies(outcome -> {
          assertThat(outcome.correction()).isSameAs(curator);
          assertThat(outcome.effect()).isEqualTo(Effect.EFFECTIVE);
          assertThat(outcome.seenRaw()).isEqualTo("0.8");
          assertThat(outcome.placementPath()).isEqualTo(MODIFIERS + "[0].ranges[0].atStart");
        });
    assertThat(result.report()).hasSize(2);
    assertThat(result.report().getFirst().reason())
        .isEqualTo(P4kReviewReason.SCMDB_CURATOR_DIFFERS);
    assertThat(result.report().getLast().field()).isEqualTo(path);
    assertThat(result.report().getLast().rawValue()).isEqualTo("0.8");
  }

  @Test
  void removingASlotThenAModifierOfTheShiftedSlotSupersedesOnlyThatModifiersChange() {
    var changes =
        List.of(
            correction(MODIFIERS + "[0].ranges[0].atStart", null, "0.7"),
            correction(MODIFIERS + "[1].ranges[0].atStart", null, "0.9"),
            correction(SLOTS, 0, "null"),
            correction(SLOTS + "[slot=INSULATIVE LINER].modifiers", 0, "null"));

    var result = overlay(changes);

    assertThat(result.report()).hasSize(changes.size());
    assertThat(result.outcomes())
        .extracting(Outcome::correction)
        .containsExactlyElementsOf(changes);
    assertThat(result.outcomes())
        .extracting(Outcome::effect)
        .containsExactly(Effect.SUPERSEDED, Effect.EFFECTIVE, Effect.EFFECTIVE, Effect.EFFECTIVE);
    assertThat(slots(result))
        .singleElement()
        .satisfies(slot -> {
          assertThat(slot.slot()).isEqualTo("INSULATIVE LINER");
          assertThat(slot.modifiers())
              .singleElement()
              .satisfies(
                  modifier -> assertThat(modifier.ranges().getFirst().atStart()).isEqualTo(0.9));
        });
  }

  @Test
  void aCuratorOverrideKeepsItsOwnPlaceAfterAWholeNameReplacement() {
    var scmdb = shieldName("name.en", "\"Community\"");
    fromScmdb(scmdb);
    var whole =
        shieldName("name", "{\"en\":\"Shield\",\"de\":\"Schild\",\"origin\":\"UNENCRYPTED\"}");
    var english = shieldName("name.en", "\"Curated shield\"");

    var result = overlay(List.of(scmdb, whole, english));

    assertThat(result.resting()).containsExactly(scmdb);
    assertThat(result.outcomes()).extracting(Outcome::correction).containsExactly(whole, english);
    assertThat(result.outcomes()).extracting(Outcome::effect).containsOnly(Effect.EFFECTIVE);
    var name =
        result.catalogue().items().stream()
            .filter(item -> P4kTestCatalogues.SHIELD.equals(item.parsedGuid()))
            .findFirst()
            .orElseThrow()
            .name();
    assertThat(name.en()).isEqualTo("Curated shield");
    assertThat(name.de()).isEqualTo("Schild");
  }

  private static @NotNull List<P4kBlueprintDto.CostLine> slots(
      P4kCorrectionOverlay.@NotNull Result result) {
    return result.catalogue().blueprints().stream()
        .filter(blueprint -> ARMS.equals(blueprint.parsedGuid()))
        .findFirst()
        .orElseThrow()
        .tiers()
        .getFirst()
        .mandatory()
        .options();
  }

  private static @NotNull P4kCorrection linerFromScmdb() {
    var scmdb =
        correction(
            SLOTS
                + "[slot=INSULATIVE LINER].modifiers[propertyGuid="
                + LINER_PROPERTY
                + "].ranges[0].atStart",
            null,
            "0.9");
    fromScmdb(scmdb);
    return scmdb;
  }

  private static void fromScmdb(@NotNull P4kCorrection correction) {
    correction.setSource(P4kCorrectionSource.SCMDB);
    correction.setCreatedBy(null);
    correction.setReasonDe(null);
    correction.setReasonEn(null);
  }

  private static @NotNull P4kCorrection shieldName(@NotNull String path, @NotNull String value) {
    var correction =
        P4kTestCorrections.curators(P4kKind.ITEM, P4kTestCatalogues.SHIELD, path, null, value);
    correction.setId(UUID.randomUUID());
    return correction;
  }

  private static P4kCorrectionOverlay.@NotNull Result overlay(
      @NotNull List<P4kCorrection> changes) {
    var repository = mock(P4kCorrectionRepository.class);
    when(repository.findByLiftedAtIsNullOrderByCreatedAtAscIdAsc()).thenReturn(changes);
    var overlay =
        new P4kCorrectionOverlay(
            repository,
            new P4kCorrectionValues(JsonMapper.builder().build(), null),
            new P4kRecordLists(List.of(), null, null));
    var catalogue =
        P4kTestCatalogues.reader()
            .read(new ByteArrayInputStream(P4kTestCatalogues.fixtureBytes()), Long.MAX_VALUE);

    return overlay.overlay(catalogue);
  }

  private static @NotNull P4kCorrection correction(
      @NotNull String path, @Nullable Integer index, @NotNull String value) {
    var correction = P4kTestCorrections.curators(P4kKind.BLUEPRINT, ARMS, path, index, value);
    correction.setId(UUID.randomUUID());
    return correction;
  }
}
