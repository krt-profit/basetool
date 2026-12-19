# ADR-0462 — The Basetool follows the live Design 3.0 for text, status and forms

- **Status:** Accepted
- **Date:** 2026-12-19
- **Deciders:** @greluc
- **Related:** spec [`ui-design-system.md`](../specs/ui-design-system.md) (REQ-UI-004, REQ-UI-006,
  REQ-UI-007, REQ-UI-028) · amends
  [ADR-0371](0371-the-basetool-follows-the-websites-design-3-0.md) · design system
  `krt-profit/design-system` (design-system#50)

## Context

ADR-0371 took the surfaces, text colours and radii of Design 3.0 from the style's draft. The forum
now runs Design 3.0 live. Its values were read from the live site (computed styles and the served
stylesheet), not from screenshots. Beside the surfaces, which already match, they differ from the
app in text, status labels, notices, forms, hover fills and headings. One app rule also fails WCAG
1.4.1: an orange link inside running text reaches only 2.0 : 1 against the body text.

## Decision

1. **Status hues are the Design 3.0 label hues:** `--color-success-text` `#63B981`,
   `--color-info-text` `#7BACE7`, `--color-danger-text` `#EA8C8C` and a new
   `--color-warning-text` `#D6B23C`. They colour status text, the 38 % frame and 14 % fill of a
   status label or chip, and a notice stripe. `--color-warning` stays a fill.
2. **Alerts are notices:** a tile `--surface-card` with the `#2A3038` frame and a 4 px stripe on the
   left in the status hue; the maintenance banner takes the same shape.
3. **Forms:** text fields and selects sit on the bar fill `--surface-inset` and keep the `#8F9399`
   border; form labels are muted `--color-gray-2-text`; the label of a checkbox or radio stays
   Grau 1.
4. **Hover and counters:** `--color-control-hover` `#454E5A` with white text for the ghost and
   secondary buttons; `--color-count-badge` `#3A424D`.
5. **Bright text** on dark surfaces is the new `--color-text-strong` `#ECEEF0`; white stays on
   coloured fills (danger, success, department tags) and on a hovered control.
6. **Headings** `h1`–`h6`, page titles and the titles of the dialog, the confirm dialog and the
   notification toast included, are Lato Bold in Grau 1, sentence case, without tracking. Box titles
   stay upper-case with the orange mark; buttons stay upper-case.
7. **A link inside running text** (`p`, `dd`, `blockquote`, `figcaption`, hints, alerts, Markdown)
   is `--color-link` `#A8AEB7`, underlined, orange on hover. A standalone link stays orange.
8. **Deliberate departures stand:** the visible control border, dark text on orange, Lato, the flat
   canvas, filled department tags and the HUD brackets of ADR-0371.

## Consequences

- Amends ADR-0371 decision 3 (alerts lose the left bar) and decision 4 (tinted labels use the old
  text tints), and REQ-UI-004's upper-case headlines.
- `AccessibleTextTintTest` also rejects `--color-warning` as a text colour.
- The Keycloak login and account themes and the Exchange docs site follow: the new tints, Grau 1
  headings in sentence case and underlined gray links in running text.

## Alternatives considered

- **Keep the draft values** — rejected: the app would drift from the live site the members see
  every day, and the orange links would keep failing WCAG 1.4.1.
- **Take Design 3.0 unchanged** — rejected for the same reasons as in ADR-0371: frameless controls
  reach 1.65 : 1 and white on orange 2.8 : 1.
