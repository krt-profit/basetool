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

package de.greluc.krt.profit.basetool.backend.platform.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.google.common.collect.MoreCollectors;
import com.zaxxer.hikari.HikariDataSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarSystem;
import de.greluc.krt.profit.basetool.backend.platform.api.GlobalExceptionHandler;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import jakarta.validation.Validator;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.method.annotation.ExceptionHandlerMethodResolver;

/**
 * Verifies the general lock timeout (REQ-DATA-009) on PostgreSQL: every kind of statement that
 * waits for a row or an advisory lock ends after the configured second, below the query timeout of
 * the context, and what Hibernate throws then is answered {@code 409 PESSIMISTIC_LOCK}.
 *
 * <p>Shares its context with {@code QueryTimeoutConfigTest} through the same two properties.
 */
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(
    properties = {
      "spring.jpa.properties.jakarta.persistence.query.timeout=3000",
      "app.database.lock.timeout=1000"
    })
class DatabaseLockTimeoutConfigTest {

  private static final String LOCK_NOT_AVAILABLE = "55P03";
  private static final String SHOW_LOCK_TIMEOUT = "SELECT current_setting('lock_timeout')";
  private static final String QUERY_TIMEOUT =
      "spring.jpa.properties.jakarta.persistence.query.timeout";
  private static final Path BACKEND_ENVIRONMENT = Path.of("../quadlet/env.d/backend.env.tmpl");
  private static final long ADVISORY_KEY = 0x4C4F_434B_5445_5354L;

  @RegisterExtension final CommittedRows committed = new CommittedRows();
  @PersistenceContext private EntityManager entityManager;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private HikariDataSource pool;
  @Autowired private Validator validator;
  private TransactionTemplate transactions;
  private LockRace race;
  private UUID row;

  @BeforeEach
  void setUp() {
    transactions = new TransactionTemplate(transactionManager);
    race = new LockRace(transactions, jdbc);
    row =
        transactions.execute(_ -> {
          StarSystem system = new StarSystem();
          system.setName("Lock timeout " + UUID.randomUUID());
          entityManager.persist(system);
          return system.getId();
        });
    committed.starSystem(row);
  }

  @AfterEach
  void tearDown() {
    race.close();
  }

  @Test
  @DisplayName("the UPDATE of an explicit flush ends and its values reach no log")
  void aFlushEnds(CapturedOutput output) throws Exception {
    endsAsPessimisticLock(() -> {
      rename();
      entityManager.flush();
      return true;
    });

    assertThat(output)
        .contains("canceling statement due to lock timeout")
        .doesNotContain("Changed " + row);
  }

  @Test
  @DisplayName("the UPDATE of the flush at the commit ends")
  void aCommitEnds() throws Exception {
    endsAsPessimisticLock(() -> {
      rename();
      return true;
    });
  }

  @Test
  @DisplayName("the DELETE of a flush ends")
  void aDeleteEnds() throws Exception {
    endsAsPessimisticLock(() -> {
      entityManager.remove(entityManager.find(StarSystem.class, row));
      return true;
    });
  }

  @Test
  @DisplayName("a JdbcTemplate statement ends")
  void aJdbcStatementEnds() throws Exception {
    endOnTheHeldRow(
        () -> jdbc.update("UPDATE star_system SET name = ? WHERE id = ?", "Jdbc " + row, row));
  }

  @Test
  @DisplayName("a row lock of a query ends")
  void aRowLockEnds() throws Exception {
    endsAsPessimisticLock(
        () -> entityManager.find(StarSystem.class, row, LockModeType.PESSIMISTIC_WRITE));
  }

  @Test
  @DisplayName("a wait for an advisory lock ends")
  void anAdvisoryLockEnds() throws Exception {
    Supplier<List<?>> lock =
        () ->
            entityManager
                .createNativeQuery("SELECT 1 FROM pg_advisory_xact_lock(:key)", Integer.class)
                .setParameter("key", ADVISORY_KEY)
                .getResultList();
    assertAnsweredAsPessimisticLock(endWhileHeld(lock, lock));
  }

  @Test
  @DisplayName("a transaction's own bound holds until it ends, then the general one is back")
  void aTransactionsOwnBoundEndsWithIt() {
    List<String> seen =
        jdbc.execute(
            (ConnectionCallback<List<String>>)
                connection -> {
                  String before = lockTimeout(connection);
                  connection.setAutoCommit(false);
                  try (Statement sql = connection.createStatement()) {
                    sql.execute("SET LOCAL lock_timeout = '20s'");
                    String own = lockTimeout(connection);
                    connection.commit();
                    return List.of(before, own, lockTimeout(connection));
                  } finally {
                    connection.rollback();
                    connection.setAutoCommit(true);
                  }
                });

    assertThat(seen).containsExactly("1s", "20s", "1s");
  }

  @Test
  @DisplayName("a migration's connections keep the driver properties and wait without a bound")
  void aMigrationWaitsWithoutABound() throws Exception {
    DataSource migration = DatabaseMigrationConfig.ownConnections(pool);

    assertThat(migration)
        .isInstanceOfSatisfying(
            DriverManagerDataSource.class,
            connections ->
                assertThat(connections.getConnectionProperties())
                    .isNotEmpty()
                    .isEqualTo(pool.getDataSourceProperties()));
    try (Connection connection = migration.getConnection()) {
      assertThat(lockTimeout(connection)).isEqualTo("0");
      assertThat(connection.getMetaData().getUserName()).isEqualTo(pool.getUsername());
    }
  }

  @Test
  @DisplayName("an unset timeout is 25 seconds")
  void anUnsetTimeoutIsTwentyFiveSeconds() {
    assertThat(BoundProperties.defaults(DatabaseLockProperties.class).timeout())
        .isEqualTo(Duration.ofSeconds(25));
  }

  @Test
  @DisplayName("an empty timeout is the default")
  void anEmptyTimeoutIsTheDefault() {
    assertThat(BoundProperties.bind(DatabaseLockProperties.class, "timeout", ""))
        .isEqualTo(BoundProperties.defaults(DatabaseLockProperties.class));
  }

  @ParameterizedTest
  @ValueSource(strings = {"APP_DB_LOCK_TIMEOUT_MS", "APP_DB_QUERY_TIMEOUT_MS"})
  @DisplayName("a host sets a timeout, and an unset or empty one is the application's default")
  void aHostSetsTheTimeout(String variable) throws IOException {
    String defaultMillis =
        Pattern.compile(Pattern.quote("${" + variable + ":") + "(\\d+)}")
            .matcher(
                new ClassPathResource("application.yml").getContentAsString(StandardCharsets.UTF_8))
            .results()
            .map(found -> found.group(1))
            .collect(MoreCollectors.onlyElement());

    assertThat(BACKEND_ENVIRONMENT)
        .content()
        .containsOnlyOnce("%1$s=${%1$s:-%2$s}\n".formatted(variable, defaultMillis));
  }

  @Test
  @DisplayName("a timeout PostgreSQL would read as no bound is refused")
  void aTimeoutOfZeroIsRefused() {
    assertThat(validator.validate(new DatabaseLockProperties(Duration.ZERO))).hasSize(1);
    assertThat(validator.validate(new DatabaseLockProperties(Duration.ofMillis(1)))).isEmpty();
  }

  @Test
  @DisplayName("the startup fails unless the lock timeout is below the query timeout")
  void theStartupFailsUnlessTheLockTimeoutIsBelowTheQueryTimeout() {
    ApplicationContextRunner startup =
        new ApplicationContextRunner()
            .withUserConfiguration(DatabaseLockTimeoutConfig.class, BoundProperty.class)
            .withBean(HikariDataSource.class, HikariDataSource::new)
            .withPropertyValues("app.database.lock.timeout=2000");

    startup
        .withPropertyValues(QUERY_TIMEOUT + "=2000")
        .run(context ->
            assertThat(context)
                .getFailure()
                .rootCause()
                .hasMessageContaining("APP_DB_LOCK_TIMEOUT_MS")
                .hasMessageContaining("APP_DB_QUERY_TIMEOUT_MS"));
    startup
        .withPropertyValues(QUERY_TIMEOUT + "=2499")
        .run(context -> assertThat(context).hasFailed());
    startup
        .withPropertyValues(QUERY_TIMEOUT + "=2500")
        .run(context ->
            assertThat(context.getBean(HikariDataSource.class).getConnectionInitSql())
                .isEqualTo("SET lock_timeout = 2000"));
    startup
        .withPropertyValues(QUERY_TIMEOUT + "=0")
        .run(context -> assertThat(context).hasNotFailed());
  }

  private void rename() {
    entityManager.find(StarSystem.class, row).setName("Changed " + row);
  }

  private void endsAsPessimisticLock(@NotNull Supplier<?> write) throws Exception {
    assertAnsweredAsPessimisticLock(endOnTheHeldRow(write));
  }

  private @NotNull Throwable endOnTheHeldRow(@NotNull Supplier<?> write) throws Exception {
    return endWhileHeld(
        () -> jdbc.queryForList("SELECT id FROM star_system WHERE id = ? FOR UPDATE", row), write);
  }

  private @NotNull Throwable endWhileHeld(
      @NotNull Supplier<?> holding, @NotNull Supplier<?> waiting) throws Exception {
    LockRace.Held<?> holder = race.hold(null, holding::get);
    try {
      Future<Object> pending = race.start(null, () -> transactions.execute(_ -> waiting.get()));

      Throwable failure =
          catchThrowableOfType(ExecutionException.class, () -> LockRace.finish(pending)).getCause();

      assertThat(NestedExceptionUtils.getMostSpecificCause(failure))
          .isInstanceOfSatisfying(
              SQLException.class,
              ended -> assertThat(ended.getSQLState()).isEqualTo(LOCK_NOT_AVAILABLE));
      return failure;
    } finally {
      holder.commit();
    }
  }

  private static void assertAnsweredAsPessimisticLock(@NotNull Throwable failure) {
    Method handler =
        new ExceptionHandlerMethodResolver(GlobalExceptionHandler.class)
            .resolveMethodByThrowable(failure);
    assertThat(handler).as("handler of %s", failure.getClass().getName()).isNotNull();
    assertThat(handler.getName()).isEqualTo("handlePessimisticLocking");
  }

  private static @NotNull String lockTimeout(@NotNull Connection connection) throws SQLException {
    try (Statement sql = connection.createStatement();
        var setting = sql.executeQuery(SHOW_LOCK_TIMEOUT)) {
      assertThat(setting.next()).isTrue();
      return setting.getString(1);
    }
  }

  /** Binds the lock timeout for the startup check alone. */
  @EnableConfigurationProperties(DatabaseLockProperties.class)
  static class BoundProperty {}
}
