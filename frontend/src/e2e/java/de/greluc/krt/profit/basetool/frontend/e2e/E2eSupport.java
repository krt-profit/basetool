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

package de.greluc.krt.profit.basetool.frontend.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.Request;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.options.Cookie;
import com.microsoft.playwright.options.LoadState;
import com.microsoft.playwright.options.RequestOptions;
import com.microsoft.playwright.options.WaitUntilState;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;

/**
 * Shared helpers for the E2E suite: launching the configured browser (Chromium / Firefox / WebKit),
 * driving the Keycloak login form, and reusing one authenticated session across the functional flow
 * tests.
 */
final class E2eSupport {

  /** Number of attempts for the Keycloak login flow before a timeout propagates. */
  private static final int LOGIN_MAX_ATTEMPTS = 3;

  /** The submit control of the Keycloak login form. */
  private static final String KEYCLOAK_SUBMIT = "#kc-login";

  /** Number of clicks {@link #submitKeycloakLogin} spends on getting the credential POST out. */
  private static final int KEYCLOAK_SUBMIT_ATTEMPTS = 2;

  /** Time, in milliseconds, one submit click has to put the credential POST on the wire. */
  private static final double KEYCLOAK_SUBMIT_TIMEOUT_MILLIS = 10_000;

  /** Path fragment of the Keycloak login form's action URL. */
  private static final String KEYCLOAK_AUTHENTICATE_PATH = "/login-actions/authenticate";

  /** Number of attempts for {@link #navigate}; the last attempt runs uncaught. */
  private static final int NAVIGATE_MAX_ATTEMPTS = 3;

  /**
   * Settle pause, in milliseconds, between a transient navigation abort and the retry. It gives the
   * reset HTTP/2 stream time to tear down so the re-issued GET opens a fresh one. Kept short
   * because the WebKit {@code INTERNAL_ERROR} reset clears almost immediately, and it only ever
   * runs on the abort path.
   */
  private static final int NAVIGATE_RETRY_BACKOFF_MILLIS = 500;

  /**
   * Time, in milliseconds, {@link #awaitFormPost} grants the post-submit document to arrive, and
   * then again to commit and load.
   */
  private static final double FORM_POST_TIMEOUT_MILLIS = 15_000;

  /** Per-attempt navigation timeout of {@link #navigate}, in milliseconds. */
  private static final double NAVIGATE_TIMEOUT_MILLIS = 45_000;

  /**
   * Lowercase message fragments that mark a {@code page.navigate(...)} failure as a transient
   * connection abort in Chromium, Firefox, WebKit or Playwright itself.
   */
  private static final List<String> NAVIGATION_ABORT_SIGNATURES =
      List.of(
          "internal_error",
          "frameabortednavigation",
          "ns_binding_aborted",
          "ns_error_abort",
          "err_aborted",
          "err_http2_protocol_error",
          "interrupted");

  /**
   * The Keycloak sign-in of each account, keyed by {@link #accountKey}. A later login of the same
   * account reuses it and skips the credential form; the application session is new every time.
   * {@link #forgetSignIns} empties it.
   */
  private static final Map<String, KeycloakSignIn> SIGN_INS = new ConcurrentHashMap<>();

  /**
   * File name of a saved session; {@code e2e-smoke.yml} keeps files of this name out of artifacts.
   */
  private static final String SESSION_FILE = "auth-state.json";

  private E2eSupport() {}

  /**
   * One account's Keycloak browser session.
   *
   * @param url a Keycloak URL the cookies are sent to
   * @param cookies the Keycloak cookies
   */
  private record KeycloakSignIn(String url, List<Cookie> cookies) {}

  /**
   * Launches a headless browser of the engine named by the {@code e2e.browser} system property
   * ({@code chromium}, {@code firefox} or {@code webkit}).
   *
   * <p>When {@code managesStack} is set, {@code host.docker.internal} is mapped to the loopback;
   * WebKit takes a proxy for that.
   *
   * @param playwright the Playwright entry point
   * @param managesStack whether an ephemeral local stack is in play (enables the issuer-host remap)
   * @return a launched headless browser of the configured engine
   */
  static Browser launchBrowser(Playwright playwright, boolean managesStack) {
    String engine = System.getProperty("e2e.browser", "chromium").toLowerCase(Locale.ROOT);
    return switch (engine) {
      case "chromium" -> launchChromium(playwright, managesStack);
      case "firefox" -> launchFirefox(playwright, managesStack);
      case "webkit" -> launchWebkit(playwright, managesStack);
      default ->
          throw new IllegalArgumentException(
              "Unknown e2e.browser '" + engine + "' (expected chromium, firefox or webkit)");
    };
  }

  /**
   * Launches headless Chromium, remapping {@code host.docker.internal} to the loopback via {@code
   * --host-resolver-rules} for the ephemeral stack (override with {@code -De2e.hostResolverRules}).
   *
   * @param playwright the Playwright entry point
   * @param managesStack whether the ephemeral stack is in play (enables the remap)
   * @return a launched headless Chromium browser
   */
  private static Browser launchChromium(Playwright playwright, boolean managesStack) {
    BrowserType.LaunchOptions options = new BrowserType.LaunchOptions().setHeadless(true);
    String resolverRules =
        System.getProperty(
            "e2e.hostResolverRules", managesStack ? "MAP host.docker.internal 127.0.0.1" : "");
    if (!resolverRules.isBlank()) {
      options.setArgs(List.of("--host-resolver-rules=" + resolverRules));
    }
    return playwright.chromium().launch(options);
  }

  /**
   * Launches headless Firefox with HTTP/2, keep-alive and the insecure-login field warning
   * disabled, and for the ephemeral stack maps {@code host.docker.internal} to the loopback.
   *
   * @param playwright the Playwright entry point
   * @param managesStack whether the ephemeral stack is in play (enables the local-domain remap)
   * @return a launched headless Firefox browser
   */
  private static Browser launchFirefox(Playwright playwright, boolean managesStack) {
    Map<String, Object> prefs = new HashMap<>();
    prefs.put("network.http.http2.enabled", false);
    prefs.put("network.http.keep-alive", false);
    prefs.put("security.insecure_field_warning.contextual.enabled", false);
    if (managesStack) {
      prefs.put("network.dns.localDomains", "host.docker.internal");
    }
    BrowserType.LaunchOptions options =
        new BrowserType.LaunchOptions().setHeadless(true).setFirefoxUserPrefs(prefs);
    return playwright.firefox().launch(options);
  }

  /**
   * Launches headless WebKit; for the ephemeral stack a {@link LoopbackHostProxy} leads {@code
   * host.docker.internal} to the loopback, because WebKit has no option that maps a host name.
   *
   * @param playwright the Playwright entry point
   * @param managesStack whether the ephemeral stack is in play (enables the proxy)
   * @return a launched headless WebKit browser
   */
  private static Browser launchWebkit(Playwright playwright, boolean managesStack) {
    BrowserType.LaunchOptions options = new BrowserType.LaunchOptions().setHeadless(true);
    if (managesStack) {
      options.setProxy(LoopbackHostProxy.start("host.docker.internal"));
    }
    return playwright.webkit().launch(options);
  }

  /**
   * Logs in through the Keycloak form and waits for the redirect back, retrying the whole flow up
   * to {@link #LOGIN_MAX_ATTEMPTS} times on timeout.
   *
   * @param page the page to drive
   * @param baseUrl the frontend origin
   * @param username Keycloak username
   * @param password Keycloak password
   * @throws TimeoutError if the login does not complete within {@link #LOGIN_MAX_ATTEMPTS} attempts
   */
  static void login(Page page, String baseUrl, String username, String password) {
    for (int attempt = 1; attempt < LOGIN_MAX_ATTEMPTS; attempt++) {
      try {
        attemptLogin(page, baseUrl, username, password);
        return;
      } catch (TimeoutError timeout) {
        System.out.printf(
            "[E2E][login] attempt %d/%d did not reach %s in time; retrying with a fresh"
                + " navigation%n",
            attempt, LOGIN_MAX_ATTEMPTS, baseUrl);
      }
    }
    attemptLogin(page, baseUrl, username, password);
  }

  /**
   * Performs one login attempt: opens the authorization endpoint and, unless Keycloak still knows
   * the account from an earlier login, submits the credentials and waits up to 30 s for the
   * redirect back. A failed attempt drops the remembered sign-in, so the next one uses the form.
   *
   * @param page the page to drive
   * @param baseUrl the frontend origin
   * @param username Keycloak username
   * @param password Keycloak password
   * @throws TimeoutError if the form never appears, no credential POST leaves ({@link
   *     #submitKeycloakLogin}), or the redirect back to {@code baseUrl} does not arrive within 30 s
   */
  private static void attemptLogin(Page page, String baseUrl, String username, String password) {
    BrowserContext context = page.context();
    String account = accountKey(baseUrl, username);
    KeycloakSignIn remembered = SIGN_INS.remove(account);
    if (remembered != null) {
      context.addCookies(remembered.cookies());
    }
    page.navigate(baseUrl + "/oauth2/authorization/keycloak");
    String keycloakUrl = remembered == null ? page.url() : remembered.url();
    if (!page.url().startsWith(baseUrl)) {
      submitKeycloakLogin(page, username, password);
      page.waitForURL(
          url -> url.startsWith(baseUrl), new Page.WaitForURLOptions().setTimeout(30_000));
    }
    acceptTermsIfPrompted(page, baseUrl);
    SIGN_INS.put(account, new KeycloakSignIn(keycloakUrl, context.cookies(keycloakUrl)));
  }

  /**
   * Makes the next login of every account open a new Keycloak session. Needed after a change of
   * rights, which the backend may not see within a running session (REQ-SEC-056).
   */
  static void forgetSignIns() {
    SIGN_INS.clear();
  }

  /**
   * Names an account of one deployment.
   *
   * @param baseUrl the frontend origin
   * @param username Keycloak username
   * @return the key of {@link #SIGN_INS}
   */
  private static String accountKey(String baseUrl, String username) {
    return username + '@' + baseUrl;
  }

  /**
   * Fills and submits the Keycloak login form, and returns once the credential POST to {@code
   * login-actions/authenticate} has left the browser.
   *
   * <p>The form page must reach its {@code load} state and show {@code #kc-login} first. A click
   * that sends no POST within {@link #KEYCLOAK_SUBMIT_TIMEOUT_MILLIS} is repeated, up to {@link
   * #KEYCLOAK_SUBMIT_ATTEMPTS} clicks in all, refilling any field that no longer holds its value.
   *
   * @param page the page showing the Keycloak login form, or navigating to it
   * @param username Keycloak username
   * @param password Keycloak password
   * @return the number of clicks it took until the POST left, at least 1
   * @throws TimeoutError if the form does not render, or no POST leaves after {@link
   *     #KEYCLOAK_SUBMIT_ATTEMPTS} clicks
   */
  static int submitKeycloakLogin(Page page, String username, String password) {
    page.waitForLoadState(LoadState.LOAD);
    Locator submit = page.locator(KEYCLOAK_SUBMIT);
    submit.waitFor();
    for (int attempt = 1; ; attempt++) {
      fillUnlessHeld(page.locator("#username"), username);
      fillUnlessHeld(page.locator("#password"), password);
      try {
        page.waitForRequest(
            E2eSupport::isKeycloakCredentialPost,
            new Page.WaitForRequestOptions().setTimeout(KEYCLOAK_SUBMIT_TIMEOUT_MILLIS),
            submit::click);
        return attempt;
      } catch (TimeoutError noPost) {
        if (attempt >= KEYCLOAK_SUBMIT_ATTEMPTS) {
          throw noPost;
        }
        System.out.printf(
            "[E2E][login] submit click %d/%d sent no POST to %s within %.0f ms; clicking again%n",
            attempt,
            KEYCLOAK_SUBMIT_ATTEMPTS,
            KEYCLOAK_AUTHENTICATE_PATH,
            KEYCLOAK_SUBMIT_TIMEOUT_MILLIS);
      }
    }
  }

  /**
   * Tells whether the submit button of the Keycloak login form ends inside the window without
   * scrolling.
   *
   * @param page the page showing the Keycloak login form
   * @return {@code true} when the button's lower edge is inside the window
   */
  static boolean isKeycloakSubmitInWindow(Page page) {
    return (Boolean)
        page.locator(KEYCLOAK_SUBMIT)
            .evaluate("button => button.getBoundingClientRect().bottom <= window.innerHeight");
  }

  /**
   * Fills {@code field} with {@code value} unless it already holds exactly that value, so a retry
   * does not refocus a field whose content survived.
   *
   * @param field the text or password input
   * @param value the value it must hold
   */
  private static void fillUnlessHeld(Locator field, String value) {
    if (!value.equals(field.inputValue())) {
      field.fill(value);
    }
  }

  /**
   * Reports whether {@code request} is the Keycloak login form's credential POST.
   *
   * @param request a request the page issued
   * @return {@code true} for a POST whose URL contains {@link #KEYCLOAK_AUTHENTICATE_PATH}
   */
  private static boolean isKeycloakCredentialPost(Request request) {
    return "POST".equals(request.method()) && request.url().contains(KEYCLOAK_AUTHENTICATE_PATH);
  }

  /**
   * Accepts the Terms-of-Use consent page if it appears after login (REQ-SEC-028); otherwise a
   * no-op.
   *
   * @param page the page that just completed the OIDC redirect
   * @param baseUrl the frontend origin
   */
  private static void acceptTermsIfPrompted(Page page, String baseUrl) {
    page.waitForLoadState();
    if (!page.url().startsWith(baseUrl + "/terms/accept")) {
      return;
    }
    System.out.println("[E2E][login] consent gate encountered; accepting the Terms of Use");
    page.click("#terms-accept-submit");
    page.waitForURL(
        url -> url.startsWith(baseUrl) && !url.contains("/terms/accept"),
        new Page.WaitForURLOptions().setTimeout(30_000));
  }

  /**
   * Starts a new application session and saves it as the account's Playwright storageState file.
   *
   * @param browser the test class's browser
   * @param baseUrl the frontend origin
   * @param username Keycloak username
   * @param password Keycloak password
   * @return path to the storageState JSON for {@code newContext(...setStorageStatePath(...))}
   */
  static Path authenticatedStorageState(
      Browser browser, String baseUrl, String username, String password) {
    try (BrowserContext context =
        browser.newContext(new Browser.NewContextOptions().setIgnoreHTTPSErrors(true))) {
      Page page = context.newPage();
      login(page, baseUrl, username, password);
      String account = username.replaceAll("[^A-Za-z0-9_-]", "_");
      Path path = Path.of("build", "e2e", "sessions", account, SESSION_FILE);
      Files.createDirectories(path.getParent());
      context.storageState(new BrowserContext.StorageStateOptions().setPath(path));
      return path;
    } catch (IOException e) {
      throw new IllegalStateException("Could not persist authenticated storageState", e);
    }
  }

  /**
   * Clicks a submit control and waits for the resulting form post via {@link #awaitFormPost}.
   *
   * @param submit the submit control (a {@code <button type="submit">}) to click
   */
  static void clickSubmit(Locator submit) {
    awaitFormPost(submit.page(), submit::click);
  }

  /**
   * Submits the mission create form and waits for the draft's AJAX response.
   *
   * @param page the mission create page
   * @return the status of the mission create response
   */
  static int submitMissionDraft(Page page) {
    return page.waitForResponse(
            response ->
                response.url().endsWith("/missions/ajax")
                    && "POST".equals(response.request().method()),
            new Page.WaitForResponseOptions().setTimeout(FORM_POST_TIMEOUT_MILLIS),
            () -> page.getByTestId("mission-save").click())
        .status();
  }

  /**
   * Selects the option with the given value in a searchable combobox (REQ-FE-011), looking up the
   * option only within this combobox's wrapper.
   *
   * @param comboInput the visible combobox textbox the enhancer rendered
   * @param value the option value to select
   */
  static void selectComboboxByValue(Locator comboInput, String value) {
    comboInput.click();
    comboInput
        .locator("xpath=..")
        .locator("li[role='option'][data-value='" + value + "']")
        .first()
        .click();
  }

  /**
   * Like {@link #selectComboboxByValue(Locator, String)}, but first types {@code searchText} to
   * narrow a server-side search picker (REQ-FE-016).
   *
   * @param comboInput the visible combobox textbox the enhancer rendered
   * @param value the option value to pick (matched via {@code data-value})
   * @param searchText the query to type first
   */
  static void selectComboboxByValue(Locator comboInput, String value, String searchText) {
    comboInput.click();
    comboInput.fill(searchText);
    comboInput
        .locator("xpath=..")
        .locator("li[role='option'][data-value='" + value + "']")
        .first()
        .click();
  }

  /**
   * Chooses a radio of a {@code krt-segmented} control by clicking the segment label that holds it
   * and asserts the radio checked.
   *
   * <p>The control's radios take no pointer events, so a user picks a segment through its label;
   * {@link Locator#check()} on the radio itself never reaches it.
   *
   * @param radio the radio input inside a {@code label.krt-segmented__item}
   */
  static void chooseSegment(@NotNull Locator radio) {
    radio.locator("xpath=ancestor::label[1]").click();
    assertThat(radio).isChecked();
  }

  /**
   * Selects the first option with a non-empty value in a searchable combobox.
   *
   * @param comboInput the visible combobox textbox the enhancer rendered
   */
  static void selectComboboxFirstOption(Locator comboInput) {
    comboInput.click();
    comboInput
        .locator("xpath=..")
        .locator("li[role='option']:not([data-value=''])")
        .first()
        .click();
  }

  /**
   * Clears an optional searchable combobox by picking its empty-value option (REQ-FE-011).
   *
   * @param comboInput the visible combobox textbox the enhancer rendered
   */
  static void clearCombobox(Locator comboInput) {
    comboInput.click();
    comboInput.locator("xpath=..").locator("li[role='option'][data-value='']").first().click();
  }

  /**
   * Runs a submit action that triggers a full-page form POST and waits until the resulting document
   * (the redirect target, or a non-redirect POST response) has loaded.
   *
   * <p>Returning on the document's response alone would leave its navigation in flight, so a
   * following {@link #navigate} would race it; the main frame must have committed that document's
   * URL and fired {@code load} first.
   *
   * @param page the page whose main-frame post-submit navigation to await
   * @param submitAction the action (typically a submit-button click) that starts the form POST
   */
  static void awaitFormPost(Page page, Runnable submitAction) {
    Response document =
        page.waitForResponse(
            response -> {
              Request request = response.request();
              if (!request.isNavigationRequest() || !"document".equals(request.resourceType())) {
                return false;
              }
              if ("GET".equals(request.method())) {
                return true;
              }
              int status = response.status();
              return "POST".equals(request.method()) && (status < 300 || status >= 400);
            },
            new Page.WaitForResponseOptions().setTimeout(FORM_POST_TIMEOUT_MILLIS),
            submitAction);
    String landing = withoutFragment(document.url());
    page.waitForURL(
        url -> withoutFragment(url).equals(landing),
        new Page.WaitForURLOptions()
            .setWaitUntil(WaitUntilState.LOAD)
            .setTimeout(FORM_POST_TIMEOUT_MILLIS));
  }

  /**
   * Strips the fragment from a URL, which the browser keeps on the committed URL but never sends.
   *
   * @param url an absolute URL
   * @return {@code url} without its {@code #fragment}, or unchanged when it has none
   */
  private static String withoutFragment(String url) {
    int hash = url.indexOf('#');
    return hash < 0 ? url : url.substring(0, hash);
  }

  /**
   * Waits until every request and navigation the page started before the call has been issued, by a
   * round trip to the server: the page cannot answer it before the handlers that ran earlier have
   * acted, so an effect that did not show up by now is not coming. It replaces a fixed sleep in a
   * check that something did not happen.
   *
   * @param page the page whose earlier actions are to have taken effect
   */
  static void settle(Page page) {
    page.evaluate("() => fetch('/impressum', { cache: 'no-store' }).then((r) => r.status)");
  }

  /**
   * Waits until the relay has let the page into live-sync rooms. A page hears only what changes
   * after it joined, so a test whose page is to follow a change waits for its room before it makes
   * the change (REQ-FE-015).
   *
   * @param page the page that is to follow a change
   * @param topics the rooms that carry the change
   */
  static void awaitRooms(Page page, String... topics) {
    page.waitForFunction(
        """
        (topics) => {
          const joined = window.krtLiveSync?.subscribedTopics() ?? [];
          return topics.every((topic) => joined.includes(topic));
        }
        """,
        List.of(topics));
  }

  /**
   * Waits until the relay has let the page into the live-sync room one of its parts names.
   *
   * @param part the part that carries {@code data-live-sync-topic}
   */
  static void awaitRoomOf(Locator part) {
    awaitRooms(part.page(), part.getAttribute("data-live-sync-topic"));
  }

  /**
   * Submits the sidebar switcher form to set the session's active org unit at any viewport.
   *
   * @param page a page that renders the switcher form
   * @param orgUnitId the unit to select, or an empty string for all available units
   */
  static void pinOrgUnit(Page page, String orgUnitId) {
    Locator switcher = page.locator("#squadron-switcher-select");
    page.waitForResponse(
        response ->
            response.url().endsWith("/me/active-org-unit")
                && response.request().method().equals("POST"),
        () ->
            switcher.evaluate(
                """
                (select, id) => {
                    select.value = id;
                    if (select.selectedIndex === -1) throw new Error('Org unit is not selectable: ' + id);
                    select.form.submit();
                }
                """,
                orgUnitId));
  }

  /**
   * Checks the first login redirect and preserves its cookies in the browser context.
   *
   * @param context a browser context without login cookies
   * @param url the protected page to request as a navigation
   */
  static void assertLoginRedirect(BrowserContext context, String url) {
    APIResponse response =
        context
            .request()
            .get(
                url,
                RequestOptions.create().setHeader("Sec-Fetch-Mode", "navigate").setMaxRedirects(0));
    try {
      assertEquals(302, response.status(), "a protected navigation must redirect to login");
      String location = response.headers().get("location");
      assertNotNull(location, "the login redirect must have a destination");
      URI requestedPage = URI.create(url);
      assertEquals(
          requestedPage.resolve("/oauth2/authorization/keycloak?prompt=none"),
          requestedPage.resolve(location),
          "the first login redirect must initiate silent SSO");
    } finally {
      response.dispose();
    }
  }

  /**
   * Navigates to {@code url}, retrying up to {@link #NAVIGATE_MAX_ATTEMPTS} times on a transient
   * abort ({@link #isTransientNavigationAbort}) or a timeout, with the context's cookie jar put
   * back when the failed attempt wiped it ({@link #restoreLostCookieJar}).
   *
   * @param page the page to navigate
   * @param url the absolute URL to load
   * @return the main-frame {@link Response} of the successful navigation
   * @throws PlaywrightException if every attempt is aborted or times out, or on the first
   *     non-transient navigation failure
   */
  static Response navigate(Page page, String url) {
    Page.NavigateOptions options = new Page.NavigateOptions().setTimeout(NAVIGATE_TIMEOUT_MILLIS);
    for (int attempt = 1; attempt < NAVIGATE_MAX_ATTEMPTS; attempt++) {
      List<Cookie> cookiesBefore = page.context().cookies();
      long started = System.nanoTime();
      try {
        return page.navigate(url, options);
      } catch (TimeoutError timeout) {
        System.out.printf(
            "[E2E][navigate] attempt %d/%d to %s timed out after %.0f ms; settling then retrying%n",
            attempt, NAVIGATE_MAX_ATTEMPTS, url, NAVIGATE_TIMEOUT_MILLIS);
      } catch (PlaywrightException abort) {
        if (!isTransientNavigationAbort(abort)) {
          throw abort;
        }
        System.out.printf(
            "[E2E][navigate] attempt %d/%d to %s aborted after %d ms (%s); settling then"
                + " retrying%n",
            attempt,
            NAVIGATE_MAX_ATTEMPTS,
            url,
            (System.nanoTime() - started) / 1_000_000,
            abortSummary(abort.getMessage()));
      }
      restoreLostCookieJar(page.context(), cookiesBefore, attempt, url);
      page.waitForTimeout(NAVIGATE_RETRY_BACKOFF_MILLIS);
      try {
        page.waitForLoadState(
            null, new Page.WaitForLoadStateOptions().setTimeout(NAVIGATE_TIMEOUT_MILLIS));
      } catch (TimeoutError settleTimeout) {
        System.out.printf(
            "[E2E][navigate] settle after attempt %d/%d to %s did not reach load state in time;"
                + " retrying anyway%n",
            attempt, NAVIGATE_MAX_ATTEMPTS, url);
      }
    }
    return page.navigate(url, options);
  }

  /**
   * Puts back the cookie jar a failed navigation attempt wiped from the whole context, so the retry
   * runs with the session the server still holds.
   *
   * <p>A no-op unless the context held cookies before the attempt and holds none after it.
   *
   * @param context the browser context of the navigating page
   * @param cookiesBefore the context's cookies before the attempt
   * @param attempt the 1-based number of the failed attempt
   * @param url the URL the attempt targeted
   */
  static void restoreLostCookieJar(
      BrowserContext context, List<Cookie> cookiesBefore, int attempt, String url) {
    if (cookiesBefore.isEmpty() || !context.cookies().isEmpty()) {
      return;
    }
    context.addCookies(cookiesBefore);
    System.out.printf(
        "[E2E][navigate] the browser context lost all %d cookies during attempt %d/%d to %s;"
            + " restored them for the retry%n",
        cookiesBefore.size(), attempt, NAVIGATE_MAX_ATTEMPTS, url);
  }

  /**
   * Picks the line of a Playwright error message that names the failure, rather than its opening
   * line.
   *
   * @param message the exception message, possibly {@code null}
   * @return the trimmed {@code message=} line, else the first non-blank line, else {@code
   *     "navigation aborted"}
   */
  private static String abortSummary(String message) {
    if (message == null) {
      return "navigation aborted";
    }
    List<String> lines = message.lines().map(String::strip).filter(l -> !l.isEmpty()).toList();
    return lines.stream()
        .filter(l -> l.startsWith("message="))
        .findFirst()
        .or(() -> lines.stream().findFirst())
        .orElse("navigation aborted");
  }

  /**
   * Reports whether a navigation failure carries one of the {@link #NAVIGATION_ABORT_SIGNATURES}.
   *
   * @param error the exception thrown by {@code page.navigate(...)}
   * @return {@code true} if the message carries a known transient-abort signature; {@code false}
   *     otherwise, including when the message is {@code null}
   */
  private static boolean isTransientNavigationAbort(PlaywrightException error) {
    String message = error.getMessage();
    if (message == null) {
      return false;
    }
    String lower = message.toLowerCase(Locale.ROOT);
    return NAVIGATION_ABORT_SIGNATURES.stream().anyMatch(lower::contains);
  }

  /**
   * Best-effort failure diagnostics: prints the current URL and writes the page HTML and a
   * screenshot under {@code build/e2e/<label>-failure.*}, so a CI run can see what the browser was
   * showing when a flow failed.
   *
   * <p>The HTML is written first, and a page too tall for a full-page capture falls back to a
   * viewport screenshot, so neither artefact is lost to the other's failure.
   *
   * @param page the page at the point of failure
   * @param label short prefix for the artifact filenames
   */
  static void dump(Page page, String label) {
    writeSnapshot(page, label, SnapshotOutcome.FAILURE);
  }

  /**
   * Captures successful page HTML and a screenshot under {@code build/e2e/<label>-success.*}.
   *
   * @param page the successfully verified page
   * @param label short prefix for the artifact filenames
   */
  static void capture(Page page, String label) {
    writeSnapshot(page, label, SnapshotOutcome.SUCCESS);
  }

  /**
   * Writes page diagnostics with filenames and log severity matching their outcome.
   *
   * @param page the observed page
   * @param label artifact filename prefix
   * @param outcome whether the page passed its assertions
   */
  private static void writeSnapshot(Page page, String label, SnapshotOutcome outcome) {
    Path dir = Path.of("build", "e2e");
    final String stem = label + "-" + outcome.fileSuffix;
    try {
      Files.createDirectories(dir);
      System.out.printf("%s %s url=%s%n", outcome.logPrefix, label, page.url());
      Files.writeString(dir.resolve(stem + ".html"), page.content());
    } catch (RuntimeException | IOException e) {
      System.out.println(outcome.logPrefix + " HTML dump failed: " + e);
    }
    Path screenshot = dir.resolve(stem + ".png");
    try {
      page.screenshot(new Page.ScreenshotOptions().setPath(screenshot).setFullPage(true));
    } catch (RuntimeException tooTall) {
      try {
        page.screenshot(new Page.ScreenshotOptions().setPath(screenshot));
      } catch (RuntimeException e) {
        System.out.println(outcome.logPrefix + " screenshot failed: " + e);
      }
    }
  }

  /** How long to wait for a filter panel to become reachable after the toggle click. */
  private static final double FILTER_PANEL_TIMEOUT_MS = 10_000;

  /**
   * Expands the page's collapsed filter panel (REQ-FE-021) and waits until its controls are
   * reachable; a no-op when the page has no collapsible panel.
   *
   * @param page the page under test
   */
  static void openFilterPanel(Page page) {
    Locator toggle = page.locator(".filter-toggle").first();
    if (toggle.count() == 0) {
      return;
    }
    if ("false".equals(toggle.getAttribute("aria-expanded"))) {
      toggle.click();
    }
    page.locator(".filter-panel")
        .first()
        .waitFor(new Locator.WaitForOptions().setTimeout(FILTER_PANEL_TIMEOUT_MS));
  }

  /**
   * Reports whether a Lager tree container is collapsed, judged by its {@code hidden} attribute,
   * not Playwright visibility.
   *
   * @param page the page showing a Lager tree
   * @param selector the CSS selector of a {@code .tree-group-items} or {@code .tree-stack-entries}
   *     container
   * @return {@code true} when the container is absent or carries {@code hidden}, {@code false} when
   *     it is shown
   */
  static boolean isLagerTreeCollapsed(Page page, String selector) {
    return Boolean.TRUE.equals(
        page.evaluate(
            "sel => { const el = document.querySelector(sel); return !el || el.hidden; }",
            selector));
  }

  /** Names page diagnostic outcomes and their artifact and log representations. */
  private enum SnapshotOutcome {
    SUCCESS("success", "[E2E][CAPTURE]"),
    FAILURE("failure", "[E2E][FAIL]");

    private final String fileSuffix;
    private final String logPrefix;

    SnapshotOutcome(String fileSuffix, String logPrefix) {
      this.fileSuffix = fileSuffix;
      this.logPrefix = logPrefix;
    }
  }
}
