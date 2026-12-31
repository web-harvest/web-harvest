/**
 * Detects XML constructs the Visual Designer node model cannot round-trip.
 * The model stores direct text/CDATA as a single optional `body` emitted before
 * child elements; interleaved text and element siblings cannot be preserved.
 */

const TEXT_NODE = 3;
const CDATA_SECTION_NODE = 4;
const ELEMENT_NODE = 1;

function hasNonWhitespaceTextNode(node: ChildNode): boolean {
    if (node.nodeType !== TEXT_NODE && node.nodeType !== CDATA_SECTION_NODE) {
        return false;
    }
    return (node.nodeValue ?? '').trim().length > 0;
}

/**
 * Returns true when an element has non-whitespace text/CDATA both before its
 * first element child and after its last element child, or between element children.
 */
export function elementHasInterleavedTextAndChildren(element: Element): boolean {
    const childNodes = Array.from(element.childNodes);
    const elementIndices = childNodes
        .map((node, index) => (node.nodeType === ELEMENT_NODE ? index : -1))
        .filter(index => index >= 0);

    if (elementIndices.length === 0) {
        return false;
    }

    const firstElement = elementIndices[0];
    const lastElement = elementIndices[elementIndices.length - 1];

    for (let index = 0; index < childNodes.length; index += 1) {
        const node = childNodes[index];
        if (!hasNonWhitespaceTextNode(node)) {
            continue;
        }
        if (index > firstElement && index < lastElement) {
            return true;
        }
        if (index > lastElement) {
            return true;
        }
    }

    return false;
}

/**
 * Collects local names of elements in the given XML that use interleaved
 * text/CDATA and child elements the Visual Designer cannot preserve.
 */
export function findInterleavedMixedContentElementNames(xml: string): string[] {
    const doc = new DOMParser().parseFromString(xml, 'application/xml');
    if (doc.querySelector('parsererror')) {
        return [];
    }

    const matches: string[] = [];
    const visit = (element: Element): void => {
        if (elementHasInterleavedTextAndChildren(element)) {
            matches.push(element.localName);
        }
        for (let index = 0; index < element.children.length; index += 1) {
            visit(element.children[index]);
        }
    };
    visit(doc.documentElement);
    return [...new Set(matches)].sort();
}