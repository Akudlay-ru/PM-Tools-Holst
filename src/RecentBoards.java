package ru.pmtools.holsttablet;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Only inactive pages belong here. The visible page never counts against the limit. */
final class RecentBoards<T> {
    private final Map<String, T> pages = new LinkedHashMap<>();
    private final Consumer<T> dispose;
    private int limit;

    RecentBoards(int size, Consumer<T> dispose) {
        this.dispose = dispose;
        resize(size);
    }

    int size() { return pages.size(); }
    int limit() { return limit; }
    boolean contains(String url) { return pages.containsKey(url); }
    T take(String url) { return pages.remove(url); }

    void put(String url, T page) {
        discard(url);
        pages.put(url, page);
        trim(limit);
    }

    void discard(String url) {
        T page = take(url);
        if (page != null) dispose.accept(page);
    }

    void discardPage(T page) {
        if (pages.values().remove(page)) dispose.accept(page);
    }

    void resize(int size) {
        limit = Math.max(0, Math.min(4, size));
        trim(limit);
    }

    void clear() { trim(0); }

    private void trim(int keep) {
        while (pages.size() > keep) discard(pages.keySet().iterator().next());
    }
}
