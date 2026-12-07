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

import java.util.Set;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509ExtendedTrustManager;
import org.apache.coyote.http11.AbstractHttp11Protocol;
import org.apache.tomcat.util.net.SSLHostConfig;
import org.apache.tomcat.util.net.SSLHostConfigCertificate;
import org.apache.tomcat.util.net.SSLUtil;
import org.apache.tomcat.util.net.jsse.JSSEImplementation;
import org.apache.tomcat.util.net.jsse.JSSEUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.boot.tomcat.ConfigurableTomcatWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;

/**
 * Tomcat's JSSE implementation with the client trust narrowed to the services a port admits: a
 * certificate the internal CA issued to any other service fails the handshake (REQ-SEC-093).
 *
 * <p>Tomcat instantiates an implementation by class name, so each port declares a subclass whose
 * public no-argument constructor names its services, and installs it with {@link
 * #installing(Class)}.
 */
public abstract class ServiceAllowListSslImplementation extends JSSEImplementation {

  /** The services the port admits. */
  private final @Unmodifiable Set<InternalService> allowedServices;

  /**
   * Admits the given services on the port this implementation serves.
   *
   * @param allowedServices the services the port admits
   */
  protected ServiceAllowListSslImplementation(@NotNull Set<InternalService> allowedServices) {
    this.allowedServices = Set.copyOf(allowedServices);
  }

  /**
   * Builds a customizer that installs the given implementation on every connector of a Tomcat
   * server.
   *
   * @param implementation the port's subclass, instantiated by Tomcat through its no-argument
   *     constructor
   * @return the customizer to register in the server's context
   * @throws IllegalStateException when a connector speaks no HTTP/1.1-family protocol
   */
  public static @NotNull WebServerFactoryCustomizer<ConfigurableTomcatWebServerFactory> installing(
      @NotNull Class<? extends ServiceAllowListSslImplementation> implementation) {
    String className = implementation.getName();
    return factory ->
        factory.addConnectorCustomizers(connector -> {
          if (!(connector.getProtocolHandler() instanceof AbstractHttp11Protocol<?> protocol)) {
            throw new IllegalStateException(
                "a connector without an HTTP/1.1-family protocol cannot admit listed services");
          }
          protocol.setSslImplementationName(className);
        });
  }

  /**
   * Returns the services the port admits.
   *
   * @return the services this implementation admits
   */
  public @NotNull @Unmodifiable Set<InternalService> allowedServices() {
    return allowedServices;
  }

  /**
   * Creates Tomcat's JSSE utility for a certificate, with its client trust narrowed.
   *
   * @param certificate the certificate configuration of the host
   * @return the narrowed utility
   */
  @Override
  public @NotNull SSLUtil getSSLUtil(@NotNull SSLHostConfigCertificate certificate) {
    return new AllowListJsseUtil(certificate, allowedServices);
  }

  /** Tomcat's JSSE utility whose trust managers admit only the listed services. */
  static final class AllowListJsseUtil extends JSSEUtil {

    /** The services the port admits. */
    private final @Unmodifiable Set<InternalService> allowedServices;

    /**
     * Creates the utility for one certificate.
     *
     * @param certificate the certificate configuration of the host
     * @param allowedServices the services the port admits
     */
    AllowListJsseUtil(
        @NotNull SSLHostConfigCertificate certificate,
        @NotNull @Unmodifiable Set<InternalService> allowedServices) {
      super(certificate);
      this.allowedServices = allowedServices;
    }

    /**
     * Wraps every trust manager Tomcat derives from the truststore in the allow-list.
     *
     * <p>A host that verifies client certificates without a truststore fails instead of falling
     * back to the JVM's trust; a host that verifies none keeps Tomcat's answer.
     *
     * @return the narrowed trust managers, or {@code null} for a host that verifies no client
     * @throws Exception if Tomcat cannot read the truststore, or a host that verifies clients has
     *     no truststore or a manager this trust cannot narrow
     */
    @Override
    public TrustManager[] getTrustManagers() throws Exception {
      TrustManager[] managers = super.getTrustManagers();
      if (sslHostConfig.getCertificateVerification()
          == SSLHostConfig.CertificateVerification.NONE) {
        return managers;
      }
      if (managers == null) {
        throw new IllegalStateException("a port that admits listed services needs a truststore");
      }
      TrustManager[] narrowed = new TrustManager[managers.length];
      for (int i = 0; i < managers.length; i++) {
        if (!(managers[i] instanceof X509ExtendedTrustManager x509)) {
          throw new IllegalStateException("the truststore yields no X.509 trust to narrow");
        }
        narrowed[i] = new ServiceAllowListTrustManager(x509, allowedServices);
      }
      return narrowed;
    }
  }
}
