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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/** An applied import tells the members whose loadouts it made stale, once (REQ-LOADOUT-022). */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class P4kLoadoutStalenessImportTest {

  private static final UUID MODULE = UUID.fromString("000ec670-7acc-4771-b567-7c939d2a80c0");
  private static final String SLOT = "hardpoint_paint";

  @Autowired private P4kImportService imports;
  @Autowired private P4kImportJobRepository jobs;
  @Autowired private GameItemRepository items;
  @Autowired private ShipTypeRepository shipTypes;
  @Autowired private ApplicationContext context;
  @Autowired private ApplicationEvents events;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void anImportThatMakesThreeLoadoutsStale_sendsOneNotice_andTheNextSendsNone() {
    P4kImportRuns runs = new P4kImportRuns(imports, jobs);
    runs.apply(catalogue("Module"), true);
    UUID module = items.findByP4kUuid(MODULE).map(GameItem::getId).orElseThrow();
    ShipType type = shipTypes.findByP4kUuid(P4kTestCatalogues.PLAYER_SHIP).orElseThrow();
    HangarFixtures hangar = HangarFixtures.of(context).withTag("Stale" + UUID.randomUUID());
    User member = hangar.user("member");
    UUID ship = hangar.ship(member, type).getId();
    for (int place = 1; place <= 3; place++) {
      loadout(ship, place, module);
    }

    runs.apply(catalogue("Module"), true);
    assertThat(notices()).as("nothing changed").isEmpty();

    runs.preview(catalogue("Display"));
    assertThat(notices()).as("a preview tells nobody").isEmpty();

    runs.apply(catalogue("Display"), true);
    assertThat(notices())
        .singleElement()
        .satisfies(notice -> {
          assertThat(notice.contextRecipientUserId()).isEqualTo(member.getId());
          assertThat(notice.renderParams()).isEqualTo(Map.of("ships", "1", "loadouts", "3"));
        });

    runs.apply(catalogue("Display"), true);
    assertThat(notices()).as("still the first one").hasSize(1);
  }

  private void loadout(@NotNull UUID ship, int place, @NotNull UUID module) {
    UUID loadout = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship_loadout (id, ship_id, place, name) VALUES (?, ?, ?, ?)",
        loadout,
        ship,
        place,
        "Fit " + place);
    jdbc.update(
        "INSERT INTO ship_loadout_entry (id, loadout_id, slot_path, item_id, acquisition)"
            + " VALUES (?, ?, ?, ?, 'UNKNOWN')",
        UUID.randomUUID(),
        loadout,
        SLOT,
        module);
  }

  /**
   * Builds a catalogue whose player ship has a slot for one item type.
   *
   * @param type the item type the slot takes
   * @return the catalogue file
   */
  private static byte @NotNull [] catalogue(@NotNull String type) {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.attachment(root, MODULE).put("itemType", "Module").put("size", 1);
    ObjectNode slot =
        P4kReducedRecords.port(
            P4kReducedRecords.loadout(root, P4kTestCatalogues.PLAYER_SHIP), SLOT);
    slot.putArray("types").addObject().put("type", type).putArray("subTypes");
    slot.putArray("requiredTags");
    return P4kTestCatalogues.bytes(root);
  }

  private @NotNull List<NoticeEvent> notices() {
    return events.stream(NoticeEvent.class)
        .filter(notice -> notice.eventType() == NotificationEventType.LOADOUT_STALE_AFTER_IMPORT)
        .toList();
  }
}
