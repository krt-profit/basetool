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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A reader that follows the loadout feed's cursor gets every loadout of overlapping transactions,
 * whichever commits first, and a note write only when it may read notes (REQ-LXCH-003,
 * REQ-XCH-013).
 */
@SpringBootTest
class ExchangeLoadoutFeedConcurrencyIntegrationTest {

  private static final Set<ExchangeFeedResource> WITHOUT_NOTES =
      EnumSet.of(ExchangeFeedResource.LOADOUT);

  private static final Set<ExchangeFeedResource> WITH_NOTES =
      EnumSet.of(ExchangeFeedResource.LOADOUT, ExchangeFeedResource.LOADOUT_NOTE);

  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  @Autowired private DataSource dataSource;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ApplicationContext context;
  @Autowired private ExchangeFeedReader reader;

  private UUID member;
  private UUID slowLoadout;
  private UUID fastLoadout;

  @BeforeEach
  void setUp() {
    HangarFixtures fixtures =
        HangarFixtures.of(context).withTag("loadout-cursor").withCommitted(committed);
    User owner = fixtures.user("owner");
    member = owner.getId();
    UUID ship =
        fixtures.ship(owner, fixtures.shipType("Cutter " + UUID.randomUUID(), true)).getId();
    slowLoadout = loadout(ship, 1);
    fastLoadout = loadout(ship, 2);
  }

  @Test
  void aCursorTakenWhileAnEarlierWriteIsOpenDeliversThatWriteAfterItsCommit() throws Exception {
    ExchangeFeedPosition start = reader.snapshotStart();
    List<String> delivered = new ArrayList<>();
    ExchangeFeedPosition whileOpen;
    try (Connection slow = dataSource.getConnection();
        Connection fast = dataSource.getConnection()) {
      slow.setAutoCommit(false);
      fast.setAutoCommit(false);
      touch(slow, slowLoadout);
      touch(fast, fastLoadout);
      fast.commit();

      ExchangeFeedReader.Changes open = reader.changes(member, WITHOUT_NOTES, start, 1);
      delivered.addAll(open.keys());
      whileOpen = open.next();
      slow.commit();
    }

    delivered.addAll(drain(whileOpen));

    assertThat(delivered).containsExactlyInAnyOrder(slowLoadout.toString(), fastLoadout.toString());
  }

  @Test
  void aSnapshotTakenWhileAWriteIsOpenIsFollowedByThatWrite() throws Exception {
    ExchangeFeedPosition start;
    try (Connection slow = dataSource.getConnection();
        Connection fast = dataSource.getConnection()) {
      slow.setAutoCommit(false);
      touch(slow, slowLoadout);
      touch(fast, fastLoadout);
      start = reader.snapshotStart();
      slow.commit();
    }

    assertThat(drain(start))
        .containsExactlyInAnyOrder(slowLoadout.toString(), fastLoadout.toString());
  }

  @Test
  void aNoteWriteReachesOnlyAReaderOfNotes() {
    ExchangeFeedPosition start = reader.snapshotStart();

    jdbc.update(
        "INSERT INTO ship_loadout_note (id, loadout_id, slot_path, note) VALUES (?, ?, 'a', 'x')",
        UUID.randomUUID(),
        fastLoadout);

    assertThat(reader.changes(member, WITHOUT_NOTES, start, 10).keys()).isEmpty();
    assertThat(reader.changes(member, WITH_NOTES, start, 10).keys())
        .containsExactly(fastLoadout.toString());
  }

  @Test
  void aLoadoutWhoseSlotsAndNoteChangedComesOnce() {
    ExchangeFeedPosition start = reader.snapshotStart();

    jdbc.update("UPDATE ship_loadout SET version = version + 1 WHERE id = ?", fastLoadout);
    jdbc.update(
        "INSERT INTO ship_loadout_note (id, loadout_id, slot_path, note) VALUES (?, ?, 'a', 'x')",
        UUID.randomUUID(),
        fastLoadout);

    assertThat(reader.changes(member, WITH_NOTES, start, 10).keys())
        .containsExactly(fastLoadout.toString());
  }

  /**
   * Follows the feed to its end in pages of one.
   *
   * @param from the position to start after
   * @return the delivered keys
   */
  private @NotNull List<String> drain(@NotNull ExchangeFeedPosition from) {
    List<String> keys = new ArrayList<>();
    ExchangeFeedReader.Changes page = reader.changes(member, WITHOUT_NOTES, from, 1);
    keys.addAll(page.keys());
    while (page.more()) {
      page = reader.changes(member, WITHOUT_NOTES, page.next(), 1);
      keys.addAll(page.keys());
    }
    return keys;
  }

  /**
   * Writes a loadout in a connection's open transaction.
   *
   * @param connection the connection
   * @param loadout the loadout
   * @throws SQLException if the write fails
   */
  private static void touch(@NotNull Connection connection, @NotNull UUID loadout)
      throws SQLException {
    try (PreparedStatement update =
        connection.prepareStatement("UPDATE ship_loadout SET version = version + 1 WHERE id = ?")) {
      update.setObject(1, loadout);
      assertThat(update.executeUpdate()).isOne();
    }
  }

  /**
   * Saves a loadout.
   *
   * @param ship its ship
   * @param place its place on the ship
   * @return its id
   */
  private @NotNull UUID loadout(@NotNull UUID ship, int place) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship_loadout (id, ship_id, place, name) VALUES (?, ?, ?, ?)",
        id,
        ship,
        place,
        "Loadout " + place);
    return id;
  }
}
