package com.kl.travel;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * On every open, asks the KL download page on GitHub whether a newer version of this app exists.
 * Settings choose what happens: download and install it, just say so, or don't look.
 * Never runs for installs that came from Google Play (Play updates those).
 */
public final class UpdateCheck {
    public static final String APP = "KL Travel";
    public static final String AUTO = "auto", NOTIFY = "notify", OFF = "off";
    public static final String[] MODES = {AUTO, NOTIFY, OFF};
    public static final String[] LABELS = {"Download and install automatically", "Just check and tell me", "Off"};
    public static final String TITLE = "When the app opens, look for updates";
    private static final String LIST = "https://poleman16ft-dev.github.io/apps/apps.json";
    private static final String PREFS = "kl_update_check";

    private static volatile boolean busy;
    private static AlertDialog showing;
    /** Versions already tried since the app started, so a cancelled install isn't asked again and again. */
    private static final Set<String> tried = new HashSet<>();
    private static BroadcastReceiver receiver;

    private UpdateCheck() {}

    public static final class Update {
        public final String version, url;
        public Update(String version, String url) { this.version = version; this.url = url; }
    }

    public static String getMode(Context c) {
        String m = c.getSharedPreferences(PREFS, 0).getString("mode", AUTO);
        return NOTIFY.equals(m) || OFF.equals(m) ? m : AUTO;
    }

    public static void setMode(Context c, String mode) {
        c.getSharedPreferences(PREFS, 0).edit().putString("mode", mode).apply();
    }

    @SuppressWarnings("deprecation")
    public static boolean fromPlayStore(Context c) {
        try {
            String who = Build.VERSION.SDK_INT >= 30
                    ? c.getPackageManager().getInstallSourceInfo(c.getPackageName()).getInstallingPackageName()
                    : c.getPackageManager().getInstallerPackageName(c.getPackageName());
            return "com.android.vending".equals(who);
        } catch (Exception e) {
            return false;
        }
    }

    private static List<Long> parts(String v) {
        List<Long> out = new ArrayList<>();
        Matcher m = Pattern.compile("\\d+").matcher(v.split("-", 2)[0]);
        while (m.find()) out.add(Long.parseLong(m.group()));
        return out;
    }

    /** True when remote is a higher version number than local; "1.11" and "1.11.0" are equal. */
    public static boolean isNewer(String remote, String local) {
        List<Long> r = parts(remote), l = parts(local);
        for (int i = 0; i < Math.max(r.size(), l.size()); i++) {
            long a = i < r.size() ? r.get(i) : 0, b = i < l.size() ? l.get(i) : 0;
            if (a != b) return a > b;
        }
        return false;
    }

    /** The newer Android build listed for app, or null. */
    public static Update find(String json, String app, String installed) {
        try {
            JSONArray apps = new JSONObject(json).getJSONArray("apps");
            for (int i = 0; i < apps.length(); i++) {
                JSONObject a = apps.getJSONObject(i);
                if (!app.equals(a.optString("name"))) continue;
                JSONObject e = a.optJSONObject("android");
                if (e == null) return null;
                // "apk"/"apkVersion" give a direct download when "url" is the store page.
                String version = e.optString("apkVersion", e.optString("version")), url = e.optString("apk", e.optString("url"));
                return url.startsWith("https://") && isNewer(version, installed) ? new Update(version, url) : null;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** Only APKs from KL's own download page or GitHub account are ever installed by the app itself. */
    public static boolean canInstall(String url) {
        try {
            URI u = new URI(url);
            String host = u.getHost(), path = u.getPath();
            if (!"https".equals(u.getScheme()) || host == null || path == null || !path.endsWith(".apk") || path.contains("..")) return false;
            return host.equals("poleman16ft-dev.github.io")
                    || ((host.equals("github.com") || host.equals("raw.githubusercontent.com")) && path.startsWith("/poleman16ft-dev/"));
        } catch (Exception e) {
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    private static String installedVersion(Context c) throws Exception {
        String v = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        return v == null ? "" : v;
    }

    /** Call from the main activity's onStart. Silent when offline or already up to date. */
    public static void run(Activity activity) {
        if (busy || (showing != null && showing.isShowing()) || OFF.equals(getMode(activity)) || fromPlayStore(activity)) return;
        busy = true;
        new Thread(() -> {
            try {
                Update u = find(read(LIST), APP, installedVersion(activity));
                if (u == null) return;
                if (AUTO.equals(getMode(activity)) && canInstall(u.url)) downloadAndInstall(activity, u);
                else activity.runOnUiThread(() -> offer(activity, u));
            } catch (Exception ignored) { // offline or unreadable list: try again next time
            } finally {
                busy = false;
            }
        }).start();
    }

    /** For apps whose update check lives elsewhere (Flutter): fetch this APK and install it. */
    public static void install(Activity activity, String version, String url) {
        if (busy || fromPlayStore(activity) || !canInstall(url)) return;
        busy = true;
        new Thread(() -> {
            try {
                downloadAndInstall(activity, new Update(version, url));
            } finally {
                busy = false;
            }
        }).start();
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(20000);
        if (c.getResponseCode() != 200) {
            c.disconnect();
            throw new IOException("HTTP " + url);
        }
        return c;
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[65536];
        for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
    }

    private static String read(String url) throws IOException {
        HttpURLConnection c = open(url);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            copy(in, body);
            return body.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }

    private static void toast(Activity a, String text) {
        a.runOnUiThread(() -> Toast.makeText(a.getApplicationContext(), text, Toast.LENGTH_LONG).show());
    }

    private static void downloadAndInstall(Activity activity, Update u) {
        synchronized (tried) {
            if (!tried.add(u.version)) return;
        }
        Context app = activity.getApplicationContext();
        File apk = new File(app.getCacheDir(), "kl-update.apk");
        try {
            toast(activity, "Downloading " + APP + " " + u.version + "…");
            HttpURLConnection c = open(u.url);
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(apk)) {
                copy(in, out);
            } finally {
                c.disconnect();
            }
            PackageInfo info = app.getPackageManager().getPackageArchiveInfo(apk.getPath(), 0);
            if (info == null || !app.getPackageName().equals(info.packageName) || !isNewer(info.versionName, installedVersion(app))) {
                throw new IOException("not an update for this app");
            }
            toast(activity, "Installing the update. The app will close; open it again.");
            commit(activity, apk);
        } catch (Exception e) {
            synchronized (tried) {
                tried.remove(u.version);
            }
            activity.runOnUiThread(() -> offer(activity, u));
        } finally {
            apk.delete();
        }
    }

    private static synchronized void listen(Activity activity, String action) {
        if (receiver != null) return;
        receiver = new BroadcastReceiver() {
            @SuppressWarnings("deprecation")
            @Override
            public void onReceive(Context c, Intent i) {
                int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
                    if (confirm != null) c.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } else if (status != PackageInstaller.STATUS_SUCCESS && status != PackageInstaller.STATUS_FAILURE_ABORTED) {
                    Toast.makeText(c, "The update didn't install.", Toast.LENGTH_LONG).show();
                }
            }
        };
        Context app = activity.getApplicationContext();
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(receiver, new IntentFilter(action), Context.RECEIVER_NOT_EXPORTED);
        else app.registerReceiver(receiver, new IntentFilter(action));
    }

    static void commit(Activity activity, File apk) throws IOException {
        Context app = activity.getApplicationContext();
        String action = app.getPackageName() + ".KL_UPDATE_STATUS";
        listen(activity, action);
        PackageInstaller installer = app.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(app.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = new FileInputStream(apk); OutputStream out = session.openWrite("app", 0, apk.length())) {
                copy(in, out);
                session.fsync(out);
            }
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent done = PendingIntent.getBroadcast(app, id, new Intent(action).setPackage(app.getPackageName()), flags);
            session.commit(done.getIntentSender());
        } catch (IOException | RuntimeException e) {
            installer.abandonSession(id);
            throw e;
        }
    }

    private static void offer(Activity activity, Update u) {
        if (activity.isFinishing() || activity.isDestroyed() || (showing != null && showing.isShowing())) return;
        showing = new AlertDialog.Builder(activity)
                .setTitle("Update available")
                .setMessage(APP + " " + u.version + " is ready. Download it, then open the file to install over this one. Your data stays.\n\nYou can change this in Settings.")
                .setPositiveButton("Download", (d, w) -> {
                    try {
                        activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u.url)));
                    } catch (Exception ignored) {
                    }
                })
                .setNegativeButton("Later", null)
                .show();
    }

    /** A small settings dialog, for apps that have no settings screen. */
    public static void showSettings(Activity activity) {
        AlertDialog.Builder b = new AlertDialog.Builder(activity).setTitle(fromPlayStore(activity) ? "Settings" : TITLE).setPositiveButton("Done", null);
        if (fromPlayStore(activity)) {
            b.setMessage("Google Play updates this app.");
        } else {
            int now = 0;
            for (int i = 0; i < MODES.length; i++) if (MODES[i].equals(getMode(activity))) now = i;
            b.setSingleChoiceItems(LABELS, now, (d, i) -> setMode(activity, MODES[i]));
        }
        b.show();
    }
}
