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
        System.out.println("Passed " + checks + " navigation checks");
    }
}
