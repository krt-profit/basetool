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

/** The dialog that reports what a member observed, one report per filled scale (REQ-TRADE-130). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { showFrontendSuccessToast } from '/js/kernel/toast.js';
import { openOwnDialog } from '/js/traderoute/own-dialog.js';
import { availabilityOf, bugsOf, dangerOf, STEPS } from '/js/traderoute/rating-objects.js';
import { stepName } from '/js/traderoute/rating-markup.js';
import { countedReport } from '/js/traderoute/route-outcomes.js';
import { countText, routeText } from '/js/traderoute/route-text.js';
import { routeFetch } from '/js/traderoute/route-write.js';

/** @import { RatingObject, TerminalChoice } from '/js/traderoute/rating-objects.js' */
/** @import { RouteFetch, RouteWriteOpts } from '/js/traderoute/route-write.js' */

/**
 * One question of the dialog.
 *
 * @typedef {object} RatingAsk
 * @property {string} title what is asked about
 * @property {RatingObject[]} objects what can be rated, all on one scale; the member picks one of
 *     several
 * @property {(object: RatingObject) => string} [nameOf] names an object to pick from
 */

/**
 * A report to send.
 *
 * @typedef {{ object: RatingObject, value: number }} StopReport
 */

/** The dialog that asks. */
const REPORT = 'rating-report-modal';

/**
 * Asks about everything a member can observe at a route stop: the danger of its place, the bugs of
 * its terminal and the availability of each planned commodity (REQ-TRADE-130).
 *
 * @param {ApiDto<'TradeRouteStop'>} stop the stop
 * @param {TerminalChoice | undefined} terminal its terminal, or undefined when it is not offered
 * @returns {RatingAsk[]} the questions
 */
export function asksOfStop({ terminalId = '', trades = [] }, terminal) {
    const place = terminal?.placeId;
    return [
        ...(place
            ? [
                  {
                      title: routeText('report.danger', terminal.placeName ?? terminal.name ?? ''),
                      objects: [dangerOf(place)],
                  },
              ]
            : []),
        { title: routeText('report.bugs'), objects: [bugsOf(terminalId)] },
        ...trades.map(({ commodityId = '', commodityName = '', side = 'PURCHASE' }) => ({
            title: `${commodityName} · ${routeText(`report.side.${side}`)}`,
            objects: [availabilityOf(terminalId, commodityId, side)],
        })),
    ];
}

/**
 * Sends reports one after the other and stops at the first refused one.
 *
 * @param {RouteFetch['write']} write sends a request
 * @param {StopReport[]} reports the reports
 * @param {HTMLButtonElement | false} submitter the button to lock meanwhile
 * @returns {Promise<number>} how many were stored
 */
export async function sendReports(write, reports, submitter) {
    for (const [index, payload] of reports.entries()) {
        const { ok } = await write({
            method: 'POST',
            url: '/api/proxy/trade-routes/ratings',
            payload,
            errorMessage: routeText('report.failed'),
            toast: false,
            submitter,
            reread: () => countedReport(payload),
        });
        if (!ok) return index;
    }
    return reports.length;
}

/** The questions of an open dialog with their answers. */
export class RatingAnswers {
    /** @param {RatingAsk[]} asks the questions */
    constructor(asks) {
        this.asks = asks;
        this.picked = asks.map(() => 0);
        this.values = /** @type {(number | null)[]} */ (asks.map(() => null));
    }

    /**
     * Answers a question, or takes the same answer back.
     *
     * @param {number} index the question
     * @param {number} value the answer
     */
    toggle(index, value) {
        this.values[index] = this.values[index] === value ? null : value;
    }

    /**
     * Picks what a question is about.
     *
     * @param {number} index the question
     * @param {number} object the position among its objects
     */
    pick(index, object) {
        this.picked[index] = object;
    }

    /** @returns {StopReport[]} a report per answered question */
    reports() {
        return this.asks.flatMap(({ objects }, index) => {
            const value = this.values[index];
            return value === null ? [] : [{ object: objects[this.picked[index]], value }];
        });
    }

    /**
     * Forgets the answers that were stored. One that was changed since it was sent stays.
     *
     * @param {StopReport[]} stored their reports
     */
    forget(stored) {
        this.asks.forEach(({ objects }, index) => {
            const isStored = stored.some(
                ({ object, value }) =>
                    object === objects[this.picked[index]] && value === this.values[index],
            );
            if (isStored) this.values[index] = null;
        });
    }
}

/**
 * Renders the questions of the dialog.
 *
 * @param {RatingAnswers} answers the questions with their answers
 * @returns {KrtHtml} a group of steps per question
 */
export function askMarkup({ asks, values, picked }) {
    return krtHtml`${asks.map(({ title, objects, nameOf }, index) => {
        const scale = objects[0].scale ?? 'BUGS';
        const numbered = scale !== 'AVAILABILITY';
        return krtHtml`<fieldset class="route-set rating-ask"><legend class="form-label">${title}</legend>${
            nameOf
                ? krtHtml`<select class="form-control" aria-label="${title}" data-rating-pick="${index}">${objects.map(
                      (object, position) =>
                          krtHtml`<option value="${position}"${
                              position === picked[index] ? krtHtml` selected` : ''
                          }>${nameOf(object)}</option>`,
                  )}</select>`
                : ''
        }<div class="krt-toggles">${STEPS[scale].map(
            (value) =>
                krtHtml`<button type="button" class="krt-toggle" aria-pressed="${values[index] === value}" data-rating-ask="${index}" data-rating-value="${value}">${
                    numbered ? `${value} · ${stepName(scale, value)}` : stepName(scale, value)
                }</button>`,
        )}</div></fieldset>`;
    })}`;
}

/**
 * Finds a part of the dialog.
 *
 * @template {HTMLElement} [T=HTMLElement]
 * @param {string} name its name
 * @returns {T} the part, which the page's template provides
 */
function reportPart(name) {
    return /** @type {T} */ (document.getElementById(`${REPORT}-${name}`));
}

/**
 * Asks what a member observed and sends one report per answer.
 *
 * @param {string} title the title of the dialog
 * @param {RatingAsk[]} asks the questions, each optional
 * @param {() => void} onSent hears that reports were stored
 */
export function openReportDialog(title, asks, onSent) {
    const answers = new RatingAnswers(asks);
    const list = reportPart('asks');
    const missing = reportPart('missing');
    const form = /** @type {HTMLFormElement} */ (reportPart('form'));
    reportPart('title').textContent = title;
    missing.hidden = true;
    krtHtml.set(list, askMarkup(answers));
    list.onclick = (event) => {
        const button = /** @type {Element} */ (event.target).closest('button');
        const { ratingAsk, ratingValue } = button?.dataset ?? {};
        if (ratingAsk === undefined) return;
        answers.toggle(Number(ratingAsk), Number(ratingValue));
        showAnswers(list, answers);
        missing.hidden = true;
    };
    list.onchange = (event) => {
        const select = /** @type {HTMLSelectElement} */ (event.target);
        answers.pick(Number(select.dataset.ratingPick), Number(select.value));
    };
    form.onsubmit = async (event) => {
        event.preventDefault();
        const reports = answers.reports();
        missing.hidden = reports.length > 0;
        if (reports.length === 0) return;
        const submitter = /** @type {HTMLButtonElement} */ (event.submitter);
        const write = (/** @type {RouteWriteOpts} */ options) =>
            routeFetch.write({ ...options, dialog });
        const sent = await sendReports(write, reports, submitter);
        if (sent > 0) onSent();
        if (sent < reports.length) {
            answers.forget(reports.slice(0, sent));
            if (dialog.isShown()) showAnswers(list, answers);
            return;
        }
        dialog.close();
        showFrontendSuccessToast(countText('report.done', sent));
    };
    const dialog = openOwnDialog(REPORT, { focus: list.querySelector('button, select') });
}

/**
 * Shows which steps are chosen.
 *
 * @param {HTMLElement} list the questions
 * @param {RatingAnswers} answers the answers
 */
function showAnswers(list, { values }) {
    for (const button of list.querySelectorAll('button')) {
        const { ratingAsk, ratingValue } = button.dataset;
        const pressed = values[Number(ratingAsk)] === Number(ratingValue);
        button.setAttribute('aria-pressed', String(pressed));
    }
}
