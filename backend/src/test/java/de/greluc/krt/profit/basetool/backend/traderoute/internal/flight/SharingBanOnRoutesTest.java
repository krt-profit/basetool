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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.exchange.RouteToolSwitchRow;
import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakService;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserAccountMergeService;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserDeletionService;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareLookup;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingBans;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingRefusedException;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.HeldRows;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.shared.SharedRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.shared.SharedRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.shared.SharedRouteSummary;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A sharing ban ends the routes a member shares and nothing else, alone and inside an account merge
 * or deletion, which keeps what it writes afterwards (REQ-TRADE-092, REQ-SEC-046).
 */
@SpringBootTest
class SharingBanOnRoutesTest {

  private static final String HANDLE = "Shares_" + UUID.randomUUID().toString().substring(0, 8);

  @Autowired private ApplicationContext context;
  @Autowired private SharingBans bans;
  @Autowired private UserAccountMergeService merges;
  @Autowired private UserDeletionService deletions;
  @Autowired private UserRepository users;
  @Autowired private RoleRepository roles;
  @Autowired private SharedRouteService shares;
  @Autowired private ShareLookup lookup;
  @Autowired private SavedRouteService saved;
  @Autowired private SystemSettings settings;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private TransactionTemplate transactions;
  @MockitoBean private KeycloakService keycloakService;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private RouteToolSwitchRow tool;
  private FlightWorld world;
  private RouteBase route;
  private UUID member;
  private UUID surviving;
  private UUID admin;

  @BeforeEach
  void setUp() {
    tool = new RouteToolSwitchRow(jdbc);
    settings.putSettingValue(RouteToolSwitchRow.KEY, "true");
    world = new FlightWorld(context, committed);
    member = world.member();
    jdbc.update(
        "UPDATE app_user SET in_keycloak = false, rsi_handle = ? WHERE id = ?", HANDLE, member);
    surviving = world.hangar.user("surviving", HangarFixtures.RANKED_OUTSIDE_KEYCLOAK).getId();
    admin =
        world
            .hangar
            .user("admin", user -> user.addRole(roles.findByCode(Roles.ADMIN).orElseThrow()))
            .getId();
    route =
        new RouteBase(world.planned(world.request(null), world.market.a, world.market.c).id(), 0);
    saved.save(world.owner, new SavedRouteCreateRequest(route, "kept", null, null));
    share("one");
    share("two");
    world.flying(world.market.a, world.market.c);
  }

  @AfterEach
  void cleanUp() {
    tool.restore();
    jdbc.update("DELETE FROM erased_account WHERE id = ?", member);
  }

  @Test
  void aBanEndsTheSharedRoutesAndRefusesNewOnes() {
    List<String> codes = shares.list(member).stream().map(SharedRouteSummary::code).toList();
    assertThat(codes).hasSize(2);
    codes.forEach(code -> assertThat(lookup.open(code, surviving)).isNotNull());

    assertThat(bans.ban(member))
        .hasValueSatisfying(ended -> assertThat(ended.of(ShareKind.ROUTE)).isEqualTo(2));

    assertThat(count("trade_route_shared", member)).isZero();
    assertThat(codes)
        .allSatisfy(code ->
            assertThatThrownBy(() -> lookup.open(code, surviving))
                .isInstanceOf(NotFoundException.class));
    assertThat(count("trade_route_saved", member)).isEqualTo(1);
    assertThat(count("trade_route_flight", member)).isEqualTo(1);
    assertThatThrownBy(() -> share("three")).isInstanceOf(SharingRefusedException.class);
    assertThat(count("trade_route_shared", member)).isZero();
  }

  @Test
  void aMergeIntoABannedAccountEndsTheRoutesThatMovedAndKeepsTheRest() {
    bans.ban(surviving);

    merges.merge(member, surviving, admin);

    assertThat(count("trade_route_shared", member) + count("trade_route_shared", surviving))
        .isZero();
    assertThat(count("trade_route_flight", member)).isZero();
    assertThat(count("trade_route_flight", surviving)).isEqualTo(1);
    assertThat(count("trade_route_saved", surviving)).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT rsi_handle FROM app_user WHERE id = ?", String.class, surviving))
        .isEqualTo(HANDLE);
    assertThat(eventsAbout(surviving))
        .contains("USER_MERGED")
        .filteredOn("SHARED_ROUTE_REVOKED"::equals)
        .hasSize(2);
  }

  @Test
  void aMergeOfABannedAccountEndsTheRoutesOfTheSurvivingOne() {
    bans.ban(surviving);

    merges.merge(surviving, member, admin);

    assertThat(count("trade_route_shared", member)).isZero();
    assertThat(count("trade_route_flight", member)).isEqualTo(1);
    assertThat(bans.lift(member)).isTrue();
  }

  @Test
  void aShareWaitsForTheMergeIntoItsMemberAndBothSucceed() {
    UUID savedRoute =
        jdbc.queryForObject(
            "SELECT id FROM trade_route_saved WHERE user_id = ?", UUID.class, member);

    List<String> answers =
        new HeldRows(context)
            .holding(
                List.of(
                    () -> {
                      merges.merge(surviving, member, admin);
                      return "merged";
                    },
                    () -> {
                      share("three");
                      return "shared";
                    }),
                "SELECT id FROM trade_route_saved WHERE id = ? FOR UPDATE",
                savedRoute);

    assertThat(answers).containsExactly("merged", "shared");
    assertThat(count("trade_route_shared", member)).isEqualTo(3);
  }

  @Test
  void aDeletionKeepsWhatItWritesAfterTheBan() {
    transactions.executeWithoutResult(_ -> {
      bans.ban(member);
      deletions.deleteUser(member);
    });

    assertThat(users.existsById(member)).isFalse();
    assertThat(count("trade_route_shared", member)).isZero();
    assertThat(count("trade_route_flight", member)).isZero();
    assertThat(eventsAbout(member))
        .contains("USER_DELETED", "TRADE_ROUTES_PURGED_ON_USER_DELETION")
        .filteredOn("SHARED_ROUTE_REVOKED"::equals)
        .hasSize(2);
  }

  @Test
  void aCallerKeepsTheChangeOfARowItReadBeforeTheBan() {
    transactions.executeWithoutResult(_ -> {
      User account = users.findById(member).orElseThrow();
      bans.ban(member);
      account.setRank(7);
    });

    assertThat(
            jdbc.queryForObject(
                "SELECT user_rank FROM app_user WHERE id = ?", Integer.class, member))
        .isEqualTo(7);
  }

  private void share(@NotNull String name) {
    shares.share(world.owner, new SharedRouteCreateRequest(route, null, name, null));
  }

  private long count(@NotNull String table, @NotNull UUID owner) {
    Long rows =
        jdbc.queryForObject(
            "SELECT count(*) FROM " + table + " WHERE user_id = ?", Long.class, owner);
    return rows == null ? 0 : rows;
  }

  @NotNull
  private List<String> eventsAbout(@NotNull UUID account) {
    return jdbc.queryForList(
        "SELECT event_type FROM audit_event WHERE target_user_id = ?", String.class, account);
  }
}
