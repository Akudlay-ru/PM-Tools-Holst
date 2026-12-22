package ru.pmtools.holsttablet;

import static ru.pmtools.holsttablet.Navigation.*;

public class NavigationTest {
    static int checks;
    static void expect(boolean ok) {
        if (!ok) throw new AssertionError("Navigation " + (checks+1));
        checks++;
    }
    public static void main(String[] args) {
        expect(route("https://app.holst.so/login") == Route.HOLST);
        for (String host : new String[]{"accounts.google.com", "passport.yandex.ru", "oauth.yandex.com",
                "id.yandex.ru", "oauth2.googleapis.com"}) {
            String url = "https://" + host + "/authorize";
            expect(route(url) == Route.BROWSER && identityProvider(url));
            expect(bookmark(url).isEmpty());
        }
        for (String bad : new String[]{null, "intent://launch", "content://test", "file:///local",
                "javascript:void(0)", "https://name@example.org", "data:text/html,test",
                "https://app.holst.so\\@example.org/", "https://example.org:90000"}) {
            expect(route(bad) == Route.BLOCK);
        }
        expect(!identityProvider("https://accounts.google.com.example.org"));
        expect(route("https://app.holst.so.example.org") == Route.BROWSER);
        expect(!bookmark("https://example.org/notes?q=1").isEmpty());
        expect(bookmark("http://example.org").isEmpty());
        expect(bookmark("https://app.holst.so/login").isEmpty());
        expect(route("http://example.org") == Route.BROWSER);
        expect(!Boards.sameBoard("https://example.org/board/a","https://example.org/board/a"));
        String link = "https://app.holst.so/board/demo?x=3#view";
        expect(incoming(link, false).equals(link));
        expect(incoming("Название доски\n" + link, true).equals(link));
        expect(incoming("Title " + link, false).isEmpty());
        for (String path : new String[]{"share/b/test", "invite/example", "board/id-2"}) {
            String url = "https://app.holst.so/" + path;
            expect(incoming(url+"/", false).equals(url));
        }
        for (String bad : new String[]{null, "https://app.holst.so/login", "https://app.holst.so.evil.org/board/a",
                "https://example.org/?link="+link, "https://app.holst.so@other.org/board/q",
                "http://app.holst.so/board/x", "file:///test", "pmtools-holst://exit",
                "https://app.holst.so/board/../login", "https://app.holst.so/board/%2fx"}) {
            expect(incoming(bad, true).isEmpty() && incoming(bad, false).isEmpty());
        }
        Boards catalog = new Boards();
        expect(accept(catalog, link) == 0);
        catalog.put(0, "Работа", link);
        expect(accept(catalog, link) == 0 && catalog.items.size()==1 && catalog.current().name.equals("Работа"));
        expect(accept(catalog, "https://app.holst.so/board/next") == 1);
        System.out.println("Passed " + checks + " navigation checks");
    }
}
