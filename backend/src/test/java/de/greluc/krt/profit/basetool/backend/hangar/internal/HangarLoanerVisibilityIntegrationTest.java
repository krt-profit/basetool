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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import static de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures.persistedMembership;
import static de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures.persistedSpecialCommand;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixFixture;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SpecialCommand;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SpecialCommandRepository;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import de.greluc.krt.profit.basetool.backend.travel.api.MemberShip;
import de.greluc.krt.profit.basetool.backend.travel.api.MemberShips;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.Session;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

/**
 * Hiding and showing loaners through the REST API (REQ-HANGAR-044): the mark per member and loaner
 * type, its audit, the admin's notices, the list's visibility filter and the readers that leave a
 * hidden loaner out (the readiness, the unit overview and its owner rows), and the mark across the
 * loaner leaving and returning, „Hangar leeren" and the account erasure.
 *
 * <p>Ada holds a Kraken, whose row grants a Polaris and a Mole, and an own Arrow. Runs in a
 * rolled-back transaction, so the notices are asserted as published events.
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class HangarLoanerVisibilityIntegrationTest {

  private static final String TAG = "Hide" + UUID.randomUUID().toString().substring(0, 8);

  @Autowired private WebApplicationContext context;
  @Autowired private OrgUnitMembershipRepository membershipRepository;
  @Autowired private SpecialCommandRepository specialCommandRepository;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationEvents events;
  @Autowired private MemberShips memberShips;

  private final JsonMapper json = JsonMapper.builder().build();

  private MockMvc mockMvc;
  private HangarFixtures seed;
  private ShipType kraken;
  private ShipType polaris;
  private ShipType mole;
  private User ada;
  private User bob;
  private User admin;
  private SpecialCommand command;
  private Ship krakenShip;
  private Ship arrowShip;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    seed = HangarFixtures.of(context).withTag(TAG);
    kraken = seed.shipType("Kraken", false);
    polaris = seed.shipType("Polaris", true);
    mole = seed.shipType("Mole", true);
    ShipType arrow = seed.shipType("Arrow", true);
    ada = seed.member("ada");
    bob = seed.member("bob");
    admin = seed.member("admin");
    command = persistedSpecialCommand(specialCommandRepository, TAG + " SK", "HSK");
    persistedMembership(membershipRepository, ada, command.getId());
    krakenShip =
        seed.ship(ada, kraken, ship -> ship.setName(kraken.getName() + " of " + ada.getUsername()));
    arrowShip =
        seed.ship(ada, arrow, ship -> ship.setName(arrow.getName() + " of " + ada.getUsername()));
    LoanerMatrixFixture.reset(context)
        .apply(
            new String[][] {{"Kraken", "Polaris, Mole"}},
            Map.of("Kraken", List.of(kraken), "Polaris", List.of(polaris), "Mole", List.of(mole)));
    jdbc.update(
        "UPDATE ship SET owning_org_unit_id = ? WHERE owner_id = ?", command.getId(), ada.getId());
    entityManager.clear();
    events.clear();
  }

  @Test
  void hidingALoanerTakesItOutOfTheListAndTheReadiness_andTheSwitchListsItMarked()
      throws Exception {
    UUID hidden = loanerId(polaris);

    visibility(as(ada), "/api/v1/hangar/loaners/" + hidden, true)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.loanerHidden").value(true));

    myShips("").andExpect(jsonPath("$.totalElements").value(3));
    myShips("&kind=LOANER").andExpect(jsonPath("$.totalElements").value(1));
    myShips("&visibility=HIDDEN")
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.content[0].id").value(hidden.toString()))
        .andExpect(jsonPath("$.content[0].loanerHidden").value(true));
    myShips("&visibility=ALL")
        .andExpect(jsonPath("$.totalElements").value(4))
        .andExpect(jsonPath("$.content[?(@.id == '" + hidden + "')].loanerHidden").value(true));
    myShips("&visibility=ALL&fitted=false").andExpect(jsonPath("$.totalElements").value(2));
    mockMvc
        .perform(get("/api/v1/hangar/my-ships/readiness").with(as(ada)))
        .andExpect(jsonPath("$.total").value(2));
    assertThat(details("HANGAR_LOANER_VISIBILITY_CHANGED", polaris.getId()))
        .containsExactly("hidden=true detachedUnits=0");
    assertThat(notices()).as("the member's own hide tells nobody").isEmpty();
  }

  @Test
  void showingAHiddenLoanerBringsItBack_andAWriteThatChangesNothingRecordsNothing()
      throws Exception {
    UUID loaner = loanerId(polaris);
    visibility(as(ada), "/api/v1/hangar/loaners/" + loaner, true).andExpect(status().isOk());
    visibility(as(ada), "/api/v1/hangar/loaners/" + loaner, true).andExpect(status().isOk());

    visibility(as(ada), "/api/v1/hangar/loaners/" + loaner, false)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.loanerHidden").value(false));

    myShips("").andExpect(jsonPath("$.totalElements").value(4));
    assertThat(details("HANGAR_LOANER_VISIBILITY_CHANGED", polaris.getId()))
        .containsExactly("hidden=true detachedUnits=0", "hidden=false");
  }

  @Test
  void anotherMembersLoanerIsForbidden_aShipIsNoLoaner_andTheFlagIsRequired() throws Exception {
    UUID loaner = loanerId(polaris);

    visibility(as(bob), "/api/v1/hangar/loaners/" + loaner, true).andExpect(status().isForbidden());
    visibility(as(ada), "/api/v1/hangar/loaners/" + arrowShip.getId(), true)
        .andExpect(status().isNotFound());
    mockMvc
        .perform(
            put("/api/v1/hangar/loaners/" + loaner + "/visibility")
                .with(as(ada))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isBadRequest());
    visibility(asAdmin(), "/api/v1/hangar/admin/users/" + bob.getId() + "/loaners/" + loaner, true)
        .andExpect(status().isForbidden());
    assertThat(hiddenTypes(ada)).isEmpty();
  }

  @Test
  void theBulkActionHidesTheSelectedLoaners_skippingShipsAndLoanersAlreadyHidden()
      throws Exception {
    List<UUID> selection = List.of(loanerId(polaris), loanerId(mole), arrowShip.getId());

    bulkVisibility(as(ada), "/api/v1/hangar/loaners/bulk-visibility", selection, true)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.changed").value(2))
        .andExpect(jsonPath("$.skipped").value(1));
    bulkVisibility(as(ada), "/api/v1/hangar/loaners/bulk-visibility", selection, true)
        .andExpect(jsonPath("$.changed").value(0))
        .andExpect(jsonPath("$.skipped").value(3));

    assertThat(hiddenTypes(ada)).containsExactlyInAnyOrder(polaris.getId(), mole.getId());
    assertThat(bulkDetails()).containsExactly("hidden=true changed=2 skipped=1 detachedUnits=0");
  }

  @Test
  void anAdminsHideTellsTheMemberOfTheLoaner_andABulkShowTellsTheMemberTheCount() throws Exception {
    String base = "/api/v1/hangar/admin/users/" + ada.getId() + "/loaners/";

    visibility(asAdmin(), base + loanerId(mole), true).andExpect(status().isOk());

    assertThat(notices())
        .singleElement()
        .satisfies(notice -> {
          assertThat(notice.eventType()).isEqualTo(NotificationEventType.HANGAR_CHANGED_BY_ADMIN);
          assertThat(notice.contextRecipientUserId()).isEqualTo(ada.getId());
          assertThat(notice.renderParams())
              .containsEntry("kindCode", "LOANER")
              .containsEntry("changeCode", "HIDDEN")
              .containsEntry("shipType", mole.getName());
        });
    visibility(asAdmin(), base + loanerId(polaris), true).andExpect(status().isOk());
    events.clear();

    bulkVisibility(
            asAdmin(), base + "bulk-visibility", List.of(loanerId(polaris), loanerId(mole)), false)
        .andExpect(jsonPath("$.changed").value(2));

    assertThat(notices())
        .singleElement()
        .satisfies(notice -> {
          assertThat(notice.eventType())
              .isEqualTo(NotificationEventType.HANGAR_LOANERS_VISIBILITY_CHANGED_BY_ADMIN);
          assertThat(notice.renderParams())
              .containsEntry("changeCode", "SHOWN")
              .containsEntry("count", "2");
        });
  }

  @Test
  void travelReadsOnlyTheMembersVisibleShipsInOneQueryWithoutLoadingEntities() throws Exception {
    seed.ship(bob, arrowShip.getShipType());
    visibility(as(ada), "/api/v1/hangar/loaners/" + loanerId(polaris), true)
        .andExpect(status().isOk());
    UUID visibleLoaner = loanerId(mole);
    entityManager.flush();
    entityManager.clear();

    var read = StatementCounter.measured(() -> memberShips.shipsOf(ada.getId()));

    assertThat(read.result())
        .containsExactlyInAnyOrder(
            new MemberShip(krakenShip.getId(), kraken.getId(), krakenShip.getName()),
            new MemberShip(arrowShip.getId(), arrowShip.getShipType().getId(), arrowShip.getName()),
            new MemberShip(visibleLoaner, mole.getId(), null));
    assertThat(read.statements()).isEqualTo(1);
    assertThat(entityManager.unwrap(Session.class).getStatistics().getEntityCount()).isZero();
  }

  @Test
  void theUnitOverviewAndItsOwnerRowsLeaveAHiddenLoanerOut() throws Exception {
    overview(polaris).andExpect(jsonPath("$.content[0].count").value(1));

    visibility(as(ada), "/api/v1/hangar/loaners/" + loanerId(polaris), true)
        .andExpect(status().isOk());

    overview(polaris).andExpect(jsonPath("$.totalElements").value(0));
    overview(mole)
        .andExpect(jsonPath("$.content[0].count").value(1))
        .andExpect(jsonPath("$.content[0].loanerCount").value(1))
        .andExpect(jsonPath("$.content[0].details.length()").value(1));
  }

  @Test
  void theMarkOutlivesTheLoanerLeavingAndReturning_andHangarLeeren() throws Exception {
    UUID first = loanerId(polaris);
    visibility(as(ada), "/api/v1/hangar/loaners/" + first, true).andExpect(status().isOk());

    mockMvc
        .perform(delete("/api/v1/hangar/ships/" + krakenShip.getId()).with(as(ada)))
        .andExpect(status().isOk());
    assertThat(loanerIdOrNull(polaris)).as("the loaner left with its granting ship").isNull();
    assertThat(hiddenTypes(ada)).containsExactly(polaris.getId());

    addKraken();
    UUID returned = loanerId(polaris);
    assertThat(returned).isNotEqualTo(first);
    myShips("&visibility=HIDDEN")
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.content[0].id").value(returned.toString()));

    mockMvc.perform(delete("/api/v1/hangar/ships").with(as(ada))).andExpect(status().isNoContent());
    assertThat(loanerIdOrNull(polaris)).isNull();
    assertThat(hiddenTypes(ada)).containsExactly(polaris.getId());
  }

  @Test
  void theAccountErasureRemovesTheMarks() {
    User carl = seed.user("carl");
    jdbc.update(
        "INSERT INTO hangar_loaner_hidden (owner_id, ship_type_id, hidden_at) VALUES (?, ?, now())",
        carl.getId(),
        polaris.getId());

    jdbc.update("DELETE FROM app_user WHERE id = ?", carl.getId());

    assertThat(hiddenTypes(carl)).isEmpty();
  }

  private void addKraken() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/hangar/ships")
                .with(as(ada))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    json.writeValueAsString(
                        Map.of(
                            "shipTypeId",
                            kraken.getId(),
                            "insurance",
                            "LTI",
                            "fitted",
                            false,
                            "origin",
                            "PLEDGE",
                            "owningOrgUnitId",
                            command.getId()))))
        .andExpect(status().isOk());
  }

  private ResultActions myShips(@NotNull String query) throws Exception {
    return mockMvc.perform(get("/api/v1/hangar/my-ships?size=50" + query).with(as(ada)));
  }

  private ResultActions overview(@NotNull ShipType type) throws Exception {
    entityManager.flush();
    return mockMvc.perform(
        get("/api/v1/hangar/squadron-overview").param("search", type.getName()).with(asAdmin()));
  }

  private ResultActions visibility(
      @NotNull RequestPostProcessor caller, @NotNull String loanerPath, boolean hidden)
      throws Exception {
    entityManager.flush();
    return mockMvc.perform(
        put(loanerPath + "/visibility")
            .with(caller)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"hidden\":" + hidden + "}"));
  }

  private ResultActions bulkVisibility(
      @NotNull RequestPostProcessor caller,
      @NotNull String path,
      @NotNull List<UUID> shipIds,
      boolean hidden)
      throws Exception {
    entityManager.flush();
    return mockMvc.perform(
        post(path)
            .with(caller)
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("shipIds", shipIds, "hidden", hidden))));
  }

  private UUID loanerId(@NotNull ShipType type) {
    return Objects.requireNonNull(loanerIdOrNull(type));
  }

  private @Nullable UUID loanerIdOrNull(@NotNull ShipType type) {
    entityManager.flush();
    return jdbc
        .queryForList(
            "SELECT id FROM ship WHERE owner_id = ? AND ship_type_id = ? AND origin = 'LOANER'",
            UUID.class,
            ada.getId(),
            type.getId())
        .stream()
        .findFirst()
        .orElse(null);
  }

  private List<UUID> hiddenTypes(@NotNull User member) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT ship_type_id FROM hangar_loaner_hidden WHERE owner_id = ?",
        UUID.class,
        member.getId());
  }

  private List<String> details(@NotNull String eventType, @NotNull UUID subject) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT details FROM audit_event WHERE event_type = ? AND subject_id = ?"
            + " AND target_user_id = ? ORDER BY occurred_at",
        String.class,
        eventType,
        subject,
        ada.getId());
  }

  private List<String> bulkDetails() {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT details FROM audit_event WHERE event_type ="
            + " 'HANGAR_LOANERS_BULK_VISIBILITY_CHANGED' AND target_user_id = ? ORDER BY"
            + " occurred_at",
        String.class,
        ada.getId());
  }

  private List<NoticeEvent> notices() {
    return events.stream(NoticeEvent.class).toList();
  }

  private static RequestPostProcessor as(@NotNull User caller) {
    return jwt()
        .jwt(builder -> builder.subject(caller.getId().toString()))
        .authorities(
            new SimpleGrantedAuthority("ROLE_KRT_MEMBER"),
            new SimpleGrantedAuthority("HANGAR_READ"),
            new SimpleGrantedAuthority("HANGAR_WRITE"));
  }

  private RequestPostProcessor asAdmin() {
    return jwt()
        .jwt(builder -> builder.subject(admin.getId().toString()))
        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
  }
}
