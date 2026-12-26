package com.shanshan.keyboard.app;

import android.app.Activity;
import android.app.AppOpsManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.view.Display;
import android.view.View;

import com.shanshan.keyboard.KeyboardView;

/**
 * Lights the keyboard with what the screen shows above it. Android calls that recording the screen, and only allows it to a
 * service with a notification. A tiny copy of the screen is made while the keyboard is open and something moves. It goes to
 * the keyboard and nowhere else.
 *
 * Android asks before every recording and ends it when the phone is locked, unless this was run once from a computer:
 * adb shell appops set com.shanshan.keyboard PROJECT_MEDIA allow
 */
public final class ScreenLight extends Service {
    private static final String RESULT = "result", CHANNEL = "screen_light", OP_PROJECT_MEDIA = "android:project_media";
    /** The narrow side of the copy, in pixels. Small, but enough to average several pixels for each one that is used. */
    private static final int COPY_SIZE = 192;
    /** Milliseconds between two pictures at least. The keyboard glides from one to the next at the screen's full rate. */
    private static final int INTERVAL_MS = 16, SAVING_MS = 100;

    /** Null while the screen isn't recorded. All of these are only used on the UI thread. */
    private static ScreenLight running;
    private static KeyboardView keyboard;
    private static boolean asking;
    /** The user or another recording ended this one. Only one can run, so starting again could end theirs. */
    private static boolean ended;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final HandlerThread thread = new HandlerThread("Screen light");
    private Handler worker;
    private PowerManager power;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;

    /** Where the pictures go, or null. */
    private volatile KeyboardView target;
    /** The share of the screen's height that is above the keyboard. */
    private volatile float above = 1;
    private boolean scheduled;
    private long last;
    private final View.OnLayoutChangeListener onLayout = (view, l, t, r, b, oldL, oldT, oldR, oldB) -> findKeyboard();

    /** Starts if that is possible without a question, such as after the phone was restarted. */
    static void startQuietly(Context context) {
        if (!ended && isAllowed(context)) {
            start(context);
        }
    }

    /** Whether Android lets the app record without asking, also after the phone was locked. */
    private static boolean isAllowed(Context context) {
        return context.getSystemService(AppOpsManager.class).unsafeCheckOpNoThrow(OP_PROJECT_MEDIA, Process.myUid(),
                context.getPackageName()) == AppOpsManager.MODE_ALLOWED;
    }

    /** Android may ask the user. */
    static void start(Context context) {
        if (running == null && !asking) {
            asking = true;
            context.startActivity(new Intent(context, Ask.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS));
        }
    }

    static void stop(Context context) {
        context.stopService(new Intent(context, ScreenLight.class));
    }

    /** @param view the keyboard that is open now, or null */
    static void showOn(KeyboardView view) {
        keyboard = view;
        if (running != null) {
            running.show();
        }
    }

    /** Only passes on Android's question, and shows nothing itself. */
    public static final class Ask extends Activity {
        @Override
        protected void onCreate(Bundle state) {
            super.onCreate(state);
            if (state == null) {
                startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(), 0);
            }
        }

        @Override
        protected void onActivityResult(int request, int result, Intent data) {
            if (result == RESULT_OK) {
                startForegroundService(new Intent(this, ScreenLight.class).putExtra(RESULT, data));
            }
            finish();
        }

        @Override
        protected void onDestroy() {
            asking = false;
            super.onDestroy();
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        power = getSystemService(PowerManager.class);
        thread.start();
        worker = new Handler(thread.getLooper());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL,
                getString(R.string.setting_screen_light), NotificationManager.IMPORTANCE_MIN));
        startForeground(1, new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.icon_keys)
                .setContentTitle(getString(R.string.setting_screen_light)).build(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        if (projection != null) {
            return START_NOT_STICKY;
        }
        projection = getSystemService(MediaProjectionManager.class).getMediaProjection(Activity.RESULT_OK,
                intent.getParcelableExtra(RESULT, Intent.class));
        projection.registerCallback(new MediaProjection.Callback() {
            @Override
            public void onStop() {
                ended = true;
                stopSelf();
            }
        }, ui);
        Point size = copySize();
        display = projection.createVirtualDisplay(CHANNEL, size.x, size.y, getResources().getConfiguration().densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, null, null, null);
        running = this;
        ended = false;
        show();
        return START_NOT_STICKY;
    }

    private Point copySize() {
        Point screen = new Point();
        getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY).getRealSize(screen);
        float scale = (float) COPY_SIZE / Math.min(screen.x, screen.y);
        return new Point(Math.round(screen.x * scale), Math.round(screen.y * scale));
    }

    /** Android only copies the screen while there is somewhere to put it. */
    private void show() {
        KeyboardView view = keyboard;
        // On a second screen, such as a folded phone's, this would be the wrong picture
        if (view != null && view.getDisplay() != null && view.getDisplay().getDisplayId() != Display.DEFAULT_DISPLAY) {
            view = null;
        }
        if (view == target) {
            return;
        }
        if (target != null) {
            target.removeOnLayoutChangeListener(onLayout);
            target.clearPicture();
        }
        target = view;
        if (view == null) {
            display.setSurface(null);
            closeReader();
            return;
        }
        view.addOnLayoutChangeListener(onLayout);
        findKeyboard();
        openReader();
    }

    private void findKeyboard() {
        int[] place = new int[2];
        target.getLocationOnScreen(place);
        Point screen = new Point();
        target.getDisplay().getRealSize(screen);
        above = Math.max(.1f, Math.min(1, (float) place[1] / screen.y));
    }

    private void openReader() {
        closeReader();
        Point size = copySize();
        reader = ImageReader.newInstance(size.x, size.y, PixelFormat.RGBA_8888, 3);
        reader.setOnImageAvailableListener(from -> {
            if (!scheduled) {
                scheduled = true;
                worker.postAtTime(() -> take(from), last + interval());
            }
        }, worker);
        display.resize(size.x, size.y, getResources().getConfiguration().densityDpi);
        display.setSurface(reader.getSurface());
    }

    private void closeReader() {
        ImageReader old = reader;
        reader = null;
        if (old != null) {
            old.setOnImageAvailableListener(null, null);
            worker.post(old::close);
        }
    }

    private int interval() {
        return power.isPowerSaveMode() ? SAVING_MS : INTERVAL_MS;
    }

    /** On the worker. */
    private void take(ImageReader from) {
        scheduled = false;
        last = SystemClock.uptimeMillis();
        KeyboardView view = target;
        try (Image image = from.acquireLatestImage()) {
            if (image != null && view != null) {
                Image.Plane plane = image.getPlanes()[0];
                int[] picture = ScreenCopy.shrink(plane.getBuffer(), plane.getRowStride(), image.getWidth(),
                        Math.round(image.getHeight() * above));
                if (picture != null) {
                    view.setPicture(picture, interval());
                } else {
                    ui.post(view::clearPicture);
                }
            }
        } catch (IllegalStateException e) {
            // Closed in the meantime
        }
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if (target != null) {
            openReader();
        }
    }

    @Override
    public void onDestroy() {
        running = null;
        if (target != null) {
            target.removeOnLayoutChangeListener(onLayout);
            target.clearPicture();
            target = null;
        }
        if (display != null) {
            display.release();
        }
        closeReader();
        if (projection != null) {
            projection.stop();
        }
        thread.quitSafely();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
