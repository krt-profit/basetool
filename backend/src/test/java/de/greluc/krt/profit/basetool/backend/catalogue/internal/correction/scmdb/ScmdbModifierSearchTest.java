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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb;

import static de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbP4kRecords.line;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbP4kRecords.modifier;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbP4kRecords.range;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbP4kRecords.select;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbP4kRecords.tier;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Finds the one modifier of a gameplay property inside a blueprint slot and names its path by slot
 * where the slot is unique among its siblings, else by position (REQ-P4K-098).
 */
class ScmdbModifierSearchTest {

  private static final String BLUEPRINT = "3d4e5f6a-7b8c-4d9e-9f0a-1b2c3d4e5f6a";
  private static final String PRODUCED_ITEM = "2c3d4e5f-6a7b-4c8d-8e9f-0a1b2c3d4e5f";
  private static final String STAT = "0a1b2c3d-4e5f-4a6b-8c7d-8e9f0a1b2c3d";
  private static final String OTHER_STAT = "1b2c3d4e-5f6a-4b7c-9d8e-9f0a1b2c3d4e";
  private static final Set<String> PROPERTIES = Set.of(STAT);
  private static final String MODIFIER = ".modifiers[propertyGuid=" + STAT + "]";

  @Test
  void aSlotUniqueAmongItsSiblings_isNamedBySlot_matchedWithoutCase() {
    P4kBlueprintDto blueprint =
        blueprint(
            tier(
                select(
                    null,
                    line("FRAME", modifier(STAT, range(0.8, 0.9))),
                    line(
                        "SEGMENT PANELING",
                        modifier(OTHER_STAT, range(1.0, 1.1)),
                        modifier(STAT, range(0.85, 0.95)))),
                null));

    assertThat(ScmdbModifierSearch.find(blueprint, "Segment Paneling", PROPERTIES))
        .isEqualTo("tiers[0].mandatory.options[slot=SEGMENT PANELING]" + MODIFIER);
  }

  @Test
  void aLineAndAModifierTheExportDoesNotGive_arePassedOver() {
    P4kBlueprintDto blueprint =
        blueprint(
            tier(select(null, null, line("FRAME", null, modifier(STAT, range(0.8, 0.9)))), null));

    assertThat(ScmdbModifierSearch.find(blueprint, "Frame", PROPERTIES))
        .isEqualTo("tiers[0].mandatory.options[slot=FRAME]" + MODIFIER);
  }

  @Test
  void siblingsSharingTheSlot_areNamedByPosition() {
    P4kBlueprintDto blueprint =
        blueprint(
            tier(
                select(
                    null,
                    line("PLATE", modifier(OTHER_STAT, range(0.8, 0.9))),
                    line("PLATE", modifier(STAT, range(0.8, 0.9)))),
                null));

    assertThat(ScmdbModifierSearch.find(blueprint, "plate", PROPERTIES))
        .isEqualTo("tiers[0].mandatory.options[1]" + MODIFIER);
  }

  @Test
  void aSlotHoldingABracket_isNamedByPosition() {
    P4kBlueprintDto blueprint =
        blueprint(
            tier(
                select(
                    null,
                    line("CORE", modifier(OTHER_STAT, range(0.8, 0.9))),
                    line("CORE [B]", modifier(STAT, range(0.8, 0.9)))),
                null));

    assertThat(ScmdbModifierSearch.find(blueprint, "core [b]", PROPERTIES))
        .isEqualTo("tiers[0].mandatory.options[1]" + MODIFIER);
  }

  @Test
  void theOptionalCostLinesOfEveryTier_areWalked() {
    P4kBlueprintDto blueprint =
        blueprint(
            tier(select("BASE", line(null, modifier(OTHER_STAT, range(0.8, 0.9)))), null),
            tier(
                null,
                List.of(
                    line("EXTRA", modifier(OTHER_STAT, range(0.8, 0.9))),
                    line("BOOST", modifier(STAT, range(1.1, 1.3))))));

    assertThat(ScmdbModifierSearch.find(blueprint, "Boost", PROPERTIES))
        .isEqualTo("tiers[1].optional[slot=BOOST]" + MODIFIER);
  }

  @Test
  void aMatchingSelection_opensTheSlotForTheLinesBelowIt() {
    P4kBlueprintDto blueprint =
        blueprint(
            tier(select("SEGMENT PANELING", line(null, modifier(STAT, range(0.8, 0.9)))), null));

    assertThat(ScmdbModifierSearch.find(blueprint, "segment paneling", PROPERTIES))
        .isEqualTo("tiers[0].mandatory.options[0]" + MODIFIER);
  }

  @Test
  void aMatchingLine_carriesItsOwnModifier() {
    P4kBlueprintDto blueprint =
        blueprint(tier(line("FRAME", modifier(STAT, range(0.8, 0.9))), null));

    assertThat(ScmdbModifierSearch.find(blueprint, "Frame", PROPERTIES))
        .isEqualTo("tiers[0].mandatory" + MODIFIER);
  }

  @Test
  void aModifierOutsideTheSlot_isNotFound() {
    P4kBlueprintDto blueprint =
        blueprint(
            tier(
                select(
                    null,
                    line("FRAME", modifier(STAT, range(0.8, 0.9))),
                    line("SEGMENT PANELING", modifier(OTHER_STAT, range(0.8, 0.9)))),
                null));

    assertThat(ScmdbModifierSearch.find(blueprint, "Segment Paneling", PROPERTIES)).isNull();
  }

  @Test
  void twoMatchingModifiers_findNothing() {
    P4kBlueprintDto blueprint =
        blueprint(
            tier(line("FRAME", modifier(STAT, range(0.8, 0.9))), null),
            tier(line("FRAME", modifier(STAT, range(0.9, 1.0))), null));

    assertThat(ScmdbModifierSearch.find(blueprint, "Frame", PROPERTIES)).isNull();
  }

  @Test
  void aMatchOfOtherThanOneRange_findsNothing() {
    P4kBlueprintDto twoRanges =
        blueprint(tier(line("FRAME", modifier(STAT, range(0.8, 0.9), range(0.9, 1.0))), null));
    P4kBlueprintDto noRanges =
        blueprint(tier(line("FRAME", new P4kBlueprintDto.Modifier(STAT, null, Set.of())), null));

    assertThat(ScmdbModifierSearch.find(twoRanges, "Frame", PROPERTIES)).isNull();
    assertThat(ScmdbModifierSearch.find(noRanges, "Frame", PROPERTIES)).isNull();
  }

  @Test
  void aModifierOfAnyOfThePropertysGuids_matches() {
    P4kBlueprintDto blueprint =
        blueprint(tier(line("FRAME", modifier(OTHER_STAT, range(0.8, 0.9))), null));

    assertThat(ScmdbModifierSearch.find(blueprint, "Frame", Set.of(STAT, OTHER_STAT)))
        .isEqualTo("tiers[0].mandatory.modifiers[propertyGuid=" + OTHER_STAT + "]");
  }

  @Test
  void aBlueprintWithoutTiers_findsNothing() {
    P4kBlueprintDto blueprint =
        ScmdbP4kRecords.blueprint(BLUEPRINT, "Synthetic", PRODUCED_ITEM, null);

    assertThat(ScmdbModifierSearch.find(blueprint, "Frame", PROPERTIES)).isNull();
  }

  /**
   * Builds a blueprint of tiers.
   *
   * @param tiers the tiers
   * @return the blueprint
   */
  private static P4kBlueprintDto blueprint(P4kBlueprintDto.Tier... tiers) {
    return ScmdbP4kRecords.blueprint(BLUEPRINT, "Synthetic", PRODUCED_ITEM, List.of(tiers));
  }
}
