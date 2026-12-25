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

/** The search pickers for terminals and commodities with their removable chips (REQ-TRADE-073). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { krtSearchableSelect } from '/js/kernel/krt-searchable-select.js';
import { decimal } from '/js/traderoute/route-format.js';
import { keep } from '/js/traderoute/route-request.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { RouteChoices, TerminalChoice } from '/js/traderoute/route-choices.js' */
/** @import { RouteDraft } from '/js/traderoute/route-request.js' */

/** How many options a picker lists at once. */
const LISTED = 60;

/** What starts the value of an option that stands for a whole place. */
const PLACE = 'place:';

/**
 * A list of ids a picker fills.
 *
 * @typedef {object} PickedList
 * @property {'terminal' | 'commodity'} of what it lists
 * @property {(draft: RouteDraft) => string[]} ids reads the ids of a draft
 */

/** @type {Record<string, PickedList>} */
const LISTS = {
    forced: { of: 'terminal', ids: (draft) => draft.forcedTerminalIds },
    excluded: { of: 'terminal', ids: (draft) => draft.excludedTerminalIds },
    included: { of: 'commodity', ids: (draft) => draft.commodities.includedIds },
    banned: { of: 'commodity', ids: (draft) => draft.commodities.excludedIds },
};

/**
 * Describes a terminal in one line: where it is and how members rate it.
 *
 * @param {TerminalChoice} terminal the terminal
 * @returns {string} the line
 */
export function terminalLabel({ name, locationKind, starSystemName, danger, bugs }) {
    const mean = (/** @type {{ value?: number } | null | undefined} */ rating) =>
        rating?.value === undefined ? null : decimal(rating.value, 1);
    return [
        name,
        routeText(`kind.${locationKind}`),
        starSystemName,
        mean(danger) && routeText('option.danger', /** @type {string} */ (mean(danger))),
        mean(bugs) && routeText('option.bugs', /** @type {string} */ (mean(bugs))),
    ]
        .filter(Boolean)
        .join(' · ');
}

/**
 * Renders the options of the terminals.
 *
 * @param {RouteChoices} choices the choices
 * @param {string | null} chosen the chosen terminal
 * @param {boolean} places whether each place with several terminals is offered as a whole
 * @returns {KrtHtml} the options
 */
export function terminalOptions(choices, chosen, places) {
    /** @type {Set<string>} */
    const offered = new Set();
    const whole = (/** @type {TerminalChoice} */ terminal) => {
        const { placeId } = terminal;
        if (!places || !placeId || offered.has(placeId)) return null;
        offered.add(placeId);
        const count = choices.ofPlace(terminal).length;
        return count > 1
            ? krtHtml`<option value="${PLACE}${terminal.id}">${routeText(
                  'option.place',
                  terminal.placeName ?? terminal.name ?? '',
                  count,
              )}</option>`
            : null;
    };
    return krtHtml`${choices.terminals.map(
        (terminal) =>
            krtHtml`${whole(terminal)}<option value="${terminal.id}"${
                terminal.id === chosen ? krtHtml` selected` : ''
            }>${terminalLabel(terminal)}</option>`,
    )}`;
}

/** Fills the pickers of a form and keeps their chips in step with the draft. */
export class RoutePicks {
    /**
     * @param {HTMLElement} form the request form
     * @param {RouteChoices} choices the choices
     */
    constructor(form, choices) {
        this.form = form;
        this.choices = choices;
    }

    /**
     * Fills the options of every picker and makes it searchable, once per page: a searchable field
     * replaces its select.
     *
     * @param {RouteDraft} draft the draft
     */
    fill(draft) {
        for (const field of this.fields('[data-route-pick]')) {
            const list = LISTS[field.dataset.routePick ?? ''];
            const options =
                list.of === 'terminal'
                    ? terminalOptions(this.choices, null, true)
                    : this.choices.commodities.map(
                          ({ id, name }) => krtHtml`<option value="${id}">${name}</option>`,
                      );
            this.search(field, options, routeText(`pick.${list.of}`));
        }
        for (const field of this.fields('[data-route-end]')) {
            const chosen =
                field.dataset.routeEnd === 'start' ? draft.startTerminalId : draft.endTerminalId;
            this.search(
                field,
                terminalOptions(this.choices, chosen, false),
                routeText('pick.anyTerminal'),
            );
        }
        this.renderChips(draft);
    }

    /**
     * Shows the start and the end of a draft in their searchable fields, and its chips.
     *
     * @param {RouteDraft} draft the draft
     */
    show(draft) {
        for (const field of this.form.querySelectorAll('input[data-route-end]')) {
            const start = field.getAttribute('data-route-end') === 'start';
            /** @type {any} */ (field).krtCombobox?.setValue(
                (start ? draft.startTerminalId : draft.endTerminalId) ?? '',
            );
        }
        this.renderChips(draft);
    }

    /**
     * Finds select fields of the form.
     *
     * @param {string} selector the selector
     * @returns {HTMLSelectElement[]} the fields
     */
    fields(selector) {
        return [...this.form.querySelectorAll(`select${selector}`)].map(
            (field) => /** @type {HTMLSelectElement} */ (field),
        );
    }

    /**
     * Sets the options of a field and makes it searchable.
     *
     * @param {HTMLSelectElement} field the field
     * @param {KrtHtml | KrtHtml[]} options its options
     * @param {string} empty the text of the empty option
     */
    search(field, options, empty) {
        krtHtml.set(field, krtHtml`<option value="">${empty}</option>${options}`);
        field.disabled = false;
        krtSearchableSelect(field, { maxResults: LISTED });
    }

    /**
     * Shows what each list holds.
     *
     * @param {RouteDraft} draft the draft
     */
    renderChips(draft) {
        for (const place of this.form.querySelectorAll('[data-route-chips]')) {
            const name = place.getAttribute('data-route-chips') ?? '';
            const { of, ids } = LISTS[name];
            const label = (/** @type {string} */ id) =>
                (of === 'terminal' ? this.choices.terminal(id) : this.choices.commodity(id))
                    ?.name ?? routeText('chip.gone');
            krtHtml.set(
                place,
                krtHtml`${ids(draft).map((id) => {
                    const text = label(id);
                    return krtHtml`<li class="chip chip--data chip-picker__chip">${text}<button type="button" class="chip-picker__remove" data-route-unpick="${name}" data-id="${id}" aria-label="${routeText(
                        'chip.remove',
                        text,
                    )}"><svg class="krt-icon" aria-hidden="true"><use href="#krt-icon-close"/></svg></button></li>`;
                })}`,
            );
        }
    }

    /**
     * Takes the choice of a picker into its list.
     *
     * @param {HTMLInputElement} field the picker's value field
     * @param {RouteDraft} draft the draft, changed in place
     */
    pick(field, draft) {
        const { value } = field;
        if (!value) return;
        const list = LISTS[field.dataset.routePick ?? ''].ids(draft);
        const terminal = value.startsWith(PLACE)
            ? this.choices.terminal(value.slice(PLACE.length))
            : undefined;
        const ids = terminal ? this.choices.ofPlace(terminal).map(({ id }) => id) : [value];
        for (const id of ids) keep(list, /** @type {string} */ (id), true);
        /** @type {any} */ (field).krtCombobox?.setValue('');
        this.renderChips(draft);
    }

    /**
     * Takes an entry out of its list.
     *
     * @param {HTMLElement} button the chip's button
     * @param {RouteDraft} draft the draft, changed in place
     */
    unpick({ dataset }, draft) {
        keep(LISTS[dataset.routeUnpick ?? ''].ids(draft), dataset.id ?? '', false);
        this.renderChips(draft);
    }
}
