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

package de.greluc.krt.profit.basetool.frontend.identity.web;

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.identity.model.AssignableRole;
import de.greluc.krt.profit.basetool.frontend.identity.model.UserDto;
import de.greluc.krt.profit.basetool.frontend.identity.model.UserRoleSetDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.orgunit.model.OrgUnitMembershipOptionDto;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Full Thymeleaf render test for the member-edit page: the in-place save gate and the GET-safe
 * field-error slots (REQ-FE-007), the form pattern with the Stammdaten / Mitgliedschaften /
 * Datenauskunft tabs (REQ-UI-027), and the read-only username beside the display name (REQ-UI-012).
 */
@SpringBootTest
class MemberEditPageRenderTest {

  private static final UUID SK_ID = UUID.fromString("00000000-0000-0000-0000-0000000000a1");

  @Autowired private WebApplicationContext context;

  private MockMvc mockMvc;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean
  private org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
      clientRegistrationRepository;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  /**
   * Stubs the backend with the member {@code Pilot} and returns its id.
   *
   * @return the stubbed member's id
   */
  private @NotNull UUID stubMember() {
    UUID id = UUID.randomUUID();
    when(backendApiClient.get(eq("/api/v1/users/{id}"), eq(UserDto.class), eq(id)))
        .thenReturn(
            new UserDto(
                id,
                "pilot",
                "Pilot",
                "Pilot",
                "pilot@example.com",
                5,
                "desc",
                Set.of("ROLE_KRT_MEMBER"),
                Set.of(),
                null,
                false,
                false,
                true,
                null,
                java.util.List.of(),
                1L,
                null,
                false));
    return id;
  }

  /**
   * Renders the edit page in German.
   *
   * @param id the member id
   * @param source the {@code source} parameter
   * @return the rendered HTML
   * @throws Exception if the request fails
   */
  private @NotNull String render(@NotNull UUID id, @NotNull String source) throws Exception {
    return mockMvc
        .perform(get("/members/{id}/edit", id).param("source", source).locale(Locale.GERMAN))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void editPage_rendersGetSafeFieldErrorSlotsAndInPlaceGate() throws Exception {
    UUID id = stubMember();

    String html =
        mockMvc
            .perform(get("/members/{id}/edit", id))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html).as("in-place save gate present").contains("data-member-edit=\"true\"");
    assertThat(html)
        .as("displayName error slot present + GET-safe (no EL1011E thrown)")
        .contains("data-error-for=\"displayName\"");
    assertThat(html)
        .as("description error slot present")
        .contains("data-error-for=\"description\"");
  }

  /**
   * The page renders on the form pattern with the member tab bar, two inner tabs and one sticky
   * primary action.
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void editPage_rendersTheFormPatternWithTabs() throws Exception {
    UUID id = stubMember();
    when(backendApiClient.get(
            eq("/api/v1/org-units/members/{id}/memberships"), anyTypeRef(), eq(id)))
        .thenReturn(
            List.of(
                new OrgUnitMembershipOptionDto(SK_ID, "Sondereinheit", "SE", "SPECIAL_COMMAND")));

    String html = render(id, "members");

    assertThat(html)
        .contains("class=\"page-head\"")
        .containsPattern("class=\"page-eyebrow\" href=\"/members\"")
        .contains("<span>Mitgliederverwaltung</span>")
        .contains("<h1>Pilot</h1>")
        .contains("data-testid=\"member-tabs\"")
        .containsPattern("class=\"tab active\"[^>]*data-testid=\"member-tab-link-profile\"")
        .contains("href=\"/admin/members/" + id + "/hangar\"")
        .contains("href=\"/admin/personal-inventory?userSub=" + id + "\"")
        .contains("href=\"/admin/personal-blueprints?userSub=" + id + "\"")
        .contains("href=\"/members/" + id + "/export\"")
        .doesNotContain("class=\"greeting")
        .doesNotContain("hud-box")
        .doesNotContain("krtm-");
    assertThat(html)
        .contains("class=\"tab-nav member-edit-tabs\" role=\"tablist\"")
        .contains("data-testid=\"member-tab-profile\"")
        .contains("data-testid=\"member-tab-memberships\"")
        .contains("id=\"member-panel-profile\" class=\"member-edit-panel\" role=\"tabpanel\"")
        .containsPattern("id=\"member-panel-memberships\"[^>]*hidden")
        .doesNotContain("member-panel-export");
    assertThat(html)
        .contains("id=\"member-edit-form\" data-member-edit=\"true\" class=\"form-layout card\"")
        .contains("class=\"form-section__head\"")
        .contains("maxlength=\"2000\"")
        .containsPattern("<span data-char-count>4</span> / 2000")
        .contains("name=\"version\"")
        .contains("class=\"form-actions--sticky\"")
        .contains("data-testid=\"member-edit-submit\"");
    assertThat(html.split("btn--cta", -1)).hasSizeLessThanOrEqualTo(2);
    assertThat(html)
        .contains("class=\"data-table data-table--stack\" data-testid=\"member-memberships-table\"")
        .containsPattern("class=\"chip chip--muted\"\\s*>SK</span>")
        .doesNotContain(">SPECIAL_COMMAND<")
        .contains("href=\"/organisation/special-commands/" + SK_ID + "\"");
  }

  /** Without memberships the Mitgliedschaften tab shows the empty state instead of a table. */
  @Test
  @WithMockUser(roles = "ADMIN")
  void editPage_rendersTheMembershipEmptyState() throws Exception {
    UUID id = stubMember();
    when(backendApiClient.get(
            eq("/api/v1/org-units/members/{id}/memberships"), anyTypeRef(), eq(id)))
        .thenReturn(List.of());

    String html = render(id, "members");

    assertThat(html)
        .contains("data-testid=\"empty-state\"")
        .contains("Keine OrgUnit-Mitgliedschaften.")
        .doesNotContain("member-memberships-table");
  }

  /**
   * The roles tab is a live-synced section: the page joins the member's room, and its {@code
   * memberRoles} fragment re-renders the toggles with the current counter alone.
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void rolesTab_isALiveSyncedSectionWithItsOwnFragment() throws Exception {
    UUID id = stubMember();
    stubRoles(id, List.of(AssignableRole.KRT_MEMBER), 7L);

    assertThat(render(id, "members"))
        .contains("id=\"member-roles-results\"")
        .contains("data-roles-version=\"7\"");

    String fragment =
        mockMvc
            .perform(
                get("/members/{id}/edit", id)
                    .param("fragment", "memberRoles")
                    .locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(fragment)
        .contains("data-roles-version=\"7\"")
        .containsPattern("data-role-toggle=\"true\"[^>]*value=\"KRT_MEMBER\"[^>]*checked")
        .doesNotContain("member-edit-form")
        .doesNotContain("member-roles-results")
        .doesNotContain("<html");
  }

  /**
   * Withdrawing KRT Member always asks first, naming the revoked connections and the logout;
   * withdrawing Admin asks only on the admin's own page.
   */
  @Test
  void withdrawingKrtMemberOrOnesOwnAdminRoleIsConfirmedFirst() throws Exception {
    UUID id = stubMember();
    stubRoles(id, List.of(AssignableRole.ADMIN, AssignableRole.KRT_MEMBER), 3L);

    String own = renderRolesAs(id, id);
    assertThat(own)
        .containsPattern(
            "data-withdraw-confirm=\"[^\"]*Verbundenen"
                + " Anwendungen[^\"]*\"[^>]*value=\"KRT_MEMBER\"")
        .containsPattern("data-withdraw-confirm=\"[^\"]*dir selbst[^\"]*\"[^>]*value=\"ADMIN\"")
        .doesNotContainPattern("data-withdraw-confirm=[^>]*value=\"BANK_EMPLOYEE\"");

    String other = renderRolesAs(id, UUID.randomUUID());
    assertThat(other)
        .containsPattern("data-withdraw-confirm=[^>]*value=\"KRT_MEMBER\"")
        .doesNotContainPattern("data-withdraw-confirm=[^>]*value=\"ADMIN\"");
  }

  /**
   * Renders the role fragment of a member's page in German for a signed-in admin.
   *
   * @param id the member whose page it is
   * @param viewer the admin's own user id
   * @return the rendered fragment
   * @throws Exception if the request fails
   */
  private @NotNull String renderRolesAs(@NotNull UUID id, @NotNull UUID viewer) throws Exception {
    return mockMvc
        .perform(
            get("/members/{id}/edit", id)
                .param("fragment", "memberRoles")
                .locale(Locale.GERMAN)
                .with(
                    oidcLogin()
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                        .idToken(token -> token.subject(viewer.toString()))))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  /**
   * Stubs the member's role set.
   *
   * @param id the member
   * @param held the roles the member holds
   * @param version the role-set counter
   */
  private void stubRoles(@NotNull UUID id, @NotNull List<AssignableRole> held, long version) {
    when(backendApiClient.get(eq("/api/v1/users/{id}/roles"), eq(UserRoleSetDto.class), eq(id)))
        .thenReturn(new UserRoleSetDto(id, held, List.of(AssignableRole.values()), version));
  }

  /**
   * The Stammdaten tab shows the Keycloak username read-only and unsubmitted next to the display
   * name, whose hint says that an empty field removes it (REQ-UI-012).
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void editPage_showsTheUsernameReadOnlyBesideTheDisplayName() throws Exception {
    UUID id = stubMember();

    String html = render(id, "members");

    assertThat(html)
        .containsPattern("<label for=\"member-username\">Benutzername</label>")
        .containsPattern(
            "<input type=\"text\" id=\"member-username\""
                + " readonly\\s+data-testid=\"member-username\"\\s+value=\"pilot\"")
        .doesNotContain("name=\"username\"")
        .contains("Anmeldename in Keycloak; hier nur lesbar.")
        .containsPattern("name=\"displayName\"[^>]*value=\"Pilot\"")
        .contains("Leer lassen, um den Anzeigenamen zu entfernen");
  }

  /** Coming from the profile, the eyebrow leads back to the profile. */
  @Test
  @WithMockUser(roles = "ADMIN")
  void editPage_eyebrowReturnsToTheProfile() throws Exception {
    UUID id = stubMember();

    assertThat(render(id, "profile"))
        .containsPattern("class=\"page-eyebrow\" href=\"/profile\"")
        .contains("<a href=\"/profile\" class=\"btn btn-ghost\">Abbrechen</a>");
  }
}
