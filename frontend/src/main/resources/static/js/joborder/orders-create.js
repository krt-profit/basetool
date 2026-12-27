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

/* global materialIndex: writable, MSG_UNIT_SCU, MSG_UNIT_PIECE, MSG_MATERIAL_LABEL, MSG_AMOUNT_LABEL, MSG_MINQUALITY_LABEL, SCU_HINT_TEXT, MSG_SCMDB_SUCCESS, MSG_SCMDB_SOME_UNKNOWN, MSG_SCMDB_NO_MATCH, MSG_SCMDB_NOT_FOUND, ITEM_I18N, EDIT_ITEMS, MSG_MATERIAL_INVALID, MSG_ITEM_INVALID, MSG_CREATE_FAILED, MSG_UPDATE_FAILED */

import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';
import { krtScuInput } from '/js/kernel/scu-decimal-input.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { isLockHeld } from '/js/kernel/krt-conflict.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtEvents } from '/js/kernel/event-delegation.js';
import { krtHtml } from '/js/kernel/krt-html.js';
import { krtEnhanceComboboxes, krtSearchableSelect } from '/js/kernel/krt-searchable-select.js';
import { toGameItemOption } from '/js/kernel/krt-catalog-search.js';
import { localisedName } from '/js/kernel/krt-localised-name.js';
import { formatParts, separatorsFor } from '/js/kernel/krt-number-format.js';
import { krtNumberInput } from '/js/kernel/krt-number-input.js';
import { krtFocusNewRow } from '/js/kernel/krt-row-focus.js';
import { registerDraftAdapter } from '/js/kernel/krt-drafts.js';
import { rowCountAdapter } from '/js/kernel/krt-draft-rows.js';
import {
    itemLineDrafts,
    readItemLineDrafts,
    restoreItemLines,
} from '/js/joborder/order-item-drafts.js';

/** @typedef {ApiDto<'MaterialDto'> & {id: string}} OrderMaterial */
/** @typedef {ApiDto<'BlueprintReferenceDto'> & {id: string}} OrderBlueprint */
/**
 * The derivation preview of `/orders/item-derivation`, each sub-assembly with its picker label.
 *
 * @typedef {Omit<ApiDto<'ItemDerivationDto'>, 'subAssemblies'> & {subAssemblies?: (ApiDto<'SubAssemblySuggestionDto'> & {label?: string})[]}} ItemDerivationView
 */

/**
 * Prefill values of an item line, from the edit bootstrap or an adopted sub-assembly.
 *
 * @typedef {object} ItemLinePrefill
 * @property {string} [id] the stored line id
 * @property {number | string} [manufactured] the amount already produced
 * @property {string} [parentId] the client line id of the parent line
 * @property {string} [gameItemId] the ordered item
 * @property {string} [gameItemName] the ordered item's picker label
 * @property {number | string} [amount] the ordered amount
 * @property {string} [blueprintId] the stored blueprint
 * @property {Record<string, string>} [qualities] the stored quality code per material id
 */

/**
 * Builds the SCU hint bubble shown next to an SCU amount field.
 *
 * @returns {HTMLSpanElement} the hint element
 */
function buildScuHint() {
    const hint = document.createElement('span');
    hint.className = 'scu-hint';
    hint.hidden = true;
    hint.setAttribute('data-role', 'scu-hint');
    hint.setAttribute('tabindex', '0');
    hint.setAttribute('role', 'img');
    hint.setAttribute('aria-label', SCU_HINT_TEXT);
    const mark = document.createElement('span');
    mark.setAttribute('aria-hidden', 'true');
    mark.textContent = '?';
    const bubble = document.createElement('span');
    bubble.className = 'scu-hint__bubble';
    bubble.setAttribute('aria-hidden', 'true');
    bubble.textContent = SCU_HINT_TEXT;
    hint.appendChild(mark);
    hint.appendChild(bubble);
    return hint;
}

/**
 * Clones the children of an option template into a select.
 *
 * @param {string} templateId the template element id
 * @param {Element | null} target the select to fill
 */
function copyTemplateOptions(templateId, target) {
    const tpl = document.getElementById(templateId);
    if (!tpl || !target) return;
    Array.from(tpl.children).forEach((opt) => {
        target.appendChild(opt.cloneNode(true));
    });
}

/**
 * Fills an item material's quality select from the tier template; an inactive tier is offered
 * only when it is the stored choice (REQ-ORDERS-036).
 *
 * @param {HTMLSelectElement} select the select to fill
 * @param {string | null} selectedCode the code to preselect
 */
function fillQualityTierOptions(select, selectedCode) {
    const tpl = document.getElementById('item-quality-options-template');
    if (!tpl) return;
    Array.from(tpl.querySelectorAll('option')).forEach((opt) => {
        const code = opt.value;
        const selected = code === selectedCode;
        if (opt.getAttribute('data-inactive') === 'true' && !selected) return;
        const option = document.createElement('option');
        option.value = code;
        option.textContent = opt.textContent || code;
        option.selected = selected;
        select.appendChild(option);
    });
}

/**
 * Shows or hides an SCU hint through the `hidden` attribute.
 *
 * @param {Element | null} hint the `.scu-hint` element
 * @param {boolean} visible whether the hint is shown
 */
function setHintVisible(hint, visible) {
    if (!hint) return;
    hint.classList.remove('is-hidden');
    /** @type {HTMLElement} */ (hint).hidden = !visible;
}

/**
 * Reads the quantity type of a material picker: the combobox mirrors it onto the hidden input,
 * a plain select carries it on the chosen option.
 *
 * @param {Element | null} sel the material picker
 * @returns {string} `SCU`, `PIECE` or an empty string
 */
function quantityTypeOf(sel) {
    if (!sel) return '';
    let qt = /** @type {HTMLElement} */ (sel).dataset.quantityType || '';
    if (!qt && sel.tagName === 'SELECT') {
        const opt = /** @type {HTMLSelectElement} */ (sel).selectedOptions[0];
        qt = (opt && opt.getAttribute('data-quantity-type')) || '';
    }
    return qt;
}

/**
 * Syncs a material row's amount step, unit label and SCU hint with the picked material.
 *
 * @param {Element | null} row the `.material-row`
 */
function refreshMaterialUnit(row) {
    if (!row) {
        return;
    }
    const sel = row.querySelector('[data-role="material-select"]');
    const amountInput = row.querySelector('[data-role="material-amount"]');
    const unitSpan = row.querySelector('[data-role="amount-unit"]');
    const hint = row.querySelector('.scu-hint');
    if (!sel || !amountInput) {
        return;
    }
    const qt = quantityTypeOf(sel);
    if (qt === 'PIECE') {
        amountInput.setAttribute('step', '1');
        if (unitSpan) unitSpan.textContent = MSG_UNIT_PIECE;
        setHintVisible(hint, false);
    } else if (qt === 'SCU') {
        amountInput.setAttribute('step', '0.001');
        if (unitSpan) unitSpan.textContent = MSG_UNIT_SCU;
        setHintVisible(hint, true);
    } else {
        amountInput.setAttribute('step', '0.001');
        if (unitSpan) unitSpan.textContent = '';
        setHintVisible(hint, false);
    }
    updateMaterialSummary();
}

/**
 * Parses a typed amount with either decimal separator.
 *
 * @param {string} raw the field value
 * @returns {number} the amount, or NaN when it is not a number
 */
function parseAmount(raw) {
    return krtScuInput.parse(raw);
}

/**
 * Formats a number for the summary in the page language.
 *
 * @param {number} value the number
 * @returns {string} the formatted number with at most three decimals
 */
function formatSummaryNumber(value) {
    return value.toLocaleString(document.documentElement.lang || undefined, {
        maximumFractionDigits: 3,
    });
}

/**
 * Returns the name of the unit chosen in an org-unit select, or an empty string.
 *
 * @param {string} selectId the select's id
 * @returns {string} the selected option's text
 */
function selectedUnitName(selectId) {
    const sel = /** @type {HTMLSelectElement | null} */ (document.getElementById(selectId));
    if (!sel || !sel.value) return '';
    const opt = sel.selectedOptions[0];
    return opt ? (opt.textContent || '').trim() : '';
}

/**
 * Formats the number of filled lines with the summary's singular or plural phrase.
 *
 * @param {HTMLElement} el the summary element
 * @param {number} count the number of filled lines
 * @returns {string} the localized count phrase
 */
function summaryCount(el, count) {
    const pattern = (count === 1 ? el.dataset.one : el.dataset.other) || '{0}';
    return pattern.replace('{0}', formatSummaryNumber(count));
}

/**
 * Writes the count, emphasised amount and requesting unit when present.
 *
 * @param {HTMLElement} el the summary element
 * @param {string} count the localized count phrase, or an empty string
 * @param {string} strong the emphasised amount, or an empty string
 * @param {string} unitName the requesting unit's name, or an empty string
 */
function renderSummary(el, count, strong, unitName) {
    /** @type {Node[]} */
    const parts = [];
    if (count) parts.push(document.createTextNode(count));
    if (strong) {
        const s = document.createElement('strong');
        s.textContent = strong;
        parts.push(s);
    }
    if (unitName) {
        parts.push(document.createTextNode((el.dataset.for || '{0}').replace('{0}', unitName)));
    }
    el.replaceChildren();
    parts.forEach((part, i) => {
        if (i > 0) el.appendChild(document.createTextNode(' · '));
        el.appendChild(part);
    });
}

/** Recomputes the material form's summary: filled lines, their SCU total and the requester. */
function updateMaterialSummary() {
    const el = document.getElementById('orders-material-summary');
    const container = document.getElementById('materials-container');
    if (!el || !container) return;
    let count = 0;
    let scu = 0;
    container.querySelectorAll('.material-row').forEach((row) => {
        const sel = row.querySelector('[data-role="material-select"]');
        if (!sel || !(/** @type {HTMLInputElement} */ (sel).value)) return;
        count++;
        if (quantityTypeOf(sel) !== 'SCU') return;
        const amount = row.querySelector('[data-role="material-amount"]');
        const value = amount ? parseAmount(/** @type {HTMLInputElement} */ (amount).value) : NaN;
        if (!isNaN(value)) scu += value;
    });
    const scuText = scu > 0 ? `${formatSummaryNumber(scu)} ${el.dataset.unit || ''}` : '';
    renderSummary(
        el,
        summaryCount(el, count),
        scuText.trim(),
        selectedUnitName('requestingOrgUnitId'),
    );
}

/** Recomputes the item form's summary: lines with a chosen item and the requester. */
function updateItemSummary() {
    const el = document.getElementById('orders-item-summary');
    const container = document.getElementById('item-lines');
    if (!el || !container) return;
    let count = 0;
    container.querySelectorAll('.item-line').forEach((row) => {
        const sel = row.querySelector('[data-role="item-select"]');
        if (sel && /** @type {HTMLInputElement} */ (sel).value) count++;
    });
    renderSummary(el, summaryCount(el, count), '', selectedUnitName('item-requestingOrgUnitId'));
}

/** Keeps the aUEC summary in sync with the exact target and selected requesting unit. */
function initAuecSummary() {
    const summary = document.getElementById('orders-auec-summary');
    const target = document.getElementById('auec-target');
    const requester = document.getElementById('auec-requesting-org-unit');
    if (!summary || !(target instanceof HTMLInputElement) || !requester) return;

    const amountPattern = summary.dataset.amount || '{0}';
    const separators = separatorsFor(document.documentElement.lang);
    krtNumberInput.enhance(target);

    /** @type {() => void} */
    const update = () => {
        const value = target.value;
        const amount = value
            ? amountPattern.replace(
                  '{0}',
                  formatParts({ neg: false, int: value, frac: null }, separators),
              )
            : '';
        renderSummary(summary, '', amount, selectedUnitName(requester.id));
    };
    target.addEventListener('input', update);
    target.addEventListener('compositionend', update);
    requester.addEventListener('change', update);
    update();
}

/**
 * Enables a material row's remove button only while more than one row exists.
 */
function syncMaterialRemoveButtons() {
    const container = document.getElementById('materials-container');
    if (!container) return;
    const buttons = container.querySelectorAll('[data-trigger="orders-remove-material"]');
    buttons.forEach((btn) => {
        /** @type {HTMLButtonElement} */ (btn).disabled = buttons.length <= 1;
    });
}

/**
 * Renames every row's fields to consecutive `materials[i]` indexes, so the bound list has no gap,
 * and continues new rows after the last one.
 */
function renumberMaterialRows() {
    const container = document.getElementById('materials-container');
    if (!container) return;
    const rows = container.querySelectorAll('.material-row');
    rows.forEach((row, i) => {
        row.querySelectorAll('[name^="materials["]').forEach((field) => {
            const name = field.getAttribute('name') || '';
            field.setAttribute('name', name.replace(/^materials\[\d+\]/, `materials[${i}]`));
        });
    });
    materialIndex = rows.length;
}

/**
 * Removes the material row of the clicked remove button while another row remains.
 *
 * @param {Element} btn the clicked remove button
 */
function removeMaterialRow(btn) {
    const container = document.getElementById('materials-container');
    const row = btn.closest('.material-row');
    if (!container || !row || container.querySelectorAll('.material-row').length <= 1) return;
    row.remove();
    renumberMaterialRows();
    syncMaterialRemoveButtons();
    updateMaterialSummary();
}

/**
 * Updates the `n / max` counter named by a textarea's `data-counter`.
 *
 * @param {HTMLTextAreaElement} area the textarea
 */
function updateCounter(area) {
    const counter = document.getElementById(area.dataset.counter || '');
    if (!counter) return;
    const max = area.maxLength > 0 ? area.maxLength : 1000;
    counter.textContent = `${area.value.length} / ${max}`;
}

/**
 * Looks up a job-order material by its lower-cased name.
 *
 * @param {string} normalizedName the trimmed, lower-cased material name
 * @returns {Promise<OrderMaterial | null>} the material, or null when none matches or the search fails
 */
async function findJobOrderMaterialByName(normalizedName) {
    try {
        /** @type {OrderMaterial[]} */
        const list =
            (await krtFetch.getJson(
                `/catalog/material-search?jobOrder=true&q=${encodeURIComponent(normalizedName)}`,
            )) || [];
        return list.find((m) => (m.name || '').trim().toLowerCase() === normalizedName) || null;
    } catch (_e) {
        return null;
    }
}

/** Imports the pasted SCMDB lines into the material rows. */
async function importFromScmdb() {
    const importField = /** @type {HTMLTextAreaElement} */ (
        document.getElementById('scmdb-import-text')
    );
    const text = importField.value;
    const lines = text.split('\n');

    let foundAny = false;
    const unknownMaterials = [];

    const scuRegex = /⛏\s*(.+?)\s*[—–-]\s*([\d,.]+)\s*SCU/i;
    const pieceRegex = /💎\s*(.+?)\s*[×x*]\s*([\d,.]+)/i;

    for (let line of lines) {
        line = line.trim();
        if (!line) continue;

        const match = line.match(scuRegex) || line.match(pieceRegex);

        if (match) {
            const materialName = match[1].trim().toLowerCase();
            const amount = parseFloat(match[2].replace(',', '.'));
            if (isNaN(amount)) continue;

            const material = await findJobOrderMaterialByName(materialName);

            if (material) {
                const container = /** @type {HTMLElement} */ (
                    document.getElementById('materials-container')
                );
                /** @type {Element | null} */
                let targetRow = null;

                if (!foundAny) {
                    const rows = container.getElementsByClassName('material-row');
                    if (rows.length > 0) {
                        const firstSelect = /** @type {HTMLInputElement | null} */ (
                            rows[0].querySelector('[data-role="material-select"]')
                        );
                        if (firstSelect && !firstSelect.value) {
                            targetRow = rows[0];
                        }
                    }
                }

                if (!targetRow) {
                    addMaterialRow();
                    targetRow = /** @type {Element} */ (container.lastElementChild);
                }

                const matField = /** @type {HTMLInputElement} */ (
                    targetRow.querySelector('[data-role="material-select"]')
                );
                const amountInput = /** @type {HTMLInputElement} */ (
                    targetRow.querySelector('[data-role="material-amount"]')
                );

                if (matField.krtCombobox) {
                    matField.krtCombobox.setValue(
                        material.id,
                        localisedName(material.name, material.nameDe),
                        {
                            quantityType: material.quantityType || '',
                        },
                    );
                } else {
                    matField.value = material.id;
                }
                amountInput.value = String(amount);
                refreshMaterialUnit(targetRow);

                foundAny = true;
            } else {
                unknownMaterials.push(match[1].trim());
            }
        }
    }

    if (foundAny) {
        importField.value = '';
        syncMaterialRemoveButtons();
        updateMaterialSummary();
        krtModal.close('orders-scmdb-modal');
        let successMsg = MSG_SCMDB_SUCCESS;
        if (unknownMaterials.length > 0) {
            successMsg += ` (${MSG_SCMDB_SOME_UNKNOWN}: ${unknownMaterials.join(', ')})`;
        }

        showFrontendSuccessToast(successMsg);
    } else {
        let errorMsg = MSG_SCMDB_NO_MATCH;
        if (unknownMaterials.length > 0) {
            errorMsg = `${MSG_SCMDB_NOT_FOUND}: ${unknownMaterials.join(', ')}`;
        }

        showFrontendErrorToast(errorMsg);
    }
}

/**
 * Appends an empty material row to the material form.
 *
 * @returns {HTMLDivElement} the new row
 */
function addMaterialRow() {
    const container = /** @type {HTMLElement} */ (document.getElementById('materials-container'));

    const row = document.createElement('div');
    row.className = 'material-row material-grid';
    const removeLabel = container.dataset.removeLabel || '';

    krtHtml.set(
        row,
        krtHtml`
        <div class="form-group">
            <label class="visually-hidden">${MSG_MATERIAL_LABEL}</label>
            <select name="materials[${materialIndex}].materialId" data-role="material-select" data-krt-combobox="remote-materials-joborder" required></select>
        </div>
        <div class="form-group material-row__amount">
            <input type="text" inputmode="decimal" data-scu-decimal name="materials[${materialIndex}].amount" value="" data-role="material-amount" step="0.001" min="0" required aria-label="${MSG_AMOUNT_LABEL}">
            <span class="material-row__unit" data-role="amount-unit"></span>
        </div>
        <div class="form-group">
            <select name="materials[${materialIndex}].minQuality" aria-label="${MSG_MINQUALITY_LABEL}"></select>
        </div>
        <button type="button" class="btn btn-ghost btn-icon material-row__remove" data-trigger="orders-remove-material" data-testid="order-material-remove" aria-label="${removeLabel}" title="${removeLabel}"><svg class="krt-icon" aria-hidden="true"><use href="#krt-icon-trash"/></svg></button>
    `,
    );
    const amountCell = row.querySelector('.material-row__amount');
    if (amountCell) {
        amountCell.appendChild(buildScuHint());
    }
    copyTemplateOptions(
        'minquality-options-template',
        row.querySelector('select[name$=".minQuality"]'),
    );

    container.appendChild(row);
    krtEnhanceComboboxes(row);
    materialIndex++;
    syncMaterialRemoveButtons();
    refreshMaterialUnit(row);
    return row;
}

let itemLineIndex = 0;

/**
 * Searches the orderable items for the item combobox.
 *
 * @param {string} query the typed text
 * @returns {Promise<{value: string | undefined, label: string | undefined}[]>} the options
 */
function fetchItemOptions(query) {
    return krtFetch
        .getJson(`/orders/item-search?q=${encodeURIComponent(query || '')}`)
        .then((/** @type {{id: string, name?: string, label?: string}[] | null} */ list) => {
            return (list || []).map(toGameItemOption);
        })
        .catch(() => {
            return [];
        });
}

/**
 * Disables or enables every control inside a container.
 *
 * @param {string} containerId the container element id
 * @param {boolean} disabled whether the controls are disabled
 */
function setFormDisabled(containerId, disabled) {
    const c = document.getElementById(containerId);
    if (!c) return;
    /** @type {NodeListOf<HTMLInputElement>} */ (
        c.querySelectorAll('input, select, textarea, button')
    ).forEach((el) => {
        el.disabled = disabled;
    });
}

function toggleOrderMode() {
    const checked = /** @type {HTMLInputElement | null} */ (
        document.querySelector('input[name="orderModeToggle"]:checked')
    );
    const mode = checked ? checked.value : 'material';
    for (const kind of ['material', 'item', 'auec']) {
        const container = document.getElementById(`mode-${kind}`);
        if (!container) continue;
        container.hidden = mode !== kind;
        setFormDisabled(container.id, container.hidden);
    }
    if (mode === 'material') {
        syncMaterialRemoveButtons();
    }
}

/**
 * Appends an item line to the item form.
 *
 * @param {ItemLinePrefill} [prefill] the values to preselect
 * @returns {HTMLDivElement | null} the new line, or null when the form has no line container
 */
function addItemLine(prefill) {
    prefill ||= {};
    const idx = itemLineIndex++;
    const container = document.getElementById('item-lines');
    if (!container) return null;
    const row = document.createElement('div');
    row.className = 'item-line';
    row.dataset.lineIndex = String(idx);
    const manufactured = Number(prefill.manufactured) || 0;
    const minAmount = manufactured > 0 ? manufactured : 1;
    let idInput = krtHtml``;
    if (prefill.id) {
        idInput = krtHtml`<input type="hidden" name="items[${idx}].id" value="${prefill.id}">`;
    }
    let removeButton = krtHtml``;
    let producedNote = krtHtml``;
    if (manufactured > 0) {
        producedNote = krtHtml`<p class="oc-note-block text-muted mb-0" data-role="produced-note">${ITEM_I18N.producedLocked.replace('{0}', String(manufactured))}</p>`;
    } else {
        removeButton = krtHtml`<button type="button" class="btn btn-quiet-danger mb-0 nowrap" data-trigger="orders-remove-item">${ITEM_I18N.remove}</button>`;
    }
    krtHtml.set(
        row,
        krtHtml`
        ${idInput}
        <input type="hidden" name="items[${idx}].clientLineId" value="${idx}">
        <input type="hidden" name="items[${idx}].parentClientLineId" value="${prefill.parentId != null ? prefill.parentId : ''}">
        <div class="oc-line-fields">
            <div class="form-group flex-2 mb-0">
                <label>${ITEM_I18N.item}</label>
                <select name="items[${idx}].gameItemId" data-role="item-select" data-testid="order-item-combobox" required></select>
            </div>
            <div class="form-group flex-1 mb-0" data-role="blueprint-wrap" hidden>
                <label>${ITEM_I18N.blueprint}</label>
                <select name="items[${idx}].blueprintId" data-role="blueprint-select"></select>
            </div>
            <div class="form-group flex-1 mb-0">
                <label>${ITEM_I18N.amount}</label>
                <input type="text" data-number-input step="1" name="items[${idx}].amount" data-role="amount" min="${minAmount}" value="${prefill.amount || 1}" required>
            </div>
            ${removeButton}
        </div>
        ${producedNote}
        <div data-role="derived" class="oc-derived-block"></div>
        <div data-role="unresolved" class="alert alert-danger oc-note-block" hidden></div>
        <div data-role="subassemblies" class="oc-note-block"></div>
    `,
    );
    copyTemplateOptions('item-options-template', row.querySelector('[data-role="item-select"]'));
    container.appendChild(row);
    const itemSelect = /** @type {HTMLSelectElement | null} */ (
        row.querySelector('select[data-role="item-select"]')
    );
    if (itemSelect && prefill.gameItemId) {
        const seeded = document.createElement('option');
        seeded.value = prefill.gameItemId;
        seeded.textContent = prefill.gameItemName || prefill.gameItemId;
        seeded.selected = true;
        itemSelect.appendChild(seeded);
        itemSelect.value = prefill.gameItemId;
    }
    if (itemSelect) {
        krtSearchableSelect(itemSelect, {
            placeholder: ITEM_I18N.searchPlaceholder,
            noResultsText: ITEM_I18N.searchNoResults,
            hintText: ITEM_I18N.searchHint,
            invalidText: ITEM_I18N.searchInvalid,
            loadingText: ITEM_I18N.searchLoading,
            remoteSource: fetchItemOptions,
        });
    }
    if (prefill.gameItemId) {
        loadBlueprints(row, prefill.blueprintId, prefill.qualities);
    }
    updateItemSummary();
    return row;
}

/**
 * Empties the derived-material, unresolved and sub-assembly blocks of an item line.
 *
 * @param {HTMLElement} row the `.item-line`
 */
function clearDerived(row) {
    const derived = /** @type {HTMLElement} */ (row.querySelector('[data-role="derived"]'));
    derived.replaceChildren();
    const u = /** @type {HTMLElement} */ (row.querySelector('[data-role="unresolved"]'));
    u.hidden = true;
    u.replaceChildren();
    const subs = /** @type {HTMLElement} */ (row.querySelector('[data-role="subassemblies"]'));
    subs.replaceChildren();
}

/**
 * Loads the blueprints producing an item line's item into its blueprint select and derives the
 * materials for the pick.
 *
 * @param {HTMLElement} row the `.item-line`
 * @param {string} [preselectBpId] the blueprint to preselect when offered
 * @param {Record<string, string>} [qualities] the stored quality code per material id
 */
function loadBlueprints(row, preselectBpId, qualities) {
    const gameItemId = /** @type {HTMLInputElement} */ (
        row.querySelector('[data-role="item-select"]')
    ).value;
    const wrap = /** @type {HTMLElement} */ (row.querySelector('[data-role="blueprint-wrap"]'));
    const bpSelect = /** @type {HTMLSelectElement} */ (
        row.querySelector('[data-role="blueprint-select"]')
    );
    clearDerived(row);
    if (!gameItemId) {
        wrap.hidden = true;
        bpSelect.replaceChildren();
        return;
    }
    krtFetch
        .getJson(`/orders/item-blueprints/${encodeURIComponent(gameItemId)}`)
        .catch(() => [])
        .then((/** @type {OrderBlueprint[] | null} */ list) => {
            list ||= [];
            bpSelect.replaceChildren(
                ...list.map((b) => {
                    const opt = document.createElement('option');
                    opt.value = b.id;
                    opt.textContent = String(b.outputName || b.scwikiKey || b.id);
                    return opt;
                }),
            );
            wrap.hidden = list.length <= 1;
            if (list.length > 0) {
                const pick =
                    preselectBpId && list.some((b) => b.id === preselectBpId)
                        ? preselectBpId
                        : list[0].id;
                bpSelect.value = pick;
                loadDerivation(row, qualities);
            }
        })
        .catch(() => {
            wrap.hidden = true;
        });
}

/**
 * Renders the derived materials, unresolved ingredients and sub-assemblies of the line's chosen
 * blueprint and amount.
 *
 * @param {HTMLElement} row the `.item-line`
 * @param {Record<string, string>} [qualities] the stored quality code per material id
 */
function loadDerivation(row, qualities) {
    const blueprintId = /** @type {HTMLSelectElement} */ (
        row.querySelector('[data-role="blueprint-select"]')
    ).value;
    const amount =
        parseInt(
            /** @type {HTMLInputElement} */ (row.querySelector('[data-role="amount"]')).value,
            10,
        ) || 1;
    if (!blueprintId) {
        clearDerived(row);
        return;
    }
    const idx = row.dataset.lineIndex;
    const derived = /** @type {HTMLElement} */ (row.querySelector('[data-role="derived"]'));
    const unresolved = /** @type {HTMLElement} */ (row.querySelector('[data-role="unresolved"]'));
    const subs = /** @type {HTMLElement} */ (row.querySelector('[data-role="subassemblies"]'));
    krtFetch
        .getJson(`/orders/item-derivation/${encodeURIComponent(blueprintId)}?amount=${amount}`)
        .then((/** @type {ItemDerivationView | null} */ d) => {
            if (!d) {
                clearDerived(row);
                return;
            }
            const lines = (d.materials || []).map((m, mi) => {
                const mat = m.material || {};
                const unit = mat.quantityType === 'PIECE' ? MSG_UNIT_PIECE : MSG_UNIT_SCU;
                const qty =
                    mat.quantityType === 'PIECE'
                        ? Math.round(m.requiredQuantity || 0)
                        : Number((m.requiredQuantity || 0).toFixed(3));
                const storedQ =
                    qualities && mat.id && qualities[mat.id] ? qualities[mat.id] : m.defaultQuality;
                return krtHtml`
                    <div class="oc-material-line">
                        <input type="hidden" name="items[${idx}].materials[${mi}].materialId" value="${mat.id}">
                        <span class="flex-2">${localisedName(mat.name, mat.nameDe)}</span>
                        <span class="flex-1">${qty} ${unit}</span>
                        <select name="items[${idx}].materials[${mi}].quality" class="flex-1" data-quality-code="${storedQ || ''}"></select>
                    </div>`;
            });
            derived.replaceChildren();
            if ((d.materials || []).length) {
                krtHtml.set(
                    derived,
                    krtHtml`<strong class="oc-label-strong">${ITEM_I18N.materialsTitle}</strong>${lines}`,
                );
                derived.querySelectorAll('select[data-quality-code]').forEach((sel) => {
                    fillQualityTierOptions(
                        /** @type {HTMLSelectElement} */ (sel),
                        sel.getAttribute('data-quality-code'),
                    );
                });
            }
            if ((d.unresolvedIngredients || []).length) {
                unresolved.hidden = false;
                krtHtml.set(
                    unresolved,
                    krtHtml`<p>${ITEM_I18N.unresolved} ${(d.unresolvedIngredients ?? []).map(String).join(', ')}</p>`,
                );
            } else {
                unresolved.hidden = true;
                unresolved.replaceChildren();
            }
            if ((d.subAssemblies || []).length) {
                const subLines = (d.subAssemblies ?? []).map((sa) => {
                    const gi = sa.gameItem || {};
                    const itemLabel = sa.label || localisedName(gi.name, gi.nameDe);
                    return krtHtml`<div class="oc-material-line">
                        <span class="flex-2">${itemLabel} &times; ${sa.quantity}</span>
                        <button type="button" class="btn btn-ghost mb-0" data-trigger="orders-adopt-sub" data-game-item-id="${gi.id}" data-game-item-name="${itemLabel}" data-amount="${sa.quantity}" data-parent="${idx}">${ITEM_I18N.subAdopt}</button>
                    </div>`;
                });
                krtHtml.set(
                    subs,
                    krtHtml`<strong class="oc-label-strong">${ITEM_I18N.subTitle}</strong>${subLines}`,
                );
            } else {
                subs.replaceChildren();
            }
        })
        .catch(() => clearDerived(row));
}

const itemLinesContainer = document.getElementById('item-lines');
if (itemLinesContainer) {
    itemLinesContainer.addEventListener('change', (e) => {
        const target = /** @type {Element} */ (e.target);
        const row = /** @type {HTMLElement | null} */ (target.closest('.item-line'));
        if (!row) return;
        if (target.matches('[data-role="item-select"]')) {
            loadBlueprints(row);
        } else if (target.matches('[data-role="blueprint-select"]')) {
            loadDerivation(row);
        } else if (target.matches('[data-role="amount"]')) {
            loadDerivation(row);
        }
    });
    itemLinesContainer.addEventListener('click', (e) => {
        const target = /** @type {Element} */ (e.target);
        const removeBtn = target.closest('[data-trigger="orders-remove-item"]');
        if (removeBtn) {
            const row = removeBtn.closest('.item-line');
            if (row) {
                row.remove();
                updateItemSummary();
            }
            return;
        }
        const adoptBtn = /** @type {HTMLElement | null} */ (
            target.closest('[data-trigger="orders-adopt-sub"]')
        );
        if (adoptBtn) {
            addItemLine({
                gameItemId: adoptBtn.dataset.gameItemId,
                gameItemName: adoptBtn.dataset.gameItemName,
                amount: parseInt(adoptBtn.dataset.amount ?? '', 10) || 1,
                parentId: adoptBtn.dataset.parent,
            });
        }
    });
    if (Array.isArray(EDIT_ITEMS) && EDIT_ITEMS.length) {
        EDIT_ITEMS.forEach((line) => addItemLine(line));
    } else {
        addItemLine();
    }
}
document
    .querySelectorAll('input[name="orderModeToggle"]')
    .forEach((r) => r.addEventListener('change', toggleOrderMode));
toggleOrderMode();

const materialsContainerEl = document.getElementById('materials-container');
if (materialsContainerEl) {
    materialsContainerEl.addEventListener('change', (e) => {
        const target = /** @type {Element | null} */ (e.target);
        if (target && target.matches && target.matches('[data-role="material-select"]')) {
            refreshMaterialUnit(target.closest('.material-row'));
        }
    });
    materialsContainerEl.querySelectorAll('.material-row').forEach(refreshMaterialUnit);
}

const materialModeEl = document.getElementById('mode-material');
if (materialModeEl) {
    materialModeEl.addEventListener('input', updateMaterialSummary);
    materialModeEl.addEventListener('change', updateMaterialSummary);
}
const itemModeEl = document.getElementById('mode-item');
if (itemModeEl) {
    itemModeEl.addEventListener('change', updateItemSummary);
}
document.querySelectorAll('textarea[data-counter]').forEach((area) => {
    const textarea = /** @type {HTMLTextAreaElement} */ (area);
    textarea.addEventListener('input', () => {
        updateCounter(textarea);
    });
    updateCounter(textarea);
});
updateMaterialSummary();
updateItemSummary();

krtEvents.on('click', 'orders-import-scmdb', importFromScmdb);
krtEvents.on('click', 'orders-add-material', () => krtFocusNewRow(addMaterialRow()));
krtEvents.on('click', 'orders-remove-material', removeMaterialRow);
krtEvents.on('click', 'orders-add-item', () => krtFocusNewRow(addItemLine()));

/**
 * Submits an order create or update form and follows the answer's target URL.
 *
 * @param {HTMLFormElement} form the form to submit
 * @param {string | undefined} invalidMessage the toast for a 400 answer, if overridden
 * @param {string} failedMessage the toast for any other failure
 * @param {HTMLElement | null} submitter the control that triggered the submit
 */
function _submitOrderCreate(form, invalidMessage, failedMessage, submitter) {
    krtFetch.submitForm({
        form,
        submitter,
        toast: false,
        errorMessage: failedMessage,
        onError(status, problem) {
            if (invalidMessage === undefined || isLockHeld(problem)) return false;
            const retired = krtFetch.catalogueRetiredMessage(problem);
            const fallback = status === 400 ? invalidMessage : failedMessage;
            showFrontendErrorToast(retired || fallback);
            return true;
        },
        onSuccess(body) {
            if (body && typeof body.targetUrl === 'string') {
                window.location.assign(body.targetUrl);
            } else {
                showFrontendErrorToast(failedMessage);
            }
        },
    });
}
const _materialCreateForm = /** @type {HTMLFormElement | null} */ (
    document.querySelector('#mode-material form')
);
if (_materialCreateForm) {
    _materialCreateForm.addEventListener('submit', (e) => {
        e.preventDefault();
        _submitOrderCreate(
            _materialCreateForm,
            MSG_MATERIAL_INVALID,
            MSG_CREATE_FAILED,
            e.submitter,
        );
    });
}
const _itemCreateForm = /** @type {HTMLFormElement | null} */ (
    document.querySelector('#mode-item form')
);
if (_itemCreateForm) {
    _itemCreateForm.addEventListener('submit', (e) => {
        e.preventDefault();
        const failed =
            /** @type {string} */ (_itemCreateForm.getAttribute('action')).indexOf(
                '/items/update',
            ) >= 0
                ? MSG_UPDATE_FAILED
                : MSG_CREATE_FAILED;
        _submitOrderCreate(_itemCreateForm, MSG_ITEM_INVALID, failed, e.submitter);
    });
}

const auecCreateForm = document.querySelector('#mode-auec form');
if (auecCreateForm instanceof HTMLFormElement) {
    auecCreateForm.addEventListener('submit', (event) => {
        event.preventDefault();
        const failed = auecCreateForm.dataset.error || '';
        _submitOrderCreate(auecCreateForm, undefined, failed, event.submitter);
    });
}

/** Applies the backend's per-side writer flags to the creation form's paired unit pickers. */
function initCreationUnitPairs() {
    const container = document.querySelector('[data-creation-writer-units]');
    if (!(container instanceof HTMLElement)) return;
    const writable = new Set((container.dataset.creationWriterUnits || '').split(','));
    for (const form of container.querySelectorAll('form')) {
        const responsible = form.querySelector('select[name="responsibleOrgUnitId"]');
        const requesting = form.querySelector('select[name="requestingOrgUnitId"]');
        const submit = form.querySelector('button[type="submit"]');
        if (
            !(responsible instanceof HTMLSelectElement) ||
            !(requesting instanceof HTMLSelectElement) ||
            !(submit instanceof HTMLButtonElement)
        )
            continue;
        if (
            form !== auecCreateForm &&
            !writable.has(responsible.value) &&
            !writable.has(requesting.value)
        ) {
            responsible.value =
                Array.from(responsible.options).find((option) => writable.has(option.value))
                    ?.value || '';
        }
        /** @type {() => void} Keeps the opposite side compatible with the current selection. */
        const sync = () => {
            for (const option of responsible.options) {
                option.disabled =
                    !!option.value &&
                    !writable.has(requesting.value) &&
                    !writable.has(option.value);
            }
            for (const option of requesting.options) {
                option.disabled =
                    !!option.value &&
                    !writable.has(responsible.value) &&
                    !writable.has(option.value);
            }
            submit.disabled =
                !responsible.value ||
                !requesting.value ||
                (!writable.has(responsible.value) && !writable.has(requesting.value));
        };
        responsible.addEventListener('change', sync);
        requesting.addEventListener('change', sync);
        sync();
    }
}
initCreationUnitPairs();
initAuecSummary();

/**
 * Switches the create page to one of its order kinds.
 *
 * @param {string} mode `material`, `item` or `auec`
 */
function selectOrderMode(mode) {
    const radio = document.querySelector(`input[name="orderModeToggle"][value="${mode}"]`);
    if (radio instanceof HTMLInputElement) {
        radio.checked = true;
        toggleOrderMode();
    }
}

registerDraftAdapter(
    'job-order-material-create',
    rowCountAdapter({
        rows: () => Array.from(document.querySelectorAll('#materials-container .material-row')),
        add: addMaterialRow,
        remove(row) {
            const removeButton = row.querySelector('[data-trigger="orders-remove-material"]');
            if (removeButton) {
                removeMaterialRow(removeButton);
            }
        },
        reveal() {
            selectOrderMode('material');
        },
    }),
);

registerDraftAdapter('job-order-item-create', {
    serialize() {
        return { lines: itemLinesContainer ? itemLineDrafts(itemLinesContainer) : [] };
    },
    restore(_form, extra) {
        if (!itemLinesContainer) {
            return;
        }
        itemLinesContainer.replaceChildren();
        itemLineIndex = 0;
        restoreItemLines(readItemLineDrafts(extra), addItemLine);
        updateItemSummary();
    },
    reveal() {
        selectOrderMode('item');
    },
});

registerDraftAdapter('job-order-auec-create', {
    serialize() {
        return null;
    },
    restore() {},
    reveal() {
        selectOrderMode('auec');
    },
});
