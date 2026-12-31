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

/** Branch output port IDs for multi-output control-flow nodes (empty for standard actions). */
export function getControlFlowBranchOutputPorts(nodeType: string): ManualBranchOutputPort[] {
    const type = nodeType.toLowerCase();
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

/**
 * Map legacy drag-handler / DOM fallbacks to canonical semantic point IDs.
 * Used only when the user-selected ID is already stored on the connection.
 */
export function resolveLegacyManualPortId(portId: string): string {
    switch (portId) {
        case 'input-default-left':
            return MANUAL_INPUT_PORT_ID;
        case 'output-sequential':
            return MANUAL_DEFAULT_OUTPUT_PORT_ID;
        default:
            return portId;
    }
}