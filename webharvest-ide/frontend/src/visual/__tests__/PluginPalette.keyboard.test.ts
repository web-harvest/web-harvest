import { PluginPalette } from '../PluginPalette';

describe('PluginPalette keyboard navigation across groups', () => {
    let container: HTMLElement;
    let originalFetch: typeof fetch | undefined;

    beforeEach(async () => {
        originalFetch = global.fetch;
        global.fetch = jest.fn().mockResolvedValue({
            ok: true,
            json: async () => ({
                count: 4,
                plugins: [
                    {
                        id: 'workflow-container-a',
                        name: 'Workflow Container A',
                        group: 'Workflow Blocks',
                        semantics: { roles: ['CONTEXT_CONTAINER'] },
                        schema: {}
                    },
                    {
                        id: 'workflow-container-b',
                        name: 'Workflow Container B',
                        group: 'Workflow Blocks',
                        semantics: { roles: ['CONTEXT_CONTAINER'] },
                        schema: {}
                    },
                    {
                        id: 'utility-leaf-a',
                        name: 'Utility Leaf A',
                        group: 'Utilities',
                        semantics: { roles: ['LEAF'] },
                        schema: {}
                    },
                    {
                        id: 'utility-leaf-b',
                        name: 'Utility Leaf B',
                        group: 'Utilities',
                        semantics: { roles: ['LEAF'] },
                        schema: {}
                    }
                ]
            })
        }) as unknown as typeof fetch;

        document.body.innerHTML = '<div id="keyboard-palette"></div>';
        container = document.getElementById('keyboard-palette')!;
        await new PluginPalette('keyboard-palette').init();
    });

    afterEach(() => {
        if (originalFetch) {
            global.fetch = originalFetch;
        } else {
            delete (global as any).fetch;
        }
        document.body.innerHTML = '';
    });

    const press = (item: HTMLElement, key: string): void => {
        item.dispatchEvent(new KeyboardEvent('keydown', {
            key,
            bubbles: true
        }));
    };

    it('moves focus within a group in both directions', () => {
        const firstGroup = container.querySelector<HTMLElement>('.plugin-group');
        const items = firstGroup?.querySelectorAll<HTMLElement>('.plugin-item') ?? [];
        expect(items.length).toBeGreaterThan(1);

        items[0].focus();
        press(items[0], 'ArrowDown');
        expect(document.activeElement).toBe(items[1]);

        press(items[1], 'ArrowUp');
        expect(document.activeElement).toBe(items[0]);
    });

    it('moves focus to the next group when ArrowDown reaches a group boundary', () => {
        const groups = Array.from(container.querySelectorAll<HTMLElement>('.plugin-group'));
        expect(groups.length).toBeGreaterThan(1);

        const currentGroupItems = groups[0].querySelectorAll<HTMLElement>('.plugin-item');
        const nextGroupFirstItem = groups[1].querySelector<HTMLElement>('.plugin-item');
        const lastItemInCurrentGroup = currentGroupItems[currentGroupItems.length - 1];

        expect(lastItemInCurrentGroup).toBeDefined();
        expect(nextGroupFirstItem).not.toBeNull();

        lastItemInCurrentGroup.focus();
        press(lastItemInCurrentGroup, 'ArrowDown');

        expect(document.activeElement).toBe(nextGroupFirstItem);
    });

    it('moves focus to the previous group when ArrowUp reaches a group boundary', () => {
        const groups = Array.from(container.querySelectorAll<HTMLElement>('.plugin-group'));
        expect(groups.length).toBeGreaterThan(1);

        const previousGroupItems = groups[0].querySelectorAll<HTMLElement>('.plugin-item');
        const currentGroupFirstItem = groups[1].querySelector<HTMLElement>('.plugin-item');
        const lastItemInPreviousGroup = previousGroupItems[previousGroupItems.length - 1];

        expect(lastItemInPreviousGroup).toBeDefined();
        expect(currentGroupFirstItem).not.toBeNull();

        currentGroupFirstItem!.focus();
        press(currentGroupFirstItem!, 'ArrowUp');

        expect(document.activeElement).toBe(lastItemInPreviousGroup);
    });

    it('does not wrap focus at the first or last palette item', () => {
        const items = container.querySelectorAll<HTMLElement>('.plugin-item');
        expect(items.length).toBeGreaterThan(1);

        const firstItem = items[0];
        const lastItem = items[items.length - 1];

        firstItem.focus();
        press(firstItem, 'ArrowUp');
        expect(document.activeElement).toBe(firstItem);

        lastItem.focus();
        press(lastItem, 'ArrowDown');
        expect(document.activeElement).toBe(lastItem);
    });

    it('keeps keyboard navigation bounded to the current palette instance', async () => {
        const otherContainer = document.createElement('div');
        otherContainer.id = 'other-keyboard-palette';
        document.body.appendChild(otherContainer);
        await new PluginPalette('other-keyboard-palette').init();

        const currentItems = container.querySelectorAll<HTMLElement>('.plugin-item');
        const otherFirstItem = otherContainer.querySelector<HTMLElement>('.plugin-item');
        const currentLastItem = currentItems[currentItems.length - 1];

        expect(currentLastItem).toBeDefined();
        expect(otherFirstItem).not.toBeNull();

        currentLastItem.focus();
        press(currentLastItem, 'ArrowDown');

        expect(document.activeElement).toBe(currentLastItem);
        expect(document.activeElement).not.toBe(otherFirstItem);
    });
});
