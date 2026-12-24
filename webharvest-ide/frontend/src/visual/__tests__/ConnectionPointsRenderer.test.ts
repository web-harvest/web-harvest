/**
 * Contract tests for the HTML overlay used by ConnectionPointsRenderer.
 */
import { afterEach, beforeEach, describe, expect, it, jest } from '@jest/globals';
import { ConnectionPointsRenderer } from '../ConnectionPointsRenderer';
import type { VisualSemanticModelManager } from '../VisualSemanticModelManager';
import type { ConnectionPoint, Point, Side } from '../VisualSemanticModel';

type NodeState = {
    position: Point;
    connectionPoints: { inputs: ConnectionPoint[]; outputs: ConnectionPoint[] };
};

function point(id: string, type: 'input' | 'output', side: Side, position: Point): ConnectionPoint {
    return {
        id, name: id, side, position, type, connected: false,
        edgePosition: { isOnEdge: true, edgeTolerance: 0, edgeSide: side, edgeCoordinate: 0.5 },
        semanticSelection: {
            isSelected: false, selectedForConnections: [], selectionReason: 'test fixture', priority: 0,
            spatialContext: { pathLength: 0, clearance: 0, avoidsCollisions: true }
        }
    };
}

function node(position: Point): NodeState {
    return {
        position,
        connectionPoints: {
            inputs: [
                point('input-left-center', 'input', 'left', { x: 0, y: 25 }),
                point('input-left-start', 'input', 'left', { x: 0, y: 0 })
            ],
            outputs: [
                point('output-right-center', 'output', 'right', { x: 100, y: 25 }),
                point('output-right-end', 'output', 'right', { x: 100, y: 50 })
            ]
        }
    };
}

describe('ConnectionPointsRenderer', () => {
    let canvas: HTMLDivElement;
    let renderer: ConnectionPointsRenderer;
    let nodes: Map<string, NodeState>;
    let registerAnchor: jest.Mock;
    let recalculate: jest.Mock;
    let modelManager: VisualSemanticModelManager;
    let consoleSpies: jest.SpiedFunction<typeof console.log>[];

    beforeEach(() => {
        canvas = document.createElement('div');
        canvas.style.position = 'relative';
        document.body.appendChild(canvas);
        nodes = new Map([
            ['node-1', node({ x: 100, y: 200 })],
            ['node-2', node({ x: 400, y: 500 })]
        ]);
        registerAnchor = jest.fn();
        recalculate = jest.fn();
        modelManager = { getModel: () => ({ workflow: { allNodes: nodes } }) } as unknown as VisualSemanticModelManager;
        (modelManager as unknown as { registerAnchor: jest.Mock }).registerAnchor = registerAnchor;
        (modelManager as unknown as { recalculateAllPendingConnectionsSync: jest.Mock })
            .recalculateAllPendingConnectionsSync = recalculate;
        renderer = new ConnectionPointsRenderer(
            document.createElementNS('http://www.w3.org/2000/svg', 'svg'),
            modelManager,
            canvas
        );
        consoleSpies = [
            jest.spyOn(console, 'log').mockImplementation(() => undefined),
            jest.spyOn(console, 'warn').mockImplementation(() => undefined),
            jest.spyOn(console, 'error').mockImplementation(() => undefined)
        ];
    });

    afterEach(() => {
        renderer.destroy();
        consoleSpies.forEach(spy => spy.mockRestore());
        canvas.remove();
    });

    it('renders only connectable center points into the HTML overlay', () => {
        renderer.showForNode('node-1');
        const overlay = canvas.querySelector('#connection-points-overlay');
        expect(overlay).not.toBeNull();
        const rendered = overlay!.querySelectorAll<HTMLElement>('.connection-point');
        expect(rendered).toHaveLength(2);
        expect(rendered[0].dataset.pointId).toBe('input-left-center');
        expect(rendered[1].dataset.pointId).toBe('output-right-center');
        expect(rendered[0].dataset.connectable).toBe('true');
        expect(rendered[0].style.left).toBe('100px');
        expect(rendered[0].style.top).toBe('225px');
        expect(registerAnchor).toHaveBeenCalledTimes(2);
        expect(registerAnchor).toHaveBeenCalledWith('node-1', 'input-left-center', rendered[0]);
    });

    it('shows all nodes and hides one node or all nodes', () => {
        renderer.showAllCenterPoints();
        expect(canvas.querySelectorAll('.connection-point')).toHaveLength(4);
        renderer.hideForNode('node-1');
        const remaining = Array.from(canvas.querySelectorAll<HTMLElement>('.connection-point'));
        expect(remaining).toHaveLength(2);
        expect(remaining.every(element => element.dataset.nodeId === 'node-2')).toBe(true);
        renderer.hideAll();
        expect(canvas.querySelectorAll('.connection-point')).toHaveLength(0);
    });

    it('updates highlight styling without changing the anchor position', () => {
        renderer.showForNode('node-1');
        const rendered = canvas.querySelector<HTMLElement>(
            '[data-node-id="node-1"][data-point-id="input-left-center"]'
        )!;
        renderer.highlightPoint('node-1', 'input-left-center');
        expect(rendered.style.backgroundColor).toBe('rgb(239, 68, 68)');
        expect(rendered.style.left).toBe('100px');
        expect(rendered.style.top).toBe('225px');
        renderer.unhighlightPoint('node-1', 'input-left-center');
        expect(rendered.style.backgroundColor).toBe('rgb(59, 130, 246)');
    });

    it('repositions rendered points from the latest semantic model state', () => {
        renderer.showForNode('node-1');
        const rendered = canvas.querySelector<HTMLElement>(
            '[data-node-id="node-1"][data-point-id="output-right-center"]'
        )!;
        expect(rendered.style.left).toBe('200px');
        expect(rendered.style.top).toBe('225px');
        nodes.set('node-1', node({ x: 250, y: 350 }));
        renderer.updatePositions();
        expect(rendered.style.left).toBe('350px');
        expect(rendered.style.top).toBe('375px');
    });

    it('recalculates pending connections after connectable anchors are registered', async () => {
        renderer.showForNode('node-1');
        await Promise.resolve();
        expect(registerAnchor).toHaveBeenCalledTimes(2);
        expect(recalculate).toHaveBeenCalledTimes(1);
    });

    it('shows center points only for the requested node list', () => {
        renderer.showForNodes(['node-2']);
        const rendered = Array.from(canvas.querySelectorAll<HTMLElement>('.connection-point'));
        expect(rendered).toHaveLength(2);
        expect(rendered.every(element => element.dataset.nodeId === 'node-2')).toBe(true);
        expect(rendered.map(element => element.dataset.pointId)).toEqual([
            'input-left-center',
            'output-right-center'
        ]);
    });
});
