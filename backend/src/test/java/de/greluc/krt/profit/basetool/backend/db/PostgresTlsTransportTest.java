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

package de.greluc.krt.profit.basetool.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import de.greluc.krt.profit.basetool.backend.platform.api.DatabaseMigrationStep;
import de.greluc.krt.profit.basetool.testsupport.containers.TestImages;
import de.greluc.krt.profit.basetool.testsupport.profile.ProductionProfile;
import de.greluc.krt.profit.basetool.testsupport.tls.HybridKeyExchange;
import de.greluc.krt.profit.basetool.testsupport.tls.TestTlsMaterial;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;
import javax.net.ssl.SSLSocket;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.postgresql.ssl.LibPQFactory;
import org.postgresql.util.PSQLException;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.mock.env.MockEnvironment;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * The production database transport (REQ-SEC-093): {@code db-backend}'s TLS entrypoint and {@code
 * pg_hba.conf} on the production image, reached by the serving backend's pool and by the one-shot
 * migration step with the driver properties of the {@code prod} profile and a client certificate
 * whose CN is the role it logs in as.
 */
class PostgresTlsTransportTest {

  private static final String DRIVER_PROPERTY_PREFIX =
      "spring.datasource.hikari.data-source-properties.";
  private static final String CA_FILE_VARIABLE = "INTERNAL_TLS_CA_FILE";
  private static final String CLIENT_CERT_VARIABLE = "INTERNAL_TLS_DB_CLIENT_CERT";
  private static final String CLIENT_KEY_VARIABLE = "INTERNAL_TLS_DB_CLIENT_KEY";
  private static final String PROD_CA_PATH = "/run/secrets/internal-ca.crt";
  private static final String PROD_CLIENT_CERT_PATH = "/run/secrets/db-client.crt";
  private static final String PROD_CLIENT_KEY_PATH = "/run/secrets/db-client.key";
  private static final String ENTRYPOINT = "/usr/local/bin/basetool-tls-entrypoint.sh";
  private static final String CLIENT = "db-client";
  private static final String ROLE = "basetool";
  private static final String OTHER_ROLE = "other";
  private static final int OWNER_ONLY = 0600;
  private static final int GROUP_READABLE = 0640;
  private static final int POSTGRES_UID = 70;
  private static final String OWN_UID_WITH_KEY_GROUP = POSTGRES_UID + ":0";

  @TempDir static Path keys;

  private static PostgreSQLContainer postgres;

  @BeforeAll
  static void startTlsDatabase() {
    postgres =
        tlsDatabase(OWNER_ONLY)
            .withCreateContainerCmdModifier(command -> command.withEntrypoint("sh", ENTRYPOINT));
    postgres.start();
  }

  private static PostgreSQLContainer tlsDatabase(int keyMode) {
    Path docker = TestTlsMaterial.repositoryRoot().resolve("docker");
    TestTlsMaterial.PemLeaf leaf = TestTlsMaterial.leaf("backend");
    return new PostgreSQLContainer(
            DockerImageName.parse(TestImages.POSTGRES).asCompatibleSubstituteFor("postgres"))
        .withUsername(ROLE)
        .withCopyFileToContainer(
            MountableFile.forHostPath(docker.resolve("postgres/tls-entrypoint.sh")), ENTRYPOINT)
        .withCopyFileToContainer(
            MountableFile.forHostPath(docker.resolve("postgres/pg_hba.conf")),
            "/etc/postgresql/pg_hba.conf")
        .withCopyFileToContainer(
            MountableFile.forHostPath(TestTlsMaterial.caCertificate()), "/run/secrets/tls/ca.crt")
        .withCopyToContainer(Transferable.of(leaf.certificate()), "/run/secrets/tls/server.crt")
        .withCopyToContainer(
            Transferable.of(leaf.privateKey(), keyMode), "/run/secrets/tls/server.key");
  }

  @AfterAll
  static void stopTlsDatabase() {
    if (postgres != null) {
      postgres.stop();
    }
  }

  @Test
  void theProdDriverPropertiesPresentTheRoleCertificateAndNegotiateTls13() throws Exception {
    try (HikariDataSource dataSource = dataSource(withClientCertificate(), ROLE);
        Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement();
        ResultSet row =
            statement.executeQuery(
                "SELECT ssl, version, client_serial FROM pg_stat_ssl"
                    + " WHERE pid = pg_backend_pid()")) {
      assertThat(row.next()).isTrue();
      assertThat(row.getBoolean("ssl")).isTrue();
      assertThat(row.getString("version")).isEqualTo("TLSv1.3");
      assertThat(row.getBigDecimal("client_serial").toBigIntegerExact())
          .isEqualTo(clientCertificateSerial());
    }
  }

  @Test
  void aClientOfferingOnlyTheHybridPostQuantumGroupConnects() throws SQLException {
    Properties driver = withClientCertificate();
    driver.setProperty("sslfactory", HybridGroupOnlyFactory.class.getName());

    try (HikariDataSource dataSource = dataSource(driver, ROLE);
        Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement();
        ResultSet row =
            statement.executeQuery(
                "SELECT version FROM pg_stat_ssl WHERE pid = pg_backend_pid()")) {
      assertThat(row.next()).isTrue();
      assertThat(row.getString("version")).isEqualTo("TLSv1.3");
    }
  }

  @Test
  void aServerRunAsItsOwnUidServesFromItsMountedKey() throws Exception {
    try (PostgreSQLContainer ownUid =
        tlsDatabase(GROUP_READABLE)
            .withCreateContainerCmdModifier(command ->
                command.withEntrypoint("sh", ENTRYPOINT).withUser(OWN_UID_WITH_KEY_GROUP))) {
      ownUid.start();
      assertThat(ownUid.execInContainer("stat", "-c", "%u", "/proc/1").getStdout())
          .isEqualTo(POSTGRES_UID + "\n");

      try (HikariDataSource dataSource = dataSource(ownUid, withClientCertificate(), ROLE);
          Connection connection = dataSource.getConnection();
          Statement statement = connection.createStatement();
          ResultSet row =
              statement.executeQuery(
                  "SELECT version, client_serial FROM pg_stat_ssl WHERE pid = pg_backend_pid()")) {
        assertThat(row.next()).isTrue();
        assertThat(row.getString("version")).isEqualTo("TLSv1.3");
        assertThat(row.getBigDecimal("client_serial").toBigIntegerExact())
            .isEqualTo(clientCertificateSerial());
      }
    }
  }

  @Test
  void theServerHoldsTls13AsItsFloor() throws SQLException {
    try (HikariDataSource dataSource = dataSource(withClientCertificate(), ROLE);
        Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement();
        ResultSet row = statement.executeQuery("SHOW ssl_min_protocol_version")) {
      assertThat(row.next()).isTrue();
      assertThat(row.getString(1)).isEqualTo("TLSv1.3");
    }
  }

  @Test
  void aPlaintextNetworkClientIsRejected() {
    Properties driver = new Properties();
    driver.setProperty("sslmode", "disable");

    assertThatThrownBy(() -> dataSource(driver, ROLE).close())
        .hasRootCauseInstanceOf(SQLException.class)
        .rootCause()
        .hasMessageContaining("no encryption");
  }

  @Test
  void aClientWithoutACertificateIsRejected() {
    Properties driver = prodDriverProperties();
    driver.setProperty("sslrootcert", TestTlsMaterial.caCertificate().toString());
    driver.setProperty("sslcert", "");
    driver.setProperty("sslkey", "");

    assertThatThrownBy(() -> dataSource(driver, ROLE).close())
        .hasRootCauseInstanceOf(SQLException.class)
        .rootCause()
        .hasMessageContaining("client certificate");
  }

  @Test
  void aCertificateNamingAnotherRoleIsRejected() throws SQLException {
    try (HikariDataSource dataSource = dataSource(withClientCertificate(), ROLE);
        Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement()) {
      statement.execute(
          "DO $$ BEGIN CREATE ROLE "
              + OTHER_ROLE
              + " LOGIN PASSWORD '"
              + OTHER_ROLE
              + "';"
              + " EXCEPTION WHEN duplicate_object THEN NULL; END $$");
    }

    assertThatThrownBy(() -> dataSource(withClientCertificate(), OTHER_ROLE).close())
        .hasRootCauseInstanceOf(SQLException.class)
        .rootCause()
        .hasMessageContaining("authentication failed for user \"" + OTHER_ROLE + "\"");
    assertThat(postgres.getLogs())
        .contains("(clientcert=verify-full) failed for user \"" + OTHER_ROLE + "\": CN mismatch");
  }

  @Test
  void theMigrationStepMigratesOverTheProdDriverProperties() throws SQLException {
    MockEnvironment environment =
        new MockEnvironment()
            .withProperty("spring.datasource.url", postgres.getJdbcUrl())
            .withProperty("spring.datasource.username", ROLE)
            .withProperty("spring.datasource.password", postgres.getPassword())
            .withProperty(CA_FILE_VARIABLE, TestTlsMaterial.caCertificate().toString())
            .withProperty(
                CLIENT_CERT_VARIABLE, TestTlsMaterial.clientCertificate(CLIENT).toString())
            .withProperty(
                CLIENT_KEY_VARIABLE, TestTlsMaterial.ownerOnlyClientKey(CLIENT, keys).toString());
    ProductionProfile.properties(DRIVER_PROPERTY_PREFIX).forEach(environment::setProperty);

    new DatabaseMigrationStep(environment).run(new DefaultApplicationArguments());

    try (HikariDataSource dataSource = dataSource(withClientCertificate(), ROLE);
        Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement();
        ResultSet row =
            statement.executeQuery(
                "SELECT count(*) FILTER (WHERE NOT success), count(*)"
                    + " FROM flyway_schema_history")) {
      assertThat(row.next()).isTrue();
      assertThat(row.getLong(1)).isZero();
      assertThat(row.getLong(2)).isPositive();
    }
  }

  @Test
  void theProdProfileReadsTheMaterialTheComposeFileMounts() throws IOException {
    Properties driver = prodDriverProperties();
    String compose =
        Files.readString(
            TestTlsMaterial.repositoryRoot().resolve("docker-compose.yml"), StandardCharsets.UTF_8);

    assertThat(driver.getProperty("sslmode")).isEqualTo("verify-full");
    assertThat(driver.getProperty("sslrootcert")).endsWith(":" + PROD_CA_PATH + "}");
    assertThat(driver.getProperty("sslcert")).endsWith(":" + PROD_CLIENT_CERT_PATH + "}");
    assertThat(driver.getProperty("sslkey")).endsWith(":" + PROD_CLIENT_KEY_PATH + "}");
    assertThat(driver.getProperty("pemKeyAlgorithm")).isEqualTo("EC");
    assertThat(compose)
        .contains("/ca.crt:" + PROD_CA_PATH + ":ro")
        .contains("-app.crt:" + PROD_CLIENT_CERT_PATH + ":ro")
        .contains("-app.key:" + PROD_CLIENT_KEY_PATH + ":ro")
        .contains("-owner.crt:" + PROD_CLIENT_CERT_PATH + ":ro")
        .contains("-owner.key:" + PROD_CLIENT_KEY_PATH + ":ro");
  }

  private static Properties prodDriverProperties() {
    Properties driver = new Properties();
    ProductionProfile.properties(DRIVER_PROPERTY_PREFIX)
        .forEach((name, value) ->
            driver.setProperty(name.substring(DRIVER_PROPERTY_PREFIX.length()), value));
    return driver;
  }

  private static BigInteger clientCertificateSerial() throws IOException, CertificateException {
    try (InputStream in = Files.newInputStream(TestTlsMaterial.clientCertificate(CLIENT))) {
      return ((X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(in))
          .getSerialNumber();
    }
  }

  private static Properties withClientCertificate() {
    Properties driver = prodDriverProperties();
    driver.setProperty("sslrootcert", TestTlsMaterial.caCertificate().toString());
    driver.setProperty("sslcert", TestTlsMaterial.clientCertificate(CLIENT).toString());
    driver.setProperty("sslkey", TestTlsMaterial.ownerOnlyClientKey(CLIENT, keys).toString());
    return driver;
  }

  private static HikariDataSource dataSource(Properties driver, String role) {
    return dataSource(postgres, driver, role);
  }

  private static HikariDataSource dataSource(
      PostgreSQLContainer database, Properties driver, String role) {
    HikariConfig config = new HikariConfig();
    config.setJdbcUrl(database.getJdbcUrl());
    config.setUsername(role);
    config.setPassword(ROLE.equals(role) ? postgres.getPassword() : role);
    config.setDataSourceProperties(driver);
    config.setMaximumPoolSize(1);
    config.setInitializationFailTimeout(1);
    return new HikariDataSource(config);
  }

  /**
   * The production driver's socket factory, read from the same {@code ssl*} properties, whose
   * sockets offer the hybrid post-quantum group alone; pgjdbc instantiates it through {@code
   * sslfactory}.
   */
  public static final class HybridGroupOnlyFactory extends LibPQFactory {

    /**
     * Creates the factory from the driver properties.
     *
     * @param info the connection's driver properties
     * @throws PSQLException if the key or trust material cannot be loaded
     */
    public HybridGroupOnlyFactory(Properties info) throws PSQLException {
      super(info);
    }

    /**
     * Layers TLS over the driver's connection with the hybrid group as the only key exchange.
     *
     * @param socket the connected plain socket
     * @param host the server's host
     * @param port the server's port
     * @param autoClose whether closing the TLS socket closes the plain one
     * @return the TLS socket, not yet handshaken
     * @throws IOException if the socket cannot be layered
     */
    @Override
    public Socket createSocket(Socket socket, String host, int port, boolean autoClose)
        throws IOException {
      SSLSocket tls = (SSLSocket) super.createSocket(socket, host, port, autoClose);
      tls.setSSLParameters(HybridKeyExchange.restrict(tls.getSSLParameters()));
      return tls;
    }
  }
}
