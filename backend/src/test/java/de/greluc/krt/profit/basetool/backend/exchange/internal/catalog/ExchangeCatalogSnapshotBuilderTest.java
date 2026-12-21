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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFreshness;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFreshnessReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectPair;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectReader;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogManufacturerPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRow;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The snapshot build: versioning by content digest and the stored pages (REQ-CATX-005, -006). */
@ExtendWith(MockitoExtension.class)
class ExchangeCatalogSnapshotBuilderTest {

  private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  private static final UUID ROW = UUID.fromString("00000000-0000-0000-0000-000000000001");

  @Mock private CatalogueFreshnessReader freshness;
  @Mock private CatalogueRedirectReader redirects;
  @Mock private ExchangeCatalogVersionRepository versions;
  @Mock private ExchangeCatalogPageRepository pages;

  private final List<ExchangeCatalogRow> rows = new ArrayList<>();

  @BeforeEach
  void setUp() {
    rows.add(new ExchangeCatalogManufacturerPublicDto(ROW, null, null, "AEGS", List.of()));
    lenient()
        .when(freshness.latestApplied())
        .thenReturn(
            Optional.of(
                new CatalogueFreshness(
                    UUID.randomUUID(),
                    "4.4.0-live.1",
                    7L,
                    "4.4.0",
                    "PUBLIC_PATCH",
                    NOW.minusSeconds(7_200),
                    NOW.minusSeconds(3_600),
                    Map.of("MANUFACTURER", "COMPLETE"),
                    null)));
    lenient().when(redirects.redirects(CatalogueRedirectKind.MANUFACTURER)).thenReturn(List.of());
  }

  @Test
  void theFirstBuildStoresVersionOneOfBothVariantsWithItsPagesAndEntry() {
    when(versions.findByDomainAndVariantAndSupersededAtIsNull(any(), any()))
        .thenReturn(Optional.empty());

    assertThat(builder().build(source())).isEqualTo(ExchangeCatalogBuildOutcome.NEW_VERSION);

    ArgumentCaptor<ExchangeCatalogVersion> saved =
        ArgumentCaptor.forClass(ExchangeCatalogVersion.class);
    verify(versions, times(2)).save(saved.capture());
    ExchangeCatalogVersion member =
        saved.getAllValues().stream()
            .filter(v -> v.getVariant() == ExchangeCatalogVariant.MEMBER)
            .findFirst()
            .orElseThrow();
    assertThat(member.getVersion()).isEqualTo(1L);
    assertThat(member.getRowCount()).isEqualTo(1);
    assertThat(member.getPageCount()).isEqualTo(1);
    assertThat(member.getBuiltAt()).isEqualTo(NOW);
    JsonNode entry = MAPPER.readTree(member.getEntry());
    assertThat(entry.get("domain").asString()).isEqualTo("manufacturers");
    assertThat(entry.get("variant").asString()).isEqualTo("MEMBER");
    assertThat(entry.get("version").asLong()).isEqualTo(1L);
    assertThat(entry.get("pages").get(0).asString())
        .isEqualTo("/exchange/v1/catalog/manufacturers/v/1/1");
    assertThat(entry.get("build").get("changeNumber").asLong()).isEqualTo(7L);
    assertThat(entry.get("attribution")).hasSize(2);

    @SuppressWarnings("unchecked")
    ArgumentCaptor<List<ExchangeCatalogPage>> stored = ArgumentCaptor.forClass(List.class);
    verify(pages, times(2)).saveAll(stored.capture());
    ExchangeCatalogPage page = stored.getAllValues().getFirst().getFirst();
    JsonNode body = MAPPER.readTree(new String(page.getBody(), StandardCharsets.UTF_8));
    assertThat(body.get("page").asInt()).isEqualTo(1);
    assertThat(body.get("pageCount").asInt()).isEqualTo(1);
    assertThat(body.get("rows").get(0).get("code").asString()).isEqualTo("AEGS");
    assertThat(page.getByteSize()).isEqualTo(page.getBody().length);
  }

  @Test
  void thePublicVariantCreditsOnlyTheP4k() {
    when(versions.findByDomainAndVariantAndSupersededAtIsNull(any(), any()))
        .thenReturn(Optional.empty());

    builder().build(source());

    ArgumentCaptor<ExchangeCatalogVersion> saved =
        ArgumentCaptor.forClass(ExchangeCatalogVersion.class);
    verify(versions, times(2)).save(saved.capture());
    ExchangeCatalogVersion published =
        saved.getAllValues().stream()
            .filter(v -> v.getVariant() == ExchangeCatalogVariant.PUBLIC)
            .findFirst()
            .orElseThrow();
    JsonNode attribution = MAPPER.readTree(published.getEntry()).get("attribution");
    assertThat(attribution).hasSize(1);
    assertThat(attribution.get(0).get("source").asString()).isEqualTo("P4K");
  }

  @Test
  void thePublicVariantsPagesLieBelowThePublicRoute() {
    when(versions.findByDomainAndVariantAndSupersededAtIsNull(any(), any()))
        .thenReturn(Optional.empty());

    builder().build(source());

    ArgumentCaptor<ExchangeCatalogVersion> saved =
        ArgumentCaptor.forClass(ExchangeCatalogVersion.class);
    verify(versions, times(2)).save(saved.capture());
    ExchangeCatalogVersion published =
        saved.getAllValues().stream()
            .filter(v -> v.getVariant() == ExchangeCatalogVariant.PUBLIC)
            .findFirst()
            .orElseThrow();
    JsonNode entry = MAPPER.readTree(published.getEntry());
    assertThat(entry.get("variant").asString()).isEqualTo("PUBLIC");
    assertThat(entry.get("pages").get(0).asString())
        .isEqualTo("/catalog/v1/public/manufacturers/v/1/1");
  }

  @Test
  void anUnchangedContentAddsNoVersion() {
    when(versions.findByDomainAndVariantAndSupersededAtIsNull(any(), any()))
        .thenReturn(Optional.empty());
    builder().build(source());
    ArgumentCaptor<ExchangeCatalogVersion> first =
        ArgumentCaptor.forClass(ExchangeCatalogVersion.class);
    verify(versions, times(2)).save(first.capture());
    clearInvocations(versions);
    clearInvocations(pages);
    for (ExchangeCatalogVersion built : first.getAllValues()) {
      when(versions.findByDomainAndVariantAndSupersededAtIsNull(
              ExchangeCatalogDomain.MANUFACTURERS, built.getVariant()))
          .thenReturn(Optional.of(built));
    }

    assertThat(builder().build(source())).isEqualTo(ExchangeCatalogBuildOutcome.UNCHANGED);

    verify(versions, never()).save(any());
    verify(pages, never()).saveAll(anyList());
  }

  @Test
  void aChangedRowAddsTheNextVersionAndSupersedesTheCurrentOne() {
    ExchangeCatalogVersion current = new ExchangeCatalogVersion();
    current.setId(UUID.randomUUID());
    current.setDomain(ExchangeCatalogDomain.MANUFACTURERS);
    current.setVariant(ExchangeCatalogVariant.MEMBER);
    current.setVersion(4L);
    current.setContentDigest(new byte[32]);
    when(versions.findByDomainAndVariantAndSupersededAtIsNull(any(), any()))
        .thenReturn(Optional.of(current));
    rows.add(
        new ExchangeCatalogManufacturerPublicDto(UUID.randomUUID(), null, null, "RSI", List.of()));

    assertThat(builder().build(source())).isEqualTo(ExchangeCatalogBuildOutcome.NEW_VERSION);

    assertThat(current.getSupersededAt()).isEqualTo(NOW);
    ArgumentCaptor<ExchangeCatalogVersion> saved =
        ArgumentCaptor.forClass(ExchangeCatalogVersion.class);
    verify(versions, atLeastOnce()).save(saved.capture());
    assertThat(saved.getAllValues())
        .filteredOn(v -> v != current)
        .extracting(ExchangeCatalogVersion::getVersion)
        .containsOnly(5L);
  }

  @Test
  void theRedirectsOfTheDomainsKindAreListedInTheEntry() {
    UUID retired = UUID.randomUUID();
    when(redirects.redirects(CatalogueRedirectKind.MANUFACTURER))
        .thenReturn(List.of(new CatalogueRedirectPair(retired, ROW)));
    when(versions.findByDomainAndVariantAndSupersededAtIsNull(any(), any()))
        .thenReturn(Optional.empty());

    builder().build(source());

    ArgumentCaptor<ExchangeCatalogVersion> saved =
        ArgumentCaptor.forClass(ExchangeCatalogVersion.class);
    verify(versions, times(2)).save(saved.capture());
    for (ExchangeCatalogVersion version : saved.getAllValues()) {
      JsonNode redirect = MAPPER.readTree(version.getEntry()).get("redirects").get(0);
      assertThat(redirect.get("fromBt").asString()).isEqualTo(retired.toString());
      assertThat(redirect.get("toBt").asString()).isEqualTo(ROW.toString());
    }
  }

  @Test
  void aDomainWhoseRowsAreNeverMergedListsNoRedirects() {
    when(versions.findByDomainAndVariantAndSupersededAtIsNull(any(), any()))
        .thenReturn(Optional.empty());

    builder().build(source(ExchangeCatalogDomain.BLUEPRINTS, null));

    ArgumentCaptor<ExchangeCatalogVersion> saved =
        ArgumentCaptor.forClass(ExchangeCatalogVersion.class);
    verify(versions, times(2)).save(saved.capture());
    for (ExchangeCatalogVersion version : saved.getAllValues()) {
      assertThat(version.getDomain()).isEqualTo(ExchangeCatalogDomain.BLUEPRINTS);
      assertThat(MAPPER.readTree(version.getEntry()).get("redirects").isEmpty()).isTrue();
    }
    verifyNoInteractions(redirects);
  }

  @Test
  void aMemberOnlyDomainStoresNoPublicVersion() {
    when(versions.findByDomainAndVariantAndSupersededAtIsNull(
            ExchangeCatalogDomain.SHOPS, ExchangeCatalogVariant.MEMBER))
        .thenReturn(Optional.empty());

    builder().build(source(ExchangeCatalogDomain.SHOPS, null));

    ArgumentCaptor<ExchangeCatalogVersion> saved =
        ArgumentCaptor.forClass(ExchangeCatalogVersion.class);
    verify(versions).save(saved.capture());
    assertThat(saved.getValue().getVariant()).isEqualTo(ExchangeCatalogVariant.MEMBER);
    verify(versions, never())
        .findByDomainAndVariantAndSupersededAtIsNull(
            ExchangeCatalogDomain.SHOPS, ExchangeCatalogVariant.PUBLIC);
  }

  @Test
  void onlyTheShopsAreBuiltInTheMemberVariantAlone() {
    assertThat(ExchangeCatalogDomain.SHOPS.variants())
        .containsExactly(ExchangeCatalogVariant.MEMBER);
    assertThat(ExchangeCatalogDomain.STARMAP.variants())
        .containsExactly(ExchangeCatalogVariant.PUBLIC, ExchangeCatalogVariant.MEMBER);
    assertThat(ExchangeCatalogDomain.values())
        .filteredOn(domain -> domain.variants().size() == 1)
        .containsExactly(ExchangeCatalogDomain.SHOPS);
  }

  private ExchangeCatalogSnapshotBuilder builder() {
    return new ExchangeCatalogSnapshotBuilder(
        freshness, redirects, versions, pages, MAPPER, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private ExchangeCatalogRowSource source() {
    return source(ExchangeCatalogDomain.MANUFACTURERS, CatalogueRedirectKind.MANUFACTURER);
  }

  private ExchangeCatalogRowSource source(
      ExchangeCatalogDomain domain, @Nullable CatalogueRedirectKind redirectKind) {
    return new ExchangeCatalogRowSource() {
      @Override
      public ExchangeCatalogDomain domain() {
        return domain;
      }

      @Override
      public Optional<CatalogueRedirectKind> redirectKind() {
        return Optional.ofNullable(redirectKind);
      }

      @Override
      public List<? extends ExchangeCatalogRow> rows(ExchangeCatalogVariant variant) {
        return List.copyOf(rows);
      }
    };
  }
}
