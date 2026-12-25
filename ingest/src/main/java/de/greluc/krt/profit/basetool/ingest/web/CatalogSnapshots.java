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

package de.greluc.krt.profit.basetool.ingest.web;

import de.greluc.krt.profit.basetool.ingest.contract.Sha256;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.ETag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;

/**
 * The answers both catalogue routes give a checked snapshot document (REQ-CATX-004, REQ-CATX-005):
 * an entry point tagged with its version as a strong {@code ETag}, {@code 304} for a matching
 * {@code If-None-Match}, and a page; each route passes its own {@code Cache-Control}.
 */
final class CatalogSnapshots {

  /** The detail of a page request whose version or page is malformed or unknown. */
  static final String NOT_FOUND_DETAIL = "No such catalogue version or page.";

  /** A snapshot version: a positive integer of at most 18 digits, so it fits a {@code long}. */
  private static final Pattern VERSION = Pattern.compile("^[1-9][0-9]{0,17}$");

  /** A page number: a positive integer of at most 6 digits. */
  private static final Pattern PAGE = Pattern.compile("^[1-9][0-9]{0,5}$");

  /** The entry point's member that names the version, and so the {@code ETag}. */
  private static final String VERSION_FIELD = "version";

  /** The backend's page path between a domain and its version. */
  private static final String BACKEND_VERSION = "/v/";

  private CatalogSnapshots() {}

  /**
   * Tells whether a page request names a version and a page the patterns admit.
   *
   * @param version the raw snapshot version
   * @param page the raw page number
   * @return {@code true} when both are positive integers within their bounds
   */
  static boolean wellFormed(@NotNull String version, @NotNull String page) {
    return VERSION.matcher(version).matches() && PAGE.matcher(page).matches();
  }

  /**
   * Builds a page's path below a domain's backend path.
   *
   * @param domain the domain
   * @param version the checked snapshot version
   * @param page the checked page number
   * @return {@code <slug>/v/<version>/<page>}
   */
  static @NotNull String pagePath(
      @NotNull CatalogDomain domain, @NotNull String version, @NotNull String page) {
    return domain.getSlug() + BACKEND_VERSION + version + "/" + page;
  }

  /**
   * Answers a checked entry point, or {@code 304} without a body when the client holds its version.
   *
   * @param body the entry point, checked against its schema
   * @param ifNoneMatch the entity tags the client holds, or {@code null}
   * @param cacheControl the route's {@code Cache-Control} of the entry point and its {@code 304}
   * @return {@code 200} with the version as {@code ETag}, or {@code 304}
   */
  static @NotNull ResponseEntity<?> entry(
      @NotNull JsonNode body, @Nullable String ifNoneMatch, @NotNull String cacheControl) {
    return tagged(
        body, String.valueOf(body.get(VERSION_FIELD).longValue()), ifNoneMatch, cacheControl);
  }

  /**
   * Answers a checked document under a digest of all it holds, or {@code 304} without a body when
   * the client holds the same document.
   *
   * @param body the document, checked against its schema
   * @param ifNoneMatch the entity tags the client holds, or {@code null}
   * @param cacheControl the route's {@code Cache-Control}
   * @return {@code 200} with the digest as strong {@code ETag}, or {@code 304}
   */
  static @NotNull ResponseEntity<?> digested(
      @NotNull JsonNode body, @Nullable String ifNoneMatch, @NotNull String cacheControl) {
    String digest = Sha256.hex(body.toString().getBytes(StandardCharsets.UTF_8));
    return tagged(body, digest, ifNoneMatch, cacheControl);
  }

  /**
   * Answers a checked document under a strong entity tag, or {@code 304} without a body when the
   * client holds that tag.
   *
   * @param body the document, checked against its schema
   * @param version the document's version, the opaque value of its {@code ETag}
   * @param ifNoneMatch the entity tags the client holds, or {@code null}
   * @param cacheControl the route's {@code Cache-Control}
   * @return {@code 200} with the {@code ETag}, or {@code 304}
   */
  static @NotNull ResponseEntity<?> tagged(
      @NotNull JsonNode body,
      @NotNull String version,
      @Nullable String ifNoneMatch,
      @NotNull String cacheControl) {
    ETag etag = new ETag(version, false);
    if (holds(ifNoneMatch, etag)) {
      return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
          .eTag(etag.formattedTag())
          .header(HttpHeaders.CACHE_CONTROL, cacheControl)
          .build();
    }
    return ResponseEntity.ok()
        .eTag(etag.formattedTag())
        .header(HttpHeaders.CACHE_CONTROL, cacheControl)
        .contentType(MediaType.APPLICATION_JSON)
        .body(body);
  }

  /**
   * Answers a checked page.
   *
   * @param body the page, checked against its schema
   * @param cacheControl the route's {@code Cache-Control} of a page
   * @return {@code 200}
   */
  static @NotNull ResponseEntity<?> page(@NotNull JsonNode body, @NotNull String cacheControl) {
    return ResponseEntity.ok()
        .header(HttpHeaders.CACHE_CONTROL, cacheControl)
        .contentType(MediaType.APPLICATION_JSON)
        .body(body);
  }

  /**
   * Tells whether the client already holds a version, compared weakly as {@code If-None-Match}
   * demands (RFC 9110, section 13.1.2).
   *
   * @param ifNoneMatch the raw {@code If-None-Match}, or {@code null}
   * @param current the version's entity tag
   * @return {@code true} for {@code *} or an entity tag with the same opaque value
   */
  static boolean holds(@Nullable String ifNoneMatch, @NotNull ETag current) {
    return ifNoneMatch != null
        && ETag.parse(ifNoneMatch).stream()
            .anyMatch(tag -> tag.isWildcard() || tag.compare(current, false));
  }
}
