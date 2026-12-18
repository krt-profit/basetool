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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintCatalogueMetadata;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemCatalogueMetadata;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * A sync that stamps a catalogue row and hands it equal Wiki evidence leaves the stored JSON in
 * place instead of writing it again, so the daily UEX and Wiki syncs do not grow the TOAST tables
 * (REQ-DATA-016).
 */
@SpringBootTest
@Transactional
class SyncStampKeepsStoredMetadataTest {

  /**
   * Random hex compresses too little to stay inline, so PostgreSQL stores the value out of line.
   */
  private static final int OUT_OF_LINE_UUIDS = 200;

  @Autowired private GameItemRepository items;
  @Autowired private BlueprintRepository blueprints;
  @Autowired private EntityManager entities;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void stampingAnItem_keepsItsStoredWikiMetadata() {
    String gameVersion = outOfLineText();
    GameItem item = new GameItem();
    item.setName("Sync stamp item " + UUID.randomUUID());
    item.setExternalUuid(UUID.randomUUID());
    item.setWikiMetadata(itemMetadata(gameVersion));
    UUID id = items.saveAndFlush(item).getId();
    Long stored = chunkId("game_item", id);
    entities.clear();

    GameItem synced = items.findById(id).orElseThrow();
    synced.setWikiMetadata(itemMetadata(gameVersion));
    synced.setUexSyncedAt(Instant.now());
    entities.flush();

    assertThat(stored).isNotNull();
    assertThat(chunkId("game_item", id)).isEqualTo(stored);
    assertThat(isStamped("game_item", "uex_synced_at", id)).isTrue();
  }

  @Test
  void stampingABlueprint_keepsItsStoredWikiMetadata() {
    String gameVersion = outOfLineText();
    Blueprint blueprint = new Blueprint();
    blueprint.setScwikiUuid(UUID.randomUUID());
    blueprint.setScwikiKey("BP_SYNC_STAMP_" + UUID.randomUUID());
    blueprint.setOutputName("Sync stamp blueprint");
    blueprint.setWikiMetadata(blueprintMetadata(gameVersion));
    UUID id = blueprints.saveAndFlush(blueprint).getId();
    Long stored = chunkId("blueprint", id);
    entities.clear();

    Blueprint synced = blueprints.findById(id).orElseThrow();
    synced.setWikiMetadata(blueprintMetadata(gameVersion));
    synced.setScwikiSyncedAt(Instant.now());
    entities.flush();

    assertThat(stored).isNotNull();
    assertThat(chunkId("blueprint", id)).isEqualTo(stored);
    assertThat(isStamped("blueprint", "scwiki_synced_at", id)).isTrue();
  }

  /**
   * Reads the TOAST value id of a row's stored {@code wiki_metadata}; a value written again gets a
   * new one.
   *
   * @param table {@code game_item} or {@code blueprint}
   * @param id the row
   * @return the value id, or {@code null} when the value is stored inline
   */
  private Long chunkId(@NotNull String table, @NotNull UUID id) {
    return jdbc.queryForObject(
        "SELECT pg_column_toast_chunk_id(wiki_metadata) FROM " + table + " WHERE id = ?",
        Long.class,
        id);
  }

  /**
   * Tells whether a row carries a sync stamp.
   *
   * @param table the table
   * @param column the stamp column
   * @param id the row
   * @return whether the stamp is stored
   */
  private Boolean isStamped(@NotNull String table, @NotNull String column, @NotNull UUID id) {
    return jdbc.queryForObject(
        "SELECT " + column + " IS NOT NULL FROM " + table + " WHERE id = ?", Boolean.class, id);
  }

  @NotNull
  private static String outOfLineText() {
    return Stream.generate(UUID::randomUUID)
        .limit(OUT_OF_LINE_UUIDS)
        .map(UUID::toString)
        .collect(Collectors.joining());
  }

  @NotNull
  private static ItemCatalogueMetadata itemMetadata(@NotNull String gameVersion) {
    return new ItemCatalogueMetadata(
        ItemCatalogueMetadata.Source.SC_WIKI,
        gameVersion,
        Set.of(),
        null,
        true,
        List.of("weapon"),
        List.of(),
        List.of(),
        List.of(),
        null,
        List.of(),
        null,
        List.of(),
        List.of(),
        null);
  }

  @NotNull
  private static BlueprintCatalogueMetadata blueprintMetadata(@NotNull String gameVersion) {
    return new BlueprintCatalogueMetadata(
        BlueprintCatalogueMetadata.Source.SC_WIKI,
        gameVersion,
        Set.of(),
        List.of(),
        List.of(),
        null,
        List.of());
  }
}
