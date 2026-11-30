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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * Putting an earlier kept revision of the loaner matrix in force again, end to end against Postgres
 * (REQ-HANGAR-039): the danger confirmation's dry run, the rollback itself under the administrator
 * with {@code mode=ROLLBACK}, the members' loaners following, the revisions it refuses, and the
 * next new revision applying automatically as usual.
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class LoanerMatrixRollbackIntegrationTest {

  private static final String BASE = "/api/v1/catalog/admin/loaner-matrix";

  private static final String TAG = "Rollback" + UUID.randomUUID().toString().substring(0, 8);

  /** The first revision: the Kraken with two loaners, the Hull E with one. */
  private static final String[][] FIRST = {{"Kraken", "Polaris, Mole"}, {"Hull E", "Arrow"}};

  /** The second revision: the Kraken lost its Mole. */
  private static final String[][] SECOND = {{"Kraken", "Polaris"}, {"Hull E", "Arrow"}};

  @Autowired private WebApplicationContext context;
  @Autowired private LoanerMatrixParser parser;
  @Autowired private LoanerMatrixRevisions revisions;
  @Autowired private LoanerMatrixTextRepository texts;
  @Autowired private LoanerTextMappings mappings;
  @Autowired private LoanerMatrixApplications applications;
  @Autowired private LoanerMatrixOverviewService overviews;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ShipRepository shipRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationEvents events;

  private MockMvc mockMvc;
  private LoanerMatrixFixture matrix;
  private User admin;
  private ShipType kraken;
  private ShipType hullE;
  private ShipType polaris;
  private ShipType mole;
  private ShipType arrow;

  @BeforeEach
  void setUp() {
    jdbc.update("DELETE FROM loaner_pair_override");
    jdbc.update("DELETE FROM loaner_matrix_text");
    jdbc.update("DELETE FROM loaner_matrix_revision");
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    matrix =
        new LoanerMatrixFixture(parser, revisions, texts, mappings, applications, entityManager);
    admin = user("rollback-admin");
    kraken = shipType("Kraken", false);
    hullE = shipType("Hull E", false);
    polaris = shipType("Polaris", true);
    mole = shipType("Mole", true);
    arrow = shipType("Arrow", true);
  }

  @Test
  void aRollbackPutsAnEarlierRevisionInForce_withTheCountsItsConfirmationShowed() throws Exception {
    User ada = user("rollback-ada");
    ship(ada, kraken);
    UUID first = applyFirst();
    UUID second = matrix.keep(SECOND);
    assertThat(loanerTypes(ada)).containsExactly(polaris.getId());
    assertThat(applicable(first)).isTrue();
    assertThat(applicable(second)).as("the revision in force").isFalse();

    perform(get(BASE + "/revisions/{id}/impact", first))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.members").value(1))
        .andExpect(jsonPath("$.loanersAdded").value(1))
        .andExpect(jsonPath("$.loanersRemoved").value(0))
        .andExpect(jsonPath("$.removedAssigned").value(0));
    assertThat(modes()).as("the dry run writes nothing").containsExactly("AUTOMATIC", "AUTOMATIC");

    perform(post(BASE + "/revisions/{id}/rollback", first))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.revision.id").value(first.toString()))
        .andExpect(jsonPath("$.effect.members").value(1))
        .andExpect(jsonPath("$.effect.loanersAdded").value(1))
        .andExpect(jsonPath("$.effect.loanersRemoved").value(0));

    assertThat(modes()).containsExactly("AUTOMATIC", "AUTOMATIC", "ROLLBACK");
    assertThat(loanerTypes(ada)).containsExactlyInAnyOrder(polaris.getId(), mole.getId());
    assertThat(applicable(first)).isFalse();
    assertThat(applicable(second)).as("a revision in force before").isTrue();
    assertThat(
            jdbc.queryForList(
                "SELECT actor_user_id, details FROM audit_event"
                    + " WHERE event_type = 'CATALOGUE_LOANER_REVISION_APPLIED' AND subject_id = ?"
                    + " ORDER BY occurred_at",
                first))
        .last()
        .satisfies(row -> {
          assertThat(row.get("actor_user_id")).isEqualTo(admin.getId());
          assertThat(row.get("details").toString())
              .isEqualTo(
                  "mode=ROLLBACK rows=2 added=1 dropped=1 previous="
                      + second
                      + " members=1 loanersAdded=1 loanersRemoved=0");
        });
    assertThat(notices(NotificationEventType.LOANER_MATRIX_REVISION_APPLIED)).hasSize(3);
  }

  @Test
  void theRevisionInForceThePendingOneAndOneWithAnOpenTextCannotBeAppliedAgain() throws Exception {
    UUID first = applyFirst();
    UUID open = matrix.keep(new String[][] {{"Kraken", "Polaris, Mole, Carrack"}});
    assertThat(overviews.waiting()).isNotNull();

    perform(post(BASE + "/revisions/{id}/rollback", first)).andExpect(status().isConflict());
    perform(post(BASE + "/revisions/{id}/rollback", open)).andExpect(status().isConflict());
    perform(get(BASE + "/revisions/{id}/impact", open)).andExpect(status().isConflict());
    perform(post(BASE + "/revisions/{id}/rollback", UUID.randomUUID()))
        .andExpect(status().isNotFound());

    UUID newer = matrix.keep(SECOND);
    assertThat(applicable(open)).as("a revision with an open text").isFalse();
    perform(post(BASE + "/revisions/{id}/rollback", open)).andExpect(status().isConflict());
    assertThat(modes()).containsExactly("AUTOMATIC", "AUTOMATIC");
    assertThat(applicable(newer)).isFalse();
  }

  @Test
  void theRollbackHoldsUntilTheArticleChanges_andTheNextNewRevisionAppliesAsUsual()
      throws Exception {
    UUID first = applyFirst();
    matrix.keep(SECOND);
    perform(post(BASE + "/revisions/{id}/rollback", first)).andExpect(status().isOk());

    matrix.keep(new String[][] {{"Kraken", "Polaris"}, {"Hull E", "Arrow"}, {"Hull E", "Mole"}});

    assertThat(modes()).containsExactly("AUTOMATIC", "AUTOMATIC", "ROLLBACK", "AUTOMATIC");
  }

  @Test
  void aRollbackSetsAsideTheRevisionThatWaits_soAnUnchangedReadKeepsTheRollbackInForce()
      throws Exception {
    User ada = user("rollback-waiting-ada");
    ship(ada, kraken);
    UUID first = applyFirst();
    matrix.keep(SECOND);
    UUID waiting = matrix.keep(new String[][] {{"Kraken", "Polaris, Mole"}, {"Hull E", "Mole"}});
    assertThat(overviews.waiting())
        .as("it drops both rows of the revision in force")
        .satisfies(banner -> assertThat(banner.reason()).isEqualTo(LoanerWaitingReason.ROW_THRESHOLD));
    events.clear();

    perform(post(BASE + "/revisions/{id}/rollback", first)).andExpect(status().isOk());
    revisions.confirmUnchanged(Instant.now(), UUID.randomUUID());
    entityManager.flush();
    entityManager.clear();

    assertThat(modes()).containsExactly("AUTOMATIC", "AUTOMATIC", "ROLLBACK");
    assertThat(loanerTypes(ada)).containsExactlyInAnyOrder(polaris.getId(), mole.getId());
    assertThat(overviews.waiting()).isNull();
    assertThat(notices(NotificationEventType.LOANER_MATRIX_REVISION_APPLIED))
        .as("the rollback supersedes the waiting notice")
        .hasSize(1);
    assertThat(applicable(waiting)).as("an administrator can still put it in force").isTrue();
  }

  private UUID applyFirst() {
    UUID first = matrix.keep(FIRST);
    matrix.mapShip("Kraken", kraken);
    matrix.mapShip("Hull E", hullE);
    matrix.mapLoaner("Polaris", polaris);
    matrix.mapLoaner("Mole", mole);
    matrix.mapLoaner("Arrow", arrow);
    return first;
  }

  private ResultActions perform(@NotNull MockHttpServletRequestBuilder request) throws Exception {
    ResultActions result = mockMvc.perform(request.with(asAdmin()));
    entityManager.flush();
    entityManager.clear();
    return result;
  }

  private RequestPostProcessor asAdmin() {
    return jwt()
        .jwt(builder -> builder.subject(admin.getId().toString()))
        .authorities(
            new SimpleGrantedAuthority("ROLE_KRT_MEMBER"),
            new SimpleGrantedAuthority("ROLE_ADMIN"));
  }

  private boolean applicable(@NotNull UUID revision) {
    return overviews.overview().revisions().stream()
        .filter(entry -> entry.revision().id().equals(revision))
        .findFirst()
        .orElseThrow()
        .applicable();
  }

  private List<String> modes() {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT mode FROM loaner_matrix_application ORDER BY applied_at", String.class);
  }

  private List<UUID> loanerTypes(@NotNull User owner) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT ship_type_id FROM ship WHERE owner_id = ? AND origin = 'LOANER'",
        UUID.class,
        owner.getId());
  }

  private List<NoticeEvent> notices(@NotNull NotificationEventType type) {
    return events.stream(NoticeEvent.class).filter(event -> event.eventType() == type).toList();
  }

  private User user(@NotNull String name) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(name + "-" + UUID.randomUUID());
    return userRepository.saveAndFlush(user);
  }

  private ShipType shipType(@NotNull String name, boolean withGuid) {
    ShipType type = new ShipType();
    type.setName(TAG + " " + name);
    type.setP4kUuid(withGuid ? UUID.randomUUID() : null);
    return shipTypeRepository.saveAndFlush(type);
  }

  private Ship ship(@NotNull User owner, @NotNull ShipType type) {
    Ship ship = new Ship();
    ship.setName("Private name " + UUID.randomUUID());
    ship.setShipType(type);
    ship.setInsurance("LTI");
    ship.setOwner(owner);
    ship.setOrigin(ShipOrigin.PLEDGE);
    return shipRepository.saveAndFlush(ship);
  }
}
