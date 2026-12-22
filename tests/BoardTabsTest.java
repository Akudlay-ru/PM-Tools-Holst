package ru.pmtools.holsttablet;

import static ru.pmtools.holsttablet.BoardTabs.*;

public class BoardTabsTest {
    private static int checks;
    private static void expect(boolean ok) {
        if (!ok) throw new AssertionError("Tab check " + (checks + 1));
        checks++;
    }

    public static void main(String[] args) {
        Boards b = new Boards();
        BoardTabs empty = new BoardTabs(b, null);
        expect(empty.size() == 0 && b.current() == null);
        String base = "https://app.holst.so/board/";
        b.put(-1, "A", base+"one");
        b.put(-1, "Outside", "https://example.com");
        b.put(-1, "B", base+"two");
        b.put(-1, "C", base+"three");
        BoardTabs t = new BoardTabs(b, null);
        expect(t.size() == 3 && t.index(0) == 0 && t.index(1) == 2 && t.index(2) == 3);
        t.select(1);
        expect(b.selected == 3 && t.size() == 3);
        t.select(2);
        t.select(2);
        expect(b.selected == 2 && t.size() == 3);
        t.close(2);
        expect(b.selected == 3 && t.size() == 2 && b.items.size() == 4);
        t.close(3);
        expect(b.selected == 0 && t.size() == 1);
        t.close(0);
        expect(b.selected == -1 && t.size() == 0 && b.items.size() == 4);
        t = new BoardTabs(b, new int[0]);
        expect(t.size() == 0 && b.current() == null);
        t.select(3);
        t.select(0);
        expect(t.index(0) == 3 && t.index(1) == 0 && b.selected == 0);
        t = new BoardTabs(b, new int[]{3, 0, 0, -1, 200, 1});
        expect(t.size() == 2 && t.index(0) == 3 && t.index(1) == 0);
        String old = b.current().url;
        b.put(0, "Renamed", base+"new");
        t.edited(0, old);
        expect(t.size() == 2 && t.index(1) == 0 && b.current().name.equals("Renamed"));
        t.close(0);
        b.remove(0);
        expect(b.selected == 2 && t.size() == 1 && t.index(0) == 2);
        t.select(1);
        old = b.current().url;
        b.put(1, "Web", "https://example.org");
        t.edited(1, old);
        expect(t.size() == 1 && b.selected == 2);
        t.close(2);
        b.remove(2);
        expect(b.current() == null && t.size() == 0 && b.items.size() == 2);
        expect(edge(-1) == TOP && edge(4) == TOP && align(-1) == MIN && align(3) == MIN);
        for (int side : new int[]{TOP, BOTTOM, LEFT, RIGHT}) {
            expect(edge(side) == side && vertical(side) == (side == LEFT || side == RIGHT));
            int space = vertical(side) ? 800 : 1200;
            for (int pos : new int[]{MIN, CENTER, MAX}) {
                expect(align(pos) == pos && offset(space, 300, pos) == (space-300)*pos/2);
                expect(offset(240, 300, pos) == 0);
            }
        }
        expect(reveal(300, 450, 200, 0) == 250);
        expect(reveal(300, 450, 200, 265) == 265);
        expect(reveal(0, 150, 200, 265) == 0);
        expect(reveal(100, 268, 120, 0) == 100);
        Span left = new Span(1000, MIN);
        left.exclude(470, 530);
        expect(left.start == 0 && left.end == 470);
        Span right = new Span(1000, MAX);
        right.exclude(470, 530);
        right.exclude(900, 1010);
        expect(right.start == 530 && right.end == 900);
        Span buttons = new Span(800, CENTER);
        buttons.exclude(-10, 64);
        buttons.exclude(680, 820);
        expect(buttons.start == 64 && buttons.end == 680);
        expect(!captionControl(800, 0, 800) && !captionControl(800, 330, 470));
        expect(captionControl(800, 0, 60) && captionControl(800, 620, 800));
        System.out.println("Passed " + checks + " tab, placement and window checks");
    }
}
