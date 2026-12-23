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

package de.greluc.krt.profit.basetool.backend.sharing.internal;

import static de.greluc.krt.profit.basetool.backend.platform.api.PersonalDataExportSection.Right.ART_15_20;

import de.greluc.krt.profit.basetool.backend.platform.api.PersonalDataExportSection;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** The sharing module's part of the data export: the member's running shares (REQ-LOADOUT-050). */
@Component
public class SharingExportSections implements PersonalDataExportSection {

  @Override
  public @NotNull List<Section> sections() {
    return List.of(
        new Section(
                114,
                "shares",
                ART_15_20,
                "Started by the member; the code opens the shared loadout or route until the member"
                    + " ends the share.",
                """
                SELECT kind, code, created_at
                FROM share_code WHERE owner_id = :userId ORDER BY created_at, id
                """)
            .processedAs(
                Activity.OPERATIONS, Retention.ACCOUNT_LIFETIME, Source.MEMBER, Source.SYSTEM));
  }
}
