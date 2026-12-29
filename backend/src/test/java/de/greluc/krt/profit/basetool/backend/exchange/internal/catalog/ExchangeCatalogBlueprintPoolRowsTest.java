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
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueBlueprintPoolFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueBlueprintReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintPoolDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintPoolPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogBlueprintPoolSlotDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogCorrectionPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.DoubleNode;

/** The blueprint pools domain's rows in both variants (REQ-CATX-002, REQ-CATX-020). */
@ExtendWith(MockitoExtension.class)
class ExchangeCatalogBlueprintPoolRowsTest {

  private static final Instant P4K_DELETED = Instant.parse("2026-12-01T00:00:00Z");
  private static final Instant P4K_HIDDEN = Instant.parse("2026-12-02T00:00:00Z");
  private static final Instant CORRECTED = Instant.parse("2026-12-10T08:00:00Z");
  private static final UUID BLUEPRINT = UUID.randomUUID();
  private static final UUID BLUEPRINT_GUID = UUID.randomUUID();
  private static final UUID OTHER_GUID = UUID.randomUUID();

  @Mock private CatalogueBlueprintReader reader;
  @Mock private CatalogueCorrectionReader corrections;

  @Test
  void theDomainIsBlueprintPoolsAndItHasNoRedirects() {
    ExchangeCatalogBlueprintPoolRows rows =
        new ExchangeCatalogBlueprintPoolRows(reader, corrections);

    assertThat(rows.domain()).isEqualTo(ExchangeCatalogDomain.BLUEPRINT_POOLS);
    assertThat(rows.domain().getSlug()).isEqualTo("blueprint-pools");
    assertThat(rows.redirectKind()).isEmpty();
  }

  @Test
  void aMemberRowCarriesEverySlotInListOrderWhateverItsOrigin() {
    CatalogueBlueprintPoolFacts pool =
        pool(P4kValueOrigin.ENCRYPTED, P4kValueOrigin.ENCRYPTED, null, null);
    when(reader.allPools()).thenReturn(List.of(pool));

    ExchangeCatalogBlueprintPoolDto member = memberRows().getFirst();

    assertThat(member.bt()).isEqualTo(pool.id());
    assertThat(member.guid()).isEqualTo(pool.p4kUuid());
    assertThat(member.retired()).isNull();
    assertThat(member.visibleInBasetool()).isTrue();
    assertThat(member.sources()).containsExactly("P4K");
    assertThat(member.className()).isEqualTo("BP_POOL_COOLERS");
    assertThat(member.totalWeight()).isEqualTo(4.0);
    assertThat(member.slots())
        .containsExactly(
            new ExchangeCatalogBlueprintPoolSlotDto(0, BLUEPRINT, BLUEPRINT_GUID, 3.0),
            new ExchangeCatalogBlueprintPoolSlotDto(1, null, OTHER_GUID, 1.0),
            new ExchangeCatalogBlueprintPoolSlotDto(2, BLUEPRINT, BLUEPRINT_GUID, 3.0));
    assertThat(member.corrections()).isEmpty();
  }

  @Test
  void aHiddenPoolIsRetiredAndNotPublicWhileADeletedOneStaysPublic() {
    CatalogueBlueprintPoolFacts hidden =
        pool(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.UNENCRYPTED, P4K_DELETED, P4K_HIDDEN);
    CatalogueBlueprintPoolFacts deleted =
        pool(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.UNENCRYPTED, P4K_DELETED, null);
    when(reader.allPools()).thenReturn(List.of(hidden, deleted));

    List<ExchangeCatalogBlueprintPoolDto> members = memberRows();

    assertThat(members)
        .filteredOn(row -> row.bt().equals(hidden.id()))
        .extracting(ExchangeCatalogBlueprintPoolDto::retired)
        .containsExactly(new ExchangeCatalogRetiredDto("P4K_HIDDEN", P4K_HIDDEN));
    assertThat(members)
        .filteredOn(row -> row.bt().equals(deleted.id()))
        .extracting(ExchangeCatalogBlueprintPoolDto::retired)
        .containsExactly(new ExchangeCatalogRetiredDto("P4K_DELETED", P4K_DELETED));
    assertThat(publicRows())
        .extracting(ExchangeCatalogBlueprintPoolPublicDto::bt)
        .containsExactly(deleted.id());
  }

  @Test
  void aPublicRowCarriesOnlyAttestedValuesAndSlotsKeepingTheirIndex() {
    CatalogueBlueprintPoolFacts open =
        pool(P4kValueOrigin.UNENCRYPTED, P4kValueOrigin.ENCRYPTED, null, null);
    CatalogueBlueprintPoolFacts closed =
        pool(P4kValueOrigin.ENCRYPTED, P4kValueOrigin.ENCRYPTED, null, null);
    CatalogueBlueprintPoolFacts slotsOnly =
        pool(P4kValueOrigin.ENCRYPTED, P4kValueOrigin.UNENCRYPTED, null, null);
    when(reader.allPools()).thenReturn(List.of(open, closed, slotsOnly));

    List<ExchangeCatalogBlueprintPoolPublicDto> rows = publicRows();

    assertThat(rows)
        .extracting(ExchangeCatalogBlueprintPoolPublicDto::bt)
        .containsExactlyInAnyOrder(open.id(), slotsOnly.id());
    ExchangeCatalogBlueprintPoolPublicDto first =
        rows.stream().filter(row -> row.bt().equals(open.id())).findFirst().orElseThrow();
    assertThat(first.className()).isEqualTo("BP_POOL_COOLERS");
    assertThat(first.totalWeight()).isEqualTo(4.0);
    assertThat(first.slots())
        .containsExactly(
            new ExchangeCatalogBlueprintPoolSlotDto(0, BLUEPRINT, BLUEPRINT_GUID, 3.0),
            new ExchangeCatalogBlueprintPoolSlotDto(2, BLUEPRINT, BLUEPRINT_GUID, 3.0));
    ExchangeCatalogBlueprintPoolPublicDto second =
        rows.stream().filter(row -> row.bt().equals(slotsOnly.id())).findFirst().orElseThrow();
    assertThat(second.className()).isNull();
    assertThat(second.totalWeight()).isNull();
    assertThat(second.slots())
        .containsExactly(new ExchangeCatalogBlueprintPoolSlotDto(1, null, OTHER_GUID, 1.0));
  }

  @Test
  void theCorrectionsOfThePoolAreMarkedWhereTheRowDeliversThem() {
    CatalogueBlueprintPoolFacts pool =
        pool(P4kValueOrigin.ENCRYPTED, P4kValueOrigin.UNENCRYPTED, null, null);
    when(reader.allPools()).thenReturn(List.of(pool));
    when(corrections.appliedCorrections(CatalogueCorrectionReader.Kind.BLUEPRINT_POOL))
        .thenReturn(
            Map.of(
                pool.p4kUuid(),
                List.of(
                    correction("slots[0].weight", DoubleNode.valueOf(2.0)),
                    correction("slots[1].weight", DoubleNode.valueOf(0.5)),
                    correction("totalWeight", DoubleNode.valueOf(3.0)))));

    ExchangeCatalogBlueprintPoolDto member = memberRows().getFirst();
    ExchangeCatalogBlueprintPoolPublicDto publicRow = publicRows().getFirst();

    assertThat(member.corrections())
        .extracting(ExchangeCatalogCorrectionDto::pointer)
        .containsExactly("/slots/0/weight", "/slots/1/weight", "/totalWeight");
    assertThat(publicRow.corrections())
        .extracting(ExchangeCatalogCorrectionPublicDto::pointer)
        .containsExactly("/slots/0/weight");
  }

  private List<ExchangeCatalogBlueprintPoolDto> memberRows() {
    return rowsOf(
        new ExchangeCatalogBlueprintPoolRows(reader, corrections),
        ExchangeCatalogVariant.MEMBER,
        ExchangeCatalogBlueprintPoolDto.class);
  }

  private List<ExchangeCatalogBlueprintPoolPublicDto> publicRows() {
    return rowsOf(
        new ExchangeCatalogBlueprintPoolRows(reader, corrections),
        ExchangeCatalogVariant.PUBLIC,
        ExchangeCatalogBlueprintPoolPublicDto.class);
  }

  /**
   * Builds a pool of three slots: the first and last naming the same blueprint with the pool's
   * origin, the middle one naming a blueprint the Basetool does not hold with the given origin.
   */
  private static CatalogueBlueprintPoolFacts pool(
      P4kValueOrigin origin, P4kValueOrigin middleSlot, Instant p4kDeletedAt, Instant p4kHiddenAt) {
    return new CatalogueBlueprintPoolFacts(
        UUID.randomUUID(),
        UUID.randomUUID(),
        new CatalogueAttested<>("BP_POOL_COOLERS", origin),
        new CatalogueAttested<>(4.0, origin),
        List.of(
            new CatalogueBlueprintPoolFacts.Slot(BLUEPRINT_GUID, BLUEPRINT, 3.0, origin),
            new CatalogueBlueprintPoolFacts.Slot(OTHER_GUID, null, 1.0, middleSlot),
            new CatalogueBlueprintPoolFacts.Slot(BLUEPRINT_GUID, BLUEPRINT, 3.0, origin)),
        p4kDeletedAt,
        p4kHiddenAt);
  }

  private static CatalogueCorrection correction(String path, JsonNode raw) {
    return new CatalogueCorrection(
        path,
        path,
        null,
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
