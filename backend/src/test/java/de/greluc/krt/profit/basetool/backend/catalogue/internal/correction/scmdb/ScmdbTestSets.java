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

import java.util.Objects;
import org.jetbrains.annotations.NotNull;

/** A synthetic scmdb build and corrections file the scmdb unit tests share. */
final class ScmdbTestSets {

  /** A LIVE build as scmdb names it. */
  static final String LIVE_TEXT = "4.10.3-live.13220821";

  /** Its P4 change number. */
  static final long LIVE_CHANGE = 13_220_821L;

  /** A later LIVE build. */
  static final String NEXT_LIVE_TEXT = "4.10.4-live.13300002";

  /** Its P4 change number. */
  static final long NEXT_LIVE_CHANGE = 13_300_002L;

  /**
   * A synthetic corrections file: two blueprint records, one pool, three entities and one contract,
   * each section with an explanation key that is no entry.
   */
  static final String ISSUES_JSON =
      """
      {
        "_comment": "Synthetic corrections for unit tests.",
        "blueprintRecords": {
          "_comment": "Blueprint values.",
          "6f1c2a3b-0d4e-4f5a-9b6c-7d8e9f0a1b2c": {
            "slot": "Frame Plating",
            "propertyKey": "armor_hardness",
            "expected": {"modifierAtStart": 0.75},
            "note": "Synthetic modifier note."
          },
          "7a2b3c4d-1e5f-4a6b-8c7d-9e0f1a2b3c4d": {
            "kind": "label",
            "expected": {"name": "Synthetic Label"},
            "note": "Synthetic label note."
          }
        },
        "blueprintPools": {
          "_comment": "Pool duplicates.",
          "8b3c4d5e-2f6a-4b7c-9d8e-0f1a2b3c4d5e": {"duplicates": ["first", "second"]}
        },
        "entities": {
          "_comment": "Item values.",
          "9c4d5e6f-3a7b-4c8d-8e9f-1a2b3c4d5e6f": {
            "expected": {"attachType": "Cooler", "cgItemType": "Cooler"},
            "note": "Synthetic type note."
          },
          "ad5e6f7a-4b8c-4d9e-9f0a-2b3c4d5e6f7a": {
            "expected": {"manufacturer": "Synthetic Dynamics"},
            "note": "Synthetic maker note."
          },
          "be6f7a8b-5c9d-4e0f-8a1b-3c4d5e6f7a8b": {
            "expected": null,
            "note": "Synthetic open question."
          }
        },
        "contracts": {
          "_comment": "Contract values.",
          "synthetic_contract_one": {"expected": {"reward": 1000}}
        }
      }
      """;

  /** Non-instantiable holder of fixtures. */
  private ScmdbTestSets() {}

  /**
   * Parses a version text the fixtures know to be well formed.
   *
   * @param text the version text
   * @return the version
   */
  @NotNull
  static ScmdbVersion version(@NotNull String text) {
    return Objects.requireNonNull(ScmdbVersion.parse(text), text);
  }

  /**
   * Builds a set as the client delivers it.
   *
   * @param versionText the build the file belongs to
   * @param json the file's text
   * @return the set
   */
  @NotNull
  static ScmdbSet set(@NotNull String versionText, @NotNull String json) {
    return new ScmdbSet(version(versionText), json, ScmdbIssues.read(json));
  }
}
