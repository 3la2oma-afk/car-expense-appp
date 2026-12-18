package com.example.carexpense;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private static final String CHANNEL_ID = "am_drive_oil_channel";
    private static final String PREFS_NAME = "am_drive_native_prefs";
    private static final String KEY_LICENSE = "license_json";
    private static final String KEY_SOUND_URI = "alert_sound_uri";
    private static final String KEY_SOUND_NAME = "alert_sound_name";

    private static final int REQ_FILE_CHOOSER = 2001;
    private static final int REQ_RINGTONE_PICKER = 2002;
    private static final int REQ_POST_NOTIFICATIONS = 1001;

    private WebView webView;
    private ValueCallback<Uri[]> filePathCallback;
    private Ringtone previewRingtone;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        requestNotificationPermissionIfNeeded();
        createNotificationChannel(getSavedSoundUri());

        webView = new WebView(this);
        setContentView(webView);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setMediaPlaybackRequiresUserGesture(false);

        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(
                    WebView view,
                    ValueCallback<Uri[]> callback,
                    FileChooserParams fileChooserParams
            ) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                    filePathCallback = null;
                }
                filePathCallback = callback;

                Intent intent = fileChooserParams.createIntent();
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                String[] acceptTypes = fileChooserParams.getAcceptTypes();
                if (acceptTypes != null && acceptTypes.length > 0 && acceptTypes[0] != null && !acceptTypes[0].isEmpty()) {
                    intent.setType(acceptTypes[0]);
                }

                try {
                    startActivityForResult(intent, REQ_FILE_CHOOSER);
                    return true;
                } catch (Exception e) {
                    filePathCallback = null;
                    return false;
                }
            }
        });

        webView.addJavascriptInterface(new AmBridge(this), "AmBridge");
        webView.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQ_FILE_CHOOSER) {
            if (filePathCallback == null) return;
            Uri[] results = null;
            if (resultCode == Activity.RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    int count = data.getClipData().getItemCount();
                    results = new Uri[count];
                    for (int i = 0; i < count; i++) {
                        results[i] = data.getClipData().getItemAt(i).getUri();
                    }
                } else if (data.getData() != null) {
                    results = new Uri[]{data.getData()};
                }
            }
            filePathCallback.onReceiveValue(results);
            filePathCallback = null;
            return;
        }

        if (requestCode == REQ_RINGTONE_PICKER && resultCode == Activity.RESULT_OK && data != null) {
            Uri uri = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
            String name = "النغمة الافتراضية للنظام";
            if (uri != null) {
                Ringtone rt = RingtoneManager.getRingtone(this, uri);
                if (rt != null) {
                    String title = rt.getTitle(this);
                    if (title != null && !title.trim().isEmpty()) {
                        name = title.trim();
                    }
                }
            }
            saveSoundPrefs(uri == null ? "" : uri.toString(), name);
            createNotificationChannel(getSavedSoundUri());
            notifyJsSoundSelected(name, uri == null ? "" : uri.toString());
        }
    }

    @Override
    protected void onDestroy() {
        stopPreviewRingtone();
        super.onDestroy();
    }

    private void stopPreviewRingtone() {
        if (previewRingtone != null && previewRingtone.isPlaying()) {
            previewRingtone.stop();
        }
        previewRingtone = null;
    }

    private Uri getSavedSoundUri() {
        SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String raw = sp.getString(KEY_SOUND_URI, "");
        if (raw != null && !raw.trim().isEmpty()) {
            return Uri.parse(raw.trim());
        }
        return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
    }

    private void saveSoundPrefs(String uri, String name) {
        SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        sp.edit()
                .putString(KEY_SOUND_URI, uri == null ? "" : uri)
                .putString(KEY_SOUND_NAME, name == null ? "النغمة الافتراضية للنظام" : name)
                .apply();
    }

    private void notifyJsSoundSelected(String name, String uri) {
        String safeName = escapeJs(name);
        String safeUri = escapeJs(uri);
        new Handler(Looper.getMainLooper()).post(() -> {
            if (webView != null) {
                webView.evaluateJavascript(
                        "window.onNativeSoundSelected && window.onNativeSoundSelected('" + safeName + "', '" + safeUri + "');",
                        null
                );
            }
        });
    }

    private String escapeJs(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("'", "\\'").replace("\n", " ");
    }

    private void createNotificationChannel(Uri soundUri) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm == null) return;

            nm.deleteNotificationChannel(CHANNEL_ID);

            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();

            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "تنبيهات تبديل الزيت - A.M Drive",
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("تنبيه صوتي لموعد تغيير الزيت");
            channel.enableVibration(true);
            channel.setSound(soundUri, attrs);

            nm.createNotificationChannel(channel);
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(
                        this,
                        new String[]{Manifest.permission.POST_NOTIFICATIONS},
                        REQ_POST_NOTIFICATIONS
                );
            }
        }
    }

    public class AmBridge {
        private final Context ctx;

        AmBridge(Context ctx) {
            this.ctx = ctx;
        }

        @JavascriptInterface
        public String getDeviceId() {
            String androidId = Settings.Secure.getString(
                    ctx.getContentResolver(),
                    Settings.Secure.ANDROID_ID
            );
            if (androidId == null || androidId.trim().isEmpty()) {
                return "UNKNOWN-DEVICE";
            }
            return androidId.trim().toUpperCase(Locale.US);
        }

        @JavascriptInterface
        public String getLicense() {
            SharedPreferences sp = ctx.getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            return sp.getString(KEY_LICENSE, "");
        }

        @JavascriptInterface
        public void saveLicense(String json) {
            SharedPreferences sp = ctx.getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            sp.edit().putString(KEY_LICENSE, json == null ? "" : json).apply();
        }

        @JavascriptInterface
        public void pickAlertSound() {
            runOnUiThread(() -> {
                try {
                    Intent intent = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
                    intent.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION);
                    intent.putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "اختر نغمة التنبيه");
                    intent.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true);
                    intent.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
                    intent.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, getSavedSoundUri());
                    startActivityForResult(intent, REQ_RINGTONE_PICKER);
                } catch (Exception ignored) {
                }
            });
        }

        @JavascriptInterface
        public void previewAlertSound(String uriStr) {
            runOnUiThread(() -> {
                try {
                    stopPreviewRingtone();
                    Uri uri = (uriStr != null && !uriStr.trim().isEmpty())
                            ? Uri.parse(uriStr.trim())
                            : getSavedSoundUri();
                    previewRingtone = RingtoneManager.getRingtone(ctx, uri);
                    if (previewRingtone != null) {
                        previewRingtone.play();
                    }
                } catch (Exception ignored) {
                }
            });
        }

        @JavascriptInterface
        public void notifyOilNow(String title, String message) {
            Uri soundUri = getSavedSoundUri();
            NotificationCompat.Builder builder = new NotificationCompat.Builder(ctx, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(title == null ? "A.M Drive" : title)
                    .setContentText(message == null ? "حان موعد تبديل الزيت" : message)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setSound(soundUri)
                    .setAutoCancel(true);

            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.notify((int) (System.currentTimeMillis() % 100000), builder.build());
            }
        }

        @JavascriptInterface
        public void scheduleOilReminder(String targetDateYmd) {
            try {
                SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
                Date d = sdf.parse(targetDateYmd);
                if (d == null) return;

                Calendar cal = Calendar.getInstance();
                cal.setTime(d);
                cal.add(Calendar.DAY_OF_YEAR, -2);
                cal.set(Calendar.HOUR_OF_DAY, 9);
                cal.set(Calendar.MINUTE, 0);
                cal.set(Calendar.SECOND, 0);

                long triggerAt = cal.getTimeInMillis();
                if (triggerAt <= System.currentTimeMillis()) return;

                Intent intent = new Intent(ctx, OilAlarmReceiver.class);
                intent.putExtra("title", "A.M Drive - تذكير الزيت");
                intent.putExtra("message", "تبقّى يومان على موعد تغيير الزيت (" + targetDateYmd + ").");

                int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    flags |= PendingIntent.FLAG_IMMUTABLE;
                }
                PendingIntent pi = PendingIntent.getBroadcast(ctx, 2026, intent, flags);

                AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
                if (am != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi);
                    } else {
                        am.setExact(AlarmManager.RTC_WAKEUP, triggerAt, pi);
                    }
                }
            } catch (Exception ignored) {
            }
        }

        @JavascriptInterface
        public String saveFile(String fileName, String content, String mimeType) {
            byte[] bytes = (content == null ? "" : content).getBytes(StandardCharsets.UTF_8);
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
                    values.put(MediaStore.Downloads.MIME_TYPE, mimeType == null ? "application/octet-stream" : mimeType);
                    values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/AM_Drive");

                    Uri uri = ctx.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                    if (uri == null) return "ERR:تعذر إنشاء ملف في مجلد التنزيلات";
                    try (OutputStream os = ctx.getContentResolver().openOutputStream(uri)) {
                        if (os == null) return "ERR:تعذر فتح مجرى الكتابة";
                        os.write(bytes);
                    }
                    return "OK:Download/AM_Drive/" + fileName;
                } else {
                    File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "AM_Drive");
                    if (!dir.exists() && !dir.mkdirs()) return "ERR:تعذر إنشاء مجلد الحفظ";
                    File outFile = new File(dir, fileName);
                    try (FileOutputStream fos = new FileOutputStream(outFile)) {
                        fos.write(bytes);
                    }
                    return "OK:" + outFile.getAbsolutePath();
                }
            } catch (Exception e) {
                return "ERR:" + (e.getMessage() == null ? "خطأ غير متوقع" : e.getMessage());
            }
        }
    }
}
