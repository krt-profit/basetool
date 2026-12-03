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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import de.greluc.krt.profit.basetool.backend.platform.api.ResponseSizeLimitInterceptor;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.http.client.FilteredHostException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

/** Unit tests for {@link UexReadRetry#failedInTransit}: which read failures are repeated. */
class UexReadRetryTest {

  /**
   * The body read that the read timeout closed, as the backend logged it: the extraction failure
   * over the closed stream over the short fixed-length body.
   */
  @Test
  void bodyClosedByTheReadTimeout_failedInTransit() {
    IOException cancelled = new IOException("subscription cancelled");
    IOException shortBody =
        new IOException("fixed content-length: 5715, bytes received: 1694", cancelled);
    RestClientException extraction =
        new RestClientException(
            "Error while extracting response",
            new UncheckedIOException(new IOException("closed", shortBody)));

    assertThat(UexReadRetry.failedInTransit(extraction)).isTrue();
  }

  /** A timeout before the answer and a refused connection are failures in transit. */
  @Test
  void transportFailureBeforeTheAnswer_failedInTransit() {
    assertThat(
            UexReadRetry.failedInTransit(
                new ResourceAccessException(
                    "I/O error", new HttpTimeoutException("request timed out"))))
        .isTrue();
  }

  /**
   * The gateway and availability statuses are repeated.
   *
   * @param status the HTTP status of the answer
   */
  @ParameterizedTest
  @ValueSource(ints = {502, 503, 504})
  void gatewayOrAvailabilityStatus_failedInTransit(int status) {
    assertThat(
            UexReadRetry.failedInTransit(
                HttpServerErrorException.create(
                    HttpStatus.valueOf(status),
                    "upstream",
                    HttpHeaders.EMPTY,
                    new byte[0],
                    StandardCharsets.UTF_8)))
        .isTrue();
  }

  /**
   * Any other error status is the upstream's answer.
   *
   * @param status the HTTP status of the answer
   */
  @ParameterizedTest
  @ValueSource(ints = {400, 404, 429, 500})
  void otherErrorStatus_isNotInTransit(int status) {
    HttpStatus httpStatus = HttpStatus.valueOf(status);
    RestClientException failure =
        httpStatus.is4xxClientError()
            ? HttpClientErrorException.create(
                httpStatus, "upstream", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8)
            : HttpServerErrorException.create(
                httpStatus, "upstream", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8);

    assertThat(UexReadRetry.failedInTransit(failure)).isFalse();
  }

  /** A body past the size cap is refused deterministically, though it surfaces as an I/O error. */
  @Test
  void bodyPastTheSizeCap_isNotInTransit() {
    RestClientException extraction =
        new RestClientException(
            "Error while extracting response",
            new ResponseSizeLimitInterceptor.LimitExceededException(16L));

    assertThat(UexReadRetry.failedInTransit(extraction)).isFalse();
  }

  /** An address the external filter refuses stays refused. */
  @Test
  void refusedAddress_isNotInTransit() {
    IOException connect = new IOException("connect", mock(FilteredHostException.class));

    assertThat(UexReadRetry.failedInTransit(new ResourceAccessException("I/O error", connect)))
        .isFalse();
  }

  /** A body that does not decode carries no I/O failure in its cause chain. */
  @Test
  void bodyThatDoesNotDecode_isNotInTransit() {
    assertThat(
            UexReadRetry.failedInTransit(
                new RestClientException(
                    "Error while extracting response",
                    new IllegalArgumentException("Unexpected end-of-input"))))
        .isFalse();
  }
}
