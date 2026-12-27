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

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.IWebContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.exceptions.TemplateEngineException;

/**
 * Draws the registered {@link HeaderSlot}s into the page header (REQ-FE-033). Each one renders
 * apart from the page, so a slot that fails is left out whole and the page goes on. A slot that
 * cannot tell whether it shows, and one without markup, is logged once.
 */
@Slf4j
@Component("headerSlots")
public class HeaderSlots {

  private static final String SELECTOR = "::";

  private final ITemplateEngine templateEngine;

  private final List<HeaderSlot> slots;

  /** The fragments logged for having no markup. */
  private final Set<String> withoutMarkup = ConcurrentHashMap.newKeySet();

  /** The fragments logged for a slot that could not tell whether it shows. */
  private final Set<String> undecided = ConcurrentHashMap.newKeySet();

  /**
   * Creates the drawer over every registered slot.
   *
   * @param templateEngine the engine that renders the pages
   * @param slots the registered slots; there may be none
   */
  public HeaderSlots(
      @NotNull ITemplateEngine templateEngine, @NotNull ObjectProvider<HeaderSlot> slots) {
    this.templateEngine = templateEngine;
    this.slots = slots.orderedStream().toList();
  }

  /**
   * Renders the slots a page shows.
   *
   * @param page the context of the page being rendered, whose model the fragments read
   * @return their markup in order; empty when the page shows none
   */
  public @NotNull String draw(@NotNull IWebContext page) {
    return slots.stream().map(slot -> render(slot, page)).collect(Collectors.joining());
  }

  /**
   * The templates of all slots, shown or not.
   *
   * @return the template names in the slots' order
   */
  public @NotNull @Unmodifiable List<String> templates() {
    return slots.stream().map(HeaderSlots::template).toList();
  }

  private @NotNull String render(@NotNull HeaderSlot slot, @NotNull IWebContext page) {
    if (!isShown(slot, page)) {
      return "";
    }
    try {
      // A web context keeps its variables as request attributes, so the page's model is visible.
      String markup =
          templateEngine.process(
              template(slot),
              Set.of(slot.fragment().substring(selectorAt(slot) + SELECTOR.length()).strip()),
              new WebContext(page.getExchange(), page.getLocale()));
      if (markup.isBlank() && withoutMarkup.add(slot.fragment())) {
        log.warn("Header slot {} has no markup; does the fragment exist?", slot.fragment());
      }
      return markup;
    } catch (TemplateEngineException _) {
      // The engine logs the failure itself.
      return "";
    }
  }

  private boolean isShown(@NotNull HeaderSlot slot, @NotNull IWebContext page) {
    try {
      return slot.shownOn(page::getVariable);
    } catch (RuntimeException ex) {
      if (undecided.add(slot.fragment())) {
        log.warn("Header slot {} cannot tell whether it shows", slot.fragment(), ex);
      }
      return false;
    }
  }

  private static @NotNull String template(@NotNull HeaderSlot slot) {
    return slot.fragment().substring(0, selectorAt(slot)).strip();
  }

  private static int selectorAt(@NotNull HeaderSlot slot) {
    return slot.fragment().indexOf(SELECTOR);
  }
}
