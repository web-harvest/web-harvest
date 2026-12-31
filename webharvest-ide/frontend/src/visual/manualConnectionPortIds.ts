/**
 * Canonical DOM ↔ semantic connection point IDs for manual (drag) connections.
 * Visible PortSystem handles use these IDs; ConnectionPointsCalculator emits matching points.
 */

export const MANUAL_INPUT_PORT_ID = 'input-default-top-center';
export const MANUAL_DEFAULT_OUTPUT_PORT_ID = 'output-default-bottom-center';

export interface ManualBranchOutputPort {
    id: string;
    label: string;
}

const IF_BRANCH_OUTPUTS: ManualBranchOutputPort[] = [
    { id: 'output-true', label: 'true' },
    { id: 'output-false', label: 'false' }
];

const CASE_BRANCH_OUTPUTS: ManualBranchOutputPort[] = [
    { id: 'output-case-1', label: 'case 1' },
    { id: 'output-case-2', label: 'case 2' },
    { id: 'output-default', label: 'default' }
];

const TRY_BRANCH_OUTPUTS: ManualBranchOutputPort[] = [
    { id: 'output-success', label: 'success' },
    { id: 'output-error', label: 'error' }
];

const CANONICAL_MANUAL_PORT_IDS = new Set<string>([
    MANUAL_INPUT_PORT_ID,
    MANUAL_DEFAULT_OUTPUT_PORT_ID,
    ...IF_BRANCH_OUTPUTS.map(port => port.id),
    ...CASE_BRANCH_OUTPUTS.map(port => port.id),
    ...TRY_BRANCH_OUTPUTS.map(port => port.id)
]);

/** Branch output port IDs for multi-output control-flow nodes (empty for standard actions). */
export function getControlFlowBranchOutputPorts(nodeType: string | undefined): ManualBranchOutputPort[] {
    const type = (nodeType ?? '').toLowerCase();
    switch (type) {
        case 'if':
            return [...IF_BRANCH_OUTPUTS];
        case 'case':
        case 'switch':
            return [...CASE_BRANCH_OUTPUTS];
        case 'try':
            return [...TRY_BRANCH_OUTPUTS];
        default:
            return [];
    }
}

export function isCanonicalManualPortId(portId: string): boolean {
    return CANONICAL_MANUAL_PORT_IDS.has(portId);
}

export function getManualOutputPortIdsForNodeType(nodeType: string | undefined): string[] {
    const branches = getControlFlowBranchOutputPorts(nodeType);
    if (branches.length > 0) {
        return branches.map(port => port.id);
    }
    return [MANUAL_DEFAULT_OUTPUT_PORT_ID];
}

export interface LegacyManualPortResolutionContext {
    nodeType?: string;
    direction?: 'input' | 'output';
    availablePortIds?: readonly string[];
}

/**
 * Map legacy drag-handler / DOM fallbacks to canonical semantic point IDs.
 * Prefers an exact port ID match on the node before applying legacy aliases.
 */
export function resolveLegacyManualPortId(
    portId: string,
    context?: LegacyManualPortResolutionContext
): string {
    if (context?.availablePortIds?.includes(portId)) {
        return portId;
    }
    if (isCanonicalManualPortId(portId)) {
        return portId;
    }

    switch (portId) {
        case 'input-default-left':
            return MANUAL_INPUT_PORT_ID;
        case 'output-sequential':
            return MANUAL_DEFAULT_OUTPUT_PORT_ID;
        case 'output-conditional': {
            const branches = getControlFlowBranchOutputPorts(context?.nodeType ?? '');
            return branches[0]?.id ?? MANUAL_DEFAULT_OUTPUT_PORT_ID;
        }
        default:
            return portId;
    }
}

export interface ManualConnectionPortMigrationTarget {
    from?: string;
    to?: string;
    fromPortId?: string;
    toPortId?: string;
}

/** Rewrite stored legacy endpoint IDs on import or model rebuild. */
export function migrateLegacyManualConnectionPortIds<T extends ManualConnectionPortMigrationTarget>(
    connection: T,
    resolveNodeType: (nodeId: string) => string | undefined
): T {
    if (connection.fromPortId === undefined && connection.toPortId === undefined) {
        return connection;
    }

    const fromType = connection.from ? resolveNodeType(connection.from) : undefined;
    const toType = connection.to ? resolveNodeType(connection.to) : undefined;

    const fromPortId =
        connection.fromPortId === undefined
            ? undefined
            : resolveLegacyManualPortId(connection.fromPortId, {
                  nodeType: fromType,
                  direction: 'output',
                  availablePortIds: fromType
                      ? getManualOutputPortIdsForNodeType(fromType)
                      : undefined
              });

    const toPortId =
        connection.toPortId === undefined
            ? undefined
            : resolveLegacyManualPortId(connection.toPortId, {
                  nodeType: toType,
                  direction: 'input',
                  availablePortIds: toType ? [MANUAL_INPUT_PORT_ID] : undefined
              });

    if (fromPortId === connection.fromPortId && toPortId === connection.toPortId) {
        return connection;
    }

    return { ...connection, fromPortId, toPortId };
}