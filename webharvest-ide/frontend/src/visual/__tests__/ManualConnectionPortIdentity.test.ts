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

        const modelConnections = buildConnectionStates.mock.calls[0][0] as Array<Record<string, unknown>>;
        expect(modelConnections.find(item => item.id === connection.id)).toMatchObject({
            fromPortId: 'output-else',
            toPortId: 'input-default'
        });
    });
});
