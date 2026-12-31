package com.forhernt.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.view.Display;

/** Keeps the app, and so Windows, running while the user is elsewhere; its notification leads back. */
public final class SessionService extends Service {
    private static final String CHANNEL = "session", STOP = "com.forhernt.app.STOP", SETUP = "com.forhernt.app.SETUP";
    static final String SLEEP_TIMEOUT = "com.forhernt.app.SLEEP_TIMEOUT";
    private static final String SLEEP = "com.forhernt.app.SLEEP";
    private static final String RETURN_PHONE = "com.forhernt.app.RETURN_PHONE";
    /** WindowManager.LayoutParams.TYPE_PRESENTATION (FIRST_SYSTEM_WINDOW + 37), hidden in the SDK. */
    private static final int TYPE_PRESENTATION = 2037;
    private static volatile SessionService running;
    private boolean setup;
    private boolean externalActive;
    private String externalName;
    private PowerManager.WakeLock externalWakeLock;
    private PowerManager.WakeLock sessionWakeLock;
    private boolean cameraPermitted;

    /** A Windows program has asked for the camera: on Android 14+ the service holds the camera type while the camera process may open it. */
    void cameraAsked() {
        boolean now = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
        if (now == cameraPermitted) return;
        cameraPermitted = now;
        if (setup) return;
        Notification n = buildSessionNotification();
        try {
            if (Build.VERSION.SDK_INT >= 34)
                startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE |
                        (cameraPermitted ? ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA : 0));
            else startForeground(1, n);
        } catch (RuntimeException e) {
            android.util.Log.i(Kernel.TAG, "camera foreground: " + e);
        }
    }

    static SessionService instance() {
        return running;
    }

    /** Creates a Presentation-capable window context on {@code display} independent of any Activity. */
    Context presentationContext(Display display) {
        if (display == null) return null;
        if (Build.VERSION.SDK_INT >= 30) {
            return createDisplayContext(display).createWindowContext(TYPE_PRESENTATION, null);
        }
        return createDisplayContext(display);
    }

    /** Updates wake lock and foreground notification while Windows is projected onto an external display. */
    void setExternalActive(boolean active, String displayName) {
        externalActive = active;
        externalName = displayName;
        if (active) {
            if (externalWakeLock == null) {
                PowerManager pm = getSystemService(PowerManager.class);
                if (pm != null) {
                    externalWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, Brand.NAME + ":external");
                    externalWakeLock.setReferenceCounted(false);
                }
            }
            if (externalWakeLock != null && !externalWakeLock.isHeld()) externalWakeLock.acquire();
        } else if (externalWakeLock != null && externalWakeLock.isHeld()) {
            externalWakeLock.release();
        }
        if (!setup) Session.get(this).sleep.visibilityChanged();
        refresh();
    }

    void refresh() {
        if (!setup) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.notify(1, buildSessionNotification());
        }
    }

    private Notification buildSessionNotification() {
        SessionSleep sleep = Session.get(this).sleep;
        PendingIntent open = opener(this);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, SessionService.class).setAction(STOP),
                PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(getString(sleep.asleep() ? R.string.sleeping :
                        sleep.pending() ? R.string.sleep_pending : R.string.running))
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true);
        if (externalActive) {
            String name = externalName != null && !externalName.isEmpty() ? externalName : getString(R.string.bar_external);
            b.setContentText(getString(R.string.external_notif_text, name));
            PendingIntent back = PendingIntent.getService(this, 2,
                    new Intent(this, SessionService.class).setAction(RETURN_PHONE),
                    PendingIntent.FLAG_IMMUTABLE);
            b.addAction(new Notification.Action.Builder(null, getString(R.string.external_return_phone), back).build());
        } else if (sleep.asleep()) {
            b.setContentText(getString(R.string.sleep_resume_about));
            b.addAction(new Notification.Action.Builder(null, getString(R.string.sleep_resume), open).build());
        } else {
            PendingIntent pause = PendingIntent.getService(this, 3, new Intent(this, SessionService.class).setAction(SLEEP),
                    PendingIntent.FLAG_IMMUTABLE);
            b.addAction(new Notification.Action.Builder(null, getString(R.string.sleep_label), pause).build());
        }
        b.addAction(new Notification.Action.Builder(null, getString(R.string.turn_off), stop).build());
        return b.build();
    }

    static void start(Context ctx) {
        start(ctx, null);
    }

    /** While the Windows files are being made, which takes minutes. */
    static void startSetup(Context ctx) {
        start(ctx, SETUP);
    }

    private static void start(Context ctx, String action) {
        try {
            ctx.startForegroundService(new Intent(ctx, SessionService.class).setAction(action));
        } catch (IllegalStateException e) {  // not while in the background
            android.util.Log.i(Kernel.TAG, "service: " + e);
        }
    }

    static void stop(Context ctx) {
        ctx.stopService(new Intent(ctx, SessionService.class));
    }

    private static PendingIntent opener(Context ctx) {
        return PendingIntent.getActivity(ctx, 0, new Intent(ctx, MainActivity.class).setAction(Intent.ACTION_MAIN),
                PendingIntent.FLAG_IMMUTABLE);
    }

    private static Notification.Builder atWork(Context ctx) {
        return new Notification.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(ctx.getString(R.string.work_title)).setContentIntent(opener(ctx)).setOngoing(true)
                .setOnlyAlertOnce(true);
    }

    private static volatile int lastPercent = -1, lastWhat;

    /** How far the setup is. */
    static void progress(Context ctx, int percent, int what) {
        if (percent == lastPercent && what == lastWhat) return;
        lastPercent = percent;
        lastWhat = what;
        if (!active) return;
        NotificationManager m = ctx.getSystemService(NotificationManager.class);
        if (m == null) return;
        m.notify(1, atWork(ctx).setContentText(ctx.getString(what) + " \u00b7 " + percent + "%")
                .setProgress(100, percent, false).build());
    }

    /** The user is back in the app: a message of the setup about its end is no longer news. */
    static void clearDone(Context ctx) {
        NotificationManager m = ctx.getSystemService(NotificationManager.class);
        if (m != null) m.cancel(2);
    }

    /** The end of the setup, for a user who is elsewhere. */
    static void tell(Context ctx, String what) {
        NotificationManager m = ctx.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel("setup", ctx.getString(R.string.channel_setup),
                NotificationManager.IMPORTANCE_DEFAULT));
        m.notify(2, new Notification.Builder(ctx, "setup").setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(what).setContentIntent(opener(ctx)).setAutoCancel(true).build());
    }

    private static volatile boolean active;  // the setup's notification is there

    /** Windows keeps running with the screen off and on the lock screen. */
    private void keepSessionAwake(boolean on) {
        if (on) {
            if (sessionWakeLock == null) {
                PowerManager pm = getSystemService(PowerManager.class);
                if (pm == null) return;
                sessionWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, Brand.NAME + ":session");
                sessionWakeLock.setReferenceCounted(false);
            }
            if (!sessionWakeLock.isHeld()) sessionWakeLock.acquire();
        } else if (sessionWakeLock != null && sessionWakeLock.isHeld()) {
            sessionWakeLock.release();
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = this;
    }

    @Override
    public void onDestroy() {
        if (running == this) running = null;
        if (externalWakeLock != null && externalWakeLock.isHeld()) externalWakeLock.release();
        externalWakeLock = null;
        keepSessionAwake(false);
        super.onDestroy();
        active = false;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        if (intent != null && (SLEEP.equals(intent.getAction()) || SLEEP_TIMEOUT.equals(intent.getAction()))) {
            Session session = Session.get(this);
            if (session.running()) {
                if (SLEEP.equals(intent.getAction())) session.sleep.request();
                else session.sleep.onTimeout();
            } else if (!setup) stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && STOP.equals(intent.getAction())) {
            Session.get(this).stop();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && RETURN_PHONE.equals(intent.getAction())) {
            Session.get(this).external().bringBack();
            return START_NOT_STICKY;
        }
        setup = intent != null && SETUP.equals(intent.getAction());
        keepSessionAwake(!setup);
        if (setup) {
            lastPercent = -1;
            lastWhat = 0;
        }
        NotificationChannel ch = new NotificationChannel(CHANNEL, getString(R.string.running), NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
        Notification n = setup ? atWork(this).build() : buildSessionNotification();
        if (Build.VERSION.SDK_INT >= 34)
            startForeground(1, n, setup ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE :
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE | (cameraPermitted ? ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA : 0));
        else startForeground(1, n);
        active = setup;
        if (!setup) Session.get(this).external().onServiceReady(this);
        return START_NOT_STICKY;
    }

    @Override
    public void onTaskRemoved(Intent intent) {
        if (!setup) return;
        // Swiped from the recent apps: the install goes on in the background; the notification still leads back.
        Setup s = Setup.current();
        if (s == null || !s.working()) stopSelf();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
