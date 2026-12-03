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

package de.greluc.krt.profit.basetool.backend.identity.api;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import de.greluc.krt.profit.basetool.backend.kernel.ExternalServiceException;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Client for the Keycloak Admin REST API: the read-only scheduled user sync plus the Discord
 * account-linking writes {@link #linkDiscordIdentity}, {@link #unlinkDiscordIdentity} and {@link
 * #deleteUser} (REQ-SEC-026) and the realm-role mapping of the admin-OTP marker ({@link
 * #grantRealmRole}, {@link #revokeRealmRole}, REQ-SEC-082), which need the {@code manage-users}
 * role. No call needs {@code view-realm}.
 *
 * <p>Authenticates with {@code client_credentials} and pages all users; roles are not read, since
 * they are held in the Basetool (REQ-SEC-088). The Discord link is read only for users without a
 * local one. On failure the sync returns an empty list, which the scheduler treats as "skip this
 * run".
 */
@Service
@Slf4j
public class KeycloakService {

  /**
   * RFC 6750 {@code Bearer} prefix for the admin access token, kept in one place so the token is
   * never concatenated by hand where it could reach a log.
   */
  private static final String BEARER_PREFIX = "Bearer ";

  /**
   * Name of the Spring SSL bundle whose truststore pins the self-signed certificate the production
   * Keycloak presents on its internal {@code https://keycloak:18443} admin connector. Defined in
   * {@code application-prod.yml}; absent in dev/test, where the admin URL is plain HTTP.
   */
  private static final String KEYCLOAK_TRUST_BUNDLE = "keycloak-trust";

  /**
   * Alias of the Discord identity provider in the realm; must match the Keycloak configuration.
   * Used to pick the Discord entry from a user's federated identities (REQ-DATA-006).
   */
  private static final String DISCORD_IDP_ALIAS = "discord";

  /** Path segment of the {@code keycloak-spi} admin extension that ends one client's sessions. */
  static final String CLIENT_SESSION_EXTENSION = "basetool-exchange";

  /**
   * A user's directly mapped realm roles; read with {@code view-users}, written with {@code
   * manage-users}.
   */
  private static final String MAPPED_REALM_ROLES =
      "/admin/realms/{realm}/users/{id}/role-mappings/realm";

  /** The realm roles the service account may map to a user who does not hold them directly. */
  private static final String AVAILABLE_REALM_ROLES = MAPPED_REALM_ROLES + "/available";

  private final KeycloakSyncProperties properties;

  /** Micrometer registry for the {@code basetool_keycloak_sync_fetch_failures_total} counter. */
  private final MeterRegistry meterRegistry;

  /**
   * The Keycloak Admin API client, built once from the observed builder so every call is metered
   * and traced (REQ-OBS-009). Uses the truststore-pinned factory when {@link
   * #KEYCLOAK_TRUST_BUNDLE} is configured, otherwise the JVM default trust.
   */
  private final RestClient adminClient;

  /**
   * Wires the sync properties and builds the Keycloak Admin API client with its TLS trust.
   *
   * @param properties the {@code app.keycloak.sync.*} configuration
   * @param restClientBuilder a fresh, observed, prototype-scoped builder from {@code
   *     RestClientConfig}
   * @param sslBundles the SSL bundles, consulted for {@link #KEYCLOAK_TRUST_BUNDLE}
   * @param meterRegistry registry for the {@code basetool_keycloak_sync_fetch_failures_total}
   *     counter
   */
  public KeycloakService(
      @NotNull KeycloakSyncProperties properties,
      RestClient.@NotNull Builder restClientBuilder,
      @NotNull SslBundles sslBundles,
      MeterRegistry meterRegistry) {
    this.properties = properties;
    this.meterRegistry = meterRegistry;
    if (properties.adminUrl() != null) {
      restClientBuilder.baseUrl(properties.adminUrl());
    }
    ClientHttpRequestFactory trustedRequestFactory = buildTrustedRequestFactory(sslBundles);
    if (trustedRequestFactory != null) {
      restClientBuilder.requestFactory(trustedRequestFactory);
    }
    this.adminClient = restClientBuilder.build();
  }

  /**
   * Resolves the truststore-pinned request factory via {@link
   * KeycloakTrustSupport#trustedRequestFactory}. Hostname verification stays on, so the pinned
   * certificate must carry {@code dns:keycloak} in its SAN.
   *
   * @param sslBundles the registered Spring SSL bundles
   * @return a pinned request factory, or {@code null} to use the default {@link RestClient}
   * @throws IllegalStateException if the bundle exists but no TLS context can be built from it
   */
  @Nullable
  private static ClientHttpRequestFactory buildTrustedRequestFactory(SslBundles sslBundles) {
    ClientHttpRequestFactory factory =
        KeycloakTrustSupport.trustedRequestFactory(sslBundles, KEYCLOAK_TRUST_BUNDLE);
    if (factory == null) {
      log.debug(
          "No '{}' SSL bundle configured; using the default Keycloak admin client",
          KEYCLOAK_TRUST_BUNDLE);
    }
    return factory;
  }

  /**
   * Fetches all realm users and, for users not yet linked locally, their Discord link.
   *
   * <p>Returns an empty list when sync is disabled, the admin URL is unset, or any error occurs;
   * the scheduler then skips the run instead of marking users missing.
   *
   * @param knownDiscordLinkedIds users whose Discord link need not be re-read; never {@code null}
   * @return the users with their Discord link where read, or empty on failure
   */
  @NotNull
  public List<KeycloakUserDto> fetchUsers(@NotNull Set<UUID> knownDiscordLinkedIds) {
    if (!properties.enabled() || properties.adminUrl() == null) {
      log.debug("Keycloak sync disabled or admin URL missing");
      return Collections.emptyList();
    }

    try {
      String token = getAccessToken();
      List<KeycloakUserDto> roster = fetchAllUsers(token);

      List<KeycloakUserDto> result = new ArrayList<>(roster.size());
      for (KeycloakUserDto u : roster) {
        String discordUserId =
            (u.id() != null && !knownDiscordLinkedIds.contains(u.id()))
                ? fetchDiscordFederatedId(u.id(), token)
                : null;
        result.add(
            new KeycloakUserDto(u.id(), u.username(), u.email(), u.enabled(), discordUserId));
      }
      return List.copyOf(result);

    } catch (Exception e) {
      logFetchFailure(e);
      meterRegistry.counter(IdentityMetricNames.KEYCLOAK_SYNC_FETCH_FAILURES).increment();
      return Collections.emptyList();
    }
  }

  /**
   * Logs a swallowed {@link #fetchUsers(Set)} failure, naming the missing {@code view-users} grant
   * when the Admin API answered {@code 401} or {@code 403} (REQ-SEC-043).
   *
   * @param e the exception caught while fetching users; never {@code null}
   */
  private void logFetchFailure(@NotNull Exception e) {
    if (e instanceof RestClientResponseException rcre
        && (rcre.getStatusCode().value() == 401 || rcre.getStatusCode().value() == 403)) {
      log.error(
          "Keycloak Admin API rejected the user sync with {}: the '{}' service account is likely "
              + "missing the 'view-users' realm-management role. Grant it in Keycloak; the run is "
              + "skipped until then.",
          rcre.getStatusCode(),
          properties.clientId(),
          e);
    } else {
      log.error("Failed to fetch users from Keycloak", e);
    }
  }

  /**
   * Pages through {@code GET /users} with {@code first}/{@code max} until a short or empty page, so
   * users beyond the server's page cap are never mistaken for missing.
   *
   * @param token a valid admin access token
   * @return every Keycloak user; never {@code null}, possibly empty
   */
  @NotNull
  private List<KeycloakUserDto> fetchAllUsers(String token) {
    int pageSize = properties.pageSize();
    List<KeycloakUserDto> all = new ArrayList<>();
    int first = 0;
    while (true) {
      final int currentFirst = first;
      List<KeycloakUserDto> page =
          adminClient
              .get()
              .uri(uriBuilder ->
                  uriBuilder
                      .path("/admin/realms/{realm}/users")
                      .queryParam("first", currentFirst)
                      .queryParam("max", pageSize)
                      .build(properties.realm()))
              .header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + token)
              .retrieve()
              .body(new ParameterizedTypeReference<List<KeycloakUserDto>>() {});

      if (page == null || page.isEmpty()) {
        break;
      }
      all.addAll(page);
      if (page.size() < pageSize) {
        break;
      }
      first += pageSize;
    }
    return all;
  }

  /**
   * Reads the user's Discord snowflake from their {@code discord} federated identity, back-filling
   * the local link (REQ-DATA-006). Best-effort: any failure is logged without the id and yields
   * {@code null}, which the sync treats as "keep the existing link".
   *
   * @param userId the Keycloak user id
   * @param token a valid admin access token
   * @return the linked Discord snowflake, or {@code null} when absent or unreadable
   */
  @Nullable
  private String fetchDiscordFederatedId(UUID userId, String token) {
    try {
      return fetchDiscordLink(userId, token).map(DiscordLink::userId).orElse(null);
    } catch (Exception e) {
      log.warn("Failed to fetch federated identities for user {}", userId, e);
      return null;
    }
  }

  /**
   * Reads a Keycloak user's {@code discord} federated identity (snowflake and username) for the
   * account-linking flow (REQ-SEC-026). Not best-effort: failures propagate, except a {@code 404}
   * for a missing user, which yields empty.
   *
   * @param keycloakUserId the Keycloak user id (equal to the app user id / JWT subject)
   * @return the {@code discord} link, or {@link Optional#empty()} when the user has no link or no
   *     longer exists
   * @throws ExternalServiceException when the admin URL is unconfigured
   */
  public Optional<DiscordLink> readDiscordLink(@NotNull UUID keycloakUserId) {
    requireAdminUrl();
    try {
      return fetchDiscordLink(keycloakUserId, getAccessToken());
    } catch (HttpClientErrorException.NotFound userGone) {
      log.debug(
          "Keycloak user {} not found on discord-link read; treating as no link", keycloakUserId);
      return Optional.empty();
    }
  }

  /**
   * Attaches the {@code discord} federated identity to a Keycloak user. Idempotent: a {@code 409}
   * is success only if the user is already linked to the same snowflake. The snowflake is never
   * logged.
   *
   * @param keycloakUserId the target Keycloak user id
   * @param discordSnowflake the Discord snowflake to link; never {@code null} or blank
   * @param discordUsername the Discord username stored on the link; may be {@code null} or blank
   * @return whether the link was created by this call
   * @throws ExternalServiceException when the admin URL is unconfigured or the user is linked to a
   *     different Discord account
   */
  public boolean linkDiscordIdentity(
      @NotNull UUID keycloakUserId,
      @NotNull String discordSnowflake,
      @Nullable String discordUsername) {
    requireAdminUrl();
    Map<String, String> body = new HashMap<>();
    body.put("identityProvider", DISCORD_IDP_ALIAS);
    body.put("userId", discordSnowflake);
    if (discordUsername != null && !discordUsername.isBlank()) {
      body.put("userName", discordUsername.trim());
    }
    String token = getAccessToken();
    try {
      adminClient
          .post()
          .uri(
              "/admin/realms/{realm}/users/{id}/federated-identity/{provider}",
              properties.realm(),
              keycloakUserId,
              DISCORD_IDP_ALIAS)
          .header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + token)
          .contentType(MediaType.APPLICATION_JSON)
          .body(body)
          .retrieve()
          .toBodilessEntity();
      return true;
    } catch (HttpClientErrorException.Conflict conflict) {
      String existing =
          fetchDiscordLink(keycloakUserId, token).map(DiscordLink::userId).orElse(null);
      if (discordSnowflake.equals(existing)) {
        return false;
      }
      throw new ExternalServiceException(
          "Keycloak user " + keycloakUserId + " is already linked to a different Discord account");
    }
  }

  /**
   * Detaches the {@code discord} federated identity from a Keycloak user. Must precede linking the
   * identity to another user, because Keycloak does not prevent two holders and then fails every
   * Discord login of that member. Idempotent: a {@code 404} is success.
   *
   * @param keycloakUserId the Keycloak user to detach the identity from
   * @throws ExternalServiceException when the admin URL is unconfigured
   */
  public void unlinkDiscordIdentity(@NotNull UUID keycloakUserId) {
    requireAdminUrl();
    String token = getAccessToken();
    try {
      adminClient
          .delete()
          .uri(
              "/admin/realms/{realm}/users/{id}/federated-identity/{provider}",
              properties.realm(),
              keycloakUserId,
              DISCORD_IDP_ALIAS)
          .header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + token)
          .retrieve()
          .toBodilessEntity();
    } catch (HttpClientErrorException.NotFound notFound) {
      log.debug(
          "Keycloak user {} has no discord link to detach; treating as success", keycloakUserId);
    }
  }

  /**
   * Ends every session of a user, which also makes their offline tokens stale (REQ-XCH-008).
   * Idempotent: a {@code 404} is success.
   *
   * @param keycloakUserId the user
   * @throws ExternalServiceException when the admin URL is unconfigured
   */
  public void logoutUser(@NotNull UUID keycloakUserId) {
    requireAdminUrl();
    try {
      adminClient
          .post()
          .uri("/admin/realms/{realm}/users/{id}/logout", properties.realm(), keycloakUserId)
          .header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + getAccessToken())
          .retrieve()
          .toBodilessEntity();
    } catch (HttpClientErrorException.NotFound notFound) {
      log.debug("Keycloak user {} already absent on logout", keycloakUserId);
    }
  }

  /**
   * Removes a member's consent for a client, which also revokes the client's offline tokens for
   * that member (REQ-XCH-008). Idempotent: a {@code 404} is success.
   *
   * @param keycloakUserId the member
   * @param clientId the Keycloak client id
   * @throws ExternalServiceException when the admin URL is unconfigured
   */
  public void revokeConsent(@NotNull UUID keycloakUserId, @NotNull String clientId) {
    requireAdminUrl();
    try {
      adminClient
          .delete()
          .uri(
              "/admin/realms/{realm}/users/{id}/consents/{client}",
              properties.realm(),
              keycloakUserId,
              clientId)
          .header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + getAccessToken())
          .retrieve()
          .toBodilessEntity();
    } catch (HttpClientErrorException.NotFound notFound) {
      log.debug("Member had no consent for client {} to revoke", clientId);
    }
  }

  /**
   * Ends every online session of a member that holds the client and no other, so its refresh token
   * stops working (REQ-XCH-008). A session the client shares with another client, such as the
   * member's web login, is left alone: the Admin API can only end it whole.
   *
   * @param keycloakUserId the member
   * @param clientId the Keycloak client id
   * @return how many sessions holding the client were left because another client shares them
   * @throws ExternalServiceException when the admin URL is unconfigured
   */
  public int endSessionsHeldOnlyBy(@NotNull UUID keycloakUserId, @NotNull String clientId) {
    requireAdminUrl();
    String token = getAccessToken();
    List<Map<String, Object>> sessions;
    try {
      sessions =
          adminClient
              .get()
              .uri("/admin/realms/{realm}/users/{id}/sessions", properties.realm(), keycloakUserId)
              .header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + token)
              .retrieve()
              .body(new ParameterizedTypeReference<List<Map<String, Object>>>() {});
    } catch (HttpClientErrorException.NotFound absent) {
      return 0;
    }
    if (sessions == null) {
      return 0;
    }
    int shared = 0;
    for (Map<String, Object> userSession : sessions) {
      if (!(userSession.get("clients") instanceof Map<?, ?> clients)
          || !clients.containsValue(clientId)
          || !(userSession.get("id") instanceof String sessionId)) {
        continue;
      }
      if (clients.size() > 1) {
        shared++;
        continue;
      }
      try {
        adminClient
            .delete()
            .uri("/admin/realms/{realm}/sessions/{session}", properties.realm(), sessionId)
            .header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + token)
            .retrieve()
            .toBodilessEntity();
      } catch (HttpClientErrorException.NotFound ended) {
        log.debug("A session of client {} had already ended", clientId);
      }
    }
    return shared;
  }

  /**
   * Ends the client inside every session it shares with other clients, through the Basetool's
   * {@code basetool-exchange} admin extension in Keycloak, and revokes its offline sessions; the
   * member's other clients stay signed in (REQ-XCH-008).
   *
   * @param keycloakUserId the member
   * @param clientId the Keycloak client id
   * @return {@code false} when Keycloak does not serve the extension, which leaves the shared
   *     sessions to the gateway's {@code auth_time} check
   * @throws ExternalServiceException when the admin URL is unconfigured
   */
  public boolean endClientInSharedSessions(@NotNull UUID keycloakUserId, @NotNull String clientId) {
    requireAdminUrl();
    try {
      adminClient
          .delete()
          .uri(
              "/admin/realms/{realm}/{extension}/users/{id}/clients/{client}/sessions",
              properties.realm(),
              CLIENT_SESSION_EXTENSION,
              keycloakUserId,
              clientId)
          .header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + getAccessToken())
          .retrieve()
          .toBodilessEntity();
      return true;
    } catch (HttpClientErrorException.NotFound absent) {
      log.warn(
          "Keycloak serves no '{}' extension; the shared sessions of client {} stay open",
          CLIENT_SESSION_EXTENSION,
          clientId);
      return false;
    }
  }

  /**
   * Live check whether a Keycloak user still exists. Fail-closed: only a {@code 404} reports
   * absence; every other failure propagates.
   *
   * @param keycloakUserId the Keycloak user id (equal to the app user id / JWT subject)
   * @return {@code true} iff Keycloak confirms the user exists
   * @throws ExternalServiceException when the admin URL is unconfigured
   * @throws org.springframework.web.client.RestClientException when Keycloak cannot be reached or
   *     answers other than success or {@code 404}
   */
  public boolean userExists(@NotNull UUID keycloakUserId) {
    requireAdminUrl();
    try {
      adminClient
          .get()
          .uri("/admin/realms/{realm}/users/{id}", properties.realm(), keycloakUserId)
          .header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + getAccessToken())
          .retrieve()
          .toBodilessEntity();
      return true;
    } catch (HttpClientErrorException.NotFound absent) {
      log.debug("Keycloak user {} confirmed absent", keycloakUserId);
      return false;
    }
  }

  /**
   * Reads a user's Keycloak username by id through the users scope, which the admin client is
   * granted. Since usernames are realm-unique, {@code service-account-<clientId>} cannot be taken
   * by a hand-made account.
   *
   * @param keycloakUserId the Keycloak user id
   * @return the username, or empty when the user is absent
   * @throws ExternalServiceException when the admin URL is unconfigured
   */
  @NotNull
  public Optional<String> usernameOf(@NotNull UUID keycloakUserId) {
    requireAdminUrl();
    try {
      Map<String, Object> user =
          adminClient
              .get()
              .uri("/admin/realms/{realm}/users/{id}", properties.realm(), keycloakUserId)
              .header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + getAccessToken())
              .retrieve()
              .body(new ParameterizedTypeReference<Map<String, Object>>() {});
      if (user == null || user.get("username") == null) {
        return Optional.empty();
      }
      return Optional.of(user.get("username").toString());
    } catch (HttpClientErrorException.NotFound absent) {
      return Optional.empty();
    }
  }

  /**
   * Hard-deletes a Keycloak user, used to dispose of the throwaway Discord-registered user after
   * account linking (REQ-SEC-026). Idempotent: a {@code 404} is success.
   *
   * @param keycloakUserId the Keycloak user id to delete
   * @throws ExternalServiceException when the admin URL is unconfigured
   */
  public void deleteUser(@NotNull UUID keycloakUserId) {
    requireAdminUrl();
    try {
      adminClient
          .delete()
          .uri("/admin/realms/{realm}/users/{id}", properties.realm(), keycloakUserId)
          .header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + getAccessToken())
          .retrieve()
          .toBodilessEntity();
    } catch (HttpClientErrorException.NotFound notFound) {
      log.debug("Keycloak user {} already absent on delete", keycloakUserId);
    }
  }

  /**
   * Maps a realm role to a user unless they hold it directly already (REQ-SEC-082).
   *
   * <p>The role's id comes from the user's own role mappings, which {@code view-users} may read;
   * the realm's role endpoints need {@code view-realm}, which {@code backend-service} does not hold
   * (ADR-0355).
   *
   * @param keycloakUserId the Keycloak user id
   * @param roleName the realm role
   * @return {@code true} when this call mapped the role, {@code false} when the user held it
   * @throws ExternalServiceException when the admin URL is unconfigured or the realm has no such
   *     role the service account may map
   * @throws org.springframework.web.client.RestClientException when Keycloak cannot be reached or
   *     refuses a call
   */
  public boolean grantRealmRole(@NotNull UUID keycloakUserId, @NotNull String roleName) {
    requireAdminUrl();
    String token = getAccessToken();
    if (findRealmRole(keycloakUserId, MAPPED_REALM_ROLES, roleName, token).isPresent()) {
      return false;
    }
    RealmRole role =
        findRealmRole(keycloakUserId, AVAILABLE_REALM_ROLES, roleName, token)
            .orElseThrow(() ->
                new ExternalServiceException(
                    "Keycloak realm role " + roleName + " does not exist or cannot be mapped"));
    changeRealmRoleMapping(HttpMethod.POST, keycloakUserId, role, token);
    return true;
  }

  /**
   * Removes a realm role from a user if they hold it directly (REQ-SEC-082).
   *
   * @param keycloakUserId the Keycloak user id
   * @param roleName the realm role
   * @return {@code true} when this call removed the role, {@code false} when the user did not hold
   *     it
   * @throws ExternalServiceException when the admin URL is unconfigured
   * @throws org.springframework.web.client.RestClientException when Keycloak cannot be reached or
   *     refuses a call
   */
  public boolean revokeRealmRole(@NotNull UUID keycloakUserId, @NotNull String roleName) {
    requireAdminUrl();
    String token = getAccessToken();
    Optional<RealmRole> held = findRealmRole(keycloakUserId, MAPPED_REALM_ROLES, roleName, token);
    held.ifPresent(role -> changeRealmRoleMapping(HttpMethod.DELETE, keycloakUserId, role, token));
    return held.isPresent();
  }

  /**
   * Finds a realm role by name in one of a user's realm role lists.
   *
   * @param keycloakUserId the Keycloak user id
   * @param listPath {@link #MAPPED_REALM_ROLES} or {@link #AVAILABLE_REALM_ROLES}
   * @param roleName the realm role
   * @param token a valid admin access token
   * @return the role's id and name, or {@link Optional#empty()} when the list does not name it
   */
  private Optional<RealmRole> findRealmRole(
      @NotNull UUID keycloakUserId,
      @NotNull String listPath,
      @NotNull String roleName,
      @NotNull String token) {
    List<RealmRole> roles =
        adminClient
            .get()
            .uri(listPath, properties.realm(), keycloakUserId)
            .header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + token)
            .retrieve()
            .body(new ParameterizedTypeReference<List<RealmRole>>() {});
    if (roles == null) {
      return Optional.empty();
    }
    return roles.stream().filter(role -> roleName.equals(role.name())).findFirst();
  }

  /**
   * Adds ({@code POST}) or removes ({@code DELETE}) one realm role in a user's realm role mappings,
   * which the Admin API addresses by the role's id and name.
   *
   * @param method {@link HttpMethod#POST} to map, {@link HttpMethod#DELETE} to unmap
   * @param keycloakUserId the Keycloak user id
   * @param role the realm role as one of the user's role lists names it
   * @param token a valid admin access token
   */
  private void changeRealmRoleMapping(
      @NotNull HttpMethod method,
      @NotNull UUID keycloakUserId,
      @NotNull RealmRole role,
      @NotNull String token) {
    adminClient
        .method(method)
        .uri(MAPPED_REALM_ROLES, properties.realm(), keycloakUserId)
        .header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + token)
        .contentType(MediaType.APPLICATION_JSON)
        .body(List.of(role))
        .retrieve()
        .toBodilessEntity();
  }

  /**
   * Reads and parses a user's {@code discord} federated-identity entry; Admin API failures
   * propagate to the caller.
   *
   * @param userId the Keycloak user id
   * @param token a valid admin access token
   * @return the {@code discord} link, or {@link Optional#empty()} when the user has none
   */
  private Optional<DiscordLink> fetchDiscordLink(UUID userId, String token) {
    List<Map<String, Object>> identities =
        adminClient
            .get()
            .uri("/admin/realms/{realm}/users/{id}/federated-identity", properties.realm(), userId)
            .header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + token)
            .retrieve()
            .body(new ParameterizedTypeReference<List<Map<String, Object>>>() {});
    if (identities == null) {
      return Optional.empty();
    }
    return identities.stream()
        .filter(i -> DISCORD_IDP_ALIAS.equals(i.get("identityProvider")))
        .map(KeycloakService::toDiscordLink)
        .filter(Objects::nonNull)
        .findFirst();
  }

  /**
   * Maps a raw federated-identity JSON map to a {@link DiscordLink}, or {@code null} when it
   * carries no usable snowflake ({@code userId} absent/blank).
   *
   * @param identity one entry from the federated-identity list
   * @return the parsed link, or {@code null} when the snowflake is missing/blank
   */
  @Nullable
  private static DiscordLink toDiscordLink(Map<String, Object> identity) {
    if (!(identity.get("userId") instanceof String rawId) || rawId.trim().isEmpty()) {
      return null;
    }
    String userName =
        (identity.get("userName") instanceof String rawName && !rawName.trim().isEmpty())
            ? rawName.trim()
            : null;
    return new DiscordLink(rawId.trim(), userName);
  }

  /**
   * Guards a write against an unconfigured admin URL, failing with a clear message rather than a
   * downstream NPE when {@link #adminClient} would resolve a relative path against no base URL at
   * all.
   *
   * @throws ExternalServiceException when the Keycloak admin URL is not configured
   */
  private void requireAdminUrl() {
    if (properties.adminUrl() == null) {
      throw new ExternalServiceException("Keycloak admin URL is not configured");
    }
  }

  /**
   * A Keycloak {@code discord} federated-identity link: the Discord snowflake and the stored
   * Discord username (which may be absent). Never logged.
   *
   * @param userId the Discord user id (snowflake)
   * @param userName the stored Discord username, or {@code null} when the link carries none
   */
  public record DiscordLink(@NotNull String userId, @Nullable String userName) {}

  /**
   * A realm role as the Admin API lists it in a user's role mappings, and as a role-mapping write
   * names it.
   *
   * @param id the role's id
   * @param name the role's name
   */
  @JsonIgnoreProperties(ignoreUnknown = true)
  record RealmRole(@NotNull String id, @NotNull String name) {}

  private String getAccessToken() {
    MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
    formData.add("grant_type", "client_credentials");
    formData.add("client_id", properties.clientId());
    formData.add("client_secret", properties.clientSecret());

    try {
      Map response =
          adminClient
              .post()
              .uri("/realms/{realm}/protocol/openid-connect/token", properties.realm())
              .contentType(MediaType.APPLICATION_FORM_URLENCODED)
              .body(formData)
              .retrieve()
              .body(Map.class);

      if (response != null && response.containsKey("access_token")) {
        return (String) response.get("access_token");
      }

      throw new ExternalServiceException(
          "Could not retrieve access token from Keycloak. Response: " + response);
    } catch (RestClientResponseException e) {
      throw new ExternalServiceException(
          "Keycloak returned error: " + e.getStatusCode() + " - " + e.getResponseBodyAsString(), e);
    }
  }
}
