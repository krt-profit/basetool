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
import { krtPageSections } from '/js/kernel/krt-page-sections.js';
import {
    bindPager,
    pagerLabels,
    reloadedBeyondEnd,
    renderPager,
} from '/js/catalogue/catalogue-pager.js';
import {
    bindLinkRowActions,
    bindTypedFilter,
    byId as $,
    changeLink as sendLinkChange,
    createLinkPicker,
    dictionaryLabels,
    filterValue,
    forgetRead,
    idOf,
    jsonReader,
    showCandidates,
    swapRow,
} from '/js/catalogue/catalogue-link-admin.js';

/** @typedef {ApiDto<'FactionLinkAdminDto'>} Faction */
/** @typedef {'SET' | 'CLEAR' | 'RELEASE'} LinkAction */

/** The page and proxy base path. */
const PAGE_URL = '/admin/factions';

/**
 * The faction reputations the list shows, by id, so a row can be re-rendered after a write.
 *
 * @type {Map<string, Faction>}
 */
const shownFactions = new Map();

let factionsPage = 0;

/** Reads one label of the page's dictionary. */
const t = dictionaryLabels(() => window.krtFactionsI18n, 'krtFactionsI18n');

/** Reads a JSON answer for one render target, or null after the load-error toast or a newer read. */
const readJson = jsonReader(() => t('loadError'));

/** The UEX faction picker of a faction reputation. */
const picker = createLinkPicker({
    modalId: 'factions-link-modal',
    subjectId: 'factions-link-faction',
    searchId: 'factions-link-search',
    candidatesId: 'factions-link-candidates',
    subject: (/** @type {Faction} */ f) => factionName(f),
    search: (/** @type {Faction} */ f) => f.name || '',
    loadCandidates,
    link: (/** @type {Faction} */ f, uexFactionId, btn) => changeLink(f, 'SET', uexFactionId, btn),
});

/**
 * The page's section seam: writes go through it, and a peer admin's change or an APPLY, announced in
 * the admin room's `factions` section, reloads the list on its current page.
 */
const sections = krtPageSections.create({
    topicClass: 'CATALOGUE_ADMIN',
    topic: 'catalogue-admin',
    sections: { factions: { container: '#factions-rows' } },
    receiver: {
        coalesceMs: 1500,
        refresh() {
            loadFactions(factionsPage);
        },
    },
});

/**
 * The name the list shows for a faction reputation: its English name, else its class name.
 *
 * @param {Faction} f the faction reputation
 * @returns {string} the name
 */
function factionName(f) {
    return f.name || f.className || '';
}

/**
 * Renders one faction reputation row with the actions its link state allows.
 *
 * @param {Faction} f the faction reputation
 * @returns {KrtHtml} the row markup
 */
function factionRow(f) {
    const retired = f.retired
        ? krtHtml` <span class="chip chip--warning">${t('retired')}</span>`
        : '';
    let lawful = krtHtml``;
    if (f.lawful === true) lawful = krtHtml`<span class="chip chip--success">${t('lawful')}</span>`;
    if (f.lawful === false)
        lawful = krtHtml`<span class="chip chip--danger">${t('unlawful')}</span>`;
    const uexFaction = f.uexFactionId
        ? krtHtml`<span class="cell-title">${f.uexFactionName || f.uexFactionId}</span>`
        : krtHtml`<span class="text-muted">${t('unlinked')}</span>`;
    const manual = f.manual ? krtHtml` <span class="chip chip--info">${t('manual')}</span>` : '';
    const clear = f.uexFactionId
        ? krtHtml` <button type="button" class="btn btn-quiet-danger btn-xs" data-link-action="CLEAR">${t(
              'actionClear',
          )}</button>`
        : '';
    const release = f.manual
        ? krtHtml` <button type="button" class="btn btn-ghost btn-xs" data-link-action="RELEASE">${t(
              'actionRelease',
          )}</button>`
        : '';
    return krtHtml`<tr data-testid="factions-row" data-faction-id="${idOf(f)}"><td><span class="cell-title">${factionName(
        f,
    )}</span><span class="cell-sub data-value--mono">${f.className || ''}</span>${retired}</td><td>${lawful}</td><td>${uexFaction}${manual}</td><td class="cell-actions"><button type="button" class="btn btn-ghost btn-xs" data-link-open>${t(
        'actionLink',
    )}</button>${clear}${release}</td></tr>`;
}

/**
 * Loads one page of the faction reputations with the current filters.
 *
 * @param {number} page the zero-based page
 */
function loadFactions(page) {
    const params = new URLSearchParams({ page: String(page) });
    const query = filterValue('factions-query');
    const unlinked = $('factions-unlinked');
    if (query) params.set('query', query);
    if (unlinked instanceof HTMLInputElement && unlinked.checked)
        params.set('unlinkedOnly', 'true');
    readJson(`${PAGE_URL}/entries?${params}`, 'factions-entries', $('factions-rows')).then(
        (/** @type {ApiPage<'FactionLinkAdminDto'> | null} */ result) => {
            if (!result) return;
            if (reloadedBeyondEnd(page, result, loadFactions)) return;
            factionsPage = page;
            const rows = result.content || [];
            shownFactions.clear();
            rows.forEach((f) => shownFactions.set(idOf(f), f));
            const body = $('factions-rows');
            const empty = $('factions-empty');
            if (empty) empty.hidden = rows.length > 0;
            if (body) krtHtml.set(body, rows.map(factionRow));
            renderPager($('factions-pager'), result, pagerLabels(t));
        },
    );
}

/**
 * Sends a link change as a compare-and-set on the link the row shows and swaps the row in place; a
 * link that changed meanwhile closes the picker and reloads the list.
 *
 * @param {Faction} f the faction reputation as shown
 * @param {LinkAction} action the change
 * @param {string | null} uexFactionId the UEX faction to link for SET
 * @param {Element | null} submitter the control that sent it
 * @returns {Promise<boolean>} whether the change was saved
 */
function changeLink(f, action, uexFactionId, submitter) {
    return sendLinkChange({
        sections,
        url: `${PAGE_URL}/${encodeURIComponent(idOf(f))}/uex-link`,
        payload: {
            action,
            uexFactionId,
            expectedUexFactionId: f.uexFactionId || null,
            expectedManual: f.manual === true,
        },
        action,
        submitter,
        t,
        reload() {
            picker.dismiss();
            loadFactions(factionsPage);
        },
        show(/** @type {Faction} */ updated) {
            shownFactions.set(idOf(updated), updated);
            const row = document.querySelector(
                `tr[data-faction-id="${CSS.escape(idOf(updated))}"]`,
            );
            if (row) swapRow(row, factionRow(updated));
        },
    });
}

/** Loads the UEX factions matching the picker's search as link candidates. */
function loadCandidates() {
    const query = filterValue('factions-link-search');
    const show = (/** @type {ApiDto<'UexFactionOptionDto'>[]} */ rows) =>
        showCandidates(
            'factions-link-candidates',
            'factions-link-empty',
            rows.map(
                (o) =>
                    krtHtml`<li data-testid="factions-link-candidate"><span class="cell-title">${
                        o.name || ''
                    }</span><button type="button" class="btn btn-ghost btn-xs" data-candidate-id="${
                        o.id
                    }">${t('pick')}</button></li>`,
            ),
        );
    if (!query) {
        forgetRead('factions-uex');
        show([]);
        return;
    }
    readJson(`${PAGE_URL}/uex-factions?${new URLSearchParams({ query })}`, 'factions-uex').then(
        (result) => {
            if (Array.isArray(result)) show(result);
        },
    );
}

/** Wires the filters, the pager, the row actions and the picker, then loads the list. */
function initFactions() {
    const form = $('factions-filter');
    if (form) form.addEventListener('submit', (e) => e.preventDefault());
    bindTypedFilter('factions-query', () => loadFactions(0));
    const unlinked = $('factions-unlinked');
    if (unlinked) unlinked.addEventListener('change', () => loadFactions(0));
    bindPager($('factions-pager'), loadFactions);
    bindLinkRowActions({
        rowsId: 'factions-rows',
        rowSelector: 'tr[data-faction-id]',
        find: (row) => shownFactions.get(row.dataset.factionId || ''),
        open: picker.open,
        change: (f, action, btn) => changeLink(f, action, null, btn),
    });
    loadFactions(0);
}

if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', initFactions);
} else {
    initFactions();
}
