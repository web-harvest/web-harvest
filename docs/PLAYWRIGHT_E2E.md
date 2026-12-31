# IDE browser E2E (Playwright)

## Purpose

Playwright is a separate real-browser layer for the active IDE frontend. Jest remains the
unit/integration runner. Browser tests cover the canonical runtime HTML, real DOM/layout,
SVG rendering and user-visible interaction.

## Local execution

From `webharvest-ide/frontend`:

```bash
npm ci
npx playwright install chromium
npm run test:e2e
```

The runner uses Chromium only. Firefox/WebKit and required-merge-check status remain deferred
until the initial suite is stable and independently reviewed.

## Runtime shell and fixtures

Vite development serves the canonical production shell from
`webharvest-ide/src/main/resources/webapp/index.html`. The Vite-only adapter replaces the
production bundle entry with `/src/main.ts`, removes the production CSS bundle reference
because the entry point imports the frontend stylesheet, and serves the existing
`webapp/static/**` tree at its unchanged `/static/**` URLs. The production HTML and Maven
packaging are not modified.

The browser fixture stubs plugin metadata and the runtime-version endpoint, blocks external
HTTPS assets, supplies the public Monaco editor API used by startup, and isolates the optional
backend WebSocket. It does not fake the application DOM or the VisualDesigner renderer.

## Current coverage

The Chromium smoke suite verifies:

1. The canonical shell loads and the real App initialization completes.
2. Canvas, plugin palette and right sidebar are present; the canvas has non-zero browser
   layout dimensions.
3. The existing toolbar toggles the plugin sidebar in both directions.
4. Startup produces no uncaught browser page errors.
5. A deterministic two-node workflow loaded through the existing
   `window.app.visualDesigner.loadNodes()` API produces a live SVG connection path and a
   matching arrow with non-empty geometry and a shared connection ID.
6. Manual connection dragging from a visible `if` branch port (`output-false`) to a target
   input preserves `fromPortId` / `toPortId` on the stored `ConnectionManager` record and
   renders a visible SVG path with non-degenerate geometry; outside-drop cancellation creates
   no connection.

Manual drag ports use the canonical IDs in `webharvest-ide/frontend/src/visual/manualConnectionPortIds.ts`
(`input-default-top-center`, `output-default-bottom-center`, and control-flow branch IDs such as
`output-true` / `output-false`). Legacy stored IDs (`input-default-left`, `output-sequential`) resolve
through the same contract during semantic recalculation.

The suite does not claim full workflow execution, backend integration, node drag/selection,
or cross-browser coverage. Those remain separate test contracts.

## CI and diagnostics

The dedicated IDE frontend workflow keeps Jest/type-check/build and Playwright in separate
jobs. Both install from the committed npm lockfile. The browser job installs Chromium and
uploads the HTML report, JUnit output, traces, screenshots and videos even on failure.

The existing Jest ratchet and Maven verification workflows are not weakened or replaced.
