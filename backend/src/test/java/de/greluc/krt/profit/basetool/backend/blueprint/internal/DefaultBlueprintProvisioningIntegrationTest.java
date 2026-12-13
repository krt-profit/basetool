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

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprintRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.jpa.repository.Query;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Integration tests for the default-blueprint grant queries against the Postgres test container
 * (REQ-INV-016): the schema validates against {@link DefaultBlueprint}, and the native bulk grants
 * create one row per (user, default), are idempotent, skip soft-deleted users and leave the pairs a
 * user owns out of the insert.
 */
@SpringBootTest
class DefaultBlueprintProvisioningIntegrationTest {

  @Autowired private UserRepository userRepository;
  @Autowired private DefaultBlueprintRepository defaultBlueprintRepository;
  @Autowired private PersonalBlueprintRepository personalBlueprintRepository;
  @Autowired private DefaultBlueprintProvisioningService provisioningService;
  @Autowired private TransactionTemplate transactionTemplate;
  @Autowired private JdbcTemplate jdbc;

  /** Removes the accounts each test commits, with the blueprints granted to them. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  /** The product keys of the defaults each test creates. */
  private final List<String> defaultKeys = new ArrayList<>();

  /**
   * Removes the test's defaults and every grant of them: a bulk grant also reaches accounts the
   * test did not create, and a later grant would hand a leftover default out again.
   */
  @AfterEach
  void removeDefaults() {
    Object[] keys = {defaultKeys.toArray(String[]::new)};
    jdbc.update("DELETE FROM personal_blueprint WHERE product_key = ANY (?)", keys);
    jdbc.update("DELETE FROM default_blueprint WHERE product_key = ANY (?)", keys);
  }

  private UUID createUser(boolean inKeycloak) {
    UUID id = UUID.randomUUID();
    transactionTemplate.executeWithoutResult(status -> {
      User u = new User();
      u.setId(id);
      u.setUsername("user-" + id);
      u.setInKeycloak(inKeycloak);
      userRepository.save(u);
    });
    return committed.user(id);
  }

  private String createDefault() {
    String key = "test-default-" + UUID.randomUUID();
    transactionTemplate.executeWithoutResult(status -> {
      DefaultBlueprint d = new DefaultBlueprint();
      d.setProductKey(key);
      d.setProductName("Test Default " + key);
      d.setCreatedBy("system");
      defaultBlueprintRepository.save(d);
    });
    defaultKeys.add(key);
    return key;
  }

  @Test
  void grantDefaultsToUser_materialisesEveryDefault_andIsIdempotent() {
    UUID user = createUser(true);
    String keyA = createDefault();
    String keyB = createDefault();

    int firstRun = provisioningService.grantDefaultsToUser(user);
    assertThat(firstRun).isGreaterThanOrEqualTo(2);
    assertThat(personalBlueprintRepository.existsByOwnerUserIdAndProductKey(user, keyA)).isTrue();
    assertThat(personalBlueprintRepository.existsByOwnerUserIdAndProductKey(user, keyB)).isTrue();

    int beforeKeys =
        personalBlueprintRepository
            .findAllByOwnerUserIdAndProductKeyIn(user, java.util.List.of(keyA, keyB))
            .size();
    provisioningService.grantDefaultsToUser(user);
    int afterKeys =
        personalBlueprintRepository
            .findAllByOwnerUserIdAndProductKeyIn(user, java.util.List.of(keyA, keyB))
            .size();
    assertThat(afterKeys).isEqualTo(beforeKeys).isEqualTo(2);
  }

  @Test
  void grantDefaultsToAllUsers_addsOnlyTheMissingPairsOfActiveUsers() {
    UUID missingOne = createUser(true);
    UUID owningAll = createUser(true);
    UUID inactive = createUser(false);
    String kept = createDefault();
    String missing = createDefault();
    provisioningService.grantDefaultsToUser(missingOne);
    provisioningService.grantDefaultsToUser(owningAll);
    jdbc.update(
        "DELETE FROM personal_blueprint WHERE owner_user_id = ? AND product_key = ?",
        missingOne,
        missing);
    Map<String, UUID> missingOneBefore = ownedRows(missingOne, kept, missing);
    Map<String, UUID> owningAllBefore = ownedRows(owningAll, kept, missing);

    provisioningService.grantDefaultsToAllUsers();

    assertThat(ownedRows(missingOne, kept, missing))
        .containsOnlyKeys(kept, missing)
        .containsEntry(kept, missingOneBefore.get(kept));
    assertThat(
            jdbc.queryForObject(
                "SELECT source FROM personal_blueprint WHERE owner_user_id = ? AND product_key = ?",
                String.class,
                missingOne,
                missing))
        .isEqualTo("DEFAULT");
    assertThat(ownedRows(owningAll, kept, missing)).hasSize(2).isEqualTo(owningAllBefore);
    assertThat(ownedRows(inactive, kept, missing)).isEmpty();
    assertThat(provisioningService.grantDefaultsToAllUsers()).isZero();
  }

  @Test
  void grantDefaultsToAllUsers_attemptsNoPairAUserAlreadyOwns() throws NoSuchMethodException {
    createUser(true);
    createDefault();
    createDefault();
    provisioningService.grantDefaultsToAllUsers();

    List<String> plan = analysed(grantToAllUsersStatement());

    assertThat(plan)
        .as(String.join(System.lineSeparator(), plan))
        .contains("Conflicting Tuples: 0");
  }

  /**
   * Returns a user's rows for the given products.
   *
   * @param user the owner
   * @param productKeys the products
   * @return the row id of each owned product, by product key
   */
  private Map<String, UUID> ownedRows(UUID user, String... productKeys) {
    Map<String, UUID> rows = new HashMap<>();
    jdbc.query(
        "SELECT product_key, id FROM personal_blueprint"
            + " WHERE owner_user_id = ? AND product_key = ANY (?)",
        (RowCallbackHandler) row -> rows.put(row.getString(1), row.getObject(2, UUID.class)),
        user,
        productKeys);
    return rows;
  }

  /**
   * Runs a statement under {@code EXPLAIN ANALYZE} in a transaction that is rolled back.
   *
   * @param sql the statement
   * @return the plan lines, trimmed
   */
  private List<String> analysed(String sql) {
    return Objects.requireNonNull(
        transactionTemplate.execute(status -> {
          status.setRollbackOnly();
          return jdbc.queryForList("EXPLAIN (ANALYZE, COSTS OFF) " + sql, String.class).stream()
              .map(String::trim)
              .toList();
        }));
  }

  /**
   * Returns the native statement behind the grant to all users.
   *
   * @return the statement
   * @throws NoSuchMethodException when the repository method is gone
   */
  private static String grantToAllUsersStatement() throws NoSuchMethodException {
    return Objects.requireNonNull(
            PersonalBlueprintRepository.class
                .getMethod("grantDefaultBlueprintsToAllUsers")
                .getAnnotation(Query.class))
        .value();
  }
}
