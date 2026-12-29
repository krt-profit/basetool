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
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.inventory.model.GroupedInventoryDto;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryItemDto;
import de.greluc.krt.profit.basetool.frontend.inventory.model.InventoryStackDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalog;
import de.greluc.krt.profit.basetool.frontend.kernel.model.InventoryGameItemReferenceDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.LocationReferenceDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.ManufacturerRefDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.MaterialReferenceDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.model.UserReferenceDto;
import de.greluc.krt.profit.basetool.frontend.support.CapabilityStubs;
import de.greluc.krt.profit.basetool.frontend.support.StarmapPlaces;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Renders the four Lager pages on the 2026-10 page patterns (REQ-UI-027): the page head with the
 * back link and at most one primary action, the toolbar with the filter popover and its chips, the
 * tree table inside a flush card, the hidden selection bar of "Mein Lager", the empty states, and
 * the drilldowns as data tables.
 */
@SpringBootTest
class InventoryLagerPatternRenderTest {

  private static final UUID MATERIAL_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c1");

  private static final UUID GAME_ITEM_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c2");

  private static final UUID LOCATION_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c3");

  private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c4");

  private static final UUID SHIELD_ID = UUID.fromString("00000000-0000-0000-0000-0000000000d1");

  private static final UUID PAINT_ID = UUID.fromString("00000000-0000-0000-0000-0000000000d2");

  private static final UUID COOLER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000d3");

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  /**
   * Renders a page in German, answering the backend call whose URL contains {@code urlPart} with
   * {@code body} and every other read with an empty list.
   *
   * @param path the page path including its query
   * @param urlPart the backend URL fragment to answer with {@code body}
   * @param body the answer for that read
   * @return the rendered HTML
   * @throws Exception if the request fails
   */
  private @NotNull String render(@NotNull String path, @NotNull String urlPart, Object body)
      throws Exception {
    when(backendApiClient.get(anyString(), anyTypeRef()))
        .thenAnswer(inv -> {
          String url = inv.getArgument(0);
          return url.contains(urlPart) ? body : Collections.emptyList();
        });
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class)))
        .thenAnswer(inv -> {
          String url = inv.getArgument(0);
          return url.contains(urlPart) ? body : Collections.emptyList();
        });
    when(backendApiClient.getCached(any(CachedCatalog.class), anyTypeRef()))
        .thenReturn(Collections.emptyList());
    MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    return mockMvc
        .perform(get(path).locale(Locale.GERMAN))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  /**
   * The {@code <main>} element of a rendered page.
   *
   * @param html the rendered page
   * @return the markup between {@code <main} and {@code </main>}
   */
  private static @NotNull String main(@NotNull String html) {
    return html.substring(html.indexOf("<main"), html.indexOf("</main>"));
  }

  /**
   * One material group holding one stack at one place.
   *
   * @return the grouped list
   */
  private static @NotNull List<GroupedInventoryDto> materialGroups() {
    InventoryStackDto stack =
        new InventoryStackDto(
            new UserReferenceDto(USER_ID, "owner", "Owner", "Lager Owner", null),
            new LocationReferenceDto(LOCATION_ID, "ARC-L1"),
            700,
            false,
            false,
            null,
            12.5,
            700.0,
            700,
            1,
            false);
    return List.of(
        new GroupedInventoryDto(
            new MaterialReferenceDto(MATERIAL_ID, "Quantanium", "SCU"),
            null,
            12.5,
            700.0,
            700,
            List.of(stack)));
  }

  /**
   * One drilldown row of the given material or game item.
   *
   * @param material the row's material, or {@code null} for an item row
   * @param gameItem the row's game item, or {@code null} for a material row
   * @return the one-row page
   */
  private static @NotNull PageResponse<InventoryItemDto> drillPage(
      MaterialReferenceDto material, InventoryGameItemReferenceDto gameItem) {
    InventoryItemDto row =
        new InventoryItemDto(
            UUID.randomUUID(),
            new UserReferenceDto(USER_ID, "owner", "Owner", "Lager Owner", null),
            material,
            gameItem,
            new LocationReferenceDto(LOCATION_ID, "ARC-L1"),
            material != null ? 700 : null,
            4.0,
            false,
            false,
            List.of(),
            4.0,
            List.of(),
            4.0,
            null,
            null,
            1L,
            true,
            Instant.parse("2026-10-01T00:00:00Z"));
    return new PageResponse<>(List.of(row), 0, 50, 1L, 1, List.of());
  }

  /** "Mein Lager" renders head, toolbar, popover, chips, tree card and the hidden selection bar. */
  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void myLagerRendersTheListPatternWithTheSelectionBar() throws Exception {
    String html =
        render("/inventory?storage=my", "/inventory/my-inventory/grouped", materialGroups());
    String main = main(html);

    assertThat(main)
        .contains("class=\"page-head\"")
        .containsPattern(
            "class=\"page-eyebrow\" href=\"/inventory\"[\\s\\S]*?>Lagerverwaltung</span>")
        .contains("<h1>Mein Lager</h1>")
        .containsPattern(
            "href=\"/inventory/input\\?source=my\"\\s+class=\"btn btn--cta\""
                + "\\s+data-testid=\"page-head-primary\"\\s*>Einbuchen<")
        .contains("class=\"toolbar lager-toolbar\"")
        .contains("data-testid=\"segment-personalScope-all\"")
        .contains("data-testid=\"segment-personalScope-personal\"")
        .contains("data-testid=\"segment-personalScope-shared\"")
        .contains("data-testid=\"lager-filter-toggle\"")
        .contains("data-filter-chips data-filter-form=\"myFilterForm\"")
        .contains("data-chip-family=\"matCheck\"")
        .contains("class=\"card card--flush lager-tree-card\"")
        .contains("class=\"tree-table lager-material-tree\"")
        .contains(">Quantanium<")
        .containsPattern("id=\"bulkCheckoutBar\"[^>]*hidden")
        .contains("id=\"lager-bulk-more\"")
        .doesNotContain("class=\"greeting")
        .doesNotContain("hud-box")
        .doesNotContain("data-testid=\"empty-state\"")
        .doesNotContainPattern("class=\"[^\"]*krtm-");
    assertThat(main.split("btn--cta", -1)).hasSize(2);
    assertThat(main.indexOf("id=\"bulkCheckoutBar\""))
        .isGreaterThan(main.indexOf("id=\"myInventoryTableContainer\""));
  }

  /**
   * An empty "Mein Lager" keeps the tree's storage attributes and shows the empty state instead of
   * a column head.
   */
  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void emptyMyLagerRendersTheEmptyState() throws Exception {
    String main = main(render("/inventory?storage=my", "/never", List.of()));

    assertThat(main)
        .contains("id=\"inventoryTable\"")
        .contains("tree-table--empty")
        .contains("data-testid=\"empty-state\"")
        .contains("Du hast noch nichts eingelagert.")
        .doesNotContain("tree-row tree-head")
        .doesNotContain("colspan");
  }

  /** The items view of "Mein Lager" carries its own form, chips source and empty state. */
  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void myLagerItemsViewRendersItsOwnFilterForm() throws Exception {
    String main = main(render("/inventory?storage=my&view=items", "/never", List.of()));

    assertThat(main)
        .containsPattern("class=\"page-eyebrow\" href=\"/inventory\\?view=items\"")
        .contains("id=\"myItemsFilterForm\"")
        .contains("data-filter-form=\"myItemsFilterForm\"")
        .contains("data-chip-family=\"gameItemCheck\"")
        .contains("Du hast noch keine Items eingelagert.")
        .doesNotContain("id=\"minQuality\"");
  }

  /**
   * "Mein Lager" items view: a component shows its type and size/grade chips, a paint keeps its
   * category chip, a component without size and grade shows no data chip, and only a labelled class
   * gets a class chip (REQ-INV-061, REQ-INV-062).
   */
  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void myLagerItemsViewShowsComponentChipsOnlyForComponents() throws Exception {
    String main =
        main(
            render(
                "/inventory?storage=my&view=items",
                "/inventory/my-inventory/grouped",
                itemGroups()));

    assertThat(main)
        .contains("class=\"tree-cell tree-name\"")
        .contains("data-trigger=\"inv-my-toggle-group\"")
        .contains("data-trigger=\"inv-my-toggle-group-cb\"");
    assertThat(groupRow(main, SHIELD_ID))
        .containsPattern("data-testid=\"item-component-type\"[^>]*>Schild<")
        .containsPattern("data-testid=\"item-size-grade\"[^>]*>S1 · A<")
        .containsPattern(
            "data-testid=\"item-class\"[^>]*class=\"chip chip--item-class-military\"[^>]*>Militär<")
        .doesNotContain("data-testid=\"item-kind\"");
    assertThat(groupRow(main, PAINT_ID))
        .containsPattern("data-testid=\"item-kind\"[^>]*>Schiffskomponente<")
        .doesNotContain("data-testid=\"item-component-type\"")
        .doesNotContain("chip--data")
        .doesNotContain("item-class");
    assertThat(groupRow(main, COOLER_ID))
        .containsPattern("data-testid=\"item-component-type\"[^>]*>Kühler<")
        .doesNotContain("chip--data")
        .doesNotContain("item-class")
        .doesNotContain("PROTOTYPE");
  }

  /**
   * Both Lager items views render the category, component-type, size, grade and class filters with
   * translated options drawn from the stock, and tick the values the address carries (REQ-INV-063).
   */
  @Test
  @WithMockUser(roles = "LOGISTICIAN")
  void lagerItemsViewsRenderTheAttributeFiltersFromTheStock() throws Exception {
    String my =
        main(
            render(
                "/inventory?storage=my&view=items&sizes=1&itemClasses=MILITARY",
                "/inventory/my-inventory/grouped",
                itemGroups()));
    String global =
        main(render("/inventory?storage=all&view=items", "/inventory/all/grouped", itemGroups()));

    for (String[] page : new String[][] {{my, "inv-my"}, {global, "inv-admin"}}) {
      assertThat(page[0])
          .contains("data-testid=\"item-kind-filter\"")
          .contains("data-testid=\"item-componentType-filter\"")
          .contains("data-testid=\"item-size-filter\"")
          .contains("data-testid=\"item-grade-filter\"")
          .contains("data-testid=\"item-itemClass-filter\"")
          .contains("data-chip-label=\"Kategorie\"")
          .contains("data-chip-label=\"Komponententyp\"")
          .contains("data-chip-label=\"Größe\"")
          .contains("data-chip-label=\"Grad\"")
          .contains("data-chip-label=\"Klasse\"")
          .contains("data-trigger=\"" + page[1] + "-update-state\"")
          .containsPattern(
              "<span>Schiffskomponente</span>\\s*<input type=\"checkbox\" class=\"kindCheck\""
                  + " name=\"kinds\" value=\"VEHICLE_ITEM\"")
          .containsPattern(
              "<span>Kühler</span>\\s*<input type=\"checkbox\" class=\"componentTypeCheck\""
                  + " name=\"componentTypes\" value=\"COOLER\"")
          .containsPattern(
              "<span>Schild</span>\\s*<input type=\"checkbox\" class=\"componentTypeCheck\""
                  + " name=\"componentTypes\" value=\"SHIELD\"")
          .containsPattern(
              "<span>S1</span>\\s*<input type=\"checkbox\" class=\"sizeCheck\" name=\"sizes\""
                  + " value=\"1\"")
          .containsPattern(
              "<span>A</span>\\s*<input type=\"checkbox\" class=\"gradeCheck\" name=\"grades\""
                  + " value=\"A\"")
          .containsPattern(
              "<span>Militär</span>\\s*<input type=\"checkbox\" class=\"itemClassCheck\""
                  + " name=\"itemClasses\" value=\"MILITARY\"");
    }
    assertThat(my).containsPattern("name=\"sizes\" value=\"1\"[^>]*checked");
    assertThat(global).doesNotContainPattern("name=\"sizes\" value=\"1\"[^>]*checked");
    assertThat(my).containsPattern("name=\"itemClasses\" value=\"MILITARY\"[^>]*checked");
    assertThat(global).doesNotContainPattern("name=\"itemClasses\" value=\"MILITARY\"[^>]*checked");
  }

  /**
   * The Einheitslager items view renders the same group row with the chips (REQ-INV-061,
   * REQ-INV-062).
   */
  @Test
  @WithMockUser(roles = "LOGISTICIAN")
  void globalLagerItemsViewShowsComponentChips() throws Exception {
    String main =
        main(render("/inventory?storage=all&view=items", "/inventory/all/grouped", itemGroups()));

    assertThat(main)
        .contains("class=\"tree-cell tree-name\"")
        .contains("data-trigger=\"inv-admin-toggle-group\"")
        .doesNotContain("group-select-all");
    assertThat(groupRow(main, SHIELD_ID))
        .containsPattern("data-testid=\"item-component-type\"[^>]*>Schild<")
        .containsPattern("data-testid=\"item-size-grade\"[^>]*>S1 · A<")
        .containsPattern("data-testid=\"item-class\"[^>]*>Militär<");
  }

  /**
   * Both Lager trees, in both views, render every group's items and every stack's entries collapsed
   * through the {@code hidden} attribute and never through an inline display (REQ-INV-002).
   */
  @Test
  @WithMockUser(roles = "LOGISTICIAN")
  void lagerTreesRenderEveryContainerCollapsedThroughHidden() throws Exception {
    List<String> trees =
        List.of(
            main(
                render(
                    "/inventory?storage=my", "/inventory/my-inventory/grouped", materialGroups())),
            main(
                render(
                    "/inventory?storage=my&view=items",
                    "/inventory/my-inventory/grouped",
                    itemGroups())),
            main(render("/inventory?storage=all", "/inventory/all/grouped", materialGroups())),
            main(
                render(
                    "/inventory?storage=all&view=items", "/inventory/all/grouped", itemGroups())));

    for (String tree : trees) {
      assertThat(tree)
          .containsPattern("class=\"tree-group-items\"\\s+hidden")
          .containsPattern("class=\"tree-stack-entries\"\\s+hidden")
          .doesNotContainPattern("class=\"tree-(group-items|stack-entries)\"(?!\\s+hidden)")
          .doesNotContain("style=\"display");
    }
  }

  /**
   * Both Lager trees, in both views, toggle every group row and stack header through a collapsed
   * chevron button that names its level and controls the container it shows (REQ-INV-002).
   */
  @Test
  @WithMockUser(roles = "LOGISTICIAN")
  void lagerTreesToggleEveryLevelThroughADisclosureButton() throws Exception {
    String my =
        main(render("/inventory?storage=my", "/inventory/my-inventory/grouped", materialGroups()));
    String myItems =
        main(
            render(
                "/inventory?storage=my&view=items",
                "/inventory/my-inventory/grouped",
                itemGroups()));
    String all = main(render("/inventory?storage=all", "/inventory/all/grouped", materialGroups()));
    String allItems =
        main(render("/inventory?storage=all&view=items", "/inventory/all/grouped", itemGroups()));

    assertDisclosure(my, MATERIAL_ID, "Stacks von Quantanium", "Einträge in ARC-L1");
    assertDisclosure(myItems, SHIELD_ID, "Stacks von FR-66", "Einträge in ARC-L1");
    assertDisclosure(
        all, MATERIAL_ID, "Stacks von Quantanium", "Einträge von Lager Owner in ARC-L1");
    assertDisclosure(allItems, SHIELD_ID, "Stacks von FR-66", "Einträge von Lager Owner in ARC-L1");
    for (String tree : List.of(my, myItems, all, allItems)) {
      assertThat(occurrences(tree, "<button type=\"button\" class=\"tree-chevron\""))
          .isEqualTo(occurrences(tree, "tree-row--group") + occurrences(tree, "stack-header"))
          .isPositive();
      assertThat(tree).doesNotContain("toggle-icon").doesNotContain("<span class=\"tree-chevron");
    }
  }

  /**
   * Asserts the chevron buttons of a group and of its first stack, and the collapsed containers
   * their {@code aria-controls} name.
   *
   * @param tree the rendered {@code <main>}
   * @param groupId the material or game item of the group
   * @param groupLabel the expected accessible name of the group's button
   * @param stackLabel the expected accessible name of the first stack's button
   */
  private static void assertDisclosure(
      @NotNull String tree,
      @NotNull UUID groupId,
      @NotNull String groupLabel,
      @NotNull String stackLabel) {
    String items = "lager-group-" + groupId;
    String entries = items + "-stack-0";
    assertThat(tree)
        .containsPattern(chevron(items, groupLabel))
        .containsPattern(chevron(entries, stackLabel))
        .containsPattern("id=\"" + items + "\" class=\"tree-group-items\"\\s+hidden")
        .containsPattern("id=\"" + entries + "\" class=\"tree-stack-entries\"\\s+hidden");
  }

  /**
   * The markup of a collapsed chevron button.
   *
   * @param controls the id its {@code aria-controls} names
   * @param label its {@code aria-label}
   * @return the pattern matching the button
   */
  private static @NotNull Pattern chevron(@NotNull String controls, @NotNull String label) {
    return Pattern.compile(
        "<button type=\"button\" class=\"tree-chevron\" aria-expanded=\"false\"\\s+aria-controls=\""
            + Pattern.quote(controls)
            + "\"\\s+aria-label=\""
            + Pattern.quote(label)
            + "\">▶</button>");
  }

  /**
   * Counts the non-overlapping occurrences of a text.
   *
   * @param html the text to search
   * @param needle the text to count
   * @return the number of occurrences
   */
  private static int occurrences(@NotNull String html, @NotNull String needle) {
    return html.split(Pattern.quote(needle), -1).length - 1;
  }

  /**
   * Three item groups: a size-1 grade-A military shield, a paint carrying a meaningless grade, and
   * a cooler without size and grade whose class has no label.
   *
   * @return the grouped list
   */
  private static @NotNull List<GroupedInventoryDto> itemGroups() {
    return List.of(
        itemGroup(
            new InventoryGameItemReferenceDto(
                SHIELD_ID, "FR-66", "Gorgon", "VEHICLE_ITEM", "SHIELD", 1, "A", "MILITARY")),
        itemGroup(
            new InventoryGameItemReferenceDto(PAINT_ID, "Aurora Paint", null, "VEHICLE_ITEM")),
        itemGroup(
            new InventoryGameItemReferenceDto(
                COOLER_ID, "Bracer", null, "VEHICLE_ITEM", "COOLER", null, null, "PROTOTYPE")));
  }

  /**
   * One item group holding one stack at one place.
   *
   * @param gameItem the group's game item
   * @return the group
   */
  private static @NotNull GroupedInventoryDto itemGroup(
      @NotNull InventoryGameItemReferenceDto gameItem) {
    InventoryStackDto stack =
        new InventoryStackDto(
            new UserReferenceDto(USER_ID, "owner", "Owner", "Lager Owner", null),
            new LocationReferenceDto(LOCATION_ID, "ARC-L1"),
            null,
            false,
            false,
            null,
            2.0,
            null,
            null,
            1,
            false);
    return new GroupedInventoryDto(null, gameItem, 2.0, null, null, List.of(stack));
  }

  /**
   * The group row of one game item, up to the next group row.
   *
   * @param main the rendered {@code <main>}
   * @param gameItemId the group's game item
   * @return the row's markup
   */
  private static @NotNull String groupRow(@NotNull String main, @NotNull UUID gameItemId) {
    int start = main.indexOf("data-game-item-id=\"" + gameItemId + "\"");
    assertThat(start).isNotNegative();
    int end = main.indexOf("tree-group-items", start);
    return main.substring(start, end);
  }

  /**
   * The org-wide Lager offers "Einbuchen" to a Logistician as its one primary action, and has no
   * selection bar.
   */
  @Test
  @WithMockUser(roles = "LOGISTICIAN")
  void globalLagerRendersTheListPatternForALogistician() throws Exception {
    CapabilityStubs.logistician(backendApiClient);
    String main =
        main(render("/inventory?storage=all", "/inventory/all/grouped", materialGroups()));

    assertThat(main)
        .contains("<h1>Einheitslager</h1>")
        .containsPattern(
            "href=\"/inventory/input\\?source=admin\"\\s+class=\"btn btn--cta\""
                + "\\s+data-testid=\"page-head-primary\"\\s*>Einbuchen<")
        .contains("data-testid=\"lager-filter-toggle\"")
        .contains("data-filter-chips data-filter-form=\"globalFilterForm\"")
        .contains("class=\"tree-table lager-material-tree\"")
        .contains(">Lager Owner<")
        .doesNotContain("id=\"bulkCheckoutBar\"")
        .doesNotContain("delete-all-global-inventory-btn")
        .doesNotContain("hud-box")
        .doesNotContainPattern("class=\"[^\"]*krtm-");
    assertThat(main.split("btn--cta", -1)).hasSize(2);
  }

  /**
   * The Lager tab marks the storage option it shows in its switch and keeps the Lager tab bar, so
   * the two lists are options of the tab and no pages of their own (REQ-UI-026).
   */
  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void theStorageOptionIsSelectedInTheSwitchOfTheLagerTab() throws Exception {
    String my = main(render("/inventory?storage=my", "/never", List.of()));
    String all = main(render("/inventory?storage=all&view=items", "/never", List.of()));

    assertThat(switchLink(my, "inventory-my-link")).contains("aria-current=\"page\"");
    assertThat(switchLink(my, "inventory-global-link")).doesNotContain("aria-current");
    assertThat(switchLink(all, "inventory-global-link"))
        .contains("aria-current=\"page\"")
        .contains("href=\"/inventory?storage=all&amp;view=items\"");
    assertThat(switchLink(all, "inventory-my-link")).doesNotContain("aria-current");
    assertThat(my).contains("href=\"/inventory/stock-levels\"");
  }

  /** The aggregated overview selects neither storage option. */
  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void theOverviewSelectsNoStorageOption() throws Exception {
    String main = main(render("/inventory", "/never", List.of()));

    assertThat(switchLink(main, "inventory-my-link"))
        .contains("href=\"/inventory?storage=my\"")
        .doesNotContain("aria-current");
    assertThat(switchLink(main, "inventory-global-link")).doesNotContain("aria-current");
  }

  private static @NotNull String switchLink(@NotNull String html, @NotNull String testId) {
    Matcher matcher = Pattern.compile("<a[^>]*data-testid=\"" + testId + "\"[^>]*>").matcher(html);
    assertThat(matcher.find()).as("switch link %s", testId).isTrue();
    return matcher.group();
  }

  /** A member sees the org-wide Lager without any page action. */
  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void globalLagerHasNoPrimaryActionForAMember() throws Exception {
    String main = main(render("/inventory?storage=all", "/never", List.of()));

    assertThat(main)
        .doesNotContain("btn--cta")
        .doesNotContain("overflow-menu")
        .contains("data-testid=\"empty-state\"")
        .contains("Keine Einträge gefunden.");
  }

  /** Emptying the Lager is an admin's rare, destructive action and sits in the overflow menu. */
  @Test
  @WithMockUser(roles = "ADMIN")
  void globalLagerMovesEmptyingIntoTheOverflowMenuForAnAdmin() throws Exception {
    String html = render("/inventory?storage=all", "/never", List.of());

    assertThat(main(html))
        .containsPattern(
            "class=\"overflow-menu__panel\"[\\s\\S]*id=\"delete-all-global-inventory-btn\""
                + " class=\"overflow-menu__item overflow-menu__item--danger\"");
    assertThat(html).contains("id=\"delete-all-global-inventory-modal\"");
  }

  /** The material drilldown names the material in the head and lists its rows as a data table. */
  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void materialDrilldownRendersADataTable() throws Exception {
    String main =
        main(
            render(
                "/inventory/material/" + MATERIAL_ID,
                "/api/v1/inventory/material/",
                drillPage(new MaterialReferenceDto(MATERIAL_ID, "Quantanium", "SCU"), null)));

    assertThat(main)
        .containsPattern("class=\"page-eyebrow\" href=\"/inventory\"")
        .contains("<h1>Quantanium</h1>")
        .containsPattern("data-testid=\"page-head-count\"[^>]*>1<")
        .contains("id=\"materialSelect\"")
        .contains("id=\"inventory-material-results\" class=\"card card--flush\"")
        .contains("class=\"data-table data-table--stack\"")
        .contains("class=\"cell-title\">Lager Owner<")
        .contains(">ARC-L1<")
        .contains("data-list-total=\"1\"")
        .doesNotContain("btn--cta")
        .doesNotContain("hud-box")
        .doesNotContain("colspan")
        .doesNotContainPattern("class=\"[^\"]*krtm-");
  }

  /** An empty material drilldown shows the empty state instead of a table. */
  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void emptyMaterialDrilldownRendersTheEmptyState() throws Exception {
    String main =
        main(
            render(
                "/inventory/material/" + MATERIAL_ID,
                "/api/v1/inventory/material/",
                new PageResponse<>(List.<InventoryItemDto>of(), 0, 50, 0L, 0, List.of())));

    assertThat(main)
        .contains("data-testid=\"empty-state\"")
        .doesNotContain("data-table--stack")
        .doesNotContain("colspan");
  }

  /** The game-item drilldown names the item in the head and links back to the items view. */
  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void gameItemDrilldownRendersADataTable() throws Exception {
    String main =
        main(
            render(
                "/inventory/game-item/" + GAME_ITEM_ID,
                "/api/v1/inventory/game-item/",
                drillPage(
                    null,
                    new InventoryGameItemReferenceDto(
                        GAME_ITEM_ID, "Quantum Drive XL-1", "RSI", "VEHICLE_ITEM"))));

    assertThat(main)
        .containsPattern("class=\"page-eyebrow\" href=\"/inventory\\?view=items\"")
        .contains("<h1>Quantum Drive XL-1</h1>")
        .contains("class=\"data-table data-table--stack\"")
        .contains("class=\"cell-title\">Lager Owner<")
        .doesNotContain("btn--cta")
        .doesNotContain("hud-box")
        .doesNotContainPattern("class=\"[^\"]*krtm-");
  }

  /** A catalogue refresh supplies one heading and the manufacturer in English (REQ-P4K-023). */
  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void gameItemRefreshIncludesHeadingAndManufacturer() throws Exception {
    var manufacturer =
        new ManufacturerRefDto(UUID.randomUUID(), "New maker", "Neuer Hersteller", "NM", null);
    var item =
        new InventoryGameItemReferenceDto(
            GAME_ITEM_ID,
            "Drive",
            manufacturer.name(),
            "VEHICLE_ITEM",
            null,
            null,
            null,
            null,
            false,
            "Antrieb",
            manufacturer);
    String fragment =
        render(
            "/inventory/game-item/" + GAME_ITEM_ID + "?fragment=results",
            "/api/v1/inventory/game-item/",
            drillPage(null, item));

    assertThat(fragment)
        .containsOnlyOnce("<h1>")
        .contains("<h1>Drive</h1>", "data-testid=\"game-item-manufacturer\"", ">New maker<")
        .contains("data-testid=\"page-head-count\"", "data-list-total=\"1\"")
        .doesNotContain("<main", "id=\"inventory-game-item-results\"");
  }

  /** Each view of the Lager links a place on the starmap, and none the starmap does not show. */
  @ParameterizedTest
  @EnumSource(LagerView.class)
  @WithMockUser(roles = "LOGISTICIAN")
  void aPlaceOnTheStarmapHasItsSymbol(LagerView view) throws Exception {
    assertThat(render(view.path, view.read, view.answer.get()))
        .contains("ARC-L1")
        .doesNotContain(StarmapPlaces.SYMBOL);

    StarmapPlaces.show(backendApiClient, LOCATION_ID);

    assertThat(render(view.path, view.read, view.answer.get()))
        .contains(
            StarmapPlaces.SYMBOL,
            StarmapPlaces.link(LOCATION_ID, "stock"),
            "aria-label=\"ARC-L1 auf der Sternenkarte zeigen\"");
  }

  /** The views of the Lager that name places. */
  @RequiredArgsConstructor
  private enum LagerView {
    MY_MATERIALS(
        "/inventory?storage=my",
        "/inventory/my-inventory/grouped",
        InventoryLagerPatternRenderTest::materialGroups),
    MY_ITEMS(
        "/inventory?storage=my&view=items",
        "/inventory/my-inventory/grouped",
        InventoryLagerPatternRenderTest::itemGroups),
    ALL_MATERIALS(
        "/inventory?storage=all",
        "/inventory/all/grouped",
        InventoryLagerPatternRenderTest::materialGroups),
    ALL_ITEMS(
        "/inventory?storage=all&view=items",
        "/inventory/all/grouped",
        InventoryLagerPatternRenderTest::itemGroups),
    MATERIAL(
        "/inventory/material/" + MATERIAL_ID,
        "/api/v1/inventory/material/",
        () -> drillPage(new MaterialReferenceDto(MATERIAL_ID, "Quantanium", "SCU"), null)),
    GAME_ITEM(
        "/inventory/game-item/" + GAME_ITEM_ID,
        "/api/v1/inventory/game-item/",
        () ->
            drillPage(
                null,
                new InventoryGameItemReferenceDto(
                    GAME_ITEM_ID, "Quantum Drive XL-1", "RSI", "VEHICLE_ITEM")));

    private final String path;
    private final String read;
    private final Supplier<Object> answer;
  }
}
