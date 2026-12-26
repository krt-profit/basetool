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

package de.greluc.krt.profit.basetool.frontend.catalogue.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** What the mirror passes on to the P4K import page about the mass guard (REQ-P4K-012). */
class P4kImportResultDtoTest {

  /** The page gets the holds that stand and the stored rows beside a smaller measured number. */
  @Test
  void theHoldsAndTheStoredRowsReachThePage() {
    JsonMapper mapper = JsonMapper.builder().build();
    String answer =
        """
        {
          "sweeps": [
            {"kind": "ITEM", "outcome": "SKIPPED_MASS_GUARD", "known": 15, "toStamp": 1, "stored": 30}
          ],
          "standingHolds": [{"kind": "ITEM", "dataset": "itemTags", "known": 15}],
          "massGuardIgnored": "PREVIEW_OUTDATED"
        }
        """;

    JsonNode page = mapper.valueToTree(mapper.readValue(answer, P4kImportResultDto.class));

    assertThat(page.at("/sweeps/0/stored").asInt()).isEqualTo(30);
    assertThat(page.at("/standingHolds/0/kind").asString()).isEqualTo("ITEM");
    assertThat(page.at("/standingHolds/0/dataset").asString()).isEqualTo("itemTags");
    assertThat(page.at("/standingHolds/0/known").asInt()).isEqualTo(15);
    assertThat(page.at("/massGuardIgnored").asString()).isEqualTo("PREVIEW_OUTDATED");
  }
}
