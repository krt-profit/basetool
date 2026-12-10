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

package de.greluc.krt.profit.basetool.backend.app.internal;

import com.nimbusds.jose.RemoteKeySourceException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.JWKSetCacheRefreshEvaluator;
import com.nimbusds.jose.jwk.source.JWKSetSource;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import java.net.URI;
import java.text.ParseException;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Fetches the JWK set of one URL through a {@link RestClient} on a given request factory, so the
 * resource-server decoder reads its keys over the pinned Keycloak client (REQ-SEC-024,
 * REQ-SEC-093).
 *
 * <p>Every call fetches; {@link #cached} puts the Nimbus cache in front. A transport failure, an
 * error status, an empty body and a malformed body surface as a {@link RemoteKeySourceException}
 * whose cause is the {@link RestClientException} or the {@link ParseException}, so an unreachable
 * identity provider stays apart from a rejected token.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class RestClientJwkSetSource implements JWKSetSource<SecurityContext> {

  /** The media type RFC 7517 registers for a JWK set. */
  private static final MediaType APPLICATION_JWK_SET_JSON =
      new MediaType("application", "jwk-set+json");

  /** The client the JWK set is fetched with. */
  private final @NotNull RestClient restClient;

  /** The URL of the JWK set. */
  private final @NotNull URI jwkSetUri;

  /**
   * Builds the key source a decoder reads: this fetch behind the Nimbus cache, set up as Spring
   * Security's JWK-set-URI decoder sets up its own, with the default lifetime, a refetch on an
   * unknown key id, no refresh ahead of expiry and no rate limit.
   *
   * @param requestFactory the request factory every fetch goes through
   * @param jwkSetUri the URL of the JWK set
   * @return the cached key source
   */
  public static @NotNull JWKSource<SecurityContext> cached(
      @NotNull ClientHttpRequestFactory requestFactory, @NotNull URI jwkSetUri) {
    RestClient restClient = RestClient.builder().requestFactory(requestFactory).build();
    return JWKSourceBuilder.create(new RestClientJwkSetSource(restClient, jwkSetUri))
        .cache(true)
        .refreshAheadCache(false)
        .rateLimited(false)
        .build();
  }

  /**
   * Fetches and parses the JWK set.
   *
   * @param refreshEvaluator unused, every call fetches
   * @param currentTime unused, every call fetches
   * @param context unused
   * @return the JWK set the URL serves
   * @throws RemoteKeySourceException if the fetch fails or answers an error status, or the body is
   *     empty or no JWK set
   */
  @Override
  public @NotNull JWKSet getJWKSet(
      JWKSetCacheRefreshEvaluator refreshEvaluator, long currentTime, SecurityContext context)
      throws RemoteKeySourceException {
    String body;
    try {
      body =
          restClient
              .get()
              .uri(jwkSetUri)
              .accept(MediaType.APPLICATION_JSON, APPLICATION_JWK_SET_JSON)
              .retrieve()
              .body(String.class);
    } catch (RestClientException e) {
      throw new RemoteKeySourceException("Couldn't retrieve the JWK set: " + e.getMessage(), e);
    }
    if (body == null) {
      throw new RemoteKeySourceException("The JWK set response has no body", null);
    }
    try {
      return JWKSet.parse(body);
    } catch (ParseException e) {
      throw new RemoteKeySourceException("Malformed JWK set: " + e.getMessage(), e);
    }
  }

  /** Releases nothing: the request factory belongs to the caller. */
  @Override
  public void close() {}
}
