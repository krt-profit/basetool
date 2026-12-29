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

package de.greluc.krt.profit.basetool.ingest.web;

import static de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport.MAPPER;
import static de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport.example;
import static de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport.ok;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.jwk.ECKey;
import de.greluc.krt.profit.basetool.ingest.config.IngestProperties;
import de.greluc.krt.profit.basetool.ingest.handoff.HandoffKind;
import de.greluc.krt.profit.basetool.ingest.handoff.HandoffStagingService;
import de.greluc.krt.profit.basetool.ingest.idempotency.ExchangeIdempotencyFilter;
import de.greluc.krt.profit.basetool.ingest.observability.MetricNames;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRegistryReader;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRevocationReader;
import de.greluc.krt.profit.basetool.ingest.relay.ExchangeRelay;
import de.greluc.krt.profit.basetool.ingest.store.BudgetExpiry;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeBudget;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeIdempotency;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeQuotas;
import de.greluc.krt.profit.basetool.ingest.support.ExchangeTestSupport;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;

/**
 * The change routes through both gates, with the backend relay, the idempotency store and the
 * budget mocked (REQ-XCH-015…-017, REQ-XCH-020, REQ-XCH-021, REQ-XCH-023).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class ExchangeChangeRouteTest {

  private static final String TOKEN = "change-token";
  private static final String ADD =
      "{\"ops\":[{\"op\":\"add\",\"ref\":{\"name\":\"Arrowhead\"},\"colour\":\"red\"}]}";
  private static final String RESULT =
      "{\"dryRun\":false,\"applied\":1,\"unchanged\":0,\"notApplied\":0,\"results\":[]}";

  @Autowired private WebApplicationContext context;
  @Autowired private MeterRegistry meterRegistry;

  @MockitoBean private JwtDecoder jwtDecoder;
  @MockitoBean private HandoffStagingService stagingService;
  @MockitoBean private ExchangeRegistryReader registryReader;
  @MockitoBean private ExchangeRevocationReader revocationReader;
  @MockitoBean private ExchangeQuotas quotas;
  @MockitoBean private ExchangeIdempotency idempotency;
  @MockitoBean private ExchangeBudget budget;
  @MockitoBean private ExchangeRelay relay;

  private MockMvc mockMvc;
  private ECKey key;
  private String member;

  @BeforeEach
  void setUp() throws Exception {
    when(quotas.countWrite(anyString(), anyString()))
        .thenReturn(new ExchangeQuotas.Counted("ingest:xch:quota:test", 1L));
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    key = ExchangeTestSupport.newKey();
    member = UUID.randomUUID().toString();
    String scopes =
        "exchange.connect exchange.blueprints.write exchange.stock.write exchange.hangar.write"
            + " exchange.orgstock.write exchange.loadouts.write exchange.loadouts.notes";
    when(jwtDecoder.decode(TOKEN))
        .thenReturn(
            ExchangeTestSupport.token(
                TOKEN,
                "basetool-ingest",
                ExchangeTestSupport.thumbprint(key),
                member,
                scopes,
                Instant.now().minusSeconds(30)));
    grant(Set.of(scopes.split(" ")));
    when(revocationReader.isDenied(anyString())).thenReturn(false);
    when(idempotency.claim(anyString())).thenReturn(Optional.of("claim-token"));
    when(budget.reserve(anyString(), anyString(), anyString(), anyLong(), any())).thenReturn(true);
    when(budget.settle(
            anyString(), anyString(), anyString(), anyLong(), anyString(), anyLong(), any()))
        .thenReturn(true);
  }

  @Test
  void aBlueprintChangeIsRelayedAndItsUnknownFieldsReported() throws Exception {
    when(relay.forward(
            eq(HttpMethod.POST),
            eq("/api/v1/exchange/me/blueprints/changes"),
            any(),
            any(),
            any(),
            any()))
        .thenReturn(ok(RESULT));

    post("/exchange/v1/me/blueprints/changes", ADD)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(1))
        .andExpect(jsonPath("$.warnings[0].pointer").value("/ops/0/colour"))
        .andExpect(jsonPath("$.warnings[0].code").value("UNKNOWN_FIELD"));
  }

  @Test
  void theStockAndShipExamplesReachTheirBackendRoutes() throws Exception {
    when(relay.forward(eq(HttpMethod.POST), anyString(), any(), any(), any(), any()))
        .thenReturn(ok(RESULT));

    post("/exchange/v1/me/stock/changes", example("change-set--stockChangeSet/valid/set.json"))
        .andExpect(status().isOk());
    post("/exchange/v1/me/ships/changes", example("change-set--shipChangeSet/valid/remove.json"))
        .andExpect(status().isOk());

    verify(relay)
        .forward(
            eq(HttpMethod.POST),
            eq("/api/v1/exchange/me/stock/changes"),
            any(),
            any(),
            any(),
            any());
    verify(relay)
        .forward(
            eq(HttpMethod.POST),
            eq("/api/v1/exchange/me/ships/changes"),
            any(),
            any(),
            any(),
            any());
  }

  @Test
  void aLoanerChangeSetReachesItsBackendRouteAndAnUpdateWithoutVersionNever() throws Exception {
    when(relay.forward(eq(HttpMethod.POST), anyString(), any(), any(), any(), any()))
        .thenReturn(ok(RESULT));

    post(
            "/exchange/v1/me/loaners/changes",
            example("change-set--loanerChangeSet/valid/update-hide-show.json"))
        .andExpect(status().isOk());
    post(
            "/exchange/v1/me/loaners/changes",
            example("change-set--loanerChangeSet/invalid/update-without-version.json"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("SCHEMA_INVALID"));

    verify(relay)
        .forward(
            eq(HttpMethod.POST),
            eq("/api/v1/exchange/me/loaners/changes"),
            any(),
            any(),
            any(),
            any());
  }

  @Test
  void aLoadoutChangeSetReachesItsBackendRoute_countedOnce_andAnIdThatIsNoUuidNever()
      throws Exception {
    when(relay.forward(eq(HttpMethod.POST), anyString(), any(), any(), any(), isNull()))
        .thenReturn(ok(example("change-result/valid/loadout-slots-refused.json")));

    post(
            "/exchange/v1/me/loadouts/changes",
            example("change-set--loadoutChangeSet/valid/link-then-create.json"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.results[0].slots[0]").value("hardpoint_shield_generator"));
    post(
            "/exchange/v1/me/loadouts/changes",
            example("change-set--loadoutChangeSet/invalid/item-is-no-uuid.json"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("SCHEMA_INVALID"));

    verify(relay)
        .forward(
            eq(HttpMethod.POST),
            eq("/api/v1/exchange/me/loadouts/changes"),
            any(),
            any(),
            any(),
            isNull());
    verify(quotas, never()).countFurtherOps(any(), anyLong());
  }

  @Test
  void aHeldBackSetOfLoadoutNotesIsStagedWithItsLoadout() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any(), isNull()))
        .thenReturn(new ExchangeRelay.Result(409, null, "MASS_CHANGE_CONFIRMATION_REQUIRED", ""));
    when(stagingService.stageMassChange(eq("versekit"), eq(member), anyString(), anyLong()))
        .thenReturn(new HandoffStagingService.Staged("hid-3", "ingest:handoff:x:hid-3", 123L));
    when(stagingService.stagedBytes(eq(HandoffKind.MASS_CHANGE), anyString())).thenReturn(123L);
    String loadout = UUID.randomUUID().toString();

    post(
            "/exchange/v1/me/loadouts/" + loadout + "/notes/changes",
            example("change-set--loadoutNoteChangeSet/valid/add-change-delete.json"))
        .andExpect(status().isConflict());

    verify(relay)
        .forward(
            eq(HttpMethod.POST),
            eq("/api/v1/exchange/me/loadouts/" + loadout + "/notes/changes"),
            any(),
            any(),
            any(),
            isNull());
    ArgumentCaptor<String> staged = ArgumentCaptor.forClass(String.class);
    verify(stagingService).stageMassChange(eq("versekit"), eq(member), staged.capture(), anyLong());
    JsonNode document = MAPPER.readTree(staged.getValue());
    assertThat(document.get("resource").stringValue()).isEqualTo("loadout-notes");
    assertThat(document.get("changeSet").get("loadoutId").stringValue()).isEqualTo(loadout);
  }

  @Test
  void aSetOfNotesForMalformedLoadoutIdIsRefusedBeforeTheRelay() throws Exception {
    post(
            "/exchange/v1/me/loadouts/not-an-id/notes/changes",
            example("change-set--loadoutNoteChangeSet/valid/add-change-delete.json"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].pointer").value("/id"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any(), any());
  }

  @Test
  void aLoadoutChangeSetOverItsLimitsIsTooLarge() throws Exception {
    String op = "{\"op\":\"link\",\"externalId\":\"a\",\"loadoutId\":\"b\"}";
    post(
            "/exchange/v1/me/loadouts/changes",
            "{\"ops\":[" + String.join(",", Collections.nCopies(101, op)) + "]}")
        .andExpect(status().isContentTooLarge())
        .andExpect(jsonPath("$.code").value("BATCH_TOO_LARGE"));
    String half =
        "{\"op\":\"slots\",\"loadoutId\":\"b\",\"slotsVersion\":0,\"slots\":["
            + String.join(",", Collections.nCopies(500, "{\"slot\":\"a\"}"))
            + "],\"resetSlots\":["
            + String.join(",", Collections.nCopies(501, "\"b\""))
            + "]}";
    String note = "{\"op\":\"set\",\"slot\":\"a\",\"text\":\"b\"}";
    post(
            "/exchange/v1/me/loadouts/" + UUID.randomUUID() + "/notes/changes",
            "{\"ops\":[" + String.join(",", Collections.nCopies(101, note)) + "]}")
        .andExpect(status().isContentTooLarge())
        .andExpect(jsonPath("$.code").value("BATCH_TOO_LARGE"));
    post("/exchange/v1/me/loadouts/changes", "{\"ops\":[" + half + "," + half + "]}")
        .andExpect(status().isContentTooLarge())
        .andExpect(jsonPath("$.code").value("BATCH_TOO_LARGE"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any(), any());
  }

  @Test
  void aLoanerChangeSetIsClaimedUnderItsKeyCountedAsAWriteAndItsAnswerStored() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any(), any())).thenReturn(ok(RESULT));

    post(
            "/exchange/v1/me/loaners/changes",
            example("change-set--loanerChangeSet/valid/update-hide-show.json"))
        .andExpect(status().isOk());

    verify(idempotency).claim(anyString());
    verify(idempotency).store(anyString(), any());
    verify(quotas).countWrite(anyString(), eq(member));
  }

  @Test
  void aLoanerChangeSetOverTheWriteQuotaIsRefusedBeforeTheRelay() throws Exception {
    when(quotas.countWrite(anyString(), anyString()))
        .thenReturn(new ExchangeQuotas.Counted("ingest:xch:quota:test", 100_000L));

    post(
            "/exchange/v1/me/loaners/changes",
            example("change-set--loanerChangeSet/valid/update-hide-show.json"))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists("Retry-After"))
        .andExpect(jsonPath("$.code").value("QUOTA_EXCEEDED"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any(), any());
    verify(idempotency, never()).store(anyString(), any());
  }

  @Test
  void aHeldBackLoanerChangeSetIsStagedUnderTheLoanerResource() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any(), any()))
        .thenReturn(new ExchangeRelay.Result(409, null, "MASS_CHANGE_CONFIRMATION_REQUIRED", ""));
    when(stagingService.stageMassChange(eq("versekit"), eq(member), anyString(), anyLong()))
        .thenReturn(new HandoffStagingService.Staged("hid-2", "ingest:handoff:x:hid-2", 123L));
    when(stagingService.stagedBytes(eq(HandoffKind.MASS_CHANGE), anyString())).thenReturn(123L);

    post(
            "/exchange/v1/me/loaners/changes",
            example("change-set--loanerChangeSet/valid/update-hide-show.json"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("MASS_CHANGE_CONFIRMATION_REQUIRED"));

    ArgumentCaptor<String> staged = ArgumentCaptor.forClass(String.class);
    verify(stagingService).stageMassChange(eq("versekit"), eq(member), staged.capture(), anyLong());
    assertThat(MAPPER.readTree(staged.getValue()).get("resource").stringValue())
        .isEqualTo("loaners");
  }

  @ParameterizedTest
  @CsvSource({
    "stock, stockChangeSet/valid/set.json, RELOCATION_PENDING",
    "stock, stockChangeSet/valid/set.json, PESSIMISTIC_LOCK",
    "ships, shipChangeSet/valid/link-then-upsert.json, PESSIMISTIC_LOCK"
  })
  void aRefusalWorthARetryIsNotReplayedSoTheSameKeyReachesTheBackendAgain(
      @NotNull String resource, @NotNull String body, @NotNull String code) throws Exception {
    String backendPath = "/api/v1/exchange/me/" + resource + "/changes";
    String path = "/exchange/v1/me/" + resource + "/changes";
    ExchangeTestSupport.storeAnswersInMemory(idempotency);
    when(relay.forward(eq(HttpMethod.POST), eq(backendPath), any(), any(), any(), any()))
        .thenReturn(
            new ExchangeRelay.Result(HttpStatus.CONFLICT.value(), null, code, "Nothing written."))
        .thenReturn(ok(RESULT));
    String changeSet = example("change-set--" + body);
    String idempotencyKey = "retry-" + UUID.randomUUID();

    post(path, changeSet, idempotencyKey)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value(code));
    post(path, changeSet, idempotencyKey)
        .andExpect(status().isOk())
        .andExpect(header().doesNotExist(ExchangeIdempotencyFilter.REPLAYED))
        .andExpect(jsonPath("$.applied").value(1));

    verify(relay, times(2))
        .forward(eq(HttpMethod.POST), eq(backendPath), any(), any(), any(), any());
    verify(idempotency, times(1)).store(anyString(), any());
  }

  @Test
  void anOrgStockChangeSetIsRelayedAndEveryFurtherOpCountsAgainstTheQuota() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any(), any())).thenReturn(ok(RESULT));
    when(quotas.countFurtherOps(any(), eq(2L))).thenReturn(3L);

    post("/exchange/v1/org-stock/changes", bookOuts(3)).andExpect(status().isOk());

    verify(quotas).countFurtherOps(any(), eq(2L));
    verify(quotas, never()).refundFurtherOps(any());
    verify(relay)
        .forward(
            eq(HttpMethod.POST),
            eq("/api/v1/exchange/org-stock/changes"),
            any(),
            any(),
            any(),
            any());
  }

  @Test
  void anOrgStockChangeSetCarriesItsKeyToTheBackendWhateverItsSize() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any(), any())).thenReturn(ok(RESULT));
    when(relay.forwardLarge(any(), anyString(), any(), any(), any(), any())).thenReturn(ok(RESULT));

    post("/exchange/v1/org-stock/changes", bookOuts(3), "small-set-1").andExpect(status().isOk());
    post("/exchange/v1/org-stock/changes", bookOuts(101), "large-set-1").andExpect(status().isOk());

    verify(relay)
        .forward(
            eq(HttpMethod.POST),
            eq("/api/v1/exchange/org-stock/changes"),
            any(),
            any(),
            any(),
            eq("small-set-1"));
    verify(relay)
        .forwardLarge(
            eq(HttpMethod.POST),
            eq("/api/v1/exchange/org-stock/changes"),
            any(),
            any(),
            any(),
            eq("large-set-1"));
  }

  @Test
  void aChangeSetOfTheMembersOwnStockCarriesNoKeyToTheBackend() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any(), any())).thenReturn(ok(RESULT));

    post(
            "/exchange/v1/me/stock/changes",
            example("change-set--stockChangeSet/valid/set.json"),
            "stock-set-1")
        .andExpect(status().isOk());

    verify(relay)
        .forward(
            eq(HttpMethod.POST),
            eq("/api/v1/exchange/me/stock/changes"),
            any(),
            any(),
            any(),
            isNull());
  }

  @Test
  void theBackendsRefusalOfAReusedKeyIsPassedOnAndNotKeptForTheKey() throws Exception {
    ExchangeTestSupport.storeAnswersInMemory(idempotency);
    when(relay.forward(any(), anyString(), any(), any(), any(), any()))
        .thenReturn(
            new ExchangeRelay.Result(
                HttpStatus.UNPROCESSABLE_CONTENT.value(),
                null,
                "IDEMPOTENCY_KEY_REUSED",
                "Read the entries first."))
        .thenReturn(ok(RESULT));

    post("/exchange/v1/org-stock/changes", bookOuts(2), "reused-key-1")
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
    post("/exchange/v1/org-stock/changes", bookOuts(1), "reused-key-1")
        .andExpect(status().isOk())
        .andExpect(header().doesNotExist(ExchangeIdempotencyFilter.REPLAYED));
  }

  @Test
  void aSetThatAppliedNothingAnswersItsRepeatFromTheGatewayWhileItHoldsTheAnswer()
      throws Exception {
    ExchangeTestSupport.storeAnswersInMemory(idempotency);
    when(relay.forward(any(), anyString(), any(), any(), any(), any()))
        .thenReturn(ok(RESULT.replace("\"applied\":1", "\"applied\":0")))
        .thenReturn(ok(RESULT));

    post("/exchange/v1/org-stock/changes", bookOuts(1), "nothing-applied-1")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(0));
    post("/exchange/v1/org-stock/changes", bookOuts(1), "nothing-applied-1")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(0))
        .andExpect(header().string(ExchangeIdempotencyFilter.REPLAYED, "true"));
    post("/exchange/v1/org-stock/changes", bookOuts(1), "nothing-applied-2")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(1));
  }

  @Test
  void aHeldBackOrgStockChangeSetIsStagedWithItsKey() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any(), any()))
        .thenReturn(new ExchangeRelay.Result(409, null, "MASS_CHANGE_CONFIRMATION_REQUIRED", ""));
    when(stagingService.stageMassChange(eq("versekit"), eq(member), anyString(), anyLong()))
        .thenReturn(new HandoffStagingService.Staged("hid-3", "ingest:handoff:x:hid-3", 123L));
    when(stagingService.stagedBytes(eq(HandoffKind.MASS_CHANGE), anyString())).thenReturn(123L);

    post("/exchange/v1/org-stock/changes", bookOuts(6), "held-set-1")
        .andExpect(status().isConflict());

    ArgumentCaptor<String> staged = ArgumentCaptor.forClass(String.class);
    verify(stagingService).stageMassChange(eq("versekit"), eq(member), staged.capture(), anyLong());
    assertThat(MAPPER.readTree(staged.getValue()).path("idempotencyKey").asString())
        .isEqualTo("held-set-1");
  }

  @Test
  void anOrgStockDryRunCountsOnlyAsOneWrite() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any(), any())).thenReturn(ok(RESULT));
    String dryRun = bookOuts(3).replace("{\"ops\"", "{\"dryRun\":true,\"ops\"");

    post("/exchange/v1/org-stock/changes", dryRun).andExpect(status().isOk());

    verify(quotas, never()).countFurtherOps(any(), anyLong());
  }

  @Test
  void anOrgStockChangeSetOfOneOpCountsNoFurtherOp() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any(), any())).thenReturn(ok(RESULT));

    post(
            "/exchange/v1/org-stock/changes",
            example("change-set--orgStockChangeSet/valid/book-in.json"))
        .andExpect(status().isOk());

    verify(quotas, never()).countFurtherOps(any(), anyLong());
  }

  @Test
  void anOrgStockChangeSetOverTheQuotaIsRefusedWithItsFurtherOpsGivenBack() throws Exception {
    when(quotas.countFurtherOps(any(), eq(4L))).thenReturn(100_000L);

    post("/exchange/v1/org-stock/changes", bookOuts(5))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists("Retry-After"))
        .andExpect(jsonPath("$.code").value("QUOTA_EXCEEDED"));

    verify(quotas).refundFurtherOps(any());
    verify(relay, never()).forward(any(), anyString(), any(), any(), any(), any());
  }

  @Test
  void anOrgStockChangeSetOutsideTheSchemaCountsNoFurtherOp() throws Exception {
    post(
            "/exchange/v1/org-stock/changes",
            example("change-set--orgStockChangeSet/invalid/book-out-without-version.json"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("SCHEMA_INVALID"));

    verify(quotas, never()).countFurtherOps(any(), anyLong());
    verify(relay, never()).forward(any(), anyString(), any(), any(), any(), any());
  }

  @Test
  void moreThan500OpsAreTooLargeAndNeverRelayed() throws Exception {
    String op = "{\"op\":\"remove\",\"key\":\"x\"},";
    String body = "{\"ops\":[" + op.repeat(500) + "{\"op\":\"remove\",\"key\":\"y\"}]}";

    post("/exchange/v1/me/blueprints/changes", body)
        .andExpect(status().isContentTooLarge())
        .andExpect(jsonPath("$.code").value("BATCH_TOO_LARGE"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any(), any());
  }

  @Test
  void aChangeSetOfMoreThan100OpsIsRelayedWithinTheLargeSetLimit() throws Exception {
    when(relay.forwardLarge(any(), anyString(), any(), any(), any(), any())).thenReturn(ok(RESULT));

    post("/exchange/v1/me/blueprints/changes", removals(101)).andExpect(status().isOk());

    verify(relay)
        .forwardLarge(
            eq(HttpMethod.POST),
            eq("/api/v1/exchange/me/blueprints/changes"),
            any(),
            any(),
            any(),
            any());
    verify(relay, never()).forward(any(), anyString(), any(), any(), any(), any());
  }

  @Test
  void aChangeSetOf100OpsNeedsNoLargeSetSlot() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any(), any())).thenReturn(ok(RESULT));

    post("/exchange/v1/me/blueprints/changes", removals(100)).andExpect(status().isOk());

    verify(relay, never()).forwardLarge(any(), anyString(), any(), any(), any(), any());
  }

  @Test
  void aLargeChangeSetWithoutAFreeSlotIsRelayBusyWithRetryAfterAndNotCached() throws Exception {
    when(relay.forwardLarge(any(), anyString(), any(), any(), any(), any()))
        .thenReturn(ExchangeRelay.Result.busy());

    post("/exchange/v1/me/blueprints/changes", removals(101))
        .andExpect(status().isServiceUnavailable())
        .andExpect(header().string("Retry-After", "10"))
        .andExpect(jsonPath("$.code").value("RELAY_BUSY"));

    verify(idempotency, never()).store(anyString(), any());
    verify(quotas).refundCounted(any());
  }

  @Test
  void aRelayedChangeSetKeepsItsQuotaCount() throws Exception {
    when(relay.forwardLarge(any(), anyString(), any(), any(), any(), any())).thenReturn(ok(RESULT));

    post("/exchange/v1/me/blueprints/changes", removals(101)).andExpect(status().isOk());

    verify(quotas, never()).refundCounted(any());
  }

  @Test
  void anUnknownFieldTooLongToReportIsRefusedBeforeTheRelay() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any(), any())).thenReturn(ok(RESULT));
    String name = "x".repeat(250);
    String body =
        "{\"ops\":[{\"op\":\"add\",\"ref\":{\"name\":\"Arrowhead\"},\"" + name + "\":1}]}";

    post("/exchange/v1/me/blueprints/changes", body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("SCHEMA_INVALID"))
        .andExpect(jsonPath("$.errors[0].pointer").value("/ops/0"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any(), any());
  }

  @Test
  void anUnknownFieldAtTheLongestReportablePointerIsStillAWarning() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any(), any())).thenReturn(ok(RESULT));
    String name = "y".repeat(200 - "/ops/0/".length());

    post(
            "/exchange/v1/me/blueprints/changes",
            "{\"ops\":[{\"op\":\"add\",\"ref\":{\"name\":\"Arrowhead\"},\"" + name + "\":1}]}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.warnings[0].pointer").value("/ops/0/" + name));
  }

  @Test
  void aBodyThatIsNoJsonIsSchemaInvalidAndNeverCached() throws Exception {
    for (String body : new String[] {"{\"ops\":[", "not json", ""}) {
      post("/exchange/v1/me/blueprints/changes", body)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("SCHEMA_INVALID"))
          .andExpect(jsonPath("$.errors[0].pointer").value(""))
          .andExpect(header().doesNotExist("Idempotency-Replayed"));
    }

    verify(relay, never()).forward(any(), anyString(), any(), any(), any(), any());
    verify(idempotency, never()).store(anyString(), any());
    verify(budget, never())
        .settle(anyString(), anyString(), anyString(), anyLong(), anyString(), anyLong(), any());
    verify(budget, times(3))
        .release(eq(ExchangeTestSupport.CLIENT), eq(member), anyString(), anyLong());
  }

  @Test
  void aBodyOfAnotherMediaTypeIsRefusedWithARegisteredCodeAndNeverCached() throws Exception {
    ExchangeTestSupport.call(
            mockMvc,
            key,
            TOKEN,
            HttpMethod.POST,
            "/exchange/v1/me/stock/changes",
            null,
            "VerseKit/2.1.0")
        .andExpect(status().isUnsupportedMediaType())
        .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any(), any());
    verify(idempotency, never()).store(anyString(), any());
  }

  @Test
  void anOpOutsideTheSchemaIsRefusedBeforeTheRelay() throws Exception {
    post("/exchange/v1/me/blueprints/changes", "{\"ops\":[{\"op\":\"rename\"}]}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("SCHEMA_INVALID"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any(), any());
  }

  @Test
  void aHeldBackMassChangeIsStagedForTheMembersConfirmation() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any(), any()))
        .thenReturn(
            new ExchangeRelay.Result(
                409, null, "MASS_CHANGE_CONFIRMATION_REQUIRED", "40 removals in 24 hours."));
    when(stagingService.stageMassChange(eq("versekit"), eq(member), anyString(), anyLong()))
        .thenReturn(new HandoffStagingService.Staged("hid-1", "ingest:handoff:x:hid-1", 321L));
    when(stagingService.stagedBytes(eq(HandoffKind.MASS_CHANGE), anyString())).thenReturn(321L);
    double before = staged();
    Instant start = Instant.now();

    post("/exchange/v1/me/blueprints/changes", ADD)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("MASS_CHANGE_CONFIRMATION_REQUIRED"))
        .andExpect(jsonPath("$.detail").value("40 removals in 24 hours."))
        .andExpect(
            jsonPath("$.confirmationUrl")
                .value("http://localhost:18081/connected-apps/confirm?handoff=hid-1"));

    ArgumentCaptor<String> staged = ArgumentCaptor.forClass(String.class);
    verify(stagingService).stageMassChange(eq("versekit"), eq(member), staged.capture(), anyLong());
    assertThat(MAPPER.readTree(staged.getValue()).get("clientId").stringValue())
        .isEqualTo("versekit");
    assertThat(MAPPER.readTree(staged.getValue()).get("resource").stringValue())
        .isEqualTo("blueprints");
    assertThat(MAPPER.readTree(staged.getValue()).at("/changeSet/ops/0/op").stringValue())
        .isEqualTo("add");
    Instant stagedAt =
        Instant.parse(MAPPER.readTree(staged.getValue()).get("stagedAt").stringValue());
    assertThat(stagedAt).isBetween(start, Instant.now());
    Instant deadline = context.getBean(IngestProperties.class).massChangeDeadline(stagedAt);
    var expiry = ArgumentCaptor.forClass(BudgetExpiry.class);
    verify(budget)
        .reserve(
            eq("versekit"),
            eq(member),
            startsWith(ExchangeBudget.PENDING_PREFIX),
            eq(321L),
            expiry.capture());
    verify(budget)
        .settle(
            eq("versekit"),
            eq(member),
            startsWith(ExchangeBudget.PENDING_PREFIX),
            eq(321L),
            eq("ingest:handoff:x:hid-1"),
            eq(321L),
            expiry.capture());
    assertThat(expiry.getAllValues())
        .allSatisfy(value -> assertThat(value.from(stagedAt.plusSeconds(5))).isEqualTo(deadline));
    assertThat(staged() - before).isEqualTo(1.0);
  }

  private void holdBlueprintChange() {
    when(relay.forward(any(), anyString(), any(), any(), any(), any()))
        .thenReturn(
            new ExchangeRelay.Result(
                409, null, "MASS_CHANGE_CONFIRMATION_REQUIRED", "40 removals in 24 hours."));
    when(stagingService.massChangeDigest(anyString(), eq("blueprints"), any()))
        .thenReturn("digest-1");
    when(stagingService.stageMassChange(eq("versekit"), eq(member), anyString(), anyLong()))
        .thenReturn(new HandoffStagingService.Staged("hid-1", "ingest:handoff:x:hid-1", 321L));
    when(stagingService.stagedBytes(eq(HandoffKind.MASS_CHANGE), anyString())).thenReturn(321L);
  }

  private enum ExpiryStep {
    HANDOFF,
    SETTLEMENT,
    DIGEST
  }

  @ParameterizedTest
  @EnumSource(ExpiryStep.class)
  void expiryDuringStagingReturnsNoConfirmationLink(ExpiryStep step) throws Exception {
    holdBlueprintChange();
    var failures =
        meterRegistry.counter(
            MetricNames.INGEST_HANDOFF_ERRORS,
            MetricNames.TAG_REASON,
            MetricNames.REASON_STAGING_UNAVAILABLE);
    double failuresBefore = failures.count();
    double stagedBefore = staged();
    var ttl = context.getBean(IngestProperties.class).massChangeTtl();
    var now = new AtomicReference<>(Instant.ofEpochMilli(System.currentTimeMillis()));
    Runnable expire = () -> now.updateAndGet(start -> start.plus(ttl));
    switch (step) {
      case HANDOFF ->
          when(stagingService.stageMassChange(eq("versekit"), eq(member), anyString(), anyLong()))
              .thenAnswer(_ -> {
                expire.run();
                return new HandoffStagingService.Staged("hid-1", "ingest:handoff:x:hid-1", 321L);
              });
      case SETTLEMENT ->
          when(budget.settle(
                  eq("versekit"),
                  eq(member),
                  startsWith(ExchangeBudget.PENDING_PREFIX),
                  anyLong(),
                  anyString(),
                  anyLong(),
                  any()))
              .thenAnswer(_ -> {
                expire.run();
                return true;
              });
      case DIGEST ->
          doAnswer(
                  _ -> {
                    expire.run();
                    return null;
                  })
              .when(stagingService)
              .rememberMassChange(eq("versekit"), eq(member), any(), any());
    }

    try (var clock = mockStatic(Instant.class, CALLS_REAL_METHODS)) {
      clock.when(Instant::now).thenAnswer(_ -> now.get());
      post("/exchange/v1/me/blueprints/changes", ADD)
          .andExpect(status().isServiceUnavailable())
          .andExpect(header().string("Retry-After", "60"))
          .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
          .andExpect(jsonPath("$.confirmationUrl").doesNotExist());
    }

    if (step == ExpiryStep.HANDOFF) {
      verify(budget)
          .release(eq("versekit"), eq(member), startsWith(ExchangeBudget.PENDING_PREFIX), eq(321L));
      verify(budget, never())
          .settle(
              anyString(),
              anyString(),
              startsWith(ExchangeBudget.PENDING_PREFIX),
              anyLong(),
              anyString(),
              anyLong(),
              any());
    }
    if (step != ExpiryStep.DIGEST) {
      verify(stagingService, never()).rememberMassChange(anyString(), anyString(), any(), any());
    }
    assertThat(staged() - stagedBefore).isZero();
    assertThat(failures.count() - failuresBefore).isEqualTo(1.0);
    verify(idempotency, never()).store(anyString(), any());
  }

  @Test
  void aHeldBackMassChangeRecordsItsDigestForAResend() throws Exception {
    holdBlueprintChange();

    post("/exchange/v1/me/blueprints/changes", ADD).andExpect(status().isConflict());

    verify(stagingService)
        .rememberMassChange(
            eq("versekit"),
            eq(member),
            eq(
                new HandoffStagingService.HeldMassChange(
                    "digest-1", "hid-1", "40 removals in 24 hours.")),
            any(Instant.class));
  }

  @Test
  void aResentHeldMassChangeGetsTheStagedLinkWithoutBeingRelayedOrStagedAgain() throws Exception {
    when(stagingService.massChangeDigest(anyString(), eq("stock"), any())).thenReturn("digest-1");
    when(stagingService.liveMassChange("versekit", member, "digest-1"))
        .thenReturn(
            new HandoffStagingService.HeldMassChange(
                "digest-1", "hid-1", "12 removals in 24 hours."));
    double stagedBefore = staged();
    double repeatedBefore = repeated();

    post("/exchange/v1/me/stock/changes", example("change-set--stockChangeSet/valid/set.json"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("MASS_CHANGE_CONFIRMATION_REQUIRED"))
        .andExpect(jsonPath("$.detail").value("12 removals in 24 hours."))
        .andExpect(
            jsonPath("$.confirmationUrl")
                .value("http://localhost:18081/connected-apps/confirm?handoff=hid-1"));

    verify(relay, never()).forward(any(), anyString(), any(), any(), any(), any());
    verify(relay, never()).forwardLarge(any(), anyString(), any(), any(), any(), any());
    verify(stagingService, never())
        .stageMassChange(anyString(), anyString(), anyString(), anyLong());
    verify(idempotency, never()).store(anyString(), any());
    assertThat(repeated() - repeatedBefore).isEqualTo(1.0);
    assertThat(staged() - stagedBefore).isZero();
  }

  @Test
  void aDryRunNeverLooksForAStagedMassChange() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any(), any())).thenReturn(ok(RESULT));
    String dryRun = ADD.replace("{\"ops\"", "{\"dryRun\":true,\"ops\"");

    post("/exchange/v1/me/blueprints/changes", dryRun).andExpect(status().isOk());

    verify(stagingService, never()).massChangeDigest(anyString(), anyString(), any());
    verify(stagingService, never()).liveMassChange(anyString(), anyString(), anyString());
  }

  @Test
  void aMassChangeWhoseStagedFormIsTooLargeIsRefusedWith413AndNotCached() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any(), any()))
        .thenReturn(new ExchangeRelay.Result(409, null, "MASS_CHANGE_CONFIRMATION_REQUIRED", ""));
    when(stagingService.stagedBytes(eq(HandoffKind.MASS_CHANGE), anyString()))
        .thenReturn(100_000_000L);

    post("/exchange/v1/me/blueprints/changes", ADD)
        .andExpect(status().isContentTooLarge())
        .andExpect(jsonPath("$.code").value("BATCH_TOO_LARGE"));

    verify(stagingService, never())
        .stageMassChange(anyString(), anyString(), anyString(), anyLong());
    verify(idempotency, never()).store(anyString(), any());
  }

  @Test
  void aFullBudgetRefusesTheStagingWithRetryAfter() throws Exception {
    when(relay.forward(any(), anyString(), any(), any(), any(), any()))
        .thenReturn(new ExchangeRelay.Result(409, null, "MASS_CHANGE_CONFIRMATION_REQUIRED", ""));
    when(budget.reserve(anyString(), anyString(), anyString(), anyLong(), any()))
        .thenReturn(true, false);
    when(budget.retryAfterSeconds(anyString(), anyString(), anyLong())).thenReturn(777L);

    post("/exchange/v1/me/blueprints/changes", ADD)
        .andExpect(status().isServiceUnavailable())
        .andExpect(header().string("Retry-After", "777"))
        .andExpect(jsonPath("$.code").value("EXCHANGE_BUDGET_EXHAUSTED"));

    verify(stagingService, never())
        .stageMassChange(anyString(), anyString(), anyString(), anyLong());
    verify(quotas).refundCounted(any());
  }

  @Test
  void eachChangeRouteNeedsItsWriteCapability() throws Exception {
    grant(Set.of("exchange.connect", "exchange.blueprints.write"));

    post("/exchange/v1/me/ships/changes", example("change-set--shipChangeSet/valid/remove.json"))
        .andExpect(status().isForbidden());
    post(
            "/exchange/v1/me/loaners/changes",
            example("change-set--loanerChangeSet/valid/update-hide-show.json"))
        .andExpect(status().isForbidden());

    verify(relay, never()).forward(any(), anyString(), any(), any(), any(), any());
  }

  /**
   * Reads the staged mass-change counter of the test client.
   *
   * @return its count
   */
  private double staged() {
    return meterRegistry
        .counter(MetricNames.EXCHANGE_MASS_CHANGES_STAGED, MetricNames.TAG_CLIENT_ID, "versekit")
        .count();
  }

  /**
   * Reads the repeated mass-change counter of the test client.
   *
   * @return its count
   */
  private double repeated() {
    return meterRegistry
        .counter(MetricNames.EXCHANGE_MASS_CHANGES_REPEATED, MetricNames.TAG_CLIENT_ID, "versekit")
        .count();
  }

  /**
   * Sets what the registry grants the client.
   *
   * @param capabilities the granted capabilities
   */
  private void grant(@NotNull Set<String> capabilities) {
    when(registryReader.current())
        .thenReturn(ExchangeTestSupport.registryWithLimits(capabilities, "2.0.0", 120));
  }

  /**
   * Posts a change set with a fresh DPoP proof and an idempotency key.
   *
   * @param path the route
   * @param json the change set
   * @return the result
   * @throws Exception if the request fails
   */
  private ResultActions post(@NotNull String path, @NotNull String json) throws Exception {
    return ExchangeTestSupport.call(
        mockMvc, key, TOKEN, HttpMethod.POST, path, json, "VerseKit/2.1.0");
  }

  /**
   * Posts a change set with a fresh DPoP proof under the given idempotency key.
   *
   * @param path the route
   * @param json the change set
   * @param idempotencyKey the idempotency key
   * @return the result
   * @throws Exception if the request fails
   */
  private ResultActions post(
      @NotNull String path, @NotNull String json, @NotNull String idempotencyKey) throws Exception {
    return ExchangeTestSupport.call(
        mockMvc, key, TOKEN, HttpMethod.POST, path, json, "VerseKit/2.1.0", idempotencyKey);
  }

  /**
   * Builds an org-stock change set of book-outs.
   *
   * @param count the number of ops
   * @return the body
   */
  private static @NotNull String bookOuts(int count) {
    StringBuilder body = new StringBuilder("{\"ops\":[");
    for (int i = 0; i < count; i++) {
      body.append(i == 0 ? "" : ",")
          .append("{\"op\":\"book-out\",\"unit\":\"u\",\"entry\":\"e")
          .append(i)
          .append("\",\"version\":0,\"quantity\":{\"amount\":1,\"unit\":\"SCU\"}}");
    }
    return body.append("]}").toString();
  }

  /**
   * Builds a blueprint change set of removals.
   *
   * @param count the number of ops
   * @return the body
   */
  private static @NotNull String removals(int count) {
    StringBuilder body = new StringBuilder("{\"ops\":[");
    for (int i = 0; i < count; i++) {
      body.append(i == 0 ? "" : ",")
          .append("{\"op\":\"remove\",\"key\":\"k")
          .append(i)
          .append("\"}");
    }
    return body.append("]}").toString();
  }
}
