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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository.ExchangeItemKeyRow;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogKind;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeItemRef;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolveRequest;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolveResponse.Result;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolveResponse.Status;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * The exchange's item lookup reads each of its keys through an index, so resolving a reference
 * never reads the whole item catalogue (REQ-XCH-012, REQ-DATA-017).
 */
@SpringBootTest
@Transactional
class ExchangeItemKeyLookupPlanIntegrationTest {

  /**
   * The index behind each key of the lookup: id, class name, both UUIDs, UEX id, name, name key.
   */
  private static final List<String> KEY_INDEXES =
      List.of(
          "game_item_pkey",
          "idx_game_item_class_name_upper",
          "uk_game_item_external_uuid",
          "uq_game_item_p4k_uuid",
          "uk_game_item_uex_item_id",
          "idx_game_item_name_lower",
          "idx_game_item_name_key_lower");

  @Autowired private JdbcTemplate jdbc;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private ExchangeResolveService resolveService;

  private UUID item;
  private String className;

  @BeforeEach
  void setUp() {
    item = UUID.randomUUID();
    className = "KeyLookup_" + item;
    jdbc.update(
        "INSERT INTO game_item (id, name, class_name, kind, source_systems)"
            + " VALUES (?, ?, ?, 'GENERIC', 'UEX_ONLY')",
        item,
        "Key Lookup " + item,
        className);
  }

  @Test
  void everyKeyIsReadThroughItsIndex() {
    jdbc.execute("SET LOCAL enable_seqscan = off");
    jdbc.execute("SET LOCAL enable_indexscan = off");
    Map<String, Long> before = scans();

    List<ExchangeItemKeyRow> rows =
        gameItemRepository.findExchangeKeyRows(
            List.of(UUID.randomUUID()),
            List.of(className.toUpperCase(Locale.ROOT)),
            List.of(UUID.randomUUID()),
            List.of(-1),
            List.of("key lookup absent"),
            List.of("key_lookup_absent"));

    Map<String, Long> after = scans();
    assertThat(KEY_INDEXES)
        .allSatisfy(
            index -> assertThat(after.get(index)).as(index).isGreaterThan(before.get(index)));
    assertThat(rows).extracting(ExchangeItemKeyRow::id).containsExactly(item);
  }

  @Test
  void aRecordNameResolvesWhateverItsCase() {
    ExchangeItemRef ref =
        new ExchangeItemRef(
            null, null, className.toLowerCase(Locale.ROOT), null, null, null, null, null, null);

    Result result =
        resolveService
            .resolve(new ExchangeResolveRequest(ExchangeCatalogKind.ITEM, List.of(ref)))
            .results()
            .getFirst();

    assertThat(result.status()).isEqualTo(Status.RESOLVED);
    assertThat(result.ref()).isNotNull();
    assertThat(result.ref().bt()).isEqualTo(item.toString());
  }

  /**
   * Reads how often this transaction has scanned each key index so far.
   *
   * @return the scan count per index name
   */
  private @NotNull Map<String, Long> scans() {
    Map<String, Long> scans = new HashMap<>();
    for (String index : KEY_INDEXES) {
      scans.put(
          index,
          jdbc.queryForObject(
              "SELECT pg_stat_get_xact_numscans(CAST(? AS regclass))", Long.class, index));
    }
    return scans;
  }
}
