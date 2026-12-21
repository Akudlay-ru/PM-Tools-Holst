package ru.pmtools.holsttablet;

public class BoardsTest {
    static int checks;
    static void expect(boolean ok) {
        checks++;
        if (!ok) throw new AssertionError("Check " + checks);
    }
    public static void main(String[] args) {
        Boards b = Boards.defaults();
        expect(b.items.isEmpty() && b.current() == null);
        for (int i=0; i<4; i++) b.put(-1, "Example " + i, "https://app.holst.so/board/example-" + i);
        b.selected = 0;
        expect(b.items.size() == 4 && b.current() == b.items.get(0));
        for (Boards.Item item : b.items) expect(item.url.equals(Boards.normalize(item.url)));
        String url = "https://app.holst.so/board/demo";
        expect(url.equals(Boards.normalize("  " + url + "/  ")));
        expect((url + "?a=1&b=2#frame").equals(Boards.normalize(
            "<iframe width='100%' src=\"" + url + "?a=1&amp;b=2#frame\"></iframe>")));
        expect(!Boards.normalize("https://app.holst.so/invite/demo").isEmpty());
        for (String invalid : new String[]{"", "http://app.holst.so/board/x", "javascript:void(0)",
                "https://app.holst.so@other.org/board/a", "https://other.org@app.holst.so/board/a",
                "https://app.holst.so.example.com/board/x", "https://app.holst.so/board/%2e%2e",
                "https://app.holst.so/login", "file:///sdcard/board/a", "https://app.holst.so/board/",
                "https://app.holst.so:444/board/x", "<iframe src='data:text/plain,x'>"})
            expect(Boards.normalize(invalid).isEmpty());
        b.put(-1, " Test ", url);
        expect(b.selected == 4 && b.current().name.equals("Test"));
        try { b.put(-1, "Dup", url + "/"); throw new AssertionError(); }
        catch (IllegalArgumentException expected) { expect(b.items.size() == 5); }
        b.put(0, "Other", b.items.get(0).url);
        expect(b.current().url.equals(url));
        b.remove(0);
        expect(b.selected == 3 && b.current().url.equals(url));
        b.remove(3);
        expect(b.selected == 2);
        while (!b.items.isEmpty()) b.remove(0);
        expect(b.selected == -1 && b.current() == null);
        b.put(-1, "New", url);
        expect(b.selected == 0 && b.current().url.equals(url));
        System.out.println("Passed " + checks + " catalog and URL checks");
    }
}
