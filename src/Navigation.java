package ru.pmtools.holsttablet;

import java.net.URI;
import java.util.Locale;

final class Navigation {
    static final String HOME = "https://app.holst.so/";
    enum Route { HOLST, BROWSER, BLOCK }

    static Route route(String link) {
        if (link == null) return Route.BLOCK;
        try {
            URI u = URI.create(link);
            String scheme = u.getScheme();
            if (u.getHost() == null || u.getRawUserInfo() != null || u.getPort() > 65535
                    || u.getPort() == 0) return Route.BLOCK;
            if (Boards.trusted(u)) return Route.HOLST;
            if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                return Route.BROWSER;
        } catch (IllegalArgumentException ignored) { }
        return Route.BLOCK;
    }

    // VIEW accepts only a complete Holst URL. Share sheets may include a title.
    static String incoming(String input, boolean shared) {
        if (input == null || input.length() > 16384) return "";
        String text = input.trim();
        if (!shared) return boardUrl(text);
        for (String token : text.split("\\s+")) {
            String url = boardUrl(token);
            if (!url.isEmpty()) return url;
        }
        return "";
    }

    private static String boardUrl(String text) {
        if (text.length() > 8192 || !text.regionMatches(true, 0, "https://app.holst.so/", 0, 21))
            return "";
        return Boards.normalize(text);
    }

    static boolean workspace(String link) {
        if (route(link) != Route.HOLST) return false;
        String path = URI.create(link).getRawPath();
        return path.isEmpty() || path.equals("/") ||
            path.matches("/(?:workspace|space)s?(?:/[a-zA-Z0-9_-]+){0,8}/?");
    }

    static String sharedWorkspace(String input, boolean shared) {
        if (input == null || input.length() > 16384) return "";
        String[] parts = shared ? input.trim().split("\\s+") : new String[]{input.trim()};
        for (String part : parts) {
            if (!workspace(part)) continue;
            URI u = URI.create(part);
            if (u.getRawQuery() == null && u.getRawFragment() == null)
                return u.getRawPath().isEmpty() ? HOME : part;
        }
        return "";
    }

    // Only the site's own Yandex sign-in link may start this top-level flow.
    static boolean startYandex(String link) {
        if (route(link) != Route.BROWSER) return false;
        URI u = URI.create(link);
        if (!"https".equalsIgnoreCase(u.getScheme()) || !"oauth.yandex.ru".equalsIgnoreCase(u.getRawAuthority())
                || !"/authorize".equals(u.getRawPath()) || u.getRawQuery() == null) return false;
        boolean found = false;
        for (String pair : u.getRawQuery().split("&")) {
            int eq = pair.indexOf('=');
            if (eq < 0 || !pair.substring(0, eq).equals("redirect_uri")) continue;
            if (found) return false;
            try {
                String dest = java.net.URLDecoder.decode(pair.substring(eq+1), "UTF-8");
                if (!(HOME + "social-auth/yandex-oauth2").equals(dest)) return false;
                found = true;
            } catch (java.io.UnsupportedEncodingException | IllegalArgumentException bad) { return false; }
        }
        return found;
    }

    static boolean yandexPage(String link) {
        if (route(link) != Route.BROWSER) return false;
        URI u = URI.create(link);
        return "https".equalsIgnoreCase(u.getScheme()) && u.getPort() == -1 &&
            u.getHost().toLowerCase(Locale.ROOT).matches("(passport|oauth|id)\\.yandex\\.(ru|com|com\\.tr|kz|by)");
    }

    static final class Login {
        enum Step { OUTSIDE, CONFIRM, CONTINUE, BLOCK }
        private boolean signingIn;
        private String target;
        // Exact HTTPS hosts approved for this sign-in only. Never save a redirect URL.
        private final java.util.HashSet<String> approved = new java.util.HashSet<>();

        static String secureHost(String link) {
            if (route(link) != Route.BROWSER) return "";
            URI uri = URI.create(link);
            if (!"https".equalsIgnoreCase(uri.getScheme()) ||
                    (uri.getPort() != -1 && uri.getPort() != 443)) return "";
            return uri.getHost().toLowerCase(Locale.ROOT);
        }

        Step step(String link) {
            if (!signingIn || route(link) == Route.HOLST) return Step.OUTSIDE;
            String host = secureHost(link);
            if (host.isEmpty()) return Step.BLOCK;
            if (yandexPage(link) || approved.contains(host)) return Step.CONTINUE;
            if (identityProvider(link) || host.equals("accounts.google.com") ||
                    host.endsWith(".accounts.google.com")) return Step.OUTSIDE;
            return Step.CONFIRM;
        }

        boolean approve(String link) {
            if (step(link) != Step.CONFIRM) return false;
            return approved.add(secureHost(link));
        }
        boolean active() { return signingIn; }
        void begin(String opened) {
            approved.clear();
            signingIn = true;
            target = incoming(opened, false);
        }
        void reset() { signingIn = false; target = null; approved.clear(); }
        // Never replay the callback. Let Holst finish before opening a pending board once.
        String landed(String location) {
            if (!signingIn || route(location) != Route.HOLST) return "";
            URI uri = URI.create(location);
            if (uri.getRawPath().startsWith("/social-auth/")) return "";
            String next = workspace(location) ? target : "";
            reset();
            return next;
        }
    }

    // Only keep the board path. Workspace, login and invite pages are transient.
    static String viewedBoard(String location) {
        String url = incoming(location, false);
        if (url.isEmpty() || !Boards.sameBoard(url, url)) return "";
        return "https://app.holst.so" + URI.create(url).getRawPath();
    }

    static int restore(Boards boards, String saved) {
        String last = viewedBoard(saved);
        Boards.Item current = boards.current();
        if (!last.isEmpty()) {
            if (current != null && Boards.sameBoard(current.url, last)) return boards.selected;
            for (int i = 0; i < boards.items.size(); i++)
                if (Boards.sameBoard(boards.items.get(i).url, last)) return i;
            // A board reached through the website has no tab yet.
            return accept(boards, last);
        }
        if (current != null && !viewedBoard(current.url).isEmpty()) return boards.selected;
        for (int i = 0; i < boards.items.size(); i++)
            if (!viewedBoard(boards.items.get(i).url).isEmpty()) return i;
        return -1;
    }

    static int accept(Boards boards, String url) {
        for (int i = 0; i < boards.items.size(); i++)
            if (boards.items.get(i).url.equals(url)) return i;
        boards.put(-1, "Доска " + (boards.items.size()+1), url);
        return boards.selected;
    }

    static boolean identityProvider(String link) {
        if (route(link) != Route.BROWSER) return false;
        String host = URI.create(link).getHost().toLowerCase(Locale.ROOT);
        return host.equals("accounts.google.com") || host.equals("oauth2.googleapis.com")
            || host.matches("(passport|oauth|id)\\.yandex\\.(ru|com|com\\.tr|kz|by)");
    }

    // Bookmarks open through Android. Never persist an OAuth URL from a redirect.
    static String bookmark(String input) {
        String board = Boards.normalize(input);
        if (!board.isEmpty()) return board;
        String link = input.trim();
        if (route(link) != Route.BROWSER || identityProvider(link)) return "";
        URI u = URI.create(link);
        if (!"https".equalsIgnoreCase(u.getScheme()) || "app.holst.so".equalsIgnoreCase(u.getHost()))
            return "";
        return u.toASCIIString();
    }
}
