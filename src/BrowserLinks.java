package ru.pmtools.holsttablet;

import android.app.Activity;
import android.app.PendingIntent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Build;
import java.util.ArrayList;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

final class BrowserLinks {
    private BrowserLinks() {}

    // Custom Tabs inserts the current URL. The explicit destination only accepts
    // normal Holst board and workspace links through the same checks as ACTION_VIEW.
    private static void returnButton(Activity activity, Intent tab) {
        Intent back = new Intent(activity, HolstActivity.class).setAction(Intent.ACTION_VIEW)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
        PendingIntent open = PendingIntent.getActivity(activity, 41, back, flags);
        String label = "Открыть в Холсте";
        String prefix = "android.support.customtabs.";
        Bundle menu = new Bundle();
        menu.putString(prefix + "customaction.MENU_ITEM_TITLE", label);
        menu.putParcelable(prefix + "customaction.PENDING_INTENT", open);
        ArrayList<Bundle> items = new ArrayList<>();
        items.add(menu);
        tab.putParcelableArrayListExtra(prefix + "extra.MENU_ITEMS", items);
        int size = Math.round(24 * activity.getResources().getDisplayMetrics().density);
        Bitmap icon = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Drawable logo = activity.getApplicationInfo().loadIcon(activity.getPackageManager());
        logo.setBounds(0, 0, size, size);
        logo.draw(new Canvas(icon));
        Bundle action = new Bundle();
        action.putInt(prefix + "customaction.ID", 0);
        action.putParcelable(prefix + "customaction.ICON", icon);
        action.putString(prefix + "customaction.DESCRIPTION", label);
        action.putParcelable(prefix + "customaction.PENDING_INTENT", open);
        tab.putExtra(prefix + "extra.ACTION_BUTTON_BUNDLE", action);
    }

    static void open(Activity activity, String link) {
        if (Navigation.route(link) == Navigation.Route.BLOCK) return;
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(link));
        intent.addCategory(Intent.CATEGORY_BROWSABLE);
        // A browser without Custom Tabs support treats this as a normal web link.
        Bundle extras = new Bundle();
        extras.putBinder("android.support.customtabs.extra.SESSION", null);
        intent.putExtras(extras);
        returnButton(activity, intent);
        intent.putExtra("android.support.customtabs.extra.TITLE_VISIBILITY", 1);
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException ex) {
            Toast.makeText(activity, "Не удалось открыть ссылку в браузере.", Toast.LENGTH_LONG).show();
        }
    }
}
