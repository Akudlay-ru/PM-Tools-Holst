package ru.pmtools.holsttablet;

import java.util.ArrayList;

/** Open tabs are bookmarks, independent of the limited cache of live WebViews. */
final class BoardTabs {
    static final int TOP = 0, BOTTOM = 1, LEFT = 2, RIGHT = 3;
    static final int MIN = 0, CENTER = 1, MAX = 2;
    private final Boards boards;
    private final ArrayList<String> urls = new ArrayList<>();

    BoardTabs(Boards boards, int[] saved) {
        this.boards = boards;
        if (saved == null) {
            for (int i = 0; i < boards.items.size(); i++) open(i);
        } else {
            for (int i : saved) open(i);
        }
        if (!open(boards.selected)) boards.selected = size() == 0 ? -1 : index(0);
    }

    private boolean open(int i) {
        if (i < 0 || i >= boards.items.size()) return false;
        String url = boards.items.get(i).url;
        if (Navigation.route(url) != Navigation.Route.HOLST) return false;
        if (!urls.contains(url)) urls.add(url);
        return true;
    }

    int size() { return urls.size(); }
    int index(int tab) {
        String url = urls.get(tab);
        for (int i = 0; i < boards.items.size(); i++)
            if (boards.items.get(i).url.equals(url)) return i;
        return -1;
    }

    void select(int i) {
        if (open(i)) boards.selected = i;
    }

    // Called before deleting a bookmark, or directly from the close button.
    void close(int i) {
        int tab = urls.indexOf(boards.items.get(i).url);
        if (tab < 0) return;
        urls.remove(tab);
        if (boards.selected == i)
            boards.selected = urls.isEmpty() ? -1 : index(Math.min(tab, size()-1));
    }

    void edited(int i, String oldUrl) {
        int tab = urls.indexOf(oldUrl);
        if (tab < 0) return;
        urls.set(tab, boards.items.get(i).url);
        if (!open(i)) close(i);
    }

    static int edge(int edge) { return edge >= TOP && edge <= RIGHT ? edge : TOP; }
    static int align(int align) { return align >= MIN && align <= MAX ? align : MIN; }
    static boolean vertical(int edge) { return edge == LEFT || edge == RIGHT; }

    // A centred split-screen handle or a full-width inset is not a group of
    // desktop window buttons at the edge of the caption.
    static boolean captionControl(int width, int left, int right) {
        return width > 0 && right > left && (right <= width/2 || left >= width/2);
    }

    static final class Span {
        int start, end;
        final int alignment;

        Span(int length, int alignment) {
            end = Math.max(0, length);
            this.alignment = alignment;
        }

        void exclude(int left, int right) {
            if (right <= start || left >= end || left >= right) return;
            int before = left - start, after = end - right;
            if (before > after || (before == after && alignment != MAX))
                end = Math.max(start, left);
            else start = Math.min(end, right);
        }
    }

    static int offset(int available, int used, int alignment) {
        int free = Math.max(0, available - used);
        return alignment == CENTER ? free / 2 : alignment == MAX ? free : 0;
    }

    static int reveal(int start, int end, int viewport, int current) {
        if (start < current || end - start > viewport) return start;
        return Math.max(current, end - viewport);
    }
}
