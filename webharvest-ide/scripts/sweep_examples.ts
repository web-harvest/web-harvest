#!/usr/bin/env tsx
import { promises as fs } from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';
import { JSDOM } from 'jsdom';
import { XMLParser } from '../frontend/src/visual/XMLParser';
import { XMLGenerator } from '../frontend/src/visual/XMLGenerator';
import { trimLeadingNoise, stripVisualDesignerMetadata } from '../frontend/src/utils/xmlSanitizer';

const { window } = new JSDOM('<!doctype html><html></html>');
(globalThis as any).DOMParser = window.DOMParser;
(globalThis as any).Node = window.Node;

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const EXAMPLES_DIR = path.resolve(__dirname, '../src/main/resources/webapp/examples');

interface SweepResult {
    file: string;
    mismatched: boolean;
    warnings: string[];
    differences: string[];
}

function significantChildren(parent: Node): Node[] {
    const children = Array.from(parent.childNodes);
    const hasElementChildren = children.some(child => child.nodeType === window.Node.ELEMENT_NODE);
    const hasMeaningfulText = children.some(
        child => child.nodeType === window.Node.TEXT_NODE && Boolean((child.nodeValue || '').trim())
    );

    return children.filter(child => {
        if (child.nodeType === window.Node.COMMENT_NODE) {
            return false;
        }
        if (
            hasElementChildren &&
            !hasMeaningfulText &&
            child.nodeType === window.Node.TEXT_NODE &&
            !(child.nodeValue || '').trim()
        ) {
            return false;
        }
        return true;
    });
}

function nodeLabel(node: Node, index: number): string {
    if (node.nodeType === window.Node.ELEMENT_NODE) {
        const element = node as Element;
        return `${element.tagName}[${index + 1}]`;
    }
    return `node()[${index + 1}]`;
}

function describeDifferences(originalXml: string, regeneratedXml: string, limit = 8): string[] {
    const domParser = new window.DOMParser();
    const originalDocument = domParser.parseFromString(originalXml, 'text/xml');
    const regeneratedDocument = domParser.parseFromString(regeneratedXml, 'text/xml');

    const parseError = (document: Document) => document.querySelector('parsererror')?.textContent;
    const originalError = parseError(originalDocument);
    const regeneratedError = parseError(regeneratedDocument);
    if (originalError || regeneratedError) {
        return [
            `XML parse error: original=${originalError || 'none'}; regenerated=${regeneratedError || 'none'}`
        ];
    }

    const differences: string[] = [];
    const compare = (left: Node | undefined, right: Node | undefined, currentPath: string): void => {
        if (differences.length >= limit) {
            return;
        }
        if (!left || !right) {
            differences.push(
                `${currentPath}: ${left ? 'unexpected original node' : 'missing regenerated node'}`
            );
            return;
        }

        const leftIsElement = left.nodeType === window.Node.ELEMENT_NODE;
        const rightIsElement = right.nodeType === window.Node.ELEMENT_NODE;
        const leftIsText = left.nodeType === window.Node.TEXT_NODE || left.nodeType === window.Node.CDATA_SECTION_NODE;
        const rightIsText = right.nodeType === window.Node.TEXT_NODE || right.nodeType === window.Node.CDATA_SECTION_NODE;

        if (leftIsElement !== rightIsElement || leftIsText !== rightIsText) {
            differences.push(`${currentPath}: node kind changed (${left.nodeType} → ${right.nodeType})`);
            return;
        }

        if (leftIsElement && rightIsElement) {
            const leftElement = left as Element;
            const rightElement = right as Element;
            if (leftElement.tagName !== rightElement.tagName) {
                differences.push(`${currentPath}: element name ${JSON.stringify(leftElement.tagName)} → ${JSON.stringify(rightElement.tagName)}`);
            }
            if (leftElement.namespaceURI !== rightElement.namespaceURI) {
                differences.push(`${currentPath}/@namespace: ${JSON.stringify(leftElement.namespaceURI)} → ${JSON.stringify(rightElement.namespaceURI)}`);
            }

            const attributes = (element: Element) => new Map(
                Array.from(element.attributes).map(attribute => [
                    `${attribute.namespaceURI || ''}|${attribute.name}`,
                    attribute.value
                ])
            );
            const leftAttributes = attributes(leftElement);
            const rightAttributes = attributes(rightElement);
            const attributeNames = [...new Set([...leftAttributes.keys(), ...rightAttributes.keys()])].sort();
            for (const name of attributeNames) {
                if (leftAttributes.get(name) !== rightAttributes.get(name)) {
                    differences.push(
                        `${currentPath}/@${name.split('|').pop()}: ${JSON.stringify(leftAttributes.get(name))} → ${JSON.stringify(rightAttributes.get(name))}`
                    );
                    if (differences.length >= limit) return;
                }
            }

            const leftChildren = significantChildren(leftElement);
            const rightChildren = significantChildren(rightElement);
            const count = Math.max(leftChildren.length, rightChildren.length);
            for (let index = 0; index < count && differences.length < limit; index += 1) {
                const leftChild = leftChildren[index];
                const rightChild = rightChildren[index];
                const child = leftChild || rightChild!;
                const childPath = `${currentPath}/${nodeLabel(child, index)}`;
                compare(leftChild, rightChild, childPath);
            }
            return;
        }

        if (leftIsText && rightIsText) {
            const leftValue = left.nodeValue || '';
            const rightValue = right.nodeValue || '';
            if (leftValue !== rightValue) {
                differences.push(`${currentPath}/text(): ${JSON.stringify(leftValue)} → ${JSON.stringify(rightValue)}`);
            }
            return;
        }

        if (left.nodeType !== right.nodeType || left.nodeValue !== right.nodeValue) {
            differences.push(`${currentPath}: node value ${JSON.stringify(left.nodeValue)} → ${JSON.stringify(right.nodeValue)}`);
        }
    };

    compare(originalDocument.documentElement, regeneratedDocument.documentElement, '/config[1]');
    return differences;
}

async function sweepExample(file: string): Promise<SweepResult> {
    const absolutePath = path.join(EXAMPLES_DIR, file);
    const original = await fs.readFile(absolutePath, 'utf-8');
    const sanitized = trimLeadingNoise(original);

    const parser = new XMLParser();
    const nodes = parser.parse(sanitized);

    const generator = new XMLGenerator();
    const regeneratedBody = generator.generate(nodes, {
        indentLevel: 1,
        includeLayoutMetadata: true,
        metadataComment: 'Generated by WebHarvest sweeper'
    });
    // Match VisualDesigner.generateXML(): it always emits the core default namespace.
    // The sweep must compare the same document shape as the actual IDE export.
    const rebuilt = `<?xml version="1.0" encoding="UTF-8"?>\\n<config xmlns="http://org.webharvest/schema/2.1/core">\\n${regeneratedBody}\\n</config>`;

    const comparableOriginal = stripVisualDesignerMetadata(trimLeadingNoise(original));
    const comparableRebuilt = stripVisualDesignerMetadata(trimLeadingNoise(rebuilt));
    const differences = describeDifferences(comparableOriginal, comparableRebuilt);
    const warnings = parser.getLegacyNotices().map((notice) =>
        `Converted <${notice.legacyTag}> to <${notice.replacement}>${notice.message ? ` – ${notice.message}` : ''}`
    );

    return {
        file,
        mismatched: differences.length > 0,
        warnings,
        differences
    };
}

async function sweepExamples(): Promise<void> {
    const files = (await fs.readdir(EXAMPLES_DIR)).filter((filename) => filename.endsWith('.xml'));
    const results = await Promise.all(files.map((file) => sweepExample(file)));

    let mismatches = 0;
    results.forEach((result) => {
        if (result.warnings.length > 0) {
            console.warn(`⚠️  ${result.file}`);
            result.warnings.forEach((warning) => console.warn(`   • ${warning}`));
        }
        if (result.mismatched) {
            mismatches += 1;
            console.error(`❌ Round-trip mismatch detected for ${result.file}`);
            result.differences.forEach(difference => console.error(`   ↳ ${difference}`));
        } else {
            console.log(`✅ ${result.file}`);
        }
    });

    if (mismatches > 0) {
        console.error(`\n${mismatches} file(s) failed the round-trip check.`);
        process.exitCode = 1;
    } else {
        console.log('\nAll examples passed round-trip validation.');
    }
}

void sweepExamples();
