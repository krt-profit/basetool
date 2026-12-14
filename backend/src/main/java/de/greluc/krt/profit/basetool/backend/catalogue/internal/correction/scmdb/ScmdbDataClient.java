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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ExternalUserAgent;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.ResponseSizeLimitInterceptor;
import de.greluc.krt.profit.basetool.backend.platform.api.RestClientConfig;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads scmdb's published correction data from the public mirror on GitHub (REQ-P4K-097).
 *
 * <p>Every request goes over HTTPS to {@value #HOST} only, under the mirror's data folder; the
 * external client follows no redirect, and a file name comes from {@link ScmdbVersion}, never from
 * the response.
 */
@Component
@RequiredArgsConstructor
public class ScmdbDataClient {

  /** The only host the read talks to. */
  static final String HOST = "raw.githubusercontent.com";

  /** The mirror's data folder on {@link #HOST}. */
  static final String DATA_PATH = "/KrovaxCode/SCMDB_DATA/main/data/";

  /** The index naming the current file of each channel. */
  static final String LATEST = "latest.json";

  /** Largest response one read may deliver (4 MiB); the corrections file is a few KiB. */
  static final long MAX_RESPONSE_BYTES = 4L * 1024 * 1024;

  /** Reads the index. */
  private static final ObjectMapper MAPPER = JsonMapper.builder().build();

  /** A builder for external hosts from {@link RestClientConfig}, which follows no redirect. */
  @Qualifier(RestClientConfig.EXTERNAL_REST_CLIENT_BUILDER)
  private final RestClient.Builder restClientBuilder;

  /** Registry of the fetch-error counter (REQ-OBS-011). */
  private final MeterRegistry meterRegistry;

  /** The {@code User-Agent} every read sends. */
  private final ExternalUserAgent userAgent;

  /** The client bound to {@link #HOST}, built once after injection. */
  private RestClient client;

  /** Builds the client with the {@link #MAX_RESPONSE_BYTES} cap. */
  @PostConstruct
  void initClient() {
    client =
        restClientBuilder
            .baseUrl("https://" + HOST)
            .requestInterceptor(new ResponseSizeLimitInterceptor(MAX_RESPONSE_BYTES))
            .build();
  }

  /**
   * Reads the version scmdb currently publishes for the LIVE channel.
   *
   * @return the version, or {@code null} when the index lists no LIVE file of the known form
   * @throws ScmdbReadException when the read fails or the index is no JSON object; the fetch-error
   *     counter records it once
   */
  @Nullable
  public ScmdbVersion latestLive() {
    String text = read(LATEST);
    JsonNode root;
    try {
      root = MAPPER.readTree(text);
    } catch (JacksonException e) {
      recordError();
      throw new ScmdbReadException("The scmdb index is no JSON.", e);
    }
    if (!root.isObject()) {
      recordError();
      throw new ScmdbReadException("The scmdb index is no JSON object.", null);
    }
    JsonNode live = root.path("channels").path(ScmdbVersion.LIVE);
    JsonNode version = live.path("version");
    ScmdbVersion parsed = version.isString() ? ScmdbVersion.parse(version.stringValue()) : null;
    if (parsed == null || !ScmdbVersion.LIVE.equals(parsed.channel())) {
      return null;
    }
    JsonNode file = live.path("files").path("cig_data_issues");
    return file.isString() && parsed.issuesFile().equals(file.stringValue()) ? parsed : null;
  }

  /**
   * Reads the corrections file of a version.
   *
   * @param version the version
   * @return the file's text with what it holds
   * @throws ScmdbReadException when the read fails or the file does not decode; the fetch-error
   *     counter records it once
   */
  @NotNull
  public ScmdbSet issues(@NotNull ScmdbVersion version) {
    String json = read(version.issuesFile());
    try {
      return new ScmdbSet(version, json, ScmdbIssues.read(json));
    } catch (ScmdbReadException failure) {
      recordError();
      throw failure;
    }
  }

  /**
   * Reads one file of the data folder.
   *
   * @param file the file name
   * @return the body as UTF-8 text
   */
  @NotNull
  private String read(@NotNull String file) {
    try {
      return client
          .get()
          .uri(DATA_PATH + "{file}", file)
          .headers(headers -> headers.set(HttpHeaders.USER_AGENT, userAgent.value()))
          .exchange((_, response) -> body(response, file));
    } catch (ScmdbReadException failure) {
      recordError();
      throw failure;
    } catch (RestClientException failure) {
      recordError();
      throw new ScmdbReadException("The scmdb file " + file + " could not be read.", failure);
    }
  }

  /**
   * Reads one response's body.
   *
   * @param response the raw response
   * @param file the file name, for the message
   * @return the body as UTF-8 text
   * @throws IOException when the body cannot be read, its size cap included
   */
  @NotNull
  private static String body(@NotNull ClientHttpResponse response, @NotNull String file)
      throws IOException {
    if (!response.getStatusCode().isSameCodeAs(HttpStatus.OK)) {
      throw new ScmdbReadException(
          "The scmdb file " + file + " answered status " + response.getStatusCode().value(), null);
    }
    return new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8);
  }

  /** Counts one failed read on {@link CatalogueMetricNames#EXTERNAL_FETCH_ERRORS}. */
  private void recordError() {
    meterRegistry
        .counter(
            CatalogueMetricNames.EXTERNAL_FETCH_ERRORS,
            CatalogueMetricNames.TAG_SOURCE,
            CatalogueMetricNames.SOURCE_SCMDB,
            MetricNames.TAG_REASON,
            CatalogueMetricNames.REASON_FETCH)
        .increment();
  }
}
