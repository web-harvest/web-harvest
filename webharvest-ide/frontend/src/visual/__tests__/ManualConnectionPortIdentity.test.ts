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
});
