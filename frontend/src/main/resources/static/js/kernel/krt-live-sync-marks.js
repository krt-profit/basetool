/**
 * Marks tell from when the state a page or a part of it shows is (REQ-FE-015). The server takes one
 * before it reads anything for a request: a page carries it in its head, a background answer in a
 * header. `<instance>.<ticks>`: marks of one server instance are ordered by their ticks, others
 * cannot be compared.
 */

const MARK_HEADER = 'X-Live-Sync-Mark';
const MARK_ATTRIBUTE = 'data-live-sync-mark';

/**
 * Tells whether a mark lies at or after another one.
 *
 * @param {string | null | undefined} mark the mark
 * @param {string | null | undefined} start the other one
 * @returns {boolean} false also when the two cannot be compared
 */
export function isSince(mark, start) {
    if (!mark || !start) return false;
    const [instance, ticks] = mark.split('.');
    const [startInstance, startTicks] = start.split('.');
    return instance === startInstance && Number(ticks) >= Number(startTicks);
}

/** @returns {string | null} the mark of the page, or null when its head carries none */
export function pageMark() {
    const meta = document.querySelector('meta[name="krt-live-sync-mark"]');
    return meta?.getAttribute('content') || null;
}

/**
 * Reads the mark of a background answer.
 *
 * @param {Response} response the answer
 * @returns {string | null} its mark, or null when it carries none
 */
export function answerMark(response) {
    return response.headers?.get?.(MARK_HEADER) || null;
}

/**
 * Writes a mark onto a container whose content was replaced. Without one the older mark stays.
 *
 * @param {Element} container the container
 * @param {string | null} mark the mark of the answer it shows
 */
export function markPart(container, mark) {
    if (mark) container.setAttribute(MARK_ATTRIBUTE, mark);
}

/**
 * Finds the oldest mark among parts of the page. A part that was not drawn in by itself has the
 * mark of what it came with.
 *
 * @param {string[]} selectors the selectors of the parts
 * @returns {string | null} the mark, the page's without a part, null when two cannot be compared
 */
export function oldestPartMark(selectors) {
    const marks = selectors
        .flatMap((selector) => [...document.querySelectorAll(selector)])
        .map(
            (part) =>
                part.closest(`[${MARK_ATTRIBUTE}]`)?.getAttribute(MARK_ATTRIBUTE) || pageMark(),
        );
    return marks.length > 0 ? oldestMark(marks) : pageMark();
}

/**
 * Finds the oldest of some marks.
 *
 * @param {(string | null)[]} marks the marks, at least one
 * @returns {string | null} the oldest, or null when one is missing or two cannot be compared
 */
export function oldestMark(marks) {
    return marks.reduce((oldest, mark) => {
        if (isSince(mark, oldest)) return oldest;
        return isSince(oldest, mark) ? mark : null;
    });
}
