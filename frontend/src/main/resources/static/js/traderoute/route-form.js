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

/** The request box: it shows the working request and takes every change into it (REQ-TRADE-073). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { decimal } from '/js/traderoute/route-format.js';
import { RoutePicks } from '/js/traderoute/route-picks.js';
import {
    chooseObjective,
    chooseRoundTrip,
    keep,
    LEAST_STOPS,
    sameConnection,
} from '/js/traderoute/route-request.js';
import { RouteShips } from '/js/traderoute/route-ships.js';
import { GROUPS, groupSummary, requestSummary } from '/js/traderoute/route-summary.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { RouteChoices } from '/js/traderoute/route-choices.js' */
/** @import { Objective, RouteDraft } from '/js/traderoute/route-request.js' */
/** @import { RouteGroup } from '/js/traderoute/route-summary.js' */

/**
 * What the form works with.
 *
 * @typedef {object} FormPorts
 * @property {boolean} [openingRoute] whether an explicit route may replace the kept draft
 * @property {(shipTypeId: string) => Promise<ApiDto<'MeasuringDrivesDto'>>} readDrives reads the
 *     drives that fit a type
 * @property {(draft: RouteDraft, cause: 'edit' | 'drive') => void} onChange receives draft changes
 * @property {() => void} reveal shows the form where the page collapsed it
 */

/**
 * Finds a value of the draft by its path.
 *
 * @param {RouteDraft} draft the draft
 * @param {string} path the names on the way to it, split by dots
 * @returns {{ holder: any, name: string }} the object that holds it and its name there
 */
function at(draft, path) {
    const names = path.split('.');
    const name = /** @type {string} */ (names.pop());
    return {
        holder: names.reduce((/** @type {any} */ value, next) => value[next], draft),
        name,
    };
}

/** Shows a draft in the form and changes it with the member's input. */
export class RouteForm {
    /**
     * @param {HTMLElement} form the request form
     * @param {RouteChoices} choices the choices
     * @param {RouteDraft} draft the draft to start with
     * @param {FormPorts} ports what the form works with
     */
    constructor(form, choices, draft, ports) {
        this.form = form;
        this.wholeFields = [
            .../** @type {NodeListOf<HTMLInputElement>} */ (
                form.querySelectorAll('input[data-number-input="exact-whole"]')
            ),
        ];
        this.choices = choices;
        this.draft = draft;
        this.ports = ports;
        /** The numbers that were cut to their limit, which the form says until they change. */
        this.cut = /** @type {Set<string>} */ (new Set());
        this.picks = new RoutePicks(form, choices);
        this.ships = new RouteShips(
            this.part('[data-route-ships]'),
            choices,
            ports.readDrives,
            () => this.afterShipRead(),
        );
        this.ships.fillPickers(
            /** @type {HTMLSelectElement} */ (this.part('select[data-route-add="type"]')),
            /** @type {HTMLSelectElement} */ (this.part('select[data-route-add="own"]')),
        );
        this.picks.fill(draft);
        this.fillSteps();
        this.renderToggles();
        this.bind();
        this.show(draft, ports.openingRoute);
    }

    /**
     * Finds a part of the form.
     *
     * @param {string} selector the selector
     * @returns {HTMLElement} the part, which the page's template provides
     */
    part(selector) {
        return /** @type {HTMLElement} */ (this.form.querySelector(selector));
    }

    /**
     * Shows another draft. A rating limit nobody can choose is dropped, and a number above today's limit
     * is cut to it.
     *
     * @param {RouteDraft} draft the draft
     * @param {boolean} [openingRoute] whether to hold ship reads until the initial route is known
     */
    show(draft, openingRoute = false) {
        this.ships.openingRoute = openingRoute;
        this.cut.clear();
        this.update(draft);
        for (const field of this.wholeFields) {
            const { holder, name } = at(draft, field.dataset.routeNumber ?? '');
            field.value = String(holder[name]);
            this.reportNumberError(field);
        }
    }

    /**
     * Shows a change of the draft that the member did not make in the form. What was cut before stays
     * named.
     *
     * @param {RouteDraft} draft the changed draft
     */
    update(draft) {
        this.draft = draft;
        const { searchStops, timeLimitMinutes } = this.choices.limits;
        this.cutTo('maxStops', searchStops);
        this.cutTo('timeLimitMinutes', timeLimitMinutes);
        for (const field of this.wholeFields) {
            this.cutTo(field.dataset.routeNumber ?? '', Number(field.max));
        }
        for (const select of this.stepFields()) {
            const { holder, name } = at(draft, select.dataset.routeNumber ?? '');
            const listed = [...select.querySelectorAll('option')].some(
                (option) => option.getAttribute('value') === String(holder[name]),
            );
            if (!listed) holder[name] = null;
        }
        this.picks.show(draft);
        this.renderShips();
    }

    /**
     * Cuts a number of the draft to its limit.
     *
     * @param {string} path the path to the number
     * @param {number} most the limit
     */
    cutTo(path, most) {
        const { holder, name } = at(this.draft, path);
        if (!Number.isInteger(holder[name]) || holder[name] <= most) return;
        holder[name] = most;
        this.cut.add(path);
    }

    /** Draws the ship list and what depends on it. */
    renderShips() {
        this.ships.render(this.draft);
        this.render();
    }

    /** Loads the kept draft's ships if the requested route did not replace it. */
    resumeShipReads() {
        if (!this.ships.openingRoute) return;
        this.ships.openingRoute = false;
        this.renderShips();
    }

    /** Propagates restrictions that a ship's drive revealed after the result was drawn. */
    afterShipRead() {
        const { draft } = this;
        const { objective, minimumProfit, timeLimitMinutes } = draft;
        this.renderShips();
        if (
            objective !== draft.objective ||
            minimumProfit !== draft.minimumProfit ||
            timeLimitMinutes !== draft.timeLimitMinutes
        ) {
            this.ports.onChange(draft, 'drive');
        }
    }

    /** @returns {HTMLSelectElement[]} the fields that choose a limit on the members' ratings */
    stepFields() {
        return [
            .../** @type {NodeListOf<HTMLSelectElement>} */ (
                this.form.querySelectorAll('select[data-route-steps]')
            ),
        ];
    }

    /** Offers every limit on the members' ratings a request may name. */
    fillSteps() {
        for (const select of this.stepFields()) {
            const kind = select.dataset.routeSteps === 'means' ? 'means' : 'availabilities';
            const { least, most, step } = /** @type {Required<ApiDto<'RatingLimits'>>} */ (
                this.choices.limits[kind]
            );
            const values = Array.from(
                { length: Math.round((most - least) / step) + 1 },
                (_unused, index) => least + index * step,
            );
            const write = (/** @type {number} */ value) =>
                kind === 'means' ? decimal(value, 1) : `${value} %`;
            krtHtml.set(
                select,
                krtHtml`<option value="">${routeText('any')}</option>${values.map(
                    (value) => krtHtml`<option value="${value}">${write(value)}</option>`,
                )}`,
            );
        }
    }

    /** Fills the toggle buttons that come from the choices. */
    renderToggles() {
        const toggle = (
            /** @type {string} */ path,
            /** @type {string | undefined} */ id,
            /** @type {string | undefined} */ label,
        ) =>
            krtHtml`<button type="button" class="krt-toggle" aria-pressed="false" data-route-toggle="${path}" data-value="${id}">${label}</button>`;
        for (const place of this.form.querySelectorAll('[data-route-systems]')) {
            const path = place.getAttribute('data-route-systems') ?? '';
            krtHtml.set(
                place,
                this.choices.systems.map(({ id, name }) => toggle(path, id, name)),
            );
        }
        krtHtml.set(
            this.part('[data-route-connections]'),
            this.choices.connections.map(
                ({ starSystemName, otherStarSystemName }, index) =>
                    krtHtml`<button type="button" class="krt-toggle" aria-pressed="false" data-route-connection="${index}">${starSystemName} – ${otherStarSystemName}</button>`,
            ),
        );
        krtHtml.set(
            this.part('[data-route-categories]'),
            this.choices.categories.map(({ id, name }) =>
                toggle('commodities.categoryIds', id, name),
            ),
        );
        for (const place of this.form.querySelectorAll('.krt-toggles')) {
            /** @type {HTMLElement} */ (place.parentElement).hidden = place.childElementCount === 0;
        }
        const { searchStops, timeLimitMinutes } = this.choices.limits;
        this.part('#route-time-limit').setAttribute('max', String(timeLimitMinutes));
        krtHtml.set(
            this.part('[data-route-stops]'),
            Array.from(
                { length: Math.max(1, searchStops - LEAST_STOPS + 1) },
                (_unused, index) =>
                    krtHtml`<button type="button" class="krt-segmented__item" aria-pressed="false" data-route-set="maxStops" data-value="${LEAST_STOPS + index}">${LEAST_STOPS + index}</button>`,
            ),
        );
    }

    /** Shows the draft in every control and sums up each group. */
    render() {
        const { draft, choices } = this;
        const timeless = this.ships.anyDriveUnknown(draft);
        if (timeless) {
            chooseObjective(draft, 'MAX_PROFIT');
            draft.timeLimitMinutes = null;
        }
        this.clearStartError();
        this.renderControls(timeless);
        this.part('[data-route-end-field]').hidden = draft.roundTrip;
        this.part('[data-route-end-back]').hidden = !draft.roundTrip;
        this.part('[data-route-time-limit]').hidden = draft.objective !== 'MAX_PROFIT' || timeless;
        this.part('[data-route-minimum-profit]').hidden = draft.objective !== 'FASTEST';
        this.part('[data-route-timeless]').hidden = !timeless;
        const { shortSearchStops, deadlineSeconds } = choices.limits;
        this.part('[data-route-long]').hidden = draft.maxStops <= shortSearchStops;
        this.part('[data-route-long]').textContent = routeText('stops.long', deadlineSeconds);
        this.part('[data-route-later]').textContent = routeText(
            'stops.later',
            choices.limits.routeStops,
        );
        const cuts = [];
        for (const line of this.form.querySelectorAll('[data-route-cut]')) {
            const { routeCut = '' } = /** @type {HTMLElement} */ (line).dataset;
            const { holder, name } = at(draft, routeCut);
            const isCut = this.cut.has(routeCut) && holder[name] !== null;
            line.textContent = isCut ? routeText(`cut.${routeCut}`, decimal(holder[name])) : '';
            /** @type {HTMLElement} */ (line).hidden = !isCut;
            if (isCut) cuts.push(line.textContent);
        }
        this.part('[data-route-cuts]').textContent = cuts.join(' ');
        this.part('[data-route-cuts]').hidden = cuts.length === 0;
        const id = draft.ships.length === 1 && draft.ships[0].hangarShipId;
        const selected = id ? this.ships.selected(id) : undefined;
        for (const group of GROUPS) {
            this.part(`[data-route-summary="${group}"]`).textContent = groupSummary(
                group,
                draft,
                choices,
                selected,
            );
        }
        this.part('[data-route-line]').textContent = requestSummary(draft, choices, selected);
    }

    /**
     * Shows the draft in the switches, fields and buttons.
     *
     * @param {boolean} timeless whether only the maximum profit can be chosen
     */
    renderControls(timeless) {
        const { draft, choices } = this;
        const read = (/** @type {string | undefined} */ path) => {
            const { holder, name } = at(draft, path ?? '');
            return holder[name];
        };
        for (const field of this.form.querySelectorAll('[data-route-flag]')) {
            const box = /** @type {HTMLInputElement} */ (field);
            box.checked = read(box.dataset.routeFlag);
        }
        for (const element of this.form.querySelectorAll('[data-route-number]')) {
            const field = /** @type {HTMLInputElement} */ (element);
            const value = read(field.dataset.routeNumber);
            if (
                field === document.activeElement ||
                (this.wholeFields.includes(field) && field.validationMessage)
            )
                continue;
            field.value = value === null ? '' : String(value);
        }
        for (const element of this.form.querySelectorAll('[data-route-set]')) {
            const button = /** @type {HTMLButtonElement} */ (element);
            const { routeSet, value } = button.dataset;
            button.setAttribute('aria-pressed', String(String(read(routeSet)) === value));
            if (routeSet === 'objective') button.disabled = timeless && value !== 'MAX_PROFIT';
        }
        for (const element of this.form.querySelectorAll('[data-route-toggle]')) {
            const { routeToggle, value } = /** @type {HTMLElement} */ (element).dataset;
            element.setAttribute('aria-pressed', String(read(routeToggle).includes(value)));
        }
        for (const element of this.form.querySelectorAll('[data-route-connection]')) {
            const connection =
                choices.connections[Number(element.getAttribute('data-route-connection'))];
            element.setAttribute(
                'aria-pressed',
                String(
                    draft.avoided.connections.some((avoided) =>
                        sameConnection(avoided, /** @type {any} */ (connection)),
                    ),
                ),
            );
        }
    }

    /** Hears every control. */
    bind() {
        this.form.addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('button');
            if (button && this.press(button)) this.changed();
        });
        this.form.addEventListener('change', (event) => {
            const field = /** @type {HTMLInputElement | HTMLSelectElement} */ (event.target);
            if (this.take(field)) this.changed();
        });
    }

    /** Draws what a change of the member did and tells the page. */
    changed() {
        this.render();
        this.ports.onChange(this.draft, 'edit');
    }

    /**
     * Takes a pressed button into the draft.
     *
     * @param {HTMLButtonElement} button the button
     * @returns {boolean} whether it changed the draft
     */
    press(button) {
        const { draft } = this;
        const { routeSet, routeToggle, routeConnection, routeUnpick, value = '' } = button.dataset;
        const pressed = button.getAttribute('aria-pressed') === 'true';
        if (routeSet === 'objective') {
            chooseObjective(draft, /** @type {Objective} */ (value));
        } else if (routeSet) {
            this.cut.delete(routeSet);
            const { holder, name } = at(draft, routeSet);
            holder[name] = typeof holder[name] === 'number' ? Number(value) : value;
        } else if (routeToggle) {
            const { holder, name } = at(draft, routeToggle);
            keep(holder[name], value, !pressed);
        } else if (routeConnection) {
            this.toggleConnection(Number(routeConnection), pressed);
        } else if (routeUnpick) {
            this.picks.unpick(button, draft);
        } else if (button.dataset.routeDrives) {
            this.ships.drives.retry(button.dataset.routeDrives);
            return false;
        } else if (button.dataset.routeLoadouts) {
            this.ships.details.retry(button.dataset.routeLoadouts);
            return false;
        } else if (button.dataset.routeShipRemove !== undefined) {
            const tile = button.closest('[data-route-ship]');
            draft.ships.splice(Number(tile?.getAttribute('data-route-ship')), 1);
            this.ships.render(draft);
        } else return false;
        return true;
    }

    /**
     * Avoids a jump connection or takes that back.
     *
     * @param {number} index its position among the choices
     * @param {boolean} avoided whether it was avoided so far
     */
    toggleConnection(index, avoided) {
        const { gatewayOrbitId, otherGatewayOrbitId } = /** @type {any} */ (
            this.choices.connections[index]
        );
        const connection = { gatewayOrbitId, otherGatewayOrbitId };
        const { connections } = this.draft.avoided;
        this.draft.avoided.connections = avoided
            ? connections.filter((kept) => !sameConnection(kept, connection))
            : [...connections, connection];
    }

    /**
     * Takes a changed field into the draft.
     *
     * @param {HTMLInputElement | HTMLSelectElement} field the field
     * @returns {boolean} whether it changed the draft
     */
    take(field) {
        const { draft } = this;
        const { routeFlag, routeNumber, routePick, routeEnd, routeAdd } = field.dataset;
        if (routeFlag === 'roundTrip') {
            chooseRoundTrip(draft, /** @type {HTMLInputElement} */ (field).checked);
            this.picks.show(draft);
        } else if (routeFlag) {
            const { holder, name } = at(draft, routeFlag);
            holder[name] = /** @type {HTMLInputElement} */ (field).checked;
        } else if (routeNumber) {
            if (
                field instanceof HTMLInputElement &&
                this.wholeFields.includes(field) &&
                this.reportNumberError(field)
            ) {
                this.cut.delete(routeNumber);
                this.render();
                return false;
            }
            this.takeNumber(routeNumber, field);
        } else if (routePick) {
            this.picks.pick(/** @type {HTMLInputElement} */ (field), draft);
        } else if (routeEnd) {
            const name = routeEnd === 'start' ? 'startTerminalId' : 'endTerminalId';
            draft[name] = field.value || null;
        } else if (routeAdd) {
            if (!field.value) return false;
            const refusal = this.ships.add(draft, routeAdd === 'own' ? 'own' : 'type', field.value);
            /** @type {any} */ (field).krtCombobox?.setValue('');
            if (refusal) {
                showFrontendErrorToast(routeText(`ships.${refusal}`, this.choices.limits.ships));
                return false;
            }
            this.ships.render(draft);
        } else if (this.ships.change(field, draft)) {
            this.ships.render(draft);
        } else return false;
        return true;
    }

    /**
     * Takes a number, held inside the bounds of its field.
     *
     * @param {string} path its path in the draft
     * @param {HTMLInputElement | HTMLSelectElement} field the field
     */
    takeNumber(path, field) {
        const { holder, name } = at(this.draft, path);
        const text = field.value.trim();
        const { min = '', max = '' } = field instanceof HTMLInputElement ? field : {};
        const least = min === '' ? -Infinity : Number(min);
        const most = max === '' ? Infinity : Number(max);
        const empty = field.dataset.routeEmpty;
        holder[name] =
            text === '' || Number.isNaN(Number(text))
                ? empty === undefined
                    ? null
                    : Number(empty)
                : Math.min(Math.max(Number(text), least), most);
        field.value = holder[name] === null ? '' : String(holder[name]);
        this.cut.delete(path);
        if (Number(text) > most) this.cut.add(path);
    }

    /** @returns {boolean} whether a malformed whole number blocked the request and took focus */
    focusInvalidNumber() {
        return this.wholeFields.some((field) => this.reportNumberError(field, true));
    }

    /**
     * Keeps a malformed number visible without replacing the last valid draft value.
     *
     * @param {HTMLInputElement} field the whole number input
     * @param {boolean} [focus] whether to reveal the field for correction
     * @returns {boolean} whether the number blocks the request
     */
    reportNumberError(field, focus = false) {
        const error = /** @type {HTMLElement} */ (
            field.parentElement?.querySelector('.field-error')
        );
        error.hidden = !field.validationMessage;
        error.textContent = field.validationMessage;
        if (error.hidden) {
            field.removeAttribute('aria-invalid');
            return false;
        }
        field.setAttribute('aria-invalid', 'true');
        if (focus) {
            const group = field.closest('[data-route-group]');
            this.openGroup(/** @type {RouteGroup} */ (group?.getAttribute('data-route-group')));
            field.focus();
            field.scrollIntoView({ block: 'center' });
        }
        return true;
    }

    /** @returns {HTMLElement} the searchable input that chooses the start */
    startInput() {
        return this.part('.form-group:has([data-route-end="start"]) .krt-combobox__input');
    }

    /**
     * Opens the group of the start and says that building needs one (REQ-TRADE-068).
     *
     * @param {string} text what the field says
     */
    askForStart(text) {
        this.openGroup('route');
        const error = this.part('[data-route-start-error]');
        const field = this.startInput();
        error.textContent = text;
        error.hidden = false;
        field.setAttribute('aria-describedby', error.id);
        field.setAttribute('aria-invalid', 'true');
        field.focus();
        field.scrollIntoView({ block: 'center' });
    }

    /** Takes back that a start is missing, which every other state of the form does. */
    clearStartError() {
        const error = this.part('[data-route-start-error]');
        if (error.hidden) return;
        error.hidden = true;
        this.startInput().removeAttribute('aria-invalid');
        this.startInput().removeAttribute('aria-describedby');
    }

    /**
     * Opens a group and puts the focus on it.
     *
     * @param {RouteGroup} group the group
     */
    openGroup(group) {
        const details = /** @type {HTMLDetailsElement} */ (
            this.part(`[data-route-group="${group}"]`)
        );
        this.ports.reveal();
        details.open = true;
        details.querySelector('summary')?.focus();
    }
}
