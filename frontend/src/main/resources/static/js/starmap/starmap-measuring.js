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

/**
 * Measuring on the starmap page (REQ-MAP-008): it starts, extends and ends a measurement from map, list
 * and details, supplies it to the map as a layer and renders it above the place list.
 */

import { krtFetch } from '/js/kernel/krt-fetch.js';
import { ROUTE_AVOIDANCES_KEY, readRouteAvoidances } from '/js/kernel/krt-route-avoidances.js';
import { MeasuringConditions } from '/js/starmap/starmap-measure-conditions.js';
import { isEnterable } from '/js/starmap/starmap-model.js';
import { Measurement } from '/js/starmap/starmap-measurement.js';
import { measureLayer } from '/js/starmap/starmap-measure-layer.js';
import { renderMeasurement, totalText } from '/js/starmap/starmap-measure-panel.js';
import { askMeasurement, readChain, storeChain } from '/js/starmap/starmap-measure-ports.js';
import { NewestPoint } from '/js/starmap/starmap-newest-point.js';
import { updateRegion } from '/js/starmap/starmap-region.js';
import { raiseSheet } from '/js/starmap/starmap-sheet.js';
import { mapText } from '/js/starmap/starmap-text.js';

/** @import { MapArea } from '/js/starmap/starmap-area.js' */
/** @import { MeasuringChoice } from '/js/starmap/starmap-choices.js' */
/** @import { ConditionFields } from '/js/starmap/starmap-measure-conditions.js' */
/** @import { LayerRegistry } from '/js/starmap/starmap-layers.js' */
/** @import { StarmapLoader } from '/js/starmap/starmap-loader.js' */
/** @import { StarmapModel } from '/js/starmap/starmap-model.js' */

/**
 * The elements of measuring.
 *
 * @typedef {object} MeasuringParts
 * @property {HTMLElement} page the starmap page
 * @property {HTMLElement} list the panel of the place list
 * @property {HTMLInputElement} search the search field of the list, which Escape empties first
 * @property {HTMLElement} toggle the button on the map that starts and ends a measurement
 * @property {HTMLElement} section the part of the panel that shows the measurement
 * @property {HTMLElement} body where the measurement is rendered
 * @property {Omit<ConditionFields, 'section'>} fields the fields of ship, drive and avoided places
 */

/**
 * What measuring works with.
 *
 * @typedef {object} MeasuringPage
 * @property {MapArea} map the map area
 * @property {StarmapModel} model the loaded objects
 * @property {StarmapLoader} loader loads them
 * @property {LayerRegistry} layers the layers of the map
 * @property {string} url where to ask for a measurement
 * @property {MeasuringChoice} choice what the member measures with
 * @property {() => void} save remembers it
 * @property {() => void} render renders the page
 * @property {() => void} onStart hears that the member starts a measurement
 * @property {() => void} onPoint hears that an object became a point, before the page is rendered
 */

/** The layer of a measurement; it lies above every other one. */
const LAYER = { id: 'measure', order: 100 };

/** Up to which width of the page only the points keep their names, in pixels. */
const NARROW = 768;

/** How long a second is, in milliseconds. */
const SECOND = 1_000;

/** Runs measuring on the page. */
export class Measuring {
    /**
     * @param {MeasuringParts} parts the elements
     * @param {MeasuringPage} page what it works with
     */
    constructor(parts, page) {
        this.parts = parts;
        this.page = page;
        /** What became of the last choice, in words. */
        this.hint = /** @type {string | null} */ (null);
        /** What a screen reader has not heard yet. */
        this.news = '';
        this.newest = new NewestPoint(parts.section);
        const { model, loader, layers, url, choice, save, render } = page;
        const storage = () => window.sessionStorage;
        this.conditions = new MeasuringConditions(
            { ...parts.fields, section: parts.section },
            {
                choice,
                save,
                readShips: () => krtFetch.getJson(`${url}/ships`),
                readDrives: (type) =>
                    krtFetch.getJson(`${url}/drives?${new URLSearchParams({ shipTypeId: type })}`),
                readAvoided: () => readRouteAvoidances(() => window.localStorage),
                onChange: () => this.measurement.renew(),
            },
        );
        this.measurement = new Measurement({
            ask: async (points) =>
                askMeasurement(url, { points, ...(await this.conditions.request()) }),
            reread: (systems) => loader.reread(systems),
            stateOf: (id) =>
                loader.overview === 'ready' ? (loader.systems.get(id) ?? 'gone') : loader.overview,
            find: (id) => model.objects.get(id),
            most: () => model.maxMeasuringPoints,
            store: (points) => storeChain(storage, points),
            later: (run, seconds) => {
                const timer = window.setTimeout(run, seconds * SECOND);
                return () => window.clearTimeout(timer);
            },
            onChange: render,
            onMeasured: () => this.sayTotal(),
        });
        layers.register({
            id: LAYER.id,
            name: mapText('measure'),
            order: LAYER.order,
            on: true,
            fixed: true,
            supply: () => measureLayer(this.measurement.view(), parts.page.clientWidth <= NARROW),
        });
        this.bind();
    }

    /** @returns {boolean} whether a measurement runs */
    get active() {
        return this.measurement.active;
    }

    /** Goes on with the measurement this browser tab holds. */
    resume() {
        const points = readChain(() => window.sessionStorage);
        if (points === null) return;
        this.follow();
        this.measurement.start(points);
    }

    /** Fits the chain to the limit and the map objects that were just read, and says what it lost. */
    compare() {
        if (this.measurement.shorten()) {
            this.hint = mapText('measure.cut', this.page.model.maxMeasuringPoints);
            this.news = this.hint;
        }
        this.measurement.compare();
    }

    /** Follows star systems that were replaced by newer ones: the old values no longer count. */
    follows() {
        if (!this.active) return;
        this.compare();
        this.measurement.renew();
    }

    /**
     * Starts a measurement. A place that was chosen is the first point.
     *
     * @param {string | null} [from] the first point, or null for none
     */
    start(from = null) {
        this.page.onStart();
        this.follow();
        this.page.map.deselect();
        this.measurement.start();
        if (from !== null) {
            this.pick(from);
            this.page.render();
        }
        raiseSheet(this.parts.list);
        this.page.map.say([mapText('measure.started'), this.takeNews()].filter(Boolean).join('. '));
    }

    /** Lets a choice on the map or in the list extend the measurement instead of opening details. */
    follow() {
        this.hint = null;
        this.conditions.load();
        this.page.map.navigator.pick = (id) => this.pick(id);
    }

    /** Ends the measurement; the focus goes to the button that starts one. */
    end() {
        const held = this.parts.section.contains(document.activeElement);
        this.page.map.navigator.pick = null;
        this.hint = null;
        this.measurement.end();
        if (held) this.parts.toggle.focus();
        this.page.map.say(mapText('measure.ended'));
    }

    /**
     * Appends a point and says what became of it.
     *
     * @param {string} id the map object
     */
    pick(id) {
        const { model } = this.page;
        const name = model.objects.get(id)?.name ?? '';
        const done = this.measurement.add(id);
        const about = done === 'full' ? model.maxMeasuringPoints : name;
        this.hint = done === 'added' ? null : mapText(`measure.${done}`, about);
        if (done === 'added') {
            this.newest.want();
            this.page.onPoint();
        }
        const letter = this.measurement.view().points.at(-1)?.letter ?? '';
        this.news = this.hint ?? `${letter}: ${name}`;
    }

    /** Says the total once every value is there, after what was not said yet. */
    sayTotal() {
        this.page.map.say([this.takeNews(), ...this.totalNews()].filter(Boolean).join(' '));
    }

    /**
     * Words the total for a screen reader.
     *
     * @returns {string[]} the total; empty while a value is due and without a section
     */
    totalNews() {
        const { total, state } = this.measurement.view();
        return total && state === 'rest' ? [mapText('measure.total', totalText(total))] : [];
    }

    /**
     * Takes a point out and says so, with the total when no value is due.
     *
     * @param {number} index its place in the chain
     * @param {string} name what it is called
     */
    takeOut(index, name) {
        this.hint = null;
        this.measurement.remove(index);
        this.page.map.say([mapText('measure.removed', name), ...this.totalNews()].join('. '));
    }

    /**
     * Hands out what a screen reader has not heard yet.
     *
     * @returns {string} the text, empty for nothing new
     */
    takeNews() {
        const { news } = this;
        this.news = '';
        return news;
    }

    /**
     * Describes the measurement in one line, for the grip of the sheet.
     *
     * @returns {string} its name, and the total when there is one
     */
    heading() {
        const { total } = this.measurement.view();
        return [mapText('measure'), ...(total ? [totalText(total)] : [])].join(' · ');
    }

    /** Renders the measurement and its button. */
    render() {
        const { section, body, toggle } = this.parts;
        toggle.setAttribute('aria-pressed', String(this.active));
        section.hidden = !this.active;
        if (!this.active) return;
        const { focus } = this.page.map.place;
        const level = focus === null ? undefined : this.page.model.objects.get(focus);
        const shown = level && isEnterable(level) ? level : null;
        const view = this.measurement.view();
        updateRegion(
            body,
            renderMeasurement(view, {
                hint: this.hint,
                body: shown,
                flight: this.conditions.timed ? this.conditions : null,
            }),
            { onShown: () => this.newest.show(view.state === 'asked') },
        );
    }

    /**
     * Does what a button of the measurement says.
     *
     * @param {string | undefined} what its `data-measure-do`
     */
    act(what) {
        const { map } = this.page;
        this.hint = null;
        if (what === 'end') this.end();
        else if (what === 'back') {
            this.measurement.takeBack();
            map.say([mapText('measure.taken'), ...this.totalNews()].join('. '));
        } else if (what === 'retry') this.retry();
        else if (what === 'body' && map.place.focus !== null) {
            this.pick(map.place.focus);
            this.page.render();
            map.say(this.takeNews());
        }
    }

    /** Tries again what failed: the star systems of the points, else the calculation. */
    retry() {
        const { loader } = this.page;
        const { points } = this.measurement;
        const lost = points
            .map(({ systemId }) => systemId)
            .filter((id) => loader.systems.get(id) === 'failed');
        if (loader.overview === 'failed') loader.start();
        else if (lost.length > 0) new Set(lost).forEach((id) => loader.retry(id));
        this.measurement.measure();
    }

    /** Binds the buttons, Escape and the avoided places another tab changes. */
    bind() {
        const { page, search, toggle, body } = this.parts;
        toggle.addEventListener('click', () => (this.active ? this.end() : this.start()));
        body.addEventListener('click', (event) => {
            const button = /** @type {Element} */ (event.target).closest('button');
            if (!button) return;
            const { measureDo, measurePoint, measureRemove } = button.dataset;
            const index = measurePoint ?? measureRemove;
            if (index === undefined) {
                this.act(measureDo);
                return;
            }
            // A lower limit can cut the chain while a button of its end is pressed.
            const point = this.measurement.points[Number(index)];
            if (!point) return;
            if (measurePoint !== undefined) this.page.map.look(point.id);
            else this.takeOut(Number(index), point.name);
        });
        window.addEventListener('storage', ({ key }) => {
            if (key === ROUTE_AVOIDANCES_KEY || key === null) this.conditions.avoidedElsewhere();
        });
        page.addEventListener('keydown', (event) => {
            if (event.key !== 'Escape' || event.defaultPrevented || !this.active) return;
            if (event.target === search && search.value !== '') return;
            event.preventDefault();
            this.end();
        });
    }
}
