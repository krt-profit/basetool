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

package de.greluc.krt.profit.basetool.backend.migration;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Migration test for {@code V795__exchange_journal_write_order.sql}: the entries a journal already
 * holds are kept and numbered in the order the table stores them, and later ones follow
 * (REQ-XCH-022).
 */
@SpringBootTest
@Transactional
class V795ExchangeJournalWriteOrderMigrationTest {

  private static final String SCRIPT = "db/migration/V795__exchange_journal_write_order.sql";

  @Autowired private JdbcTemplate jdbc;
  @Autowired private UserRepository users;

  private UUID member;

  @BeforeEach
  void restoreTheTableBeforeTheMigration() {
    User owner = new User();
    owner.setId(UUID.randomUUID());
    owner.setUsername("v795-member");
    owner.setApprovalStatus(ApprovalStatus.ACTIVE);
    owner.setInKeycloak(true);
    member = users.saveAndFlush(owner).getId();
    jdbc.execute("ALTER TABLE exchange_journal DROP COLUMN seq");
  }

  @Test
  void existingEntriesKeepTheirPlace_andLaterOnesFollow() throws IOException {
    List<UUID> written = LongStream.of(3L, 1L, 2L).mapToObj(low -> new UUID(795L, low)).toList();
    written.forEach(this::write);

    jdbc.execute(new ClassPathResource(SCRIPT).getContentAsString(StandardCharsets.UTF_8));
    UUID later = new UUID(795L, 0L);
    write(later);

    assertThat(
            jdbc.queryForList(
                "SELECT id FROM exchange_journal WHERE user_id = ? ORDER BY seq",
                UUID.class,
                member))
        .containsExactly(written.get(0), written.get(1), written.get(2), later);
  }

  private void write(UUID id) {
    jdbc.update(
        """
        INSERT INTO exchange_journal (id, user_id, client_id, installation_key, batch_id, resource,
          entity_key, action, removal)
        VALUES (?, ?, 'v795', 'v795', ?, 'SHIP', 'v795', 'SHIP_UPSERT', FALSE)
        """,
        id,
        member,
        member);
  }
}
