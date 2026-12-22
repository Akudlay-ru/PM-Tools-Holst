package ru.pmtools.holsttablet;

import java.net.URI;
import java.util.Locale;

final class Navigation {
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
