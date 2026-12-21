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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFreshness;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFreshnessReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectPair;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectReader;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogEntryDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogPageDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRow;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Builds one catalogue domain's snapshot in both variants in one repeatable-read transaction
 * (REQ-CATX-005, REQ-CATX-006): packs the rows into pages, and stores a new version of a variant
 * only when the digest of its rows and redirects differs from the current version's, which it then
 * supersedes.
 */
@Component
@RequiredArgsConstructor
public class ExchangeCatalogSnapshotBuilder {

  /** The digest algorithm of a version's content. */
  private static final String DIGEST_ALGORITHM = "SHA-256";

  /** Separates the rows from the redirects in the digested content. */
  private static final byte CONTENT_SEPARATOR = 0;

  /** Ends each row in the digested content. */
  private static final byte ROW_END = '\n';

  /** The gateway path every page URL of the entry point starts with. */
  private static final String PAGE_PATH = "/exchange/v1/catalog/";

  private final CatalogueFreshnessReader freshnessReader;
  private final CatalogueRedirectReader redirectReader;
  private final ExchangeCatalogVersionRepository versions;
  private final ExchangeCatalogPageRepository pages;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  /**
   * Builds the snapshot of one domain.
   *
   * @param source the domain's rows
   * @return {@link ExchangeCatalogBuildOutcome#NEW_VERSION} when a variant got a new version,
   *     {@link ExchangeCatalogBuildOutcome#UNCHANGED} otherwise
   * @throws ExchangeCatalogBuildException when a row is larger than a page
   */
  @NotNull
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public ExchangeCatalogBuildOutcome build(@NotNull ExchangeCatalogRowSource source) {
    Instant now = clock.instant();
    Optional<CatalogueFreshness> freshness = freshnessReader.latestApplied();
    List<CatalogueRedirectPair> redirects =
        source.redirectKind().map(redirectReader::redirects).orElse(List.of());
    boolean changed = false;
    for (ExchangeCatalogVariant variant : ExchangeCatalogVariant.values()) {
      changed |= buildVariant(source, variant, freshness.orElse(null), redirects, now);
    }
    return changed
        ? ExchangeCatalogBuildOutcome.NEW_VERSION
        : ExchangeCatalogBuildOutcome.UNCHANGED;
  }

  /**
   * Builds one variant and stores it when its content changed.
   *
   * @param source the domain's rows
   * @param variant the variant
   * @param freshness the catalogue's freshness, or {@code null} before the first import
   * @param allRedirects the domain's redirects
   * @param now the build time
   * @return whether a new version was stored
   */
  private boolean buildVariant(
      @NotNull ExchangeCatalogRowSource source,
      @NotNull ExchangeCatalogVariant variant,
      @Nullable CatalogueFreshness freshness,
      @NotNull List<CatalogueRedirectPair> allRedirects,
      @NotNull Instant now) {
    ExchangeCatalogDomain domain = source.domain();
    List<? extends ExchangeCatalogRow> rows = source.rows(variant);
    List<CatalogueRedirectPair> redirects = redirectsOf(variant, rows, allRedirects);
    List<byte[]> rowBytes = rows.stream().map(objectMapper::writeValueAsBytes).toList();
    byte[] digest = digest(rowBytes, objectMapper.writeValueAsBytes(redirects));
    Optional<ExchangeCatalogVersion> current =
        versions.findByDomainAndVariantAndSupersededAtIsNull(domain, variant);
    if (current.isPresent() && Arrays.equals(current.get().getContentDigest(), digest)) {
      return false;
    }
    final long number = current.map(ExchangeCatalogVersion::getVersion).orElse(0L) + 1;
    current.ifPresent(previous -> previous.setSupersededAt(now));
    List<List<Integer>> packed = ExchangeCatalogPacker.pack(rowBytes);
    ExchangeCatalogVersion version = new ExchangeCatalogVersion();
    version.setId(UUID.randomUUID());
    version.setDomain(domain);
    version.setVariant(variant);
    version.setVersion(number);
    version.setContentDigest(digest);
    version.setRowCount(rows.size());
    version.setPageCount(packed.size());
    version.setBuiltAt(now);
    List<ExchangeCatalogPage> bodies = new ArrayList<>();
    int maxBytes = 0;
    for (int i = 0; i < packed.size(); i++) {
      List<ExchangeCatalogRow> pageRows =
          packed.get(i).stream().<ExchangeCatalogRow>map(rows::get).toList();
      byte[] body =
          objectMapper.writeValueAsBytes(
              new ExchangeCatalogPageDto(
                  domain.getSlug(), variant.name(), number, i + 1, packed.size(), pageRows));
      if (body.length > ExchangeCatalogPacker.MAX_PAGE_BYTES) {
        throw new ExchangeCatalogBuildException(
            "Catalogue page " + (i + 1) + " of " + body.length + " bytes exceeds a page.");
      }
      maxBytes = Math.max(maxBytes, body.length);
      bodies.add(
          new ExchangeCatalogPage(
              new ExchangeCatalogPage.Key(version.getId(), i + 1),
              body,
              body.length,
              pageRows.size()));
    }
    version.setMaxPageBytes(maxBytes);
    version.setEntry(
        objectMapper.writeValueAsString(
            entry(domain, variant, number, now, rows.size(), packed.size(), freshness, redirects)));
    versions.save(version);
    pages.saveAll(bodies);
    return true;
  }

  /**
   * Returns the redirects a variant lists: every one for members, only those to a row of the public
   * variant for it.
   *
   * @param variant the variant
   * @param rows the variant's rows
   * @param redirects the domain's redirects
   * @return the variant's redirects
   */
  @NotNull
  private static List<CatalogueRedirectPair> redirectsOf(
      @NotNull ExchangeCatalogVariant variant,
      @NotNull List<? extends ExchangeCatalogRow> rows,
      @NotNull List<CatalogueRedirectPair> redirects) {
    return switch (variant) {
      case MEMBER -> redirects;
      case PUBLIC -> {
        Set<UUID> published =
            rows.stream().map(ExchangeCatalogRow::bt).collect(Collectors.toUnmodifiableSet());
        yield redirects.stream().filter(pair -> published.contains(pair.toId())).toList();
      }
    };
  }

  /**
   * Builds the entry point of a version.
   *
   * @param domain the domain
   * @param variant the variant
   * @param version the snapshot version
   * @param builtAt the build time
   * @param rowCount the rows over all pages
   * @param pageCount the pages
   * @param freshness the catalogue's freshness, or {@code null} before the first import
   * @param redirects the variant's redirects
   * @return the entry point
   */
  @NotNull
  private static ExchangeCatalogEntryDto entry(
      @NotNull ExchangeCatalogDomain domain,
      @NotNull ExchangeCatalogVariant variant,
      long version,
      @NotNull Instant builtAt,
      int rowCount,
      int pageCount,
      @Nullable CatalogueFreshness freshness,
      @NotNull List<CatalogueRedirectPair> redirects) {
    List<String> pageUrls = new ArrayList<>(pageCount);
    for (int page = 1; page <= pageCount; page++) {
      pageUrls.add(PAGE_PATH + domain.getSlug() + "/v/" + version + "/" + page);
    }
    return new ExchangeCatalogEntryDto(
        domain.getSlug(),
        variant.name(),
        version,
        builtAt,
        rowCount,
        pageCount,
        pageUrls,
        freshness == null
            ? null
            : new ExchangeCatalogEntryDto.Build(freshness.buildVersion(), freshness.changeNumber()),
        patchOf(freshness),
        freshness == null
            ? null
            : new ExchangeCatalogEntryDto.ImportRun(
                freshness.runId(), freshness.exportedAt(), freshness.appliedAt()),
        freshness == null
            ? List.of()
            : freshness.completeness().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(kind ->
                    new ExchangeCatalogEntryDto.Completeness(kind.getKey(), kind.getValue()))
                .toList(),
        freshness == null ? null : freshness.lastCorrectionChangeAt(),
        ExchangeCatalogAttributions.of(variant),
        redirects.stream()
            .map(pair -> new ExchangeCatalogEntryDto.Redirect(pair.fromId(), pair.toId()))
            .toList());
  }

  /**
   * Returns the patch version of the freshness when both it and its origin are known.
   *
   * @param freshness the freshness, or {@code null}
   * @return the patch, or {@code null}
   */
  @Nullable
  private static ExchangeCatalogEntryDto.Patch patchOf(@Nullable CatalogueFreshness freshness) {
    if (freshness == null
        || freshness.patchVersion() == null
        || freshness.patchVersionOrigin() == null) {
      return null;
    }
    return new ExchangeCatalogEntryDto.Patch(
        freshness.patchVersion(), freshness.patchVersionOrigin());
  }

  /**
   * Computes the content digest of a variant: every row followed by a line end, a separator, then
   * the redirects.
   *
   * @param rows the serialised rows
   * @param redirects the serialised redirects
   * @return the SHA-256 digest
   */
  @NotNull
  private static byte[] digest(@NotNull List<byte[]> rows, @NotNull byte[] redirects) {
    MessageDigest digest;
    try {
      digest = MessageDigest.getInstance(DIGEST_ALGORITHM);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("The JVM offers no " + DIGEST_ALGORITHM, e);
    }
    for (byte[] row : rows) {
      digest.update(row);
      digest.update(ROW_END);
    }
    digest.update(CONTENT_SEPARATOR);
    digest.update(redirects);
    return digest.digest();
  }
}
