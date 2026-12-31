import { describe, expect, it } from '@jest/globals';
import { ConnectionPointsCalculator } from '../ConnectionPointsCalculator';
import {
    MANUAL_DEFAULT_OUTPUT_PORT_ID,
    MANUAL_INPUT_PORT_ID,
    getControlFlowBranchOutputPorts,
    resolveLegacyManualPortId
} from '../manualConnectionPortIds';

describe('manual connection port ID contract', () => {
    it('lists branch outputs for if, case/switch, and try', () => {
        expect(getControlFlowBranchOutputPorts('if').map(p => p.id)).toEqual([
            'output-true',
            'output-false'
        ]);
        expect(getControlFlowBranchOutputPorts('case').map(p => p.id)).toEqual([
            'output-case-1',
            'output-case-2',
            'output-default'
        ]);
        expect(getControlFlowBranchOutputPorts('try').map(p => p.id)).toEqual([
            'output-success',
            'output-error'
        ]);
    });

    it('maps legacy drag fallbacks to canonical IDs', () => {
        expect(resolveLegacyManualPortId('input-default-left')).toBe(MANUAL_INPUT_PORT_ID);
        expect(resolveLegacyManualPortId('output-sequential')).toBe(MANUAL_DEFAULT_OUTPUT_PORT_ID);
        expect(resolveLegacyManualPortId('output-false')).toBe('output-false');
    });

    it('adds matching semantic points for visible if branch handles', () => {
        const calculator = new ConnectionPointsCalculator();
        const points = calculator.calculate(
            { id: 'if-1', type: 'if', attributes: {}, body: null, children: [] },
            null,
            { x: 0, y: 0 },
            { width: 200, height: 120 }
        );

        const outputIds = points.filter(p => p.type === 'output').map(p => p.id);
        expect(outputIds).toEqual(expect.arrayContaining(['output-true', 'output-false']));
        expect(points.some(p => p.id === MANUAL_INPUT_PORT_ID)).toBe(true);
    });
});