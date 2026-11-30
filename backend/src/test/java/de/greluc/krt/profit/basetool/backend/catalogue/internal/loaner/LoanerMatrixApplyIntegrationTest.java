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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrants;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PossibleLoanerTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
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
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * Applying kept revisions of the loaner matrix, end to end against Postgres (REQ-HANGAR-031…033,
 * REQ-P4K-081): a revision applies as a whole, automatically and as the system, once its last text
 * is resolved; one that drops more than half of the applied revision's rows waits for an
 * administrator; the revision in force is read through the current mappings, marks the types
 * without a P4K GUID it lists as granting loaners, and its moved marks tell each member once.
 *
 * <p>Runs in a rolled-back transaction, so the notices are asserted as published events.
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class LoanerMatrixApplyIntegrationTest {

  private static final String BASE = "/api/v1/catalog/admin/loaner-matrix";

  private static final String TAG = "Apply" + UUID.randomUUID().toString().substring(0, 8);

  /** The rows of the first revision: two rows of concept ships and one of a game ship. */
  private static final String[][] FIRST = {
    {"Kraken", "Polaris, Mole"}, {"Hull D, E", "Hull C"}, {"Mustang", "Arrow"}
  };

  @Autowired private WebApplicationContext context;
  @Autowired private LoanerMatrixParser parser;
  @Autowired private LoanerMatrixRevisions revisions;
  @Autowired private LoanerMatrixTextRepository texts;
  @Autowired private LoanerMatrixOverviewService overviews;
  @Autowired private LoanerTextMappings mappings;
  @Autowired private LoanerGrants grants;
  @Autowired private PossibleLoanerTypes possibleLoanerTypes;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ShipRepository shipRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationEvents events;

  private MockMvc mockMvc;
  private User admin;
  private ShipType kraken;
  private ShipType hullD;
  private ShipType hullE;
  private ShipType mustang;
  private ShipType polaris;
  private ShipType mole;
  private ShipType hullC;
  private ShipType arrow;

  @BeforeEach
  void setUp() {
    jdbc.update("DELETE FROM loaner_matrix_text");
    jdbc.update("DELETE FROM loaner_matrix_revision");
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    admin = user("apply-admin");
    kraken = shipType("Kraken", false);
    hullD = shipType("Hull D", false);
    hullE = shipType("Hull E", false);
    mustang = shipType("Mustang", true);
    polaris = shipType("Polaris", true);
    mole = shipType("Mole", true);
    hullC = shipType("Hull C", true);
    arrow = shipType("Arrow", true);
  }

  @Test
  void aRevisionWaitsWhileATextIsOpen_andAppliesAsTheSystemOnceTheLastIsResolved()
      throws Exception {
    keep(FIRST);

    assertThat(applications()).isEmpty();
    LoanerMatrixWaitingDto waiting = overviews.waiting();
    assertThat(waiting).isNotNull();
    assertThat(waiting.reason()).isEqualTo(LoanerWaitingReason.OPEN_TEXTS);
    assertThat(waiting.openTexts()).isEqualTo(7);
    assertThat(waiting.inForce()).isNull();
    assertThat(notices(NotificationEventType.LOANER_MATRIX_REVISION_WAITING))
        .singleElement()
        .satisfies(notice -> {
          assertThat(notice.renderParams())
              .containsEntry("reasonCode", "OPEN_TEXTS")
              .containsEntry("open", "7");
          assertThat(notice.actorSub()).isNull();
        });

    map(LoanerTextKind.SHIP, "Kraken", kraken);
    map(LoanerTextKind.SHIP, "Hull D, E", hullD, hullE);
    map(LoanerTextKind.SHIP, "Mustang", mustang);
    map(LoanerTextKind.LOANER, "Polaris", polaris);
    map(LoanerTextKind.LOANER, "Mole", mole);
    map(LoanerTextKind.LOANER, "Hull C", hullC);
    assertThat(applications()).as("one text is still open").isEmpty();
    assertThat(typeStatus(kraken)).isEqualTo(ShipTypeStatus.NOT_IN_GAME);
    assertThat(notices(NotificationEventType.LOANER_MATRIX_REVISION_WAITING))
        .as("a revision that keeps waiting for confirmations tells nobody again")
        .hasSize(1);

    map(LoanerTextKind.LOANER, "Arrow", arrow);

    assertThat(applications()).containsExactly("AUTOMATIC");
    assertThat(overviews.waiting()).isNull();
    assertThat(typeStatus(kraken)).isEqualTo(ShipTypeStatus.CONCEPT_SHIP);
    assertThat(typeStatus(hullD)).isEqualTo(ShipTypeStatus.CONCEPT_SHIP);
    assertThat(typeStatus(hullE)).isEqualTo(ShipTypeStatus.CONCEPT_SHIP);
    assertThat(typeStatus(mustang))
        .as("the GUID guard keeps a game ship the matrix lists flight ready")
        .isEqualTo(ShipTypeStatus.FLIGHT_READY);
    assertThat(matrixGrants(mustang)).isTrue();
    assertThat(auditOf("CATALOGUE_LOANER_REVISION_APPLIED"))
        .singleElement()
        .satisfies(row -> {
          assertThat(row.get("actor_user_id")).as("an automatic apply is the system's").isNull();
          assertThat(row.get("details").toString())
              .isEqualTo(
                  "mode=AUTOMATIC rows=3 added=3 dropped=0 members=0 loanersAdded=0"
                      + " loanersRemoved=0");
        });
    assertThat(auditOf("CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED"))
        .hasSize(3)
        .allSatisfy(row -> {
          assertThat(row.get("actor_user_id")).isNull();
          assertThat(row.get("details").toString())
              .startsWith("cause=MATRIX from=NOT_IN_GAME to=CONCEPT_SHIP");
        });
    assertThat(notices(NotificationEventType.LOANER_MATRIX_REVISION_APPLIED)).hasSize(1);
  }

  @Test
  void oneRevisionMarkingTwoTypesOfAMemberTellsThatMemberOnce() throws Exception {
    User ada = user("apply-ada");
    User bob = user("apply-bob");
    Ship adasKraken = ship(ada, kraken, ShipOrigin.IN_GAME);
    ship(ada, hullD, ShipOrigin.PLEDGE);
    ship(bob, hullE, ShipOrigin.UNKNOWN);
    keep(FIRST);

    resolveFirst();

    List<NoticeEvent> told = notices(NotificationEventType.HANGAR_CHANGED_BY_CATALOGUE);
    assertThat(told)
        .extracting(NoticeEvent::contextRecipientUserId)
        .containsExactlyInAnyOrder(ada.getId(), bob.getId());
    assertThat(told)
        .filteredOn(notice -> ada.getId().equals(notice.contextRecipientUserId()))
        .singleElement()
        .satisfies(notice ->
            assertThat(notice.renderParams())
                .containsEntry("markCode", "CONCEPT_SHIP_LOANERS_ADDED")
                .containsEntry("conceptShips", hullD.getName() + ", " + kraken.getName())
                .containsEntry(
                    "loanersAdded",
                    hullC.getName() + ", " + mole.getName() + ", " + polaris.getName()));
    assertThat(origin(adasKraken)).isEqualTo(ShipOrigin.PLEDGE);
  }

  @Test
  void aRevisionWithinTheThresholdAppliesAtOnceWhenItsTextsAreKnown() throws Exception {
    keep(FIRST);
    resolveFirst();

    keep(new String[][] {{"Kraken", "Polaris, Mole"}, {"Hull D, E", "Hull C"}});

    assertThat(applications()).containsExactly("AUTOMATIC", "AUTOMATIC");
    assertThat(matrixGrants(mustang)).as("the dropped row no longer marks").isFalse();
    assertThat(typeStatus(kraken)).isEqualTo(ShipTypeStatus.CONCEPT_SHIP);
  }

  @Test
  void aRevisionDroppingMoreThanHalfTheRowsWaitsForAnAdministrator_whoAppliesIt() throws Exception {
    keep(FIRST);
    resolveFirst();
    UUID first = newestRevision();
    events.clear();

    keep(new String[][] {{"Kraken", "Polaris, Mole"}});
    UUID second = newestRevision();

    assertThat(applications()).containsExactly("AUTOMATIC");
    LoanerMatrixWaitingDto waiting = overviews.waiting();
    assertThat(waiting).isNotNull();
    assertThat(waiting.reason()).isEqualTo(LoanerWaitingReason.ROW_THRESHOLD);
    assertThat(waiting.openTexts()).isZero();
    assertThat(Objects.requireNonNull(waiting.inForce()).id()).isEqualTo(first);
    assertThat(typeStatus(hullD))
        .as("the revision in force holds")
        .isEqualTo(ShipTypeStatus.CONCEPT_SHIP);
    assertThat(notices(NotificationEventType.LOANER_MATRIX_REVISION_WAITING))
        .singleElement()
        .satisfies(notice ->
            assertThat(notice.renderParams()).containsEntry("reasonCode", "ROW_THRESHOLD"));
    LoanerMatrixOverviewDto overview = overviews.overview();
    assertThat(Objects.requireNonNull(overview.pending()).dropped())
        .extracting(LoanerMatrixRowText::shipText)
        .containsExactly("Hull D, E", "Mustang");
    assertThat(states(overview))
        .containsEntry(second, LoanerRevisionState.WAITING)
        .containsEntry(first, LoanerRevisionState.APPLIED);

    perform(post(BASE + "/revisions/{id}/apply", second), status().isOk());

    assertThat(applications()).containsExactly("AUTOMATIC", "PAST_THRESHOLD");
    assertThat(typeStatus(hullD)).isEqualTo(ShipTypeStatus.NOT_IN_GAME);
    assertThat(typeStatus(kraken)).isEqualTo(ShipTypeStatus.CONCEPT_SHIP);
    assertThat(auditOf("CATALOGUE_LOANER_REVISION_APPLIED"))
        .filteredOn(row -> row.get("subject_id").equals(second))
        .singleElement()
        .satisfies(row -> {
          assertThat(row.get("actor_user_id")).isEqualTo(admin.getId());
          assertThat(row.get("details").toString())
              .isEqualTo(
                  "mode=PAST_THRESHOLD rows=1 added=0 dropped=2 previous="
                      + first
                      + " members=0 loanersAdded=0 loanersRemoved=0");
        });
    assertThat(notices(NotificationEventType.LOANER_MATRIX_REVISION_APPLIED)).hasSize(1);
    assertThat(states(overviews.overview()))
        .containsEntry(second, LoanerRevisionState.APPLIED)
        .containsEntry(first, LoanerRevisionState.PREVIOUSLY_APPLIED);

    perform(post(BASE + "/revisions/{id}/apply", second), status().isConflict());
  }

  @Test
  void aRevisionWaitingForConfirmationsCannotBeAppliedByHand() throws Exception {
    keep(FIRST);

    perform(post(BASE + "/revisions/{id}/apply", newestRevision()), status().isConflict());

    assertThat(applications()).isEmpty();
  }

  @Test
  void aMappingEditOfTheRevisionInForceTakesEffectAtOnce_underTheAdministrator() throws Exception {
    keep(FIRST);
    resolveFirst();

    map(LoanerTextKind.SHIP, "Hull D, E", hullD);

    assertThat(typeStatus(hullE)).isEqualTo(ShipTypeStatus.NOT_IN_GAME);
    assertThat(typeStatus(hullD)).isEqualTo(ShipTypeStatus.CONCEPT_SHIP);
    assertThat(auditOf("CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED"))
        .filteredOn(row -> row.get("subject_id").equals(hullE.getId()))
        .last()
        .satisfies(row -> {
          assertThat(row.get("actor_user_id")).isEqualTo(admin.getId());
          assertThat(row.get("details").toString())
              .startsWith("cause=MATRIX from=CONCEPT_SHIP to=NOT_IN_GAME");
        });
  }

  @Test
  void theGrantsFollowTheGrantRule_andThePossibleLoanersEveryResolvedPair() throws Exception {
    assertThat(grants.grantedBy(List.of(kraken.getId()))).as("before the first revision").isEmpty();
    keep(FIRST);
    map(LoanerTextKind.SHIP, "Kraken", kraken);
    map(LoanerTextKind.SHIP, "Hull D, E", hullD, hullE);
    map(LoanerTextKind.SHIP, "Mustang", mustang);
    map(LoanerTextKind.LOANER, "Polaris", polaris);
    ignore(LoanerTextKind.LOANER, "Mole");
    map(LoanerTextKind.LOANER, "Hull C", hullC);
    map(LoanerTextKind.LOANER, "Arrow", arrow);
    forceConcept(hullC);

    assertThat(grants.grantedBy(List.of(kraken.getId(), hullD.getId(), mustang.getId())))
        .as("an ignored text, a resting mapping and a game ship's row grant nothing")
        .containsExactly(pair(kraken, polaris));
    assertThat(possibleLoanerTypes.possibleLoaners())
        .containsExactlyInAnyOrder(
            pair(kraken, polaris), pair(hullD, hullC), pair(hullE, hullC), pair(mustang, arrow));
    assertThat(possibleLoanerTypes.possibleLoaners(List.of(mustang.getId())))
        .containsExactly(pair(mustang, arrow));
  }

  @Test
  void aConfirmationBySelectionRecordsEachTextWithItsOwnLoanerTotals() throws Exception {
    User ada = user("selection-ada");
    ship(ada, kraken, ShipOrigin.PLEDGE);
    keep(new String[][] {{kraken.getName(), polaris.getName()}});
    map(LoanerTextKind.SHIP, kraken.getName(), kraken);
    map(LoanerTextKind.LOANER, polaris.getName(), polaris);
    jdbc.update(
        "UPDATE loaner_matrix_text SET resolution = 'OPEN' WHERE kind = 'LOANER' AND text = ?",
        polaris.getName());
    LoanerMatrixText inForce = text(LoanerTextKind.LOANER, polaris.getName());
    LoanerMatrixText elsewhere =
        texts.saveAndFlush(LoanerMatrixText.open(LoanerTextKind.LOANER, mole.getName()));

    mappings.confirmSelected(
        List.of(
            new LoanerTextChoice(inForce.getId(), inForce.getVersion(), List.of(arrow.getId())),
            new LoanerTextChoice(
                elsewhere.getId(), elsewhere.getVersion(), List.of(mole.getId()))));
    entityManager.flush();

    assertThat(auditOf("CATALOGUE_LOANER_TEXT_CONFIRMED"))
        .filteredOn(row -> row.get("subject_id").equals(inForce.getId()))
        .last()
        .satisfies(row ->
            assertThat(row.get("details"))
                .isEqualTo(
                    "kind=LOANER to="
                        + arrow.getId()
                        + " members=1 loanersAdded=1 loanersRemoved=1"));
    assertThat(auditOf("CATALOGUE_LOANER_TEXT_CONFIRMED"))
        .filteredOn(row -> row.get("subject_id").equals(elsewhere.getId()))
        .singleElement()
        .satisfies(row ->
            assertThat(row.get("details"))
                .isEqualTo(
                    "kind=LOANER to="
                        + mole.getId()
                        + " members=0 loanersAdded=0 loanersRemoved=0"));
  }

  @Test
  void aReadListsEveryConceptOverrideThatContradictsTheMatrix() throws Exception {
    keep(FIRST);
    resolveFirst();
    assertThat(
            shipTypeRepository.changeConceptOverrideIfVersionMatches(
                kraken.getId(), ConceptOverride.FLIGHT_READY, 0L))
        .isEqualTo(1);

    UUID run = keep(FIRST);

    assertThat(
            jdbc.queryForList(
                "SELECT external_name, detail FROM external_sync_report WHERE run_id = ?"
                    + " AND event_type = 'CONCEPT_OVERRIDE_CONTRADICTED'",
                run))
        .singleElement()
        .satisfies(row -> {
          assertThat(row.get("external_name")).isEqualTo(kraken.getName());
          assertThat(row.get("detail")).isEqualTo("override=FLIGHT_READY;sources=CONCEPT_SHIP");
        });
  }

  /** Resolves every text of the first revision, the Arrow last. */
  private void resolveFirst() throws Exception {
    map(LoanerTextKind.SHIP, "Kraken", kraken);
    map(LoanerTextKind.SHIP, "Hull D, E", hullD, hullE);
    map(LoanerTextKind.SHIP, "Mustang", mustang);
    map(LoanerTextKind.LOANER, "Polaris", polaris);
    map(LoanerTextKind.LOANER, "Mole", mole);
    map(LoanerTextKind.LOANER, "Hull C", hullC);
    map(LoanerTextKind.LOANER, "Arrow", arrow);
  }

  /**
   * Keeps a revision read now, as the read does.
   *
   * @param rows the table's rows, each a ship text and its loaner cell
   * @return the read's attempt id the report rows carry
   */
  private UUID keep(@NotNull String[][] rows) {
    String body =
        "<p><strong>Last Updated: </strong>"
            + Arrays.stream(rows).map(row -> row[0]).collect(Collectors.joining(" "))
            + "</p><table><thead><tr><th>YOUR SHIP</th><th>OUR LOANER(S)</th></tr></thead><tbody>"
            + Arrays.stream(rows)
                .map(row -> "<tr><td>" + row[0] + "</td><td>" + row[1] + "</td></tr>")
                .collect(Collectors.joining())
            + "</tbody></table>";
    LoanerMatrixParse.Parsed parsed = (LoanerMatrixParse.Parsed) parser.parse(body);
    UUID run = UUID.randomUUID();
    Instant now = Instant.now();
    revisions.keep(
        new LoanerArticleResponse.Fetched("W/\"" + run + "\"", now, body), parsed, now, run);
    entityManager.flush();
    entityManager.clear();
    return run;
  }

  /**
   * Maps a text to ship types as the test's admin.
   *
   * @param kind the text's kind
   * @param text the text as the article writes it
   * @param types the ship types
   * @throws Exception when the request fails
   */
  private void map(@NotNull LoanerTextKind kind, @NotNull String text, ShipType... types)
      throws Exception {
    LoanerMatrixText stored = text(kind, text);
    String ids =
        Arrays.stream(types)
            .map(type -> "\"" + type.getId() + "\"")
            .collect(Collectors.joining(","));
    perform(
        put(BASE + "/texts/{id}/mapping", stored.getId())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"version\":" + stored.getVersion() + ",\"shipTypeIds\":[" + ids + "]}"),
        status().isOk());
  }

  /**
   * Sets a text to ignore as the test's admin.
   *
   * @param kind the text's kind
   * @param text the text as the article writes it
   * @throws Exception when the request fails
   */
  private void ignore(@NotNull LoanerTextKind kind, @NotNull String text) throws Exception {
    LoanerMatrixText stored = text(kind, text);
    perform(
        post(BASE + "/texts/{id}/ignore", stored.getId())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"version\":" + stored.getVersion() + "}"),
        status().isOk());
  }

  private void perform(
      @NotNull MockHttpServletRequestBuilder request, @NotNull ResultMatcher expected)
      throws Exception {
    mockMvc.perform(request.with(asAdmin())).andExpect(expected);
    entityManager.flush();
    entityManager.clear();
  }

  private RequestPostProcessor asAdmin() {
    return jwt()
        .jwt(builder -> builder.subject(admin.getId().toString()))
        .authorities(
            new SimpleGrantedAuthority("ROLE_KRT_MEMBER"),
            new SimpleGrantedAuthority("ROLE_ADMIN"));
  }

  private LoanerMatrixText text(@NotNull LoanerTextKind kind, @NotNull String text) {
    return texts.findByKindAndTextIn(kind, List.of(text)).getFirst();
  }

  /**
   * Forces a type to be a concept ship without its consequences, so a mapping to it rests.
   *
   * @param type the ship type
   */
  private void forceConcept(@NotNull ShipType type) {
    shipTypeRepository.changeConceptOverrideIfVersionMatches(
        type.getId(), ConceptOverride.CONCEPT_SHIP, 0L);
  }

  private ShipTypeStatus typeStatus(@NotNull ShipType type) {
    entityManager.flush();
    entityManager.clear();
    return ConceptShips.typeStatus(shipTypeRepository.findById(type.getId()).orElseThrow());
  }

  private boolean matrixGrants(@NotNull ShipType type) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT loaner_matrix_grants FROM ship_type WHERE id = ?",
            Boolean.class,
            type.getId()));
  }

  private List<String> applications() {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT mode FROM loaner_matrix_application ORDER BY applied_at", String.class);
  }

  private UUID newestRevision() {
    return jdbc.queryForObject(
        "SELECT id FROM loaner_matrix_revision ORDER BY first_read_at DESC LIMIT 1", UUID.class);
  }

  private List<Map<String, Object>> auditOf(@NotNull String type) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT subject_id, actor_user_id, details FROM audit_event WHERE event_type = ?"
            + " AND (subject_id IN (SELECT id FROM loaner_matrix_revision)"
            + " OR subject_label LIKE ?) ORDER BY occurred_at",
        type,
        TAG + "%");
  }

  private Map<UUID, LoanerRevisionState> states(@NotNull LoanerMatrixOverviewDto overview) {
    return overview.revisions().stream()
        .filter(entry -> entry.state() != null)
        .collect(
            Collectors.toMap(
                entry -> entry.revision().id(), entry -> Objects.requireNonNull(entry.state())));
  }

  private ShipOrigin origin(@NotNull Ship ship) {
    entityManager.flush();
    return ShipOrigin.valueOf(
        jdbc.queryForObject("SELECT origin FROM ship WHERE id = ?", String.class, ship.getId()));
  }

  private List<NoticeEvent> notices(@NotNull NotificationEventType type) {
    return events.stream(NoticeEvent.class).filter(event -> event.eventType() == type).toList();
  }

  private static LoanerPair pair(@NotNull ShipType ship, @NotNull ShipType loaner) {
    return new LoanerPair(ship.getId(), loaner.getId());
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

  private Ship ship(@NotNull User owner, @NotNull ShipType type, @NotNull ShipOrigin origin) {
    Ship ship = new Ship();
    ship.setName("Private name " + UUID.randomUUID());
    ship.setShipType(type);
    ship.setInsurance("LTI");
    ship.setOwner(owner);
    ship.setOrigin(origin);
    return shipRepository.saveAndFlush(ship);
  }
}
