import { expect, test } from '@playwright/test';

test.beforeEach(async ({ page }) => {
    await page.addInitScript(() => {
        let value = '';
        const editor = {
            getValue: () => value,
            setValue: (nextValue: string) => { value = nextValue; },
            onDidChangeModelContent: () => undefined,
            layout: () => undefined,
            dispose: () => undefined,
            updateOptions: () => undefined,
        };

        Object.defineProperty(window, 'monaco', {
            configurable: true,
            value: { editor: { create: () => editor } },
        });

        class OfflineWebSocket {
            static readonly CONNECTING = 0;
            static readonly OPEN = 1;
            static readonly CLOSING = 2;
            static readonly CLOSED = 3;
            readonly url: string;
            readyState = OfflineWebSocket.CONNECTING;
            onopen: ((event: Event) => void) | null = null;
            onmessage: ((event: MessageEvent) => void) | null = null;
            onerror: ((event: Event) => void) | null = null;
            onclose: ((event: CloseEvent) => void) | null = null;
            constructor(url: string | URL) {
                this.url = String(url);
                queueMicrotask(() => {
                    this.readyState = OfflineWebSocket.OPEN;
                    this.onopen?.(new Event('open'));
                });
            }
            send(_data: string): void {}
            close(): void {
                this.readyState = OfflineWebSocket.CLOSED;
                this.onclose?.(new CloseEvent('close', { code: 1000, wasClean: true }));
            }
        }

        Object.defineProperty(window, 'WebSocket', {
            configurable: true,
            value: OfflineWebSocket,
        });
    });

    await page.route('**/api/plugins/metadata', route =>
        route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify({ schemaVersion: 'e2e-fixture-1', count: 0, plugins: [] }),
        })
    );
    await page.route('**/static/version.json', route =>
        route.fulfill({
            status: 200,
            contentType: 'application/json',
            body: JSON.stringify({ version: 'e2e', buildDate: 'fixture' }),
        })
    );
    await page.route('https://**/*', route => route.abort());
});

async function waitForDesignerReady(page: import('@playwright/test').Page): Promise<void> {
    const initialized = page.waitForEvent('console', message =>
        message.type() === 'log' &&
        message.text().includes('WebHarvest IDE initialized successfully')
    );
    await page.goto('/');
    await initialized;
    await expect(page.locator('#visual-canvas')).toBeVisible();
}

async function pathStartAnchorsSelectedBranch(
    page: import('@playwright/test').Page,
    connectionId: string,
    selectedPortSelector: string,
    alternatePortSelector: string
): Promise<boolean> {
    return page.evaluate(
        ({ connId, selectedSelector, alternateSelector }) => {
            const path = document.querySelector(
                `svg path.connection-path[data-connection-id="${connId}"]`
            ) as SVGPathElement | null;
            const selectedPort = document.querySelector(selectedSelector) as HTMLElement | null;
            const alternatePort = document.querySelector(alternateSelector) as HTMLElement | null;
            const svg = path?.ownerSVGElement;
            if (!path || !selectedPort || !alternatePort || !svg) {
                return false;
            }
            const d = path.getAttribute('d') ?? '';
            const match = d.match(/^M([-\d.]+),([-\d.]+)/);
            if (!match) {
                return false;
            }
            const point = svg.createSVGPoint();
            point.x = Number(match[1]);
            point.y = Number(match[2]);
            const ctm = svg.getScreenCTM();
            if (!ctm) {
                return false;
            }
            const screen = point.matrixTransform(ctm);
            const centerOf = (el: HTMLElement) => {
                const rect = el.getBoundingClientRect();
                return { x: rect.left + rect.width / 2, y: rect.top + rect.height / 2 };
            };
            const dist = (a: { x: number; y: number }, b: { x: number; y: number }) =>
                Math.hypot(a.x - b.x, a.y - b.y);
            const start = { x: screen.x, y: screen.y };
            const selectedDist = dist(start, centerOf(selectedPort));
            const alternateDist = dist(start, centerOf(alternatePort));
            return selectedDist + 12 < alternateDist;
        },
        {
            connId: connectionId,
            selectedSelector: selectedPortSelector,
            alternateSelector: alternatePortSelector,
        }
    );
}

function parsePathLength(d: string | null): number {
    if (!d) {
        return 0;
    }
    const numbers = d.match(/-?\d*\.?\d+(?:e[-+]?\d+)?/gi);
    if (!numbers || numbers.length < 4) {
        return 0;
    }
    const coords = numbers.map(Number);
    let length = 0;
    for (let i = 0; i < coords.length - 2; i += 2) {
        const dx = coords[i + 2] - coords[i];
        const dy = coords[i + 3] - coords[i + 1];
        length += Math.hypot(dx, dy);
    }
    return length;
}

test('manual drag from if false branch preserves port IDs and renders a visible path', async ({ page }) => {
    await waitForDesignerReady(page);

    await page.evaluate(() => {
        const designer = (window as any).app?.visualDesigner;
        if (!designer) {
            throw new Error('VisualDesigner unavailable');
        }
        designer.loadNodes([
            {
                id: 'e2e-if',
                type: 'if',
                attributes: {},
                body: null,
                children: [],
                position: { x: 120, y: 120 },
            },
            {
                id: 'e2e-target',
                type: 'log',
                attributes: { level: 'info' },
                body: null,
                children: [],
                position: { x: 480, y: 220 },
            },
        ]);
    });

    await expect(page.locator('.visual-node[data-node-id="e2e-if"]')).toBeVisible();
    await expect(page.locator('.visual-node[data-node-id="e2e-target"]')).toBeVisible();

    await page.waitForFunction(() => {
        const model = (window as any).app?.visualDesigner?.modelManager?.getModel();
        return (model?.workflow?.allNodes?.size ?? 0) >= 2;
    });

    const falsePort = page.locator('.visual-node[data-node-id="e2e-if"] .port-output[data-port-id="output-false"]');
    const targetInput = page.locator('.visual-node[data-node-id="e2e-target"] .port-input[data-port-id="input-default-top-center"]');
    await expect(falsePort).toBeVisible();
    await expect(targetInput).toBeVisible();

    const fromBox = await falsePort.boundingBox();
    const toBox = await targetInput.boundingBox();
    expect(fromBox).not.toBeNull();
    expect(toBox).not.toBeNull();

    await page.mouse.move(fromBox!.x + fromBox!.width / 2, fromBox!.y + fromBox!.height / 2);
    await falsePort.dispatchEvent('mousedown', { button: 0, bubbles: true });
    await expect
        .poll(async () =>
            page.evaluate(
                () => (window as any).app?.visualDesigner?.connectionDragHandler?.isDragActive?.() ?? false
            )
        )
        .toBe(true);
    await page.mouse.move(toBox!.x + toBox!.width / 2, toBox!.y + toBox!.height / 2, { steps: 8 });
    await targetInput.dispatchEvent('mouseup', { button: 0, bubbles: true });

    const manualConnection = await page.evaluate(() => {
        const designer = (window as any).app?.visualDesigner;
        const connection = designer?.connectionManager?.getConnections()?.[0];
        return connection
            ? {
                id: connection.id,
                fromPortId: connection.fromPortId,
                toPortId: connection.toPortId,
            }
            : null;
    });

    expect(manualConnection).toMatchObject({
        fromPortId: 'output-false',
        toPortId: 'input-default-top-center',
    });
    expect(manualConnection?.id).toBeTruthy();

    const connectionPath = page.locator(
        `svg path.connection-path[data-connection-id="${manualConnection!.id}"]`
    );
    await expect(connectionPath).toBeVisible({ timeout: 15_000 });
    const pathData = await connectionPath.getAttribute('d');
    expect(parsePathLength(pathData)).toBeGreaterThan(20);

    expect(
        await pathStartAnchorsSelectedBranch(
            page,
            manualConnection!.id,
            '.visual-node[data-node-id="e2e-if"] .port-output[data-port-id="output-false"]',
            '.visual-node[data-node-id="e2e-if"] .port-output[data-port-id="output-true"]'
        )
    ).toBe(true);
});

async function dragManualConnection(
    page: import('@playwright/test').Page,
    fromSelector: string,
    toSelector: string
): Promise<void> {
    const fromPort = page.locator(fromSelector);
    const toPort = page.locator(toSelector);
    await expect(fromPort).toBeVisible();
    await expect(toPort).toBeVisible();
    const fromBox = await fromPort.boundingBox();
    const toBox = await toPort.boundingBox();
    expect(fromBox).not.toBeNull();
    expect(toBox).not.toBeNull();
    await page.mouse.move(fromBox!.x + fromBox!.width / 2, fromBox!.y + fromBox!.height / 2);
    await fromPort.dispatchEvent('mousedown', { button: 0, bubbles: true });
    await expect
        .poll(async () =>
            page.evaluate(
                () => (window as any).app?.visualDesigner?.connectionDragHandler?.isDragActive?.() ?? false
            )
        )
        .toBe(true);
    await page.mouse.move(toBox!.x + toBox!.width / 2, toBox!.y + toBox!.height / 2, { steps: 8 });
    await toPort.dispatchEvent('mouseup', { button: 0, bubbles: true });
}

test('manual drag from case default branch preserves port IDs', async ({ page }) => {
    await waitForDesignerReady(page);
    await page.evaluate(() => {
        (window as any).app.visualDesigner.loadNodes([
            {
                id: 'e2e-case',
                type: 'case',
                attributes: {},
                body: null,
                children: [],
                position: { x: 100, y: 100 },
            },
            {
                id: 'e2e-case-target',
                type: 'log',
                attributes: { level: 'info' },
                body: null,
                children: [],
                position: { x: 450, y: 200 },
            },
        ]);
    });
    await page.waitForFunction(() => {
        const model = (window as any).app?.visualDesigner?.modelManager?.getModel();
        return (model?.workflow?.allNodes?.size ?? 0) >= 2;
    });

    await dragManualConnection(
        page,
        '.visual-node[data-node-id="e2e-case"] .port-output[data-port-id="output-default"]',
        '.visual-node[data-node-id="e2e-case-target"] .port-input[data-port-id="input-default-top-center"]'
    );

    const connection = await page.evaluate(() => {
        const conn = (window as any).app?.visualDesigner?.connectionManager?.getConnections()?.[0];
        return conn ? { id: conn.id, fromPortId: conn.fromPortId, toPortId: conn.toPortId } : null;
    });
    expect(connection).toMatchObject({
        fromPortId: 'output-default',
        toPortId: 'input-default-top-center',
    });

    const connectionPath = page.locator(
        `svg path.connection-path[data-connection-id="${connection!.id}"]`
    );
    await expect(connectionPath).toBeVisible({ timeout: 15_000 });
    const pathData = await connectionPath.getAttribute('d');
    expect(parsePathLength(pathData)).toBeGreaterThan(20);

    expect(
        await pathStartAnchorsSelectedBranch(
            page,
            connection!.id,
            '.visual-node[data-node-id="e2e-case"] .port-output[data-port-id="output-default"]',
            '.visual-node[data-node-id="e2e-case"] .port-output[data-port-id="output-case-1"]'
        )
    ).toBe(true);
});

test('manual drag from try error branch preserves port IDs', async ({ page }) => {
    await waitForDesignerReady(page);
    await page.evaluate(() => {
        (window as any).app.visualDesigner.loadNodes([
            {
                id: 'e2e-try',
                type: 'try',
                attributes: {},
                body: null,
                children: [],
                position: { x: 100, y: 100 },
            },
            {
                id: 'e2e-try-target',
                type: 'log',
                attributes: { level: 'info' },
                body: null,
                children: [],
                position: { x: 450, y: 200 },
            },
        ]);
    });
    await page.waitForFunction(() => {
        const model = (window as any).app?.visualDesigner?.modelManager?.getModel();
        return (model?.workflow?.allNodes?.size ?? 0) >= 2;
    });

    await dragManualConnection(
        page,
        '.visual-node[data-node-id="e2e-try"] .port-output[data-port-id="output-error"]',
        '.visual-node[data-node-id="e2e-try-target"] .port-input[data-port-id="input-default-top-center"]'
    );

    const connection = await page.evaluate(() => {
        const conn = (window as any).app?.visualDesigner?.connectionManager?.getConnections()?.[0];
        return conn ? { id: conn.id, fromPortId: conn.fromPortId, toPortId: conn.toPortId } : null;
    });
    expect(connection).toMatchObject({
        fromPortId: 'output-error',
        toPortId: 'input-default-top-center',
    });

    const connectionPath = page.locator(
        `svg path.connection-path[data-connection-id="${connection!.id}"]`
    );
    await expect(connectionPath).toBeVisible({ timeout: 15_000 });
    const pathData = await connectionPath.getAttribute('d');
    expect(parsePathLength(pathData)).toBeGreaterThan(20);

    expect(
        await pathStartAnchorsSelectedBranch(
            page,
            connection!.id,
            '.visual-node[data-node-id="e2e-try"] .port-output[data-port-id="output-error"]',
            '.visual-node[data-node-id="e2e-try"] .port-output[data-port-id="output-success"]'
        )
    ).toBe(true);
});

test('rejects self-loop manual connection drag', async ({ page }) => {
    await waitForDesignerReady(page);
    await page.evaluate(() => {
        (window as any).app.visualDesigner.loadNodes([
            {
                id: 'e2e-loop',
                type: 'log',
                attributes: { level: 'info' },
                body: null,
                children: [],
                position: { x: 200, y: 200 },
            },
        ]);
    });
    await page.waitForFunction(() => {
        const model = (window as any).app?.visualDesigner?.modelManager?.getModel();
        return (model?.workflow?.allNodes?.size ?? 0) >= 1;
    });

    await dragManualConnection(
        page,
        '.visual-node[data-node-id="e2e-loop"] .port-output[data-port-id="output-default-bottom-center"]',
        '.visual-node[data-node-id="e2e-loop"] .port-input[data-port-id="input-default-top-center"]'
    );

    const connectionCount = await page.evaluate(
        () => (window as any).app?.visualDesigner?.connectionManager?.getConnections()?.length ?? 0
    );
    expect(connectionCount).toBe(0);
});

test('cancels manual connection when dropping outside a target port', async ({ page }) => {
    await waitForDesignerReady(page);

    await page.evaluate(() => {
        const designer = (window as any).app?.visualDesigner;
        designer.loadNodes([
            {
                id: 'e2e-a',
                type: 'log',
                attributes: { level: 'info' },
                body: null,
                children: [],
                position: { x: 100, y: 100 },
            },
            {
                id: 'e2e-b',
                type: 'log',
                attributes: { level: 'info' },
                body: null,
                children: [],
                position: { x: 420, y: 220 },
            },
        ]);
    });

    const outputPort = page.locator('.visual-node[data-node-id="e2e-a"] .port-output').first();
    const fromBox = await outputPort.boundingBox();
    expect(fromBox).not.toBeNull();

    await page.mouse.move(fromBox!.x + fromBox!.width / 2, fromBox!.y + fromBox!.height / 2);
    await page.mouse.down();
    await page.mouse.move(20, 20, { steps: 4 });
    await page.mouse.up();

    const connectionCount = await page.evaluate(() => {
        const designer = (window as any).app?.visualDesigner;
        return designer?.connectionManager?.getConnections()?.length ?? 0;
    });
    expect(connectionCount).toBe(0);
});