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

package de.greluc.krt.profit.basetool.frontend.inventory.web;

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.identity.model.MyHomeLocationResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalog;
import de.greluc.krt.profit.basetool.frontend.kernel.model.LocationReferenceDto;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Renders the Einbuchen form on the form pattern (REQ-UI-027): page head whose eyebrow links back
 * to the inventory list named by {@code source}, numbered sections, the catalog-mode segment, the
 * entry list (REQ-INV-073), the allocation rows and one sticky primary action.
 */
@SpringBootTest
class InventoryInputFormPatternRenderTest {

  /** The middle dot between a section number and its title. */
  private static final String DOT = "\u00b7";

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  /**
   * Renders {@code /inventory/input} in German as a member, with every catalog empty.
   *
   * @param source the {@code source} parameter, or {@code null} for none
   * @return the rendered HTML
   * @throws Exception if the request fails
   */
  private @NotNull String render(@Nullable String source) throws Exception {
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(List.of());
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef())).thenReturn(List.of());
    MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    MockHttpServletRequestBuilder request =
        get("/inventory/input")
            .locale(Locale.GERMAN)
            .with(oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER")));
    if (source != null) {
      request = request.param("source", source);
    }
    return mockMvc
        .perform(request)
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  /** The form renders on the pattern: head, sections, segment, rows, one sticky CTA. */
  @Test
  void rendersTheFormPattern() throws Exception {
    String html = render("my");

    assertThat(html)
        .contains("class=\"page-head\"")
        .containsPattern("class=\"page-eyebrow\" href=\"/inventory\\?storage=my\"")
        .containsPattern("<h1>Lagereintrag einbuchen</h1>")
        .doesNotContain("class=\"greeting")
        .doesNotContain("hud-box");
    assertThat(html)
        .contains("id=\"inventory-input-form\" class=\"form-layout card\"")
        .containsPattern("class=\"form-section__head\">\\s*<span>1 " + DOT)
        .containsPattern("class=\"form-section__head\">2 " + DOT)
        .doesNotContainPattern(">3 " + DOT)
        .contains("class=\"krt-segmented krt-segmented--block\"")
        .contains("name=\"inventoryCatalogMode\" value=\"material\"")
        .containsPattern("value=\"material\"[^>]*checked")
        .contains("class=\"form-grid\"")
        .contains("class=\"alloc-table\"")
        .contains("class=\"btn btn-ghost alloc-add\" data-trigger=\"inv-input-add-order\"")
        .contains("id=\"inputAllocOver\" class=\"field-error\" role=\"alert\" hidden");
    assertThat(html.split("btn--cta", -1)).hasSizeLessThanOrEqualTo(2);
    assertThat(html)
        .containsPattern(
            "class=\"form-actions--sticky\">\\s*<a href=\"/inventory\\?storage=my\""
                + " data-trigger=\"history-back\" class=\"btn btn-ghost\">Abbrechen</a>")
        .containsPattern("data-testid=\"inventory-input-submit\">.*<span>Einbuchen</span>");
  }

  /**
   * A fresh form renders one entry with the plain field ids, an entry template with the indexed
   * ones, both add buttons, the hidden limit hint and the allocations without their hint
   * (REQ-INV-073).
   */
  @Test
  void aFreshFormRendersOneEntryAndTheTemplateOfTheNext() throws Exception {
    String html = render("my");
    int template = html.indexOf("<template id=\"inventoryEntryTemplate\">");
    assertThat(template).isPositive();
    String list = html.substring(0, template);
    String next = html.substring(template);

    assertThat(list)
        .contains("id=\"inventory-entries\" class=\"inventory-entries\" data-max-entries=\"50\"")
        .containsOnlyOnce("data-testid=\"inventory-entry-row\"")
        .contains(
            "id=\"materialId\" name=\"entries[0].materialId\" data-entry-field=\"materialId\"")
        .contains("id=\"quality\" name=\"entries[0].quality\"")
        .contains("id=\"amount\" name=\"entries[0].amount\"")
        .contains("id=\"locationId\" name=\"entries[0].locationId\"")
        .contains("id=\"amount-unit\"")
        .contains("id=\"amount-scu-hint\"")
        .containsPattern("data-trigger=\"inv-input-remove-entry\"[^>]*disabled")
        .contains("data-testid=\"inventory-entry-add-head\"");
    assertThat(next)
        .contains("id=\"materialId-1\" name=\"entries[1].materialId\"")
        .contains("id=\"amount-1\" name=\"entries[1].amount\"")
        .doesNotContain("id=\"amount-unit\"")
        .doesNotContainPattern("data-trigger=\"inv-input-remove-entry\"[^>]*disabled")
        .containsPattern("id=\"inventoryEntriesLimit\" hidden>[^<]*50[^<]*<")
        .contains("data-testid=\"inventory-entry-add\"")
        .contains("id=\"inputAllocSingleEntryHint\" data-testid=\"alloc-single-entry-hint\" hidden")
        .doesNotContainPattern("id=\"jobOrderAllocGroup\"[^>]*hidden");
  }

  /**
   * A classic booking of two entries that fails validation comes back with both entries, their
   * values, removable rows and the allocations replaced by their hint (REQ-INV-073).
   */
  @Test
  void aRefusedClassicBookingOfTwoEntriesComesBackWithBoth() throws Exception {
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(List.of());
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef())).thenReturn(List.of());
    MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    String material = UUID.randomUUID().toString();
    String location = UUID.randomUUID().toString();

    String html =
        mockMvc
            .perform(
                post("/inventory/input")
                    .locale(Locale.GERMAN)
                    .with(csrf())
                    .with(oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER")))
                    .param("source", "my")
                    .param("entries[0].materialId", material)
                    .param("entries[0].locationId", location)
                    .param("entries[0].quality", "100")
                    .param("entries[0].amount", "5")
                    .param("entries[1].materialId", material)
                    .param("entries[1].locationId", location)
                    .param("entries[1].amount", "2"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    int template = html.indexOf("<template id=\"inventoryEntryTemplate\">");
    String list = html.substring(0, template);

    assertThat(list.split("data-testid=\"inventory-entry-row\"", -1)).hasSize(3);
    assertThat(list)
        .containsPattern("id=\"amount\" name=\"entries\\[0]\\.amount\"[^>]*value=\"5\\.0\"")
        .containsPattern("id=\"amount-1\" name=\"entries\\[1]\\.amount\"[^>]*value=\"2\\.0\"")
        .contains("id=\"materialId-1\" name=\"entries[1].materialId\"")
        .doesNotContainPattern("data-trigger=\"inv-input-remove-entry\"[^>]*disabled");
    assertThat(html.substring(template))
        .doesNotContainPattern("id=\"inputAllocSingleEntryHint\"[^>]*hidden")
        .containsPattern("id=\"jobOrderAllocGroup\"[^>]*hidden");
    verify(backendApiClient, never()).post(anyString(), any(), any());
  }

  /** A fresh form starts at the member's home location (REQ-PATCH-033). */
  @Test
  void aFreshFormStartsAtTheHomeLocation() throws Exception {
    UUID home = UUID.fromString("5a1e0000-0000-4000-8000-00000000c001");
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(List.of());
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef())).thenReturn(List.of());
    when(backendApiClient.get("/api/v1/users/me/home-location", MyHomeLocationResponse.class))
        .thenReturn(new MyHomeLocationResponse(home, 1L));
    when(backendApiClient.getCached(eq(CachedCatalog.LOCATIONS_LOOKUP), anyTypeRef()))
        .thenReturn(List.of(new LocationReferenceDto(home, "Lorville")));
    MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();

    String html =
        mockMvc
            .perform(
                get("/inventory/input")
                    .param("source", "my")
                    .with(oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER"))))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html).containsPattern("value=\"" + home + "\"[^>]*selected[^>]*>Lorville<");
  }

  /** The eyebrow follows the source: the global list for the admin, the overview otherwise. */
  @Test
  void eyebrowFollowsTheSource() throws Exception {
    assertThat(render("aggregated")).containsPattern("class=\"page-eyebrow\" href=\"/inventory\"");
    assertThat(render(null))
        .containsPattern("class=\"page-eyebrow\" href=\"/inventory\\?storage=my\"");
  }
}
