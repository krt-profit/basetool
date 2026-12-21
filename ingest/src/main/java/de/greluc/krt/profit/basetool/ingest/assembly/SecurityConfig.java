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

package de.greluc.krt.profit.basetool.ingest.assembly;

import de.greluc.krt.profit.basetool.ingest.auth.DpopProofReplayStores;
import de.greluc.krt.profit.basetool.ingest.auth.ExchangeDpopNonces;
import de.greluc.krt.profit.basetool.ingest.auth.ExchangeDpopProofValidation;
import de.greluc.krt.profit.basetool.ingest.auth.ExchangeTokenGateFilter;
import de.greluc.krt.profit.basetool.ingest.auth.IdentityProviderUnavailableFilter;
import de.greluc.krt.profit.basetool.ingest.auth.PublicUriDpopAuthenticationConverter;
import de.greluc.krt.profit.basetool.ingest.auth.SecurityProblemResponseHandler;
import de.greluc.krt.profit.basetool.ingest.config.ExchangeCorsProperties;
import de.greluc.krt.profit.basetool.ingest.config.ExchangeLimitProperties;
import de.greluc.krt.profit.basetool.ingest.config.ExchangeStoreProperties;
import de.greluc.krt.profit.basetool.ingest.config.IngestProperties;
import de.greluc.krt.profit.basetool.ingest.config.LoggingProperties;
import de.greluc.krt.profit.basetool.ingest.gate.CatalogScopeTransition;
import de.greluc.krt.profit.basetool.ingest.gate.ClientVersions;
import de.greluc.krt.profit.basetool.ingest.gate.ExchangeGateFilter;
import de.greluc.krt.profit.basetool.ingest.idempotency.ExchangeIdempotencyFilter;
import de.greluc.krt.profit.basetool.ingest.limits.ExchangeCatalogAccessFilter;
import de.greluc.krt.profit.basetool.ingest.limits.ExchangeLimitFilter;
import de.greluc.krt.profit.basetool.ingest.observability.CatalogMemberPseudonyms;
import de.greluc.krt.profit.basetool.ingest.observability.ExchangeRefusals;
import de.greluc.krt.profit.basetool.ingest.observability.UserIdMdcFilter;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRegistryReader;
import de.greluc.krt.profit.basetool.ingest.registry.ExchangeRevocationReader;
import de.greluc.krt.profit.basetool.ingest.relay.KeycloakTrustSupport;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeBudget;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeCatalogTransfers;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeIdempotency;
import de.greluc.krt.profit.basetool.ingest.store.ExchangeQuotas;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.DPoPAuthenticationProvider;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import tools.jackson.databind.ObjectMapper;

/**
 * Security configuration for the ingest gateway: a stateless JWT-bearer resource server with CSRF
 * ignored for {@code /exchange/**}, CORS only for approved browser extensions on {@code
 * /exchange/**} and a {@code default-src 'none'} CSP (REQ-INGEST-001).
 *
 * <p>Every exchange route requires an authenticated caller; the exchange filters decide the rest.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

  /** The methods an extension may use cross-origin on {@code /exchange/**}. */
  static final List<String> EXCHANGE_CORS_METHODS = List.of("GET", "POST", "OPTIONS");

  /** The request headers an extension may send cross-origin on {@code /exchange/**}. */
  static final List<String> EXCHANGE_CORS_REQUEST_HEADERS =
      List.of(
          "Authorization",
          "DPoP",
          "Content-Type",
          "Accept",
          "Accept-Language",
          "Idempotency-Key",
          "X-Correlation-Id",
          "User-Agent",
          ClientVersions.CLIENT_AGENT_HEADER);

  /** The answer headers an extension may read cross-origin on {@code /exchange/**}. */
  static final List<String> EXCHANGE_CORS_EXPOSED_HEADERS =
      List.of(
          "DPoP-Nonce",
          "WWW-Authenticate",
          "RateLimit",
          "RateLimit-Policy",
          "Retry-After",
          "Idempotency-Replayed",
          "X-Correlation-Id",
          "Date");

  /** How long a browser may cache an exchange preflight answer, in seconds. */
  static final long EXCHANGE_CORS_MAX_AGE_SECONDS = 600L;

  /**
   * Reduces {@code app.security.jwt.expected-audiences} to its non-blank entries; an empty result
   * disables the audience check.
   *
   * @param configured the raw bound list, possibly {@code null} or holding blank entries
   * @return the effective audiences, never {@code null}
   */
  public static @NotNull @Unmodifiable List<String> effectiveAudiences(
      @Nullable List<String> configured) {
    return configured == null
        ? List.of()
        : configured.stream().filter(StringUtils::hasText).map(String::trim).toList();
  }

  /**
   * Custom resource-server {@link JwtDecoder}, created only when expected audiences and/or an
   * internal {@code jwk-set-uri} are configured (REQ-SEC-024); otherwise Boot's decoder applies.
   *
   * <p>Validates signature, the public issuer and timestamps, plus {@code aud} when audiences are
   * set. The expected audience is {@code basetool-ingest}, not the backend's (REQ-INGEST-011).
   *
   * @param issuerUri the configured Keycloak issuer location (used for {@code iss} validation)
   * @param jwkSetUri the internal JWKS URL, or blank to derive keys from the issuer location
   * @param expectedAudiences the configured expected audiences; blank entries are ignored and an
   *     empty list leaves the audience unchecked
   * @param sslBundles the registered SSL bundles, consulted for the {@code keycloak-trust} pin when
   *     an internal {@code jwkSetUri} is used
   * @return a Nimbus decoder wired for the configured hardening knobs
   */
  @Bean
  @ConditionalOnExpression(
      "!'${app.security.jwt.expected-audiences:}'.isBlank()"
          + " or !'${app.security.jwt.jwk-set-uri:}'.isBlank()")
  JwtDecoder resourceServerJwtDecoder(
      @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuerUri,
      @Value("${app.security.jwt.jwk-set-uri:}") String jwkSetUri,
      @Value("${app.security.jwt.expected-audiences:}") List<String> expectedAudiences,
      SslBundles sslBundles) {
    NimbusJwtDecoder decoder = buildDecoder(issuerUri, jwkSetUri, sslBundles);
    List<OAuth2TokenValidator<Jwt>> validators = new ArrayList<>();
    validators.add(JwtValidators.createDefaultWithIssuer(issuerUri));
    List<String> audiences = effectiveAudiences(expectedAudiences);
    if (!audiences.isEmpty()) {
      validators.add(audienceValidator(audiences));
    }
    decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(validators));
    return decoder;
  }

  /**
   * Builds the {@link NimbusJwtDecoder} for {@link #resourceServerJwtDecoder}: issuer-location
   * discovery for a blank {@code jwkSetUri}, otherwise keys fetched from that URL over a {@link
   * KeycloakTrustSupport}-pinned client.
   *
   * @param issuerUri the Keycloak issuer location
   * @param jwkSetUri the internal JWKS URL, or blank for issuer-location discovery
   * @param sslBundles the registered SSL bundles
   * @return the Nimbus decoder (validators are attached by the caller)
   */
  static NimbusJwtDecoder buildDecoder(String issuerUri, String jwkSetUri, SslBundles sslBundles) {
    if (!StringUtils.hasText(jwkSetUri)) {
      return NimbusJwtDecoder.withIssuerLocation(issuerUri).build();
    }
    NimbusJwtDecoder.JwkSetUriJwtDecoderBuilder builder =
        NimbusJwtDecoder.withJwkSetUri(jwkSetUri)
            .jwsAlgorithms(
                algorithms -> algorithms.addAll(EnumSet.allOf(SignatureAlgorithm.class)));
    ClientHttpRequestFactory trusted =
        KeycloakTrustSupport.trustedRequestFactory(
            sslBundles, KeycloakTrustSupport.KEYCLOAK_TRUST_BUNDLE);
    if (trusted != null) {
      builder.restOperations(new RestTemplate(trusted));
    }
    return builder.build();
  }

  /**
   * Builds the {@code aud}-claim validator: a token passes only when its {@code aud} intersects
   * {@code expectedAudiences}.
   *
   * @param expectedAudiences the accepted audience values; an empty set matches no token
   * @return a validator that errors unless the JWT's {@code aud} intersects the expected set
   */
  @NotNull
  static OAuth2TokenValidator<Jwt> audienceValidator(List<String> expectedAudiences) {
    return new JwtClaimValidator<List<String>>(
        JwtClaimNames.AUD, aud -> aud != null && !Collections.disjoint(aud, expectedAudiences));
  }

  /**
   * The single {@link SecurityFilterChain}: CSRF ignored for {@code /exchange/**}, the
   * extension-only CORS, locked-down headers, the authorization matrix, JWT resource server, the
   * identity-provider-unavailable 503 and stateless sessions.
   *
   * @param http the Spring Security builder
   * @param objectMapper serializes the {@link IdentityProviderUnavailableFilter}'s 503 problem body
   * @param meterRegistry counts the identity-provider-unavailable 503 (REQ-OBS-011)
   * @param loggingProperties supplies the MDC key the {@link UserIdMdcFilter} writes the subject to
   * @param ingestProperties supplies the gateway's public origin, the DPoP {@code htu} comparison
   *     target
   * @param corsConfigurationSource the extension-only CORS source of {@link
   *     #corsConfigurationSource(ExchangeCorsProperties)}
   * @param exchangeCorsProperties binds each approved extension origin to its client in the {@link
   *     ExchangeGateFilter}
   * @param exchangeCatalogTransfers counts the catalogue transfers the {@link ExchangeLimitFilter}
   *     caps
   * @param catalogScopeTransition lets the {@link ExchangeGateFilter} admit a route of the
   *     catalogue scope transition (REQ-CATX-028,
   * @param catalogMemberPseudonyms pseudonymises the member in the {@link UserIdMdcFilter} on
   *     catalogue reads
   * @return the configured filter chain
   * @throws Exception propagated from {@link HttpSecurity#build()}
   */
  @Bean
  public SecurityFilterChain filterChain(
      HttpSecurity http,
      ObjectMapper objectMapper,
      MeterRegistry meterRegistry,
      LoggingProperties loggingProperties,
      IngestProperties ingestProperties,
      ExchangeDpopNonces exchangeNonces,
      ExchangeRefusals exchangeRefusals,
      ExchangeRegistryReader exchangeRegistryReader,
      ExchangeRevocationReader exchangeRevocationReader,
      ExchangeLimitProperties exchangeLimitProperties,
      ExchangeQuotas exchangeQuotas,
      ExchangeIdempotency exchangeIdempotency,
      ExchangeBudget exchangeBudget,
      ExchangeStoreProperties exchangeStoreProperties,
      CorsConfigurationSource corsConfigurationSource,
      ExchangeCorsProperties exchangeCorsProperties,
      ExchangeCatalogTransfers exchangeCatalogTransfers,
      CatalogScopeTransition catalogScopeTransition,
      CatalogMemberPseudonyms catalogMemberPseudonyms)
      throws Exception {
    SecurityProblemResponseHandler securityProblems =
        new SecurityProblemResponseHandler(
            objectMapper, meterRegistry, loggingProperties, exchangeNonces, exchangeRefusals);
    DpopProofReplayStores proofReplay =
        DpopProofReplayStores.of(exchangeLimitProperties, meterRegistry);
    CookieCsrfTokenRepository csrfRepo = CookieCsrfTokenRepository.withHttpOnlyFalse();
    csrfRepo.setCookieCustomizer(cookie -> cookie.sameSite("Strict").secure(true));
    http.csrf(csrf ->
            csrf.csrfTokenRepository(csrfRepo)
                .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
                .ignoringRequestMatchers("/exchange/**"))
        .cors(cors -> cors.configurationSource(corsConfigurationSource))
        .headers(SecurityConfig::securityHeaders)
        .authorizeHttpRequests(auth ->
            auth.requestMatchers("/actuator/health", "/actuator/health/**")
                .permitAll()
                .requestMatchers(
                    HttpMethod.GET, "/exchange/v1/openapi.json", "/exchange/v1/schemas/*")
                .permitAll()
                .anyRequest()
                .authenticated())
        .exceptionHandling(exceptions ->
            exceptions
                .authenticationEntryPoint(securityProblems)
                .accessDeniedHandler(securityProblems))
        .oauth2ResourceServer(oauth2 ->
            oauth2
                .withObjectPostProcessor(
                    new ObjectPostProcessor<DPoPAuthenticationProvider>() {
                      @Override
                      public <O extends DPoPAuthenticationProvider> O postProcess(O provider) {
                        provider.setDPoPProofVerifierFactory(
                            ExchangeDpopProofValidation.factory(exchangeNonces, proofReplay));
                        return provider;
                      }
                    })
                .dPoP(dpop ->
                    dpop.authenticationConverter(
                            new PublicUriDpopAuthenticationConverter(
                                ingestProperties.publicBaseUrl()))
                        .authenticationFailureHandler(
                            new org.springframework.security.web.authentication
                                .AuthenticationEntryPointFailureHandler(securityProblems)))
                .jwt(_ -> {})
                .authenticationEntryPoint(securityProblems)
                .accessDeniedHandler(securityProblems))
        .addFilterBefore(
            new IdentityProviderUnavailableFilter(objectMapper, meterRegistry, loggingProperties),
            org.springframework.security.oauth2.server.resource.web.authentication
                .BearerTokenAuthenticationFilter.class)
        .addFilterAfter(
            new UserIdMdcFilter(loggingProperties, catalogMemberPseudonyms),
            org.springframework.security.web.authentication.AuthenticationFilter.class)
        .addFilterAfter(
            new ExchangeTokenGateFilter(
                exchangeNonces, exchangeRefusals, objectMapper, loggingProperties, meterRegistry),
            UserIdMdcFilter.class)
        .addFilterAfter(
            new ExchangeGateFilter(
                exchangeRegistryReader,
                exchangeRevocationReader,
                exchangeRefusals,
                objectMapper,
                loggingProperties,
                meterRegistry,
                exchangeCorsProperties,
                catalogScopeTransition),
            ExchangeTokenGateFilter.class)
        .addFilterAfter(new ExchangeCatalogAccessFilter(meterRegistry), ExchangeGateFilter.class)
        .addFilterAfter(
            new ExchangeLimitFilter(
                exchangeLimitProperties,
                exchangeQuotas,
                exchangeCatalogTransfers,
                exchangeRefusals,
                objectMapper,
                loggingProperties,
                meterRegistry),
            ExchangeCatalogAccessFilter.class)
        .addFilterAfter(
            new ExchangeIdempotencyFilter(
                exchangeIdempotency,
                exchangeBudget,
                exchangeQuotas,
                exchangeStoreProperties,
                exchangeRefusals,
                objectMapper,
                loggingProperties,
                meterRegistry),
            ExchangeLimitFilter.class)
        .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
    return http.build();
  }

  /**
   * Applies the gateway's security headers to a chain: a {@code default-src 'none'} CSP, {@code
   * X-Frame-Options: DENY} and a preloadable one-year HSTS.
   *
   * @param headers the chain's header configurer
   */
  static void securityHeaders(@NotNull HeadersConfigurer<HttpSecurity> headers) {
    headers.contentSecurityPolicy(csp ->
        csp.policyDirectives(
            "default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'"));
    headers.frameOptions(HeadersConfigurer.FrameOptionsConfig::deny);
    headers.httpStrictTransportSecurity(
        hsts -> hsts.includeSubDomains(true).preload(true).maxAgeInSeconds(31_536_000L));
  }

  /**
   * CORS source admitting the approved browser-extension origins on {@code /exchange/**} and no
   * origin anywhere else, never with credentials (REQ-XCH-027, ADR-0303).
   *
   * @param corsProperties the admitted extension origins
   * @return a CORS source for the exchange paths, with an empty allowlist on all other paths
   */
  @NotNull
  @Bean
  public CorsConfigurationSource corsConfigurationSource(
      @NotNull ExchangeCorsProperties corsProperties) {
    CorsConfiguration exchange = new CorsConfiguration();
    exchange.setAllowedOriginPatterns(corsProperties.allowedOriginPatterns());
    exchange.setAllowedMethods(EXCHANGE_CORS_METHODS);
    exchange.setAllowedHeaders(EXCHANGE_CORS_REQUEST_HEADERS);
    exchange.setExposedHeaders(EXCHANGE_CORS_EXPOSED_HEADERS);
    exchange.setAllowCredentials(false);
    exchange.setMaxAge(EXCHANGE_CORS_MAX_AGE_SECONDS);
    CorsConfiguration elsewhere = new CorsConfiguration();
    elsewhere.setAllowedOriginPatterns(List.of());
    elsewhere.setAllowedMethods(List.of("POST", "OPTIONS"));
    elsewhere.setAllowCredentials(false);
    UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration("/exchange/**", exchange);
    source.registerCorsConfiguration("/**", elsewhere);
    return source;
  }
}
