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
        expect(restore(new Boards(), "") == -1);
        expect(restore(catalog, "") == 1);
        expect(viewedBoard(link).equals("https://app.holst.so/board/demo"));
        expect(restore(catalog, "https://app.holst.so/share/b/demo") == 0);
        expect(catalog.items.size() == 2 && catalog.items.get(0).url.equals(link));
        for (String page : new String[]{null, "https://app.holst.so/login", "https://app.holst.so/",
                "https://app.holst.so/invite/demo", "https://example.org/board/demo"})
            expect(viewedBoard(page).isEmpty());
        catalog.selected = -1;
        expect(restore(catalog, "") == 0);
        expect(restore(catalog, "https://app.holst.so/board/next") == 1);
        String visited = "https://app.holst.so/board/third";
        expect(restore(catalog, visited + "?x=42#view") == 2);
        expect(catalog.current().url.equals(visited));
        expect(restore(catalog, visited) == 2 && catalog.items.size() == 3);
        Boards other = new Boards();
        other.put(-1, "Site", "https://example.org");
        expect(restore(other, "") == -1);
        String authorize = "https://oauth.yandex.ru/authorize?redirect_uri=" +
                "https%3A%2F%2Fapp.holst.so%2Fsocial-auth%2Fyandex-oauth2";
        expect(startYandex(authorize));
        expect(!startYandex(authorize + "&redirect_uri=https://example.org"));
        expect(!startYandex(authorize.replace("app.holst.so","example.org")));
        expect(!startYandex(authorize.replace("https:", "http:")));
        expect(!startYandex(authorize.replace("oauth.yandex.ru", "oauth.yandex.ru.example.org")));
        expect(!startYandex("https://oauth.yandex.ru/authorize"));
        expect(yandexPage("https://passport.yandex.ru/auth"));
        expect(!yandexPage("https://passport.yandex.ru:444/auth"));
        expect(!yandexPage("https://accounts.google.com/"));
        expect(!yandexPage("http://id.yandex.ru/"));
        expect(!yandexPage("https://passport.yandex.ru@example.org/"));
        String space = HOME + "workspace/demo";
        expect(sharedWorkspace("Title " + space, true).equals(space));
        expect(sharedWorkspace(HOME, false).equals(HOME));
        expect(sharedWorkspace(HOME + "?code=ignored", false).isEmpty());
        expect(sharedWorkspace(HOME + "social-auth/yandex-oauth2", true).isEmpty());
        expect(!workspace("https://example.org/workspace/demo"));
        Login flow = new Login();
        flow.begin(link);
        expect(flow.landed("https://passport.yandex.ru/auth").isEmpty() && flow.active());
        expect(flow.landed(HOME + "social-auth/yandex-oauth2").isEmpty() && flow.active());
        expect(flow.landed(space).equals(link) && !flow.active());
        expect(flow.landed(space).isEmpty());
        flow.begin(link);
        expect(flow.landed(link).isEmpty() && !flow.active());
        flow.begin(HOME);
        expect(flow.landed(space).isEmpty() && !flow.active());
        flow.begin(link);
        flow.reset();
        expect(flow.landed(HOME).isEmpty());
        String idp = "https://login.example.org/sso";
        String passport = "https://passport.yandex.ru/auth";
        expect(flow.step(idp) == Login.Step.OUTSIDE && !flow.approve(idp));
        flow.begin(link);
        expect(flow.step(authorize) == Login.Step.CONTINUE);
        expect(flow.step(passport) == Login.Step.CONTINUE);
        expect(flow.step(idp) == Login.Step.CONFIRM);
        expect(flow.step(idp) == Login.Step.CONFIRM && flow.active());
        expect(flow.approve(idp));
        expect(flow.step("https://LOGIN.example.org/second") == Login.Step.CONTINUE);
        expect(flow.step("https://login.example.org.evil.test/") == Login.Step.CONFIRM);
        expect(flow.step("https://other.example.org/") == Login.Step.CONFIRM);
        for (String invalid : new String[]{"http://login.example.org/", "https://login.example.org:8080/",
                "https://login.example.org@evil.test/", "javascript:alert(1)", null})
            expect(flow.step(invalid) == Login.Step.BLOCK && !flow.approve(invalid));
        expect(flow.step("https://accounts.google.com/login") == Login.Step.OUTSIDE);
        expect(flow.landed(idp).isEmpty() && flow.active());
        expect(flow.step(passport) == Login.Step.CONTINUE);
        expect(flow.landed(passport).isEmpty() && flow.active());
        expect(flow.step(HOME+"social-auth/yandex-oauth2") == Login.Step.OUTSIDE);
        expect(flow.landed(HOME+"social-auth/yandex-oauth2").isEmpty() && flow.active());
        expect(flow.landed(space).equals(link) && !flow.active());
        expect(flow.step(idp) == Login.Step.OUTSIDE);
        flow.begin(HOME);
        expect(flow.step(idp) == Login.Step.CONFIRM);
        expect(flow.approve(idp) && flow.landed(space).isEmpty() && !flow.active());
        flow.begin(link);
        expect(flow.approve(idp));
        flow.reset();
        expect(flow.step(idp) == Login.Step.OUTSIDE);
        System.out.println("Passed " + checks + " navigation checks");
    }
}
