import { formatNumber } from '/js/kernel/krt-number-format.js';

/**
 * Formats a row count of an import with the thousands separator of the page language.
 *
 * @param {number | string | null | undefined} count the count
 * @returns {string} the text, `0` without a count
 */
export function countText(count) {
    return formatNumber(count || 0, 0, document.documentElement.lang);
}
