import { PluginPalette } from '../PluginPalette';

describe('PluginPalette keyboard navigation across groups', () => {
    let container: HTMLElement;

    beforeEach(() => {
        document.body.innerHTML = '<div id="keyboard-palette"></div>';
        container = document.getElementById('keyboard-palette')!;
        new PluginPalette('keyboard-palette');
    });

    afterEach(() => {
        document.body.innerHTML = '';
    });

    const press = (item: HTMLElement, key: string): void => {
        item.dispatchEvent(new KeyboardEvent('keydown', {
            key,
            bubbles: true
        }));
    };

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
});
