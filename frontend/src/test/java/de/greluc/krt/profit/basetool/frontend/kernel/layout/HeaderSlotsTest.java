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

package de.greluc.krt.profit.basetool.frontend.kernel.layout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.IEngineConfiguration;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.AbstractConfigurableTemplateResolver;
import org.thymeleaf.templateresource.ITemplateResource;
import org.thymeleaf.templateresource.StringTemplateResource;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

/**
 * Pins the slots below the page header (REQ-FE-033): the registered fragments are drawn in their
 * order, a page that shows none gets no byte, and a slot that fails is left out while the page
 * around it renders.
 */
class HeaderSlotsTest {

  private static final Predicate<Function<String, Object>> ALWAYS = _ -> true;

  private static final Map<String, String> TEMPLATES =
      Map.of(
          "page",
          "<nav></nav><th:block th:with=\"html=${slots.draw(#ctx)}\""
              + " th:utext=\"${html}\"></th:block><p th:text=\"${name}\"></p>",
          "a/first",
          "<html><b th:fragment=\"part\" th:text=\"${name}\"></b><i>outside</i></html>",
          "b/second",
          "<html><th:block th:fragment=\"part\"><a th:href=\"@{/second}\">2</a></th:block></html>",
          "c/broken",
          "<html><th:block th:fragment=\"part\"><u>half</u><s th:text=\"${name.gone}\"></s>"
              + "</th:block></html>");

  private final SpringTemplateEngine engine = new SpringTemplateEngine();

  /** What the slots and the engine log. */
  private final ListAppender<ILoggingEvent> log = new ListAppender<>();

  HeaderSlotsTest() {
    engine.setTemplateResolver(new KnownTemplates());
  }

  @BeforeEach
  void listen() {
    log.start();
    loggers().forEach(logger -> logger.addAppender(log));
  }

  @AfterEach
  void stopListening() {
    loggers().forEach(logger -> logger.detachAppender(log));
  }

  private static @NotNull Stream<Logger> loggers() {
    return Stream.of(HeaderSlots.class, TemplateEngine.class)
        .map(type -> (Logger) LoggerFactory.getLogger(type));
  }

  @Test
  void theSlotsAreDrawnInTheirOrderWithThePagesModel() {
    HeaderSlots slots =
        slots(new Slot("b/second :: part", 2, ALWAYS), new Slot("a/first :: part", 1, ALWAYS));

    assertThat(page(slots)).isEqualTo("<nav></nav><b>Ada</b><a href=\"/second\">2</a><p>Ada</p>");
    assertThat(slots.templates()).containsExactly("a/first", "b/second");
  }

  @Test
  void aSlotDecidesFromThePagesModelWhetherItShows() {
    HeaderSlots slots =
        slots(
            new Slot("a/first :: part", 1, page -> page.apply("absent") != null),
            new Slot("b/second :: part", 2, page -> "Ada".equals(page.apply("name"))));

    assertThat(page(slots)).isEqualTo("<nav></nav><a href=\"/second\">2</a><p>Ada</p>");
  }

  @Test
  void withoutASlotThePageGetsNoByte() {
    assertThat(page(slots())).isEqualTo("<nav></nav><p>Ada</p>");
    assertThat(page(slots(new Slot("a/first :: part", 1, _ -> false))))
        .isEqualTo("<nav></nav><p>Ada</p>");
  }

  @Test
  void aSlotThatFailsIsLeftOutWholeAndTheRestIsDrawn() {
    HeaderSlots slots =
        slots(
            new Slot("c/broken :: part", 1, ALWAYS),
            new Slot("d/missing :: part", 2, ALWAYS),
            new Slot(
                "a/first :: part",
                3,
                _ -> {
                  throw new IllegalStateException("planted");
                }),
            new Slot("b/second :: part", 4, ALWAYS));

    assertThat(page(slots)).isEqualTo("<nav></nav><a href=\"/second\">2</a><p>Ada</p>");
    assertThat(log.list)
        .as("one line for each slot that fails, from the engine or from the slots")
        .extracting(ILoggingEvent::getLoggerName, ILoggingEvent::getLevel)
        .containsExactly(
            tuple(TemplateEngine.class.getName(), Level.ERROR),
            tuple(TemplateEngine.class.getName(), Level.ERROR),
            tuple(HeaderSlots.class.getName(), Level.WARN));
  }

  @Test
  void aSlotWhoseFragmentDoesNotExistIsLogged() {
    assertThat(page(slots(new Slot("a/first :: prat", 1, ALWAYS))))
        .isEqualTo("<nav></nav><p>Ada</p>");
    assertThat(log.list)
        .singleElement()
        .satisfies(line -> {
          assertThat(line.getLevel()).isEqualTo(Level.WARN);
          assertThat(line.getFormattedMessage()).contains("a/first :: prat");
        });
  }

  @Test
  void aSlotThatStaysBrokenIsLoggedOnceForEachThingThatIsWrong() {
    AtomicBoolean decides = new AtomicBoolean();
    HeaderSlots slots =
        slots(
            new Slot(
                "a/first :: prat",
                1,
                _ -> {
                  if (decides.get()) {
                    return true;
                  }
                  throw new IllegalStateException("planted");
                }),
            new Slot("b/second :: prat", 2, ALWAYS));

    page(slots);
    page(slots);
    decides.set(true);
    page(slots);
    page(slots);

    assertThat(log.list)
        .extracting(ILoggingEvent::getFormattedMessage)
        .satisfiesExactly(
            line -> assertThat(line).contains("a/first :: prat", "whether it shows"),
            line -> assertThat(line).contains("b/second :: prat", "no markup"),
            line -> assertThat(line).contains("a/first :: prat", "no markup"));
  }

  private @NotNull HeaderSlots slots(@NotNull HeaderSlot... registered) {
    StaticListableBeanFactory beans = new StaticListableBeanFactory();
    for (HeaderSlot slot : registered) {
      beans.addBean(slot.fragment(), slot);
    }
    return new HeaderSlots(engine, beans.getBeanProvider(HeaderSlot.class));
  }

  private @NotNull String page(@NotNull HeaderSlots slots) {
    MockServletContext servletContext = new MockServletContext();
    WebContext page =
        new WebContext(
            JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(
                    new MockHttpServletRequest(servletContext), new MockHttpServletResponse()),
            Locale.GERMAN,
            Map.of("slots", slots, "name", "Ada"));
    return engine.process("page", page);
  }

  /** A registered slot of a test. */
  private record Slot(
      @NotNull String fragment, int getOrder, @NotNull Predicate<Function<String, Object>> shown)
      implements HeaderSlot {

    @Override
    public boolean shownOn(@NotNull Function<String, Object> page) {
      return shown.test(page);
    }
  }

  /** Serves the templates of this test by name; any other name does not exist. */
  private static final class KnownTemplates extends AbstractConfigurableTemplateResolver {

    @Override
    protected ITemplateResource computeTemplateResource(
        IEngineConfiguration configuration,
        String ownerTemplate,
        String template,
        String resourceName,
        String characterEncoding,
        Map<String, Object> attributes) {
      String source = TEMPLATES.get(template);
      return source == null ? null : new StringTemplateResource(source);
    }
  }
}
