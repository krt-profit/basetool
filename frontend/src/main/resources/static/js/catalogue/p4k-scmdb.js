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

import { krtHtml } from '/js/kernel/krt-html.js';
import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';
import { byId as $ } from '/js/catalogue/catalogue-link-admin.js';
import { formatTimestamp } from '/js/catalogue/catalogue-time.js';

/** @typedef {ApiDto<'ScmdbStateDto'>} ScmdbState */
/** @typedef {ApiDto<'P4kCorrectionDto'>} ScmdbCorrection */
/** @typedef {ApiDto<'ScmdbDisableDto'>} ScmdbDisable */
/** @typedef {'blueprintRecords' | 'blueprintPools' | 'entities' | 'contracts'} ScmdbCount */

/**
 * The page's collaborators the scmdb panel shares.
 *
 * @typedef {object} ScmdbPanelConfig
 * @property {(path: string) => string} pageUrl builds a proxy URL of the page
 * @property {(url: string, key: string, busy?: Element | null) => Promise<any>} readJson reads one
 *     render target's JSON answer, or null after the error toast or a newer read
 * @property {(key: string) => string} t reads one label of the page's dictionary
 * @property {KrtPageSections} sections the page's room in the admin catalogue live sync
 * @property {() => void} onChanged runs after a read, disable or enable succeeded, since each can
 *     make or lift scmdb corrections
 */

/** The panel's section key in the admin catalogue room. */
const SCMDB_SECTION = 'scmdb';

/** The chip tone of each read outcome (REQ-P4K-097). */
const SCMDB_OUTCOME_TONES = /** @type {Record<string, string>} */ ({
    READ: 'chip--success',
    UNCHANGED: 'chip--muted',
    NO_FILE_FOR_BUILD: 'chip--warning',
    FAILED: 'chip--danger',
});

/** The count cells of the applied set and the state field each one shows. */
const SCMDB_COUNT_CELLS = /** @type {Array<[string, ScmdbCount]>} */ ([
    ['krt-p4k-scmdb-blueprint-records', 'blueprintRecords'],
    ['krt-p4k-scmdb-blueprint-pools', 'blueprintPools'],
    ['krt-p4k-scmdb-entities', 'entities'],
    ['krt-p4k-scmdb-contracts', 'contracts'],
]);

/**
 * Builds the scmdb panel of the P4K corrections page (REQ-P4K-097, REQ-P4K-099): the applied set and
 * the last read, the live scmdb corrections with their inline disable, and the disabled addresses
 * with their enable. Every write re-renders the panel in place and tells the room.
 *
 * @param {ScmdbPanelConfig} config the page's collaborators
 * @returns {{ init: () => void, refresh: () => void }} wires and loads the panel; re-reads it
 */
export function createScmdbPanel({ pageUrl, readJson, t, sections, onChanged }) {
    /** @type {Map<string, ScmdbCorrection>} */
    const shownCorrections = new Map();
    /** @type {Map<string, ScmdbDisable>} */
    const shownDisables = new Map();
    /** @type {ScmdbCorrection | null} */
    let disabling = null;

    /**
     * Writes a text into the element of an id, when the page has it.
     *
     * @param {string} id the element id
     * @param {string} text the text
     */
    function setText(id, text) {
        const el = $(id);
        if (el) el.textContent = text;
    }

    /**
     * The record cell of a correction or a disable: its GUID and its kind.
     *
     * @param {string | undefined} guid the record's GUID
     * @param {string | undefined} kind the record's kind
     * @returns {KrtHtml} the cell content
     */
    function recordCell(guid, kind) {
        return krtHtml`<span class="cell-title data-value--mono">${guid || ''}</span><span class="cell-sub">${
            kind ? t(`kind.${kind}`) : ''
        }</span>`;
    }

    /**
     * The address of a correction as one line: record GUID and field path.
     *
     * @param {ScmdbCorrection} correction the correction
     * @returns {string} the address
     */
    function addressOf(correction) {
        return `${correction.recordGuid || ''} · ${correction.fieldPath || ''}`;
    }

    /**
     * Shows the applied set and its counts.
     *
     * @param {ScmdbState} state the state
     */
    function renderSet(state) {
        setText('krt-p4k-scmdb-set', state.setVersion || t('scmdbNone'));
        setText('krt-p4k-scmdb-set-read-at', formatTimestamp(state.setReadAt) || t('scmdbNone'));
        SCMDB_COUNT_CELLS.forEach(([id, field]) => setText(id, String(state[field] ?? 0)));
    }

    /**
     * Shows how and when the last read ended, and when one last succeeded.
     *
     * @param {ScmdbState} state the state
     */
    function renderLastRead(state) {
        const cell = $('krt-p4k-scmdb-last-read');
        if (!cell) return;
        if (!state.lastOutcome) {
            krtHtml.set(cell, t('scmdbNone'));
            return;
        }
        const success = state.lastSuccessAt
            ? krtHtml`<span class="kv-sub">${t('scmdbLastSuccess').replace(
                  '{0}',
                  formatTimestamp(state.lastSuccessAt),
              )}</span>`
            : '';
        krtHtml.set(
            cell,
            krtHtml`<span class="chip ${
                SCMDB_OUTCOME_TONES[state.lastOutcome] || 'chip--muted'
            }" data-testid="p4k-scmdb-outcome">${t(`scmdbOutcome.${state.lastOutcome}`)}</span> ${formatTimestamp(
                state.lastAttemptAt,
            )}${success}`,
        );
    }

    /**
     * Warns while scmdb has no list for the imported build and an older list stays in force.
     *
     * @param {ScmdbState} state the state
     */
    function renderMismatch(state) {
        const banner = $('krt-p4k-scmdb-mismatch');
        if (!banner) return;
        banner.hidden = !state.mismatchSince;
        if (!state.mismatchSince) {
            banner.textContent = '';
            return;
        }
        const build = state.buildChangeNumber == null ? '' : String(state.buildChangeNumber);
        banner.textContent = t('scmdbMismatch')
            .replace('{0}', build)
            .replace('{1}', formatTimestamp(state.mismatchSince))
            .replace('{2}', state.setVersion || t('scmdbNone'));
    }

    /**
     * Shows the live scmdb corrections, and closes the disable form when its correction is gone.
     *
     * @param {ScmdbCorrection[]} corrections the live scmdb corrections, oldest first
     */
    function renderCorrections(corrections) {
        shownCorrections.clear();
        corrections.forEach((c) => shownCorrections.set(c.id || '', c));
        const empty = $('krt-p4k-scmdb-corrections-empty');
        if (empty) empty.hidden = corrections.length > 0;
        krtHtml.set(
            $('krt-p4k-scmdb-corrections'),
            corrections.map(
                (c) =>
                    krtHtml`<tr data-testid="p4k-scmdb-correction"><td>${recordCell(
                        c.recordGuid,
                        c.kind,
                    )}</td><td class="data-value--mono">${c.fieldPath || ''}${
                        c.listIndex == null ? '' : `[${c.listIndex}]`
                    }</td><td class="data-value--mono">${c.correctedValue || ''}</td><td>${
                        c.reasonEn || ''
                    }</td><td class="cell-actions"><button type="button" class="btn btn-quiet-danger btn-xs" data-scmdb-disable="${
                        c.id
                    }">${t('scmdbDisable')}</button></td></tr>`,
            ),
        );
        if (disabling && !shownCorrections.has(disabling.id || '')) closeDisable();
    }

    /**
     * Shows the disabled scmdb addresses.
     *
     * @param {ScmdbDisable[]} disables the disables, oldest first
     */
    function renderDisables(disables) {
        shownDisables.clear();
        disables.forEach((d) => shownDisables.set(d.id || '', d));
        const empty = $('krt-p4k-scmdb-disables-empty');
        if (empty) empty.hidden = disables.length > 0;
        krtHtml.set(
            $('krt-p4k-scmdb-disables'),
            disables.map(
                (d) =>
                    krtHtml`<tr data-testid="p4k-scmdb-disable"><td>${recordCell(
                        d.recordGuid,
                        d.kind,
                    )}</td><td class="data-value--mono">${d.fieldPath || ''}</td><td class="data-value--mono">${
                        d.expectedValue || ''
                    }</td><td>${d.reason || ''}</td><td>${formatTimestamp(
                        d.disabledAt,
                    )}</td><td class="cell-actions"><button type="button" class="btn btn-success btn-xs" data-scmdb-enable="${
                        d.id
                    }">${t('scmdbEnable')}</button></td></tr>`,
            ),
        );
    }

    /**
     * Renders a state into the panel.
     *
     * @param {ScmdbState} state the state
     */
    function render(state) {
        renderSet(state);
        renderLastRead(state);
        renderMismatch(state);
        renderCorrections(state.corrections || []);
        renderDisables(state.disables || []);
    }

    /** Re-reads the panel's state and renders it in place. */
    function refresh() {
        const panel = $('krt-p4k-scmdb');
        if (!panel) return;
        readJson(pageUrl('/scmdb'), 'p4k-scmdb', panel).then(
            (/** @type {ScmdbState | null} */ state) => {
                if (state) render(state);
            },
        );
    }

    /**
     * Sends one panel write. A success tells the room; a refusal shows the problem's text and
     * re-reads the panel.
     *
     * @param {KrtWriteOpts} opts the method, URL, payload and submitter
     * @returns {Promise<KrtWriteResult>} the outcome
     */
    function send(opts) {
        return sections
            .write(
                Object.assign({}, opts, {
                    sectionKey: SCMDB_SECTION,
                    toast: false,
                    errorMessage: t('scmdbError'),
                    onConflict(/** @type {any} */ body) {
                        showFrontendErrorToast((body && body.detail) || t('scmdbConflict'));
                        return true;
                    },
                }),
            )
            .then((result) => {
                if (result.ok) {
                    sections.notify(SCMDB_SECTION);
                    onChanged();
                } else if (result.status > 0) {
                    refresh();
                }
                return result;
            });
    }

    /**
     * Reads scmdb's list now and shows the state the read left.
     *
     * @param {HTMLElement} button the read button
     */
    function readNow(button) {
        send({ method: 'POST', url: pageUrl('/scmdb/read'), submitter: button }).then((result) => {
            if (!result.ok) return;
            const state = /** @type {ScmdbState | null} */ (result.body);
            if (!state) {
                refresh();
                return;
            }
            render(state);
            const message = t('scmdbToastRead').replace(
                '{0}',
                t(`scmdbOutcome.${state.lastOutcome}`),
            );
            if (state.lastOutcome === 'FAILED') {
                showFrontendErrorToast(message);
            } else {
                showFrontendSuccessToast(message);
            }
        });
    }

    /**
     * Opens the inline disable form for a live scmdb correction.
     *
     * @param {ScmdbCorrection} correction the correction
     */
    function openDisable(correction) {
        const form = $('krt-p4k-scmdb-disable');
        const reason = $('krt-p4k-scmdb-disable-reason');
        if (!(form instanceof HTMLFormElement) || !(reason instanceof HTMLInputElement)) return;
        form.reset();
        disabling = correction;
        setText('krt-p4k-scmdb-disable-address', addressOf(correction));
        form.hidden = false;
        reason.focus();
    }

    /** Closes the inline disable form without a write. */
    function closeDisable() {
        disabling = null;
        const form = $('krt-p4k-scmdb-disable');
        if (!(form instanceof HTMLFormElement)) return;
        form.reset();
        form.hidden = true;
    }

    /**
     * Disables the address of the correction the form names with the reason typed.
     *
     * @param {Event} e the submit
     */
    function onDisableSubmit(e) {
        e.preventDefault();
        const correction = disabling;
        const input = $('krt-p4k-scmdb-disable-reason');
        if (!correction || !(input instanceof HTMLInputElement)) return;
        const reason = input.value.trim();
        if (!reason) {
            showFrontendErrorToast(t('scmdbReasonRequired'));
            input.focus();
            return;
        }
        send({
            method: 'POST',
            url: pageUrl('/scmdb/disables'),
            payload: { correctionId: correction.id, version: correction.version, reason },
            submitter: $('krt-p4k-scmdb-disable-confirm'),
        }).then((result) => {
            if (!result.ok) return;
            showFrontendSuccessToast(t('scmdbToastDisabled'));
            closeDisable();
            refresh();
        });
    }

    /**
     * Enables a disabled scmdb address again.
     *
     * @param {ScmdbDisable} disable the disable
     * @param {HTMLElement} button the row's enable button
     */
    function enable(disable, button) {
        send({
            method: 'DELETE',
            url: pageUrl(
                `/scmdb/disables/${encodeURIComponent(disable.id || '')}?version=${disable.version}`,
            ),
            submitter: button,
        }).then((result) => {
            if (!result.ok) return;
            showFrontendSuccessToast(t('scmdbToastEnabled'));
            refresh();
        });
    }

    /**
     * The button of a click that matches a selector.
     *
     * @param {Event} e the click
     * @param {string} selector the button selector
     * @returns {HTMLButtonElement | null} the button, or null for a click elsewhere
     */
    function clickedButton(e, selector) {
        const target = /** @type {Element | null} */ (e.target);
        const button = target && target.closest ? target.closest(selector) : null;
        return button instanceof HTMLButtonElement ? button : null;
    }

    /** Wires the read button, the row actions and the disable form, then loads the panel. */
    function init() {
        if (!$('krt-p4k-scmdb')) return;
        const read = $('krt-p4k-scmdb-read');
        if (read) read.addEventListener('click', () => readNow(read));
        const corrections = $('krt-p4k-scmdb-corrections');
        if (corrections) {
            corrections.addEventListener('click', (e) => {
                const button = clickedButton(e, 'button[data-scmdb-disable]');
                const correction =
                    button && shownCorrections.get(button.dataset.scmdbDisable || '');
                if (correction) openDisable(correction);
            });
        }
        const disables = $('krt-p4k-scmdb-disables');
        if (disables) {
            disables.addEventListener('click', (e) => {
                const button = clickedButton(e, 'button[data-scmdb-enable]');
                const disable = button && shownDisables.get(button.dataset.scmdbEnable || '');
                if (button && disable) enable(disable, button);
            });
        }
        const form = $('krt-p4k-scmdb-disable');
        if (form) form.addEventListener('submit', onDisableSubmit);
        const cancel = $('krt-p4k-scmdb-disable-cancel');
        if (cancel) cancel.addEventListener('click', closeDisable);
        refresh();
    }

    return { init, refresh };
}
