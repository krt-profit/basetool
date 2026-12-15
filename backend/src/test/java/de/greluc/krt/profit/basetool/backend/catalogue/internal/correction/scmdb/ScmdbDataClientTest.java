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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ExternalUserAgent;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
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

/**
 * Reads scmdb's index and corrections file from the public mirror only, and counts every failed
 * read once (REQ-P4K-097, REQ-OBS-011).
 */
class ScmdbDataClientTest {

  private static final String DATA_URL =
      "https://raw.githubusercontent.com/KrovaxCode/SCMDB_DATA/main/data/";
  private static final String LATEST_URL = DATA_URL + "latest.json";
  private static final String ISSUES_URL =
      DATA_URL + "cig_data_issues-" + ScmdbTestSets.LIVE_TEXT + ".json";
  private static final String USER_AGENT =
      "ProfitBasetool/1.29.1 (+https://github.com/krt-profit/basetool)";
  private static final String PTU_CHANNEL =
      """
      "ptu": {
        "version": "4.11.0-ptu.13300001",
        "generated_at": "2026-12-01T10:00:00Z",
        "files": {"cig_data_issues": "cig_data_issues-4.11.0-ptu.13300001.json"}
      }\
      """;

  private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
  private MockRestServiceServer server;
  private ScmdbDataClient client;

  @BeforeEach
  void setUp() {
    RestClient.Builder builder = RestClient.builder();
    server = MockRestServiceServer.bindTo(builder).build();
    Properties build = new Properties();
    build.setProperty("version", "1.29.1");
    StaticListableBeanFactory beans = new StaticListableBeanFactory();
    beans.addBean("buildProperties", new BuildProperties(build));
    client =
        new ScmdbDataClient(
            builder, metrics, new ExternalUserAgent(beans.getBeanProvider(BuildProperties.class)));
    client.initClient();
  }

  @Test
  void theLiveVersion_isReadFromTheIndexOnTheMirror_withTheBasetoolsUserAgent() {
    server
        .expect(requestTo(LATEST_URL))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header(HttpHeaders.USER_AGENT, USER_AGENT))
        .andRespond(
            withSuccess(
                index(
                    live(ScmdbTestSets.LIVE_TEXT, issuesFile(ScmdbTestSets.LIVE_TEXT)),
                    PTU_CHANNEL),
                MediaType.TEXT_PLAIN));

    ScmdbVersion version = client.latestLive();

    assertThat(version)
        .isEqualTo(new ScmdbVersion(ScmdbTestSets.LIVE_TEXT, "live", ScmdbTestSets.LIVE_CHANGE));
    server.verify();
    assertThat(fetchErrors()).isZero();
  }

  @Test
  void anIndexWithoutALiveChannel_namesNoVersion() {
    expectIndex(index(PTU_CHANNEL));

    assertThat(client.latestLive()).isNull();
    assertThat(fetchErrors()).isZero();
  }

  @Test
  void aLiveVersionOfAnotherShape_namesNoVersion() {
    expectIndex(index(live("latest", "cig_data_issues-latest.json"), PTU_CHANNEL));

    assertThat(client.latestLive()).isNull();
    assertThat(fetchErrors()).isZero();
  }

  @Test
  void aLiveChannelListingAnotherChannelsBuild_namesNoVersion() {
    expectIndex(index(live("4.11.0-ptu.13300001", "cig_data_issues-4.11.0-ptu.13300001.json")));

    assertThat(client.latestLive()).isNull();
  }

  @Test
  void aLiveFileOfAnotherName_namesNoVersion() {
    expectIndex(index(live(ScmdbTestSets.LIVE_TEXT, "cig_data_issues-4.10.3-live.13220820.json")));

    assertThat(client.latestLive()).isNull();
    assertThat(fetchErrors()).isZero();
  }

  @Test
  void aLiveChannelWithoutItsFile_namesNoVersion() {
    expectIndex(
        "{\"schema\": 2, \"channels\": {\"live\": {\"version\": \""
            + ScmdbTestSets.LIVE_TEXT
            + "\", \"files\": {}}}}");

    assertThat(client.latestLive()).isNull();
  }

  @Test
  void theIssuesFile_ofAVersionIsRead_withItsTextAndCounts() {
    server
        .expect(requestTo(ISSUES_URL))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header(HttpHeaders.USER_AGENT, USER_AGENT))
        .andRespond(withSuccess(ScmdbTestSets.ISSUES_JSON, MediaType.TEXT_PLAIN));

    ScmdbSet set = client.issues(ScmdbTestSets.version(ScmdbTestSets.LIVE_TEXT));

    assertThat(set.version()).isEqualTo(ScmdbTestSets.version(ScmdbTestSets.LIVE_TEXT));
    assertThat(set.json()).isEqualTo(ScmdbTestSets.ISSUES_JSON);
    assertThat(set.issues().count(ScmdbSection.BLUEPRINT_RECORD)).isEqualTo(2);
    assertThat(set.issues().count(ScmdbSection.ENTITY)).isEqualTo(3);
    assertThat(set.issues().entries()).hasSize(5);
    server.verify();
    assertThat(fetchErrors()).isZero();
  }

  @Test
  void anIndexAnsweredWithAnotherStatus_failsTheReadOnce() {
    server.expect(requestTo(LATEST_URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));

    assertThatThrownBy(() -> client.latestLive())
        .isInstanceOf(ScmdbReadException.class)
        .hasMessageContaining("404");
    assertThat(fetchErrors()).isEqualTo(1);
  }

  @Test
  void anIssuesFileAnsweredWithAServerError_failsTheReadOnce() {
    server.expect(requestTo(ISSUES_URL)).andRespond(withServerError());

    assertThatThrownBy(() -> client.issues(ScmdbTestSets.version(ScmdbTestSets.LIVE_TEXT)))
        .isInstanceOf(ScmdbReadException.class);
    assertThat(fetchErrors()).isEqualTo(1);
  }

  @Test
  void aTransportError_failsTheReadOnce() {
    server.expect(requestTo(LATEST_URL)).andRespond(withException(new IOException("reset")));

    assertThatThrownBy(() -> client.latestLive()).isInstanceOf(ScmdbReadException.class);
    assertThat(fetchErrors()).isEqualTo(1);
  }

  @Test
  void anIndexThatIsNoJson_failsTheReadOnce() {
    expectIndex("<html>maintenance</html>");

    assertThatThrownBy(() -> client.latestLive()).isInstanceOf(ScmdbReadException.class);
    assertThat(fetchErrors()).isEqualTo(1);
  }

  @Test
  void anIndexThatIsNoJsonObject_failsTheReadOnce() {
    expectIndex("[\"4.10.3-live.13220821\"]");

    assertThatThrownBy(() -> client.latestLive()).isInstanceOf(ScmdbReadException.class);
    assertThat(fetchErrors()).isEqualTo(1);
  }

  @Test
  void anIssuesFileThatDoesNotDecode_failsTheReadOnce() {
    server
        .expect(requestTo(ISSUES_URL))
        .andRespond(withSuccess("{\"entities\": []}", MediaType.TEXT_PLAIN));

    assertThatThrownBy(() -> client.issues(ScmdbTestSets.version(ScmdbTestSets.LIVE_TEXT)))
        .isInstanceOf(ScmdbReadException.class);
    assertThat(fetchErrors()).isEqualTo(1);
  }

  @Test
  void aResponseOverTheCap_failsTheReadOnce() {
    String filler = "x".repeat((int) ScmdbDataClient.MAX_RESPONSE_BYTES);
    String huge = "{\"_comment\": \"" + filler + "\"}";
    server.expect(requestTo(ISSUES_URL)).andRespond(withSuccess(huge, MediaType.TEXT_PLAIN));

    assertThatThrownBy(() -> client.issues(ScmdbTestSets.version(ScmdbTestSets.LIVE_TEXT)))
        .isInstanceOf(ScmdbReadException.class);
    assertThat(fetchErrors()).isEqualTo(1);
  }

  /**
   * Expects one read of the index and answers it.
   *
   * @param body the index's text
   */
  private void expectIndex(String body) {
    server.expect(requestTo(LATEST_URL)).andRespond(withSuccess(body, MediaType.TEXT_PLAIN));
  }

  /**
   * Builds an index of channel members.
   *
   * @param channels the channel members, e.g. {@link #live} and {@link #PTU_CHANNEL}
   * @return the index's text
   */
  private static String index(String... channels) {
    return "{\"schema\": 2, \"generated_at\": \"2026-12-01T10:00:00Z\", \"channels\": {"
        + String.join(", ", channels)
        + "}}";
  }

  /**
   * Builds the LIVE channel member of an index.
   *
   * @param version the version it names
   * @param file the corrections file it names
   * @return the member's text
   */
  private static String live(String version, String file) {
    return "\"live\": {\"version\": \""
        + version
        + "\", \"generated_at\": \"2026-12-01T10:00:00Z\", \"files\": {\"cig_data_issues\": \""
        + file
        + "\"}}";
  }

  /**
   * Names the corrections file of a version text.
   *
   * @param version the version text
   * @return the file name
   */
  private static String issuesFile(String version) {
    return "cig_data_issues-" + version + ".json";
  }

  /**
   * Reads the scmdb fetch-error counter.
   *
   * @return its count, 0 while it does not exist
   */
  private double fetchErrors() {
    Counter counter =
        metrics
            .find(CatalogueMetricNames.EXTERNAL_FETCH_ERRORS)
            .tag(CatalogueMetricNames.TAG_SOURCE, CatalogueMetricNames.SOURCE_SCMDB)
            .tag(MetricNames.TAG_REASON, CatalogueMetricNames.REASON_FETCH)
            .counter();
    return counter == null ? 0 : counter.count();
  }
}
