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

import de.greluc.krt.profit.basetool.frontend.joborder.model.JobOrderDto;
import de.greluc.krt.profit.basetool.frontend.joborder.model.JobOrderMoneyView;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.LayoutContextLoader;
import de.greluc.krt.profit.basetool.frontend.support.LayoutResponses;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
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
 * Renders a payout from an order's Bank account position (REQ-ORDERS-069): the movement dialog
 * names it and says that Bank staff choose the paying custodian, the order names its payee and
 * never a reported game payment, and a designated account without a visible name keeps its number.
 */
@SpringBootTest
class OrderMoneyAccountPayoutRenderTest {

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

  /** A waiting and a booked payout name the payee and the KRT fee, not a reported payment. */
  @Test
  void aPayoutNamesItsPayeeAndTheKrtFeeButNoReportedGamePayment() throws Exception {
    UUID order = stubMoney();

    String html = render(order, Map.of("fragment", "money"));

    assertThat(html)
        .contains("Auszahlung an Zahlungsempfänger · 400.000 aUEC")
        .contains("400.000 aUEC an Zahlungsempfänger ausgezahlt")
        .contains("Gebühr aus der KRT-Kasse: 2.000 aUEC");
    assertThat(html.split("data-testid=\"order-money-linked-attempt-payee\"", -1)).hasSize(2);
    assertThat(html.split("data-testid=\"order-money-history-payee\"", -1)).hasSize(2);
    assertThat(html).contains(">An: Anna<").doesNotContain("Spielzahlung gemeldet");
  }

  /** A designated account without a visible name shows the number its hidden option carries. */
  @Test
  void aDesignatedAccountWithoutAVisibleNameKeepsItsNumber() throws Exception {
    UUID order = stubMoney();

    String html = render(order, Map.of("fragment", "money"));

    assertThat(html)
        .contains("data-label=\"Requester account\"", ">Requester account<")
        .contains("data-label=\"Hinterlegtes Empfängerkonto 2\"")
        .contains(">Hinterlegtes Empfängerkonto 2<")
        .doesNotContain(">Kartellbank-Konto<");
  }

  /** The movement dialog keeps one handover purpose and hides the Bank-custodian hint at first. */
  @Test
  void theMovementDialogStatesWhoChoosesThePayoutCustodian() throws Exception {
    UUID order = stubMoney();

    String html = render(order, Map.of());

    assertThat(html)
        .contains("<option value=\"HANDOVER\">An Auftraggeber übergeben</option>")
        .contains("data-testid=\"order-money-account-payout-hint\" hidden")
        .contains("wählt beim Buchen den Bankhalter, der im Spiel zahlt")
        .doesNotContain("data-account-label");
  }

  /**
   * Stubs an aUEC order with one funded account position, two designated accounts, a person and a
   * waiting and a booked payout.
   *
   * @return the order id
   */
  private @NotNull UUID stubMoney() {
    UUID order = UUID.randomUUID();
    UUID position = UUID.randomUUID();
    UUID anna = UUID.randomUUID();
    JobOrderDto dto =
        jobOrder()
            .id(order)
            .displayId(7)
            .status("IN_PROGRESS")
            .type("AUEC")
            .materials(List.of())
            .items(List.of())
            .handovers(List.of())
            .canEdit(true)
            .canTransferResponsibility(true)
            .build();
    when(backendApiClient.get(eq("/api/v1/orders/{id}"), eq(JobOrderDto.class), eq(order)))
        .thenReturn(dto);
    JobOrderMoneyView money =
        JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build()
            .readValue(
                """
                {
                  "target":"1000000","targetVersion":1,"provided":"600000","holdings":"200000",
                  "netHandedOver":"400000","remaining":"600000","fees":"0","overpaid":"0",
                  "responsibilityValid":true,"canRecordSettlement":true,"canMoveForOthers":true,
                  "targetChanges":[],"holderIdentityHistory":[],"returnableRecipientIds":[],
                  "holders":[],"accountReturns":[],
                  "accountHoldings":[{"id":"%1$s","bankAccountName":"KRT Kasse","amount":"200000",
                                      "availableAmount":"200000","version":3}],
                  "recipients":[
                    {"id":"%2$s","bankDestination":true,"bankAccountName":"Requester account",
                     "active":true,"correctable":false},
                    {"id":"%3$s","bankDestination":true,"active":true,"correctable":false},
                    {"id":"%4$s","userId":"%5$s","name":"Anna","bankDestination":false,
                     "active":true,"correctable":false}],
                  "linkedAttempts":[
                    {"operationId":"%6$s","accountHoldingId":"%1$s","recipientId":"%4$s",
                     "recipientName":"Anna","amount":"400000","bankHandling":true,
                     "recordedAt":"2026-12-03T10:00:00Z","actorName":"Sam","kind":"HANDOVER",
                     "fee":"0","provision":"0","corrections":[],"state":"WAITING",
                     "linkedRevision":1,"actualPayment":true,"actualFee":"2000",
                     "feeFunding":"KRT"}],
                  "history":[
                    {"operationId":"%7$s","accountHoldingId":"%1$s","recipientId":"%4$s",
                     "recipientName":"Anna","amount":"400000","bankHandling":true,
                     "recordedAt":"2026-12-02T10:00:00Z","actorName":"Sam","kind":"HANDOVER",
                     "fee":"0","provision":"0","corrections":[]}]
                }
                """
                    .formatted(
                        position,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        anna,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.randomUUID()),
                JobOrderMoneyView.class);
    when(backendApiClient.get(
            eq("/api/v1/orders/{id}/money"), eq(JobOrderMoneyView.class), eq(order)))
        .thenReturn(money);
    return order;
  }

  /**
   * Renders the order detail page, or one of its fragments, in German for a member.
   *
   * @param orderId the order to open
   * @param params the query parameters, such as the requested fragment
   * @return the rendered HTML
   * @throws Exception if the request fails
   */
  private @NotNull String render(@NotNull UUID orderId, @NotNull Map<String, String> params)
      throws Exception {
    var request =
        get("/orders/{id}", orderId).header("Accept-Language", "de").with(authentication(token()));
    params.forEach(request::param);
    return mockMvc
        .perform(request)
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString(StandardCharsets.UTF_8);
  }

  /**
   * Builds an OIDC principal with the member role.
   *
   * @return the authentication token
   */
  private static @NotNull OAuth2AuthenticationToken token() {
    Map<String, Object> claims =
        Map.of(IdTokenClaimNames.SUB, UUID.randomUUID().toString(), "preferred_username", "tester");
    OidcIdToken idToken =
        new OidcIdToken("token-value", Instant.now(), Instant.now().plusSeconds(3600), claims);
    OidcUser oidcUser =
        new DefaultOidcUser(List.of(new SimpleGrantedAuthority("ROLE_KRT_MEMBER")), idToken);
    return new OAuth2AuthenticationToken(oidcUser, oidcUser.getAuthorities(), "keycloak");
  }
}
