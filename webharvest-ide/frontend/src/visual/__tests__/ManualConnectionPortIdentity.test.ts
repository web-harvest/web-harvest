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
            'output-false',
            'input-default-top-center'
        );

        expect(connection).toMatchObject({
            from: 'source-node',
            to: 'target-node',
            type: 'conditional',
            fromPortId: 'output-false',
            toPortId: 'input-default-top-center'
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
            'output-false',
            'input-default-top-center'
        );

        const restored = new ConnectionManager();
        restored.importConnections(source.exportConnections());

        expect(restored.getConnection(connection.id)).toEqual(connection);
    });

    it('migrates legacy stored endpoint IDs when importing with node types', () => {
        const json = JSON.stringify({
            connections: [
                {
                    id: 'legacy-conn',
                    from: 'if-node',
                    to: 'target-node',
                    type: 'conditional',
                    fromPortId: 'output-conditional',
                    toPortId: 'input-default-left'
                }
            ]
        });
        const manager = new ConnectionManager();
        manager.importConnections(json, {
            resolveNodeType: nodeId =>
                nodeId === 'if-node' ? 'if' : nodeId === 'target-node' ? 'log' : undefined
        });

        expect(manager.getConnection('legacy-conn')).toMatchObject({
            fromPortId: 'output-true',
            toPortId: 'input-default-top-center'
        });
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
            'output-false',
            'input-default-top-center',
            'conditional'
        );

        expect(createConnection).toHaveBeenCalledWith(
            'source-node',
            'target-node',
            'conditional',
            undefined,
            'output-false',
            'input-default-top-center'
        );
    });

    it('passes endpoint port IDs into the semantic connection builder', () => {
        const connectionManager = new ConnectionManager();
        const connection = connectionManager.createConnection(
            'source-node',
            'target-node',
            'conditional',
            undefined,
            'output-false',
            'input-default-top-center'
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
            fromPortId: 'output-false',
            toPortId: 'input-default-top-center'
        });
    });

    it('uses the exact explicitly selected port instead of the automatic center point', () => {
        const designer = { getAllNodes: () => [], getNodes: () => [] } as unknown as VisualDesigner;
        const semanticManager = new VisualSemanticModelManager(designer, new PluginManager());
        const sourcePort = {
            id: 'output-false',
            type: 'output',
            semanticSelection: { isSelected: false, selectedForConnections: [] }
        } as any;
        const targetPort = {
            id: 'input-default-top-center',
            type: 'input',
            semanticSelection: { isSelected: false, selectedForConnections: [] }
        } as any;
        (semanticManager as any).connectionPointsCache.set('source-node', [sourcePort]);
        (semanticManager as any).connectionPointsCache.set('target-node', [targetPort]);
        const updateSelection = jest.spyOn(semanticManager as any, 'updateConnectionPointSemanticSelection');

        const selectedSource = (semanticManager as any).selectConnectionPoint(
            { nodeId: 'source-node', connectionPoints: { outputs: [sourcePort], inputs: [] } },
            { nodeId: 'target-node', connectionPoints: { inputs: [targetPort], outputs: [] } },
            'output', new Set(), undefined, [], [], 'connection-1', 'output-false'
        );
        const selectedTarget = (semanticManager as any).selectConnectionPoint(
            { nodeId: 'source-node', connectionPoints: { outputs: [sourcePort], inputs: [] } },
            { nodeId: 'target-node', connectionPoints: { inputs: [targetPort], outputs: [] } },
            'input', new Set(), undefined, [], [], 'connection-1', 'input-default-top-center'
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
        const sourcePort = { id: 'output-false', type: 'output' };
        const targetPort = { id: 'input-default-top-center', type: 'input' };
        const connection = {
            connectionId: 'connection-1',
            fromNodeId: 'source-node',
            toNodeId: 'target-node',
            fromPortId: 'output-false',
            toPortId: 'input-default-top-center',
            type: 'conditional',
            anchors: {
                from: { nodeId: 'source-node', connectionPointId: 'output-false', position: { x: 0, y: 0 } },
                to: { nodeId: 'target-node', connectionPointId: 'input-default-top-center', position: { x: 0, y: 0 } }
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

        expect(anchorLookup.get).toHaveBeenNthCalledWith(1, 'source-node/output-false');
        expect(anchorLookup.get).toHaveBeenNthCalledWith(2, 'target-node/input-default-top-center');
        expect((semanticManager as any).pendingConnectionsData.get('connection-1')).toMatchObject({
            fromPortId: 'output-false',
            toPortId: 'input-default-top-center'
        });
    });

    it('resolves legacy stored port IDs to the canonical manual contract', () => {
        const designer = { getAllNodes: () => [], getNodes: () => [] } as unknown as VisualDesigner;
        const semanticManager = new VisualSemanticModelManager(designer, new PluginManager());
        const legacyInput = {
            id: 'input-default-top-center',
            type: 'input',
            semanticSelection: { isSelected: false, selectedForConnections: [] }
        } as any;
        (semanticManager as any).connectionPointsCache.set('target-node', [legacyInput]);

        const resolved = (semanticManager as any).selectConnectionPoint(
            { nodeId: 'source-node', connectionPoints: { outputs: [], inputs: [] } },
            { nodeId: 'target-node', connectionPoints: { inputs: [legacyInput], outputs: [] } },
            'input', new Set(), undefined, [], [], 'legacy-conn', 'input-default-left'
        );

        expect(resolved).toBe(legacyInput);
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
