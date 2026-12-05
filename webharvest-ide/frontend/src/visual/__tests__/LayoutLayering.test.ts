import { computeCycleSafeLayers } from '../LayoutLayering';

describe('computeCycleSafeLayers', () => {
    const nodes = (...ids: string[]) => ids.map(id => ({ id }));
    const ordered = (...ids: string[]) => ids.map(id => ({ id }));

    it('preserves longest-path layers for acyclic graphs', () => {
        const result = computeCycleSafeLayers(
            nodes('a', 'b', 'c', 'd', 'e'),
            [
                { from: 'a', to: 'c' },
                { from: 'b', to: 'c' },
                { from: 'd', to: 'e' },
                { from: 'e', to: 'c' }
            ],
            ordered('a', 'b', 'd', 'e', 'c')
        );

        expect(Object.fromEntries(result)).toEqual({
            a: 0,
            b: 0,
            c: 2,
            d: 0,
            e: 1
        });
    });

    it('places a two-node cycle in one layer between its incoming and outgoing paths', () => {
        const result = computeCycleSafeLayers(
            nodes('before', 'left', 'right', 'after'),
            [
                { from: 'before', to: 'left' },
                { from: 'left', to: 'right' },
                { from: 'right', to: 'left' },
                { from: 'right', to: 'after' }
            ],
            ordered('before', 'left', 'right', 'after')
        );

        expect(Object.fromEntries(result)).toEqual({
            before: 0,
            left: 1,
            right: 1,
            after: 2
        });
    });

    it('collapses multi-node cycles and preserves the longest incoming path', () => {
        const result = computeCycleSafeLayers(
            nodes('root', 'branch', 'a', 'b', 'c', 'tail'),
            [
                { from: 'root', to: 'branch' },
                { from: 'branch', to: 'a' },
                { from: 'a', to: 'b' },
                { from: 'b', to: 'c' },
                { from: 'c', to: 'a' },
                { from: 'c', to: 'tail' }
            ],
            ordered('root', 'branch', 'a', 'b', 'c', 'tail')
        );

        expect(Object.fromEntries(result)).toEqual({
            root: 0,
            branch: 1,
            a: 2,
            b: 2,
            c: 2,
            tail: 3
        });
    });

    it('keeps self-loops out of layer depth and includes disconnected nodes', () => {
        const result = computeCycleSafeLayers(
            nodes('self', 'isolated', 'start', 'end'),
            [
                { from: 'self', to: 'self' },
                { from: 'start', to: 'end' }
            ],
            ordered('self', 'isolated', 'start', 'end')
        );

        expect(Object.fromEntries(result)).toEqual({
            self: 0,
            isolated: 0,
            start: 0,
            end: 1
        });
    });

    it('deduplicates repeated edges and returns stable results for repeated calls', () => {
        const graphNodes = nodes('a', 'b', 'c');
        const edges = [
            { from: 'a', to: 'b' },
            { from: 'a', to: 'b' },
            { from: 'b', to: 'a' },
            { from: 'b', to: 'c' }
        ];
        const order = ordered('a', 'b', 'c');

        const first = computeCycleSafeLayers(graphNodes, edges, order);
        const second = computeCycleSafeLayers(graphNodes, [...edges].reverse(), order);

        expect(Object.fromEntries(first)).toEqual({ a: 0, b: 0, c: 1 });
        expect(Object.fromEntries(second)).toEqual(Object.fromEntries(first));
    });
});
