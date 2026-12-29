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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.exchange.ExchangePublishedSchemas;
import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeMetricNames;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCapability;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.RateLimitExceededException;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSharing;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.platform.api.ActingMemberHeader;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareLookup;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareTarget;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingBans;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/**
 * Sharing, opening and taking over loadouts through the exchange, relayed from the ingest gateway
 * (REQ-LXCH-009, REQ-LXCH-011). Writes commit.
 */
@SpringBootTest
class ExchangeLoadoutShareControllerTest {

  private static final String OPEN = "/api/v1/exchange/share-codes/open";
  private static final String TAKE_OVER = LOADOUTS + "/take-over";
  private static final String UNKNOWN_CODE = "0000000000";
  private static final String SCHEMA = "loadout-share.schema.json#/$defs/";

  /** The largest budget of lookups the configuration allows. */
  private static final int MOST_LOOKUPS = 1000;

  @Autowired private WebApplicationContext context;
  @Autowired private LoadoutCommands commands;
  @Autowired private LoadoutSharing sharing;
  @Autowired private ShareCodes shareCodes;
  @Autowired private ShareLookup shareLookup;
  @Autowired private SharingBans bans;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private MeterRegistry meterRegistry;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private MockMvc mockMvc;
  private ExchangeLoadoutStage stage;
  private UUID member;
  private UUID owner;
  private UUID ship;
  private UUID escort;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    HangarFixtures seed =
        HangarFixtures.of(context).withTag("Ls" + UUID.randomUUID()).withCommitted(committed);
    member = seed.member("share-member").getId();
    owner = seed.member("share-owner").getId();
    stage = new ExchangeLoadoutStage(context, committed);
    ship = stage.ship(member, false);
    escort = loadout(member, ship, "Escort");
  }

  @AfterEach
  void restoreExchangeSwitch() {
    stage.close();
  }

  @Test
  void sharingTwice_givesTheSameCode_andIsTheClientsOneShare() throws Exception {
    ResultActions answer = share(escort).andExpect(status().isOk());
    matches("share", answer);
    String first = code(answer);

    assertThat(code(share(escort).andExpect(status().isOk()))).isEqualTo(first);
    assertThat(origins(member)).containsExactly(stage.client);
    assertThat(audits(member, "LOADOUT_SHARED")).containsExactly(stage.client);
    assertThat(started()).isEqualTo(1);
  }

  @Test
  void aShareTheMemberStarted_staysTheirs() throws Exception {
    String code = sharing.share(member, escort).code().value();

    assertThat(code(share(escort))).isEqualTo(code);
    assertThat(origins(member)).isEmpty();
    assertThat(started()).isZero();
  }

  @Test
  void endingAShare_forgetsWhoStartedIt_andTwiceIsNoError() throws Exception {
    String code = code(share(escort));

    for (int turn = 0; turn < 2; turn++) {
      end(escort)
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.loadoutId").value(escort.toString()))
          .andExpect(jsonPath("$.shareCode").doesNotExist());
    }

    assertThat(origins(member)).isEmpty();
    assertThat(audits(member, "LOADOUT_SHARE_ENDED")).containsExactly(stage.client);
    open(code)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("SHARE_NOT_FOUND"));
  }

  @Test
  void aForeignAndAnUnknownLoadout_answerAlike() throws Exception {
    UUID foreign = loadout(owner, stage.ship(owner, false), "Foreign");

    for (UUID id : List.of(foreign, UUID.randomUUID())) {
      share(id).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
      end(id).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
  }

  @Test
  void aBannedMembersClient_mayNotShare() throws Exception {
    transactions.executeWithoutResult(_ -> bans.ban(member));

    share(escort)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("SHARING_BANNED"));
    assertThat(origins(member)).isEmpty();
  }

  @Test
  void aDormantLoadout_isNotShared() throws Exception {
    jdbc.update("DELETE FROM ship_type_loadout_port WHERE ship_type_id = ?", stage.type);

    share(escort)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("LOADOUT_DORMANT"));
  }

  @Test
  void anOpenedLoadout_showsTheBuild_andNothingAboutTheOwner() throws Exception {
    String answer =
        open(foreignShare())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.kind").value("LOADOUT"))
            .andExpect(jsonPath("$.loadout.name").value("Theirs"))
            .andExpect(jsonPath("$.loadout.shipTypeBt").value(stage.type.toString()))
            .andExpect(jsonPath("$.loadout.slots.length()").value(2))
            .andExpect(jsonPath("$.loadout.slots[0].itemBt").value(stage.gun.toString()))
            .andReturn()
            .getResponse()
            .getContentAsString();

    ExchangePublishedSchemas.assertMatches(SCHEMA + "opened", answer, "the opened loadout");
    assertThat(answer)
        .doesNotContain(owner.toString(), "PLEDGE", "acquisition", "erkul", "loadoutId", "shipId");
  }

  @Test
  void withTheRightToPlanRoutesOnly_aLoadoutsCodeTellsItsKindAlone() throws Exception {
    String answer =
        openWith(foreignShare(), Set.of(ExchangeCapability.TRADE_ROUTES_PLAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    ExchangePublishedSchemas.assertMatches(SCHEMA + "opened", answer, "the kind");
    assertThat(answer).isEqualTo("{\"kind\":\"LOADOUT\"}");
    openWith(UNKNOWN_CODE, Set.of(ExchangeCapability.TRADE_ROUTES_PLAN))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("SHARE_NOT_FOUND"));
  }

  @Test
  void withNeitherRight_noCodeOpens() throws Exception {
    openWith(foreignShare(), Set.of(ExchangeCapability.CONNECT, ExchangeCapability.LOADOUTS_WRITE))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
  }

  @NotNull
  private ResultActions openWith(
      @NotNull String code, @NotNull Set<ExchangeCapability> capabilities) throws Exception {
    return mockMvc.perform(stage.relayedWith(body(OPEN, codeBody(code)), member, capabilities));
  }

  @Test
  void anUnknownAMalformedAndAnEndedCode_answerAlike() throws Exception {
    UUID theirs = loadout(owner, stage.ship(owner, false), "Ended");
    String ended = sharing.share(owner, theirs).code().value();
    sharing.end(owner, theirs);

    for (String code : List.of(UNKNOWN_CODE, "no code", ended)) {
      open(code)
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("SHARE_NOT_FOUND"));
      takeOver(code, "shipId", ship, null)
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("SHARE_NOT_FOUND"));
    }
  }

  @Test
  void lookupsInTheWebAndByAClient_spendOneBudget() throws Exception {
    assertThatThrownBy(this::lookUpInTheWebWithoutEnd)
        .isInstanceOf(RateLimitExceededException.class);

    open(UNKNOWN_CODE)
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
        .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"));
    takeOver(UNKNOWN_CODE, "shipId", ship, null)
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
        .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"));
  }

  @Test
  void theCodeOfARouteThatIsGone_opensNothing() throws Exception {
    String code =
        transactions.execute(_ ->
            shareCodes.share(new ShareTarget(ShareKind.ROUTE, UUID.randomUUID()), owner).value());

    open(code)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("SHARE_NOT_FOUND"));
    takeOver(code, "shipId", ship, null)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("SHARE_NOT_FOUND"));
  }

  @Test
  void aTakeOver_createsAnOwnLoadout_ofUnknownAcquisition_andIsJournaled() throws Exception {
    UUID loaner = stage.ship(member, true);
    String code = foreignShare();

    String answer =
        takeOver(code, "loanerId", loaner, null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value("Theirs"))
            .andExpect(jsonPath("$.version").value(0))
            .andReturn()
            .getResponse()
            .getContentAsString();
    UUID created = UUID.fromString(JsonPath.read(answer, "$.loadoutId"));

    ExchangePublishedSchemas.assertMatches(SCHEMA + "takenOver", answer, "the copy");
    assertThat(answer).doesNotContain(code);
    assertThat(
            jdbc.queryForList(
                "SELECT DISTINCT acquisition FROM ship_loadout_entry WHERE loadout_id = ?"
                    + " AND acquisition IS NOT NULL",
                String.class,
                created))
        .containsExactly("UNKNOWN");
    assertThat(
            jdbc.queryForList(
                "SELECT action || ':' || client_id FROM exchange_journal WHERE entity_key = ?",
                String.class,
                created.toString()))
        .containsExactly("LOADOUT_CREATE:" + stage.client);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM exchange_journal WHERE user_id = ? AND (after_state::text"
                    + " LIKE ? OR before_state::text LIKE ?)",
                Long.class,
                member,
                "%" + code + "%",
                "%" + code + "%"))
        .isZero();
  }

  @Test
  void aTakeOver_isRefusedWithTheReasonOfItsRule() throws Exception {
    UUID theirs = loadout(owner, stage.ship(owner, false), "Theirs");
    String code = sharing.share(owner, theirs).code().value();

    takeOver(code, "loanerId", ship, null)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    takeOver(code, "shipId", stage.ship(owner, false), null)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    takeOver(code, "shipId", ship, "\\u202e")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("NAME_NOT_ALLOWED"));

    commands.saveEquipment(
        owner,
        theirs,
        new LoadoutEquipmentRequest(
            0L, List.of(new SlotEntryRequest(NOSE, stage.gun, null, null, null)), null, List.of()));
    jdbc.update("UPDATE game_item SET p4k_hidden_at = now() WHERE id = ?", stage.gun);
    takeOver(code, "shipId", ship, null)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("SHARE_NOT_COPYABLE"));
  }

  @Test
  void aTakeOverOntoAFullShip_isRefused() throws Exception {
    stage.loadouts(ship, 9);

    takeOver(foreignShare(), "shipId", ship, null)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("LOADOUT_LIMIT"));
  }

  @Test
  void aTakeOverOntoAnotherType_isRefused() throws Exception {
    UUID otherType = stage.shipType(List.of(NOSE));
    jdbc.update("UPDATE ship SET ship_type_id = ? WHERE id = ?", otherType, ship);

    takeOver(foreignShare(), "shipId", ship, null)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("SHIP_TYPE_MISMATCH"));
  }

  @Test
  void eachRouteNeedsItsOwnRight() throws Exception {
    String code = foreignShare();

    refusedWithout(ExchangeCapability.LOADOUTS_SHARE, LOADOUTS + "/" + escort + "/share", "{}");
    refusedWithout(ExchangeCapability.LOADOUTS_SHARE, LOADOUTS + "/" + escort + "/share/end", "{}");
    refusedWithout(
        ExchangeCapability.LOADOUTS_WRITE, TAKE_OVER, takeOverBody(code, "shipId", ship, null));
  }

  private void refusedWithout(
      @NotNull ExchangeCapability missing, @NotNull String path, @NotNull String content)
      throws Exception {
    mockMvc
        .perform(stage.relayedWithout(body(path, content), member, missing))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
  }

  private void lookUpInTheWebWithoutEnd() {
    for (int lookup = 0; lookup <= MOST_LOOKUPS; lookup++) {
      try {
        shareLookup.open(UNKNOWN_CODE, member);
      } catch (NotFoundException _) {
      }
    }
  }

  private @NotNull String foreignShare() {
    UUID theirs = loadout(owner, stage.ship(owner, false), "Theirs");
    commands.saveEquipment(
        owner,
        theirs,
        new LoadoutEquipmentRequest(
            0L,
            List.of(
                new SlotEntryRequest(NOSE, stage.gun, Acquisition.PLEDGE, null, null),
                new SlotEntryRequest(TAIL, null, null, null, null)),
            null,
            List.of()));
    return sharing.share(owner, theirs).code().value();
  }

  private @NotNull UUID loadout(@NotNull UUID holder, @NotNull UUID onShip, @NotNull String name) {
    return commands.create(holder, onShip, new LoadoutCreateRequest(name, null)).id();
  }

  private @NotNull ResultActions share(@NotNull UUID loadout) throws Exception {
    return mockMvc.perform(stage.relayed(post(LOADOUTS + "/" + loadout + "/share"), member));
  }

  private @NotNull ResultActions end(@NotNull UUID loadout) throws Exception {
    return mockMvc.perform(stage.relayed(post(LOADOUTS + "/" + loadout + "/share/end"), member));
  }

  private @NotNull ResultActions open(@NotNull String code) throws Exception {
    return mockMvc.perform(stage.relayed(body(OPEN, codeBody(code)), member));
  }

  private @NotNull ResultActions takeOver(
      @NotNull String code, @NotNull String field, @NotNull UUID target, @Nullable String name)
      throws Exception {
    return mockMvc.perform(
        stage.relayed(body(TAKE_OVER, takeOverBody(code, field, target, name)), member));
  }

  private static @NotNull String takeOverBody(
      @NotNull String code, @NotNull String field, @NotNull UUID target, @Nullable String name) {
    return "{\"code\":\"%s\",\"%s\":\"%s\"%s}"
        .formatted(code, field, target, name == null ? "" : ",\"name\":\"" + name + "\"");
  }

  private static @NotNull String codeBody(@NotNull String code) {
    return "{\"code\":\"" + code + "\"}";
  }

  private static @NotNull MockHttpServletRequestBuilder body(
      @NotNull String path, @NotNull String content) {
    return post(path)
        .header(ActingMemberHeader.EXCHANGE_IDEMPOTENCY_KEY_HEADER, UUID.randomUUID().toString())
        .contentType(MediaType.APPLICATION_JSON)
        .content(content);
  }

  private static void matches(@NotNull String definition, @NotNull ResultActions answer)
      throws Exception {
    ExchangePublishedSchemas.assertMatches(
        SCHEMA + definition, answer.andReturn().getResponse().getContentAsString(), definition);
  }

  private static @NotNull String code(@NotNull ResultActions answer) throws Exception {
    return JsonPath.read(answer.andReturn().getResponse().getContentAsString(), "$.shareCode");
  }

  private @NotNull List<String> origins(@NotNull UUID sharer) {
    return jdbc.queryForList(
        "SELECT client_id FROM exchange_share_origin WHERE user_id = ?", String.class, sharer);
  }

  private @NotNull List<String> audits(@NotNull UUID actor, @NotNull String event) {
    return jdbc.queryForList(
        "SELECT client_id FROM audit_event WHERE actor_user_id = ? AND event_type = ?",
        String.class,
        actor,
        event);
  }

  private double started() {
    Counter counter =
        meterRegistry
            .find(ExchangeMetricNames.EXCHANGE_SHARES_CREATED)
            .tag(MetricNames.TAG_CLIENT_ID, stage.client)
            .counter();
    return counter == null ? 0 : counter.count();
  }
}
