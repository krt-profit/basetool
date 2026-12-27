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

import static de.greluc.krt.profit.basetool.backend.platform.api.PersonalDataExportSection.Right.ART_15;
import static de.greluc.krt.profit.basetool.backend.platform.api.PersonalDataExportSection.Right.ART_15_20;

import de.greluc.krt.profit.basetool.backend.platform.api.PersonalDataExportSection;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The loadout module's part of the Art. 15 / Art. 20 data export: the loadouts of the member's
 * ships, the member's reports and those about the member's shares (REQ-SEC-058, REQ-LOADOUT-050).
 */
@Component
public class LoadoutExportSections implements PersonalDataExportSection {

  private static final int OWN_REPORTS_POSITION = 121;
  private static final int REPORTS_ABOUT_POSITION = 122;
  private static final int VALUE_REPORTS_POSITION = 123;

  @Override
  public @NotNull List<Section> sections() {
    return List.of(
        new Section(
                113,
                "loadouts",
                ART_15_20,
                "Entered by the member for a ship of their hangar.",
                """
                SELECT t.name AS ship_type, s.name AS ship_name, l.name, l.erkul_url,
                       p.name AS paint, l.build_version, a.marked_at AS active_since,
                       l.created_at, l.updated_at
                FROM ship_loadout l
                  JOIN ship s ON s.id = l.ship_id
                  JOIN ship_type t ON t.id = s.ship_type_id
                  LEFT JOIN ship_active_loadout a ON a.loadout_id = l.id
                  LEFT JOIN game_item p ON p.id = l.paint_item_id
                WHERE s.owner_id = :userId ORDER BY l.created_at, l.id
                """)
            .processedAs(Activity.OPERATIONS, Retention.ACCOUNT_LIFETIME, Source.MEMBER)
            .scrubbing("ship_name", "name", "erkul_url")
            .keeping("ship_type", "ship_type.name: a hull from the synced catalogue.")
            .keeping("paint", "game_item.name: a paint from the synced catalogue.")
            .keeping("build_version", "The game build of the last P4K import, no personal text."),
        new Section(
                116,
                "loadoutSlots",
                ART_15_20,
                "Set by the member on a slot of a ship's loadout; no part means left empty, and a"
                    + " position without a quality was made at 500.",
                """
                SELECT l.name AS loadout, e.slot_path, i.name AS part, e.acquisition,
                       e.blueprint_guid, e.qualities
                FROM ship_loadout_entry e
                  JOIN ship_loadout l ON l.id = e.loadout_id
                  JOIN ship s ON s.id = l.ship_id
                  LEFT JOIN game_item i ON i.id = e.item_id
                WHERE s.owner_id = :userId ORDER BY l.created_at, l.id, e.slot_path
                """)
            .processedAs(Activity.OPERATIONS, Retention.ACCOUNT_LIFETIME, Source.MEMBER)
            .scrubbing("loadout")
            .keeping("slot_path", "The port names of the hull from the synced catalogue.")
            .keeping("part", "game_item.name: a part from the synced catalogue.")
            .keeping("qualities", "Numbers per recipe position, no personal text."),
        new Section(
                117,
                "loadoutNotes",
                ART_15_20,
                "Written by the member as a private note on a slot of a ship's loadout.",
                """
                SELECT l.name AS loadout, n.slot_path, n.note, n.created_at, n.updated_at
                FROM ship_loadout_note n
                  JOIN ship_loadout l ON l.id = n.loadout_id
                  JOIN ship s ON s.id = l.ship_id
                WHERE s.owner_id = :userId ORDER BY l.created_at, l.id, n.slot_path
                """)
            .processedAs(Activity.OPERATIONS, Retention.ACCOUNT_LIFETIME, Source.MEMBER)
            .scrubbing("loadout", "note")
            .keeping("slot_path", "The port names of the hull from the synced catalogue."),
        new Section(
                118,
                "loadoutWeaponAssignments",
                ART_15_20,
                "Set by the member for a weapon mount of a ship's loadout: the pilot fires it, or"
                    + " it is a group of its own.",
                """
                SELECT l.name AS loadout, w.slot_path, w.assignment
                FROM ship_loadout_weapon_assignment w
                  JOIN ship_loadout l ON l.id = w.loadout_id
                  JOIN ship s ON s.id = l.ship_id
                WHERE s.owner_id = :userId ORDER BY l.created_at, l.id, w.slot_path
                """)
            .processedAs(Activity.OPERATIONS, Retention.ACCOUNT_LIFETIME, Source.MEMBER)
            .scrubbing("loadout")
            .keeping("slot_path", "The port names of the hull from the synced catalogue."),
        new Section(
                OWN_REPORTS_POSITION,
                "loadoutReportsMade",
                ART_15_20,
                "Made by the member about a loadout another member shared.",
                """
                SELECT ship_type_name AS ship_type, reported_name, report_text, reported_at
                FROM loadout_share_report
                WHERE reporter_id = :userId ORDER BY reported_at, id
                """)
            .processedAs(Activity.OPERATIONS, Retention.LOADOUT_REPORT, Source.MEMBER)
            .scrubbing("reported_name", "report_text")
            .keeping("ship_type", "ship_type.name: a hull from the synced catalogue."),
        new Section(
                REPORTS_ABOUT_POSITION,
                "loadoutReportsAbout",
                ART_15,
                "Made by another member about a loadout the member shared; who reported it and what"
                    + " they wrote is left out to protect them.",
                """
                SELECT ship_type_name AS ship_type, reported_name, reported_at, closed_at, outcome
                FROM loadout_share_report
                WHERE owner_id = :userId ORDER BY reported_at, id
                """)
            .processedAs(Activity.OPERATIONS, Retention.LOADOUT_REPORT, Source.OTHER_MEMBERS)
            .scrubbing("reported_name")
            .keeping("ship_type", "ship_type.name: a hull from the synced catalogue."),
        new Section(
                VALUE_REPORTS_POSITION,
                "loadoutValueReports",
                ART_15_20,
                "Made by the member about a value of the loadout calculator, with the parts it was"
                    + " computed from.",
                """
                SELECT ship_type_name AS ship_type, value_kind, build_version, formula_version,
                       calculated, shown, setup, report_text, reported_at, closed_at, outcome
                FROM loadout_value_report
                WHERE reporter_id = :userId ORDER BY reported_at, id
                """)
            .processedAs(
                Activity.OPERATIONS, Retention.LOADOUT_REPORT, Source.MEMBER, Source.OTHER_MEMBERS)
            .scrubbing("report_text")
            .keeping("ship_type", "ship_type.name: a hull from the synced catalogue.")
            .keeping("build_version", "The game build of a P4K import, no personal text.")
            .keeping("setup", "Slots, parts and qualities from the synced catalogue."));
  }
}
