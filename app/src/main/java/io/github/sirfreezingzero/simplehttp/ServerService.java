package io.github.sirfreezingzero.simplehttp;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

import io.github.sirfreezingzero.simplehttp.core.AccessLog;
import io.github.sirfreezingzero.simplehttp.core.Auth;
import io.github.sirfreezingzero.simplehttp.core.HttpServer;
import io.github.sirfreezingzero.simplehttp.core.Options;
import io.github.sirfreezingzero.simplehttp.core.SiteHandler;
import io.github.sirfreezingzero.simplehttp.core.Tls;

import java.io.File;
import java.net.BindException;

/** Keeps sharing, or a page open in another browser, alive with a visible notification. Main thread only. */
public final class ServerService extends Service {
    static final int OFF = 0, STARTING = 1, ON = 2;
    static final AccessLog LOG = new AccessLog();

    private static final String SHARE = "share", STOP = "stop", KEEP = "keep", CHANNEL = "server";

    static int state = OFF;
    static String url, fingerprint, message;
    /** Elapsed-realtime millis, or 0 for no limit. */
    static long stopAt;
    static final Options OPTIONS = new Options();
    static final Auth AUTH = new Auth();
    static Runnable listener;

    private static ServerService running;
    private static WebSession kept;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::tick;
    private int run;
    private HttpServer server;
    private Net.Address address;
    private Network network;
    private ConnectivityManager.NetworkCallback watcher;
    private PowerManager.WakeLock cpu;
    private WifiManager.WifiLock wifi;

    static void startSharing(Context c) {
        c.startForegroundService(new Intent(c, ServerService.class).setAction(SHARE));
    }

    static void stopSharing() {
        if (running != null) running.stopShare(null);
    }

    /** Keeps a session going after its screen closes. */
    static void keep(Context c, WebSession s) {
        if (kept != null && kept != s) kept.close();
        kept = s;
        c.startForegroundService(new Intent(c, ServerService.class).setAction(KEEP));
        changed();
    }

    static boolean isKept(WebSession s) {
        return s != null && kept == s;
    }

    static WebSession kept() {
        return kept;
    }

    static void dropKept() {
        if (kept != null) kept.close();
        kept = null;
        if (running != null) running.settle();
        changed();
    }

    static int connections() {
        return running == null || running.server == null ? 0 : running.server.connections();
    }

    private static void changed() {
        if (listener != null) listener.run();
    }

    @Override public IBinder onBind(Intent i) {
        return null;
    }

    @Override public void onCreate() {
        running = this;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Server running", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        String action = i == null ? null : i.getAction();
        if (SHARE.equals(action) && state == OFF) {
            state = STARTING;
            message = null;
        }
        show();
        if (SHARE.equals(action) && state == STARTING) startShare();
        else if (STOP.equals(action)) {
            stopShare(null);
            dropKept();
        }
        settle();
        return START_NOT_STICKY;
    }

    private void show() {
        Notification n = notification();
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
    }

    private Notification notification() {
        String title = state == ON ? "Sharing " + OPTIONS.title : state == STARTING ? "Starting" : "Page open in browser";
        String text = state == ON ? url : state == STARTING ? "" : kept == null ? "" : kept.name;
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 0, new Intent(this, ServerService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text)
                .setContentIntent(open).setOngoing(true).setShowWhen(false).setVisibility(Notification.VISIBILITY_PRIVATE)
                .addAction(new Notification.Action.Builder(null, "Stop", stop).build());
        if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return b.build();
    }

    /** Ends the service once nothing needs it. */
    private void settle() {
        if (state == OFF && kept == null) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        } else {
            getSystemService(NotificationManager.class).notify(1, notification());
        }
    }

    private void startShare() {
        int mine = ++run;
        Prefs p = new Prefs(this);
        Uri folder = p.shareFolder();
        Net.Address a = Net.pick(this, p.iface());
        if (folder == null) {
            stopShare("Choose a folder first");
            return;
        }
        if (a == null) {
            stopShare(p.iface().isEmpty() ? "Connect to Wi-Fi or turn on your hotspot first" : "The chosen network isn't connected");
            return;
        }
        p.copyTo(OPTIONS);
        OPTIONS.title = SafStore.name(getContentResolver(), folder);
        if (OPTIONS.password.isEmpty()) {
            stopShare("This phone's secure key storage isn't working");
            return;
        }
        AUTH.reset();
        AUTH.onAttack = () -> main.post(() -> {
            if (mine == run) stopShare("Stopped: too many wrong passwords");
        });
        int port = p.port();
        File id = new File(getFilesDir(), "identity.bin");
        new Thread(() -> {
            HttpServer s = null;
            String error = null, print = null, origin = null;
            try {
                SafStore store = new SafStore(getContentResolver(), folder);
                if (store.find(java.util.Collections.emptyList()) == null) throw new SecurityException();
                Tls tls = Tls.load(id, Vault.INSTANCE);
                print = tls.fingerprint;
                SiteHandler h = new SiteHandler(store, OPTIONS, AUTH, a.ip.getHostAddress(), true, null);
                s = new HttpServer(a.ip, port, tls.context, h, LOG, "share");
                s.start();
                h.bound(s.port());
                origin = h.origin();
            } catch (BindException e) {
                error = "Port " + port + " is in use. Choose another.";
            } catch (SecurityException | IllegalArgumentException e) {
                error = "The folder is gone or no longer allowed. Choose it again.";
            } catch (Exception e) {
                error = "Couldn't start: " + e.getMessage();
            }
            HttpServer made = s;
            String err = error, fp = print, at = origin;
            main.post(() -> {
                if (mine != run || state != STARTING) {
                    if (made != null) made.close();
                } else if (err != null) {
                    if (made != null) made.close();
                    stopShare(err);
                } else {
                    began(made, a, at, fp, p.autoOff());
                }
            });
        }, "share-start").start();
        changed();
    }

    @SuppressLint("WakelockTimeout") // released in stopShare, which the auto-off timer also calls
    @SuppressWarnings("deprecation") // the replacement mode only works with the screen on
    private void began(HttpServer s, Net.Address a, String origin, String print, int minutes) {
        server = s;
        address = a;
        url = origin;
        fingerprint = print;
        state = ON;
        stopAt = minutes == 0 ? 0 : SystemClock.elapsedRealtime() + minutes * 60_000L;
        cpu = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "simplehttp:share");
        cpu.acquire();
        wifi = getApplicationContext().getSystemService(WifiManager.class).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "simplehttp:share");
        wifi.acquire();
        watch();
        main.postDelayed(tick, 5000);
        settle();
        changed();
    }

    /** Sharing never follows the phone to another network, even one that gives it the same address. */
    private void watch() {
        int mine = run;
        network = null;
        watcher = new ConnectivityManager.NetworkCallback() {
            @Override public void onLinkPropertiesChanged(Network n, LinkProperties lp) {
                main.post(() -> {
                    if (mine != run || address == null || !address.iface.equals(lp.getInterfaceName())) return;
                    if (network == null) network = n;
                    else if (!network.equals(n)) stopShare("Stopped: the network changed");
                });
            }

            @Override public void onLost(Network n) {
                main.post(() -> {
                    if (mine == run && n.equals(network)) stopShare("Stopped: the network was lost");
                });
            }
        };
        getSystemService(ConnectivityManager.class).registerNetworkCallback(
                new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), watcher);
    }

    private void tick() {
        if (state != ON) return;
        if (stopAt != 0 && SystemClock.elapsedRealtime() >= stopAt) stopShare("Stopped: time was up");
        else if (!Net.has(this, address)) stopShare("Stopped: the network was lost");
        else main.postDelayed(tick, 5000);
        changed();
    }

    private void stopShare(String why) {
        run++;
        main.removeCallbacks(tick);
        if (watcher != null) getSystemService(ConnectivityManager.class).unregisterNetworkCallback(watcher);
        watcher = null;
        if (server != null) {
            HttpServer s = server;
            new Thread(s::close, "share-stop").start(); // closing sockets counts as network use
        }
        server = null;
        address = null;
        if (cpu != null) cpu.release();
        if (wifi != null) wifi.release();
        cpu = null;
        wifi = null;
        AUTH.endAll();
        state = OFF;
        url = fingerprint = null;
        stopAt = 0;
        message = why;
        settle();
        changed();
    }

    @Override public void onDestroy() {
        if (state != OFF) stopShare(null);
        if (running == this) running = null;
    }
}
