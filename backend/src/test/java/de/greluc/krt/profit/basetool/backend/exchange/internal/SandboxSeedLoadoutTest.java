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
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutSlotDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEntryStatus;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import java.io.IOException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * The loadout of the sandbox seed against the migrated schema (REQ-XCH-029, REQ-LXCH-003): the feed
 * answers it as the sandbox page says. The seed runs twice in the test's transaction, which is
 * rolled back afterwards.
 */
@SpringBootTest
@Transactional
class SandboxSeedLoadoutTest {

  private static final UUID MEMBER = UUID.fromString("5a4d0000-0000-4000-8000-000000000001");
  private static final ExchangeLoadoutReader READER =
      new ExchangeLoadoutReader(
          new ExchangeCaller(MEMBER, "sandbox-client", "sandbox-seed-test"),
          NotesAccess.GRANTED,
          true);

  @Autowired private JdbcTemplate jdbc;
  @Autowired private ExchangeLoadoutFeedService feed;

  @Test
  void theMemberHoldsOneActiveLoadout_withAGunThatFitsAndOneThatIsRetired() throws IOException {
    SandboxSeedScript.apply(jdbc);
    SandboxSeedScript.apply(jdbc);

    assertThat(feed.page(READER, null, 50).items())
        .singleElement()
        .satisfies(loadout -> {
          assertThat(loadout.name()).isEqualTo("Sandbox Escort");
          assertThat(loadout.shipId()).isEqualTo("5a4d0000-0000-4000-8000-000000002101");
          assertThat(loadout.active()).isTrue();
          assertThat(loadout.dormant()).isFalse();
          assertThat(loadout.slots())
              .extracting(ExchangeLoadoutSlotDto::slot, ExchangeLoadoutSlotDto::status)
              .containsExactly(
                  tuple("hardpoint_weapon_left", LoadoutEntryStatus.FITS),
                  tuple("hardpoint_weapon_right", LoadoutEntryStatus.ITEM_RETIRED));
        });
  }
}
