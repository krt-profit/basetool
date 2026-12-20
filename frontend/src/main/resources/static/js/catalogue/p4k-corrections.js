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
import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';
import {
    bindPager,
    pagerLabels,
    reloadedBeyondEnd,
    renderPager,
} from '/js/catalogue/catalogue-pager.js';
import { byId as $, dictionaryLabels, jsonReader } from '/js/catalogue/catalogue-link-admin.js';
import { formatTimestamp } from '/js/catalogue/catalogue-time.js';
import { CORRECTIONS_PAGE } from '/js/catalogue/p4k-corrections-link.js';
import { P4K_KINDS, UNCORRECTABLE_KIND } from '/js/catalogue/p4k-kinds.js';
import { createScmdbPanel } from '/js/catalogue/p4k-scmdb.js';

/** @typedef {ApiDto<'P4kCorrectionDto'>} P4kCorrection */

/**
 * The address and value a create form opens with.
 *
 * @typedef {object} CorrectionPrefill
 * @property {string | null} [kind] the record's kind
 * @property {string | null} [recordGuid] the record's GUID
 * @property {string | null} [fieldPath] the field path
 * @property {string | null} [listIndex] the list index as typed
 * @property {string | null} [correctedValue] the corrected value as JSON
 */

/** The list's section key in the admin catalogue room. */
const CORRECTIONS_SECTION = 'corrections';

/** The kinds a correction can address (REQ-P4K-091). */
const CORRECTABLE_KINDS = P4K_KINDS.filter((kind) => kind !== UNCORRECTABLE_KIND);

/** A record GUID as the backend parses it. */
const GUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** The filter fields beside the state and the query parameter each one sets. */
const FILTER_FIELDS = /** @type {Array<[string, string]>} */ ([
    ['krt-p4k-corrections-source', 'source'],
    ['krt-p4k-corrections-kind', 'kind'],
    ['krt-p4k-corrections-guid', 'recordGuid'],
    ['krt-p4k-corrections-path', 'fieldPath'],
]);

/** The form fields that address a correction; a change keeps them. */
const ADDRESS_FIELDS = [
    'krt-p4k-correction-kind',
    'krt-p4k-correction-guid',
    'krt-p4k-correction-path',
    'krt-p4k-correction-index',
];

/** Reads one label of the page's dictionary. */
const t = dictionaryLabels(() => window.krtP4kCorrectionsI18n, 'krtP4kCorrectionsI18n');

/** Reads a JSON answer for one render target, or null after the error toast or a newer read. */
const readCorrections = jsonReader(() => t('error'));

/** @type {Map<string, P4kCorrection>} */
const shown = new Map();
let listPage = 0;
/** The correction the form changes; null while it creates one. @type {P4kCorrection | null} */
let editing = null;
/** The correction the lift form names. @type {P4kCorrection | null} */
let lifting = null;

/**
 * Builds a proxy URL of the page.
 *
 * @param {string} path the path below the page, starting with a slash
 * @returns {string} the URL
 */
function pageUrl(path) {
    const base = (window.krtP4kCorrectionsEndpoints || {}).page || CORRECTIONS_PAGE;
    return base + path;
}

/**
 * The page's room in the admin catalogue live sync (REQ-FE-015): a peer's correction write, an
 * scmdb read, disable or enable and an APPLY announce `corrections`, which reloads the list on its
 * page; the scmdb writes and an APPLY announce `scmdb` as well, which reloads the scmdb panel.
 */
const sections = krtPageSections.create({
    topicClass: 'CATALOGUE_ADMIN',
    topic: 'catalogue-admin',
    sections: {
        corrections: { container: '#krt-p4k-corrections' },
        scmdb: { container: '#krt-p4k-scmdb' },
    },
    receiver: {
        coalesceMs: 1500,
        refresh(/** @type {string[]} */ keys) {
            if (keys.includes(CORRECTIONS_SECTION)) loadList(listPage);
            if (keys.includes('scmdb')) scmdbPanel.refresh();
        },
    },
});

const scmdbPanel = createScmdbPanel({
    pageUrl,
    readJson: readCorrections,
    t,
    sections,
    onChanged: () => loadList(listPage),
});

/**
 * Reads the trimmed value of an input, select or text area.
 *
 * @param {string} id the element id
 * @returns {string} the value, empty for a missing element
 */
function valueOf(id) {
    const el = $(id);
    return el instanceof HTMLInputElement ||
        el instanceof HTMLSelectElement ||
        el instanceof HTMLTextAreaElement
        ? el.value.trim()
        : '';
}

/**
 * Writes a value into an input, select or text area.
 *
 * @param {string} id the element id
 * @param {string | null | undefined} value the value; empty for null
 */
function setValue(id, value) {
    const el = $(id);
    if (
        el instanceof HTMLInputElement ||
        el instanceof HTMLSelectElement ||
        el instanceof HTMLTextAreaElement
    ) {
        el.value = value ?? '';
    }
}

/**
 * Builds the list query from the filters, or refuses a GUID filter the backend cannot parse.
 *
 * @returns {URLSearchParams | null} the query, or null after marking the GUID filter invalid
 */
function filterParams() {
    const guid = $('krt-p4k-corrections-guid');
    if (guid instanceof HTMLInputElement) {
        const invalid = guid.value.trim() !== '' && !GUID_PATTERN.test(guid.value.trim());
        guid.setCustomValidity(invalid ? t('guidInvalid') : '');
        if (invalid) {
            guid.reportValidity();
            return null;
        }
    }
    const params = new URLSearchParams({
        lifted: valueOf('krt-p4k-corrections-lifted') || 'false',
    });
    FILTER_FIELDS.forEach(([id, name]) => {
        const value = valueOf(id);
        if (value) params.set(name, value);
    });
    return params;
}

/**
 * Sets the filters to an address and the live or lifted state.
 *
 * @param {{ lifted?: boolean, kind?: string | null, recordGuid?: string | null, fieldPath?: string | null }} filters
 *     the filters; an absent one is cleared
 */
function setFilters({ lifted = false, kind, recordGuid, fieldPath }) {
    setValue('krt-p4k-corrections-lifted', String(lifted));
    setValue('krt-p4k-corrections-source', '');
    setValue('krt-p4k-corrections-kind', kind);
    setValue('krt-p4k-corrections-guid', recordGuid);
    setValue('krt-p4k-corrections-path', fieldPath);
}

/**
 * Loads one page of the corrections the filters match.
 *
 * @param {number} page the zero-based page
 */
function loadList(page) {
    const params = filterParams();
    if (!params) return;
    params.set('page', String(page));
    readCorrections(
        pageUrl(`/corrections?${params}`),
        'p4k-corrections',
        $('krt-p4k-corrections-rows'),
    ).then((/** @type {ApiPage<'P4kCorrectionDto'> | null} */ result) => {
        if (!result) return;
        if (reloadedBeyondEnd(page, result, loadList)) return;
        listPage = page;
        renderList(result.content || []);
        renderPager($('krt-p4k-corrections-pager'), result, pagerLabels(t));
    });
}

/**
 * The field of a correction as one line: its path and, for a list entry, its index.
 *
 * @param {P4kCorrection} correction the correction
 * @returns {string} the field
 */
function fieldOf(correction) {
    const index = correction.listIndex == null ? '' : `[${correction.listIndex}]`;
    return `${correction.fieldPath || ''}${index}`;
}

/**
 * The state chip of a correction: lifted, applied by a run, or waiting for the next APPLY.
 *
 * @param {P4kCorrection} correction the correction
 * @returns {KrtHtml} the chip
 */
function stateChip(correction) {
    if (correction.liftedAt) {
        return krtHtml`<span class="chip chip--muted">${t('stateLifted').replace(
            '{0}',
            formatTimestamp(correction.liftedAt),
        )}</span>`;
    }
    return correction.lastAppliedRunId
        ? krtHtml`<span class="chip chip--success">${t('stateApplied')}</span>`
        : krtHtml`<span class="chip chip--warning">${t('statePending')}</span>`;
}

/**
 * The actions of a row: a live curator's correction is changed or lifted, a live scmdb one is
 * overridden by a curator's correction of the same address; a lifted one has none.
 *
 * @param {P4kCorrection} correction the correction
 * @returns {KrtHtml | string} the buttons
 */
function actionsOf(correction) {
    if (correction.liftedAt) return '';
    if (correction.source === 'SCMDB') {
        return krtHtml`<button type="button" class="btn btn-ghost btn-xs" data-correction-override="${correction.id}">${t(
            'actionOverride',
        )}</button>`;
    }
    return krtHtml`<button type="button" class="btn btn-ghost btn-xs" data-correction-edit="${correction.id}" data-testid="p4k-correction-edit">${t(
        'actionEdit',
    )}</button> <button type="button" class="btn btn-quiet-danger btn-xs" data-correction-lift="${correction.id}" data-testid="p4k-correction-lift">${t(
        'actionLift',
    )}</button>`;
}

/**
 * One row of the list.
 *
 * @param {P4kCorrection} correction the correction
 * @returns {KrtHtml} the row
 */
function rowOf(correction) {
    const raw =
        correction.rawValue == null
            ? ''
            : krtHtml`<span class="cell-sub data-value--mono">${t('raw').replace(
                  '{0}',
                  correction.rawValue,
              )}</span>`;
    const reason =
        correction.source === 'SCMDB'
            ? krtHtml`<span class="cell-title">${correction.reasonEn || ''}</span>`
            : krtHtml`<span class="cell-title">${correction.reasonDe || ''}</span><span class="cell-sub">${
                  correction.reasonEn || ''
              }</span>`;
    return krtHtml`<tr data-testid="p4k-correction-row" data-correction-id="${correction.id}"><td><span class="cell-title data-value--mono">${
        correction.recordGuid || ''
    }</span><span class="cell-sub">${t(`kind.${correction.kind}`)}</span></td><td class="data-value--mono">${fieldOf(
        correction,
    )}</td><td><span class="data-value--mono">${correction.correctedValue || ''}</span>${raw}</td><td><span class="chip chip--data">${t(
        `source.${correction.source}`,
    )}</span></td><td>${reason}</td><td>${stateChip(correction)}</td><td class="cell-actions">${actionsOf(
        correction,
    )}</td></tr>`;
}

/**
 * Shows the corrections of a page, and closes a form whose correction is no longer shown.
 *
 * @param {P4kCorrection[]} corrections the corrections
 */
function renderList(corrections) {
    shown.clear();
    corrections.forEach((c) => shown.set(c.id || '', c));
    const empty = $('krt-p4k-corrections-empty');
    if (empty) empty.hidden = corrections.length > 0;
    krtHtml.set($('krt-p4k-corrections-rows'), corrections.map(rowOf));
    if (editing && !shown.has(editing.id || '')) closeForm();
    if (lifting && !shown.has(lifting.id || '')) closeLift();
}

/**
 * Re-reads one correction after a conflict and swaps its row in place; a form open on it shows its
 * current state, or closes once it is lifted.
 *
 * @param {string} id the correction
 */
function refreshRow(id) {
    readCorrections(pageUrl(`/corrections/${encodeURIComponent(id)}`), `p4k-correction-${id}`).then(
        (/** @type {P4kCorrection | null} */ correction) => {
            if (!correction) return;
            shown.set(id, correction);
            const row = document.querySelector(`tr[data-correction-id="${CSS.escape(id)}"]`);
            if (row) {
                const holder = document.createElement('tbody');
                krtHtml.set(holder, rowOf(correction));
                if (holder.firstElementChild) row.replaceWith(holder.firstElementChild);
            }
            if (editing && editing.id === id) {
                if (correction.liftedAt) closeForm();
                else openEdit(correction);
            }
            if (lifting && lifting.id === id && correction.liftedAt) closeLift();
            if (lifting && lifting.id === id) lifting = correction;
        },
    );
}

/**
 * Sends one write of the list. A success tells the room; a conflict shows the problem's text and
 * swaps the correction's row, or reloads the list for a create.
 *
 * @param {KrtWriteOpts} opts the method, URL, payload and submitter
 * @param {string | null} id the correction written, or null for a create
 * @returns {Promise<KrtWriteResult>} the outcome
 */
function send(opts, id) {
    return sections
        .write(
            Object.assign({}, opts, {
                sectionKey: CORRECTIONS_SECTION,
                toast: false,
                errorMessage: t('toastWriteError'),
                onConflict(/** @type {any} */ body) {
                    showFrontendErrorToast((body && body.detail) || t('toastConflict'));
                    if (id) refreshRow(id);
                    else loadList(listPage);
                    return true;
                },
            }),
        )
        .then((result) => {
            if (result.ok) sections.notify(CORRECTIONS_SECTION);
            return result;
        });
}

/**
 * Enables or disables the address fields; a change keeps a correction's address.
 *
 * @param {boolean} enabled whether the address can be typed
 */
function setAddressEditable(enabled) {
    ADDRESS_FIELDS.forEach((id) => {
        const el = $(id);
        if (el instanceof HTMLInputElement || el instanceof HTMLSelectElement) {
            el.disabled = !enabled;
        }
    });
}

/**
 * Shows the form with a title and focuses its first empty field.
 *
 * @param {string} title the form title
 */
function showForm(title) {
    const form = $('krt-p4k-correction-form');
    const heading = $('krt-p4k-correction-form-title');
    if (!(form instanceof HTMLFormElement)) return;
    if (heading) heading.textContent = title;
    form.hidden = false;
    const first = Array.from(form.querySelectorAll('input, select, textarea')).find(
        (el) =>
            (el instanceof HTMLInputElement ||
                el instanceof HTMLSelectElement ||
                el instanceof HTMLTextAreaElement) &&
            !el.disabled &&
            el.value.trim() === '',
    );
    if (first instanceof HTMLElement) first.focus();
}

/**
 * Opens the form for a new correction.
 *
 * @param {CorrectionPrefill} [prefill] the address and value it starts with
 */
function openCreate(prefill = {}) {
    const form = $('krt-p4k-correction-form');
    if (!(form instanceof HTMLFormElement)) return;
    closeLift();
    editing = null;
    form.reset();
    setAddressEditable(true);
    setValue('krt-p4k-correction-kind', prefill.kind || CORRECTABLE_KINDS[0]);
    setValue('krt-p4k-correction-guid', prefill.recordGuid);
    setValue('krt-p4k-correction-path', prefill.fieldPath);
    setValue('krt-p4k-correction-index', prefill.listIndex);
    setValue('krt-p4k-correction-value', prefill.correctedValue);
    const raw = $('krt-p4k-correction-raw');
    if (raw) raw.hidden = true;
    showForm(t('formCreateTitle'));
}

/**
 * Opens the form on a live curator's correction.
 *
 * @param {P4kCorrection} correction the correction
 */
function openEdit(correction) {
    const form = $('krt-p4k-correction-form');
    if (!(form instanceof HTMLFormElement)) return;
    closeLift();
    editing = correction;
    form.reset();
    setValue('krt-p4k-correction-kind', correction.kind);
    setValue('krt-p4k-correction-guid', correction.recordGuid);
    setValue('krt-p4k-correction-path', correction.fieldPath);
    setValue(
        'krt-p4k-correction-index',
        correction.listIndex == null ? '' : String(correction.listIndex),
    );
    setValue('krt-p4k-correction-value', correction.correctedValue);
    setValue('krt-p4k-correction-reason-de', correction.reasonDe);
    setValue('krt-p4k-correction-reason-en', correction.reasonEn);
    setValue('krt-p4k-correction-evidence', correction.evidenceUrl);
    setAddressEditable(false);
    const raw = $('krt-p4k-correction-raw');
    if (raw) {
        raw.hidden = correction.rawValue == null;
        raw.textContent =
            correction.rawValue == null ? '' : t('raw').replace('{0}', correction.rawValue);
    }
    showForm(t('formEditTitle'));
}

/** Closes the form without a write. */
function closeForm() {
    editing = null;
    const form = $('krt-p4k-correction-form');
    if (!(form instanceof HTMLFormElement)) return;
    form.reset();
    form.hidden = true;
}

/**
 * Reads the form's fields, or refuses a form with an empty required field.
 *
 * @returns {{ correctedValue: string, reasonDe: string, reasonEn: string, evidenceUrl: string | null } | null}
 *     the value, reasons and evidence; null after the toast
 */
function readForm() {
    const correctedValue = valueOf('krt-p4k-correction-value');
    const reasonDe = valueOf('krt-p4k-correction-reason-de');
    const reasonEn = valueOf('krt-p4k-correction-reason-en');
    const address =
        editing ||
        (valueOf('krt-p4k-correction-kind') &&
            valueOf('krt-p4k-correction-guid') &&
            valueOf('krt-p4k-correction-path'));
    if (!address || !correctedValue || !reasonDe || !reasonEn) {
        showFrontendErrorToast(t('formRequired'));
        return null;
    }
    return {
        correctedValue,
        reasonDe,
        reasonEn,
        evidenceUrl: valueOf('krt-p4k-correction-evidence') || null,
    };
}

/**
 * Creates or changes the correction the form shows.
 *
 * @param {Event} e the submit
 */
function onFormSubmit(e) {
    e.preventDefault();
    const fields = readForm();
    if (!fields) return;
    const submitter = $('krt-p4k-correction-save');
    const changing = editing;
    if (changing) {
        send(
            {
                method: 'PUT',
                url: pageUrl(`/corrections/${encodeURIComponent(changing.id || '')}`),
                payload: Object.assign({ version: changing.version }, fields),
                submitter,
            },
            changing.id || null,
        ).then((result) => {
            if (!result.ok) return;
            showFrontendSuccessToast(t('toastChanged'));
            closeForm();
            loadList(listPage);
        });
        return;
    }
    const index = valueOf('krt-p4k-correction-index');
    send(
        {
            method: 'POST',
            url: pageUrl('/corrections'),
            payload: Object.assign(
                {
                    kind: valueOf('krt-p4k-correction-kind'),
                    recordGuid: valueOf('krt-p4k-correction-guid'),
                    fieldPath: valueOf('krt-p4k-correction-path'),
                    listIndex: index === '' ? null : Number(index),
                },
                fields,
            ),
            submitter,
        },
        null,
    ).then((result) => {
        if (!result.ok) return;
        showFrontendSuccessToast(t('toastCreated'));
        closeForm();
        loadList(0);
    });
}

/**
 * Opens the lift confirmation for a live curator's correction.
 *
 * @param {P4kCorrection} correction the correction
 */
function openLift(correction) {
    const form = $('krt-p4k-correction-lift');
    if (!(form instanceof HTMLFormElement)) return;
    closeForm();
    lifting = correction;
    const address = $('krt-p4k-correction-lift-address');
    if (address) address.textContent = `${correction.recordGuid || ''} · ${fieldOf(correction)}`;
    form.hidden = false;
    const confirm = $('krt-p4k-correction-lift-confirm');
    if (confirm) confirm.focus();
}

/** Closes the lift confirmation without a write. */
function closeLift() {
    lifting = null;
    const form = $('krt-p4k-correction-lift');
    if (form instanceof HTMLFormElement) form.hidden = true;
}

/**
 * Lifts the correction the confirmation names.
 *
 * @param {Event} e the submit
 */
function onLiftSubmit(e) {
    e.preventDefault();
    const correction = lifting;
    if (!correction) return;
    send(
        {
            method: 'DELETE',
            url: pageUrl(
                `/corrections/${encodeURIComponent(correction.id || '')}?version=${correction.version}`,
            ),
            submitter: $('krt-p4k-correction-lift-confirm'),
        },
        correction.id || null,
    ).then((result) => {
        if (!result.ok) return;
        showFrontendSuccessToast(t('toastLifted'));
        closeLift();
        loadList(listPage);
    });
}

/**
 * Handles a click on a row action.
 *
 * @param {Event} e the click
 */
function onRowClick(e) {
    const target = /** @type {Element | null} */ (e.target);
    const button = target && target.closest ? target.closest('button') : null;
    if (!(button instanceof HTMLButtonElement)) return;
    const { correctionEdit, correctionLift, correctionOverride } = button.dataset;
    const correction = shown.get(correctionEdit || correctionLift || correctionOverride || '');
    if (!correction) return;
    if (correctionEdit) openEdit(correction);
    else if (correctionLift) openLift(correction);
    else
        openCreate({
            kind: correction.kind,
            recordGuid: correction.recordGuid,
            fieldPath: correction.fieldPath,
            listIndex: correction.listIndex == null ? null : String(correction.listIndex),
            correctedValue: correction.correctedValue,
        });
}

/**
 * Opens what the page's query names: a correction by its id, filtered to its address and opened
 * for a change while it is a live curator's; or a record, filtered to it and, with `create`, a new
 * correction of it.
 */
function openFromQuery() {
    const query = new URLSearchParams(window.location.search);
    const id = query.get('correction');
    if (id) {
        readCorrections(
            pageUrl(`/corrections/${encodeURIComponent(id)}`),
            'p4k-correction-open',
        ).then((/** @type {P4kCorrection | null} */ correction) => {
            if (correction) {
                setFilters({
                    lifted: Boolean(correction.liftedAt),
                    kind: correction.kind,
                    recordGuid: correction.recordGuid,
                    fieldPath: correction.fieldPath,
                });
                if (!correction.liftedAt && correction.source === 'CURATOR') {
                    openEdit(correction);
                }
            }
            loadList(0);
        });
        return;
    }
    const kind = query.get('kind');
    const recordGuid = query.get('guid');
    const fieldPath = query.get('path');
    if (kind || recordGuid) {
        setFilters({ kind, recordGuid, fieldPath });
        if (query.has('create')) {
            openCreate({ kind, recordGuid, fieldPath, listIndex: query.get('index') });
        }
    }
    loadList(0);
}

function init() {
    const filterKind = $('krt-p4k-corrections-kind');
    const formKind = $('krt-p4k-correction-kind');
    CORRECTABLE_KINDS.forEach((kind) => {
        if (filterKind instanceof HTMLSelectElement)
            filterKind.add(new Option(t(`kind.${kind}`), kind));
        if (formKind instanceof HTMLSelectElement)
            formKind.add(new Option(t(`kind.${kind}`), kind));
    });
    const filter = $('krt-p4k-corrections-filter');
    if (filter instanceof HTMLFormElement) {
        filter.addEventListener('change', () => loadList(0));
        filter.addEventListener('submit', (e) => {
            e.preventDefault();
            loadList(0);
        });
        filter.addEventListener('reset', () => queueMicrotask(() => loadList(0)));
    }
    const create = $('krt-p4k-corrections-new');
    if (create) create.addEventListener('click', () => openCreate());
    const rows = $('krt-p4k-corrections-rows');
    if (rows) rows.addEventListener('click', onRowClick);
    const form = $('krt-p4k-correction-form');
    if (form) form.addEventListener('submit', onFormSubmit);
    const cancel = $('krt-p4k-correction-cancel');
    if (cancel) cancel.addEventListener('click', closeForm);
    const lift = $('krt-p4k-correction-lift');
    if (lift) lift.addEventListener('submit', onLiftSubmit);
    const liftCancel = $('krt-p4k-correction-lift-cancel');
    if (liftCancel) liftCancel.addEventListener('click', closeLift);
    bindPager($('krt-p4k-corrections-pager'), loadList);
    scmdbPanel.init();
    openFromQuery();
}

if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
} else {
    init();
}
