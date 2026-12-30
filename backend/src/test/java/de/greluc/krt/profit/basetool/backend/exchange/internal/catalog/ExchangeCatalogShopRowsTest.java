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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import static de.greluc.krt.profit.basetool.backend.exchange.internal.catalog.CatalogRowsOf.rowsOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueShopFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueShopReader;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShopDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShopItemDto;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.BooleanNode;
import tools.jackson.databind.node.StringNode;

/** The shops domain's rows, built in the member variant alone (REQ-CATX-002, REQ-CATX-027). */
@ExtendWith(MockitoExtension.class)
class ExchangeCatalogShopRowsTest {

  private static final Instant DELETED = Instant.parse("2026-12-01T00:00:00Z");
  private static final Instant HIDDEN = Instant.parse("2026-12-02T00:00:00Z");
  private static final Instant CORRECTED = Instant.parse("2026-12-10T08:00:00Z");
  private static final UUID ENTITY = UUID.randomUUID();
  private static final UUID OBJECT = UUID.randomUUID();
  private static final UUID OBJECT_GUID = UUID.randomUUID();
  private static final UUID ITEM = UUID.randomUUID();
  private static final UUID ITEM_GUID = UUID.randomUUID();

  @Mock private CatalogueShopReader reader;
  @Mock private CatalogueCorrectionReader corrections;

  @Test
  void theDomainIsTheShopsBuiltForMembersAloneWithoutRedirects() {
    ExchangeCatalogShopRows rows = new ExchangeCatalogShopRows(reader, corrections);

    assertThat(rows.domain()).isEqualTo(ExchangeCatalogDomain.SHOPS);
    assertThat(rows.domain().getSlug()).isEqualTo("shops");
    assertThat(rows.domain().variants()).containsExactly(ExchangeCatalogVariant.MEMBER);
    assertThat(rows.redirectKind()).isEmpty();
  }

  @Test
  void theShopsHaveNoPublicRows() {
    ExchangeCatalogShopRows rows = new ExchangeCatalogShopRows(reader, corrections);

    assertThat(rows.rows(ExchangeCatalogVariant.PUBLIC)).isEmpty();
    verifyNoInteractions(reader, corrections);
  }

  @Test
  void aMemberRowCarriesEveryValueTheStarmapLinkAndTheItemList() {
    CatalogueShopFacts shop = shop(UUID.randomUUID(), "COMMEX", null, null);
    when(reader.allShops()).thenReturn(List.of(shop));

    ExchangeCatalogShopDto member = memberRows().getFirst();

    assertThat(member.bt()).isEqualTo(shop.id());
    assertThat(member.guid()).isEqualTo(shop.p4kUuid());
    assertThat(member.retired()).isNull();
    assertThat(member.visibleInBasetool()).isTrue();
    assertThat(member.sources()).containsExactly("P4K");
    assertThat(member.key()).isEqualTo("100,200,300");
    assertThat(member.entityGuid()).isEqualTo(ENTITY);
    assertThat(member.entityName()).isEqualTo("SCShop_CommEx_TDD_NewBabbage");
    assertThat(member.registryName()).isEqualTo("TDD New Babbage");
    assertThat(member.starSystem()).isEqualTo("stanton");
    assertThat(member.locationName()).isEqualTo("NewBabbage");
    assertThat(member.kind()).isEqualTo("COMMEX");
    assertThat(member.brand()).isEqualTo("TDD");
    assertThat(member.commodityExchange()).isTrue();
    assertThat(member.inventory()).isEqualTo("tdd_newbabbage");
    assertThat(member.starmapObjectBt()).isEqualTo(OBJECT);
    assertThat(member.starmapObjectGuid()).isEqualTo(OBJECT_GUID);
    assertThat(member.items()).containsExactly(new ExchangeCatalogShopItemDto(ITEM, ITEM_GUID));
    assertThat(member.corrections()).isEmpty();
  }

  @Test
  void aKindTheWireDoesNotKnowIsUnknownAndAMissingOneStaysNull() {
    CatalogueShopFacts future = shop(UUID.randomUUID(), "SPACE_FLORIST", null, null);
    CatalogueShopFacts missing = shop(UUID.randomUUID(), null, null, null);
    when(reader.allShops()).thenReturn(List.of(future, missing));

    List<ExchangeCatalogShopDto> members = memberRows();

    assertThat(byBt(members, future.id()).kind()).isEqualTo("UNKNOWN");
    assertThat(byBt(members, missing.id()).kind()).isNull();
  }

  @Test
  void aShopWhoseItemListIsUnknownCarriesNoList() {
    CatalogueShopFacts shop = withoutItemList(shop(UUID.randomUUID(), "BAR", null, null));
    when(reader.allShops()).thenReturn(List.of(shop));

    ExchangeCatalogShopDto member = memberRows().getFirst();

    assertThat(member.items()).isNull();
    assertThat(member.inventory()).isNull();
  }

  @Test
  void aRetiredShopIsRetiredAndNotVisible() {
    CatalogueShopFacts deleted = shop(UUID.randomUUID(), "BAR", DELETED, null);
    CatalogueShopFacts hidden = shop(UUID.randomUUID(), "BAR", null, HIDDEN);
    when(reader.allShops()).thenReturn(List.of(deleted, hidden));

    List<ExchangeCatalogShopDto> members = memberRows();

    assertThat(byBt(members, deleted.id()).retired())
        .isEqualTo(new ExchangeCatalogRetiredDto("P4K_DELETED", DELETED));
    assertThat(byBt(members, deleted.id()).visibleInBasetool()).isFalse();
    assertThat(byBt(members, hidden.id()).retired())
        .isEqualTo(new ExchangeCatalogRetiredDto("P4K_HIDDEN", HIDDEN));
    assertThat(byBt(members, hidden.id()).visibleInBasetool()).isFalse();
  }

  @Test
  void rowsAreOrderedByTheirIdsText() {
    UUID low = UUID.fromString("00000000-0000-0000-0000-000000000001");
    UUID high = UUID.fromString("ffffffff-0000-0000-0000-000000000001");
    when(reader.allShops())
        .thenReturn(List.of(shop(high, "BAR", null, null), shop(low, "BAR", null, null)));

    assertThat(memberRows()).extracting(ExchangeCatalogShopDto::bt).containsExactly(low, high);
  }

  @Test
  void aCorrectedValueIsMarkedAtItsColumnAndAnItemAtTheList() {
    CatalogueShopFacts shop = shop(UUID.randomUUID(), "COMMEX", null, null);
    CatalogueShopFacts deleted = shop(UUID.randomUUID(), "COMMEX", DELETED, null);
    when(reader.allShops()).thenReturn(List.of(shop, deleted));
    List<CatalogueCorrection> marked =
        List.of(
            correction("brand", null, StringNode.valueOf("Tdd")),
            correction("location", null, StringNode.valueOf("Area18")),
            correction("commodityExchange", null, BooleanNode.FALSE),
            correction("itemGuids", 0, StringNode.valueOf(ITEM_GUID.toString())),
            correction("containers", 0, StringNode.valueOf("stanton")));
    when(corrections.appliedCorrections(CatalogueCorrectionReader.Kind.SHOP))
        .thenReturn(Map.of(shop.p4kUuid(), marked, deleted.p4kUuid(), marked));

    List<ExchangeCatalogShopDto> members = memberRows();

    assertThat(byBt(members, shop.id()).corrections())
        .extracting(ExchangeCatalogCorrectionDto::pointer)
        .containsExactly("/brand", "/locationName", "/commodityExchange", "/items");
    assertThat(byBt(members, deleted.id()).corrections()).isEmpty();
  }

  private List<ExchangeCatalogShopDto> memberRows() {
    return rowsOf(
        new ExchangeCatalogShopRows(reader, corrections),
        ExchangeCatalogVariant.MEMBER,
        ExchangeCatalogShopDto.class);
  }

  private static ExchangeCatalogShopDto byBt(List<ExchangeCatalogShopDto> rows, UUID bt) {
    return rows.stream().filter(row -> row.bt().equals(bt)).findFirst().orElseThrow();
  }

  private static CatalogueShopFacts shop(
      UUID id,
      @Nullable String kind,
      @Nullable Instant p4kDeletedAt,
      @Nullable Instant p4kHiddenAt) {
    return new CatalogueShopFacts(
        id,
        UUID.randomUUID(),
        "100,200,300",
        ENTITY,
        "SCShop_CommEx_TDD_NewBabbage",
        "TDD New Babbage",
        "stanton",
        "NewBabbage",
        kind,
        "TDD",
        true,
        "tdd_newbabbage",
        OBJECT,
        OBJECT_GUID,
        List.of(new CatalogueShopFacts.Item(ITEM, ITEM_GUID)),
        p4kDeletedAt,
        p4kHiddenAt);
  }

  private static CatalogueShopFacts withoutItemList(CatalogueShopFacts shop) {
    return new CatalogueShopFacts(
        shop.id(),
        shop.p4kUuid(),
        shop.key(),
        shop.entityGuid(),
        shop.entityName(),
        shop.registryName(),
        shop.starSystem(),
        shop.locationName(),
        shop.kind(),
        shop.brand(),
        shop.commodityExchange(),
        null,
        shop.starmapObjectId(),
        shop.starmapObjectP4kUuid(),
        null,
        shop.p4kDeletedAt(),
        shop.p4kHiddenAt());
  }

  private static CatalogueCorrection correction(
      String path, @Nullable Integer index, JsonNode raw) {
    return new CatalogueCorrection(
        path,
        path,
        index,
        raw,
        CORRECTED,
        CatalogueCorrection.State.ACTIVE,
        CatalogueCorrection.Source.CURATOR,
        "Korrigiert.",
        "Corrected.",
        null,
        null);
  }
}
