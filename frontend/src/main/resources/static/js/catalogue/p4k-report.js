import { krtHtml } from '/js/kernel/krt-html.js';
import { krtPageSections } from '/js/kernel/krt-page-sections.js';
import { refreshDueBanner } from '/js/catalogue/p4k-due.js';
import {
    bindPager,
    pagerLabels,
    reloadedBeyondEnd,
    renderPager,
} from '/js/catalogue/catalogue-pager.js';
import { byId as $, dictionaryLabels, jsonReader } from '/js/catalogue/catalogue-link-admin.js';
import { formatDate, formatTimestamp } from '/js/catalogue/catalogue-time.js';
import { countText } from '/js/catalogue/p4k-counts.js';
import { correctionsHref } from '/js/catalogue/p4k-corrections-link.js';
import { P4K_KINDS, UNCORRECTABLE_KIND } from '/js/catalogue/p4k-kinds.js';
import { createReviewWorkspace } from '/js/catalogue/p4k-review.js';

/** @typedef {ApiDto<'P4kImportRunDto'>} P4kRun */
/** @typedef {NonNullable<P4kRun['pledges']>} P4kPledges */
/** @typedef {ApiDto<'P4kImportChangeDto'>} P4kChange */
/** @typedef {{ runs: ApiPage<'P4kImportRunDto'>, adminNames: Record<string, string> }} P4kRunsView */
/** @typedef {{ source: 'runs' | 'jobs', id: string, title: string }} P4kReportTarget */

/** The leading characters of the pledge dataset's source revision a run row shows. */
const SOURCE_REVISION_LENGTH = 7;

/** The change types a report filters by, in display order. */
const TYPES = [
    'ADDED',
    'CHANGED',
    'VANISHED',
    'REAPPEARED',
    'UNMATCHED',
    'COVERED',
    'BLUEPRINT_CONFLICT',
    'MERGED',
    'REVIEW',
    'IDENTITY_MISMATCH',
    'UNKNOWN_VALUE',
    'SWEEP_SKIPPED',
    'LOADOUT_ISSUES',
    'CONCEPT_OVERRIDE_CONTRADICTED',
    'CORRECTED',
];

/** @type {P4kReportTarget | null} */
let reportTarget = null;
let reportPage = 0;
let runsPage = 0;

/**
 * The pledge-dataset stamps of the runs the list shows, by run id, for the report's heading.
 *
 * @type {Map<string, P4kPledges>}
 */
const runStamps = new Map();

/** Reads one label of the page's dictionary. */
const t = dictionaryLabels(() => window.krtP4kImportI18n, 'krtP4kImportI18n');

/**
 * The page's room in the admin catalogue live sync (REQ-FE-015): a peer admin's review resolution
 * announces `review`, which reloads the cases, and an APPLY announces `runs` as well, which reloads
 * the run history, the import-due banner and the options the cases offer, since an APPLY can create
 * resource groups and materials.
 */
const sections = krtPageSections.create({
    topicClass: 'CATALOGUE_ADMIN',
    topic: 'catalogue-admin',
    sections: {
        runs: { container: '#krt-p4k-runs' },
        review: { container: '#krt-p4k-cases' },
    },
    receiver: {
        coalesceMs: 1500,
        refresh(/** @type {string[]} */ keys) {
            if (keys.includes('runs')) {
                refreshDueBanner();
                loadRuns(runsPage);
                reviewWorkspace.refresh(true);
            } else if (keys.includes('review')) {
                reviewWorkspace.refresh();
            }
        },
    },
});

/**
 * Builds a proxy URL of the page.
 *
 * @param {string} path the path below the page, starting with a slash
 * @returns {string} the URL
 */
function pageUrl(path) {
    const base = (window.krtP4kImportEndpoints || {}).page || '/admin/p4k-import';
    return base + path;
}

/** Reads a JSON answer for one render target, or null after the error toast or a newer read. */
const readJson = jsonReader(() => t('error'));

const reviewWorkspace = createReviewWorkspace({
    pageUrl,
    readJson: jsonReader(() => t('reviewLoadError')),
    t,
    sections,
    kinds: P4K_KINDS,
    reasons: Object.keys(window.krtP4kImportI18n || {})
        .filter((key) => key.startsWith('reason.'))
        .map((key) => key.slice('reason.'.length)),
});

/**
 * Summarises one run's counts across the kinds.
 *
 * @param {P4kRun} run the run
 * @returns {string} matched, added, changed, vanished and reappeared totals
 */
function runCounts(run) {
    const sum = { matched: 0, added: 0, changed: 0, vanished: 0, reappeared: 0 };
    (run.kinds || []).forEach((k) => {
        sum.matched += k.matched || 0;
        sum.added += k.added || 0;
        sum.changed += k.changed || 0;
        sum.vanished += k.vanished || 0;
        sum.reappeared += k.reappeared || 0;
    });
    return [
        `${t('countMatched')} ${countText(sum.matched)}`,
        `${t('countAdded')} ${countText(sum.added)}`,
        `${t('countChanged')} ${countText(sum.changed)}`,
        `${t('countVanished')} ${countText(sum.vanished)}`,
        `${t('countReappeared')} ${countText(sum.reappeared)}`,
    ].join(' · ');
}

/**
 * The snapshot stamp of the pledge dataset a run read as text (REQ-P4K-087): the kind, the source
 * revision, shortened, the capture and review days and the dataset's revision, each only when the
 * run names it.
 *
 * @param {P4kPledges} pledges the stamp
 * @returns {string} the stamp text
 */
function pledgeStampText(pledges) {
    const parts = [
        pledges.sourceRevision
            ? t('pledgesSourceRevision').replace(
                  '{0}',
                  pledges.sourceRevision.slice(0, SOURCE_REVISION_LENGTH),
              )
            : '',
        pledges.capturedOn
            ? t('pledgesCapturedOn').replace('{0}', formatDate(pledges.capturedOn))
            : '',
        pledges.reviewedOn
            ? t('pledgesReviewedOn').replace('{0}', formatDate(pledges.reviewedOn))
            : '',
        pledges.revision != null
            ? t('pledgesRevision').replace('{0}', String(pledges.revision))
            : '',
    ].filter((part) => part !== '');
    return `${t('kind.SHIP_PLEDGE')}: ${parts.join(' · ')}`;
}

/**
 * The pledge-dataset stamp of a run row; its title carries the full source and revision.
 *
 * @param {P4kRun['pledges']} pledges the stamp, absent when the run read no dataset
 * @returns {KrtHtml | string} the stamp line, empty without a stamp
 */
function pledgeStamp(pledges) {
    if (!pledges) return '';
    const full = [pledges.source, pledges.sourceRevision].filter(Boolean).join(' ');
    return krtHtml`<span class="cell-sub" data-testid="p4k-run-pledges" title="${full}">${pledgeStampText(
        pledges,
    )}</span>`;
}

/**
 * Shows the pledge-dataset stamp of the run whose report opens below the report's heading, and
 * hides the line for a preview's report or a run that read no dataset.
 *
 * @param {P4kReportTarget} target the opened report
 */
function showReportStamp(target) {
    const line = $('krt-p4k-report-pledges');
    if (!line) return;
    const pledges = target.source === 'runs' ? runStamps.get(target.id) : undefined;
    line.textContent = pledges ? pledgeStampText(pledges) : '';
    line.hidden = !pledges;
}

/**
 * Loads one page of the applied runs into the run table.
 *
 * @param {number} page the zero-based page
 */
function loadRuns(page) {
    readJson(pageUrl(`/runs?page=${page}`), 'p4k-runs', $('krt-p4k-runs')).then(
        (/** @type {P4kRunsView | null} */ view) => {
            if (!view || !view.runs) return;
            if (reloadedBeyondEnd(page, view.runs, loadRuns)) return;
            runsPage = page;
            const body = $('krt-p4k-runs');
            const empty = $('krt-p4k-runs-empty');
            const rows = view.runs.content || [];
            runStamps.clear();
            rows.forEach((run) => {
                if (run.id && run.pledges) runStamps.set(run.id, run.pledges);
            });
            if (empty) empty.hidden = rows.length > 0;
            if (body) {
                krtHtml.set(
                    body,
                    rows.map(
                        (run) =>
                            krtHtml`<tr data-testid="p4k-run-row"><td><span class="cell-title">${formatTimestamp(
                                run.appliedAt,
                            )}</span><span class="cell-sub">${
                                (run.createdBy && view.adminNames[run.createdBy]) ||
                                t('adminUnknown')
                            }</span></td><td><span class="data-value--mono">${run.buildBranch} · ${
                                run.changeNumber
                            }</span>${pledgeStamp(run.pledges)}</td><td>${runCounts(run)}</td><td class="cell-actions"><button type="button" class="btn btn-ghost btn-xs" data-run-id="${
                                run.id
                            }" data-run-title="${run.buildVersion}">${t('actionReport')}</button></td></tr>`,
                    ),
                );
            }
            renderPager($('krt-p4k-runs-pager'), view.runs, pagerLabels(t));
        },
    );
}

/**
 * Opens the report of an applied run or of a preview job.
 *
 * @param {'runs' | 'jobs'} source whether the id names a run or a preview job
 * @param {string} id the run or job id
 * @param {string} title the heading suffix, e.g. the Build version or file name
 */
export function openReport(source, id, title) {
    reportTarget = { source, id, title };
    const section = $('krt-p4k-report');
    const heading = $('krt-p4k-report-subject');
    if (heading)
        heading.textContent = `${source === 'jobs' ? t('reportPreview') : t('reportRun')}: ${title}`;
    showReportStamp(reportTarget);
    if (section) {
        section.hidden = false;
        section.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }
    loadReport(0);
}

/**
 * Loads one page of the open report with the current filters.
 *
 * @param {number} page the zero-based page
 */
function loadReport(page) {
    if (!reportTarget) return;
    const kind = /** @type {HTMLSelectElement | null} */ ($('krt-p4k-report-kind'));
    const type = /** @type {HTMLSelectElement | null} */ ($('krt-p4k-report-type'));
    const params = new URLSearchParams({ page: String(page) });
    if (kind && kind.value) params.set('kind', kind.value);
    if (type && type.value) params.set('type', type.value);
    const url = pageUrl(
        `/${reportTarget.source}/${encodeURIComponent(reportTarget.id)}/changes?${params}`,
    );
    readJson(url, 'p4k-report', $('krt-p4k-report-rows')).then(
        (/** @type {ApiPage<'P4kImportChangeDto'> | null} */ result) => {
            if (!result) return;
            if (reloadedBeyondEnd(page, result, loadReport)) return;
            reportPage = page;
            renderReport(result.content || []);
            renderPager($('krt-p4k-report-pager'), result, pagerLabels(t));
        },
    );
}

/**
 * Renders report rows.
 *
 * @param {P4kChange[]} rows the rows of the page
 */
function renderReport(rows) {
    const body = $('krt-p4k-report-rows');
    const empty = $('krt-p4k-report-empty');
    if (empty) empty.hidden = rows.length > 0;
    if (!body) return;
    krtHtml.set(
        body,
        rows.map(
            (row) =>
                krtHtml`<tr data-testid="p4k-change-row"><td>${t(`kind.${row.kind}`)}</td><td><span class="chip chip--muted">${t(
                    `type.${row.changeType}`,
                )}</span>${
                    row.stillLiveElsewhere
                        ? krtHtml` <span class="chip chip--warning">${t('stillLive')}</span>`
                        : ''
                }</td><td><span class="cell-title">${recordName(row)}</span><span class="cell-sub data-value--mono">${
                    row.guid || ''
                }</span>${matchKeyLine(row)}${correctionLink(row)}</td><td>${fieldLabel(row)}</td><td class="data-value--mono">${valueChange(row)}</td></tr>`,
        ),
    );
}

/**
 * The record column of a report row: the record's name or class name, or the table of item values a
 * skipped sweep kept.
 *
 * @param {P4kChange} row the row
 * @returns {string} the name, empty for a row about a whole kind
 */
function recordName(row) {
    if (row.changeType === 'SWEEP_SKIPPED' && row.className) return t(`table.${row.className}`);
    return row.nameEn || row.className || '';
}

/**
 * The link of a report row to the corrections page (REQ-P4K-108): a `CORRECTED` row shows the
 * record's corrections, any other row of a correctable record opens a new correction of it.
 *
 * @param {P4kChange} row the row
 * @returns {KrtHtml | string} the link, empty for a row without a correctable record
 */
function correctionLink(row) {
    if (!row.guid || !row.kind || row.kind === UNCORRECTABLE_KIND) return '';
    const corrected = row.changeType === 'CORRECTED';
    /** @type {Record<string, string>} */
    const query = { kind: row.kind, guid: row.guid };
    if (!corrected) query.create = 'true';
    return krtHtml`<a class="cell-sub" data-testid="p4k-change-correction" href="${correctionsHref(
        query,
    )}">${t(corrected ? 'showCorrections' : 'correctRecord')}</a>`;
}

/**
 * The key a pledge-dataset entry found its ship type by, as a line below the record (REQ-P4K-087).
 *
 * @param {P4kChange} row the row
 * @returns {KrtHtml | string} the line, empty for a row without a match key
 */
function matchKeyLine(row) {
    return row.matchKey
        ? krtHtml`<span class="cell-sub" data-testid="p4k-change-match-key">${t(
              `matchKey.${row.matchKey}`,
          )}</span>`
        : '';
}

/**
 * The field column of a report row: the column, the review reason or the sweep outcome.
 *
 * @param {P4kChange} row the row
 * @returns {string} the label
 */
function fieldLabel(row) {
    if (!row.fieldName) return '';
    if (row.changeType === 'REVIEW') return t(`reason.${row.fieldName}`);
    if (row.changeType === 'SWEEP_SKIPPED') return t(`sweep.${row.fieldName}`);
    return row.fieldName;
}

/**
 * The value column of a report row: old → new, the counts of a skipped sweep, the unresolved ports
 * and issue codes of an incomplete loadout, the item and the other blueprints of a blueprint
 * conflict, or the sources' status and the override of a contradicting concept-ship override.
 *
 * @param {P4kChange} row the row
 * @returns {string} the text
 */
function valueChange(row) {
    if (row.changeType === 'SWEEP_SKIPPED') {
        return t('sweepCounts')
            .replace('{0}', countText(row.newValue))
            .replace('{1}', countText(row.oldValue));
    }
    if (row.changeType === 'LOADOUT_ISSUES') {
        return t('loadoutIssues')
            .replace('{0}', countText(row.newValue))
            .replace('{1}', row.oldValue || '–');
    }
    if (row.changeType === 'BLUEPRINT_CONFLICT') {
        return t('blueprintConflict')
            .replace('{0}', () => row.oldValue || '–')
            .replace('{1}', () => row.newValue || '–');
    }
    if (row.changeType === 'CONCEPT_OVERRIDE_CONTRADICTED') {
        return t('conceptContradiction')
            .replace('{0}', t(`status.${row.oldValue}`))
            .replace('{1}', t(`override.${row.newValue}`));
    }
    if (row.oldValue == null && row.newValue == null) return '';
    return `${row.oldValue == null ? '∅' : row.oldValue} → ${row.newValue == null ? '∅' : row.newValue}`;
}

function init() {
    const kind = $('krt-p4k-report-kind');
    const type = $('krt-p4k-report-type');
    if (kind instanceof HTMLSelectElement) {
        P4K_KINDS.forEach((k) => kind.add(new Option(t(`kind.${k}`), k)));
        kind.addEventListener('change', () => loadReport(0));
    }
    if (type instanceof HTMLSelectElement) {
        TYPES.forEach((k) => type.add(new Option(t(`type.${k}`), k)));
        type.addEventListener('change', () => loadReport(0));
    }
    const runs = $('krt-p4k-runs');
    if (runs) {
        runs.addEventListener('click', (e) => {
            const target = /** @type {Element | null} */ (e.target);
            const btn = target && target.closest ? target.closest('button[data-run-id]') : null;
            if (btn instanceof HTMLButtonElement) {
                openReport('runs', btn.dataset.runId || '', btn.dataset.runTitle || '');
            }
        });
    }
    bindPager($('krt-p4k-runs-pager'), loadRuns);
    bindPager($('krt-p4k-report-pager'), loadReport);
    const close = $('krt-p4k-report-close');
    if (close) {
        close.addEventListener('click', () => {
            const section = $('krt-p4k-report');
            if (section) section.hidden = true;
            reportTarget = null;
        });
    }
    loadRuns(0);
    reviewWorkspace.init();
    refreshDueBanner();
}

/**
 * Reloads the run list, the review list and the due banner after an APPLY finished.
 */
export function refreshAfterApply() {
    refreshDueBanner();
    loadRuns(runsPage);
    reviewWorkspace.refresh(true);
    if (reportTarget) loadReport(reportPage);
}

if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
} else {
    init();
}
