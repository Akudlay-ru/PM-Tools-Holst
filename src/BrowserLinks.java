package ru.pmtools.holsttablet;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

final class BrowserLinks {
    private BrowserLinks() {}

    static void open(Activity activity, String link) {
        if (Navigation.route(link) == Navigation.Route.BLOCK) return;
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(link));
        intent.addCategory(Intent.CATEGORY_BROWSABLE);
        // A browser without Custom Tabs support treats this as a normal web link.
        Bundle extras = new Bundle();
        extras.putBinder("android.support.customtabs.extra.SESSION", null);
        intent.putExtras(extras);
        intent.putExtra("android.support.customtabs.extra.TITLE_VISIBILITY", 1);
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException ex) {
            Toast.makeText(activity, "Не удалось открыть ссылку в браузере.", Toast.LENGTH_LONG).show();
        }
    }
}
