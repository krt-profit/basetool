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
import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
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
@TestPropertySource(
    properties = {
      "spring.jpa.properties.jakarta.persistence.query.timeout=3000",
      "app.database.lock.timeout=1000"
    })
class DatabaseLockTimeoutConfigTest {

  private static final String LOCK_NOT_AVAILABLE = "55P03";
  private static final String SHOW_LOCK_TIMEOUT = "SELECT current_setting('lock_timeout')";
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
  @DisplayName("the UPDATE of an explicit flush ends")
  void aFlushEnds() throws Exception {
    endsAsPessimisticLock(() -> {
      rename();
      entityManager.flush();
      return true;
    });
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
  @DisplayName("a migration's connections wait without a bound")
  void aMigrationWaitsWithoutABound() throws Exception {
    DataSource migration = DatabaseMigrationConfig.ownConnections(pool);

    try (Connection connection = migration.getConnection()) {
      assertThat(lockTimeout(connection)).isEqualTo("0");
      assertThat(connection.getMetaData().getUserName()).isEqualTo(pool.getUsername());
    }
  }

  @Test
  @DisplayName("an unset timeout is 30 seconds")
  void anUnsetTimeoutIsThirtySeconds() {
    assertThat(BoundProperties.defaults(DatabaseLockProperties.class).timeout())
        .isEqualTo(Duration.ofSeconds(30));
  }

  @Test
  @DisplayName("a timeout PostgreSQL would read as no bound is refused")
  void aTimeoutOfZeroIsRefused() {
    assertThat(validator.validate(new DatabaseLockProperties(Duration.ZERO))).hasSize(1);
    assertThat(validator.validate(new DatabaseLockProperties(Duration.ofMillis(1)))).isEmpty();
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
}
