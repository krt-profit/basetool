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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixFixture;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixTextRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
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
  @Autowired private LoanerMatrixTextRepository texts;
  @Autowired private HangarService hangarService;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationEvents events;

  private MockMvc mockMvc;
  private LoanerMatrixFixture matrix;
  private HangarFixtures seed;
  private ShipType kraken;
  private ShipType mustang;
  private ShipType polaris;
  private ShipType mole;
  private ShipType arrow;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    matrix = LoanerMatrixFixture.reset(context);
    seed = HangarFixtures.of(context).withTag(TAG);
    kraken = seed.shipType("Kraken", false);
    mustang = seed.shipType("Mustang", true);
    polaris = seed.shipType("Polaris", true);
    mole = seed.shipType("Mole", true);
    arrow = seed.shipType("Arrow", true);
  }

  @Test
  void aFleetviewUploadSetsAsideOneEntryPerPossibleLoanerType_whateverTheGrantRuleSays()
      throws Exception {
    User ada = seed.user("ada");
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
    User ada = seed.user("ada");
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
    User ada = seed.user("ada");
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
    User ada = seed.user("ada");
    seed.ship(ada, kraken, imported(true, null));
    Ship former = seed.ship(ada, polaris, imported(true, null));
    seed.ship(ada, polaris, imported(false, null));
    seed.ship(ada, polaris, imported(true, "4711"));
    seed.ship(ada, mustang, imported(true, null));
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
    User ada = seed.user("ada");
    Ship former = seed.ship(ada, polaris, imported(true, null));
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
    User ada = seed.user("ada");
    seed.ship(ada, polaris, imported(true, null));
    seed.ship(ada, mole, imported(false, null));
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
    User ada = seed.user("ada");
    seed.ship(ada, kraken, imported(true, null));
    seed.ship(ada, polaris, imported(true, null));
    seed.ship(ada, mole, imported(true, null));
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
    User ada = seed.user("ada");
    seed.ship(ada, arrow, imported(true, null));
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
    matrix.apply(
        MATRIX,
        Map.of(
            "Kraken", List.of(kraken),
            "Mustang", List.of(mustang),
            "Polaris", List.of(polaris),
            "Mole", List.of(mole),
            "Arrow", List.of(arrow)));
  }

  /**
   * Gives a seeded own ship no name, the insurance {@code "0"}, an import lock and a pledge id.
   *
   * @param importLocked whether an import locked it to Pledge
   * @param pledgeId its pledge id, or {@code null}
   * @return the details the fixture sets on the ship
   */
  private static Consumer<Ship> imported(boolean importLocked, @Nullable String pledgeId) {
    return ship -> {
      ship.setName(null);
      ship.setInsurance("0");
      ship.setOriginLocked(importLocked);
      ship.setPledgeId(pledgeId);
    };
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
}
