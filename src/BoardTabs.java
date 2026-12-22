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

    static final class Hold {
        private boolean waiting;
        boolean dragging;
        void down() { waiting = true; dragging = false; }
        void move(float dx, float dy, int slop) {
            if (dx*dx + dy*dy > slop*slop) waiting = false;
        }
        boolean longPress() {
            if (!waiting) return false;
            waiting = false;
            dragging = true;
            return true;
        }
        void end() { waiting = dragging = false; }
    }

    static int dropEdge(int x, int y, int w, int h, int band) {
        int side = Math.min(x,w-x), end = Math.min(y,h-y);
        if (side <= band && side < end) return x < w/2 ? LEFT : RIGHT;
        return y < h/2 ? TOP : BOTTOM;
    }

    static int edge(int edge) { return edge >= TOP && edge <= RIGHT ? edge : TOP; }
    static int align(int align) { return align >= MIN && align <= MAX ? align : MIN; }
    static boolean vertical(int edge) { return edge == LEFT || edge == RIGHT; }

    // A centred split-screen handle or a full-width inset is not a group of
    // desktop window buttons at the edge of the caption.
    static boolean captionControl(int width, int left, int right) {
        return width > 0 && right > left && (right <= width/2 || left >= width/2);
    }

    // Rectangles use window coordinates. Project each edge into a common
    // length/depth system and try the gaps beside tools before moving inward.
    static int rotation(int edge) { return edge == LEFT ? -90 : edge == RIGHT ? 90 : 0; }

    static int[] placement(int w, int h, int edge, int align, int thickness, int gap,
            int desired, int minimum, ArrayList<int[]> obstacles) {
        return placement(w,h,edge,align,thickness,gap,desired,minimum,obstacles,-1,-1);
    }

    // Store fractions of the available travel so that rotation and split view
    // preserve a drop beside the same edge even when the panel changes length.
    static float fraction(int offset, int total, int used, int gap) {
        int travel = total - used - 2*gap;
        return travel <= 0 ? .5f : Math.max(0f, Math.min(1f, (offset-gap)/(float)travel));
    }

    static int coordinate(float fraction, int total, int used, int gap) {
        return gap + Math.round(fraction * Math.max(0, total-used-2*gap));
    }

    static int[] placement(int w, int h, int edge, int align, int thickness, int gap,
            int desired, int minimum, ArrayList<int[]> obstacles, float x, float y) {
        boolean manual = x >= 0 && y >= 0 && x <= 1 && y <= 1;
        boolean column = vertical(edge), reverse = !manual && (edge == BOTTOM || edge == RIGHT);
        int length = column ? h : w, depth = column ? w : h;
        if (depth < thickness + 2*gap || length < minimum + 2*gap) return null;
        ArrayList<int[]> boxes = new ArrayList<>();
        java.util.TreeSet<Integer> rows = new java.util.TreeSet<>();
        int preferred = manual ? coordinate(column ? x : y, depth, thickness, gap) : gap;
        rows.add(gap);
        if (manual) {
            rows.add(preferred);
            rows.add(depth-thickness-gap);
        }
        for (int[] rect : obstacles) {
            int a = rect[column ? 1 : 0], b = rect[column ? 3 : 2];
            int top = rect[column ? 0 : 1], end = rect[column ? 2 : 3];
            if (reverse) { int prev = top; top = depth-end; end = depth-prev; }
            if (a >= length || b <= 0 || top >= depth || end <= 0) continue;
            boxes.add(new int[]{a-gap, b+gap, top-gap, end+gap});
            if (manual && top-thickness-gap >= gap) rows.add(top-thickness-gap);
            if (manual || end <= depth/2) rows.add(end+gap);
        }
        boxes.sort((a,b) -> Integer.compare(a[0], b[0]));
        int[] best = null;
        long bestScore = Long.MIN_VALUE;
        for (int row : rows) {
            if (row+thickness+gap > depth) break;
            int start = gap;
            for (int i = 0; i <= boxes.size(); i++) {
                int[] block = i == boxes.size() ? null : boxes.get(i);
                if (block != null && (block[2] >= row+thickness || block[3] <= row)) continue;
                int finish = block == null ? length-gap : Math.min(length-gap, block[0]);
                int size = Math.min(desired, finish-start);
                if (size >= minimum) {
                    int ideal = manual ? coordinate(column ? y : x, length, size, gap)
                        : gap + offset(length-2*gap, size, align);
                    int pos = Math.max(start, Math.min(ideal, finish-size));
                    int cross = reverse ? depth-row-thickness : row;
                    long score = 4L*size - 3L*row - Math.abs(pos-ideal);
                    if (manual) {
                        long dx = pos-ideal, dy = row-preferred;
                        long lost = Math.min(desired,length-2*gap)-size;
                        score = -(dx*dx + dy*dy + lost*lost);
                    }
                    if (score > bestScore) {
                        bestScore = score;
                        best = column ? new int[]{cross,pos,thickness,size} : new int[]{pos,cross,size,thickness};
                    }
                }
                if (block != null) start = Math.max(start, block[1]);
            }
        }
        return best;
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
