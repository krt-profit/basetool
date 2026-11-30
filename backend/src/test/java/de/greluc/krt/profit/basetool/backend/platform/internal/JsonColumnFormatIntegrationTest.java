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

package de.greluc.krt.profit.basetool.backend.platform.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemCatalogueMetadata;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemCatalogueMetadata.UexPriceEvidence;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.type.format.jackson.Jackson3JsonFormatMapper;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Verifies that Hibernate maps the JSON columns with the mapper of {@link JsonColumnFormatConfig}
 * and still reads a row the Jackson 2 mapper stored (REQ-DATA-049).
 */
@SpringBootTest
class JsonColumnFormatIntegrationTest {

  private static final Instant SOURCE_UPDATED = Instant.ofEpochSecond(1_796_033_730L, 123_456_789L);

  private static final Instant PRICE_UPDATED = Instant.ofEpochSecond(1_787_816_919L);

  private static final String JACKSON2_METADATA =
      """
      {"source":"SC_WIKI","gameVersion":"4.10.2-LIVE.12881860","requestedIncludes":[],
       "geometry":null,"lootable":true,"tags":["weapon"],"requiredTags":[],"ports":[],"images":[],
       "baseVariant":null,"variants":[],"relatedItems":null,"vehicles":[],
       "uexPriceEvidence":[{"origin":"UEX_VIA_SC_WIKI","priceBuy":1200.5,"priceSell":null,
         "priceRent":null,"terminalId":42,"terminalCode":"TDD","terminalName":"Trade Terminal",
         "location":null,"updatedAt":1787816919.000000000,"gameVersion":"4.10.2","uexLink":null,
         "authoritative":false}],
       "sourceUpdatedAt":1796033730.123456789}
      """;

  @Autowired private EntityManagerFactory entityManagerFactory;
  @Autowired private EntityManager entities;
  @Autowired private GameItemRepository items;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void hibernateMapsJsonColumnsWithAJackson3Mapper() {
    assertThat(
            entityManagerFactory
                .unwrap(SessionFactoryImplementor.class)
                .getSessionFactoryOptions()
                .getJsonFormatMapper())
        .isInstanceOf(Jackson3JsonFormatMapper.class);
  }

  @Test
  @Transactional
  void storesEveryInstantOfAJsonColumnAsAnIsoUtcString() {
    UUID id = items.saveAndFlush(item(metadata())).getId();

    assertThat(
            jdbc.queryForMap(
                "SELECT jsonb_typeof(wiki_metadata -> 'sourceUpdatedAt') AS source_type,"
                    + " wiki_metadata ->> 'sourceUpdatedAt' AS source_value,"
                    + " jsonb_typeof(wiki_metadata #> '{uexPriceEvidence,0,updatedAt}') AS"
                    + " price_type, wiki_metadata #>> '{uexPriceEvidence,0,updatedAt}' AS"
                    + " price_value FROM game_item WHERE id = ?",
                id))
        .containsEntry("source_type", "string")
        .containsEntry("source_value", "2026-11-30T10:15:30.123456789Z")
        .containsEntry("price_type", "string")
        .containsEntry("price_value", PRICE_UPDATED.toString());
  }

  @Test
  @Transactional
  void readsARowWhoseInstantsJackson2StoredAsDecimalEpochSeconds() {
    UUID id = items.saveAndFlush(item(null)).getId();
    jdbc.update(
        "UPDATE game_item SET wiki_metadata = CAST(? AS jsonb) WHERE id = ?",
        JACKSON2_METADATA,
        id);
    entities.clear();

    ItemCatalogueMetadata metadata = items.findById(id).orElseThrow().getWikiMetadata();

    assertThat(metadata).isNotNull();
    assertThat(metadata.sourceUpdatedAt()).isEqualTo(SOURCE_UPDATED);
    assertThat(metadata.uexPriceEvidence())
        .singleElement()
        .extracting(UexPriceEvidence::updatedAt)
        .isEqualTo(PRICE_UPDATED);
  }

  @NotNull
  private static GameItem item(@Nullable ItemCatalogueMetadata metadata) {
    GameItem item = new GameItem();
    item.setName("JSON column format " + UUID.randomUUID());
    item.setExternalUuid(UUID.randomUUID());
    item.setWikiMetadata(metadata);
    return item;
  }

  @NotNull
  private static ItemCatalogueMetadata metadata() {
    return new ItemCatalogueMetadata(
        ItemCatalogueMetadata.Source.SC_WIKI,
        "4.10.2-LIVE.12881860",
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
        List.of(
            new UexPriceEvidence(
                ItemCatalogueMetadata.PriceOrigin.UEX_VIA_SC_WIKI,
                new BigDecimal("1200.5"),
                null,
                null,
                42,
                "TDD",
                "Trade Terminal",
                null,
                PRICE_UPDATED,
                "4.10.2",
                null)),
        SOURCE_UPDATED);
  }
}
