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

import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.SHIELD;
import static de.greluc.krt.profit.basetool.backend.loadout.internal.EquipmentFixtures.entry;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCopyRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** What the audit rows of a member's loadout writes leave out (REQ-LOADOUT-045). */
@SpringBootTest
@Transactional
class LoadoutAuditContentTest {

  private static final String NAME = "Geheime Eskorte";
  private static final String NEW_NAME = "Geheimes Rennen";
  private static final String LINK = "https://www.erkul.games/loadout/GeheimerLink";
  private static final String NOTE = "Geheimer Merksatz";

  @Autowired private LoadoutCommandService commands;
  @Autowired private LoadoutNoteCommandService notes;
  @Autowired private LoadoutShareService shares;
  @Autowired private ApplicationContext context;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;

  @Test
  void noRow_carriesTheNameTheLinkTheCodeThePartOrTheNote() {
    HangarFixtures hangar = HangarFixtures.of(context).withTag("Content" + UUID.randomUUID());
    EquipmentFixtures parts = new EquipmentFixtures(context, hangar);
    User member = hangar.user("member");
    UUID owner = member.getId();
    UUID ship = hangar.ship(member, parts.type).getId();
    UUID part = parts.otherShield;

    UUID loadout = commands.create(owner, ship, new LoadoutCreateRequest(NAME, LINK)).id();
    commands.saveEquipment(
        owner,
        loadout,
        new LoadoutEquipmentRequest(0L, List.of(entry(SHIELD, part)), null, List.of()));
    notes.create(owner, loadout, new LoadoutNoteCreateRequest(SHIELD, NOTE));
    commands.changeActive(owner, ship, new ActiveLoadoutRequest(loadout, 0L));
    final String code = shares.share(owner, loadout).code();
    commands.changeLabel(owner, loadout, new LoadoutLabelRequest(NEW_NAME, LINK + "2", 0L));
    commands.copy(owner, loadout, new LoadoutCopyRequest(NAME), NotesAccess.GRANTED);
    shares.end(owner, loadout);
    commands.delete(owner, loadout);
    entityManager.flush();

    List<Map<String, Object>> rows = LoadoutFixtures.of(context).audits(owner);
    assertThat(rows)
        .extracting(row -> row.get("event_type"))
        .containsExactlyInAnyOrder(
            "LOADOUT_CREATED",
            "LOADOUT_EQUIPMENT_CHANGED",
            "LOADOUT_ACTIVE_CHANGED",
            "LOADOUT_SHARED",
            "LOADOUT_LABEL_CHANGED",
            "LOADOUT_CREATED",
            "LOADOUT_SHARE_ENDED",
            "LOADOUT_DELETED");
    assertThat(rows.toString())
        .doesNotContain(NAME, NEW_NAME, LINK, NOTE, SHIELD, part.toString(), nameOf(part))
        .doesNotContain(code, code.replace("-", ""));
  }

  private String nameOf(UUID part) {
    return jdbc.queryForObject("SELECT name FROM game_item WHERE id = ?", String.class, part);
  }
}
