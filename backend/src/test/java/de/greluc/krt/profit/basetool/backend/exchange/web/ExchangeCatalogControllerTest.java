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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.City;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.exchange.ExchangePublishedSchemas;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCapability;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCatalogService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClient;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientStatus;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeRevocationMirror;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeScopeTransition;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeSettings;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeSettingsRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.platform.api.ActingMemberHeader;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthenticatedSubject;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@Transactional
class ExchangeCatalogControllerTest {

  private static final String PATH = "/api/v1/exchange/catalog/locations";
  private static final String RESOLVE_PATH = "/api/v1/exchange/catalog/resolve";
  private static final UUID MEMBER = UUID.fromString("44444444-4444-4444-4444-4444444440a1");
  private static final String GATEWAY = "55555555-5555-5555-5555-555555555555";

  /** The longest name the catalogue stores for a location. */
  private static final int STORED_NAME = 255;

  /** The longest name the published {@code location} schema allows. */
  private static final int PUBLISHED_NAME = 200;

  @Autowired private WebApplicationContext context;
  @Autowired private UserRepository userRepository;
  @Autowired private RoleRepository roleRepository;
  @Autowired private LocationRepository locationRepository;
  @Autowired private ExchangeClientRepository clientRepository;
  @Autowired private ExchangeSettingsRepository settingsRepository;
  @Autowired private CityRepository cityRepository;
  @Autowired private JdbcTemplate jdbc;
  @MockitoSpyBean private ExchangeCatalogService catalogService;
  @MockitoBean private ExchangeRevocationMirror revocationMirror;
  @MockitoSpyBean private ExchangeScopeTransition scopeTransition;

  private MockMvc mockMvc;
  private ExchangeClient client;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();

    User member = new User();
    member.setId(MEMBER);
    member.setUsername("exchange-admin");
    member.setApprovalStatus(ApprovalStatus.ACTIVE);
    member.setInKeycloak(true);
    member.setRoles(
        new HashSet<>(
            Set.of(
                roleRepository.findByCode(Roles.ADMIN).orElseThrow(),
                roleRepository.findByCode(Roles.KRT_MEMBER).orElseThrow())));
    userRepository.saveAndFlush(member);

    City place = new City();
    place.setIdCity(990_461);
    place.setName("Xch Catalogue City");
    place.setHasRefineryTerminal(false);
    cityRepository.saveAndFlush(place);
    Location visible = TestPlaces.onOwnObject(new Location(), jdbc);
    visible.setName("Xch Visible Station");
    visible.setHidden(false);
    visible.setCity(place);
    locationRepository.saveAndFlush(visible);
    Location hidden = TestPlaces.onOwnObject(new Location(), jdbc);
    hidden.setName("Xch Hidden Station");
    hidden.setHidden(true);
    hidden.setCity(place);
    locationRepository.saveAndFlush(hidden);

    client = new ExchangeClient();
    client.setClientId("versekit-test");
    client.setDisplayName("VerseKit");
    client.setStatus(ExchangeClientStatus.ACTIVE);
    client.setCapabilities(
        EnumSet.of(ExchangeCapability.CONNECT, ExchangeCapability.BLUEPRINTS_READ));
    clientRepository.saveAndFlush(client);
    setSwitch(true);
  }

  @Test
  void anAdminMemberReadsTheCatalogueWithTheReducedExchangeAuthentication() throws Exception {
    List<String> seen = new ArrayList<>();
    List<String> clients = new ArrayList<>();
    doAnswer(
            invocation -> {
              Authentication current = SecurityContextHolder.getContext().getAuthentication();
              current.getAuthorities().stream()
                  .map(GrantedAuthority::getAuthority)
                  .forEach(seen::add);
              clients.add(AuthenticatedSubject.authorizedParty(current).orElse(null));
              return invocation.callRealMethod();
            })
        .when(catalogService)
        .locations();

    mockMvc
        .perform(relayed("exchange.connect,exchange.blueprints.read,exchange.unknown"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[?(@.name == 'Xch Visible Station')]").exists())
        .andExpect(jsonPath("$.items[?(@.name == 'Xch Hidden Station')]").doesNotExist());

    assertThat(seen)
        .containsExactlyInAnyOrder(
            "ROLE_EXCHANGE_MEMBER",
            "XCH_KRT_MEMBER",
            "XCH_CAPABILITY:exchange.blueprints.read",
            "XCH_CAPABILITY:exchange.connect");
    assertThat(clients).containsExactly("versekit-test");
  }

  @Test
  void aLinkedPlaceCarriesItsStarmapGuidAndCuratedName() throws Exception {
    UUID cityGuid = UUID.fromString("5b0a2c7e-1f3d-4e8a-9c6b-2d4f8a1e7c30");
    UUID nodeGuid = UUID.fromString("0d6e9a41-7c2b-4f15-8e3a-9b1c4d7e2f60");
    City linked = new City();
    linked.setIdCity(990_462);
    linked.setName("Xch Linked City");
    linked.setHasRefineryTerminal(false);
    cityRepository.saveAndFlush(linked);
    Location onCity = new Location();
    onCity.setId(starmapObject(cityGuid, "Xch Starmap City Text"));
    onCity.setName("Xch Linked Station");
    onCity.setCity(linked);
    locationRepository.saveAndFlush(onCity);
    Location onNode = new Location();
    onNode.setName("Xch Node Station");
    onNode.setId(starmapObject(nodeGuid, "Xch Starmap Node Text"));
    locationRepository.saveAndFlush(onNode);
    jdbc.update(
        "UPDATE starmap_object SET p4k_hidden_at = now() WHERE id ="
            + " (SELECT id FROM location WHERE name = 'Xch Visible Station')");

    mockMvc
        .perform(relayed("exchange.connect"))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.items[?(@.name == 'Xch Linked Station')].guid").value(cityGuid.toString()))
        .andExpect(jsonPath("$.items[?(@.name == 'Xch Linked Station')].uex.id").value(990_462))
        .andExpect(
            jsonPath("$.items[?(@.name == 'Xch Node Station')].guid").value(nodeGuid.toString()))
        .andExpect(jsonPath("$.items[?(@.name == 'Xch Node Station')].uex").doesNotExist())
        .andExpect(jsonPath("$.items[?(@.name == 'Xch Visible Station')].guid").doesNotExist())
        .andExpect(jsonPath("$.items[?(@.name =~ /Xch Starmap.*/)]").doesNotExist());
  }

  @Test
  void aLocationNameLongerThanTheContractAllowsIsCutToItsLength() throws Exception {
    City place = new City();
    place.setIdCity(990_463);
    place.setName("Xch Longest City");
    place.setHasRefineryTerminal(false);
    cityRepository.saveAndFlush(place);
    String prefix = "Xch Longest Station ";
    Location longest = TestPlaces.onOwnObject(new Location(), jdbc);
    longest.setName(prefix + "x".repeat(STORED_NAME - prefix.length()));
    longest.setHidden(false);
    longest.setCity(place);
    locationRepository.saveAndFlush(longest);

    String answer =
        mockMvc
            .perform(relayed("exchange.connect"))
            .andExpect(status().isOk())
            .andExpect(
                jsonPath(
                        "$.items[?(@.name == '%s')]",
                        longest.getName().substring(0, PUBLISHED_NAME))
                    .exists())
            .andReturn()
            .getResponse()
            .getContentAsString();

    ExchangePublishedSchemas.assertMatches("location-list.schema.json", answer, "location list");
  }

  @Test
  void aBrowserSessionCannotReachTheExchangeLayerEvenAsAdmin() throws Exception {
    mockMvc
        .perform(
            get(PATH)
                .with(
                    jwt()
                        .jwt(token ->
                            token.subject(MEMBER.toString()).claim("azp", "basetool-frontend"))
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isForbidden());
  }

  @Test
  void theGatewayWithoutAnActingMemberCannotReachTheExchangeLayer() throws Exception {
    mockMvc.perform(get(PATH).with(gateway())).andExpect(status().isForbidden());
  }

  @Test
  void theSwitchOffRefusesWithTheGatewaysCode() throws Exception {
    setSwitch(false);

    mockMvc
        .perform(relayed("exchange.connect"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("EXCHANGE_DISABLED"));
  }

  @Test
  void aSuspendedClientIsRefusedWithTheGatewaysCode() throws Exception {
    client.setStatus(ExchangeClientStatus.SUSPENDED);
    clientRepository.saveAndFlush(client);

    mockMvc
        .perform(relayed("exchange.connect"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("CLIENT_SUSPENDED"));
  }

  @Test
  void aClientTheRegistryDoesNotListIsRefusedWithTheGatewaysCode() throws Exception {
    clientRepository.delete(client);
    clientRepository.flush();

    mockMvc
        .perform(relayed("exchange.connect"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("CLIENT_NOT_ALLOWED"));
  }

  @Test
  void aCapabilityTheRegistryDoesNotGrantIsNotEnough() throws Exception {
    mockMvc
        .perform(relayed("exchange.stock.write"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
  }

  @Test
  void theBackendRefusesAConnectionMadeBeforeTheMemberDisconnectedTheClient() throws Exception {
    Instant revokedAt = Instant.parse("2026-09-27T10:00:00Z");
    when(revocationMirror.revokedAt("versekit-test", MEMBER)).thenReturn(revokedAt);

    mockMvc
        .perform(
            relayed("exchange.connect")
                .header(
                    ActingMemberHeader.EXCHANGE_CONNECTED_AT_HEADER,
                    Long.toString(revokedAt.getEpochSecond())))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("CLIENT_REVOKED"));
    mockMvc
        .perform(relayed("exchange.connect"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("CLIENT_REVOKED"));
    mockMvc
        .perform(
            relayed("exchange.connect")
                .header(
                    ActingMemberHeader.EXCHANGE_CONNECTED_AT_HEADER,
                    Long.toString(revokedAt.getEpochSecond() + 1)))
        .andExpect(status().isOk());
  }

  @Test
  void anUnreadableRevocationMirrorFailsClosedWithTheGatewaysCode() throws Exception {
    when(revocationMirror.revokedAt("versekit-test", MEMBER))
        .thenThrow(new RedisConnectionFailureException("down"));

    mockMvc
        .perform(relayed("exchange.connect"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("REGISTRY_UNAVAILABLE"));
  }

  @Test
  void aBrowserSessionCannotSendTheRelayedIssueTime() throws Exception {
    mockMvc
        .perform(
            get(PATH)
                .with(
                    jwt()
                        .jwt(token ->
                            token.subject(MEMBER.toString()).claim("azp", "basetool-frontend")))
                .header(ActingMemberHeader.EXCHANGE_CONNECTED_AT_HEADER, "1790000000"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("ACTING_MEMBER_REFUSED"));
  }

  @Test
  void aClientWithoutTheStarmapScopeReadsTheLocationsOnlyUntilTheTransitionEnds() throws Exception {
    mockMvc.perform(relayed("exchange.connect")).andExpect(status().isOk());

    doReturn(false).when(scopeTransition).open();
    mockMvc
        .perform(relayed("exchange.connect"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
  }

  @Test
  void theStarmapScopeReadsTheLocationsOnceTheTransitionEnded() throws Exception {
    client.setCapabilities(
        EnumSet.of(ExchangeCapability.CONNECT, ExchangeCapability.CATALOG_STARMAP_READ));
    clientRepository.saveAndFlush(client);
    doReturn(false).when(scopeTransition).open();

    mockMvc
        .perform(relayed("exchange.connect,exchange.catalog.starmap.read"))
        .andExpect(status().isOk());
  }

  @Test
  void aResolveNeedsItsKindsDomainScopeOnceTheTransitionEnded() throws Exception {
    client.setCapabilities(
        EnumSet.of(
            ExchangeCapability.CONNECT,
            ExchangeCapability.BLUEPRINTS_READ,
            ExchangeCapability.CATALOG_ITEMS_READ));
    clientRepository.saveAndFlush(client);
    doReturn(false).when(scopeTransition).open();
    String scopes = "exchange.blueprints.read,exchange.catalog.items.read";

    mockMvc
        .perform(
            resolved("{\"kind\":\"ITEM\",\"refs\":[{\"name\":\"Xch Resolve Widget\"}]}", scopes))
        .andExpect(status().isOk());
    mockMvc
        .perform(
            resolved("{\"kind\":\"MATERIAL\",\"refs\":[{\"name\":\"Xch Resolvium\"}]}", scopes))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_MISSING"));
  }

  @Test
  void aPendingMemberIsStoppedByTheApprovalGate() throws Exception {
    User member = userRepository.findById(MEMBER).orElseThrow();
    member.setApprovalStatus(ApprovalStatus.PENDING);
    userRepository.saveAndFlush(member);

    mockMvc
        .perform(relayed("exchange.connect"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("PENDING_APPROVAL"));
  }

  /**
   * Builds a gateway request acting for the member, relayed for the test client.
   *
   * @param capabilities the relayed scopes
   * @return the request
   */
  private static @NotNull MockHttpServletRequestBuilder relayed(@NotNull String capabilities) {
    return get(PATH)
        .with(gateway())
        .header(ActingMemberHeader.ON_BEHALF_OF_HEADER, MEMBER.toString())
        .header(ActingMemberHeader.EXCHANGE_CLIENT_HEADER, "versekit-test")
        .header(ActingMemberHeader.EXCHANGE_CAPABILITIES_HEADER, capabilities)
        .header(ActingMemberHeader.EXCHANGE_INSTALLATION_HEADER, "k".repeat(43));
  }

  /**
   * Builds a gateway resolve request acting for the member, relayed for the test client.
   *
   * @param body the JSON body
   * @param capabilities the relayed scopes, comma-separated
   * @return the request
   */
  private static @NotNull MockHttpServletRequestBuilder resolved(
      @NotNull String body, @NotNull String capabilities) {
    return post(RESOLVE_PATH)
        .contentType(MediaType.APPLICATION_JSON)
        .content(body)
        .with(gateway())
        .header(ActingMemberHeader.ON_BEHALF_OF_HEADER, MEMBER.toString())
        .header(ActingMemberHeader.EXCHANGE_CLIENT_HEADER, "versekit-test")
        .header(ActingMemberHeader.EXCHANGE_CAPABILITIES_HEADER, capabilities)
        .header(ActingMemberHeader.EXCHANGE_INSTALLATION_HEADER, "k".repeat(43));
  }

  /**
   * The gateway's own service-account token.
   *
   * @return the request post-processor
   */
  private static @NotNull JwtRequestPostProcessor gateway() {
    return jwt().jwt(token -> token.subject(GATEWAY).claim("azp", "test-ingest-gateway"));
  }

  /**
   * Stores a P4K starmap object.
   *
   * @param guid its GUID
   * @param name its game-text name, which must never reach the exchange
   * @return the row id
   */
  private @NotNull UUID starmapObject(@NotNull UUID guid, @NotNull String name) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO starmap_object (id, p4k_uuid, name, version) VALUES (?, ?, ?, 0)",
        id,
        guid,
        name);
    return id;
  }

  /**
   * Sets the global exchange switch.
   *
   * @param enabled the state
   */
  private void setSwitch(boolean enabled) {
    ExchangeSettings settings =
        settingsRepository.findById(ExchangeSettings.SINGLETON_ID).orElseThrow();
    settings.setEnabled(enabled);
    settingsRepository.saveAndFlush(settings);
  }
}
