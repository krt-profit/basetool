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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeLoadoutStage.LOADOUTS;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeLoadoutStage.NOSE;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeLoadoutStage.TAIL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.exchange.ExchangePublishedSchemas;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ConnectedAppMassChangeRequestDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCapability;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeMassChangeService;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.livesync.api.LivesyncMetricNames;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/**
 * A client's changes of the member's loadouts, relayed from the ingest gateway (REQ-LXCH-006,
 * REQ-LXCH-011). Writes commit.
 */
@SpringBootTest
class ExchangeLoadoutWriteControllerTest {

  private static final String CHANGES = LOADOUTS + "/changes";
  private static final String RESULT_SCHEMA = "change-result.schema.json";
  private static final String FIRST = "$.results[0]";

  @Autowired private WebApplicationContext context;
  @Autowired private LoadoutCommands commands;
  @Autowired private ExchangeMassChangeService massChangeService;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private MeterRegistry meterRegistry;
  @Autowired private TransactionTemplate transactions;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private MockMvc mockMvc;
  private ExchangeLoadoutStage stage;
  private UUID member;
  private UUID other;
  private UUID ship;
  private UUID escort;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    HangarFixtures seed =
        HangarFixtures.of(context).withTag("Lw" + UUID.randomUUID()).withCommitted(committed);
    member = seed.member("loadout-writer").getId();
    other = seed.member("loadout-bystander").getId();
    stage = new ExchangeLoadoutStage(context, committed);
    ship = stage.ship(member, false);
    escort = loadout(member, ship, "Escort");
  }

  @AfterEach
  void restoreExchangeSwitch() {
    stage.close();
  }

  @Test
  void aCreate_storesTheSlots_theLinkAndNoActiveMark() throws Exception {
    applied(
        """
        {"op":"create","externalId":"ext-1","shipId":"%s","name":"Dogfight",
         "erkulUrl":"https://www.erkul.games/loadout/abc","paint":{"itemBt":"%s"},
         "slots":[{"slot":"nose","itemBt":"%s","acquisition":"PLEDGE"},{"slot":"tail"}],
         "assignments":[{"slot":"nose","assignment":"OWN_GROUP"}]}
        """
            .formatted(ship, stage.paint, stage.gun));

    UUID created = linkedTo("ext-1");
    assertThat(row(created))
        .containsEntry("ship_id", ship)
        .containsEntry("name", "Dogfight")
        .containsEntry("erkul_url", "https://www.erkul.games/loadout/abc")
        .containsEntry("paint_item_id", stage.paint);
    assertThat(slots(created)).containsExactly(NOSE + "=" + stage.gun, TAIL + "=null");
    assertThat(count("ship_loadout_weapon_assignment WHERE loadout_id = ?", created)).isOne();
    assertThat(count("ship_active_loadout WHERE loadout_id IS NOT NULL AND ship_id = ?", ship))
        .isZero();
  }

  @Test
  void aCreateOnLoaner_needsTheLoanerId() throws Exception {
    UUID loaner = stage.ship(member, true);

    refused(create("a", "shipId", loaner, "Loaned"), "rejected", "IS_LOANER");
    refused(create("b", "loanerId", ship, "Owned"), "rejected", "IS_SHIP");
    applied(create("c", "loanerId", loaner, "Loaned"));

    assertThat(row(linkedTo("c"))).containsEntry("ship_id", loaner);
  }

  @Test
  void aCreateOnForeignOrUnknownShip_isUnmatched() throws Exception {
    refused(create("a", "shipId", stage.ship(other, false), "Foreign"), "unmatched", "UNMATCHED");
    refused(create("b", "shipId", UUID.randomUUID(), "Nowhere"), "unmatched", "UNMATCHED");
    refused(
        "{\"op\":\"create\",\"externalId\":\"c\",\"shipId\":\"no-id\",\"name\":\"X\"}",
        "unmatched",
        "UNMATCHED");
  }

  @Test
  void aTakenName_namesTheOtherLoadout() throws Exception {
    refused(create("a", "shipId", ship, "ESCORT"), "rejected", "NAME_TAKEN")
        .andExpect(jsonPath(FIRST + ".id").value(escort.toString()));
    UUID second = loadout(member, ship, "Second");
    refused(
            "{\"op\":\"update\",\"loadoutId\":\"%s\",\"version\":0,\"name\":\"escort\"}"
                .formatted(second),
            "rejected",
            "NAME_TAKEN")
        .andExpect(jsonPath(FIRST + ".id").value(escort.toString()));
  }

  @Test
  void aCreateWithoutUsableName_orOverTheLimit_isRefused() throws Exception {
    refused(
        "{\"op\":\"create\",\"externalId\":\"a\",\"shipId\":\"%s\"}".formatted(ship),
        "rejected",
        "NAME_NOT_ALLOWED");
    refused(create("a", "shipId", ship, "x".repeat(61)), "rejected", "NAME_NOT_ALLOWED");
    IntStream.range(1, 10).forEach(number -> loadout(member, ship, "Spare " + number));
    refused(create("a", "shipId", ship, "Eleventh"), "rejected", "LOADOUT_LIMIT");
  }

  @Test
  void aForeignLink_isRefused() throws Exception {
    refused(
        """
        {"op":"update","loadoutId":"%s","version":0,"erkulUrl":"https://example.com/x"}
        """
            .formatted(escort),
        "rejected",
        "LINK_NOT_ALLOWED");
  }

  @Test
  void aSecondCreateUnderTheSameExternalId_isConflict() throws Exception {
    send(create("a", "shipId", ship, "One") + "," + create("a", "shipId", ship, "Two"), false)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(1))
        .andExpect(jsonPath(FIRST + ".index").value(1))
        .andExpect(jsonPath(FIRST + ".reason").value("VERSION_CONFLICT"));
    assertThat(names()).containsExactlyInAnyOrder("Escort", "One");
  }

  @Test
  void aSetSentAgainAfterItsAnswerWasLost_writesNothingTwice() throws Exception {
    UUID gone = loadout(member, ship, "Gone");
    String set =
        String.join(
            ",",
            create("a", "shipId", ship, "One"),
            slots(0, "\"slots\":[{\"slot\":\"nose\",\"itemBt\":\"" + stage.gun + "\"}]"),
            activate("\"" + escort + "\"", 0),
            delete(gone, 0, 0));
    send(set, false).andExpect(status().isOk()).andExpect(jsonPath("$.applied").value(4));
    UUID created = linkedTo("a");
    Map<String, Object> written = row(escort);

    send(set, false)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(0))
        .andExpect(jsonPath("$.unchanged").value(1))
        .andExpect(jsonPath(FIRST + ".reason").value("VERSION_CONFLICT"));

    assertThat(names()).containsExactlyInAnyOrder("Escort", "One");
    assertThat(linkedTo("a")).isEqualTo(created);
    assertThat(row(escort)).isEqualTo(written);
    assertThat(active()).isEqualTo(escort);
  }

  @Test
  void aFirstSync_linksWhatIsThere_andCreatesNoDuplicate() throws Exception {
    applied(link("ext-1", escort));
    unchanged(link("ext-1", escort));
    refused(link("ext-2", escort), "rejected", "LINK_TARGET_TAKEN");
    refused(
        link("ext-3", loadout(other, stage.ship(other, false), "Foreign")),
        "unmatched",
        "UNMATCHED");
    refused(create("ext-1", "shipId", ship, "Escort 2"), "rejected", "VERSION_CONFLICT");

    assertThat(linkedTo("ext-1")).isEqualTo(escort);
    assertThat(names()).containsExactly("Escort");
  }

  @Test
  void aLinkMovesTheExternalId_toAnotherLoadout() throws Exception {
    UUID second = loadout(member, ship, "Second");
    applied(link("ext-1", escort));
    applied(link("ext-1", second));

    assertThat(linkedTo("ext-1")).isEqualTo(second);
  }

  @Test
  void anUpdate_keepsWhatItDoesNotName_andClearsAnExplicitNull() throws Exception {
    applied(
        """
        {"op":"update","loadoutId":"%s","version":0,"erkulUrl":"https://www.erkul.games/loadout/a"}
        """
            .formatted(escort));
    assertThat(row(escort))
        .containsEntry("name", "Escort")
        .containsEntry("erkul_url", "https://www.erkul.games/loadout/a");

    applied(
        "{\"op\":\"update\",\"loadoutId\":\"%s\",\"version\":1,\"name\":\"Patrol\"}"
            .formatted(escort));
    assertThat(row(escort))
        .containsEntry("name", "Patrol")
        .containsEntry("erkul_url", "https://www.erkul.games/loadout/a");

    applied(
        "{\"op\":\"update\",\"loadoutId\":\"%s\",\"version\":2,\"erkulUrl\":null}"
            .formatted(escort));
    assertThat(row(escort)).containsEntry("name", "Patrol").containsEntry("erkul_url", null);
    unchanged(
        "{\"op\":\"update\",\"loadoutId\":\"%s\",\"version\":3,\"name\":\"Patrol\"}"
            .formatted(escort));
  }

  @Test
  void anOpOnOneSlot_leavesTheOthersStaleOnesIncluded() throws Exception {
    save(new SlotEntryRequest(TAIL, stage.otherGun, null, null, null));
    jdbc.update("UPDATE game_item SET p4k_hidden_at = now() WHERE id = ?", stage.otherGun);

    applied(slots(1, "\"slots\":[{\"slot\":\"nose\",\"itemBt\":\"%s\"}]".formatted(stage.gun)));

    assertThat(slots(escort)).containsExactly(NOSE + "=" + stage.gun, TAIL + "=" + stage.otherGun);
  }

  @Test
  void theSlotsOp_empties_resets_paintsAndAssigns() throws Exception {
    save(
        new SlotEntryRequest(NOSE, stage.gun, null, null, null),
        new SlotEntryRequest(TAIL, stage.gun, null, null, null));

    applied(
        slots(
            1,
            """
            "slots":[{"slot":"tail"}],"paint":{"itemBt":"%s"},
            "assignments":[{"slot":"nose","assignment":"PILOT"}]
            """
                .formatted(stage.paint)));
    assertThat(slots(escort)).containsExactly(NOSE + "=" + stage.gun, TAIL + "=null");
    assertThat(row(escort)).containsEntry("paint_item_id", stage.paint);
    assertThat(count("ship_loadout_weapon_assignment WHERE loadout_id = ?", escort)).isOne();

    applied(
        slots(
            2,
            """
            "resetSlots":["nose"],"resetAssignments":["nose"],"paint":{"itemBt":null}
            """));
    assertThat(slots(escort)).containsExactly(TAIL + "=null");
    assertThat(row(escort)).containsEntry("paint_item_id", null);
    assertThat(count("ship_loadout_weapon_assignment WHERE loadout_id = ?", escort)).isZero();

    unchanged(slots(3, "\"resetSlots\":[\"nose\"]"));
  }

  @Test
  void anOpWithTwoRefusedSlots_namesBothAndWritesNothing_whileTheRestApplies() throws Exception {
    UUID shield = stage.item("Shield", 2);
    String refused =
        slots(
            0,
            "\"slots\":[{\"slot\":\"nose\",\"itemBt\":\"%s\"},{\"slot\":\"tail\",\"itemBt\":\"%s\"}]"
                .formatted(shield, shield));

    String body =
        send(refused + "," + create("a", "shipId", ship, "Second"), false)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.applied").value(1))
            .andExpect(jsonPath("$.notApplied").value(1))
            .andExpect(jsonPath(FIRST + ".reason").value("ITEM_DOES_NOT_FIT"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    ExchangePublishedSchemas.assertMatches(RESULT_SCHEMA, body, CHANGES);
    assertThat(JsonPath.<List<String>>read(body, FIRST + ".slots"))
        .containsExactlyInAnyOrder(NOSE, TAIL);
    assertThat(slots(escort)).isEmpty();
    assertThat(names()).contains("Second");
  }

  @Test
  void aSlotTheShipDoesNotOffer_aPathTooLong_andWrongParts_areRefusedByTheirReason()
      throws Exception {
    refused(slots(0, "\"slots\":[{\"slot\":\"wing\"}]"), "rejected", "SLOT_NOT_OFFERED")
        .andExpect(jsonPath(FIRST + ".slots[0]").value("wing"));
    refused(
        slots(0, "\"slots\":[{\"slot\":\"%s\"}]".formatted("w".repeat(1001))),
        "rejected",
        "SLOT_NOT_OFFERED");
    refused(
        slots(0, "\"slots\":[{\"slot\":\"nose\",\"itemBt\":\"%s\"}]".formatted(UUID.randomUUID())),
        "rejected",
        "ITEM_DOES_NOT_FIT");
    refused(
        slots(0, "\"slots\":[{\"slot\":\"nose\",\"acquisition\":\"PLEDGE\"}]"),
        "rejected",
        "ACQUISITION_INVALID");
    refused(slots(0, gunWithQuality("LOOTED", 900)), "rejected", "ACQUISITION_INVALID");
    refused(slots(0, gunWithQuality("CRAFTED", 1001)), "rejected", "ACQUISITION_INVALID");
    refused(
        slots(
            0,
            ("\"slots\":[{\"slot\":\"nose\",\"itemBt\":\"%s\",\"acquisition\":\"CRAFTED\","
                    + "\"blueprintGuid\":\"%s\"}]")
                .formatted(stage.gun, UUID.randomUUID())),
        "rejected",
        "BLUEPRINT_MISMATCH");
    refused(
        slots(0, "\"assignments\":[{\"slot\":\"wing\",\"assignment\":\"PILOT\"}]"),
        "rejected",
        "ASSIGNMENT_NOT_ALLOWED");
    refused(
        slots(0, "\"paint\":{\"itemBt\":\"%s\"}".formatted(stage.gun)),
        "rejected",
        "ITEM_DOES_NOT_FIT");
  }

  private @NotNull String gunWithQuality(@NotNull String acquisition, int quality) {
    return ("\"slots\":[{\"slot\":\"nose\",\"itemBt\":\"%s\",\"acquisition\":\"%s\",\"qualities\":["
            + "{\"position\":{\"tierIndex\":0,\"slotPath\":[{\"type\":\"mandatory\"}]},"
            + "\"quality\":%d}]}]")
        .formatted(stage.gun, acquisition, quality);
  }

  @Test
  void moreThan500Entries_areTooManySlots() throws Exception {
    String many =
        IntStream.rangeClosed(0, 500)
            .mapToObj(number -> "{\"slot\":\"s" + number + "\"}")
            .collect(Collectors.joining(","));

    refused(slots(0, "\"slots\":[" + many + "]"), "rejected", "TOO_MANY_SLOTS");
  }

  @Test
  void aSetOver2000SlotChanges_isRefusedAsWhole() throws Exception {
    String five =
        IntStream.range(0, 5)
            .mapToObj(_ ->
                slots(
                    0,
                    "\"resetSlots\":["
                        + IntStream.rangeClosed(0, 400)
                            .mapToObj(number -> "\"s" + number + "\"")
                            .collect(Collectors.joining(","))
                        + "]"))
            .collect(Collectors.joining(","));

    send(five, false).andExpect(status().isBadRequest());
  }

  @Test
  void aSlotNamedTwice_isMalformed_andNothingOfTheSetIsWritten() throws Exception {
    send(
            create("a", "shipId", ship, "Second")
                + ","
                + slots(0, "\"slots\":[{\"slot\":\"nose\"},{\"slot\":\"NOSE\"}]"),
            false)
        .andExpect(status().isBadRequest());

    assertThat(names()).containsExactly("Escort");
  }

  @Test
  void theActiveMark_isSetAndCleared_behindItsOwnCounter() throws Exception {
    applied(activate("\"" + escort + "\"", 0));
    assertThat(active()).isEqualTo(escort);
    refused(activate("null", 0), "rejected", "VERSION_CONFLICT");
    unchanged(activate("\"" + escort + "\"", 1));
    applied(activate("null", 1));
    assertThat(active()).isNull();
    refused(
        activate("\"" + loadout(member, stage.ship(member, false), "Elsewhere") + "\"", 2),
        "unmatched",
        "UNMATCHED");
  }

  @Test
  void aStaleCounter_isConflict_forEveryPart() throws Exception {
    refused(
        "{\"op\":\"update\",\"loadoutId\":\"%s\",\"version\":4,\"name\":\"X\"}".formatted(escort),
        "rejected",
        "VERSION_CONFLICT");
    refused(slots(4, "\"resetSlots\":[\"nose\"]"), "rejected", "VERSION_CONFLICT");
    refused(delete(escort, 4, 0), "rejected", "VERSION_CONFLICT");
    refused(delete(escort, 0, 4), "rejected", "VERSION_CONFLICT");
  }

  @Test
  void aDelete_takesTheLoadout_andSentAgainIsUnchanged() throws Exception {
    applied(delete(escort, 0, 0));
    assertThat(names()).isEmpty();
    unchanged(delete(escort, 0, 0));
    refused(delete(UUID.randomUUID(), 0, 0), "unmatched", "UNMATCHED");
  }

  @Test
  void aLoadoutDeletedElsewhere_comesBackOnlyWithOverride() throws Exception {
    commands.delete(member, escort);
    String again =
        "{\"op\":\"create\",\"externalId\":\"a\",\"shipId\":\"%s\",\"loadoutId\":\"%s\","
            + "\"name\":\"Escort\"%s}";

    refused(again.formatted(ship, escort, ""), "rejected", "REMOVED_ELSEWHERE");
    applied(again.formatted(ship, escort, ",\"override\":true"));

    assertThat(names()).containsExactly("Escort");
  }

  @Test
  void aLoadoutThisInstallationDeleted_comesBackWithoutOverride() throws Exception {
    applied(delete(escort, 0, 0));

    applied(
        "{\"op\":\"create\",\"externalId\":\"a\",\"shipId\":\"%s\",\"loadoutId\":\"%s\",\"name\":\"A\"}"
            .formatted(ship, escort));
  }

  @Test
  void aCreateNamingStoredOrUnknownFormerLoadout_isRefused() throws Exception {
    String again =
        "{\"op\":\"create\",\"externalId\":\"a\",\"shipId\":\"%s\",\"loadoutId\":\"%s\","
            + "\"name\":\"Again\",\"override\":true}";

    refused(again.formatted(ship, escort), "rejected", "VERSION_CONFLICT");
    refused(again.formatted(ship, UUID.randomUUID()), "unmatched", "UNMATCHED");
  }

  @Test
  void aDormantLoadout_takesOnlyADelete() throws Exception {
    jdbc.update("DELETE FROM ship_type_loadout_port WHERE ship_type_id = ?", stage.type);

    refused(create("a", "shipId", ship, "New"), "rejected", "LOADOUT_DORMANT");
    refused(slots(0, "\"resetSlots\":[\"nose\"]"), "rejected", "LOADOUT_DORMANT");
    refused(activate("\"" + escort + "\"", 0), "rejected", "LOADOUT_DORMANT");
    refused(
        "{\"op\":\"update\",\"loadoutId\":\"%s\",\"version\":0,\"name\":\"X\"}".formatted(escort),
        "rejected",
        "LOADOUT_DORMANT");
    applied(delete(escort, 0, 0));
  }

  @Test
  void aSlot_isOfferedExactlyWhenTheCatalogueGivesItsPortAKind() throws Exception {
    List<String> types =
        Stream.concat(
                Arrays.stream(LoadoutSlotKind.values()).map(LoadoutSlotKind::getPortType),
                Stream.of("Display", "HoloEmitter", "MainThruster"))
            .toList();
    types.forEach(type -> stage.port("port_" + type, type));

    for (String type : types) {
      String body =
          send(slots(0, "\"slots\":[{\"slot\":\"port_%s\"}]".formatted(type)), true)
              .andExpect(status().isOk())
              .andReturn()
              .getResponse()
              .getContentAsString();
      assertThat(JsonPath.<List<String>>read(body, "$.results[*].reason"))
          .as(type)
          .isEqualTo(
              LoadoutSlotKind.ofPort(List.of(type), null) == null
                  ? List.of("SLOT_NOT_OFFERED")
                  : List.of());
    }
  }

  @Test
  void aForeignLoadout_isAnsweredWhileItsRowsAreLocked() {
    UUID foreignShip = stage.ship(other, false);
    UUID foreign = loadout(other, foreignShip, "Foreign");
    String ops =
        delete(foreign, 0, 0)
            + ",{\"op\":\"update\",\"loadoutId\":\"%s\",\"version\":0,\"name\":\"X\"}"
                .formatted(foreign)
            + ","
            + create("a", "shipId", foreignShip, "New");

    try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
      transactions.executeWithoutResult(_ -> {
        jdbc.queryForList("SELECT id FROM app_user WHERE id = ? FOR UPDATE", other);
        jdbc.queryForList("SELECT id FROM ship WHERE id = ? FOR UPDATE", foreignShip);
        jdbc.queryForList("SELECT id FROM ship_loadout WHERE id = ? FOR UPDATE", foreign);
        assertThat(pool.submit(() -> send(ops, false)))
            .succeedsWithin(Duration.ofSeconds(20))
            .satisfies(answer -> answer.andExpect(jsonPath("$.notApplied").value(3)));
      });
    }
  }

  @Test
  void aForeignLoadout_isUnmatched_inEveryOp() throws Exception {
    UUID foreignShip = stage.ship(other, false);
    UUID foreign = loadout(other, foreignShip, "Foreign");

    refused(
        "{\"op\":\"update\",\"loadoutId\":\"%s\",\"version\":0,\"name\":\"X\"}".formatted(foreign),
        "unmatched",
        "UNMATCHED");
    refused(
        "{\"op\":\"slots\",\"loadoutId\":\"%s\",\"slotsVersion\":0,\"resetSlots\":[\"nose\"]}"
            .formatted(foreign),
        "unmatched",
        "UNMATCHED");
    refused(delete(foreign, 0, 0), "unmatched", "UNMATCHED");
    refused(
        "{\"op\":\"activate\",\"shipId\":\"%s\",\"loadoutId\":\"%s\",\"activeVersion\":0}"
            .formatted(foreignShip, foreign),
        "unmatched",
        "UNMATCHED");
    assertThat(row(foreign)).containsEntry("name", "Foreign");
  }

  @Test
  void aDryRun_answersLikeTheWrite_andWritesNothing() throws Exception {
    UUID shield = stage.item("Shield", 2);
    send(
            create("a", "shipId", ship, "Second")
                + ","
                + create("b", "shipId", ship, "Second")
                + ","
                + slots(0, "\"slots\":[{\"slot\":\"nose\",\"itemBt\":\"%s\"}]".formatted(shield))
                + ","
                + delete(escort, 0, 0),
            true)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.dryRun").value(true))
        .andExpect(jsonPath("$.applied").value(2))
        .andExpect(jsonPath(FIRST + ".reason").value("NAME_TAKEN"))
        .andExpect(jsonPath("$.results[1].reason").value("ITEM_DOES_NOT_FIT"));

    assertThat(names()).containsExactly("Escort");
    assertThat(count("exchange_journal WHERE user_id = ?", member)).isZero();
    assertThat(count("exchange_loadout_link WHERE user_id = ?", member)).isZero();
  }

  @Test
  void everyWrite_isJournaled_withoutTheRefusedOnes() throws Exception {
    send(
            link("ext-1", escort)
                + ","
                + create("ext-2", "shipId", ship, "Second")
                + ","
                + "{\"op\":\"update\",\"loadoutId\":\"%s\",\"version\":0,\"name\":\"Patrol\"}"
                    .formatted(escort)
                + ","
                + slots(0, "\"slots\":[{\"slot\":\"nose\"}]")
                + ","
                + slots(0, "\"slots\":[{\"slot\":\"tail\"}]")
                + ","
                + activate("\"" + escort + "\"", 0)
                + ","
                + delete(escort, 1, 1),
            false)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(6));

    assertThat(
            jdbc.queryForList(
                "SELECT action || ' ' || removal FROM exchange_journal WHERE user_id = ?"
                    + " AND resource = 'LOADOUT'",
                String.class,
                member))
        .containsExactlyInAnyOrder(
            "LOADOUT_LINK false",
            "LOADOUT_CREATE false",
            "LOADOUT_UPDATE false",
            "LOADOUT_SLOTS false",
            "LOADOUT_ACTIVATE false",
            "LOADOUT_DELETE true");
  }

  @Test
  void aWriteReachesTheMembersOpenPages_aRefusedOneAndADryRunDoNot() throws Exception {
    double before = publishedFrames();
    refused(slots(0, "\"slots\":[{\"slot\":\"wing\"}]"), "rejected", "SLOT_NOT_OFFERED");
    send(create("a", "shipId", ship, "Dry"), true).andExpect(jsonPath("$.applied").value(1));
    assertThat(publishedFrames()).isEqualTo(before);

    applied(create("a", "shipId", ship, "Wet"));

    assertThat(publishedFrames()).isEqualTo(before + 1);
  }

  private double publishedFrames() {
    return meterRegistry
        .counter(
            LivesyncMetricNames.LIVESYNC_PUBLISH_ACCEPTED,
            LivesyncMetricNames.TAG_TOPIC_CLASS,
            LiveSyncTopicClass.LOADOUTS_OWN.metricLabel())
        .count();
  }

  @Test
  void deletingMoreThan25InOneDay_isHeld_whileEmptyingSlotsIsNot() throws Exception {
    List<UUID> many =
        IntStream.range(0, 26)
            .mapToObj(number -> loadout(member, stage.ship(member, false), "Spare " + number))
            .toList();

    String emptied =
        many.stream()
            .map(id ->
                "{\"op\":\"slots\",\"loadoutId\":\"%s\",\"slotsVersion\":0,\"slots\":[{\"slot\":\"nose\"}]}"
                    .formatted(id))
            .collect(Collectors.joining(","));
    send(emptied, false).andExpect(status().isOk()).andExpect(jsonPath("$.applied").value(26));

    send(many.stream().map(id -> delete(id, 0, 1)).collect(Collectors.joining(",")), false)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("MASS_CHANGE_CONFIRMATION_REQUIRED"));
    assertThat(names()).hasSize(27);

    var confirmed =
        massChangeService.confirm(
            member,
            new ConnectedAppMassChangeRequestDto(
                stage.client,
                ExchangeLoadoutStage.KEY,
                "loadouts",
                "{\"ops\":["
                    + many.stream().map(id -> delete(id, 0, 1)).collect(Collectors.joining(","))
                    + "]}",
                Instant.now(),
                null));
    assertThat(confirmed.applied()).isEqualTo(26);
    assertThat(names()).containsExactly("Escort");
  }

  @Test
  void withoutTheWriteCapability_theRouteIsRefused() throws Exception {
    mockMvc
        .perform(
            stage.relayedWithout(
                post(CHANGES)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"ops\":[" + link("a", escort) + "]}"),
                member,
                ExchangeCapability.LOADOUTS_WRITE))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
  }

  private void applied(@NotNull String op) throws Exception {
    send(op, false)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.results").isEmpty())
        .andExpect(jsonPath("$.applied").value(1));
  }

  private void unchanged(@NotNull String op) throws Exception {
    send(op, false)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(0))
        .andExpect(jsonPath("$.unchanged").value(1));
  }

  private @NotNull ResultActions refused(
      @NotNull String op, @NotNull String result, @NotNull String reason) throws Exception {
    return send(op, false)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.notApplied").value(1))
        .andExpect(jsonPath(FIRST + ".result").value(result))
        .andExpect(jsonPath(FIRST + ".reason").value(reason));
  }

  private @NotNull ResultActions send(@NotNull String ops, boolean dryRun) throws Exception {
    return stage.changes(mockMvc, member, ops, dryRun);
  }

  private static @NotNull String create(
      @NotNull String externalId, @NotNull String field, @NotNull UUID on, @NotNull String name) {
    return "{\"op\":\"create\",\"externalId\":\"%s\",\"%s\":\"%s\",\"name\":\"%s\"}"
        .formatted(externalId, field, on, name);
  }

  private static @NotNull String link(@NotNull String externalId, @NotNull UUID loadout) {
    return "{\"op\":\"link\",\"externalId\":\"%s\",\"loadoutId\":\"%s\"}"
        .formatted(externalId, loadout);
  }

  private @NotNull String slots(long version, @NotNull String changes) {
    return "{\"op\":\"slots\",\"loadoutId\":\"%s\",\"slotsVersion\":%d,%s}"
        .formatted(escort, version, changes);
  }

  private @NotNull String activate(@NotNull String loadout, long version) {
    return "{\"op\":\"activate\",\"shipId\":\"%s\",\"loadoutId\":%s,\"activeVersion\":%d}"
        .formatted(ship, loadout, version);
  }

  private static @NotNull String delete(@NotNull UUID loadout, long version, long slotsVersion) {
    return "{\"op\":\"delete\",\"loadoutId\":\"%s\",\"version\":%d,\"slotsVersion\":%d}"
        .formatted(loadout, version, slotsVersion);
  }

  private void save(@NotNull SlotEntryRequest... entries) {
    commands.saveEquipment(
        member, escort, new LoadoutEquipmentRequest(0L, List.of(entries), null, List.of()));
  }

  private @NotNull UUID loadout(@NotNull UUID owner, @NotNull UUID on, @NotNull String name) {
    return commands.create(owner, on, new LoadoutCreateRequest(name, null)).id();
  }

  private @NotNull Map<String, Object> row(@NotNull UUID loadout) {
    return jdbc.queryForMap("SELECT * FROM ship_loadout WHERE id = ?", loadout);
  }

  private @NotNull List<String> slots(@NotNull UUID loadout) {
    return jdbc.queryForList(
        "SELECT slot_path || '=' || COALESCE(item_id::text, 'null') FROM ship_loadout_entry"
            + " WHERE loadout_id = ? ORDER BY slot_path",
        String.class,
        loadout);
  }

  private @NotNull List<String> names() {
    return jdbc.queryForList(
        "SELECT l.name FROM ship_loadout l JOIN ship s ON s.id = l.ship_id WHERE s.owner_id = ?",
        String.class,
        member);
  }

  private UUID linkedTo(@NotNull String externalId) {
    return jdbc.queryForObject(
        "SELECT loadout_id FROM exchange_loadout_link WHERE user_id = ? AND external_id = ?",
        UUID.class,
        member,
        externalId);
  }

  private UUID active() {
    return jdbc.queryForObject(
        "SELECT loadout_id FROM ship_active_loadout WHERE ship_id = ?", UUID.class, ship);
  }

  private long count(@NotNull String from, @NotNull UUID id) {
    Long rows = jdbc.queryForObject("SELECT count(*) FROM " + from, Long.class, id);
    return rows == null ? 0 : rows;
  }
}
