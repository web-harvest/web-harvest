/**
 * Visible PortSystem anchors must reference live DOM nodes after handler setup clones ports.
 */

import { describe, it, expect } from '@jest/globals';
import { VisualDesigner } from '../VisualDesigner';
import { VisualSemanticModelManager } from '../VisualSemanticModelManager';
import { PluginManager } from '../../core/PluginManager';
import type { VisualNode } from '../../types';
import { getControlFlowBranchOutputPorts, MANUAL_INPUT_PORT_ID } from '../manualConnectionPortIds';

const resetDom = () => {
    document.body.innerHTML = '<div id="canvas-area" style="width:800px;height:600px"></div>';
};

const createNode = (id: string, type: string): VisualNode => ({
    id,
    type,
    attributes: {},
    body: null,
    children: [],
    position: { x: 120, y: 120 },
});

const branchPortIdsForType = (type: string): string[] => [
    MANUAL_INPUT_PORT_ID,
    ...getControlFlowBranchOutputPorts(type).map(port => port.id),
];

describe('VisualDesigner visible port anchors', () => {
    it.each(['if', 'case', 'try'])(
        'keeps registered anchors connected in the DOM for %s nodes after port handler setup',
        (type) => {
            resetDom();
            const designer = new VisualDesigner('canvas-area');
            designer.setPluginManager(new PluginManager());
            const nodeId = `node-${type}`;
            designer.loadNodes([createNode(nodeId, type)]);

            const modelManager = (designer as { modelManager?: VisualSemanticModelManager }).modelManager;
            expect(modelManager).toBeTruthy();

            const anchorElements = (modelManager as unknown as { anchorElements: Map<string, HTMLElement> })
                .anchorElements;
            const expectedPortIds = branchPortIdsForType(type);

            for (const portId of expectedPortIds) {
                const key = `${nodeId}/${portId}`;
                const anchor = anchorElements.get(key);
                expect(anchor).toBeTruthy();
                expect(anchor!.isConnected).toBe(true);
                expect(anchor!.dataset.portId).toBe(portId);
            }
        }
    );

    it('removes port anchor entries when a node is deleted', () => {
        resetDom();
        const designer = new VisualDesigner('canvas-area');
        designer.setPluginManager(new PluginManager());
        const nodeId = 'node-if-removable';
        designer.loadNodes([createNode(nodeId, 'if')]);

        const modelManager = (designer as { modelManager?: VisualSemanticModelManager }).modelManager;
        expect(modelManager).toBeTruthy();

        const anchorElements = (modelManager as unknown as { anchorElements: Map<string, HTMLElement> })
            .anchorElements;
        expect([...anchorElements.keys()].some(key => key.startsWith(`${nodeId}/`))).toBe(true);

        designer.removeNode(nodeId);

        expect([...anchorElements.keys()].some(key => key.startsWith(`${nodeId}/`))).toBe(false);
    });

    it('removes port anchor entries when deleting the node via keyboard', () => {
        resetDom();
        const designer = new VisualDesigner('canvas-area');
        designer.setPluginManager(new PluginManager());
        const nodeId = 'node-keyboard-delete';
        designer.loadNodes([createNode(nodeId, 'if')]);
        designer.selectNode(nodeId);

        const modelManager = (designer as { modelManager?: VisualSemanticModelManager }).modelManager;
        expect(modelManager).toBeTruthy();

        const anchorElements = (modelManager as unknown as { anchorElements: Map<string, HTMLElement> })
            .anchorElements;
        expect([...anchorElements.keys()].some(key => key.startsWith(`${nodeId}/`))).toBe(true);

        designer.handleKeyboard({ key: 'Delete' });

        expect([...anchorElements.keys()].some(key => key.startsWith(`${nodeId}/`))).toBe(false);
    });
});