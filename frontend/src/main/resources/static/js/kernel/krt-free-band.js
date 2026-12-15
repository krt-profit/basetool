/**
 * Returns the vertical band of the viewport in which an element is not covered by the site's
 * pinned chrome. The root's scroll padding marks that chrome (REQ-UI-041); a modal dialog sits in
 * the top layer above it, so inside one the whole viewport is free.
 *
 * @param {Element} element the element to place or reveal
 * @returns {{ top: number, bottom: number }} the band's top and bottom edge in viewport pixels
 */
export function freeBand(element) {
    if (element.closest('dialog:modal')) {
        return { top: 0, bottom: window.innerHeight };
    }
    const padding = getComputedStyle(document.documentElement);
    return {
        top: parseFloat(padding.scrollPaddingTop) || 0,
        bottom: window.innerHeight - (parseFloat(padding.scrollPaddingBottom) || 0),
    };
}
