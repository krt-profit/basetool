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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Reads scmdb's corrections file into the entries of its mapped sections and the count of every
 * section (REQ-P4K-097).
 */
class ScmdbIssuesTest {

  private static final String EDGES =
      """
      {
        "blueprintRecords": {
          "_comment": "Explains the section.",
          "11111111-2222-4333-8444-555555555555": {
            "slot": "Frame Plating",
            "propertyKey": "armor_hardness",
            "expected": {"modifierAtStart": 0.5},
            "note": "A modifier note."
          },
          "not-a-guid": {
            "kind": "entity",
            "slot": "",
            "propertyKey": "   ",
            "expected": null,
            "note": 42
          }
        },
        "entities": {
          "_hint": "Another explanation.",
          "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee": {"expected": "Cooler", "note": ""},
          "ffffffff-0000-4111-8222-333333333333": {"kind": "label"}
        }
      }
      """;

  @Test
  void eachSection_isCounted_withoutItsExplanationKeys() {
    ScmdbIssues issues = ScmdbIssues.read(ScmdbTestSets.ISSUES_JSON);

    assertThat(issues.count(ScmdbSection.BLUEPRINT_RECORD)).isEqualTo(2);
    assertThat(issues.count(ScmdbSection.BLUEPRINT_POOL)).isEqualTo(1);
    assertThat(issues.count(ScmdbSection.ENTITY)).isEqualTo(3);
    assertThat(issues.count(ScmdbSection.CONTRACT)).isEqualTo(1);
  }

  @Test
  void onlyTheBlueprintAndEntityEntries_areKept_sectionBySectionInFileOrder() {
    ScmdbIssues issues = ScmdbIssues.read(ScmdbTestSets.ISSUES_JSON);

    assertThat(issues.entries())
        .extracting(ScmdbEntry::section, ScmdbEntry::guid)
        .containsExactly(
            tuple(
                ScmdbSection.BLUEPRINT_RECORD,
                UUID.fromString("6f1c2a3b-0d4e-4f5a-9b6c-7d8e9f0a1b2c")),
            tuple(
                ScmdbSection.BLUEPRINT_RECORD,
                UUID.fromString("7a2b3c4d-1e5f-4a6b-8c7d-9e0f1a2b3c4d")),
            tuple(ScmdbSection.ENTITY, UUID.fromString("9c4d5e6f-3a7b-4c8d-8e9f-1a2b3c4d5e6f")),
            tuple(ScmdbSection.ENTITY, UUID.fromString("ad5e6f7a-4b8c-4d9e-9f0a-2b3c4d5e6f7a")),
            tuple(ScmdbSection.ENTITY, UUID.fromString("be6f7a8b-5c9d-4e0f-8a1b-3c4d5e6f7a8b")));
  }

  @Test
  void anEntry_carriesItsKindSlotPropertyKeyExpectedValuesAndNote() {
    ScmdbIssues issues = ScmdbIssues.read(ScmdbTestSets.ISSUES_JSON);

    ScmdbEntry modifier = issues.entries().getFirst();
    assertThat(modifier.entryKind()).isNull();
    assertThat(modifier.slot()).isEqualTo("Frame Plating");
    assertThat(modifier.propertyKey()).isEqualTo("armor_hardness");
    assertThat(modifier.expected()).hasToString("{\"modifierAtStart\":0.75}");
    assertThat(modifier.note()).isEqualTo("Synthetic modifier note.");
    ScmdbEntry label = issues.entries().get(1);
    assertThat(label.entryKind()).isEqualTo("label");
    assertThat(label.slot()).isNull();
    assertThat(label.expected()).hasToString("{\"name\":\"Synthetic Label\"}");
  }

  @Test
  void aKeyThatIsNoGuid_isKeptWithoutAGuid() {
    ScmdbIssues issues = ScmdbIssues.read(EDGES);

    assertThat(issues.entries().get(1).guid()).isNull();
    assertThat(issues.entries().get(1).entryKind()).isEqualTo("entity");
  }

  @Test
  void blankOrNonStringTexts_areRead_asNull() {
    ScmdbEntry blank = ScmdbIssues.read(EDGES).entries().get(1);

    assertThat(blank.slot()).isNull();
    assertThat(blank.propertyKey()).isNull();
    assertThat(blank.note()).isNull();
    assertThat(ScmdbIssues.read(EDGES).entries().get(2).note()).isNull();
  }

  @Test
  void expectedValues_thatAreNullNoObjectOrAbsent_areRead_asNone() {
    ScmdbIssues issues = ScmdbIssues.read(EDGES);

    assertThat(issues.entries()).hasSize(4);
    assertThat(issues.entries().getFirst().expected()).isNotNull();
    assertThat(issues.entries().subList(1, 4)).extracting(ScmdbEntry::expected).containsOnlyNulls();
  }

  @Test
  void aSectionTheFileLacksOrHoldsAsNull_countsZero() {
    ScmdbIssues issues = ScmdbIssues.read("{\"entities\": {}, \"contracts\": null}");

    assertThat(issues.entries()).isEmpty();
    for (ScmdbSection section : ScmdbSection.values()) {
      assertThat(issues.count(section)).as(section.name()).isZero();
    }
    assertThat(ScmdbIssues.read(EDGES).count(ScmdbSection.BLUEPRINT_POOL)).isZero();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "not json",
        "{\"entities\": ",
        "[]",
        "\"text\"",
        "{\"entities\": []}",
        "{\"blueprintPools\": \"none\"}"
      })
  void aFileThatIsNoObjectOfObjects_isRefused(String json) {
    assertThatThrownBy(() -> ScmdbIssues.read(json)).isInstanceOf(ScmdbReadException.class);
  }

  @Test
  void aSectionOfTheMostEntries_isRead() {
    ScmdbIssues issues =
        ScmdbIssues.read(section("contracts", ScmdbIssues.MAX_ENTRIES_PER_SECTION));

    assertThat(issues.count(ScmdbSection.CONTRACT)).isEqualTo(ScmdbIssues.MAX_ENTRIES_PER_SECTION);
  }

  @Test
  void aSectionOfMoreEntries_isRefused() {
    String json = section("entities", ScmdbIssues.MAX_ENTRIES_PER_SECTION + 1);

    assertThatThrownBy(() -> ScmdbIssues.read(json)).isInstanceOf(ScmdbReadException.class);
  }

  /**
   * Builds a file of one section with an explanation key and a number of empty entries.
   *
   * @param fileKey the section's key in the file
   * @param entries the number of entries, at least one
   * @return the file's text
   */
  private static String section(String fileKey, int entries) {
    return IntStream.range(0, entries)
        .mapToObj(i -> "\"entry" + i + "\": {}")
        .collect(
            Collectors.joining(
                ", ", "{\"" + fileKey + "\": {\"_comment\": \"Explains the section.\", ", "}}"));
  }
}
