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

package de.greluc.krt.profit.basetool.frontend.audit.web;

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.audit.client.AuditBackendClient;
import de.greluc.krt.profit.basetool.frontend.audit.model.AuditEventDto;
import de.greluc.krt.profit.basetool.frontend.audit.model.AuditRowView;
import de.greluc.krt.profit.basetool.frontend.bank.model.BankAuditEventDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ExchangeClientDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Unit tests for {@link AdminAuditLogPageController}: the tab routing (bank vs the generic areas),
 * the adaptation of both DTO shapes into the uniform {@link AuditRowView}, the per-tab export
 * endpoint + event-type list, and the in-place fragment selector (REQ-AUDIT-002).
 */
@SuppressWarnings("unchecked")
class AdminAuditLogPageControllerTest {

  /**
   * The non-bank area tabs, mirroring the controller's private domain list. Every generic audit
   * event type the backend can emit must be offered by one of these tabs, and every type they offer
   * must be one the backend can emit.
   */
  private static final List<String> GENERIC_DOMAINS =
      List.of(
          "INVENTORY",
          "JOB_ORDER",
          "REFINERY",
          "PERSONAL_INVENTORY",
          "MISSION",
          "OPERATION",
          "ROLE",
          "MARKET",
          "HANGAR",
          "BLUEPRINT",
          "CONNECTED_APPS",
          "SUPPLY",
          "PURCHASING",
          "CATALOGUE",
          "PATCH_CHANGE",
          "REPUTATION",
          "TRADE_ROUTE",
          "LOADOUT");

  private BackendApiClient backendApiClient;
  private AdminAuditLogPageController controller;

  @BeforeEach
  void setUp() {
    backendApiClient = mock(BackendApiClient.class);
    controller = new AdminAuditLogPageController(new AuditBackendClient(backendApiClient));
  }

  @Test
  void bankTab_readsBankEndpointAndAdaptsAccountNoAsSubject() {
    Model model = new ConcurrentModel();
    BankAuditEventDto bankRow =
        new BankAuditEventDto(
            UUID.randomUUID(),
            Instant.now(),
            "banker_jo",
            "DEPOSIT_BOOKED",
            UUID.randomUUID(),
            "KB-0001",
            null,
            null,
            "+100 aUEC",
            "basetool-frontend");
    when(backendApiClient.get(contains("/api/v1/bank/admin/audit"), anyTypeRef()))
        .thenReturn(new PageResponse<>(List.of(bankRow), 0, 50, 1, 1, List.of()));

    String view = controller.auditLog("BANK", null, null, null, null, null, 0, null, model);

    assertEquals("audit/admin/audit-log", view);
    assertEquals("BANK", model.getAttribute("activeDomain"));
    assertEquals("/api/proxy/audit/BANK/export", model.getAttribute("exportEndpoint"));
    assertEquals("/api/proxy/audit/BANK", model.getAttribute("purgeEndpoint"));
    PageResponse<AuditRowView> events = (PageResponse<AuditRowView>) model.getAttribute("events");
    assertNotNull(events);
    AuditRowView row = events.content().get(0);
    assertEquals("KB-0001", row.subject());
    assertEquals("admin.bank.audit.event.DEPOSIT_BOOKED", row.eventLabelKey());
    List<String> eventTypes = (List<String>) model.getAttribute("eventTypes");
    assertTrue(eventTypes.contains("WIPE_RESET_EXECUTED"));
  }

  @Test
  void inventoryTab_readsGenericEndpointAndAdaptsSubjectLabel() {
    Model model = new ConcurrentModel();
    AuditEventDto genericRow =
        new AuditEventDto(
            UUID.randomUUID(),
            Instant.now(),
            "INVENTORY",
            "INVENTORY_ITEM_CREATED",
            "logi_jo",
            UUID.randomUUID(),
            "Quantanium @ Port Olisar",
            null,
            "qty=5.0",
            "basetool-android");
    when(backendApiClient.get(contains("/api/v1/audit/{domain}"), anyTypeRef(), eq("INVENTORY")))
        .thenReturn(new PageResponse<>(List.of(genericRow), 0, 50, 1, 1, List.of()));

    String view = controller.auditLog("INVENTORY", null, null, null, null, null, 0, null, model);

    assertEquals("audit/admin/audit-log", view);
    assertEquals("INVENTORY", model.getAttribute("activeDomain"));
    assertEquals("/api/proxy/audit/INVENTORY/export", model.getAttribute("exportEndpoint"));
    assertEquals("/api/proxy/audit/INVENTORY", model.getAttribute("purgeEndpoint"));
    PageResponse<AuditRowView> events = (PageResponse<AuditRowView>) model.getAttribute("events");
    AuditRowView row = events.content().get(0);
    assertEquals("Quantanium @ Port Olisar", row.subject());
    assertEquals("admin.audit.event.INVENTORY_ITEM_CREATED", row.eventLabelKey());
  }

  @Test
  void roleTab_offersRolePermissionsChangedFilterWithLabel() throws Exception {
    Model model = new ConcurrentModel();
    stubEveryTrailRead(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));

    controller.auditLog("ROLE", null, null, null, null, null, 0, null, model);

    List<String> eventTypes = (List<String>) model.getAttribute("eventTypes");
    assertNotNull(eventTypes);
    assertTrue(
        eventTypes.contains("ROLE_PERMISSIONS_CHANGED"),
        "ROLE audit filter list is missing ROLE_PERMISSIONS_CHANGED");
    assertEquals("admin.audit.event.", model.getAttribute("eventKeyPrefix"));
    Properties labels = loadDefaultBundle();
    assertTrue(
        labels.containsKey("admin.audit.event.ROLE_PERMISSIONS_CHANGED"),
        "Missing i18n label admin.audit.event.ROLE_PERMISSIONS_CHANGED");
  }

  @Test
  void roleTab_offersMemberRankChangedFilterWithLabel() throws Exception {
    Model model = new ConcurrentModel();
    stubEveryTrailRead(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));

    controller.auditLog("ROLE", null, null, null, null, null, 0, null, model);

    List<String> eventTypes = (List<String>) model.getAttribute("eventTypes");
    assertNotNull(eventTypes);
    assertTrue(
        eventTypes.contains("MEMBER_RANK_CHANGED"),
        "ROLE audit filter list is missing MEMBER_RANK_CHANGED");
    Properties labels = loadDefaultBundle();
    assertTrue(
        labels.containsKey("admin.audit.event.MEMBER_RANK_CHANGED"),
        "Missing i18n label admin.audit.event.MEMBER_RANK_CHANGED");
  }

  /** The loadout area is its own tab right after the trade routes (REQ-LOADOUT-045). */
  @Test
  void loadoutTab_followsTheTradeRoutesAndOffersItsEventTypes() throws Exception {
    stubEveryTrailRead(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));
    Model model = new ConcurrentModel();

    controller.auditLog("LOADOUT", null, null, null, null, null, 0, null, model);

    assertEquals("LOADOUT", model.getAttribute("activeDomain"));
    assertEquals("/api/proxy/audit/LOADOUT/export", model.getAttribute("exportEndpoint"));
    List<String> domains = (List<String>) model.getAttribute("domains");
    assertNotNull(domains);
    assertEquals(domains.indexOf("TRADE_ROUTE") + 1, domains.indexOf("LOADOUT"));
    assertEquals(
        List.of(
            "LOADOUT_CREATED",
            "LOADOUT_DELETED",
            "LOADOUT_LABEL_CHANGED",
            "LOADOUT_EQUIPMENT_CHANGED",
            "LOADOUT_ACTIVE_CHANGED",
            "LOADOUT_ACTIVE_CLEARED_BY_PATCH",
            "LOADOUT_SHARED",
            "LOADOUT_SHARE_ENDED",
            "LOADOUT_REPORTS_CLOSED",
            "LOADOUT_REPORT_CLEANUP_FINISHED",
            "SHARING_BAN_SET",
            "SHARING_BAN_LIFTED",
            "LOADOUTS_PURGED_ON_USER_DELETION",
            "LOADOUT_AUDIT_EXPORTED",
            "LOADOUT_AUDIT_PURGED"),
        model.getAttribute("eventTypes"));
  }

  /** The reputation area is its own tab right after the patch change (REQ-REP-004). */
  @Test
  void reputationTab_followsThePatchChangeAndOffersItsEventTypes() throws Exception {
    stubEveryTrailRead(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));
    Model model = new ConcurrentModel();

    controller.auditLog("REPUTATION", null, null, null, null, null, 0, null, model);

    assertEquals("REPUTATION", model.getAttribute("activeDomain"));
    assertEquals("/api/proxy/audit/REPUTATION/export", model.getAttribute("exportEndpoint"));
    List<String> domains = (List<String>) model.getAttribute("domains");
    assertNotNull(domains);
    assertEquals(domains.indexOf("PATCH_CHANGE") + 1, domains.indexOf("REPUTATION"));
    assertEquals(
        List.of(
            "REPUTATION_STANDING_SET",
            "REPUTATION_STANDING_CLEARED",
            "REPUTATION_SHARING_CHANGED",
            "REPUTATION_STANDINGS_RESET_BY_PATCH",
            "REPUTATION_AUDIT_EXPORTED",
            "REPUTATION_AUDIT_PURGED"),
        model.getAttribute("eventTypes"));
  }

  /** The trade-route area is its own tab right after the reputation (REQ-TRADE-170). */
  @Test
  void tradeRouteTab_followsTheReputationAndOffersItsEventTypes() throws Exception {
    stubEveryTrailRead(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));
    Model model = new ConcurrentModel();

    controller.auditLog("TRADE_ROUTE", null, null, null, null, null, 0, null, model);

    assertEquals("TRADE_ROUTE", model.getAttribute("activeDomain"));
    assertEquals("/api/proxy/audit/TRADE_ROUTE/export", model.getAttribute("exportEndpoint"));
    List<String> domains = (List<String>) model.getAttribute("domains");
    assertNotNull(domains);
    assertEquals(domains.indexOf("REPUTATION") + 1, domains.indexOf("TRADE_ROUTE"));
    assertEquals(
        List.of(
            "SAVED_ROUTE_CREATED",
            "SAVED_ROUTE_LABEL_CHANGED",
            "SAVED_ROUTE_CONTENT_REPLACED",
            "SAVED_ROUTE_DELETED",
            "SHARED_ROUTE_CREATED",
            "SHARED_ROUTE_REVOKED",
            "UNIT_ROUTE_CREATED",
            "UNIT_ROUTE_LABEL_CHANGED",
            "UNIT_ROUTE_CONTENT_REPLACED",
            "UNIT_ROUTE_DELETED",
            "TRADE_ROUTE_SETTINGS_CHANGED",
            "STOP_RATINGS_RESET",
            "STOP_RATING_CLEANUP_FINISHED",
            "TRADE_ROUTES_PURGED_ON_USER_DELETION",
            "TRADE_ROUTE_AUDIT_EXPORTED",
            "TRADE_ROUTE_AUDIT_PURGED"),
        model.getAttribute("eventTypes"));
  }

  /**
   * The patch-change area is its own tab right after the catalogue, offering its six event types;
   * the refinery's summary event of a patch change stays in the refinery tab (REQ-PATCH-009).
   */
  @Test
  void patchChangeTab_followsTheCatalogueAndOffersItsEventTypes() throws Exception {
    stubEveryTrailRead(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));
    Model model = new ConcurrentModel();

    controller.auditLog("PATCH_CHANGE", null, null, null, null, null, 0, null, model);

    assertEquals("PATCH_CHANGE", model.getAttribute("activeDomain"));
    assertEquals("/api/proxy/audit/PATCH_CHANGE/export", model.getAttribute("exportEndpoint"));
    List<String> domains = (List<String>) model.getAttribute("domains");
    assertNotNull(domains);
    assertEquals(domains.indexOf("CATALOGUE") + 1, domains.indexOf("PATCH_CHANGE"));
    assertEquals(
        List.of(
            "PATCH_CHANGE_TRIGGERED",
            "PATCH_CHANGE_LABEL_CORRECTED",
            "PATCH_CHANGE_PHASE_ENDED",
            "PATCH_CHANGE_RELOCATED",
            "HOME_LOCATION_PREFERENCE_SET",
            "PATCH_CHANGE_AUDIT_EXPORTED",
            "PATCH_CHANGE_AUDIT_PURGED"),
        model.getAttribute("eventTypes"));

    Model refinery = new ConcurrentModel();
    controller.auditLog("REFINERY", null, null, null, null, null, 0, null, refinery);
    List<String> refineryTypes = (List<String>) refinery.getAttribute("eventTypes");
    assertNotNull(refineryTypes);
    assertTrue(refineryTypes.contains("REFINERY_ORDERS_CANCELED_BY_PATCH"));

    Model jobOrders = new ConcurrentModel();
    controller.auditLog("JOB_ORDER", null, null, null, null, null, 0, null, jobOrders);
    List<String> jobOrderTypes = (List<String>) jobOrders.getAttribute("eventTypes");
    assertNotNull(jobOrderTypes);
    assertTrue(jobOrderTypes.contains("JOB_ORDER_MONEY_CURRENCY_WIPED"));

    Properties labels = loadDefaultBundle();
    assertTrue(labels.containsKey("admin.audit.domain.PATCH_CHANGE"));
    assertTrue(labels.containsKey("admin.audit.event.JOB_ORDER_MONEY_CURRENCY_WIPED"));
    assertTrue(labels.containsKey("admin.audit.event.HOME_LOCATION_PREFERENCE_SET"));
  }

  @Test
  void unknownDomain_fallsBackToBankTab() {
    Model model = new ConcurrentModel();
    stubEveryTrailRead(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));

    controller.auditLog("NONSENSE", null, null, null, null, null, 0, null, model);

    assertEquals("BANK", model.getAttribute("activeDomain"));
  }

  @Test
  void fragmentResults_returnsResultsFragmentSelector() {
    Model model = new ConcurrentModel();
    stubEveryTrailRead(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));

    String view =
        controller.auditLog("REFINERY", null, null, null, null, null, 0, "results", model);

    assertEquals("audit/admin/audit-log :: auditResults", view);
  }

  @Test
  void everyProducedBankAuditEventType_isFilterableAndLabelled() throws Exception {
    Set<String> produced = bankAuditEventTypesFromOpenApi();
    assertTrue(produced.contains("HOLDER_TRANSFER"), "sanity: openapi should list HOLDER_TRANSFER");

    Model model = new ConcurrentModel();
    stubEveryTrailRead(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));
    controller.auditLog("BANK", null, null, null, null, null, 0, null, model);
    List<String> filterTypes = (List<String>) model.getAttribute("eventTypes");
    assertNotNull(filterTypes);
    Properties labels = loadDefaultBundle();

    for (String type : produced) {
      assertTrue(
          filterTypes.contains(type),
          "BANK audit filter list (AdminAuditLogPageController) is missing produced event type "
              + type);
      assertTrue(
          labels.containsKey("admin.bank.audit.event." + type),
          "Missing i18n label admin.bank.audit.event." + type);
    }
  }

  @Test
  void everyProducedGenericAuditEventType_isFilterableAndLabelled() throws Exception {
    Set<String> produced = genericAuditEventTypesFromOpenApi();
    assertTrue(
        produced.contains("MEMBERSHIP_GRANTED"),
        "sanity: openapi should list the ROLE-domain MEMBERSHIP_GRANTED");

    Set<String> filterable = offeredGenericEventTypes();
    Properties labels = loadDefaultBundle();

    for (String type : produced) {
      assertTrue(
          filterable.contains(type),
          "No area tab (AdminAuditLogPageController) offers produced event type " + type);
      assertTrue(
          labels.containsKey("admin.audit.event." + type),
          "Missing i18n label admin.audit.event." + type);
    }
  }

  @Test
  void everyOfferedGenericAuditEventType_isProducedByTheBackend() throws Exception {
    Set<String> produced = genericAuditEventTypesFromOpenApi();

    for (String type : offeredGenericEventTypes()) {
      assertTrue(
          produced.contains(type),
          "An area tab (AdminAuditLogPageController) offers event type "
              + type
              + ", which the backend does not produce");
    }
  }

  @Test
  void everyOfferedBankAuditEventType_isProducedAndLabelledInBothBundles() throws Exception {
    Set<String> produced = bankAuditEventTypesFromOpenApi();
    Model model = new ConcurrentModel();
    stubEveryTrailRead(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));
    controller.auditLog("BANK", null, null, null, null, null, 0, null, model);
    List<String> offered = (List<String>) model.getAttribute("eventTypes");
    assertNotNull(offered);

    for (String type : offered) {
      assertTrue(
          produced.contains(type),
          "The BANK tab (AdminAuditLogPageController) offers event type "
              + type
              + ", which is no bank audit event type");
    }
    assertEveryTypeLabelled(offered, "admin.bank.audit.event.");
  }

  @Test
  void everyOfferedGenericAuditEventType_isLabelledInBothBundles() throws Exception {
    assertEveryTypeLabelled(offeredGenericEventTypes(), "admin.audit.event.");
  }

  /**
   * Asserts that the German and the English bundle each carry a label for every given event type
   * under the given key prefix.
   *
   * @param types the event-type names a filter dropdown offers
   * @param prefix the message-key prefix the page resolves those labels under
   * @throws Exception when a bundle cannot be read
   */
  private static void assertEveryTypeLabelled(Iterable<String> types, String prefix)
      throws Exception {
    for (String bundleName : List.of("/messages_de.properties", "/messages_en.properties")) {
      Properties bundle = loadBundle(bundleName);
      for (String type : types) {
        assertTrue(
            bundle.containsKey(prefix + type),
            "Missing i18n label " + prefix + type + " in " + bundleName);
      }
    }
  }

  /**
   * The event types the generic area tabs offer as filters, collected over every tab of {@link
   * #GENERIC_DOMAINS}.
   *
   * @return the offered event-type names
   */
  private Set<String> offeredGenericEventTypes() {
    stubEveryTrailRead(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));
    Set<String> filterable = new HashSet<>();
    for (String domain : GENERIC_DOMAINS) {
      Model model = new ConcurrentModel();
      controller.auditLog(domain, null, null, null, null, null, 0, null, model);
      List<String> types = (List<String>) model.getAttribute("eventTypes");
      assertNotNull(types, "no event-type list for domain " + domain);
      filterable.addAll(types);
    }
    return filterable;
  }

  /**
   * The bank audit event types the backend can emit, read from the {@code BankAuditEventDto
   * .eventType} enum in the committed openapi document.
   *
   * @return the produced bank audit event-type names
   * @throws Exception when the spec cannot be located or parsed
   */
  private static Set<String> bankAuditEventTypesFromOpenApi() throws Exception {
    return auditEventTypesFromOpenApi("BankAuditEventDto");
  }

  /**
   * The generic-area audit event types the backend can emit, read from the {@code
   * AuditEventDto.eventType} enum in the committed openapi document, across all non-bank domains.
   *
   * @return the produced generic audit event-type names
   * @throws Exception when the spec cannot be located or parsed
   */
  private static Set<String> genericAuditEventTypesFromOpenApi() throws Exception {
    return auditEventTypesFromOpenApi("AuditEventDto");
  }

  /**
   * Reads the {@code eventType} enum of one audit DTO schema from the committed openapi document,
   * located by walking up from the working directory.
   *
   * @param schema the openapi schema name, {@code BankAuditEventDto} or {@code AuditEventDto}
   * @return the enum constant names declared for that schema's {@code eventType}
   * @throws Exception when the spec cannot be located or parsed
   */
  private static Set<String> auditEventTypesFromOpenApi(String schema) throws Exception {
    Path relative = Paths.get("backend", "src", "main", "resources", "api", "openapi.json");
    Path spec = null;
    for (Path dir = Paths.get("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
      Path candidate = dir.resolve(relative);
      if (Files.isRegularFile(candidate)) {
        spec = candidate;
        break;
      }
    }
    assertNotNull(spec, "Could not locate backend/src/main/resources/api/openapi.json");
    JsonNode root = JsonMapper.builder().build().readTree(Files.readString(spec));
    JsonNode enumNode =
        root.path("components")
            .path("schemas")
            .path(schema)
            .path("properties")
            .path("eventType")
            .path("enum");
    assertTrue(
        enumNode.isArray() && !enumNode.isEmpty(),
        schema + ".eventType enum not found in openapi.json");
    Set<String> types = new HashSet<>();
    for (JsonNode value : enumNode) {
      types.add(value.asString());
    }
    return types;
  }

  /**
   * Loads the default {@code messages.properties} bundle (where {@code Properties.load} decodes the
   * {@code \\uXXXX} escapes); the de/en bundles mirror its keys (pinned by {@code
   * MessageBundleConsistencyTest}).
   *
   * @return the default message bundle
   * @throws Exception when the bundle cannot be read
   */
  private static Properties loadDefaultBundle() throws Exception {
    return loadBundle("/messages.properties");
  }

  /**
   * Loads one message bundle from the test classpath, decoding its {@code \\uXXXX} escapes.
   *
   * @param resource the classpath resource, e.g. {@code /messages_en.properties}
   * @return the loaded bundle
   * @throws Exception when the bundle cannot be read
   */
  private static Properties loadBundle(String resource) throws Exception {
    Properties bundle = new Properties();
    try (InputStream in = AdminAuditLogPageControllerTest.class.getResourceAsStream(resource)) {
      assertNotNull(in, resource + " not on the test classpath");
      bundle.load(in);
    }
    return bundle;
  }

  @Test
  void genericTab_forwardsTheClientFilterAndRendersTheRowsClient() {
    Model model = new ConcurrentModel();
    AuditEventDto row =
        new AuditEventDto(
            UUID.randomUUID(),
            Instant.now(),
            "ROLE",
            "ROLE_GRANTED",
            "admin_jo",
            UUID.randomUUID(),
            "ALPHA",
            UUID.randomUUID(),
            "rank=OL",
            "basetool-android");
    when(backendApiClient.get(contains("/api/v1/audit/{domain}"), anyTypeRef(), eq("ROLE")))
        .thenReturn(new PageResponse<>(List.of(row), 0, 50, 1, 1, List.of()));

    controller.auditLog("ROLE", null, null, null, null, "basetool-android", 0, null, model);

    String auditUri = auditUri();
    assertTrue(
        auditUri.contains("clientId=basetool-android"),
        "the client filter must reach the backend, not just the page: " + auditUri);

    assertEquals("basetool-android", model.getAttribute("filterClientId"));
    PageResponse<AuditRowView> events = (PageResponse<AuditRowView>) model.getAttribute("events");
    assertNotNull(events);
    assertEquals("basetool-android", events.content().getFirst().clientId());
  }

  @Test
  void aRegistryClientIsOfferedByNameAndRelayedAsAFilter() {
    Model model = new ConcurrentModel();
    when(backendApiClient.get(contains("/api/v1/connected-apps/admin/clients"), anyTypeRef()))
        .thenReturn(
            List.of(
                new ExchangeClientDto(
                    UUID.randomUUID(),
                    "versekit",
                    "VerseKit",
                    "ACTIVE",
                    List.of("exchange.connect"),
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    Instant.now(),
                    null,
                    0L)));
    when(backendApiClient.get(contains("/api/v1/audit/{domain}"), anyTypeRef(), eq("INVENTORY")))
        .thenReturn(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));

    controller.auditLog("INVENTORY", null, null, null, null, "versekit", 0, null, model);

    assertTrue(auditUri().contains("clientId=versekit"));
    assertEquals(
        List.of("basetool-frontend", "basetool-android", "versekit", "other", "none"),
        model.getAttribute("clientIds"));
    assertEquals(Map.of("versekit", "VerseKit"), model.getAttribute("clientNames"));
  }

  @Test
  void unknownClientFilter_isDroppedRatherThanRelayed() {
    Model model = new ConcurrentModel();
    stubEveryTrailRead(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));

    controller.auditLog("MISSION", null, null, null, null, "other&size=9999", 0, null, model);

    String auditUri = auditUri();
    assertFalse(
        auditUri.contains("clientId"),
        "an unknown client filter must not reach the backend: " + auditUri);
    assertNull(model.getAttribute("filterClientId"));
  }

  @Test
  void eventTypeFilter_isNarrowedToTheActiveTabsOwnTypes() {
    Model model = new ConcurrentModel();
    stubEveryTrailRead(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));

    controller.auditLog("MISSION", null, null, null, "ACCOUNT_CREATED", null, 0, null, model);

    String auditUri = auditUri();
    assertFalse(
        auditUri.contains("eventType"),
        "a bank event type must not be relayed on the mission tab: " + auditUri);
    assertNull(model.getAttribute("filterEventType"));
  }

  @Test
  void periodAndActorFilters_areRelayedInTheirCanonicalForm() {
    Model model = new ConcurrentModel();
    Instant from = Instant.parse("2026-01-01T00:00:00Z");
    Instant to = Instant.parse("2026-02-01T00:00:00Z");
    UUID actor = UUID.fromString("11111111-2222-3333-4444-555555555555");
    stubEveryTrailRead(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));

    controller.auditLog("MISSION", from, to, actor, null, null, 0, null, model);

    String auditUri = auditUri();
    assertTrue(auditUri.contains("from=2026-01-01T00:00:00Z"), auditUri);
    assertTrue(auditUri.contains("to=2026-02-01T00:00:00Z"), auditUri);
    assertTrue(auditUri.contains("actorUserId=" + actor), auditUri);
  }

  @Test
  void genericTab_keepsTheClientFilterAcrossPaging() {
    Model model = new ConcurrentModel();
    stubEveryTrailRead(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));

    controller.auditLog("MISSION", null, null, null, null, "other", 0, null, model);

    String paginationBaseUrl = (String) model.getAttribute("paginationBaseUrl");
    assertNotNull(paginationBaseUrl);
    assertTrue(
        paginationBaseUrl.contains("clientId=other"),
        "pagination must preserve the client filter: " + paginationBaseUrl);
  }

  @Test
  void bankTab_offersAndForwardsTheClientFilterToo() {
    Model model = new ConcurrentModel();
    stubEveryTrailRead(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));

    controller.auditLog("BANK", null, null, null, null, "basetool-android", 0, null, model);

    assertEquals("basetool-android", model.getAttribute("filterClientId"));
    assertFalse(((List<String>) model.getAttribute("clientIds")).isEmpty());
    String auditUri = auditUri();
    assertTrue(
        auditUri.contains("clientId=basetool-android"),
        "the bank endpoint takes a clientId parameter now: " + auditUri);
    assertTrue(((String) model.getAttribute("paginationBaseUrl")).contains("clientId="));
  }

  @Test
  void bankTab_carriesTheRowsClientThroughTheAdapter() {
    Model model = new ConcurrentModel();
    BankAuditEventDto bankRow =
        new BankAuditEventDto(
            UUID.randomUUID(),
            Instant.now(),
            "banker_jo",
            "DEPOSIT_BOOKED",
            UUID.randomUUID(),
            "KB-0001",
            null,
            null,
            "+100 aUEC",
            "basetool-android");
    when(backendApiClient.get(contains("/api/v1/bank/admin/audit"), anyTypeRef()))
        .thenReturn(new PageResponse<>(List.of(bankRow), 0, 50, 1, 1, List.of()));

    controller.auditLog("BANK", null, null, null, null, null, 0, null, model);

    PageResponse<AuditRowView> events = (PageResponse<AuditRowView>) model.getAttribute("events");
    assertNotNull(events);
    assertEquals("basetool-android", events.content().getFirst().clientId());
  }

  @Test
  void everyOfferedClientFilterValue_carriesALabel() throws Exception {
    Model model = new ConcurrentModel();
    stubEveryTrailRead(new PageResponse<>(List.of(), 0, 50, 0, 0, List.of()));
    controller.auditLog("INVENTORY", null, null, null, null, null, 0, null, model);

    List<String> clientIds = (List<String>) model.getAttribute("clientIds");
    assertNotNull(clientIds);
    assertTrue(clientIds.contains("basetool-android"), "the app must be filterable");
    assertTrue(clientIds.contains("other"), "an unrecognised client must be filterable");
    assertTrue(clientIds.contains("none"), "a system write must be filterable");
    Properties labels = loadDefaultBundle();
    for (String clientId : clientIds) {
      assertNotNull(
          labels.getProperty("admin.audit.client." + clientId),
          "missing admin.audit.client." + clientId + " label for an offered filter value");
    }
  }

  @Test
  void backendFailure_setsErrorAttribute() {
    Model model = new ConcurrentModel();
    when(backendApiClient.get(any(String.class), anyTypeRef()))
        .thenThrow(new RuntimeException("down"));
    when(backendApiClient.get(any(String.class), anyTypeRef(), any()))
        .thenThrow(new RuntimeException("down"));

    controller.auditLog("JOB_ORDER", null, null, null, null, null, 0, null, model);

    assertEquals("admin.audit.error.load", model.getAttribute("error"));
  }

  /**
   * Returns the audit-log URI the controller requested, among its backend reads.
   *
   * @return the audit path with its query
   */
  private String auditUri() {
    List<String> uris = new java.util.ArrayList<>();
    org.mockito.Mockito.mockingDetails(backendApiClient).getInvocations().stream()
        .filter(i -> "get".equals(i.getMethod().getName()))
        .forEach(i -> uris.add(i.getArgument(0)));
    return uris.stream()
        .filter(u -> !u.startsWith("/api/v1/connected-apps/admin/clients"))
        .findFirst()
        .orElseThrow();
  }

  /**
   * Answers every audit-trail read, the bank trail's plain read and an area trail's template read
   * alike, with the given page.
   *
   * @param page the page every read returns
   */
  private void stubEveryTrailRead(PageResponse<?> page) {
    when(backendApiClient.get(any(String.class), anyTypeRef())).thenReturn(page);
    when(backendApiClient.get(any(String.class), anyTypeRef(), any())).thenReturn(page);
  }
}
