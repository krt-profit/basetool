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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.ResponseSizeLimitInterceptor;
import de.greluc.krt.profit.basetool.backend.platform.api.RestClientConfig;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.info.BuildProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the RSI Knowledge Base article "Loaner Ship Matrix" as JSON through the anonymous Zendesk
 * Help Center API (REQ-HANGAR-021).
 *
 * <p>Every request goes over HTTPS to {@value #RSI_SUPPORT_HOST} only, names the {@code en-us}
 * locale and the configured article, and sends the stored {@code ETag} as {@code If-None-Match}.
 * The external client follows no redirect, so a redirect to any host fails the read.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LoanerArticleClient {

  /** The only host the read talks to. */
  static final String RSI_SUPPORT_HOST = "support.robertsspaceindustries.com";

  /** The Help Center article path of the {@code en-us} locale; the article id is a variable. */
  static final String ARTICLE_PATH = "/api/v2/help_center/en-us/articles/{articleId}.json";

  /** Largest response one read may deliver (4 MiB): room for a body just over the 1 MiB limit. */
  static final long MAX_RESPONSE_BYTES = 4L * 1024 * 1024;

  /** The product token of the read's {@code User-Agent}. */
  static final String PRODUCT = "ProfitBasetool";

  /** The contact URL the read's {@code User-Agent} names. */
  static final String CONTACT_URL = "https://github.com/krt-profit/basetool";

  /** The version the {@code User-Agent} names when the build carries no build information. */
  static final String UNVERSIONED = "dev";

  /** A builder for external hosts from {@link RestClientConfig}, which follows no redirect. */
  @Qualifier(RestClientConfig.EXTERNAL_REST_CLIENT_BUILDER)
  private final RestClient.Builder restClientBuilder;

  /** The article id the read names. */
  private final LoanerMatrixProperties properties;

  /** Registry of the fetch-error counter (REQ-OBS-011). */
  private final MeterRegistry meterRegistry;

  /** The deployed version for the {@code User-Agent}, absent in a build without build info. */
  private final ObjectProvider<BuildProperties> buildProperties;

  /** Decodes the Help Center envelope. */
  private final ObjectMapper objectMapper = JsonMapper.builder().build();

  /** The client bound to the RSI host, built once after injection. */
  private RestClient client;

  /** The {@code User-Agent} every read sends. */
  private String userAgent;

  /** Builds the client with the {@link #MAX_RESPONSE_BYTES} cap and the {@code User-Agent}. */
  @PostConstruct
  void initClient() {
    BuildProperties build = buildProperties.getIfAvailable();
    String version =
        build == null || build.getVersion() == null || build.getVersion().isBlank()
            ? UNVERSIONED
            : build.getVersion();
    userAgent = PRODUCT + "/" + version + " (+" + CONTACT_URL + ")";
    client =
        restClientBuilder
            .baseUrl("https://" + RSI_SUPPORT_HOST)
            .requestInterceptor(new ResponseSizeLimitInterceptor(MAX_RESPONSE_BYTES))
            .build();
  }

  /**
   * Reads the article once, conditionally when an {@code ETag} is known.
   *
   * @param etag the {@code ETag} of the last kept revision, or {@code null} for an unconditional
   *     read
   * @return the article, or {@link LoanerArticleResponse.NotModified} on a {@code 304}
   * @throws LoanerArticleReadException when the read fails; the fetch-error counter records it once
   */
  public @NotNull LoanerArticleResponse fetch(@Nullable String etag) {
    try {
      return client
          .get()
          .uri(ARTICLE_PATH, properties.articleId())
          .accept(MediaType.APPLICATION_JSON)
          .headers(headers -> {
            headers.set(HttpHeaders.USER_AGENT, userAgent);
            if (etag != null) {
              headers.set(HttpHeaders.IF_NONE_MATCH, etag);
            }
          })
          .exchange((_, response) -> interpret(response));
    } catch (LoanerArticleReadException failure) {
      recordFetchError();
      throw failure;
    } catch (RestClientException failure) {
      recordFetchError();
      throw new LoanerArticleReadException("The RSI loaner article could not be read", failure);
    }
  }

  /**
   * Turns one response into the read's answer.
   *
   * @param response the raw response
   * @return the article or the not-modified answer
   * @throws IOException when the body cannot be read, its size cap included
   */
  private @NotNull LoanerArticleResponse interpret(@NotNull ClientHttpResponse response)
      throws IOException {
    HttpStatusCode status = response.getStatusCode();
    if (status.isSameCodeAs(HttpStatus.NOT_MODIFIED)) {
      return new LoanerArticleResponse.NotModified();
    }
    if (status.is3xxRedirection()) {
      log.warn("RSI loaner article read refused a redirect ({}).", status.value());
      throw new LoanerArticleReadException(
          "The RSI loaner article answered a redirect, which the read refuses", null);
    }
    if (!status.isSameCodeAs(HttpStatus.OK)) {
      throw new LoanerArticleReadException(
          "The RSI loaner article answered status " + status.value(), null);
    }
    String etag = response.getHeaders().getETag();
    byte[] bytes = response.getBody().readAllBytes();
    try {
      JsonNode article = objectMapper.readTree(bytes).path("article");
      JsonNode updatedAt = article.path("updated_at");
      JsonNode body = article.path("body");
      if (!updatedAt.isString()) {
        throw new LoanerArticleReadException(
            "The RSI loaner article envelope carries no updated_at", null);
      }
      return new LoanerArticleResponse.Fetched(
          etag,
          Instant.parse(updatedAt.stringValue()),
          body.isString() ? body.stringValue() : null);
    } catch (JacksonException | DateTimeParseException failure) {
      throw new LoanerArticleReadException(
          "The RSI loaner article envelope does not decode", failure);
    }
  }

  /** Counts one failed read on {@link CatalogueMetricNames#EXTERNAL_FETCH_ERRORS}. */
  private void recordFetchError() {
    meterRegistry
        .counter(
            CatalogueMetricNames.EXTERNAL_FETCH_ERRORS,
            CatalogueMetricNames.TAG_SOURCE,
            CatalogueMetricNames.SOURCE_RSI,
            MetricNames.TAG_REASON,
            CatalogueMetricNames.REASON_FETCH)
        .increment();
  }
}
