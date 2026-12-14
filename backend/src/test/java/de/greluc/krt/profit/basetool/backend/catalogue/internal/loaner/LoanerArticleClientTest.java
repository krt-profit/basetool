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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ExternalUserAgent;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Properties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.info.BuildProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Reads the article conditionally from the RSI host only (REQ-HANGAR-021). */
class LoanerArticleClientTest {

  private static final String ARTICLE_URL =
      "https://support.robertsspaceindustries.com/api/v2/help_center/en-us/articles/"
          + "360003093114.json";
  private static final String ETAG = "W/\"f5773cdcf0055380e3c1c3bd0efc6482\"";
  private static final String ENVELOPE =
      """
      {"article": {"id": 360003093114, "locale": "en-us",
        "updated_at": "2026-11-12T17:18:59Z", "edited_at": "2026-11-12T17:18:59Z",
        "body": "<table><tr><th>YOUR SHIP</th></tr></table>"}}
      """;

  private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
  private MockRestServiceServer server;
  private LoanerArticleClient client;

  @BeforeEach
  void setUp() {
    RestClient.Builder builder = RestClient.builder();
    server = MockRestServiceServer.bindTo(builder).build();
    Properties build = new Properties();
    build.setProperty("version", "1.27.0");
    StaticListableBeanFactory beans = new StaticListableBeanFactory();
    beans.addBean("buildProperties", new BuildProperties(build));
    client =
        new LoanerArticleClient(
            builder,
            new LoanerMatrixProperties(
                "360003093114", Duration.ofDays(7), Duration.ofHours(12), true),
            metrics,
            new ExternalUserAgent(beans.getBeanProvider(BuildProperties.class)));
    client.initClient();
  }

  @Test
  void aFirstReadAsksTheRsiHostOverHttpsWithItsOwnUserAgentAndNoEtag() {
    server
        .expect(requestTo(ARTICLE_URL))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE))
        .andExpect(
            header(
                HttpHeaders.USER_AGENT,
                "ProfitBasetool/1.27.0 (+https://github.com/krt-profit/basetool)"))
        .andExpect(headerDoesNotExist(HttpHeaders.IF_NONE_MATCH))
        .andRespond(withSuccess(ENVELOPE, MediaType.APPLICATION_JSON).headers(etag()));

    LoanerArticleResponse response = client.fetch(null);

    assertThat(response)
        .isEqualTo(
            new LoanerArticleResponse.Fetched(
                ETAG,
                Instant.parse("2026-11-12T17:18:59Z"),
                "<table><tr><th>YOUR SHIP</th></tr></table>"));
    server.verify();
  }

  @Test
  void aReadWithAStoredEtagIsConditionalAndAnUnchangedArticleIsNotModified() {
    server
        .expect(requestTo(ARTICLE_URL))
        .andExpect(header(HttpHeaders.IF_NONE_MATCH, ETAG))
        .andRespond(withStatus(HttpStatus.NOT_MODIFIED).headers(etag()));

    assertThat(client.fetch(ETAG)).isEqualTo(new LoanerArticleResponse.NotModified());
    assertThat(fetchErrors()).isZero();
  }

  @Test
  void aRedirectToAnotherHostIsRefusedAndNotFollowed() {
    HttpHeaders location = new HttpHeaders();
    location.setLocation(URI.create("https://evil.example/articles/360003093114.json"));
    server
        .expect(requestTo(ARTICLE_URL))
        .andRespond(withStatus(HttpStatus.FOUND).headers(location));

    assertThatThrownBy(() -> client.fetch(null))
        .isInstanceOf(LoanerArticleReadException.class)
        .hasMessageContaining("redirect");
    server.verify();
    assertThat(fetchErrors()).isEqualTo(1);
  }

  @Test
  void anUpstreamErrorFailsTheReadOnceOnTheFetchErrorCounter() {
    server.expect(requestTo(ARTICLE_URL)).andRespond(withServerError());

    assertThatThrownBy(() -> client.fetch(null)).isInstanceOf(LoanerArticleReadException.class);
    assertThat(fetchErrors()).isEqualTo(1);
  }

  @Test
  void anUndecodableEnvelopeFailsTheRead() {
    server
        .expect(requestTo(ARTICLE_URL))
        .andRespond(withSuccess("<html>maintenance</html>", MediaType.TEXT_HTML));

    assertThatThrownBy(() -> client.fetch(null)).isInstanceOf(LoanerArticleReadException.class);
    assertThat(fetchErrors()).isEqualTo(1);
  }

  @Test
  void anEnvelopeWithoutItsUpdateTimeFailsTheRead() {
    server
        .expect(requestTo(ARTICLE_URL))
        .andRespond(withSuccess("{\"article\": {\"body\": \"x\"}}", MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> client.fetch(null)).isInstanceOf(LoanerArticleReadException.class);
  }

  @Test
  void anArticleWithoutABodyIsFetchedWithoutOneForTheParserToRefuse() {
    server
        .expect(requestTo(ARTICLE_URL))
        .andRespond(
            withSuccess(
                "{\"article\": {\"updated_at\": \"2026-11-12T17:18:59Z\"}}",
                MediaType.APPLICATION_JSON));

    assertThat(client.fetch(null))
        .isEqualTo(
            new LoanerArticleResponse.Fetched(null, Instant.parse("2026-11-12T17:18:59Z"), null));
  }

  @Test
  void aResponseOverTheCapFailsTheRead() {
    String huge =
        "{\"article\": {\"updated_at\": \"2026-11-12T17:18:59Z\", \"body\": \""
            + "x".repeat((int) LoanerArticleClient.MAX_RESPONSE_BYTES)
            + "\"}}";
    server.expect(requestTo(ARTICLE_URL)).andRespond(withSuccess(huge, MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> client.fetch(null)).isInstanceOf(LoanerArticleReadException.class);
    assertThat(fetchErrors()).isEqualTo(1);
  }

  @Test
  void withoutBuildInformationTheUserAgentNamesTheDevelopmentVersion() {
    RestClient.Builder builder = RestClient.builder();
    MockRestServiceServer bare = MockRestServiceServer.bindTo(builder).build();
    LoanerArticleClient unversioned =
        new LoanerArticleClient(
            builder,
            new LoanerMatrixProperties(
                "360003093114", Duration.ofDays(7), Duration.ofHours(12), true),
            metrics,
            new ExternalUserAgent(
                new StaticListableBeanFactory().getBeanProvider(BuildProperties.class)));
    unversioned.initClient();
    bare.expect(requestTo(ARTICLE_URL))
        .andExpect(
            header(
                HttpHeaders.USER_AGENT,
                "ProfitBasetool/dev (+https://github.com/krt-profit/basetool)"))
        .andRespond(withStatus(HttpStatus.NOT_MODIFIED));

    assertThat(unversioned.fetch(ETAG)).isEqualTo(new LoanerArticleResponse.NotModified());
  }

  private static HttpHeaders etag() {
    HttpHeaders headers = new HttpHeaders();
    headers.setETag(ETAG);
    return headers;
  }

  private double fetchErrors() {
    var counter =
        metrics
            .find(CatalogueMetricNames.EXTERNAL_FETCH_ERRORS)
            .tag(CatalogueMetricNames.TAG_SOURCE, CatalogueMetricNames.SOURCE_RSI)
            .tag(MetricNames.TAG_REASON, CatalogueMetricNames.REASON_FETCH)
            .counter();
    return counter == null ? 0 : counter.count();
  }
}
