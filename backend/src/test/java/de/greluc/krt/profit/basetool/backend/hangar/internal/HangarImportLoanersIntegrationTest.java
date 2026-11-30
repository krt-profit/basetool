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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixApplications;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixFixture;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixParser;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixRevisions;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixTextRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerTextMappings;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The hangar import's loaners end to end through {@code POST /api/v1/hangar/import/ships} against
 * Postgres (REQ-HANGAR-015, REQ-HANGAR-019, REQ-HANGAR-043): a CCU Game Fleetview upload sets aside
 * one entry per possible loaner type under CCU Game's reading of the applied matrix, the member's
 * choice imports one as an own ship, a forged or invalid choice part, the possible former loaners
 * of either condition, and the notice of every other reconcile trigger.
 *
 * <p>Runs in a rolled-back transaction, so the notices are asserted as published events.
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class HangarImportLoanersIntegrationTest {

  private static final String TAG = "ImportLoaners" + UUID.randomUUID().toString().substring(0, 8);

  /** A row of a concept ship and one of a game ship, which grants nothing under the grant rule. */
  private static final String[][] MATRIX = {{"Kraken", "Polaris, Mole"}, {"Mustang", "Arrow"}};

  private final JsonMapper json = JsonMapper.builder().build();

  @Autowired private WebApplicationContext context;
  @Autowired private LoanerMatrixParser parser;
  @Autowired private LoanerMatrixRevisions revisions;
  @Autowired private LoanerMatrixTextRepository texts;
  @Autowired private LoanerTextMappings mappings;
  @Autowired private LoanerMatrixApplications applications;
  @Autowired private HangarService hangarService;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ShipRepository shipRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationEvents events;

  private MockMvc mockMvc;
  private LoanerMatrixFixture matrix;
  private ShipType kraken;
  private ShipType mustang;
  private ShipType polaris;
  private ShipType mole;
  private ShipType arrow;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    jdbc.update("DELETE FROM loaner_matrix_text");
    jdbc.update("DELETE FROM loaner_matrix_revision");
    matrix =
        new LoanerMatrixFixture(parser, revisions, texts, mappings, applications, entityManager);
    kraken = shipType("Kraken", false);
    mustang = shipType("Mustang", true);
    polaris = shipType("Polaris", true);
    mole = shipType("Mole", true);
    arrow = shipType("Arrow", true);
  }

  @Test
  void aFleetviewUploadSetsAsideOneEntryPerPossibleLoanerType_whateverTheGrantRuleSays()
      throws Exception {
    User ada = user("ada");
    applyMatrix();
    events.clear();

    JsonNode result =
        upload(ada, fleetview("Kraken", "Polaris", "Polaris", "Mole", "Mustang", "Arrow"), null);

    assertThat(result.get("importedCount").asInt())
        .as("Kraken, one Polaris and Mustang; the possible loaners count in no figure")
        .isEqualTo(3);
    assertThat(names(result.get("possibleLoaners"), "name"))
        .containsExactly(name("Arrow"), name("Mole"), name("Polaris"));
    assertThat(result.get("possibleLoaners").get(0).get("grantedBy").get(0).asString())
        .as("the Mustang grants no Arrow, but CCU Game's reading lists it")
        .isEqualTo(name("Mustang"));
    assertThat(result.get("possibleLoaners").get(2).get("shipTypeId").asString())
        .isEqualTo(polaris.getId().toString());
    assertThat(texts(result.get("loanersAdded")))
        .as("the Kraken the import created grants its loaners in the import's reconcile")
        .containsExactly(name("Mole"), name("Polaris"));
    assertThat(result.get("formerLoaners")).as("the created Polaris is explained").isEmpty();
    assertThat(ownTypes(ada))
        .containsExactlyInAnyOrder(kraken.getId(), polaris.getId(), mustang.getId());
    assertThat(imported(ada))
        .singleElement()
        .asString()
        .endsWith("possibleLoaners=3 possibleLoanersOwned=0 formerLoaners=0 loanersAdded=2");
    assertThat(formerLoanerNotices()).as("the import lists them itself").isEmpty();
  }

  @Test
  void theChoiceImportsAPossibleLoanerAsAnOwnShip_andIgnoresEverythingOutsideTheRun()
      throws Exception {
    User ada = user("ada");
    applyMatrix();
    byte[] file = fleetview("Kraken", "Polaris", "Mustang", "Arrow");
    upload(ada, file, null);

    JsonNode result =
        upload(
            ada,
            file,
            "{\"choices\":[],\"importAsOwned\":[\""
                + arrow.getId()
                + "\",\""
                + kraken.getId()
                + "\",\""
                + UUID.randomUUID()
                + "\"]}");

    assertThat(result.get("importedCount").asInt()).as("only the chosen Arrow").isEqualTo(1);
    assertThat(result.get("duplicateCount").asInt()).isEqualTo(2);
    assertThat(names(result.get("possibleLoaners"), "name")).containsExactly(name("Polaris"));
    assertThat(ownTypes(ada))
        .containsExactlyInAnyOrder(kraken.getId(), mustang.getId(), arrow.getId());
    assertThat(imported(ada))
        .hasSize(2)
        .anySatisfy(details ->
            assertThat(details)
                .contains("created=1 ")
                .contains("possibleLoaners=1 possibleLoanersOwned=1 "));
  }

  @Test
  void anInvalidChoicePartIsABadRequest() throws Exception {
    User ada = user("ada");
    byte[] file = fleetview("Mustang");

    mockMvc
        .perform(request(ada, file, "{\"choices\":[],\"importAsOwned\":[\"no uuid\"]}"))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(request(ada, file, "{\"choices\":[],\"importAsOwned\":[null]}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void aFleetviewUploadListsTheImportLockedShipsWithoutAPledgeIdItLeavesUnexplained()
      throws Exception {
    User ada = user("ada");
    ship(ada, kraken, true, null);
    Ship former = ship(ada, polaris, true, null);
    ship(ada, polaris, false, null);
    ship(ada, polaris, true, "4711");
    ship(ada, mustang, true, null);
    applyMatrix();
    events.clear();

    JsonNode result = upload(ada, fleetview("Kraken", "Polaris", "Mustang"), null);

    assertThat(result.get("formerLoaners"))
        .as(
            "neither the Polaris added by hand, nor the one with a pledge id, nor the matched"
                + " Mustang")
        .singleElement()
        .satisfies(ship -> {
          assertThat(ship.get("id").asString()).isEqualTo(former.getId().toString());
          assertThat(ship.get("shipType").get("name").asString()).isEqualTo(name("Polaris"));
        });
    assertThat(texts(result.get("loanersAdded"))).as("held since the revision").isEmpty();
    assertThat(result.get("importedCount").asInt()).isZero();
  }

  @Test
  void anyFormatListsTheImportLockedShipsOfALoanerTypeItsReconcileAdded() throws Exception {
    User ada = user("ada");
    Ship former = ship(ada, polaris, true, null);
    applyMatrix();
    events.clear();

    JsonNode result =
        upload(
            ada,
            ("[{\"matrix\":\"" + name("Kraken") + "\",\"name\":\"kraken\",\"insurance\":\"LTI\"}]")
                .getBytes(StandardCharsets.UTF_8),
            null);

    assertThat(result.get("possibleLoaners")).as("the Hangar Extension lists no loaners").isEmpty();
    assertThat(texts(result.get("loanersAdded"))).containsExactly(name("Mole"), name("Polaris"));
    assertThat(names(result.get("formerLoaners"), "id")).containsExactly(former.getId().toString());
    assertThat(formerLoanerNotices()).isEmpty();
  }

  @Test
  void aMembersOwnAddOfAConceptShipTellsThemOfThePossibleFormerLoanersOnce() {
    User ada = user("ada");
    ship(ada, polaris, true, null);
    ship(ada, mole, false, null);
    applyMatrix();
    events.clear();

    hangarService.addShip(
        ada.getId(),
        new ShipRequestDto(
            null, kraken.getId(), "LTI", null, false, null, null, ShipOrigin.PLEDGE));

    assertThat(formerLoanerNotices())
        .as("the Mole added by hand is no candidate")
        .singleElement()
        .satisfies(notice -> {
          assertThat(notice.contextRecipientUserId()).isEqualTo(ada.getId());
          assertThat(notice.renderParams()).containsEntry("loanerTypes", name("Polaris"));
        });
  }

  @Test
  void theFirstRevisionTellsAMemberOfThePossibleFormerLoaners_besideTheCatalogueNotice() {
    User ada = user("ada");
    ship(ada, kraken, true, null);
    ship(ada, polaris, true, null);
    ship(ada, mole, true, null);
    events.clear();

    applyMatrix();

    assertThat(formerLoanerNotices())
        .singleElement()
        .satisfies(notice ->
            assertThat(notice.renderParams())
                .containsEntry("loanerTypes", name("Mole") + ", " + name("Polaris")));
    assertThat(notices(NotificationEventType.HANGAR_CHANGED_BY_CATALOGUE)).hasSize(1);
  }

  @Test
  void aReconcileThatAddsNoLoanerOfACandidatesTypeTellsNothing() {
    User ada = user("ada");
    ship(ada, arrow, true, null);
    applyMatrix();
    events.clear();

    hangarService.addShip(
        ada.getId(),
        new ShipRequestDto(
            null, kraken.getId(), "LTI", null, false, null, null, ShipOrigin.PLEDGE));

    assertThat(formerLoanerNotices()).as("the Kraken grants no Arrow").isEmpty();
  }

  /** Keeps the matrix revision and resolves every text of it, so it applies. */
  private void applyMatrix() {
    matrix.keep(MATRIX);
    matrix.mapShip("Kraken", kraken);
    matrix.mapShip("Mustang", mustang);
    matrix.mapLoaner("Polaris", polaris);
    matrix.mapLoaner("Mole", mole);
    matrix.mapLoaner("Arrow", arrow);
  }

  private JsonNode upload(@NotNull User member, byte[] file, @Nullable String choices)
      throws Exception {
    String body =
        mockMvc
            .perform(request(member, file, choices))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return json.readTree(body);
  }

  private static MockMultipartHttpServletRequestBuilder request(
      @NotNull User member, byte[] file, @Nullable String choices) {
    MockMultipartHttpServletRequestBuilder request =
        multipart("/api/v1/hangar/import/ships")
            .file(new MockMultipartFile("file", "fleetview.json", "application/json", file));
    if (choices != null) {
      request.file(
          new MockMultipartFile(
              "choices", "", "application/json", choices.getBytes(StandardCharsets.UTF_8)));
    }
    request.with(jwt().jwt(builder -> builder.subject(member.getId().toString())));
    return request;
  }

  private static byte[] fleetview(@NotNull String... ships) {
    List<String> entries = new ArrayList<>();
    for (String ship : ships) {
      entries.add("{\"name\":\"" + name(ship) + "\",\"shipname\":\"\",\"type\":\"ship\"}");
    }
    return ("[" + String.join(",", entries) + "]").getBytes(StandardCharsets.UTF_8);
  }

  private static String name(@NotNull String ship) {
    return TAG + " " + ship;
  }

  private static List<String> names(@NotNull JsonNode list, @NotNull String field) {
    List<String> names = new ArrayList<>();
    list.forEach(item -> names.add(item.get(field).asString()));
    return names;
  }

  private static List<String> texts(@NotNull JsonNode list) {
    List<String> texts = new ArrayList<>();
    list.forEach(item -> texts.add(item.asString()));
    return texts;
  }

  private List<UUID> ownTypes(@NotNull User member) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT ship_type_id FROM ship WHERE owner_id = ? AND origin <> 'LOANER'",
        UUID.class,
        member.getId());
  }

  private List<String> imported(@NotNull User member) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT details FROM audit_event WHERE event_type = 'HANGAR_IMPORTED'"
            + " AND target_user_id = ? ORDER BY occurred_at",
        String.class,
        member.getId());
  }

  private List<NoticeEvent> formerLoanerNotices() {
    return notices(NotificationEventType.HANGAR_POSSIBLE_FORMER_LOANERS);
  }

  private List<NoticeEvent> notices(@NotNull NotificationEventType type) {
    return events.stream(NoticeEvent.class).filter(event -> event.eventType() == type).toList();
  }

  private User user(@NotNull String name) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(TAG + "-" + name + "-" + UUID.randomUUID());
    return userRepository.saveAndFlush(user);
  }

  private ShipType shipType(@NotNull String ship, boolean withGuid) {
    ShipType type = new ShipType();
    type.setName(name(ship));
    type.setP4kUuid(withGuid ? UUID.randomUUID() : null);
    return shipTypeRepository.saveAndFlush(type);
  }

  /**
   * Stores an own ship of a member.
   *
   * @param owner the member
   * @param type its type
   * @param importLocked whether an import locked it to Pledge
   * @param pledgeId its pledge id, or {@code null}
   * @return the ship
   */
  private Ship ship(
      @NotNull User owner,
      @NotNull ShipType type,
      boolean importLocked,
      @Nullable String pledgeId) {
    Ship ship = new Ship();
    ship.setShipType(type);
    ship.setInsurance("0");
    ship.setOwner(owner);
    ship.setOrigin(ShipOrigin.PLEDGE);
    ship.setOriginLocked(importLocked);
    ship.setPledgeId(pledgeId);
    return shipRepository.saveAndFlush(ship);
  }
}
