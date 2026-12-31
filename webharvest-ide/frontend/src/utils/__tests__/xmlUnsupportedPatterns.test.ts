import { describe, expect, it } from '@jest/globals';
import { findInterleavedMixedContentElementNames } from '../xmlUnsupportedPatterns';

const namespace = 'http://org.webharvest/schema/2.1/core';

describe('findInterleavedMixedContentElementNames', () => {
    it('returns empty when text precedes child elements only', () => {
        const xml = `<config xmlns="${namespace}"><file><![CDATA[ <open> ]]><loop/></file></config>`;
        expect(findInterleavedMixedContentElementNames(xml)).toEqual([]);
    });

    it('detects trailing text after child elements', () => {
        const xml = `<config xmlns="${namespace}"><file><loop/><![CDATA[ </close> ]]></file></config>`;
        expect(findInterleavedMixedContentElementNames(xml)).toEqual(['file']);
    });

    it('detects text between child elements', () => {
        const xml = `<config xmlns="${namespace}"><file><a/>text<b/></file></config>`;
        expect(findInterleavedMixedContentElementNames(xml)).toEqual(['file']);
    });
});