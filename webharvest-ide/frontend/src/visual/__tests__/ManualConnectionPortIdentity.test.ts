import { ConnectionManager } from '../ConnectionManager';
import { VisualSemanticModelManager } from '../VisualSemanticModelManager';
import { PluginManager } from '../../core/PluginManager';
import type { VisualDesigner } from '../VisualDesigner';

describe('manual connection port identity', () => {
    it('persists exact endpoint port IDs on the canonical connection record', () => {
        const manager = new ConnectionManager();

        const connection = manager.createConnection(
            'source-node',
            'target-node',
            'conditional',
            undefined,
            'output-else',
            'input-default'
        );

        expect(connection).toMatchObject({
            from: 'source-node',
            to: 'target-node',
            type: 'conditional',
            fromPortId: 'output-else',
            toPortId: 'input-default'
        });
        expect(manager.getConnection(connection.id)).toEqual(connection);
    });

    it('keeps endpoint port IDs when exporting and importing connections', () => {
        const source = new ConnectionManager();
        const connection = source.createConnection(
            'source-node',
            'target-node',
            'conditional',
            undefined,
            'output-else',
            'input-default'
        );

        const restored = new ConnectionManager();
        restored.importConnections(source.exportConnections());

        expect(restored.getConnection(connection.id)).toEqual(connection);
    });

    it('keeps legacy connections valid without endpoint port IDs', () => {
        const manager = new ConnectionManager();

        const connection = manager.createConnection('source-node', 'target-node', 'sequential');

        expect(connection.fromPortId).toBeUndefined();
        expect(connection.toPortId).toBeUndefined();
    });

    it('passes the selected endpoint IDs through addManualConnection', () => {
        const connectionManager = new ConnectionManager();
        const nodes = [
            { id: 'source-node', type: 'if', attributes: {}, body: null, children: [] },
            { id: 'target-node', type: 'xpath', attributes: {}, body: null, children: [] }
        ];
        const designer = {
            getAllNodes: () => nodes,
            getNodes: () => nodes,
            connectionManager
        } as unknown as VisualDesigner;
        const semanticManager = new VisualSemanticModelManager(designer, new PluginManager());
        jest.spyOn(semanticManager as any, 'notifyUpdate').mockImplementation(() => {});
        const createConnection = jest.spyOn(connectionManager, 'createConnection');

        semanticManager.addManualConnection(
            'source-node',
            'target-node',
            'output-else',
            'input-default',
            'conditional'
        );

        expect(createConnection).toHaveBeenCalledWith(
            'source-node',
            'target-node',
            'conditional',
            undefined,
            'output-else',
            'input-default'
        );
    });

    it('passes endpoint port IDs into the semantic connection builder', () => {
        const connectionManager = new ConnectionManager();
        const connection = connectionManager.createConnection(
            'source-node',
            'target-node',
            'conditional',
            undefined,
            'output-else',
            'input-default'
        );
        const designer = {
            getAllNodes: () => [],
            getNodes: () => [],
            connectionManager
        } as unknown as VisualDesigner;
        const semanticManager = new VisualSemanticModelManager(designer, new PluginManager());
        const buildConnectionStates = jest.spyOn(semanticManager as any, 'buildConnectionStates')
            .mockReturnValue(new Map());

        semanticManager.buildModel();

        const modelConnections = buildConnectionStates.mock.calls[0]?.[0] as Array<Record<string, unknown>> | undefined;
        expect(modelConnections).toBeDefined();
        expect(modelConnections?.find(item => item.id === connection.id)).toMatchObject({
            fromPortId: 'output-else',
            toPortId: 'input-default'
        });
    });

    it('uses the exact explicitly selected port instead of the automatic center point', () => {
        const designer = { getAllNodes: () => [], getNodes: () => [] } as unknown as VisualDesigner;
        const semanticManager = new VisualSemanticModelManager(designer, new PluginManager());
        const sourcePort = {
            id: 'output-else',
            type: 'output',
            semanticSelection: { isSelected: false, selectedForConnections: [] }
        } as any;
        const targetPort = {
            id: 'input-default',
            type: 'input',
            semanticSelection: { isSelected: false, selectedForConnections: [] }
        } as any;
        (semanticManager as any).connectionPointsCache.set('source-node', [sourcePort]);
        (semanticManager as any).connectionPointsCache.set('target-node', [targetPort]);
        const updateSelection = jest.spyOn(semanticManager as any, 'updateConnectionPointSemanticSelection');

        const selectedSource = (semanticManager as any).selectConnectionPoint(
            { nodeId: 'source-node', connectionPoints: { outputs: [sourcePort], inputs: [] } },
            { nodeId: 'target-node', connectionPoints: { inputs: [targetPort], outputs: [] } },
            'output', new Set(), undefined, [], [], 'connection-1', 'output-else'
        );
        const selectedTarget = (semanticManager as any).selectConnectionPoint(
            { nodeId: 'source-node', connectionPoints: { outputs: [sourcePort], inputs: [] } },
            { nodeId: 'target-node', connectionPoints: { inputs: [targetPort], outputs: [] } },
            'input', new Set(), undefined, [], [], 'connection-1', 'input-default'
        );

        expect(selectedSource).toBe(sourcePort);
        expect(selectedTarget).toBe(targetPort);
        expect(updateSelection).toHaveBeenCalledTimes(2);
    });

    it('rejects a selected port ID that belongs to the opposite direction', () => {
        const designer = { getAllNodes: () => [], getNodes: () => [] } as unknown as VisualDesigner;
        const semanticManager = new VisualSemanticModelManager(designer, new PluginManager());
        const inputPort = { id: 'input-default', type: 'input' } as any;
        (semanticManager as any).connectionPointsCache.set('source-node', [inputPort]);

        const selected = (semanticManager as any).selectConnectionPoint(
            { nodeId: 'source-node', connectionPoints: { outputs: [], inputs: [inputPort] } },
            { nodeId: 'target-node', connectionPoints: { inputs: [], outputs: [] } },
            'output', new Set(), undefined, [], [], 'connection-2', 'input-default'
        );

        expect(selected).toBeNull();
    });


    it('recalculates pending manual connections against their selected DOM anchor IDs', () => {
        const designer = { getAllNodes: () => [], getNodes: () => [] } as unknown as VisualDesigner;
        const semanticManager = new VisualSemanticModelManager(designer, new PluginManager());
        const sourcePort = { id: 'output-else', type: 'output' };
        const targetPort = { id: 'input-default', type: 'input' };
        const connection = {
            connectionId: 'connection-1',
            fromNodeId: 'source-node',
            toNodeId: 'target-node',
            fromPortId: 'output-else',
            toPortId: 'input-default',
            type: 'conditional',
            anchors: {
                from: { nodeId: 'source-node', connectionPointId: 'output-else', position: { x: 0, y: 0 } },
                to: { nodeId: 'target-node', connectionPointId: 'input-default', position: { x: 0, y: 0 } }
            }
        };
        (semanticManager as any).model = {
            workflow: {
                connections: new Map([['connection-1', connection]]),
                allNodes: new Map([
                    ['source-node', { nodeId: 'source-node', connectionPoints: { outputs: [sourcePort], inputs: [] } }],
                    ['target-node', { nodeId: 'target-node', connectionPoints: { outputs: [], inputs: [targetPort] } }]
                ])
            }
        };
        const anchorLookup = { get: jest.fn(() => null) };
        (semanticManager as any).anchorElements = anchorLookup;
        const originalRequestAnimationFrame = globalThis.requestAnimationFrame;
        globalThis.requestAnimationFrame = jest.fn(() => 0);

        try {
            (semanticManager as any)._recalculateSingleConnection('connection-1');
        } finally {
            globalThis.requestAnimationFrame = originalRequestAnimationFrame;
        }

        expect(anchorLookup.get).toHaveBeenNthCalledWith(1, 'source-node/output-else');
        expect(anchorLookup.get).toHaveBeenNthCalledWith(2, 'target-node/input-default');
        expect((semanticManager as any).pendingConnectionsData.get('connection-1')).toMatchObject({
            fromPortId: 'output-else',
            toPortId: 'input-default'
        });
    });

    it('keeps center-anchor fallback for legacy connections during recalculation', () => {
        const designer = { getAllNodes: () => [], getNodes: () => [] } as unknown as VisualDesigner;
        const semanticManager = new VisualSemanticModelManager(designer, new PluginManager());
        const sourceCenter = { id: 'output-center', type: 'output' };
        const targetCenter = { id: 'input-center', type: 'input' };
        const connection = {
            connectionId: 'legacy-connection',
            fromNodeId: 'source-node',
            toNodeId: 'target-node',
            type: 'sequential',
            anchors: {
                from: { nodeId: 'source-node', connectionPointId: 'output-center', position: { x: 0, y: 0 } },
                to: { nodeId: 'target-node', connectionPointId: 'input-center', position: { x: 0, y: 0 } }
            }
        };
        (semanticManager as any).model = {
            workflow: {
                connections: new Map([['legacy-connection', connection]]),
                allNodes: new Map([
                    ['source-node', { nodeId: 'source-node', connectionPoints: { outputs: [sourceCenter], inputs: [] } }],
                    ['target-node', { nodeId: 'target-node', connectionPoints: { outputs: [], inputs: [targetCenter] } }]
                ])
            }
        };
        const anchorLookup = { get: jest.fn(() => null) };
        (semanticManager as any).anchorElements = anchorLookup;
        const originalRequestAnimationFrame = globalThis.requestAnimationFrame;
        globalThis.requestAnimationFrame = jest.fn(() => 0);

        try {
            (semanticManager as any)._recalculateSingleConnection('legacy-connection');
        } finally {
            globalThis.requestAnimationFrame = originalRequestAnimationFrame;
        }

        expect(anchorLookup.get).toHaveBeenNthCalledWith(1, 'source-node/output-center');
        expect(anchorLookup.get).toHaveBeenNthCalledWith(2, 'target-node/input-center');
        expect((semanticManager as any).pendingConnectionsData.get('legacy-connection')).toMatchObject({
            fromPortId: undefined,
            toPortId: undefined
        });
    });

});
