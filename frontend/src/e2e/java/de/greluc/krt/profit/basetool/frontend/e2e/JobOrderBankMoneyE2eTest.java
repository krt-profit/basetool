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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/** Exercises the default Bank path through the ordinary order actions. */
@Tag("e2e")
class JobOrderBankMoneyE2eTest {
  @RegisterExtension static final E2eStackExtension STACK = new E2eStackExtension();

  private static final String ADMIN = "test-admin";
  private static final String WRITER = "test-bank-member";
  private static final String MEMBER = "test-order-writer";
  private static final String EMPLOYEE = "test-bank-employee";
  private static final String STAFF = "test-bank-management";
  private static final String FOUR_MILLION = "4000000";
  private static final String SIX_MILLION = "6000000";
  private static final String TEN_MILLION = "10000000";
  private static final String ONE_MILLION = "1000000";

  /** Covers the KRT-borne fee of the account payout at any configured rate up to a third. */
  private static final long KRT_FEE_RESERVE = 100_000;

  /** Handles two real deposits, existing funds and requester transfers without an order holder. */
  @Test
  void creditsAndReturnsThroughAccountPositions() {
    assumeTrue(STACK.managesStack(), "requires isolated Bank and Order fixtures");
    var seeder = new BackendSeeder();
    var fixture = seed(seeder);
    String base = STACK.baseUrl();
    var options = new Browser.NewContextOptions().setIgnoreHTTPSErrors(true);
    try (var playwright = Playwright.create();
        var browser = E2eSupport.launchBrowser(playwright, true);
        var orderContext = browser.newContext(options);
        var staffContext = browser.newContext(options)) {
      var order = orderContext.newPage();
      var staff = staffContext.newPage();
      try {
        E2eSupport.login(order, base, WRITER, password(WRITER));
        E2eSupport.navigate(order, base + "/orders/create?lang=de");
        String orderPath =
            JobOrderMoneyE2eTest.createOrder(
                order, base, fixture.collectionUnit(), fixture.requesterUnit(), TEN_MILLION);
        String money = orderPath + "/money";
        String operation = recoverPendingDeposit(order, money, fixture);
        figure(order, "order-money-provided", "0");
        order.waitForFunction(
            "topic => window.krtLiveSync?.subscribedTopics().includes(topic)",
            "order:" + orderPath.substring("/orders/".length()));

        E2eSupport.login(staff, base, STAFF, password(STAFF));
        E2eSupport.navigate(staff, base + "/bank/requests");
        reject(staff, pendingRequest(seeder, fixture.wrongAccount(), 5_000_000));
        assertThat(order.getByTestId("order-money-bank-repair")).isVisible();
        order.getByTestId("order-money-bank-repair").click();
        assertThat(order.getByTestId("order-money-repair-bank")).isChecked();
        assertThat(order.getByTestId("order-money-repair-bank-free")).isHidden();
        assertThat(order.locator("#order-money-repair-modal .krt-modal-foot .btn-ghost"))
            .isFocused();
        order.getByTestId("order-money-repair-account").selectOption(fixture.collectionAccount());
        order.getByTestId("order-money-repair-amount").fill(FOUR_MILLION);
        String repairPath = money + "/operations/" + operation + "/bank-replacement";
        var replacement = post(order, repairPath, "order-money-repair-save");
        assertEquals(operation, replacement.get("operationId").getAsString());
        assertEquals(2, replacement.get("linkedRevision").getAsInt());
        assertEquals("WAITING", replacement.get("state").getAsString());
        assertThat(order.getByTestId("order-money-repair-save")).isHidden();
        prepareDeposit(order, fixture, fixture.collectionAccount(), SIX_MILLION);
        confirm(
            staff,
            pendingRequest(seeder, fixture.collectionAccount(), 4_000_000),
            fixture.holderA());
        figure(order, "order-money-provided", "4.000.000");

        assertThat(order.getByTestId("order-money-amount")).hasValue("6.000.000");
        assertThat(order.getByTestId("order-money-bank-account"))
            .hasValue(fixture.collectionAccount());
        assertThat(order.getByTestId("order-money-bank")).isChecked();
        var second = post(order, money + "/provisions", "order-money-save");
        assertEquals("WAITING", second.get("state").getAsString());
        confirm(
            staff,
            pendingRequest(seeder, fixture.collectionAccount(), 6_000_000),
            fixture.holderB());
        figure(order, "order-money-provided", "10.000.000");
        assertEquals(0, balance(seeder, fixture.wrongAccount()));
        assertEquals(10_000_000, balance(seeder, fixture.collectionAccount()));

        order.getByTestId("order-money-provide").click();
        order.getByTestId("order-money-bank-purpose").selectOption("AUTHORISATION");
        order.getByTestId("order-money-bank-account").selectOption(fixture.collectionAccount());
        order.getByTestId("order-money-amount").fill(ONE_MILLION);
        var authorisation = post(order, money + "/provisions", "order-money-save");
        assertEquals("AUTHORISED", authorisation.get("state").getAsString());
        figure(order, "order-money-provided", "11.000.000");
        assertEquals(10_000_000, balance(seeder, fixture.collectionAccount()));

        String designation = designate(order, money, fixture.requesterAccount());
        String position =
            order
                .locator("[data-testid='order-money-account-holding'][data-available='11000000']")
                .getAttribute("data-money-account-holding");
        assertNotNull(position);
        prepareTransfer(order, "HANDOVER", position, designation, TEN_MILLION);
        var delivery = move(order, money + "/movements");
        assertEquals("POSTED", delivery.get("state").getAsString());
        assertEquals("0", delivery.get("actualFee").getAsString());
        assertThat(order.locator("#order-status-badge.status-completed")).isVisible();
        assertEquals(10_000_000, balance(seeder, fixture.requesterAccount()));
        assertEquals(0, balance(seeder, fixture.collectionAccount()));

        adjust(order, money, position, "SHORTAGE", "250000");
        adjust(order, money, position, "RELEASE", "750000");
        figure(order, "order-money-holdings", "0");
        assertEquals(0, balance(seeder, fixture.collectionAccount()));

        E2eSupport.navigate(staff, base + orderPath + "?lang=de");
        prepareTransfer(staff, "REQUESTER_RETURN", position, designation, ONE_MILLION);
        var returned = move(staff, money + "/movements/settlement");
        assertEquals("POSTED", returned.get("state").getAsString());
        figure(order, "order-money-handed-over", "9.000.000");
        figure(order, "order-money-holdings", "1.000.000");
        figure(order, "order-money-provided", "11.000.000");
        assertEquals(9_000_000, balance(seeder, fixture.requesterAccount()));
        assertEquals(1_000_000, balance(seeder, fixture.collectionAccount()));
        var result = json(seeder.getBody(WRITER, password(WRITER), "/api/v1" + money));
        assertEquals(0, result.getAsJsonArray("holders").size());
        assertEquals(
            1,
            result.getAsJsonArray("accountHoldings").asList().stream()
                .map(element -> element.getAsJsonObject().get("amount").getAsBigDecimal())
                .filter(amount -> amount.signum() > 0)
                .count());
        assertFalse(result.toString().contains("Private fixture rejection"));
        returnPersonalReceipt(order, staff, seeder, fixture, money, designation);
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(order, "joborder-bank-money-order");
        E2eSupport.dump(staff, "joborder-bank-money-staff");
        throw failure;
      }
    }
  }

  private static void returnPersonalReceipt(
      Page order,
      Page staff,
      BackendSeeder seeder,
      Fixture fixture,
      String money,
      String designation) {
    order.getByTestId("order-money-provide").click();
    E2eSupport.chooseSegment(order.getByTestId("order-money-bank-free"));
    order.getByTestId("order-money-amount").fill(ONE_MILLION);
    String holder =
        post(order, money + "/provisions", "order-money-save").get("holderId").getAsString();

    order.getByTestId("order-money-move").click();
    order.getByTestId("order-money-movement-kind").selectOption("HANDOVER");
    order.locator("#order-money-movement-source-type").selectOption("player");
    order.getByTestId("order-money-source-holder").selectOption(holder);
    order.getByTestId("order-money-handover-recipient").selectOption(designation);
    order.getByTestId("order-money-movement-amount").fill("300000");
    assertThat(order.getByTestId("order-money-movement-bank-account")).isHidden();
    assertThat(order.getByTestId("order-money-account-handover-hint")).isVisible();
    assertThat(order.getByTestId("order-money-holder-bank-unavailable")).isHidden();
    var handover = move(order, money + "/movements");
    assertEquals("WAITING", handover.get("state").getAsString());
    assertEquals("DEPOSITOR", handover.get("feeFunding").getAsString());
    E2eSupport.navigate(staff, STACK.baseUrl() + "/bank/requests");
    confirm(staff, pendingRequest(seeder, fixture.requesterAccount(), 300_000), fixture.holderA());
    figure(order, "order-money-handed-over", "9.300.000");
    assertEquals(9_300_000, balance(seeder, fixture.requesterAccount()));

    String orderPath = money.substring(0, money.length() - "/money".length());
    E2eSupport.navigate(staff, STACK.baseUrl() + orderPath + "?lang=de");
    staff.getByTestId("order-money-move").click();
    staff.getByTestId("order-money-movement-kind").selectOption("REQUESTER_RETURN");
    staff.locator("#order-money-movement-source-type").selectOption("player");
    staff.getByTestId("order-money-handover-recipient").selectOption(designation);
    staff.getByTestId("order-money-movement-amount").fill("100000");
    var target = staff.getByTestId("order-money-movement-bank-account");
    assertThat(target.locator("option[value='" + fixture.requesterAccount() + "']")).hasCount(0);
    target.selectOption(fixture.collectionAccount());
    assertThat(staff.getByTestId("order-money-source-holder")).isHidden();
    assertThat(staff.getByTestId("order-money-destination-holder")).isHidden();
    assertThat(staff.getByTestId("order-money-account-return-hint")).isVisible();
    staff.getByTestId("order-money-movement-bank-justification").fill("E2E requester return");
    var returned = move(staff, money + "/movements/settlement");
    assertEquals("POSTED", returned.get("state").getAsString());
    assertEquals("REQUESTER_RETURN", returned.get("kind").getAsString());
    assertFalse(returned.get("actualPayment").getAsBoolean());
    assertEquals("0", returned.get("actualFee").getAsString());
    figure(order, "order-money-handed-over", "9.200.000");
    assertEquals(9_200_000, balance(seeder, fixture.requesterAccount()));
    assertEquals(1_100_000, balance(seeder, fixture.collectionAccount()));
    var current = json(seeder.getBody(WRITER, password(WRITER), "/api/v1" + money));
    assertEquals(
        1,
        current.getAsJsonArray("history").asList().stream()
            .map(element -> element.getAsJsonObject().get("kind").getAsString())
            .filter("HANDOVER"::equals)
            .count());
    assertEquals(
        "9000000",
        current
            .getAsJsonArray("accountReturns")
            .get(0)
            .getAsJsonObject()
            .get("availableAmount")
            .getAsString());
  }

  /**
   * Settles with an accountless beneficiary outside the Bank: a personal holder has no Bank form.
   */
  @Test
  void settlesWithAnAccountlessBeneficiaryOutsideTheBank() {
    assumeTrue(STACK.managesStack(), "requires isolated Bank and Order fixtures");
    var seeder = new BackendSeeder();
    var fixture = seed(seeder);
    String base = STACK.baseUrl();
    var options = new Browser.NewContextOptions().setIgnoreHTTPSErrors(true);
    try (var playwright = Playwright.create();
        var browser = E2eSupport.launchBrowser(playwright, true);
        var context = browser.newContext(options)) {
      var order = context.newPage();
      E2eSupport.login(order, base, WRITER, password(WRITER));
      E2eSupport.navigate(order, base + "/orders/create?lang=de");
      String orderPath =
          JobOrderMoneyE2eTest.createOrder(
              order, base, fixture.collectionUnit(), fixture.requesterUnit(), ONE_MILLION);
      String money = orderPath + "/money";
      order.getByTestId("order-money-provide").click();
      E2eSupport.chooseSegment(order.getByTestId("order-money-bank-free"));
      order.getByTestId("order-money-amount").fill(ONE_MILLION);
      String holder =
          post(order, money + "/provisions", "order-money-save").get("holderId").getAsString();
      figure(order, "order-money-holdings", "1.000.000");

      order.getByTestId("order-money-move").click();
      assertThat(order.getByTestId("order-money-movement-bank")).isChecked();
      order.getByTestId("order-money-movement-kind").selectOption("SETTLEMENT");
      assertThat(order.getByTestId("order-money-movement-bank")).isHidden();
      assertThat(order.getByTestId("order-money-movement-bank-account")).isHidden();
      order.getByTestId("order-money-source-holder").selectOption(holder);
      String beneficiary = "E2E Beneficiary";
      order.getByTestId("order-money-destination-choice").fill(beneficiary);
      order.locator("li[role='option'][data-value='accountless']:visible").click();
      order.getByTestId("order-money-movement-amount").fill("300000");

      var settled = move(order, money + "/movements/settlement");
      assertEquals("POSTED", settled.get("state").getAsString());
      assertEquals("SETTLEMENT", settled.get("kind").getAsString());
      assertFalse(settled.get("bankHandling").getAsBoolean());
      assertEquals(0, balance(seeder, fixture.collectionAccount()));
      var result = json(seeder.getBody(WRITER, password(WRITER), "/api/v1" + money));
      assertEquals("300000", result.get("settled").getAsString());
    }
  }

  /**
   * Pays a named person out of an account position; Bank staff pick the paying custodian, and a
   * payout above the position shows why saving is blocked.
   */
  @Test
  void paysAPersonOutOfAnAccountPosition() {
    assumeTrue(STACK.managesStack(), "requires isolated Bank and Order fixtures");
    var seeder = new BackendSeeder();
    var fixture = seed(seeder);
    String writer = seeder.getUserId(WRITER, password(WRITER));
    String depositor = seeder.registerBankHolder(STAFF, password(STAFF), writer);
    assertEquals(
        201,
        seeder.bankDeposit(
            STAFF, password(STAFF), fixture.collectionAccount(), depositor, 1_000_000));
    String krt = seeder.ensureCartelBankAccount(STAFF, password(STAFF));
    assertEquals(201, seeder.bankDeposit(STAFF, password(STAFF), krt, depositor, KRT_FEE_RESERVE));

    String base = STACK.baseUrl();
    var options = new Browser.NewContextOptions().setIgnoreHTTPSErrors(true);
    try (var playwright = Playwright.create();
        var browser = E2eSupport.launchBrowser(playwright, true);
        var orderContext = browser.newContext(options);
        var staffContext = browser.newContext(options)) {
      var order = orderContext.newPage();
      var staff = staffContext.newPage();
      try {
        E2eSupport.login(order, base, WRITER, password(WRITER));
        E2eSupport.navigate(order, base + "/orders/create?lang=de");
        String orderPath =
            JobOrderMoneyE2eTest.createOrder(
                order, base, fixture.collectionUnit(), fixture.requesterUnit(), ONE_MILLION);
        String money = orderPath + "/money";
        order.getByTestId("order-money-provide").click();
        order.getByTestId("order-money-bank-purpose").selectOption("AUTHORISATION");
        order.getByTestId("order-money-bank-account").selectOption(fixture.collectionAccount());
        order.getByTestId("order-money-amount").fill(ONE_MILLION);
        var funded = post(order, money + "/provisions", "order-money-save");
        assertEquals("AUTHORISED", funded.get("state").getAsString());
        String payee = designatePerson(order, money, "E2E Payee");
        String position =
            order
                .locator("[data-testid='order-money-account-holding'][data-available='1000000']")
                .getAttribute("data-money-account-holding");
        assertNotNull(position);
        order.waitForFunction(
            "topic => window.krtLiveSync?.subscribedTopics().includes(topic)",
            "order:" + orderPath.substring("/orders/".length()));

        order.getByTestId("order-money-move").click();
        assertThat(order.getByTestId("order-money-movement-kind")).hasValue("HANDOVER");
        assertThat(order.getByTestId("order-money-movement-account")).hasValue(position);
        assertThat(order.getByTestId("order-money-handover-recipient")).hasValue(payee);
        assertThat(order.getByTestId("order-money-account-payout-hint")).isVisible();
        assertThat(order.getByTestId("order-money-source-holder")).isHidden();
        order.getByTestId("order-money-movement-bank-justification").fill("E2E payout");
        order.getByTestId("order-money-movement-amount").fill("1500000");
        assertThat(order.getByTestId("order-money-movement-blocked")).isVisible();
        assertThat(order.getByTestId("order-money-movement-save")).isDisabled();
        order.getByTestId("order-money-movement-amount").fill("300000");
        assertThat(order.getByTestId("order-money-movement-blocked")).isHidden();
        var payout = move(order, money + "/movements");
        assertEquals("WAITING", payout.get("state").getAsString());
        assertEquals("HANDOVER", payout.get("kind").getAsString());
        assertEquals("KRT", payout.get("feeFunding").getAsString());
        assertEquals(position, payout.get("accountHoldingId").getAsString());
        assertThat(order.getByTestId("order-money-linked-attempt-payee")).hasText("An: E2E Payee");

        E2eSupport.login(staff, base, STAFF, password(STAFF));
        E2eSupport.navigate(staff, base + "/bank/requests");
        confirm(
            staff, pendingRequest(seeder, fixture.collectionAccount(), 300_000), fixture.holderA());
        figure(order, "order-money-handed-over", "300.000");
        figure(order, "order-money-holdings", "700.000");
        assertEquals(700_000, balance(seeder, fixture.collectionAccount()));
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(order, "joborder-bank-payout-order");
        E2eSupport.dump(staff, "joborder-bank-payout-staff");
        throw failure;
      }
    }
  }

  /**
   * Lets a member without a Bank role provide new money to a personal holder out of a Bank account
   * without naming a custodian; the confirming Bank employee picks the paying custodian and the
   * account bears the fee (ADR-0438).
   */
  @Test
  void paysANewProvisionOutToAHolderWithoutACustodian() {
    assumeTrue(STACK.managesStack(), "requires isolated Bank and Order fixtures");
    var seeder = new BackendSeeder();
    var fixture = seed(seeder);
    String member = seeder.getUserId(MEMBER, password(MEMBER));
    seeder.assignStaffelMembership(
        ADMIN, password(ADMIN), member, fixture.collectionUnit(), true, false);
    grantAccountVisibility(seeder, fixture.collectionAccount(), member);
    grantApprovalLimit(seeder, fixture.collectionAccount(), member, ONE_MILLION);
    assertEquals(
        201,
        seeder.bankDeposit(
            STAFF, password(STAFF), fixture.collectionAccount(), fixture.holderA(), 1_000_000));

    String base = STACK.baseUrl();
    var options = new Browser.NewContextOptions().setIgnoreHTTPSErrors(true);
    try (var playwright = Playwright.create();
        var browser = E2eSupport.launchBrowser(playwright, true);
        var orderContext = browser.newContext(options);
        var staffContext = browser.newContext(options)) {
      var order = orderContext.newPage();
      var staff = staffContext.newPage();
      try {
        E2eSupport.login(order, base, MEMBER, password(MEMBER));
        E2eSupport.navigate(order, base + "/orders/create?lang=de");
        String orderPath =
            JobOrderMoneyE2eTest.createOrder(
                order, base, fixture.collectionUnit(), fixture.requesterUnit(), ONE_MILLION);
        String money = orderPath + "/money";
        order.waitForFunction(
            "topic => window.krtLiveSync?.subscribedTopics().includes(topic)",
            "order:" + orderPath.substring("/orders/".length()));

        order.getByTestId("order-money-provide").click();
        order.getByTestId("order-money-bank-purpose").selectOption("WITHDRAWAL");
        order.getByTestId("order-money-bank-account").selectOption(fixture.collectionAccount());
        assertThat(order.getByTestId("order-money-provision-payout-hint")).isVisible();
        assertThat(order.getByTestId("order-money-bank-custodian")).isHidden();
        assertThat(order.getByTestId("order-money-holder-mode")).hasValue("self");
        order.getByTestId("order-money-amount").fill("300000");
        order.getByTestId("order-money-bank-justification").fill("E2E provision payout");
        var payout = post(order, money + "/provisions", "order-money-save");
        assertEquals("WAITING", payout.get("state").getAsString());
        assertEquals("PROVISION", payout.get("kind").getAsString());
        assertEquals("BANK_SOURCE", payout.get("feeFunding").getAsString());
        long fee = payout.get("actualFee").getAsLong();
        figure(order, "order-money-provided", "0");

        E2eSupport.login(staff, base, STAFF, password(STAFF));
        E2eSupport.navigate(staff, base + "/bank/requests");
        confirm(
            staff,
            pendingRequest(seeder, MEMBER, fixture.collectionAccount(), 300_000),
            fixture.holderA());
        figure(order, "order-money-provided", "300.000");
        figure(order, "order-money-holdings", "300.000");
        assertEquals(700_000 - fee, balance(seeder, fixture.collectionAccount()));
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(order, "joborder-bank-provision-payout-order");
        E2eSupport.dump(staff, "joborder-bank-provision-payout-staff");
        throw failure;
      }
    }
  }

  /**
   * Collects a personal holding and takes back a personal receipt into the account position; Bank
   * staff pick the receiving custodian of both deposits (ADR-0437). A live refresh landing on the
   * collection's save click leaves its basis and costs no click; one that changes the return's
   * target costs one more click, not the save.
   */
  @Test
  void depositsPersonalMoneyIntoTheAccountPosition() {
    assumeTrue(STACK.managesStack(), "requires isolated Bank and Order fixtures");
    var seeder = new BackendSeeder();
    var fixture = seed(seeder);
    String base = STACK.baseUrl();
    var options = new Browser.NewContextOptions().setIgnoreHTTPSErrors(true);
    try (var playwright = Playwright.create();
        var browser = E2eSupport.launchBrowser(playwright, true);
        var orderContext = browser.newContext(options);
        var staffContext = browser.newContext(options)) {
      var order = orderContext.newPage();
      var staff = staffContext.newPage();
      try {
        E2eSupport.login(order, base, WRITER, password(WRITER));
        E2eSupport.navigate(order, base + "/orders/create?lang=de");
        String orderPath =
            JobOrderMoneyE2eTest.createOrder(
                order, base, fixture.collectionUnit(), fixture.requesterUnit(), ONE_MILLION);
        String money = orderPath + "/money";
        order.getByTestId("order-money-provide").click();
        E2eSupport.chooseSegment(order.getByTestId("order-money-bank-free"));
        order.getByTestId("order-money-amount").fill(ONE_MILLION);
        String holder =
            post(order, money + "/provisions", "order-money-save").get("holderId").getAsString();
        order.waitForFunction(
            "topic => window.krtLiveSync?.subscribedTopics().includes(topic)",
            "order:" + orderPath.substring("/orders/".length()));
        E2eSupport.login(staff, base, STAFF, password(STAFF));

        prepareAccountDeposit(order, "COLLECTION", fixture.collectionAccount(), "400000");
        order.getByTestId("order-money-source-holder").selectOption(holder);
        var save = refreshMoneyOnFirstSavePress(order, MoneyRefresh.UNCHANGED);
        var collected = move(order, money + "/movements");
        assertThat(save).hasAttribute("data-e2e-presses", "1");
        assertEquals("WAITING", collected.get("state").getAsString());
        assertEquals("COLLECTION", collected.get("kind").getAsString());
        E2eSupport.navigate(staff, base + "/bank/requests");
        confirm(
            staff, pendingRequest(seeder, fixture.collectionAccount(), 400_000), fixture.holderA());
        assertThat(order.locator("[data-money-holder='" + holder + "']"))
            .containsText("600.000 aUEC");
        assertEquals(400_000, balance(seeder, fixture.collectionAccount()));

        String designation = designatePerson(order, money, "E2E Returner");
        order.getByTestId("order-money-move").click();
        E2eSupport.chooseSegment(order.getByTestId("order-money-movement-bank-free"));
        order.getByTestId("order-money-movement-kind").selectOption("HANDOVER");
        order.getByTestId("order-money-source-holder").selectOption(holder);
        order.getByTestId("order-money-handover-recipient").selectOption(designation);
        order.getByTestId("order-money-movement-amount").fill("500000");
        var handover = move(order, money + "/movements");
        assertEquals("POSTED", handover.get("state").getAsString());
        figure(order, "order-money-handed-over", "500.000");

        prepareAccountDeposit(order, "REQUESTER_RETURN", fixture.collectionAccount(), "200000");
        order.getByTestId("order-money-handover-recipient").selectOption(designation);
        assertThat(order.getByTestId("order-money-source-holder")).isHidden();
        refreshMoneyOnFirstSavePress(order, MoneyRefresh.CHANGED_TARGET);
        var returned = move(order, money + "/movements/settlement");
        assertThat(save).hasAttribute("data-e2e-presses", "2");
        assertEquals("WAITING", returned.get("state").getAsString());
        assertEquals("REQUESTER_RETURN", returned.get("kind").getAsString());
        E2eSupport.navigate(staff, base + "/bank/requests");
        confirm(
            staff, pendingRequest(seeder, fixture.collectionAccount(), 200_000), fixture.holderA());
        figure(order, "order-money-handed-over", "300.000");
        assertEquals(600_000, balance(seeder, fixture.collectionAccount()));
      } catch (RuntimeException | AssertionError failure) {
        E2eSupport.dump(order, "joborder-bank-deposit-order");
        E2eSupport.dump(staff, "joborder-bank-deposit-staff");
        throw failure;
      }
    }
  }

  /**
   * Lands a live refresh of the money section on the first press of the movement save after this
   * call, and counts those presses in {@code data-e2e-presses}. The save control outlives the
   * dialog, so it carries one counting listener that each call re-arms.
   *
   * @param page the order page with the open movement dialog
   * @param refresh the money section the refresh delivers
   * @return the movement save control
   */
  private static Locator refreshMoneyOnFirstSavePress(Page page, MoneyRefresh refresh) {
    var save = page.getByTestId("order-money-movement-save");
    save.evaluate(
        """
        (save, refresh) => {
          save.dataset.e2ePresses = '0';
          save.dataset.e2eRefresh = refresh;
          if (save.dataset.e2eCounting) return;
          save.dataset.e2eCounting = 'true';
          save.addEventListener('pointerdown', () => {
            const presses = Number(save.dataset.e2ePresses) + 1;
            save.dataset.e2ePresses = String(presses);
            if (presses !== 1) return;
            const container = document.getElementById('order-money-results');
            if (save.dataset.e2eRefresh === 'CHANGED_TARGET') {
              const projection = container.querySelector('[data-order-money-projection]');
              projection.dataset.targetVersion = String(Number(projection.dataset.targetVersion) + 1);
            }
            document.dispatchEvent(new CustomEvent('krt:swapped', { detail: { container } }));
          });
        }
        """,
        refresh.name());
    return save;
  }

  private static void prepareAccountDeposit(Page page, String kind, String account, String amount) {
    page.getByTestId("order-money-move").click();
    assertThat(page.getByTestId("order-money-movement-bank")).isChecked();
    page.getByTestId("order-money-movement-kind").selectOption(kind);
    page.getByTestId("order-money-movement-bank-account").selectOption(account);
    page.getByTestId("order-money-movement-amount").fill(amount);
    assertThat(page.getByTestId("order-money-destination-mode")).isHidden();
    assertThat(page.getByTestId("order-money-account-deposit-hint")).isVisible();
  }

  private static Fixture seed(BackendSeeder seeder) {
    String tag = UUID.randomUUID().toString().substring(0, 7);
    String collectionUnit = unit(seeder, "Collection " + tag, "C" + tag);
    String requesterUnit = unit(seeder, "Requester " + tag, "R" + tag);
    String wrongUnit = unit(seeder, "Alternative " + tag, "A" + tag);
    seeder.moveOrgUnitToProfit(ADMIN, password(ADMIN), collectionUnit);
    String writer = seeder.getUserId(WRITER, password(WRITER));
    String staff = seeder.getUserId(STAFF, password(STAFF));
    seeder.assignStaffelMembership(ADMIN, password(ADMIN), writer, collectionUnit, true, false);
    seeder.assignStaffelMembership(ADMIN, password(ADMIN), staff, requesterUnit, true, false);
    String collection = account(seeder, collectionUnit, "Collection " + tag);
    String requester = account(seeder, requesterUnit, "Requester " + tag);
    String wrong = account(seeder, wrongUnit, "Alternative " + tag);
    seeder.ensureBankGrant(STAFF, password(STAFF), writer, collection, true, true, true);
    seeder.ensureBankGrant(STAFF, password(STAFF), writer, requester, false, false, false);
    seeder.ensureBankGrant(STAFF, password(STAFF), writer, wrong, true, false, false);
    grantAccountVisibility(seeder, requester, writer);
    grantAccountVisibility(seeder, wrong, writer);
    String holderA =
        seeder.registerBankHolder(
            STAFF, password(STAFF), seeder.getUserId(EMPLOYEE, password(EMPLOYEE)));
    String holderB = seeder.registerBankHolder(STAFF, password(STAFF), staff);
    return new Fixture(
        collectionUnit, requesterUnit, collection, requester, wrong, holderA, holderB);
  }

  private static void grantAccountVisibility(BackendSeeder seeder, String account, String user) {
    seeder.postBody(
        ADMIN,
        password(ADMIN),
        "/api/v1/bank/org-units/accounts/" + account + "/visibility/user/" + user,
        "{}");
  }

  private static void grantApprovalLimit(
      BackendSeeder seeder, String account, String user, String limit) {
    assertEquals(
        200,
        seeder.putForStatus(
            STAFF,
            password(STAFF),
            "/api/v1/bank/org-units/accounts/" + account + "/approval-limit/user/" + user,
            "{\"limit\":" + limit + "}"));
  }

  private static String recoverPendingDeposit(Page order, String money, Fixture fixture) {
    var accepted = new AtomicReference<JsonObject>();
    var submissions = new AtomicInteger();
    String path = money + "/provisions";
    order.route(
        "**" + path,
        route -> {
          submissions.incrementAndGet();
          var terms = json(route.request().postData());
          var bank = terms.getAsJsonObject("bank");
          assertTrue(terms.get("bankHandling").getAsBoolean());
          assertTrue(bank.get("accountOnly").getAsBoolean());
          assertFalse(bank.has("custodianId"));
          assertFalse(terms.has("holderId"));
          var response = route.fetch();
          assertTrue(response.ok(), response::text);
          accepted.set(json(response.text()));
          route.abort();
        });
    prepareDeposit(order, fixture, fixture.wrongAccount(), "5000000");
    order.getByTestId("order-money-save").click();
    // The notice shows only once the handler has taken the server's answer and aborted.
    order.waitForCondition(() -> accepted.get() != null);
    assertThat(order.getByTestId("order-money-unknown")).isVisible();
    var original = accepted.get();
    assertEquals("WAITING", original.get("state").getAsString());
    String operation = original.get("operationId").getAsString();
    var recovered =
        order.waitForResponse(
            response -> response.url().endsWith(money + "/operations/" + operation), order::reload);
    assertEquals("WAITING", json(recovered.text()).get("state").getAsString());
    assertThat(order.getByTestId("order-money-unknown")).isHidden();
    assertEquals(1, submissions.get());
    order.unroute("**" + path);
    return operation;
  }

  private static void prepareDeposit(Page order, Fixture fixture, String account, String amount) {
    order.getByTestId("order-money-provide").click();
    assertThat(order.getByTestId("order-money-bank")).isChecked();
    assertThat(order.getByTestId("order-money-bank-purpose")).hasValue("DEPOSIT");
    assertThat(order.getByTestId("order-money-bank-custodian")).isHidden();
    assertThat(order.getByTestId("order-money-holder-mode")).isHidden();
    var accounts = order.getByTestId("order-money-bank-account");
    assertThat(accounts).hasValue(fixture.collectionAccount());
    if (!fixture.collectionAccount().equals(account)) {
      accounts.selectOption(account);
    }
    order.getByTestId("order-money-amount").fill(amount);
  }

  private static String designate(Page order, String money, String account) {
    order.getByTestId("order-money-designate-recipient").click();
    order.getByTestId("order-money-recipient-mode").selectOption("bank");
    var accounts = order.getByTestId("order-money-recipient-bank-account");
    accounts.selectOption(account);
    try (var paused = new PausedBankOptions(order, money)) {
      paused.refresh();
      assertThat(accounts).hasValue(account);
      String designation =
          post(order, money + "/recipients", "order-money-recipient-save").get("id").getAsString();
      assertThat(order.locator("[data-money-bank-recipient='" + designation + "']")).isAttached();
      return designation;
    }
  }

  private static String designatePerson(Page order, String money, String name) {
    order.getByTestId("order-money-designate-recipient").click();
    order.getByTestId("order-money-recipient-mode").selectOption("new");
    order.getByTestId("order-money-recipient-choice").fill(name);
    order.locator("li[role='option'][data-value='accountless']:visible").click();
    String designation =
        post(order, money + "/recipients", "order-money-recipient-save").get("id").getAsString();
    assertThat(order.locator("[data-money-recipient='" + designation + "']")).isAttached();
    return designation;
  }

  /** The money section a live refresh delivers to an open movement dialog. */
  private enum MoneyRefresh {
    /** The section as it is, which leaves the dialog's basis unchanged. */
    UNCHANGED,
    /**
     * The section with a newer target revision: a requester return's basis changes, and the server
     * refuses its preview until the dialog reads the current section again.
     */
    CHANGED_TARGET
  }

  /** Pauses Bank options reads while the form responds to a money fragment update. */
  private static final class PausedBankOptions implements AutoCloseable {
    private final Page page;
    private final String path;
    private final List<Route> pending = new ArrayList<>();

    private PausedBankOptions(Page page, String money) {
      this.page = page;
      path = "**" + money + "/bank-accounts";
      page.route(path, pending::add);
    }

    private void refresh() {
      page.locator("#order-money-results")
          .evaluate(
              "container => document.dispatchEvent("
                  + "new CustomEvent('krt:swapped', { detail: { container } }))");
      page.waitForCondition(() -> !pending.isEmpty());
    }

    @Override
    public void close() {
      page.unroute(path);
      pending.forEach(Route::resume);
    }
  }

  private static void prepareTransfer(
      Page page, String kind, String position, String designation, String amount) {
    page.getByTestId("order-money-move").click();
    assertThat(page.getByTestId("order-money-movement-bank")).isChecked();
    page.getByTestId("order-money-movement-kind").selectOption(kind);
    page.getByTestId("order-money-movement-account").selectOption(position);
    page.getByTestId("order-money-handover-recipient").selectOption(designation);
    page.getByTestId("order-money-movement-amount").fill(amount);
    assertThat(page.getByTestId("order-money-source-holder")).isHidden();
  }

  private static void adjust(
      Page order, String money, String position, String kind, String amount) {
    order.getByTestId("order-money-move").click();
    order.getByTestId("order-money-movement-kind").selectOption(kind);
    assertThat(order.getByTestId("order-money-movement-bank")).isHidden();
    order.getByTestId("order-money-movement-account").selectOption(position);
    order.getByTestId("order-money-movement-amount").fill(amount);
    var result = move(order, money + "/movements/settlement");
    assertFalse(result.get("bankHandling").getAsBoolean());
    assertEquals(kind, result.get("kind").getAsString());
  }

  private static String pendingRequest(BackendSeeder seeder, String account, long amount) {
    return pendingRequest(seeder, WRITER, account, amount);
  }

  private static String pendingRequest(
      BackendSeeder seeder, String user, String account, long amount) {
    String id = seeder.findOwnPendingBookingRequestId(user, password(user), account, amount);
    assertNotNull(id);
    return id;
  }

  private static void reject(Page staff, String request) {
    staff.locator(requestAction("reject", request)).click();
    staff.getByTestId("bank-reject-reason").fill("Private fixture rejection");
    post(staff, "/api/proxy/bank/requests/" + request + "/reject", "bank-reject-submit");
  }

  private static void confirm(Page staff, String request, String holder) {
    staff.locator(requestAction("confirm", request)).click();
    assertThat(staff.getByTestId("bank-confirm-holder")).isHidden();
    E2eSupport.selectComboboxByValue(staff.getByTestId("bank-confirm-account-holder"), holder);
    post(staff, "/api/proxy/bank/requests/" + request + "/confirm", "bank-confirm-submit");
  }

  private static String requestAction(String action, String request) {
    return "[data-testid='bank-request-" + action + "-btn'][data-field-_id='" + request + "']";
  }

  private static JsonObject post(Page page, String path, String testId) {
    var response =
        page.waitForResponse(
            result -> result.url().endsWith(path) && "POST".equals(result.request().method()),
            () -> page.getByTestId(testId).click());
    assertTrue(response.ok(), () -> response.status() + " " + response.text());
    return json(response.text());
  }

  private static JsonObject move(Page page, String path) {
    return json(MoneyMovementDialog.save(page, path));
  }

  private static void figure(Page page, String testId, String amount) {
    assertThat(page.getByTestId(testId).locator(".kpi-value")).hasText(amount + " aUEC");
  }

  private static String unit(BackendSeeder seeder, String name, String code) {
    return seeder.createSquadron(ADMIN, password(ADMIN), name, code);
  }

  private static String account(BackendSeeder seeder, String unit, String name) {
    return seeder.ensureOrgUnitBankAccount(STAFF, password(STAFF), name, unit);
  }

  private static long balance(BackendSeeder seeder, String account) {
    return seeder.bankAccountBalance(STAFF, password(STAFF), account);
  }

  private static JsonObject json(String text) {
    return JsonParser.parseString(text).getAsJsonObject();
  }

  private static String password(String user) {
    return user + "-pw";
  }

  private record Fixture(
      String collectionUnit,
      String requesterUnit,
      String collectionAccount,
      String requesterAccount,
      String wrongAccount,
      String holderA,
      String holderB) {}
}
