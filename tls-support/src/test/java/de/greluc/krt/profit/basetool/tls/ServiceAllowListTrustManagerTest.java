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

package de.greluc.krt.profit.basetool.tls;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.testsupport.tls.TestTlsMaterial;
import java.io.InputStream;
import java.net.Socket;
import java.nio.file.Files;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509ExtendedTrustManager;
import javax.security.auth.x500.X500Principal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

/** Proves the allow-list narrows client trust to the listed services and nothing else. */
class ServiceAllowListTrustManagerTest {

  private static final String AUTH_TYPE = "ECDHE_ECDSA";

  private static final String KEY_ALIAS = "basetool";

  private final ListAppender<ILoggingEvent> logged = new ListAppender<>();

  private final Logger logger =
      (Logger) LoggerFactory.getLogger(ServiceAllowListTrustManager.class);

  @BeforeEach
  void captureLog() {
    logged.start();
    logger.addAppender(logged);
  }

  @AfterEach
  void releaseLog() {
    logger.detachAppender(logged);
  }

  @Test
  void admitsAListedServiceOnEveryClientCheck() throws Exception {
    ServiceAllowListTrustManager trust =
        new ServiceAllowListTrustManager(
            caTrust(), Set.of(InternalService.FRONTEND, InternalService.INGEST));
    X509Certificate[] frontend = chain("frontend");

    assertThatCode(() -> trust.checkClientTrusted(frontend, AUTH_TYPE)).doesNotThrowAnyException();
    assertThatCode(() -> trust.checkClientTrusted(frontend, AUTH_TYPE, (Socket) null))
        .doesNotThrowAnyException();
    assertThatCode(() -> trust.checkClientTrusted(frontend, AUTH_TYPE, (SSLEngine) null))
        .doesNotThrowAnyException();
    assertThat(logged.list).isEmpty();
  }

  @Test
  void refusesAndLogsAnUnlistedServiceOnEveryClientCheck() throws Exception {
    ServiceAllowListTrustManager trust =
        new ServiceAllowListTrustManager(caTrust(), Set.of(InternalService.FRONTEND));
    X509Certificate[] edge = chain("edge");

    assertThatThrownBy(() -> trust.checkClientTrusted(edge, AUTH_TYPE))
        .isInstanceOf(CertificateException.class)
        .hasMessage("the client certificate names no service this port admits");
    assertThatThrownBy(() -> trust.checkClientTrusted(edge, AUTH_TYPE, (Socket) null))
        .isInstanceOf(CertificateException.class);
    assertThatThrownBy(() -> trust.checkClientTrusted(edge, AUTH_TYPE, (SSLEngine) null))
        .isInstanceOf(CertificateException.class);
    assertThat(logged.list)
        .hasSize(3)
        .allSatisfy(event -> {
          assertThat(event.getLevel()).isEqualTo(Level.WARN);
          assertThat(event.getFormattedMessage())
              .isEqualTo("Refused an internal client certificate: service edge is not admitted");
        });
  }

  @Test
  void leavesTheDelegatesRefusalUntouched() throws Exception {
    CertificateException refusal = new CertificateException("untrusted");
    ServiceAllowListTrustManager trust =
        new ServiceAllowListTrustManager(
            new RefusingTrust(refusal), Set.of(InternalService.FRONTEND));
    X509Certificate[] frontend = chain("frontend");

    assertThatThrownBy(() -> trust.checkClientTrusted(frontend, AUTH_TYPE)).isSameAs(refusal);
    assertThatThrownBy(() -> trust.checkClientTrusted(frontend, AUTH_TYPE, (Socket) null))
        .isSameAs(refusal);
    assertThatThrownBy(() -> trust.checkClientTrusted(frontend, AUTH_TYPE, (SSLEngine) null))
        .isSameAs(refusal);
    assertThat(logged.list).isEmpty();
  }

  @Test
  void verifiesServersThroughTheDelegateAlone() throws Exception {
    X509ExtendedTrustManager ca = caTrust();
    ServiceAllowListTrustManager trust =
        new ServiceAllowListTrustManager(ca, Set.of(InternalService.FRONTEND));
    X509Certificate[] edge = chain("edge");

    assertThatCode(() -> trust.checkServerTrusted(edge, AUTH_TYPE)).doesNotThrowAnyException();
    assertThatCode(() -> trust.checkServerTrusted(edge, AUTH_TYPE, (Socket) null))
        .doesNotThrowAnyException();
    assertThatCode(() -> trust.checkServerTrusted(edge, AUTH_TYPE, (SSLEngine) null))
        .doesNotThrowAnyException();
    assertThat(trust.getAcceptedIssuers()).containsExactly(ca.getAcceptedIssuers());

    CertificateException refusal = new CertificateException("untrusted");
    ServiceAllowListTrustManager refusing =
        new ServiceAllowListTrustManager(
            new RefusingTrust(refusal), Set.of(InternalService.FRONTEND));
    assertThatThrownBy(() -> refusing.checkServerTrusted(edge, AUTH_TYPE)).isSameAs(refusal);
    assertThatThrownBy(() -> refusing.checkServerTrusted(edge, AUTH_TYPE, (Socket) null))
        .isSameAs(refusal);
    assertThatThrownBy(() -> refusing.checkServerTrusted(edge, AUTH_TYPE, (SSLEngine) null))
        .isSameAs(refusal);
  }

  @Test
  void keepsItsOwnCopyOfTheAllowList() throws Exception {
    Set<InternalService> allowed = EnumSet.of(InternalService.FRONTEND);
    ServiceAllowListTrustManager trust = new ServiceAllowListTrustManager(caTrust(), allowed);
    allowed.add(InternalService.EDGE);
    X509Certificate[] edge = chain("edge");

    assertThatThrownBy(() -> trust.checkClientTrusted(edge, AUTH_TYPE))
        .isInstanceOf(CertificateException.class);
  }

  @Test
  void readsTheServiceFromTheSingleCommonName() throws Exception {
    assertThat(ServiceAllowListTrustManager.serviceName(chain("backend")[0])).isEqualTo("backend");
    try (InputStream in = Files.newInputStream(TestTlsMaterial.clientCertificate("db-client"))) {
      X509Certificate dbClient =
          (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(in);
      assertThat(ServiceAllowListTrustManager.serviceName(dbClient)).isEqualTo("basetool");
    }
  }

  @Test
  void namesNoServiceForASubjectWithoutOrWithSeveralCommonNames() {
    assertThat(ServiceAllowListTrustManager.serviceName(withSubject("O=basetool"))).isNull();
    assertThat(ServiceAllowListTrustManager.serviceName(withSubject("CN=frontend,CN=edge")))
        .isNull();
  }

  @Test
  void refusesAClientCertificateThatNamesNoService() {
    ServiceAllowListTrustManager trust =
        new ServiceAllowListTrustManager(new AcceptingTrust(), Set.of(InternalService.FRONTEND));
    X509Certificate[] unnamed = {withSubject("O=basetool")};

    assertThatThrownBy(() -> trust.checkClientTrusted(unnamed, AUTH_TYPE))
        .isInstanceOf(CertificateException.class);
    assertThat(logged.list)
        .singleElement()
        .extracting(ILoggingEvent::getFormattedMessage)
        .isEqualTo("Refused an internal client certificate: service null is not admitted");
  }

  private static X509Certificate withSubject(String subject) {
    X509Certificate certificate = mock(X509Certificate.class);
    when(certificate.getSubjectX500Principal()).thenReturn(new X500Principal(subject));
    return certificate;
  }

  private static X509Certificate[] chain(String service) throws Exception {
    KeyStore store = TestTlsMaterial.load(TestTlsMaterial.keystore(service));
    Certificate[] chain = store.getCertificateChain(KEY_ALIAS);
    return Arrays.copyOf(chain, chain.length, X509Certificate[].class);
  }

  private static X509ExtendedTrustManager caTrust() throws Exception {
    TrustManagerFactory factory =
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
    factory.init(TestTlsMaterial.load(TestTlsMaterial.truststore()));
    return (X509ExtendedTrustManager) factory.getTrustManagers()[0];
  }

  /** A delegate that refuses every chain with one exception. */
  private static final class RefusingTrust extends X509ExtendedTrustManager {

    private final CertificateException refusal;

    RefusingTrust(CertificateException refusal) {
      this.refusal = refusal;
    }

    @Override
    public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket)
        throws CertificateException {
      throw refusal;
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket)
        throws CertificateException {
      throw refusal;
    }

    @Override
    public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
        throws CertificateException {
      throw refusal;
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
        throws CertificateException {
      throw refusal;
    }

    @Override
    public void checkClientTrusted(X509Certificate[] chain, String authType)
        throws CertificateException {
      throw refusal;
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain, String authType)
        throws CertificateException {
      throw refusal;
    }

    @Override
    public X509Certificate[] getAcceptedIssuers() {
      return new X509Certificate[0];
    }
  }

  /** A delegate that accepts every chain, so the allow-list alone decides. */
  private static final class AcceptingTrust extends X509ExtendedTrustManager {

    @Override
    public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket) {
      assertThat(chain).isNotEmpty();
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket) {
      assertThat(chain).isNotEmpty();
    }

    @Override
    public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine) {
      assertThat(chain).isNotEmpty();
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine) {
      assertThat(chain).isNotEmpty();
    }

    @Override
    public void checkClientTrusted(X509Certificate[] chain, String authType) {
      assertThat(chain).isNotEmpty();
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain, String authType) {
      assertThat(chain).isNotEmpty();
    }

    @Override
    public X509Certificate[] getAcceptedIssuers() {
      return new X509Certificate[0];
    }
  }
}
