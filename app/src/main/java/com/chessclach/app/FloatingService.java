package com.chessclach.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Keeps the floating chess window on top of other apps. */
public class FloatingService extends Service {
    private static final String STOP = "com.chessclach.app.STOP";
    private static final String CHANNEL = "board";
    private static final int MIN_WIDTH_DP = 220;

    private WindowManager windows;
    private WindowManager.LayoutParams params;
    private LinearLayout root;
    private GamePanel panel;
    private SharedPreferences prefs;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startInForeground();
        if ((intent != null && STOP.equals(intent.getAction())) || !Settings.canDrawOverlays(this)) {
            stopSelf();
        } else if (root == null) {
            showWindow();
        }
        return START_NOT_STICKY;
    }

    private void startInForeground() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(
                new NotificationChannel(CHANNEL, "Плавающая доска", NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 0,
                new Intent(this, FloatingService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.wn)
                .setContentTitle("ChessClach")
                .setContentText("Нажми, чтобы закрыть доску")
                .setContentIntent(stop)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, notification);
        }
    }

    private void showWindow() {
        Context themed = new ContextThemeWrapper(this, android.R.style.Theme_Material);
        windows = getSystemService(WindowManager.class);
        prefs = getSharedPreferences("chess", MODE_PRIVATE);

        root = new LinearLayout(themed);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(4), dp(4), dp(4), dp(4));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF2262421);
        bg.setCornerRadius(dp(10));
        root.setBackground(bg);

        // Handle bar above the board: move, resize, close.
        LinearLayout bar = new LinearLayout(themed);
        TextView move = handle(themed, "✥ Двигать");
        TextView resize = handle(themed, "⤡ Размер");
        TextView close = handle(themed, "✕");
        bar.addView(move, new LinearLayout.LayoutParams(0, dp(34), 1));
        bar.addView(resize, new LinearLayout.LayoutParams(0, dp(34), 1));
        bar.addView(close, new LinearLayout.LayoutParams(dp(40), dp(34)));
        root.addView(bar);

        panel = new GamePanel(themed, this::setKeyboardEnabled);
        root.addView(panel);
        // A tap on the app underneath gives the keyboard and the Back button back to it.
        root.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_OUTSIDE) panel.closeKeyboard();
            return false;
        });

        params = new WindowManager.LayoutParams(
                clampWidth(prefs.getInt("width", dp(280))),
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = prefs.getInt("x", dp(20));
        params.y = prefs.getInt("y", dp(80));
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN;
        keepOnScreen();

        move.setOnTouchListener(new Drag() {
            @Override
            void onDrag(int dx, int dy) {
                params.x = startX + dx;
                params.y = startY + dy;
            }
        });
        resize.setOnTouchListener(new Drag() {
            @Override
            void onDrag(int dx, int dy) {
                // Right or down grows the window, left or up shrinks it.
                params.width = clampWidth(startWidth + (Math.abs(dx) > Math.abs(dy) ? dx : dy));
            }
        });
        close.setOnClickListener(v -> stopSelf());

        windows.addView(root, params);
    }

    private abstract class Drag implements android.view.View.OnTouchListener {
        int startX, startY, startWidth;
        private float downX, downY;

        abstract void onDrag(int dx, int dy);

        @Override
        public boolean onTouch(android.view.View v, MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                startX = params.x;
                startY = params.y;
                startWidth = params.width;
                downX = e.getRawX();
                downY = e.getRawY();
            } else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                onDrag(Math.round(e.getRawX() - downX), Math.round(e.getRawY() - downY));
                keepOnScreen();
                windows.updateViewLayout(root, params);
            } else if (e.getAction() == MotionEvent.ACTION_UP) {
                prefs.edit().putInt("x", params.x).putInt("y", params.y).putInt("width", params.width).apply();
            }
            return true;
        }
    }

    private int clampWidth(int width) {
        DisplayMetrics screen = getResources().getDisplayMetrics();
        // The window is taller than it is wide by the bar, status line and buttons.
        int max = Math.min(screen.widthPixels, screen.heightPixels - dp(180));
        return Math.max(dp(MIN_WIDTH_DP), Math.min(max, width));
    }

    private void keepOnScreen() {
        DisplayMetrics screen = getResources().getDisplayMetrics();
        params.x = Math.max(0, Math.min(params.x, screen.widthPixels - params.width));
        params.y = Math.max(0, Math.min(params.y, screen.heightPixels - dp(100)));
    }

    private void setKeyboardEnabled(boolean enabled) {
        if (root == null || params == null || root.getWindowToken() == null) return;
        params.flags = enabled
                ? WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                : WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        windows.updateViewLayout(root, params);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (root == null) return;
        params.width = clampWidth(params.width);
        keepOnScreen();
        windows.updateViewLayout(root, params);
    }

    private TextView handle(Context context, String text) {
        TextView v = new TextView(context);
        v.setText(text);
        v.setTextColor(0xFFCFCBC4);
        v.setTextSize(13);
        v.setGravity(Gravity.CENTER);
        return v;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onDestroy() {
        if (panel != null) panel.destroy();
        if (root != null) windows.removeView(root);
        root = null;
        super.onDestroy();
    }
}
