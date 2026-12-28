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

package de.greluc.krt.profit.basetool.frontend.exchange.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import de.greluc.krt.profit.basetool.frontend.architecture.RepositoryPaths;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.IngestHandoffService;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.util.HtmlUtils;

/**
 * MVC test for {@link ConnectedAppsConfirmController} (REQ-XCH-021, ADR-0110): the page load never
 * consumes the handoff, and the page brings every text its script needs. What the script's requests
 * do is in {@link ConnectedAppsConfirmRelayControllerTest}.
 */
@SpringBootTest
class ConnectedAppsConfirmControllerMvcTest {

  private static final String HANDOFF = "h4ndoff_Id-0123456789";

  private MockMvc mockMvc;

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private IngestHandoffService ingestHandoffService;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  void thePageLoadHandsTheIdOnWithoutConsumingIt() throws Exception {
    mockMvc
        .perform(
            get("/connected-apps/confirm")
                .param("handoff", HANDOFF)
                .with(user("member").roles("KRT_MEMBER")))
        .andExpect(status().isOk())
        .andExpect(view().name("exchange/connected-apps-confirm"))
        .andExpect(model().attribute("pendingHandoffId", HANDOFF))
        .andExpect(content().string(containsString("data-handoff-id=\"" + HANDOFF + "\"")));

    verify(ingestHandoffService, never()).consume(anyString(), anyString(), any(), any());
  }

  /**
   * The page follows the form pattern (REQ-UI-027): its eyebrow leads back to the connected
   * applications, the confirmation sits on one card, and discarding comes before confirming.
   *
   * @throws Exception if the request fails
   */
  @Test
  void thePageLeadsBackThroughItsEyebrow() throws Exception {
    String html =
        mockMvc
            .perform(
                get("/connected-apps/confirm")
                    .param("handoff", HANDOFF)
                    .with(user("member").roles("KRT_MEMBER")))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .containsPattern("class=\"page-eyebrow\" href=\"/connected-apps\"")
        .contains("class=\"form-layout card cac-card\"")
        .doesNotContain("hud-box")
        .doesNotContain("class=\"greeting");
    assertThat(html.indexOf("id=\"cac-discard\"")).isLessThan(html.indexOf("id=\"cac-confirm\""));
  }

  /**
   * The preview holds a labelled chip line for the loaner types a loaner batch hides, hidden until
   * the script fills it, with its label from the bundle (REQ-XCH-060).
   *
   * @throws Exception if the request fails
   */
  @Test
  void thePreviewHoldsTheLineOfHiddenLoanerTypes() throws Exception {
    String html =
        mockMvc
            .perform(
                get("/connected-apps/confirm")
                    .param("handoff", HANDOFF)
                    .param("lang", "en")
                    .locale(Locale.ENGLISH)
                    .with(user("member").roles("KRT_MEMBER")))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .containsPattern("id=\"cac-hidden\" class=\"chip-line cac-hidden\"[^>]*\\shidden>")
        .containsPattern("class=\"chip-line__key\">Hides</span>");
    assertThat(html.indexOf("id=\"cac-summary\""))
        .isLessThan(html.indexOf("id=\"cac-hidden\""))
        .isGreaterThan(html.indexOf("id=\"cac-preview\""));
    assertThat(html.indexOf("id=\"cac-hidden\"")).isLessThan(html.indexOf("id=\"cac-discard\""));
  }

  /**
   * The page brings a text of its own on what can be taken back for every resource the backend can
   * hold back (REQ-XCH-021).
   *
   * @param language the page's language
   * @throws Exception if the request fails
   */
  @ParameterizedTest
  @ValueSource(strings = {"de", "en"})
  void thePageSaysForEveryResourceWhatCanBeTakenBack(String language) throws Exception {
    String html = page(language);
    List<String> resources = heldResources();

    assertThat(resources).hasSizeGreaterThanOrEqualTo(8).contains("loadout-notes");
    assertThat(resources)
        .allSatisfy(resource -> {
          assertThat(html).containsPattern("data-hint-" + resource + "=\"[^\"?]{20,}\"");
          assertThat(html).containsPattern("data-resource-" + resource + "=\"[^\"?]+\"");
        });
  }

  /**
   * A text promises no more than the undo of its resource keeps.
   *
   * @param resource the resource, as the backend spells it
   * @param undoable whether the undo covers it at all
   * @param lost what the text names as not coming back, or empty
   * @throws Exception if the request fails
   */
  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "blueprints      | true  | ''",
        "stock           | true  | Notizen und Materialb\u00f6rse-Angebote",
        "org-stock       | true  | Notizen, Materialb\u00f6rse-Angebote und Verkaufserl\u00f6se",
        "ships           | true  | Notizen und Freigaben von Loadouts",
        "loaners         | true  | Zuordnung zu Eins\u00e4tzen",
        "loadouts        | true  | Notizen, Freigaben und die Auswahl f\u00fcr Eins\u00e4tze",
        "loadout-notes   | false | Gel\u00f6schte und \u00fcberschriebene Notizen",
        "refinery-orders | true  | Eingelagerten Ertrag"
      })
  void theTextOfAResourcePromisesNoMoreThanItsUndoKeeps(
      String resource, boolean undoable, String lost) throws Exception {
    Matcher hint =
        Pattern.compile("data-hint-" + resource + "=\"([^\"]*)\"")
            .matcher(HtmlUtils.htmlUnescape(page("de").replace("&quot;", "'")));

    assertThat(hint.find()).isTrue();
    assertThat(hint.group(1)).contains(lost);
    assertThat(hint.group(1).startsWith("Du kannst die \u00c4nderung sp\u00e4ter"))
        .isEqualTo(undoable);
    assertThat(hint.group(1).startsWith("Das l\u00e4sst sich nicht zur\u00fccknehmen"))
        .isNotEqualTo(undoable);
  }

  /**
   * Reads how the backend spells the resources of a held-back change set from its source, since the
   * frontend holds no backend classes.
   *
   * @return the names
   * @throws IOException when the source cannot be read
   */
  private static @NotNull List<String> heldResources() throws IOException {
    String source =
        Files.readString(
            RepositoryPaths.resolve(
                "backend/src/main/java/de/greluc/krt/profit/basetool/backend/exchange/internal/"
                    + "ExchangeResource.java"));
    int start = source.indexOf("public String massChangeName()");
    assertThat(start).isPositive();
    String body = source.substring(start, source.indexOf("};", start));
    return Pattern.compile("-> \"([a-z-]+)\";")
        .matcher(body)
        .results()
        .map(match -> match.group(1))
        .toList();
  }

  private @NotNull String page(@NotNull String language) throws Exception {
    return mockMvc
        .perform(
            get("/connected-apps/confirm")
                .param("handoff", HANDOFF)
                .param("lang", language)
                .with(user("member").roles("KRT_MEMBER")))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  @Test
  void aMalformedIdIsNotHandedOn() throws Exception {
    mockMvc
        .perform(
            get("/connected-apps/confirm")
                .param("handoff", "../x")
                .with(user("member").roles("KRT_MEMBER")))
        .andExpect(status().isOk())
        .andExpect(model().attribute("pendingHandoffId", org.hamcrest.Matchers.nullValue()))
        .andExpect(content().string(containsString("id=\"cac-box\"")))
        .andExpect(content().string(org.hamcrest.Matchers.not(containsString("../x"))));
  }

  @Test
  void thePageCarriesTheTextForAKeyThatStandsForAnotherChangeSet() throws Exception {
    mockMvc
        .perform(
            get("/connected-apps/confirm")
                .param("handoff", HANDOFF)
                .param("lang", "en")
                .with(user("member").roles("KRT_MEMBER")))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("data-key-reused=\"Nothing was changed: ")));
  }
}
