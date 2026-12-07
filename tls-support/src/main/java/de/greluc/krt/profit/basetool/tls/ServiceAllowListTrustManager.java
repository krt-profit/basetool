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

import java.net.Socket;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import javax.naming.InvalidNameException;
import javax.naming.ldap.LdapName;
import javax.naming.ldap.Rdn;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.X509ExtendedTrustManager;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Trust that admits a TLS client only when the internal CA issued its certificate and the
 * certificate's common name names one of the services a port admits (REQ-SEC-093).
 *
 * <p>The delegate checks the chain, the validity and the {@code clientAuth} key usage first; this
 * trust then narrows the result to the allowed names. Server certificates pass to the delegate
 * unchanged.
 */
@Slf4j
public final class ServiceAllowListTrustManager extends X509ExtendedTrustManager {

  private static final String COMMON_NAME = "CN";

  /** The trust that verifies the chain against the internal CA. */
  private final X509ExtendedTrustManager delegate;

  /** The common names of the services the port admits. */
  private final @Unmodifiable Set<String> allowedNames;

  /**
   * Narrows a CA trust to the given services.
   *
   * @param delegate the trust that verifies the chain against the internal CA
   * @param allowedServices the services the port admits
   */
  public ServiceAllowListTrustManager(
      @NotNull X509ExtendedTrustManager delegate, @NotNull Set<InternalService> allowedServices) {
    this.delegate = delegate;
    this.allowedNames =
        allowedServices.stream()
            .map(InternalService::getCommonName)
            .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Reads the service name a certificate carries.
   *
   * @param certificate the leaf certificate
   * @return the subject's single common name, or {@code null} when it has none or several
   */
  public static @Nullable String serviceName(@NotNull X509Certificate certificate) {
    try {
      List<String> names =
          new LdapName(certificate.getSubjectX500Principal().getName())
              .getRdns().stream()
                  .filter(rdn -> COMMON_NAME.equalsIgnoreCase(rdn.getType()))
                  .map(Rdn::getValue)
                  .map(String::valueOf)
                  .toList();
      return names.size() == 1 ? names.getFirst() : null;
    } catch (InvalidNameException _) {
      return null;
    }
  }

  /**
   * Admits a client chain the delegate verifies and whose leaf names an admitted service.
   *
   * @param chain the client's chain, leaf first
   * @param authType the key exchange algorithm
   * @throws CertificateException if the delegate refuses the chain or the service is not admitted
   */
  @Override
  public void checkClientTrusted(X509Certificate[] chain, String authType)
      throws CertificateException {
    delegate.checkClientTrusted(chain, authType);
    requireAllowed(chain);
  }

  /**
   * Admits a client chain the delegate verifies and whose leaf names an admitted service.
   *
   * @param chain the client's chain, leaf first
   * @param authType the key exchange algorithm
   * @param socket the connection the handshake runs on
   * @throws CertificateException if the delegate refuses the chain or the service is not admitted
   */
  @Override
  public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket)
      throws CertificateException {
    delegate.checkClientTrusted(chain, authType, socket);
    requireAllowed(chain);
  }

  /**
   * Admits a client chain the delegate verifies and whose leaf names an admitted service.
   *
   * @param chain the client's chain, leaf first
   * @param authType the key exchange algorithm
   * @param engine the engine the handshake runs on
   * @throws CertificateException if the delegate refuses the chain or the service is not admitted
   */
  @Override
  public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
      throws CertificateException {
    delegate.checkClientTrusted(chain, authType, engine);
    requireAllowed(chain);
  }

  /**
   * Verifies a server chain through the delegate alone.
   *
   * @param chain the server's chain, leaf first
   * @param authType the key exchange algorithm
   * @throws CertificateException if the delegate refuses the chain
   */
  @Override
  public void checkServerTrusted(X509Certificate[] chain, String authType)
      throws CertificateException {
    delegate.checkServerTrusted(chain, authType);
  }

  /**
   * Verifies a server chain through the delegate alone.
   *
   * @param chain the server's chain, leaf first
   * @param authType the key exchange algorithm
   * @param socket the connection the handshake runs on
   * @throws CertificateException if the delegate refuses the chain
   */
  @Override
  public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket)
      throws CertificateException {
    delegate.checkServerTrusted(chain, authType, socket);
  }

  /**
   * Verifies a server chain through the delegate alone.
   *
   * @param chain the server's chain, leaf first
   * @param authType the key exchange algorithm
   * @param engine the engine the handshake runs on
   * @throws CertificateException if the delegate refuses the chain
   */
  @Override
  public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
      throws CertificateException {
    delegate.checkServerTrusted(chain, authType, engine);
  }

  /**
   * Names the delegate's trust anchors as the issuers a client may present.
   *
   * @return the delegate's accepted issuers
   */
  @Override
  public X509Certificate[] getAcceptedIssuers() {
    return delegate.getAcceptedIssuers();
  }

  /**
   * Refuses a CA-verified chain whose leaf names no admitted service.
   *
   * @param chain the verified chain, leaf first
   * @throws CertificateException if the leaf's service is not admitted
   */
  private void requireAllowed(X509Certificate @NotNull [] chain) throws CertificateException {
    String service = serviceName(chain[0]);
    if (service == null || !allowedNames.contains(service)) {
      log.warn("Refused an internal client certificate: service {} is not admitted", service);
      throw new CertificateException("the client certificate names no service this port admits");
    }
  }
}
