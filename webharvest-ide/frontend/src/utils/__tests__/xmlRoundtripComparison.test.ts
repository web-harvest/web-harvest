import { describe, expect, it } from '@jest/globals';
import { compareXmlRoundTrip } from '../xmlRoundtripComparison';

const namespace = 'http://org.webharvest/schema/2.1/core';

describe('compareXmlRoundTrip', () => {
    it('ignores XML formatting, comments, CDATA representation and attribute order', () => {
        const original = `<?xml version="1.0"?>
            <config xmlns="${namespace}">
                <!-- editor note -->
                <var name="value" enabled="true"><![CDATA[hello]]></var>
            </config>`;
        const rebuilt = `<config xmlns="${namespace}"><var enabled="true" name="value">hello</var></config>`;

        expect(compareXmlRoundTrip(original, rebuilt)).toEqual({
            equal: true,
            firstDifference: null,
            unsupportedRootAttributes: []
        });
    });

    it('reports root configuration attributes that the visual node model cannot retain', () => {
        const original = `<config xmlns="${namespace}" charset="ISO-8859-1"><var name="x">1</var></config>`;
        const rebuilt = `<config xmlns="${namespace}"><var name="x">1</var></config>`;

        expect(compareXmlRoundTrip(original, rebuilt)).toEqual({
            equal: true,
            firstDifference: null,
            unsupportedRootAttributes: ['charset']
        });
    });

    it('detects workflow text changes instead of collapsing meaningful whitespace', () => {
        const original = `<config xmlns="${namespace}"><var name="x"> value </var></config>`;
        const rebuilt = `<config xmlns="${namespace}"><var name="x">value</var></config>`;

        const result = compareXmlRoundTrip(original, rebuilt);
        expect(result.equal).toBe(false);
        expect(result.firstDifference).toContain('children');
    });

    it('preserves whitespace around elements in mixed text content', () => {
        const original = `<config xmlns="${namespace}"><description>before <emphasis/> after</description></config>`;
        const rebuilt = `<config xmlns="${namespace}"><description>before<emphasis/>after</description></config>`;

        expect(compareXmlRoundTrip(original, rebuilt).equal).toBe(false);
    });

    it('detects a changed workflow attribute', () => {
        const original = `<config xmlns="${namespace}"><http method="GET"/></config>`;
        const rebuilt = `<config xmlns="${namespace}"><http method="POST"/></config>`;

        expect(compareXmlRoundTrip(original, rebuilt).equal).toBe(false);
    });

    it('detects a changed root namespace', () => {
        const original = '<config xmlns="urn:legacy"><var name="x"/></config>';
        const rebuilt = `<config xmlns="${namespace}"><var name="x"/></config>`;

        expect(compareXmlRoundTrip(original, rebuilt).equal).toBe(false);
    });
 
    it('does not report namespace declarations as unsupported root configuration attributes', () => {
        const original = `<config xmlns="${namespace}" xmlns:metadata="urn:example:metadata"><var name="x"/></config>`;
        const rebuilt = `<config xmlns="${namespace}"><var name="x"/></config>`;

        expect(compareXmlRoundTrip(original, rebuilt)).toEqual({
            equal: true,
            firstDifference: null,
            unsupportedRootAttributes: []
        });
    });

});
