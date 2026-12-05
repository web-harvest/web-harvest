const CONFIG_NAMESPACE = 'http://org.webharvest/schema/2.1/core';
const XMLNS_NAMESPACE = 'http://www.w3.org/2000/xmlns/';

type CanonicalNode =
    | { kind: 'element'; name: string; namespace: string | null; attributes: string[]; children: CanonicalNode[] }
    | { kind: 'text'; value: string };

export interface XmlRoundTripComparison {
    equal: boolean;
    firstDifference: string | null;
    unsupportedRootAttributes: string[];
}

function canonicalize(node: Node, isConfigRoot = false): CanonicalNode | null {
    if (node.nodeType === 8 || node.nodeType === 7) {
        return null;
    }

    if (node.nodeType === 3 || node.nodeType === 4) {
        const value = node.nodeValue ?? '';
        const parent = node.parentElement;
        const hasMeaningfulSiblingText = parent
            ? Array.from(parent.childNodes).some(
                sibling => (sibling.nodeType === 3 || sibling.nodeType === 4)
                    && (sibling.nodeValue ?? '').trim() !== ''
            )
            : false;
        if (value.trim() === '' && parent && Array.from(parent.children).length > 0 && !hasMeaningfulSiblingText) {
            return null;
        }
        return { kind: 'text', value };
    }

    if (node.nodeType !== 1) {
        return null;
    }

    const element = node as Element;
    const attributes = isConfigRoot
        ? []
        : Array.from(element.attributes)
            .filter(attribute => attribute.namespaceURI !== XMLNS_NAMESPACE)
            .map(attribute => `${attribute.namespaceURI ?? ''}|${attribute.localName}=${attribute.value}`)
            .sort();

    const children = Array.from(element.childNodes)
        .map(child => canonicalize(child))
        .filter((child): child is CanonicalNode => child !== null);

    return {
        kind: 'element',
        name: element.localName,
        namespace: element.namespaceURI,
        attributes,
        children
    };
}

function firstDifference(left: unknown, right: unknown, path: string): string | null {
    if (Object.is(left, right)) {
        return null;
    }
    if (left === null || right === null || typeof left !== 'object' || typeof right !== 'object') {
        return path;
    }
    if (Array.isArray(left) || Array.isArray(right)) {
        if (!Array.isArray(left) || !Array.isArray(right)) {
            return path;
        }
        if (left.length !== right.length) {
            return `${path}.length`;
        }
        for (let index = 0; index < left.length; index += 1) {
            const difference = firstDifference(left[index], right[index], `${path}[${index}]`);
            if (difference) {
                return difference;
            }
        }
        return null;
    }

    const leftRecord = left as Record<string, unknown>;
    const rightRecord = right as Record<string, unknown>;
    const keys = new Set([...Object.keys(leftRecord), ...Object.keys(rightRecord)]);
    for (const key of keys) {
        if (!(key in leftRecord) || !(key in rightRecord)) {
            return `${path}.${key}`;
        }
        const difference = firstDifference(leftRecord[key], rightRecord[key], `${path}.${key}`);
        if (difference) {
            return difference;
        }
    }
    return null;
}

/**
 * Compares XML workflow structure while ignoring formatting, comments, CDATA
 * representation, attribute order, and root configuration attributes that the
 * Visual Designer's node model does not retain.
 *
 * Unsupported root attributes are returned explicitly rather than silently
 * treated as preserved. The canonical WebHarvest namespace remains part of
 * the structural comparison.
 */
export function compareXmlRoundTrip(originalXml: string, rebuiltXml: string): XmlRoundTripComparison {
    const parser = new DOMParser();
    const originalDocument = parser.parseFromString(originalXml, 'application/xml');
    const rebuiltDocument = parser.parseFromString(rebuiltXml, 'application/xml');

    const originalError = originalDocument.querySelector('parsererror');
    const rebuiltError = rebuiltDocument.querySelector('parsererror');
    if (originalError || rebuiltError) {
        return {
            equal: false,
            firstDifference: originalError ? '$.original.parseError' : '$.rebuilt.parseError',
            unsupportedRootAttributes: []
        };
    }

    const originalRoot = originalDocument.documentElement;
    const rebuiltRoot = rebuiltDocument.documentElement;
    const unsupportedRootAttributes = Array.from(originalRoot.attributes)
        .filter(attribute => !(attribute.name === 'xmlns' && attribute.value === CONFIG_NAMESPACE))
        .map(attribute => attribute.name)
        .sort();

    const originalTree = canonicalize(originalRoot, true);
    const rebuiltTree = canonicalize(rebuiltRoot, true);
    const difference = firstDifference(originalTree, rebuiltTree, '$.config');

    return {
        equal: difference === null,
        firstDifference: difference,
        unsupportedRootAttributes
    };
}
