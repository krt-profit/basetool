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

import de.greluc.krt.profit.basetool.backend.platform.api.PersonMentionSource;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The loadouts' part of the person search: the name and the Erkul link, both typed by the member,
 * the name and the text of a report about a share, and the private notes, whose text no hit shows
 * (REQ-SEC-060, REQ-LOADOUT-051).
 */
@Component
public class LoadoutMentionSource implements PersonMentionSource {

  private static final String AREA = "LOADOUT";
  private static final String TABLE = "ship_loadout";
  private static final String REPORT_TABLE = "loadout_share_report";

  /** The table of the private notes. */
  static final String NOTE_TABLE = "ship_loadout_note";

  @Override
  public @NotNull List<Target> targets() {
    return List.of(
        new Target(AREA, TABLE, "name", "id", null),
        new Target(AREA, TABLE, "erkul_url", "id", null),
        Target.withheld(AREA, NOTE_TABLE, "note", "id"),
        new Target(AREA, REPORT_TABLE, "reported_name", "id", null),
        new Target(AREA, REPORT_TABLE, "report_text", "id", null),
        new Target(AREA, "loadout_value_report", "report_text", "id", null));
  }

  /**
   * Exempts the Build a loadout was saved for, the port name of a note's slot, and the ids and
   * counters a status recheck compares.
   *
   * @return the three columns
   */
  @Override
  public @NotNull Set<String> exemptColumns() {
    return Set.of(
        "ship_loadout.build_version",
        "ship_loadout_note.slot_path",
        "loadout_share_report.ship_type_name",
        "loadout_share_report.outcome",
        "loadout_value_report.ship_type_name",
        "loadout_value_report.value_kind",
        "loadout_value_report.build_version",
        "loadout_value_report.outcome",
        "loadout_value_report.setup",
        "loadout_status_recheck.judged");
  }

  /**
   * Exempts the slots, the weapon assignments and the disputed values, whose text columns hold port
   * names of the catalogue and fixed values.
   *
   * @return the three tables
   */
  @Override
  public @NotNull Set<String> exemptTables() {
    return Set.of("ship_loadout_entry", "ship_loadout_weapon_assignment", "loadout_disputed_value");
  }
}
