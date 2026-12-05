/**
 * Assign longest-path layers to a directed graph, treating each strongly
 * connected component as one vertex.
 *
 * Nodes in the same cyclic component share a layer. Collapsing components
 * produces a DAG, so every node receives a finite, deterministic layer even
 * when the input graph contains cycles.
 */
export function computeCycleSafeLayers(
    nodes: Array<{ id: string }>,
    connections: Array<{ from: string; to: string }>,
    executionOrder: Array<{ id: string }>
): Map<string, number> {
    const nodeIds = nodes.map(node => node.id);
    const nodeIdSet = new Set(nodeIds);
    const executionRank = new Map(executionOrder.map((node, index) => [node.id, index]));
    const compareNodes = (left: string, right: string): number => {
        const rankDifference = (executionRank.get(left) ?? Number.MAX_SAFE_INTEGER)
            - (executionRank.get(right) ?? Number.MAX_SAFE_INTEGER);
        return rankDifference || left.localeCompare(right);
    };

    const adjacency = new Map<string, Set<string>>();
    const reverseAdjacency = new Map<string, Set<string>>();
    nodeIds.forEach(id => {
        adjacency.set(id, new Set());
        reverseAdjacency.set(id, new Set());
    });

    connections.forEach(({ from, to }) => {
        if (from === to || !nodeIdSet.has(from) || !nodeIdSet.has(to)) {
            return;
        }
        adjacency.get(from)!.add(to);
        reverseAdjacency.get(to)!.add(from);
    });

    // Iterative Kosaraju pass 1: produce a deterministic finishing order.
    const visited = new Set<string>();
    const finishingOrder: string[] = [];
    const orderedNodeIds = [...nodeIds].sort(compareNodes);

    orderedNodeIds.forEach(startId => {
        if (visited.has(startId)) {
            return;
        }

        visited.add(startId);
        const stack: Array<{ id: string; neighbors: string[]; nextIndex: number }> = [{
            id: startId,
            neighbors: [...adjacency.get(startId)!].sort(compareNodes),
            nextIndex: 0
        }];

        while (stack.length > 0) {
            const frame = stack[stack.length - 1];
            if (frame.nextIndex < frame.neighbors.length) {
                const nextId = frame.neighbors[frame.nextIndex++];
                if (!visited.has(nextId)) {
                    visited.add(nextId);
                    stack.push({
                        id: nextId,
                        neighbors: [...adjacency.get(nextId)!].sort(compareNodes),
                        nextIndex: 0
                    });
                }
            } else {
                finishingOrder.push(frame.id);
                stack.pop();
            }
        }
    });

    // Iterative Kosaraju pass 2: assign each node to its SCC.
    const componentByNode = new Map<string, number>();
    const componentMembers: string[][] = [];

    for (let index = finishingOrder.length - 1; index >= 0; index--) {
        const startId = finishingOrder[index];
        if (componentByNode.has(startId)) {
            continue;
        }

        const componentId = componentMembers.length;
        const members: string[] = [];
        const stack = [startId];
        componentByNode.set(startId, componentId);

        while (stack.length > 0) {
            const currentId = stack.pop()!;
            members.push(currentId);
            const predecessors = [...reverseAdjacency.get(currentId)!].sort(compareNodes).reverse();
            predecessors.forEach(predecessorId => {
                if (!componentByNode.has(predecessorId)) {
                    componentByNode.set(predecessorId, componentId);
                    stack.push(predecessorId);
                }
            });
        }

        componentMembers.push(members);
    }

    // Collapse SCCs into a DAG and compute longest-path layers topologically.
    const componentEdges = componentMembers.map(() => new Set<number>());
    const inDegree = componentMembers.map(() => 0);
    const componentRank = componentMembers.map(members =>
        Math.min(...members.map(id => executionRank.get(id) ?? Number.MAX_SAFE_INTEGER))
    );

    adjacency.forEach((targets, fromId) => {
        const fromComponent = componentByNode.get(fromId)!;
        targets.forEach(toId => {
            const toComponent = componentByNode.get(toId)!;
            if (fromComponent !== toComponent && !componentEdges[fromComponent].has(toComponent)) {
                componentEdges[fromComponent].add(toComponent);
                inDegree[toComponent]++;
            }
        });
    });

    const compareComponents = (left: number, right: number): number =>
        componentRank[left] - componentRank[right] || left - right;
    const ready = componentMembers
        .map((_members, componentId) => componentId)
        .filter(componentId => inDegree[componentId] === 0)
        .sort(compareComponents);
    const componentLayers = componentMembers.map(() => 0);
    let processed = 0;

    while (ready.length > 0) {
        const current = ready.shift()!;
        processed++;

        [...componentEdges[current]].sort(compareComponents).forEach(next => {
            componentLayers[next] = Math.max(componentLayers[next], componentLayers[current] + 1);
            inDegree[next]--;
            if (inDegree[next] === 0) {
                ready.push(next);
                ready.sort(compareComponents);
            }
        });
    }

    // SCC condensation is necessarily acyclic; keep a defensive fallback so
    // malformed internal state cannot leave nodes without a finite layer.
    if (processed !== componentMembers.length) {
        throw new Error('Unable to calculate layout layers for the condensed workflow graph');
    }

    const layers = new Map<string, number>();
    componentByNode.forEach((componentId, nodeId) => {
        layers.set(nodeId, componentLayers[componentId]);
    });
    return layers;
}
