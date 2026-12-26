package com.shanshan.keyboard.app;

import android.app.WallpaperColors;
import android.app.WallpaperManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;

import com.shanshan.keyboard.Tint;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Finds the colors that light the keyboard: those of the app's icon, or of the wallpaper if the icon has none. */
final class AppColors {
    private static final int ICON_SIZE = 48;

    private final Context context;
    private final Consumer<Tint> onChange;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    /** Null for apps without colors. Only used on the UI thread, like everything but the reading of an icon. */
    private final Map<String, Tint> known = new HashMap<>();
    private String app;

    /** @param onChange gets the colors, on the UI thread */
    AppColors(Context context, Consumer<Tint> onChange) {
        this.context = context;
        this.onChange = onChange;
    }

    /** @param app the package that is typed into, or null */
    void show(String app) {
        this.app = app;
        if (app == null || known.containsKey(app)) {
            show();
            return;
        }
        worker.execute(() -> {
            Tint tint = ofIcon(app);
            ui.post(() -> {
                known.put(app, tint);
                if (app.equals(this.app)) {
                    show();
                }
            });
        });
    }

    /** Also after the wallpaper changed. */
    void show() {
        Tint tint = known.get(app);
        onChange.accept(tint != null ? tint : ofWallpaper());
    }

    void stop() {
        worker.shutdown();
        ui.removeCallbacksAndMessages(null);
    }

    private Tint ofIcon(String app) {
        try {
            Drawable icon = context.getPackageManager().getApplicationIcon(app);
            Bitmap picture = Bitmap.createBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888);
            icon.setBounds(0, 0, ICON_SIZE, ICON_SIZE);
            icon.draw(new Canvas(picture));
            int[] pixels = new int[ICON_SIZE * ICON_SIZE];
            picture.getPixels(pixels, 0, ICON_SIZE, 0, 0, ICON_SIZE, ICON_SIZE);
            return Tint.ofIcon(pixels);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private Tint ofWallpaper() {
        WallpaperColors colors = WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM);
        if (colors == null) {
            return Tint.NONE;
        }
        int main = colors.getPrimaryColor().toArgb();
        return new Tint(main, colors.getSecondaryColor() == null ? main : colors.getSecondaryColor().toArgb());
    }
}
