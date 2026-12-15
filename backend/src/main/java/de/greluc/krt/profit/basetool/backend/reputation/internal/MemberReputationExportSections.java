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

package de.greluc.krt.profit.basetool.backend.reputation.internal;

import static de.greluc.krt.profit.basetool.backend.platform.api.PersonalDataExportSection.Right.ART_15_20;

import de.greluc.krt.profit.basetool.backend.platform.api.PersonalDataExportSection;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The reputation module's part of the Art. 15 / Art. 20 data export: the member's standings, named
 * by the catalogue, and their sharing choice (REQ-SEC-058, REQ-REP-005, REQ-REP-008).
 */
@Component
public class MemberReputationExportSections implements PersonalDataExportSection {

  @Override
  public @NotNull List<Section> sections() {
    return List.of(
        new Section(
                185,
                "reputationStandings",
                ART_15_20,
                "Picked by the member from the catalogue's reputation ladders.",
                """
                SELECT COALESCE(f.name, f.class_name) AS faction,
                  COALESCE(s.name, s.class_name) AS scope,
                  COALESCE(st.name, st.class_name) AS standing, r.created_at, r.updated_at
                FROM member_reputation r
                JOIN faction_reputation f ON f.id = r.faction_reputation_id
                JOIN reputation_scope s ON s.id = r.scope_id
                JOIN reputation_standing st ON st.id = r.standing_id
                WHERE r.user_id = :userId ORDER BY f.class_name, s.class_name
                """)
            .processedAs(Activity.OPERATIONS, Retention.ACCOUNT_LIFETIME, Source.MEMBER),
        new Section(
                186,
                "reputationSharing",
                ART_15_20,
                "Chosen by the member on the profile page.",
                """
                SELECT share_globally, created_at, updated_at
                FROM member_reputation_sharing WHERE user_id = :userId
                """)
            .processedAs(Activity.OPERATIONS, Retention.ACCOUNT_LIFETIME, Source.MEMBER));
  }
}
