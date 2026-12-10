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

package de.greluc.krt.profit.basetool.backend.app.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.RemoteKeySourceException;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakTrustSupport;
import de.greluc.krt.profit.basetool.testsupport.tls.MutualTlsServer;
import de.greluc.krt.profit.basetool.tls.InternalTls;
import java.security.KeyStore;
import java.time.Instant;
import java.util.Date;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.ssl.DefaultSslBundleRegistry;
import org.springframework.boot.ssl.SslBundle;
import org.springframework.boot.ssl.SslStoreBundle;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

/**
 * Asserts the opt-in internal-JWKS decoder (REQ-SEC-024): it accepts every asymmetric JWS
 * algorithm, not only RS256, and with a {@code keycloak-trust} bundle it fetches and caches its
 * keys over the pinned mutual-TLS client (REQ-SEC-093), reporting a failed fetch as a key-source
 * failure with its transport or status cause rather than as a rejected token.
 */
class SecurityConfigInternalJwksDecoderTest {

  private static final String ISSUER = "https://keycloak.example/realms/basetool";

  private static final String JWKS_PATH = "/realms/basetool/protocol/openid-connect/certs";

  private static final String JWK_SET_TYPE = "application/jwk-set+json";

  private static final String SUBJECT = "caller-sub";

  private static final String SERVICE = "backend";

  private ECKey ecJwk;

  @BeforeEach
  void setUp() throws JOSEException {
    ecJwk = new ECKeyGenerator(Curve.P_256).keyID("k1").generate();
  }

  @Test
  void internalJwksDecoder_acceptsEs256Token_notJustRs256() throws Exception {
    MockWebServer server = new MockWebServer();
    server.enqueue(
        new MockResponse().setHeader("Content-Type", "application/json").setBody(publicJwks()));
    server.start();
    try {
      NimbusJwtDecoder decoder =
          SecurityConfig.buildDecoder(
              ISSUER, server.url(JWKS_PATH).toString(), new DefaultSslBundleRegistry());

      assertThat(decoder.decode(signedToken()).getSubject()).isEqualTo(SUBJECT);
    } finally {
      server.shutdown();
    }
  }

  @Test
  void pinnedDecoder_fetchesTheKeysOnceOverMutualTls13AndHttp2() throws Exception {
    try (MutualTlsServer keycloak = MutualTlsServer.requiringClients(null)) {
      keycloak.serve(JWKS_PATH, JWK_SET_TYPE, publicJwks());
      NimbusJwtDecoder decoder =
          SecurityConfig.buildDecoder(
              ISSUER,
              keycloak.uri(JWKS_PATH).toString(),
              pinnedTo(MutualTlsServer.clientBundle(SERVICE)));

      assertThat(decoder.decode(signedToken()).getSubject()).isEqualTo(SUBJECT);
      assertThat(decoder.decode(signedToken()).getSubject()).isEqualTo(SUBJECT);
      assertThat(keycloak.received())
          .containsExactly(
              new MutualTlsServer.Received(
                  "GET", JWKS_PATH, "HTTP/2.0", InternalTls.PROTOCOL, SERVICE));
    }
  }

  @Test
  void pinnedDecoder_reportsAnUpstream5xxAsAKeySourceFailure() throws Exception {
    try (MutualTlsServer keycloak = MutualTlsServer.requiringClients(null)) {
      NimbusJwtDecoder decoder =
          SecurityConfig.buildDecoder(
              ISSUER,
              keycloak.uri(MutualTlsServer.DOWN).toString(),
              pinnedTo(MutualTlsServer.clientBundle(SERVICE)));

      assertKeySourceFailure(decoder, HttpServerErrorException.class);
    }
  }

  @Test
  void pinnedDecoder_refusesAKeycloakOutsideThePin() throws Exception {
    KeyStore emptyTruststore = KeyStore.getInstance("PKCS12");
    emptyTruststore.load(null, null);
    try (MutualTlsServer keycloak = MutualTlsServer.requiringClients(null)) {
      keycloak.serve(JWKS_PATH, JWK_SET_TYPE, publicJwks());
      NimbusJwtDecoder decoder =
          SecurityConfig.buildDecoder(
              ISSUER,
              keycloak.uri(JWKS_PATH).toString(),
              pinnedTo(SslBundle.of(SslStoreBundle.of(null, null, emptyTruststore))));

      assertKeySourceFailure(decoder, ResourceAccessException.class);
      assertThat(keycloak.received()).isEmpty();
    }
  }

  private static DefaultSslBundleRegistry pinnedTo(SslBundle bundle) {
    DefaultSslBundleRegistry registry = new DefaultSslBundleRegistry();
    registry.registerBundle(KeycloakTrustSupport.KEYCLOAK_TRUST_BUNDLE, bundle);
    return registry;
  }

  private void assertKeySourceFailure(
      NimbusJwtDecoder decoder, Class<? extends Exception> fetchFailure) throws JOSEException {
    String token = signedToken();
    assertThatThrownBy(() -> decoder.decode(token))
        .isInstanceOf(JwtException.class)
        .isNotInstanceOf(BadJwtException.class)
        .cause()
        .isInstanceOf(RemoteKeySourceException.class)
        .cause()
        .isInstanceOf(fetchFailure);
  }

  private String publicJwks() {
    return new JWKSet(ecJwk.toPublicJWK()).toString();
  }

  private String signedToken() throws JOSEException {
    Instant now = Instant.now();
    SignedJWT signedJwt =
        new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(ecJwk.getKeyID()).build(),
            new JWTClaimsSet.Builder()
                .subject(SUBJECT)
                .issuer(ISSUER)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(3600)))
                .build());
    signedJwt.sign(new ECDSASigner(ecJwk));
    return signedJwt.serialize();
  }
}
