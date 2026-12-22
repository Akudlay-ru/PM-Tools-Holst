package ru.pmtools.holsttablet;

import java.net.URI;
import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Boards {
    private static final Pattern EMBED = Pattern.compile(
        "(?is)^<iframe\\b[^>]*?\\s+src\\s*=\\s*([\"'])(.*?)\\1");
    private static final Pattern PATH = Pattern.compile(
        "/(?:share/b|board|invite)/[a-zA-Z0-9_-]+/?");

    static final class Item {
        final String name, url;
        String siteTitle = "";

        String label() {
            if (!siteTitle.isEmpty()) return siteTitle;
            if (Navigation.route(url) == Navigation.Route.HOLST &&
                    (name.matches("(?i)https?://.*") || name.matches("Доска [0-9]+")))
                return "Открыть доску";
            return name;
        }

        String listName() {
            if (!siteTitle.isEmpty() && (name.matches("(?i)https?://.*") || name.matches("Доска [0-9]+")))
                return siteTitle;
            return name;
        }

        Item(String name, String url) {
            this.name = name;
            this.url = url;
        }
    }

    final ArrayList<Item> items = new ArrayList<>();
    int selected = -1;

    static Boards defaults() {
        return new Boards();
    }

    static boolean trusted(URI uri) {
        return "https".equalsIgnoreCase(uri.getScheme())
            && "app.holst.so".equalsIgnoreCase(uri.getRawAuthority());
    }

    static String normalize(String input) {
        String s = input.trim();
        Matcher embed = EMBED.matcher(s);
        if (embed.find()) s = embed.group(2).trim().replace("&amp;", "&");
        try {
            URI u = URI.create(s);
            if (!trusted(u) || !PATH.matcher(u.getRawPath()).matches()) return "";
            String path = u.getRawPath().replaceFirst("/$", "");
            return "https://app.holst.so" + path
                + (u.getRawQuery() == null ? "" : "?" + u.getRawQuery())
                + (u.getRawFragment() == null ? "" : "#" + u.getRawFragment());
        } catch (IllegalArgumentException ex) {
            return "";
        }
    }

    static boolean sameBoard(String saved, String location) {
        if (saved == null || location == null) return false;
        String a = normalize(saved), b = normalize(location);
        if (a.isEmpty() || b.isEmpty()) return false;
        String x = URI.create(a).getPath(), y = URI.create(b).getPath();
        return !x.startsWith("/invite/") && !y.startsWith("/invite/")
            && x.substring(x.lastIndexOf('/')).equals(y.substring(y.lastIndexOf('/')));
    }

    Item current() {
        return selected >= 0 && selected < items.size() ? items.get(selected) : null;
    }

    void put(int index, String name, String raw) {
        String url = Navigation.bookmark(raw);
        if (name.trim().isEmpty()) throw new IllegalArgumentException("Укажите название.");
        if (url.isEmpty()) throw new IllegalArgumentException(
            "Вставьте ссылку на доску Holst или обычную HTTPS-ссылку на сайт.");
        for (int i = 0; i < items.size(); ++i) {
            if (i != index && items.get(i).url.equals(url))
                throw new IllegalArgumentException("Эта ссылка уже есть в списке.");
        }
        Item item = new Item(name.trim(), url);
        if (index < 0) {
            items.add(item);
            selected = items.size() - 1;
        } else {
            Item previous = items.get(index);
            if (sameBoard(previous.url, url)) item.siteTitle = previous.siteTitle;
            items.set(index, item);
        }
    }

    static String cleanTitle(String raw) {
        if (raw == null || raw.length() > 1024) return "";
        String title = raw.replaceAll("[\\p{Cntrl}\\s\\u00a0]+", " ").trim()
            .replaceFirst("(?iu) +[-–—|·] *(?:Holst(?:\\.so)?|Холст)$", "")
            .replaceFirst("(?iu)^(?:Holst(?:\\.so)?|Холст) *[-–—|·] +", "").trim();
        if (title.matches("(?iu)(?:Holst(?:\\.so)?|Холст|Вход|Авторизация|Войти|Sign in|Login|Загрузка[.…]*|Loading[.…]*|https?://.*|app\\.holst\\.so/.*)"))
            return "";
        return title;
    }

    boolean updateTitle(String location, String raw) {
        if (current() == null || !sameBoard(current().url, location)) return false;
        String title = cleanTitle(raw);
        if (title.isEmpty()) return false;
        boolean changed = false;
        for (Item item : items) {
            if (sameBoard(item.url, location) && !title.equals(item.siteTitle)) {
                item.siteTitle = title;
                changed = true;
            }
        }
        return changed;
    }

    void remove(int i) {
        items.remove(i);
        if (i < selected || selected >= items.size()) selected--;
    }
}
