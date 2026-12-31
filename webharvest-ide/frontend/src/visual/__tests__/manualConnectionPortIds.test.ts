import { describe, expect, it } from '@jest/globals';
import { ConnectionPointsCalculator } from '../ConnectionPointsCalculator';
import {
    MANUAL_DEFAULT_OUTPUT_PORT_ID,
    MANUAL_INPUT_PORT_ID,
    getControlFlowBranchOutputPorts,
    migrateLegacyManualConnectionPortIds,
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

    it('prefers exact port IDs before legacy aliases', () => {
        expect(
            resolveLegacyManualPortId('output-error', {
                nodeType: 'try',
                availablePortIds: getControlFlowBranchOutputPorts('try').map(port => port.id)
            })
        ).toBe('output-error');
        expect(
            resolveLegacyManualPortId('output-default', {
                nodeType: 'case',
                availablePortIds: getControlFlowBranchOutputPorts('case').map(port => port.id)
            })
        ).toBe('output-default');
    });

    it('does not remap a real port ID that matches a legacy alias name', () => {
        expect(
            resolveLegacyManualPortId('output-conditional', {
                availablePortIds: ['output-conditional', 'output-custom-branch']
            })
        ).toBe('output-conditional');
        expect(
            resolveLegacyManualPortId('output-sequential', {
                availablePortIds: ['output-sequential', 'output-default-bottom-center']
            })
        ).toBe('output-sequential');
    });

    it('migrates legacy output-conditional using the source node type', () => {
        expect(
            resolveLegacyManualPortId('output-conditional', { nodeType: 'if' })
        ).toBe('output-true');
        expect(
            resolveLegacyManualPortId('output-conditional', { nodeType: 'case' })
        ).toBe('output-case-1');
    });

    it('rewrites stored legacy endpoint IDs on connection migration', () => {
        const migrated = migrateLegacyManualConnectionPortIds(
            {
                from: 'if-node',
                to: 'target-node',
                fromPortId: 'output-conditional',
                toPortId: 'input-default-left'
            },
            nodeId => (nodeId === 'if-node' ? 'if' : nodeId === 'target-node' ? 'log' : undefined)
        );

        expect(migrated).toEqual({
            from: 'if-node',
            to: 'target-node',
            fromPortId: 'output-true',
            toPortId: MANUAL_INPUT_PORT_ID
        });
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