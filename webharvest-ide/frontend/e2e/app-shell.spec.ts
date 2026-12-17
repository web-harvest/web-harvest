import { expect, test } from '@playwright/test';

test.beforeEach(async ({ page }) => {
    await page.addInitScript(() => {
        let value = '';
        const editor = {
            getValue: () => value,
            setValue: (nextValue: string) => {
                value = nextValue;
            },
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

test('Vite boots the canonical runtime shell and supports a real toolbar interaction', async ({ page, request }) => {
    const pageErrors: string[] = [];
    page.on('pageerror', error => pageErrors.push(error.message));

    const initialized = page.waitForEvent('console', message =>
        message.type() === 'log' &&
        message.text().includes('WebHarvest IDE initialized successfully')
    );

    const response = await page.goto('/');
    expect(response, 'the application document should be served').not.toBeNull();
    expect(response!.ok()).toBeTruthy();
    await expect(page).toHaveTitle(/WebHarvest IDE/);
    await expect(page.locator('script[src="/src/main.ts"]')).toHaveCount(1);
    await expect(page.locator('link[href*="dist/assets/main.css"]')).toHaveCount(0);

    await expect(page.locator('#canvas-area')).toBeAttached();
    await expect(page.locator('#plugin-palette')).toBeAttached();
    await expect(page.locator('#rightSidebar')).toBeAttached();

    const stylesheet = await request.get('/static/css/enterprise.css');
    expect(stylesheet.ok()).toBeTruthy();
    expect(stylesheet.headers()['content-type']).toContain('text/css');

    await initialized;
    await expect(page.locator('#visual-canvas')).toBeVisible();
    await expect(page.locator('#canvas-area')).toBeVisible();

    const canvasBounds = await page.locator('#canvas-area').boundingBox();
    expect(canvasBounds, 'the canvas should have a browser layout box').not.toBeNull();
    expect(canvasBounds!.width).toBeGreaterThan(0);
    expect(canvasBounds!.height).toBeGreaterThan(0);

    const pluginSidebar = page.locator('#plugin-sidebar');
    await expect(pluginSidebar).toBeVisible();
    await page.locator('#togglePaletteBtn').click();
    await expect(pluginSidebar).toBeHidden();
    await page.locator('#togglePaletteBtn').click();
    await expect(pluginSidebar).toBeVisible();

    expect(pageErrors, 'the application should not throw uncaught browser errors').toEqual([]);
});

test('the active D3 renderer emits a connection path and matching arrow', async ({ page }) => {
    const initialized = page.waitForEvent('console', message =>
        message.type() === 'log' &&
        message.text().includes('WebHarvest IDE initialized successfully')
    );

    await page.goto('/');
    await initialized;

    await page.evaluate(() => {
        const designer = (window as any).app?.visualDesigner;
        if (!designer) {
            throw new Error('The initialized application did not expose VisualDesigner');
        }

        designer.loadNodes([
            {
                id: 'e2e-log',
                type: 'log',
                attributes: { level: 'info' },
                body: null,
                children: [],
                position: { x: 100, y: 100 },
            },
            {
                id: 'e2e-sleep',
                type: 'sleep',
                attributes: { milliseconds: '10' },
                body: null,
                children: [],
                position: { x: 100, y: 360 },
            },
        ]);
    });

    await expect(page.locator('.visual-node[data-node-id="e2e-log"]')).toBeVisible();
    await expect(page.locator('.visual-node[data-node-id="e2e-sleep"]')).toBeVisible();

    const connectionPath = page.locator('svg path.connection-path').first();
    const connectionArrow = page.locator('svg polygon.connection-arrow').first();
    await expect(connectionPath).toBeAttached({ timeout: 15_000 });
    await expect(connectionArrow).toBeAttached({ timeout: 15_000 });
    await expect(connectionPath).toBeVisible();
    await expect(connectionArrow).toBeVisible();

    const pathData = await connectionPath.getAttribute('d');
    const pathConnectionId = await connectionPath.getAttribute('data-connection-id');
    const arrowConnectionId = await connectionArrow.getAttribute('data-connection-id');
    const arrowPoints = await connectionArrow.getAttribute('points');

    expect(pathData).toMatch(/^M/);
    expect(pathConnectionId).toBeTruthy();
    expect(arrowConnectionId).toBe(pathConnectionId);
    expect(arrowPoints).toBeTruthy();
});
