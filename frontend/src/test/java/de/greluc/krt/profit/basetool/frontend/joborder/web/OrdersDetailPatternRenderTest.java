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

package de.greluc.krt.profit.basetool.frontend.joborder.web;

import static de.greluc.krt.profit.basetool.frontend.support.JobOrderDtoFixtures.jobOrder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.MaterialDto;
import de.greluc.krt.profit.basetool.frontend.joborder.model.JobOrderDto;
import de.greluc.krt.profit.basetool.frontend.joborder.model.JobOrderHandoverDto;
import de.greluc.krt.profit.basetool.frontend.joborder.model.JobOrderHandoverGiverDto;
import de.greluc.krt.profit.basetool.frontend.joborder.model.JobOrderHandoverItemDto;
import de.greluc.krt.profit.basetool.frontend.joborder.model.JobOrderItemDto;
import de.greluc.krt.profit.basetool.frontend.joborder.model.JobOrderMaterialDto;
import de.greluc.krt.profit.basetool.frontend.joborder.model.JobOrderMoneyView;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.LayoutContextLoader;
import de.greluc.krt.profit.basetool.frontend.kernel.model.GameItemReferenceDto;
import de.greluc.krt.profit.basetool.frontend.support.CapabilityStubs;
import de.greluc.krt.profit.basetool.frontend.support.LayoutResponses;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.oidc.IdTokenClaimNames;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Renders the order detail page on the detail pattern (REQ-UI-027, REQ-ORDERS-026): the back-link
 * page head with the translated status badge, the delivered-against-required progress head, the
 * tabs filtered per order kind with the empty ones hidden, one primary action per tab, and the
 * complete requester read (REQ-ORDERS-023).
 */
@SpringBootTest
class OrdersDetailPatternRenderTest {

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  /** Builds the MockMvc and offers the job-order area through the layout capabilities. */
  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    when(backendApiClient.get(LayoutResponses.PATH, LayoutContextLoader.MeLayoutResponse.class))
        .thenReturn(LayoutResponses.capabilities(true, true, true));
  }

  /** A material order shows the head, the progress, its four tabs and one action per tab. */
  @Test
  void materialOrderRendersTheDetailPattern() throws Exception {
    CapabilityStubs.logistician(backendApiClient);
    UUID orderId = UUID.randomUUID();
    MaterialDto titanium = material("Titanium");
    JobOrderDto order =
        order(
            orderId,
            "MATERIAL",
            "IN_PROGRESS",
            List.of(materialLine(titanium, 400.0, 100.0)),
            List.of(),
            List.of(handover(orderId, titanium, 100.0)),
            false);
    stubOrder(order);

    String html = render(orderId, "ROLE_LOGISTICIAN");

    assertThat(html)
        .contains("class=\"page-head\"")
        .containsPattern("class=\"page-eyebrow\" href=\"/orders\"")
        .contains("<span>Aufträge</span>")
        .contains("<h1>Auftrag #7</h1>")
        .containsPattern("id=\"order-status-badge\" class=\"status-badge status-active\"")
        .contains(">In Bearbeitung<")
        .doesNotContain(">IN_PROGRESS<")
        .doesNotContain("class=\"greeting")
        .doesNotContain("hud-box")
        .doesNotContain("Zurück zur Übersicht");
    assertThat(pageActions(html)).doesNotContain("btn--cta");

    assertThat(html)
        .contains("data-testid=\"order-progress\"")
        .contains("class=\"meter od-progress__meter\"")
        .contains("data-krtm-width=\"25\"")
        .contains("100,000")
        .contains("400,000");

    assertThat(tabOrder(html))
        .containsExactly("tab-materials", "tab-handovers", "tab-assignees")
        .doesNotContain("tab-items", "tab-aggregated", "tab-item-handovers");
    assertThat(html)
        .contains("class=\"data-table data-table--stack od-table\"")
        .contains("class=\"cell-status\"")
        .contains(">Fehlend<")
        .contains(">Gefordert<", ">Übergeben<", "data-testid=\"order-material-handed-over\"");
    String editForm = editForm(html);
    assertThat(editForm)
        .as("a line with handovers shows its credit as the minimum")
        .contains("data-handed-over=\"100.0\"", "data-testid=\"order-edit-handed-over-hint\"")
        .contains("Bereits übergeben: 100,000");
    assertThat(editForm.split("remove-material-btn\"", -1))
        .as("only the blank row template offers removal, the credited line does not")
        .hasSize(2);

    String handovers = section(html, "id=\"pane-handovers\"");
    assertThat(handovers.split("btn--cta", -1)).hasSize(2);
    assertThat(handovers)
        .contains("data-testid=\"order-handover-open\"")
        .contains("data-testid=\"order-handover-row\"");
    assertThat(section(html, "id=\"pane-assignees\"")).contains("data-testid=\"empty-state\"");
    assertThat(html)
        .containsPattern("<dialog[^>]*id=\"handover-modal\"")
        .contains("data-testid=\"order-handover-submit\"");

    try (InputStream template =
        getClass().getResourceAsStream("/templates/joborder/orders-detail.html")) {
      assertThat(template).isNotNull();
      assertThat(new String(template.readAllBytes(), StandardCharsets.UTF_8))
          .as("the template carries no migrated krtm class")
          .doesNotContainPattern("class=\"[^\"]*krtm-");
    }
  }

  /**
   * A material handover names its handing-over member in the history, and the dialog offers the
   * processing unit's members as a required choice (REQ-ORDERS-079).
   */
  @Test
  void theMaterialHandoverNamesItsHandingOverMember() throws Exception {
    CapabilityStubs.logistician(backendApiClient);
    UUID orderId = UUID.randomUUID();
    MaterialDto titanium = material("Titanium");
    stubOrder(
        order(
            orderId,
            "MATERIAL",
            "IN_PROGRESS",
            List.of(materialLine(titanium, 400.0, 100.0)),
            List.of(),
            List.of(handover(orderId, titanium, 100.0)),
            false));
    UUID giver = UUID.randomUUID();
    when(backendApiClient.get(
            eq("/api/v1/orders/{id}/handover-givers"),
            org.mockito.ArgumentMatchers
                .<ParameterizedTypeReference<List<JobOrderHandoverGiverDto>>>any(),
            eq(orderId)))
        .thenReturn(List.of(new JobOrderHandoverGiverDto(giver, "Ada")));

    String html = render(orderId, "ROLE_LOGISTICIAN");

    assertThat(section(html, "id=\"pane-handovers\""))
        .contains(">Übergebender<")
        .containsPattern("data-testid=\"handover-giver\"[^>]*>Giver<");
    assertThat(html)
        .containsPattern("<select[^>]*id=\"handingOverUserId\"[^>]*required")
        .containsPattern("<option value=\"" + giver + "\"[^>]*>Ada</option>")
        .doesNotContain("data-testid=\"handover-giver-none\"");
  }

  /** Without a member to choose, the dialog says the processing unit has none. */
  @Test
  void theHandoverDialogSaysWhenTheProcessingUnitHasNoMember() throws Exception {
    CapabilityStubs.logistician(backendApiClient);
    UUID orderId = UUID.randomUUID();
    MaterialDto titanium = material("Titanium");
    stubOrder(
        order(
            orderId,
            "MATERIAL",
            "IN_PROGRESS",
            List.of(materialLine(titanium, 400.0)),
            List.of(),
            List.of(),
            false));

    assertThat(render(orderId, "ROLE_LOGISTICIAN"))
        .contains("data-testid=\"handover-giver-none\"")
        .contains("Die bearbeitende Einheit hat keine aktiven Mitglieder");
  }

  /** An item order for a member shows its item tabs and hides the empty handover tab. */
  @Test
  void itemOrderFiltersTheTabsAndHidesEmptyOnes() throws Exception {
    UUID orderId = UUID.randomUUID();
    JobOrderItemDto line =
        new JobOrderItemDto(
            UUID.randomUUID(),
            new GameItemReferenceDto(UUID.randomUUID(), "A03 Sniper Rifle", "WEAPON"),
            null,
            4,
            2,
            1,
            null,
            List.of(),
            false,
            1L);
    stubOrder(order(orderId, "ITEM", "OPEN", List.of(), List.of(line), List.of(), true));

    String html = render(orderId, "ROLE_KRT_MEMBER");

    assertThat(html)
        .containsPattern("id=\"order-status-badge\" class=\"status-badge status-planned\"")
        .contains(">Offen<")
        .contains("data-krtm-width=\"25\"");
    assertThat(tabOrder(html))
        .containsExactly("tab-items", "tab-aggregated", "tab-item-handovers", "tab-assignees")
        .doesNotContain("tab-materials", "tab-handovers");
    assertThat(html)
        .containsPattern("id=\"tab-aggregated\"[^>]*hidden=\"hidden\"")
        .containsPattern("id=\"tab-item-handovers\"[^>]*hidden=\"hidden\"")
        .doesNotContain("data-testid=\"item-handover-open\"")
        .doesNotContain("data-trigger=\"od-open-production\"");
  }

  /** An ordinary requester reads order progress and assignees without processing controls. */
  @Test
  void requesterReadsCompleteProgressWithoutProcessingOrEnrollmentControls() throws Exception {
    UUID orderId = UUID.randomUUID();
    stubOrder(
        order(
            orderId,
            "MATERIAL",
            "OPEN",
            List.of(materialLine(material("Titanium"), 300.0)),
            List.of(),
            List.of(),
            true));

    String html = render(orderId, "ROLE_KRT_MEMBER");

    assertThat(tabOrder(html)).containsExactly("tab-materials", "tab-handovers", "tab-assignees");
    assertThat(html)
        .contains("data-testid=\"order-progress\"")
        .contains("id=\"order-handovers-results\"")
        .contains("id=\"assignees-section\"")
        .contains("/orders/" + orderId + "/material-collection")
        .doesNotContain("data-trigger=\"oa-add-me\"")
        .doesNotContain("id=\"status-select\"")
        .doesNotContain("id=\"order-menu\"")
        .doesNotContain("data-modal-id=\"edit-modal\"");
  }

  /** Renders the requester cancellation with its own version and without processing controls. */
  @Test
  void requesterCanCancelWithTheLifecycleVersion() throws Exception {
    UUID orderId = UUID.randomUUID();
    stubOrder(
        orderJson(
            """
            {
              "id": "%s",
              "displayId": 7,
              "type": "MATERIAL",
              "status": "OPEN",
              "version": 17,
              "lifecycleVersion": 8,
              "canCancel": true,
              "canEditAsRequester": true
            }
            """
                .formatted(orderId)));

    assertThat(render(orderId, "ROLE_KRT_MEMBER"))
        .containsPattern("data-testid=\"order-cancel\"[^>]*data-version=\"8\"")
        .doesNotContain("id=\"status-select\"")
        .doesNotContain("data-testid=\"order-reopen\"");
  }

  /** The material edit form echoes the order version and the comment version beside it. */
  @Test
  void materialEditFormEchoesTheOrderAndTheCommentVersion() throws Exception {
    UUID orderId = UUID.randomUUID();
    stubOrder(
        orderJson(
            """
            {
              "id": "%s",
              "displayId": 7,
              "type": "MATERIAL",
              "status": "OPEN",
              "version": 17,
              "commentVersion": 4,
              "canEditAsRequester": true
            }
            """
                .formatted(orderId)));

    assertThat(editForm(render(orderId, "ROLE_KRT_MEMBER")))
        .containsPattern("name=\"version\"[^>]*value=\"17\"")
        .containsPattern("name=\"commentVersion\"[^>]*value=\"4\"");
  }

  /** The refreshed money section carries the contact version and the comment version. */
  @Test
  void moneyFragmentEchoesTheContactAndTheCommentVersion() throws Exception {
    UUID order = UUID.randomUUID();
    stubOrder(
        orderJson(
            """
            {
              "id": "%s",
              "displayId": 7,
              "type": "AUEC",
              "status": "IN_PROGRESS",
              "handle": "Contact",
              "comment": "Note",
              "commentVersion": 5
            }
            """
                .formatted(order)));
    JobOrderMoneyView money =
        JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build()
            .readValue(
                """
                {
                  "target":"500000","targetVersion":2,"provided":"0","holdings":"0",
                  "netHandedOver":"0","remaining":"500000","fees":"0","overpaid":"0",
                  "responsibilityValid":true,"canEditInformation":true,"informationVersion":3,
                  "history":[],"targetChanges":[],"recipients":[],"holderIdentityHistory":[],
                  "returnableRecipientIds":[],"holders":[],"linkedAttempts":[]
                }
                """,
                JobOrderMoneyView.class);
    when(backendApiClient.get(
            eq("/api/v1/orders/{id}/money"), eq(JobOrderMoneyView.class), eq(order)))
        .thenReturn(money);

    String html =
        mockMvc
            .perform(
                get("/orders/{id}", order)
                    .param("fragment", "money")
                    .header("Accept-Language", "de")
                    .with(authentication(token("ROLE_KRT_MEMBER"))))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("data-information-version=\"3\"", "data-comment-version=\"5\"")
        .contains("data-handle=\"Contact\"", "data-comment=\"Note\"");
  }

  @Test
  void moneyFragmentShowsTheWaitingPaymentAndTheAvailableBalanceSeparately() throws Exception {
    UUID order = UUID.randomUUID();
    UUID holder = UUID.randomUUID();
    UUID accountHolding = UUID.randomUUID();
    UUID bankAccount = UUID.randomUUID();
    stubOrder(order(order, "AUEC", "IN_PROGRESS", List.of(), List.of(), List.of(), true));
    JobOrderMoneyView money =
        JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build()
            .readValue(
                """
                {
                  "target":"500000","targetVersion":0,"provided":"800000","holdings":"800000",
                  "netHandedOver":"0","remaining":"500000","fees":"0","overpaid":"0",
                  "responsibilityValid":true,"history":[],"targetChanges":[],"recipients":[],
                  "holderIdentityHistory":[],"returnableRecipientIds":[],
                  "holders":[{"id":"%s","displayName":"Alex","amount":"600000",
                              "availableAmount":"97500","version":2}],
                  "accountHoldings":[{"id":"%s","bankAccountId":"%s","amount":"200000",
                                      "availableAmount":"175000","version":3}],
                  "linkedAttempts":[{"operationId":"%s","holderId":"%s","amount":"500000",
                     "bankHandling":true,"recordedAt":"2026-11-11T11:00:00Z","holderName":"Alex",
                     "actorName":"Sam","recipientName":"Mika & Jo","kind":"HANDOVER",
                     "fee":"2500","provision":"0","corrections":[],"state":"WAITING",
                     "linkedRevision":1,"actualPayment":true,"actualFee":"2500","feeFunding":"ORDER"},
                    {"operationId":"%s","accountHoldingId":"%s","amount":"25000",
                     "bankHandling":true,"recordedAt":"2026-11-11T11:00:00Z","actorName":"Kim",
                     "kind":"PURPOSE_HANDOVER","fee":"0","provision":"0","corrections":[],
                     "state":"WAITING","linkedRevision":1,"actualPayment":false}]
                }
                """
                    .formatted(
                        holder,
                        accountHolding,
                        bankAccount,
                        UUID.randomUUID(),
                        holder,
                        UUID.randomUUID(),
                        accountHolding),
                JobOrderMoneyView.class);
    when(backendApiClient.get(
            eq("/api/v1/orders/{id}/money"), eq(JobOrderMoneyView.class), eq(order)))
        .thenReturn(money);

    String html =
        mockMvc
            .perform(
                get("/orders/{id}", order)
                    .param("fragment", "money")
                    .header("Accept-Language", "de")
                    .with(authentication(token("ROLE_KRT_MEMBER"))))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(html)
        .contains("data-testid=\"order-money-linked-attempt\"", "Wartet auf Bankbestätigung")
        .contains("Spielzahlung gemeldet", "Mika &amp; Jo")
        .contains("Gebucht: 600.000 aUEC", "Verfügbar: 97.500 aUEC")
        .contains("data-testid=\"order-money-account-holding\"", "Erfasst von: Kim")
        .contains("Übergabe an ein Empfängerkonto")
        .contains("Gebucht: 200.000 aUEC", "Verfügbar: 175.000 aUEC")
        .contains("Gebühr aus Auftragsmitteln: 2.500 aUEC")
        .doesNotContain(bankAccount.toString(), "data-testid=\"order-money-history-entry\"");
  }

  @Test
  void moneyFragmentNamesThePatchChangeBehindAShortageAndACancelledAttempt() throws Exception {
    UUID order = UUID.randomUUID();
    UUID holder = UUID.randomUUID();
    UUID accountHolding = UUID.randomUUID();
    stubOrder(order(order, "AUEC", "IN_PROGRESS", List.of(), List.of(), List.of(), true));
    JobOrderMoneyView money =
        JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build()
            .readValue(
                """
                {
                  "target":"500000","targetVersion":0,"provided":"800000","holdings":"0",
                  "netHandedOver":"0","remaining":"500000","fees":"0","overpaid":"0",
                  "responsibilityValid":true,"targetChanges":[],"recipients":[],
                  "holderIdentityHistory":[],"returnableRecipientIds":[],"holders":[],
                  "history":[{"operationId":"%s","holderId":"%s","amount":"600000",
                     "bankHandling":false,"recordedAt":"2026-11-11T11:00:00Z","holderName":"Alex",
                     "kind":"SHORTAGE","fee":"0","provision":"0","corrections":[],
                     "state":"POSTED","patchLabel":"4.4"},
                    {"operationId":"%s","accountHoldingId":"%s","amount":"200000",
                     "bankHandling":false,"recordedAt":"2026-11-11T11:00:00Z",
                     "kind":"SHORTAGE","fee":"0","provision":"0","corrections":[],
                     "state":"POSTED","patchLabel":"4.4"}],
                  "linkedAttempts":[{"operationId":"%s","holderId":"%s","amount":"100000",
                     "bankHandling":true,"recordedAt":"2026-11-10T11:00:00Z","holderName":"Alex",
                     "actorName":"Sam","kind":"PROVISION","fee":"0","provision":"100000",
                     "corrections":[],"state":"CANCELLED","linkedRevision":1,
                     "actualPayment":false,"patchLabel":"4.4"}]
                }
                """
                    .formatted(
                        UUID.randomUUID(),
                        holder,
                        UUID.randomUUID(),
                        accountHolding,
                        UUID.randomUUID(),
                        holder),
                JobOrderMoneyView.class);
    when(backendApiClient.get(
            eq("/api/v1/orders/{id}/money"), eq(JobOrderMoneyView.class), eq(order)))
        .thenReturn(money);

    String html =
        mockMvc
            .perform(
                get("/orders/{id}", order)
                    .param("fragment", "money")
                    .header("Accept-Language", "de")
                    .with(authentication(token("ROLE_KRT_MEMBER"))))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(html)
        .contains("600.000 aUEC als Fehlbetrag erfasst", "Geldhalter: Alex · Patchwechsel 4.4")
        .contains("200.000 aUEC als Fehlbetrag erfasst", ">Patchwechsel 4.4<")
        .contains("Bankantrag storniert", "Durch Patchwechsel 4.4 storniert")
        .doesNotContain("Name nicht verfügbar");
  }

  /**
   * A holding on a visible Bank account carries the account's name, a hidden one keeps its position
   * label, and a decided linked attempt names the staff member who decided it.
   */
  @Test
  void moneyFragmentNamesTheBankAccountOfAHoldingAndWhoDecidedALinkedAttempt() throws Exception {
    UUID order = UUID.randomUUID();
    UUID holder = UUID.randomUUID();
    UUID visibleAccount = UUID.randomUUID();
    stubOrder(order(order, "AUEC", "IN_PROGRESS", List.of(), List.of(), List.of(), true));
    JobOrderMoneyView money =
        JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build()
            .readValue(
                """
                {
                  "target":"500000","targetVersion":0,"provided":"300000","holdings":"300000",
                  "netHandedOver":"0","remaining":"500000","fees":"0","overpaid":"0",
                  "responsibilityValid":true,"history":[],"targetChanges":[],"recipients":[],
                  "holderIdentityHistory":[],"returnableRecipientIds":[],"holders":[],
                  "accountHoldings":[{"id":"%s","bankAccountId":"%s","bankAccountName":"KRT Kasse",
                                      "amount":"200000","availableAmount":"200000","version":1},
                                     {"id":"%s","amount":"100000","availableAmount":"100000",
                                      "version":1}],
                  "linkedAttempts":[{"operationId":"%s","holderId":"%s","amount":"200000",
                     "bankHandling":true,"recordedAt":"2026-11-11T11:00:00Z","holderName":"Alex",
                     "actorName":"Sam","kind":"PROVISION","fee":"0","provision":"200000",
                     "corrections":[],"state":"POSTED","linkedRevision":1,"actualPayment":false,
                     "decisionActorName":"Rene"},
                    {"operationId":"%s","holderId":"%s","amount":"50000",
                     "bankHandling":true,"recordedAt":"2026-11-11T12:00:00Z","holderName":"Alex",
                     "actorName":"Sam","kind":"PROVISION","fee":"0","provision":"50000",
                     "corrections":[],"state":"REJECTED","linkedRevision":1,"actualPayment":false,
                     "decisionActorName":"Toni"},
                    {"operationId":"%s","holderId":"%s","amount":"75000",
                     "bankHandling":true,"recordedAt":"2026-11-11T13:00:00Z","holderName":"Alex",
                     "actorName":"Sam","kind":"PROVISION","fee":"0","provision":"75000",
                     "corrections":[],"state":"WAITING","linkedRevision":1,"actualPayment":false}]
                }
                """
                    .formatted(
                        UUID.randomUUID(),
                        visibleAccount,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        holder,
                        UUID.randomUUID(),
                        holder,
                        UUID.randomUUID(),
                        holder),
                JobOrderMoneyView.class);
    when(backendApiClient.get(
            eq("/api/v1/orders/{id}/money"), eq(JobOrderMoneyView.class), eq(order)))
        .thenReturn(money);

    String html = fragment(order, "money");

    assertThat(html)
        .contains("data-holding-label=\"KRT Kasse\"", ">KRT Kasse<")
        .contains("data-holding-label=\"Sammelposition 2 des Auftrags\"")
        .contains("Gebucht von: Rene", "Abgelehnt von: Toni")
        .doesNotContain(visibleAccount.toString(), "Sammelposition 1 des Auftrags");
    assertThat(html.split("data-testid=\"order-money-linked-attempt-decider\"", -1)).hasSize(3);
  }

  /**
   * A holder at zero aUEC keeps its row for the dialogs' receiving choices but is hidden and not
   * marked funded, and the holder card hides once no holder holds money.
   */
  @Test
  void moneyOverviewHidesHoldersWithoutBalance() throws Exception {
    UUID order = UUID.randomUUID();
    UUID funded = UUID.randomUUID();
    UUID empty = UUID.randomUUID();
    stubOrder(order(order, "AUEC", "IN_PROGRESS", List.of(), List.of(), List.of(), true));
    String template =
        """
        {
          "target":"1000000","targetVersion":0,"provided":"1000000","holdings":"%s",
          "netHandedOver":"0","remaining":"1000000","fees":"0","overpaid":"0",
          "responsibilityValid":true,"targetChanges":[],"recipients":[],"history":[],
          "holderIdentityHistory":[],"returnableRecipientIds":[],"linkedAttempts":[],
          "holders":[{"id":"%s","userId":"%s","displayName":"Alex","amount":"%s",
                      "availableAmount":"%s","version":1},
                     {"id":"%s","displayName":"Robin","amount":"0",
                      "availableAmount":"0","version":1}]
        }
        """;
    var mapper =
        JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
    UUID account = UUID.randomUUID();
    when(backendApiClient.get(
            eq("/api/v1/orders/{id}/money"), eq(JobOrderMoneyView.class), eq(order)))
        .thenReturn(
            mapper.readValue(
                template.formatted("500000", funded, account, "500000", "500000", empty),
                JobOrderMoneyView.class),
            mapper.readValue(
                template.formatted("0", funded, account, "0", "0", empty),
                JobOrderMoneyView.class));

    String partly = fragment(order, "money");
    String none = fragment(order, "money");
    String hiddenCard =
        "<section class=\"card\"(?=[^>]*aria-labelledby=\"order-money-holders\")[^>]*\\shidden=";

    assertThat(partly)
        .containsPattern("data-money-holder=\"" + funded + "\"[^>]*data-funded=\"true\"")
        .containsPattern("data-money-holder=\"" + empty + "\"[^>]*data-funded=\"false\" hidden")
        .containsPattern("<section class=\"card\"[^>]*aria-labelledby=\"order-money-holders\"")
        .doesNotContainPattern(hiddenCard);
    assertThat(none).containsPattern(hiddenCard);
  }

  /**
   * The overview marks only the accountless holder, the dialogs' choices keep both labels, and two
   * equal provisions carry their own holder in the facts the correction dialog names them by.
   */
  @Test
  void moneyOverviewMarksOnlyAccountlessHoldersAndNamesEachProvisionsHolder() throws Exception {
    UUID order = UUID.randomUUID();
    UUID linked = UUID.randomUUID();
    UUID accountless = UUID.randomUUID();
    stubOrder(order(order, "AUEC", "IN_PROGRESS", List.of(), List.of(), List.of(), true));
    JobOrderMoneyView money =
        JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build()
            .readValue(
                """
                {
                  "target":"1000000","targetVersion":0,"provided":"1000000","holdings":"1000000",
                  "netHandedOver":"0","remaining":"1000000","fees":"0","overpaid":"0",
                  "responsibilityValid":true,"targetChanges":[],"recipients":[],
                  "holderIdentityHistory":[],"returnableRecipientIds":[],"linkedAttempts":[],
                  "holders":[{"id":"%s","userId":"%s","displayName":"Alex","amount":"500000",
                              "availableAmount":"500000","version":1},
                             {"id":"%s","displayName":"Robin","amount":"500000",
                              "availableAmount":"500000","version":1}],
                  "history":[{"operationId":"%s","holderId":"%s","amount":"500000",
                     "bankHandling":false,"recordedAt":"2026-11-11T11:00:00Z","holderName":"Alex",
                     "actorName":"Sam","kind":"PROVISION","fee":"0","provision":"0",
                     "corrections":[],"state":"POSTED"},
                    {"operationId":"%s","holderId":"%s","amount":"500000",
                     "bankHandling":false,"recordedAt":"2026-11-11T12:00:00Z","holderName":"Robin",
                     "actorName":"Sam","kind":"PROVISION","fee":"0","provision":"0",
                     "corrections":[],"state":"POSTED"}]
                }
                """
                    .formatted(
                        linked,
                        UUID.randomUUID(),
                        accountless,
                        UUID.randomUUID(),
                        linked,
                        UUID.randomUUID(),
                        accountless),
                JobOrderMoneyView.class);
    when(backendApiClient.get(
            eq("/api/v1/orders/{id}/money"), eq(JobOrderMoneyView.class), eq(order)))
        .thenReturn(money);

    String html = fragment(order, "money");

    assertThat(html.split(">Ohne Basetool-Konto<", -1)).hasSize(2);
    assertThat(html)
        .contains("data-holder-label=\"Alex\"", "data-holder-label=\"Robin (ohne Basetool-Konto)\"")
        .doesNotContain("mit Basetool-Konto", ">Robin (ohne Basetool-Konto)<")
        .containsPattern(
            "class=\"od-ledger__facts\">\\s*<li>Geldhalter: Alex · Erfasst von: Sam</li>")
        .containsPattern(
            "class=\"od-ledger__facts\">\\s*<li>Geldhalter: Robin · Erfasst von: Sam</li>");
  }

  /** A correction shows its escaped reason in the history, and the dialog requires one. */
  @Test
  void moneyHistoryShowsTheCorrectionReasonAndTheDialogRequiresOne() throws Exception {
    UUID order = UUID.randomUUID();
    stubOrder(order(order, "AUEC", "IN_PROGRESS", List.of(), List.of(), List.of(), true));
    JobOrderMoneyView money =
        JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build()
            .readValue(
                """
                {
                  "target":"1000000","targetVersion":0,"provided":"400000","holdings":"400000",
                  "netHandedOver":"0","remaining":"1000000","fees":"0","overpaid":"0",
                  "responsibilityValid":true,"targetChanges":[],"recipients":[],
                  "holderIdentityHistory":[],"returnableRecipientIds":[],"linkedAttempts":[],
                  "holders":[],
                  "history":[{"operationId":"%s","amount":"0","bankHandling":false,
                     "recordedAt":"2026-11-12T11:00:00Z","actorName":"Sam","kind":"CORRECTION",
                     "fee":"0","provision":"0","corrections":[],"state":"POSTED",
                     "correctionReason":"Im Spiel waren es <400.000> aUEC"}]
                }
                """
                    .formatted(UUID.randomUUID()),
                JobOrderMoneyView.class);
    when(backendApiClient.get(
            eq("/api/v1/orders/{id}/money"), eq(JobOrderMoneyView.class), eq(order)))
        .thenReturn(money);

    assertThat(fragment(order, "money"))
        .contains(
            "data-testid=\"order-money-history-correction-reason\"",
            "Grund: Im Spiel waren es &lt;400.000&gt; aUEC")
        .doesNotContain("<400.000>");
    assertThat(render(order, "ROLE_KRT_MEMBER"))
        .containsPattern("name=\"reason\"[^>]*required[^>]*maxlength=\"1000\"")
        .contains(">Grund der Korrektur<");
  }

  /** A cancelled order retains its recorded handover without an active fulfillment action. */
  @Test
  void cancelledOrderKeepsHandoverHistoryWithoutRecordingControls() throws Exception {
    CapabilityStubs.logistician(backendApiClient);
    UUID orderId = UUID.randomUUID();
    MaterialDto titanium = material("Titanium");
    stubOrder(
        order(
            orderId,
            "MATERIAL",
            "CANCELLED",
            List.of(materialLine(titanium, 400.0, 100.0)),
            List.of(),
            List.of(handover(orderId, titanium, 100.0)),
            false));

    assertThat(render(orderId, "ROLE_LOGISTICIAN"))
        .contains("data-testid=\"order-handover-row\"", "data-testid=\"order-progress\"")
        .doesNotContain("data-testid=\"order-handover-open\"", "id=\"handover-form\"");
  }

  /** Displays permitted Staffel support actions and keeps ended participation visible. */
  @Test
  void supportActionsFollowTheBackendProjection() throws Exception {
    UUID orderId = UUID.randomUUID();
    stubOrder(order(orderId, "MATERIAL", "OPEN", List.of(), List.of(), List.of(), true));
    String support =
        """
        {
          "participations": [
            {
              "id": "00000000-0000-0000-0000-000000000001",
              "unit": {
                "orgUnitId": "00000000-0000-0000-0000-000000000011",
                "orgUnitName": "Own support",
                "orgUnitShorthand": "OWN",
                "kind": "SQUADRON"
              },
              "version": 9, "active": true, "canWithdraw": true
            },
            {
              "id": "00000000-0000-0000-0000-000000000002",
              "unit": {
                "orgUnitId": "00000000-0000-0000-0000-000000000012",
                "orgUnitName": "Past support",
                "orgUnitShorthand": "PAST",
                "kind": "SQUADRON"
              },
              "version": 17, "active": false, "canWithdraw": false
            }
          ],
          "enrollmentOptions": [
            {
              "orgUnitId": "00000000-0000-0000-0000-000000000013",
              "orgUnitName": "Joining Staffel",
              "orgUnitShorthand": "JOIN",
              "kind": "SQUADRON"
            }
          ]
        }
        """;
    when(backendApiClient.get(
            eq("/api/v1/orders/{id}/participations"),
            org.mockito.ArgumentMatchers.<Class<Object>>any(),
            eq(orderId)))
        .thenAnswer(call ->
            JsonMapper.builder().build().readValue(support, call.<Class<Object>>getArgument(1)));

    String html = render(orderId, "ROLE_KRT_MEMBER");
    assertThat(html)
        .contains(
            "data-testid=\"order-support-enroll\"",
            "Joining Staffel",
            "Own support",
            "Past support")
        .containsPattern("data-testid=\"order-support-withdraw\"[^>]*data-version=\"9\"")
        .doesNotContainPattern("data-testid=\"order-support-withdraw\"[^>]*data-version=\"17\"")
        .doesNotContain("id=\"status-select\"");
    var panel = Pattern.compile("<details([^>]*data-od-support[^>]*)>").matcher(html);
    assertThat(panel.find()).isTrue();
    assertThat(panel.group(1)).doesNotContain(" open");
    var summary =
        Pattern.compile("data-testid=\"order-support-toggle\"[^>]*>(.*?)</summary>", Pattern.DOTALL)
            .matcher(html);
    assertThat(summary.find()).isTrue();
    assertThat(summary.group(1)).contains(">OWN<").doesNotContain(">PAST<");
    assertThat(html.indexOf("id=\"order-participations-results\""))
        .isGreaterThan(html.indexOf("class=\"tab-panes\""));
  }

  /**
   * An order a client created carries the chip beside the status badge, and its comment the marker
   * of the client that last wrote it, inside the header the live frames refresh (REQ-ORDERS-078).
   */
  @Test
  void aClientsOrderShowsTheCreatorChipAndTheCommentMarker() throws Exception {
    UUID orderId = UUID.randomUUID();
    stubOrder(
        orderJson(
            """
            {
              "id": "%s",
              "displayId": 7,
              "type": "MATERIAL",
              "status": "OPEN",
              "comment": "Bring it to Area18",
              "createdClient": "VerseKit",
              "commentClient": "Cargo Kit"
            }
            """
                .formatted(orderId)));

    String html = render(orderId, "ROLE_KRT_MEMBER");
    String head =
        html.substring(
            html.indexOf("class=\"page-title\""), html.indexOf("class=\"page-actions\""));
    String header = fragment(orderId, "header");

    assertThat(head)
        .containsPattern(
            "<span class=\"chip chip--info\" data-testid=\"order-created-client\"[^>]*>über"
                + " VerseKit</span>");
    assertThat(header)
        .containsPattern("data-testid=\"order-comment-client\"[^>]*>über Cargo Kit</span>")
        .doesNotContain("order-created-client");
  }

  /** An order and a comment written in the web carry no origin marker (REQ-ORDERS-078). */
  @Test
  void aWebOrderShowsNoOriginMarker() throws Exception {
    UUID orderId = UUID.randomUUID();
    stubOrder(
        orderJson(
            """
            {
              "id": "%s",
              "displayId": 7,
              "type": "MATERIAL",
              "status": "OPEN",
              "comment": "Bring it to Area18"
            }
            """
                .formatted(orderId)));

    assertThat(render(orderId, "ROLE_KRT_MEMBER"))
        .contains("Bring it to Area18")
        .doesNotContain("order-created-client", "order-comment-client");
  }

  /**
   * The target history names the client of a change made through one beside its member, and a web
   * change by the member alone, in the money section the live frames refresh (REQ-ORDERS-078).
   */
  @Test
  void theTargetHistoryNamesTheClientOfAChangeMadeThroughIt() throws Exception {
    UUID order = UUID.randomUUID();
    stubOrder(
        orderJson(
            """
            {"id": "%s", "displayId": 7, "type": "AUEC", "status": "IN_PROGRESS"}
            """
                .formatted(order)));
    JobOrderMoneyView money =
        JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build()
            .readValue(
                """
                {
                  "target":"500000","targetVersion":2,"provided":"0","holdings":"0",
                  "netHandedOver":"0","remaining":"500000","fees":"0","overpaid":"0",
                  "responsibilityValid":true,"history":[],"recipients":[],
                  "holderIdentityHistory":[],"returnableRecipientIds":[],"holders":[],
                  "linkedAttempts":[],
                  "targetChanges":[
                    {"id":"%s","previousTarget":"250000","target":"400000",
                     "recordedAt":"2026-11-20T10:00:00Z","actorName":"Ada","client":"VerseKit"},
                    {"id":"%s","previousTarget":"400000","target":"500000",
                     "recordedAt":"2026-11-21T10:00:00Z","actorName":"Bea","client":null}
                  ]
                }
                """
                    .formatted(UUID.randomUUID(), UUID.randomUUID()),
                JobOrderMoneyView.class);
    when(backendApiClient.get(
            eq("/api/v1/orders/{id}/money"), eq(JobOrderMoneyView.class), eq(order)))
        .thenReturn(money);

    String html = fragment(order, "money");

    assertThat(html)
        .containsPattern(
            "data-testid=\"order-money-target-change-client\"[^>]*>Erfasst von: Ada über VerseKit<")
        .contains(">Erfasst von: Bea<");
    assertThat(html.split("order-money-target-change-client", -1)).hasSize(2);
  }

  /** Offers the responsibility transfer only through its dialog, and only with the capability. */
  @Test
  void responsibilityTransferLivesInADialogBehindTheCapability() throws Exception {
    UUID orderId = UUID.randomUUID();
    stubOrder(order(orderId, "MATERIAL", "OPEN", List.of(), List.of(), List.of(), true));

    assertThat(render(orderId, "ROLE_KRT_MEMBER"))
        .doesNotContain(
            "id=\"responsibility-transfer-form\"",
            "id=\"transfer-responsibility-modal\"",
            "data-testid=\"order-transfer-responsibility\"");
  }

  /**
   * Stubs the order read the detail page issues first.
   *
   * @param order the order the backend returns
   */
  private void stubOrder(@NotNull JobOrderDto order) {
    when(backendApiClient.get(eq("/api/v1/orders/{id}"), eq(JobOrderDto.class), eq(order.id())))
        .thenReturn(order);
  }

  /**
   * Reads an order DTO from the fields a test sets, leaving every other field at its default.
   *
   * @param json the order's JSON
   * @return the order DTO
   */
  private static @NotNull JobOrderDto orderJson(@NotNull String json) {
    return JsonMapper.builder()
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .build()
        .readValue(json, JobOrderDto.class);
  }

  /**
   * Renders the order detail page in German for a principal with one role.
   *
   * @param orderId the order to open
   * @param role the granted authority
   * @return the rendered HTML
   * @throws Exception if the request fails
   */
  private @NotNull String render(@NotNull UUID orderId, @NotNull String role) throws Exception {
    return mockMvc
        .perform(
            get("/orders/" + orderId)
                .header("Accept-Language", "de")
                .with(authentication(token(role))))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  /**
   * Renders one live-update fragment of the order detail page in German for a member.
   *
   * @param orderId the order to open
   * @param fragment the fragment the live frames request
   * @return the rendered fragment
   * @throws Exception if the request fails
   */
  private @NotNull String fragment(@NotNull UUID orderId, @NotNull String fragment)
      throws Exception {
    return mockMvc
        .perform(
            get("/orders/{id}", orderId)
                .param("fragment", fragment)
                .header("Accept-Language", "de")
                .with(authentication(token("ROLE_KRT_MEMBER"))))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  /**
   * Builds an OIDC principal carrying one role.
   *
   * @param role the granted authority
   * @return the authentication token
   */
  private static @NotNull OAuth2AuthenticationToken token(@NotNull String role) {
    Map<String, Object> claims = new HashMap<>();
    claims.put(IdTokenClaimNames.SUB, UUID.randomUUID().toString());
    claims.put("preferred_username", "tester");
    OidcIdToken idToken =
        new OidcIdToken("token-value", Instant.now(), Instant.now().plusSeconds(3600), claims);
    OidcUser oidcUser =
        new DefaultOidcUser(Collections.singletonList(new SimpleGrantedAuthority(role)), idToken);
    return new OAuth2AuthenticationToken(oidcUser, oidcUser.getAuthorities(), "keycloak");
  }

  /**
   * Builds order number 7 with the given lines and handovers.
   *
   * @param orderId the order id
   * @param type {@code MATERIAL} or {@code ITEM}
   * @param status the order status
   * @param materials the material lines
   * @param items the item lines
   * @param handovers the material handovers
   * @param readOnly whether processing controls are unavailable
   * @return the order DTO
   */
  private static @NotNull JobOrderDto order(
      @NotNull UUID orderId,
      @NotNull String type,
      @NotNull String status,
      @NotNull List<JobOrderMaterialDto> materials,
      @NotNull List<JobOrderItemDto> items,
      @NotNull List<JobOrderHandoverDto> handovers,
      boolean readOnly) {
    return jobOrder()
        .id(orderId)
        .displayId(7)
        .status(status)
        .type(type)
        .materials(materials)
        .items(items)
        .handovers(handovers)
        .canEdit(!readOnly)
        .canTransferResponsibility(!readOnly)
        .build();
  }

  /**
   * Builds an open material line without handovers, linked stock or claims.
   *
   * @param material the material
   * @param amount the requested amount
   * @return the line DTO
   */
  private static @NotNull JobOrderMaterialDto materialLine(
      @NotNull MaterialDto material, double amount) {
    return materialLine(material, amount, 0.0);
  }

  /**
   * Builds a material line with a handed-over credit and no linked stock or claims.
   *
   * @param material the material
   * @param amount the requested amount
   * @param handedOver the amount already credited to the line
   * @return the line DTO
   */
  private static @NotNull JobOrderMaterialDto materialLine(
      @NotNull MaterialDto material, double amount, double handedOver) {
    return new JobOrderMaterialDto(
        UUID.randomUUID(),
        material,
        0,
        null,
        amount,
        handedOver,
        amount - handedOver,
        0.0,
        List.of(),
        null,
        1L);
  }

  /**
   * Builds a handover of one SCU line of the material.
   *
   * @param orderId the order the handover belongs to
   * @param material the handed-over material
   * @param amount the handed-over amount
   * @return the handover DTO
   */
  private static @NotNull JobOrderHandoverDto handover(
      @NotNull UUID orderId, @NotNull MaterialDto material, double amount) {
    JobOrderHandoverItemDto line =
        new JobOrderHandoverItemDto(
            UUID.randomUUID(), UUID.randomUUID(), material, 500, amount, "Everus", false, 1L);
    return new JobOrderHandoverDto(
        UUID.randomUUID(),
        orderId,
        Instant.now(),
        "Giver",
        "Recipient",
        "ALP",
        null,
        null,
        List.of(line),
        1L);
  }

  /**
   * Builds an SCU material.
   *
   * @param name the material name
   * @return the material DTO
   */
  private static @NotNull MaterialDto material(@NotNull String name) {
    return new MaterialDto(
        UUID.randomUUID(),
        name,
        "MINERAL",
        "SCU",
        null,
        null,
        null,
        false,
        false,
        false,
        false,
        true,
        false,
        true,
        1L);
  }

  /**
   * Cuts the page head's action area out of the page.
   *
   * @param html the rendered page
   * @return the markup from the page actions up to the order summary
   */
  private static @NotNull String pageActions(@NotNull String html) {
    int start = html.indexOf("class=\"page-actions\"");
    int end = html.indexOf("id=\"order-header-results\"");
    assertThat(start).as("page actions rendered").isPositive();
    assertThat(end).as("summary follows the head").isGreaterThan(start);
    return html.substring(start, end);
  }

  /**
   * Lists the tab ids of the tab navigation in document order.
   *
   * @param html the rendered page
   * @return the tab ids
   */
  private static @NotNull List<String> tabOrder(@NotNull String html) {
    int start = html.indexOf("role=\"tablist\"");
    int end = html.indexOf("class=\"tab-panes\"", start);
    String nav = html.substring(start, end);
    return Pattern.compile("id=\"(tab-[a-z-]+)\"")
        .matcher(nav)
        .results()
        .map(m -> m.group(1))
        .toList();
  }

  /**
   * Cuts the order edit form out of the page.
   *
   * @param html the rendered page
   * @return the form's markup up to its closing tag
   */
  private static @NotNull String editForm(@NotNull String html) {
    int start = html.indexOf("id=\"edit-order-form\"");
    assertThat(start).as("the edit form rendered").isPositive();
    return html.substring(start, html.indexOf("</form>", start));
  }

  /**
   * Cuts one tab pane out of the page.
   *
   * @param html the rendered page
   * @param marker the pane's id attribute
   * @return the pane's markup up to its closing tag
   */
  private static @NotNull String section(@NotNull String html, @NotNull String marker) {
    int start = html.indexOf(marker);
    assertThat(start).as("%s rendered", marker).isPositive();
    int end = html.indexOf("</section>", start);
    return html.substring(start, end);
  }
}
