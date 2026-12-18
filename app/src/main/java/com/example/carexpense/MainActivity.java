package com.example.carexpense;

import android.app.AlertDialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.InputType;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends AppCompatActivity {

    private static final String PREFS_NAME = "AMDrivePrefs";
    private static final String KEY_CAR_NAME = "car_name";
    private static final String KEY_CAR_MODEL = "car_model";
    private static final String KEY_CAR_PLATE = "car_plate";
    private static final String KEY_CAR_PHOTO_BASE64 = "car_photo_base64";
    private static final String KEY_CURRENT_KM = "current_km";
    private static final String KEY_OIL_INTERVAL_KM = "oil_interval_km";
    private static final String KEY_LAST_OIL_KM = "last_oil_km";
    private static final String KEY_LAST_OIL_DATE = "last_oil_date";
    private static final String KEY_OIL_ALERT_THRESHOLD = "oil_alert_threshold";
    private static final String KEY_EXPENSES_JSON = "expenses_json";
    private static final String KEY_ACTIVATED = "is_activated";
    private static final String KEY_ACTIVATION_CODE = "activation_code";
    private static final String KEY_TRIAL_START_MS = "trial_start_ms";
    private static final String KEY_SELECTED_MONTH = "selected_month";
    private static final String KEY_LAST_ALERT_KEY = "last_alert_key";

    private static final String SECRET_SALT = "AM_DRIVE_2026_SECURE_SALT_#987";
    private static final String OIL_CHANNEL_ID = "am_drive_oil_alerts";
    private static final int OIL_NOTIFICATION_ID = 1001;
    private static final long TRIAL_DURATION_MS = 7L * 24L * 60L * 60L * 1000L;

    private SharedPreferences prefs;

    private TextView tvAppTitle, tvCarHeaderInfo, tvMonthPill, tvDeviceIdDisplay;
    private TextView tvTotalMonth, tvFuelTotal, tvMaintenanceTotal, tvOtherTotal;
    private TextView tvOilStatusTitle, tvOilStatusSubtitle, tvCurrentKmInfo;
    private ImageView ivCarPhoto;
    private LinearLayout layoutExpensesList, layoutMonthsContainer;
    private Button btnAddExpense, btnEditCar, btnLogOilChange, btnActivateApp, btnExportBackup, btnImportBackup;

    private final List<JSONObject> allExpenses = new ArrayList<>();
    private final List<String> availableMonths = new ArrayList<>();
    private String selectedMonthKey = "";
    private Uri tempCameraUri = null;

    private final ActivityResultLauncher<String> pickGalleryImageLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    handleSelectedImageUri(uri);
                }
            });

    private final ActivityResultLauncher<Uri> takeCameraPhotoLauncher =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), success -> {
                if (success && tempCameraUri != null) {
                    handleSelectedImageUri(tempCameraUri);
                }
            });

    private final ActivityResultLauncher<String> importJsonLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    importBackupFromUri(uri);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        createOilNotificationChannel();
        ensureTrialStarted();

        bindViews();
        setupListeners();
        loadCarProfile();
        loadExpensesFromPrefs();
        rebuildMonthsList();
        refreshDashboard();
        checkOilAlerts(false);
    }

    private void bindViews() {
        tvAppTitle = findViewById(R.id.tvAppTitle);
        tvCarHeaderInfo = findViewById(R.id.tvCarHeaderInfo);
        tvMonthPill = findViewById(R.id.tvMonthPill);
        tvDeviceIdDisplay = findViewById(R.id.tvDeviceIdDisplay);

        tvTotalMonth = findViewById(R.id.tvTotalMonth);
        tvFuelTotal = findViewById(R.id.tvFuelTotal);
        tvMaintenanceTotal = findViewById(R.id.tvMaintenanceTotal);
        tvOtherTotal = findViewById(R.id.tvOtherTotal);

        tvOilStatusTitle = findViewById(R.id.tvOilStatusTitle);
        tvOilStatusSubtitle = findViewById(R.id.tvOilStatusSubtitle);
        tvCurrentKmInfo = findViewById(R.id.tvCurrentKmInfo);

        ivCarPhoto = findViewById(R.id.ivCarPhoto);
        layoutExpensesList = findViewById(R.id.layoutExpensesList);
        layoutMonthsContainer = findViewById(R.id.layoutMonthsContainer);

        btnAddExpense = findViewById(R.id.btnAddExpense);
        btnEditCar = findViewById(R.id.btnEditCar);
        btnLogOilChange = findViewById(R.id.btnLogOilChange);
        btnActivateApp = findViewById(R.id.btnActivateApp);
        btnExportBackup = findViewById(R.id.btnExportBackup);
        btnImportBackup = findViewById(R.id.btnImportBackup);

        if (tvDeviceIdDisplay != null) {
            tvDeviceIdDisplay.setText("Device ID: " + getDeviceId());
        }
    }

    private void setupListeners() {
        if (btnAddExpense != null) {
            btnAddExpense.setOnClickListener(v -> {
                if (!checkAccessOrPromptActivation()) return;
                showAddExpenseDialog();
            });
        }

        if (btnEditCar != null) {
            btnEditCar.setOnClickListener(v -> {
                if (!checkAccessOrPromptActivation()) return;
                showEditCarDialog();
            });
        }

        if (ivCarPhoto != null) {
            ivCarPhoto.setOnClickListener(v -> {
                if (!checkAccessOrPromptActivation()) return;
                showPhotoSourceDialog();
            });
        }

        if (btnLogOilChange != null) {
            btnLogOilChange.setOnClickListener(v -> {
                if (!checkAccessOrPromptActivation()) return;
                showLogOilChangeDialog();
            });
        }

        if (btnActivateApp != null) {
            btnActivateApp.setOnClickListener(v -> showActivationDialog());
        }

        if (tvDeviceIdDisplay != null) {
            tvDeviceIdDisplay.setOnClickListener(v -> copyDeviceIdToClipboard());
        }

        if (btnExportBackup != null) {
            btnExportBackup.setOnClickListener(v -> {
                if (!checkAccessOrPromptActivation()) return;
                exportBackupToJson();
            });
        }

        if (btnImportBackup != null) {
            btnImportBackup.setOnClickListener(v -> {
                if (!checkAccessOrPromptActivation()) return;
                importJsonLauncher.launch("application/json");
            });
        }
    }

    private void ensureTrialStarted() {
        long start = prefs.getLong(KEY_TRIAL_START_MS, 0L);
        if (start == 0L) {
            prefs.edit().putLong(KEY_TRIAL_START_MS, System.currentTimeMillis()).apply();
        }
    }

    private boolean isAppActivated() {
        if (prefs.getBoolean(KEY_ACTIVATED, false)) {
            String savedCode = prefs.getString(KEY_ACTIVATION_CODE, "");
            if (verifyActivationCode(getDeviceId(), savedCode)) {
                return true;
            }
        }
        return false;
    }

    private boolean isTrialActive() {
        long start = prefs.getLong(KEY_TRIAL_START_MS, System.currentTimeMillis());
        return (System.currentTimeMillis() - start) <= TRIAL_DURATION_MS;
    }

    private boolean checkAccessOrPromptActivation() {
        if (isAppActivated() || isTrialActive()) {
            return true;
        }
        showActivationDialog();
        Toast.makeText(this, "انتهت الفترة التجريبية، يرجى تفعيل التطبيق", Toast.LENGTH_LONG).show();
        return false;
    }

    private String getDeviceId() {
        String androidId = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
        if (androidId == null || androidId.trim().isEmpty()) {
            androidId = "UNKNOWN_DEVICE";
        }
        return androidId.trim().toUpperCase(Locale.ROOT);
    }

    private String generateExpectedCode(String deviceId) {
        try {
            String raw = deviceId.trim().toUpperCase(Locale.ROOT) + "|" + SECRET_SALT;
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 6; i++) {
                hex.append(String.format(Locale.ROOT, "%02X", hash[i]));
            }
            String s = hex.toString();
            return "AM-" + s.substring(0, 4) + "-" + s.substring(4, 8) + "-" + s.substring(8, 12);
        } catch (Exception e) {
            return "AM-0000-0000-0000";
        }
    }

    private boolean verifyActivationCode(String deviceId, String inputCode) {
        if (inputCode == null) return false;
        String cleanInput = inputCode.trim().toUpperCase(Locale.ROOT);
        String expected = generateExpectedCode(deviceId).toUpperCase(Locale.ROOT);
        return !cleanInput.isEmpty() && cleanInput.equals(expected);
    }

    private void copyDeviceIdToClipboard() {
        String id = getDeviceId();
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            ClipData clip = ClipData.newPlainText("AM Drive Device ID", id);
            clipboard.setPrimaryClip(clip);
            Toast.makeText(this, "تم نسخ Device ID: " + id, Toast.LENGTH_SHORT).show();
        }
    }

    private void showActivationDialog() {
        String deviceId = getDeviceId();
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("تفعيل AM Drive");

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        container.setPadding(pad, pad, pad, pad);

        TextView tvInfo = new TextView(this);
        long start = prefs.getLong(KEY_TRIAL_START_MS, System.currentTimeMillis());
        long remainingMs = Math.max(0L, TRIAL_DURATION_MS - (System.currentTimeMillis() - start));
        long remainingDays = remainingMs / (24L * 60L * 60L * 1000L);

        String statusText = isAppActivated()
                ? "الحالة: مفعّل بالكامل"
                : "الحالة: فترة تجريبية (" + remainingDays + " يوم متبقي)";

        tvInfo.setText(statusText + "\n\nمعرّف الجهاز (Device ID):\n" + deviceId);
        tvInfo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tvInfo.setTextIsSelectable(true);
        container.addView(tvInfo);

        Button btnCopyId = new Button(this);
        btnCopyId.setText("نسخ Device ID");
        btnCopyId.setOnClickListener(v -> copyDeviceIdToClipboard());
        container.addView(btnCopyId);

        EditText etCode = new EditText(this);
        etCode.setHint("أدخل كود التفعيل (مثال: AM-XXXX-XXXX-XXXX)");
        etCode.setSingleLine(true);
        etCode.setText(prefs.getString(KEY_ACTIVATION_CODE, ""));
        container.addView(etCode);

        builder.setView(container);

        builder.setPositiveButton("تفعيل", (dialog, which) -> {
            String entered = etCode.getText().toString().trim().toUpperCase(Locale.ROOT);
            if (verifyActivationCode(deviceId, entered)) {
                prefs.edit()
                        .putBoolean(KEY_ACTIVATED, true)
                        .putString(KEY_ACTIVATION_CODE, entered)
                        .apply();
                refreshDashboard();
                Toast.makeText(this, "تم تفعيل التطبيق بنجاح!", Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "كود التفعيل غير صحيح لهذا الجهاز", Toast.LENGTH_LONG).show();
            }
        });

        builder.setNegativeButton("إغلاق", null);
        builder.show();
    }
    private void loadCarProfile() {
        String name = prefs.getString(KEY_CAR_NAME, "Golf 4");
        String model = prefs.getString(KEY_CAR_MODEL, "2002");
        String plate = prefs.getString(KEY_CAR_PLATE, "");

        if (tvAppTitle != null) {
            tvAppTitle.setText("AM Drive");
        }

        if (tvCarHeaderInfo != null) {
            StringBuilder sb = new StringBuilder();
            sb.append(name);
            if (!model.trim().isEmpty()) {
                sb.append(" • ").append(model);
            }
            if (!plate.trim().isEmpty()) {
                sb.append(" • ").append(plate);
            }
            tvCarHeaderInfo.setText(sb.toString());
        }

        String photoBase64 = prefs.getString(KEY_CAR_PHOTO_BASE64, "");
        if (ivCarPhoto != null) {
            if (!photoBase64.isEmpty()) {
                Bitmap bmp = decodeBase64ToBitmap(photoBase64);
                if (bmp != null) {
                    ivCarPhoto.setImageBitmap(bmp);
                    ivCarPhoto.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    return;
                }
            }
            ivCarPhoto.setImageResource(android.R.drawable.ic_menu_gallery);
            ivCarPhoto.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        }
    }

    private void showEditCarDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("بيانات السيارة والزيت");

        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        box.setPadding(pad, pad, pad, pad);
        scroll.addView(box);

        EditText etName = new EditText(this);
        etName.setHint("اسم السيارة (مثال: Golf 4)");
        etName.setText(prefs.getString(KEY_CAR_NAME, "Golf 4"));
        box.addView(etName);

        EditText etModel = new EditText(this);
        etModel.setHint("الموديل / السنة");
        etModel.setText(prefs.getString(KEY_CAR_MODEL, "2002"));
        box.addView(etModel);

        EditText etPlate = new EditText(this);
        etPlate.setHint("رقم اللوحة (اختياري)");
        etPlate.setText(prefs.getString(KEY_CAR_PLATE, ""));
        box.addView(etPlate);

        EditText etCurrentKm = new EditText(this);
        etCurrentKm.setHint("العداد الحالي (كم)");
        etCurrentKm.setInputType(InputType.TYPE_CLASS_NUMBER);
        etCurrentKm.setText(String.valueOf(prefs.getInt(KEY_CURRENT_KM, 0)));
        box.addView(etCurrentKm);

        EditText etLastOilKm = new EditText(this);
        etLastOilKm.setHint("عداد آخر تغيير زيت (كم)");
        etLastOilKm.setInputType(InputType.TYPE_CLASS_NUMBER);
        etLastOilKm.setText(String.valueOf(prefs.getInt(KEY_LAST_OIL_KM, 0)));
        box.addView(etLastOilKm);

        EditText etIntervalKm = new EditText(this);
        etIntervalKm.setHint("ممشى الزيت المسموح (كم، مثال: 5000)");
        etIntervalKm.setInputType(InputType.TYPE_CLASS_NUMBER);
         etIntervalKm.setText(String.valueOf(prefs.getInt(KEY_OIL_INTERVAL_KM, 5000)));
            box.addView(etIntervalKm);

        EditText etThresholdKm = new EditText(this);
        etThresholdKm.setHint("تنبيه قبل انتهاء الزيت بـ (كم، مثال: 500)");
        etThresholdKm.setInputType(InputType.TYPE_CLASS_NUMBER);
        etThresholdKm.setText(String.valueOf(prefs.getInt(KEY_OIL_ALERT_THRESHOLD, 500)));
        box.addView(etThresholdKm);

        builder.setView(scroll);

        builder.setPositiveButton("حفظ", (dialog, which) -> {
            String name = etName.getText().toString().trim();
            String model = etModel.getText().toString().trim();
            String plate = etPlate.getText().toString().trim();

            int currentKm = parseIntSafe(etCurrentKm.getText().toString().trim(), 0);
            int lastOilKm = parseIntSafe(etLastOilKm.getText().toString().trim(), 0);
            int intervalKm = Math.max(500, parseIntSafe(etIntervalKm.getText().toString().trim(), 5000));
            int thresholdKm = Math.max(50, parseIntSafe(etThresholdKm.getText().toString().trim(), 500));

            prefs.edit()
                    .putString(KEY_CAR_NAME, name.isEmpty() ? "Golf 4" : name)
                    .putString(KEY_CAR_MODEL, model)
                    .putString(KEY_CAR_PLATE, plate)
                    .putInt(KEY_CURRENT_KM, currentKm)
                    .putInt(KEY_LAST_OIL_KM, lastOilKm)
                    .putInt(KEY_OIL_INTERVAL_KM, intervalKm)
                    .putInt(KEY_OIL_ALERT_THRESHOLD, thresholdKm)
                    .apply();

            loadCarProfile();
            refreshDashboard();
            checkOilAlerts(true);
            Toast.makeText(this, "تم حفظ بيانات السيارة", Toast.LENGTH_SHORT).show();
        });

        builder.setNegativeButton("إلغاء", null);
        builder.show();
    }

    private void updateOilStatusCard() {
        int currentKm = prefs.getInt(KEY_CURRENT_KM, 0);
        int lastOilKm = prefs.getInt(KEY_LAST_OIL_KM, 0);
        int intervalKm = prefs.getInt(KEY_OIL_INTERVAL_KM, 5000);
        int thresholdKm = prefs.getInt(KEY_OIL_ALERT_THRESHOLD, 500);
        String lastOilDate = prefs.getString(KEY_LAST_OIL_DATE, "");

        int nextOilKm = lastOilKm + intervalKm;
        int remainingKm = nextOilKm - currentKm;

        if (tvCurrentKmInfo != null) {
            String info = "العداد: " + currentKm + " كم | آخر زيت: " + lastOilKm + " كم | التالي: " + nextOilKm + " كم";
            if (!lastOilDate.isEmpty()) {
                info += " (" + lastOilDate + ")";
            }
            tvCurrentKmInfo.setText(info);
        }

        if (tvOilStatusTitle != null && tvOilStatusSubtitle != null) {
            if (currentKm == 0 && lastOilKm == 0) {
                tvOilStatusTitle.setText("حالة الزيت: غير محددة");
                tvOilStatusSubtitle.setText("أدخل عداد السيارة وآخر تغيير زيت لمتابعة التنبيهات");
                tvOilStatusTitle.setTextColor(Color.parseColor("#334155"));
            } else if (remainingKm <= 0) {
                tvOilStatusTitle.setText("تنبيه: انتهى موعد تغيير الزيت!");
                tvOilStatusSubtitle.setText("تجاوزت الموعد المحدد بـ " + Math.abs(remainingKm) + " كم");
                tvOilStatusTitle.setTextColor(Color.parseColor("#B91C1C"));
            } else if (remainingKm <= thresholdKm) {
                tvOilStatusTitle.setText("تنبيه: اقترب موعد تغيير الزيت");
                tvOilStatusSubtitle.setText("المتبقي حوالي " + remainingKm + " كم فقط");
                tvOilStatusTitle.setTextColor(Color.parseColor("#B45309"));
            } else {
                tvOilStatusTitle.setText("حالة الزيت: ممتاز");
                tvOilStatusSubtitle.setText("المتبقي حتى التغيير القادم: " + remainingKm + " كم");
                tvOilStatusTitle.setTextColor(Color.parseColor("#15803D"));
            }
        }
    }

    private void updateOilStatusCard() {
        int currentKm = prefs.getInt(KEY_CURRENT_KM, 0);
        int lastOilKm = prefs.getInt(KEY_LAST_OIL_KM, 0);
        int intervalKm = prefs.getInt(KEY_OIL_INTERVAL_KM, 5000);
        int thresholdKm = prefs.getInt(KEY_OIL_ALERT_THRESHOLD, 500);
        String lastOilDate = prefs.getString(KEY_LAST_OIL_DATE, "");

        int nextOilKm = lastOilKm + intervalKm;
        int remainingKm = nextOilKm - currentKm;

        if (tvCurrentKmInfo != null) {
            String info = "العداد: " + currentKm + " كم | آخر زيت: " + lastOilKm + " كم | التالي: " + nextOilKm + " كم";
            if (!lastOilDate.isEmpty()) {
                info += " (" + lastOilDate + ")";
            }
            tvCurrentKmInfo.setText(info);
        }

        if (tvOilStatusTitle != null && tvOilStatusSubtitle != null) {
            if (currentKm == 0 && lastOilKm == 0) {
                tvOilStatusTitle.setText("حالة الزيت: غير محددة");
                tvOilStatusSubtitle.setText("أدخل عداد السيارة وآخر تغيير زيت لمتابعة التنبيهات");
                tvOilStatusTitle.setTextColor(Color.parseColor("#334155"));
            } else if (remainingKm <= 0) {
                tvOilStatusTitle.setText("تنبيه: انتهى موعد تغيير الزيت!");
                tvOilStatusSubtitle.setText("تجاوزت الموعد المحدد بـ " + Math.abs(remainingKm) + " كم");
                tvOilStatusTitle.setTextColor(Color.parseColor("#B91C1C"));
            } else if (remainingKm <= thresholdKm) {
                tvOilStatusTitle.setText("تنبيه: اقترب موعد تغيير الزيت");
                tvOilStatusSubtitle.setText("المتبقي حوالي " + remainingKm + " كم فقط");
                tvOilStatusTitle.setTextColor(Color.parseColor("#B45309"));
            } else {
                tvOilStatusTitle.setText("حالة الزيت: ممتاز");
                tvOilStatusSubtitle.setText("المتبقي حتى التغيير القادم: " + remainingKm + " كم");
                tvOilStatusTitle.setTextColor(Color.parseColor("#15803D"));
            }
        }
    }

    private void renderExpensesList(List<JSONObject> items) {
        if (layoutExpensesList == null) return;
        layoutExpensesList.removeAllViews();

        if (items.isEmpty()) {
            TextView emptyView = new TextView(this);
            emptyView.setText("لا توجد مصاريف مسجلة في هذا الشهر");
            emptyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            emptyView.setTextColor(Color.parseColor("#64748B"));
            emptyView.setPadding(dp(8), dp(16), dp(8), dp(16));
            layoutExpensesList.addView(emptyView);
            return;
        }

        for (JSONObject item : items) {
            String id = item.optString("id", "");
            String category = item.optString("category", "أخرى");
            double amount = item.optDouble("amount", 0.0);
            String note = item.optString("note", "");
            String dateStr = item.optString("date", "");

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(R.drawable.bg_card_am);
            int pad = dp(12);
            row.setPadding(pad, pad, pad, pad);

            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            rowLp.setBottomMargin(dp(8));
            row.setLayoutParams(rowLp);

            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvTitle = new TextView(this);
            tvTitle.setText(category + " • " + formatAmount(amount));
            tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            tvTitle.setTypeface(null, Typeface.BOLD);
            tvTitle.setTextColor(Color.parseColor("#0F172A"));
            textCol.addView(tvTitle);

            TextView tvSub = new TextView(this);
            String subText = dateStr + (note.isEmpty() ? "" : " — " + note);
            tvSub.setText(subText);
            tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            tvSub.setTextColor(Color.parseColor("#475569"));
            textCol.addView(tvSub);

            row.addView(textCol);

            Button btnDelete = new Button(this);
            btnDelete.setText("حذف");
            btnDelete.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            btnDelete.setOnClickListener(v -> {
                if (!checkAccessOrPromptActivation()) return;
                confirmDeleteExpense(id);
            });
            row.addView(btnDelete);

            layoutExpensesList.addView(row);
        }
    }

    private void confirmDeleteExpense(String expenseId) {
        new AlertDialog.Builder(this)
                .setTitle("حذف المصروف")
                .setMessage("هل أنت متأكد من حذف هذا السجل؟")
                .setPositiveButton("حذف", (dialog, which) -> {
                    Iterator<JSONObject> it = allExpenses.iterator();
                    while (it.hasNext()) {
                        JSONObject obj = it.next();
                        if (expenseId.equals(obj.optString("id", ""))) {
                            it.remove();
                            break;
                        }
                    }
                    saveExpensesToPrefs();
                    rebuildMonthsList();
                    refreshDashboard();
                    Toast.makeText(this, "تم الحذف", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void createOilNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && nm.getNotificationChannel(OIL_CHANNEL_ID) == null) {
                NotificationChannel channel = new NotificationChannel(
                        OIL_CHANNEL_ID,
                        "تنبيهات زيت المحرك",
                        NotificationManager.IMPORTANCE_HIGH
                );
                channel.setDescription("تنبيهات اقتراب أو انتهاء موعد تغيير الزيت في AM Drive");
                Uri alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
                if (alarmSound != null) {
                    AudioAttributes attrs = new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build();
                    channel.setSound(alarmSound, attrs);
                }
                nm.createNotificationChannel(channel);
            }
        }
    }

    private void checkOilAlerts(boolean forceShow) {
        int currentKm = prefs.getInt(KEY_CURRENT_KM, 0);
        int lastOilKm = prefs.getInt(KEY_LAST_OIL_KM, 0);
        int intervalKm = prefs.getInt(KEY_OIL_INTERVAL_KM, 5000);
        int thresholdKm = prefs.getInt(KEY_OIL_ALERT_THRESHOLD, 500);

        if (currentKm == 0 && lastOilKm == 0) return;

        int nextOilKm = lastOilKm + intervalKm;
        int remainingKm = nextOilKm - currentKm;

        String alertTitle = null;
        String alertBody = null;
        String alertKey = null;

        if (remainingKm <= 0) {
            alertKey = "OVERDUE_" + nextOilKm;
            alertTitle = "انتهى موعد تغيير الزيت!";
            alertBody = "العداد الحالي " + currentKm + " كم، تجاوزت موعد التغيير (" + nextOilKm + " كم) بـ " + Math.abs(remainingKm) + " كم.";
        } else if (remainingKm <= thresholdKm) {
            alertKey = "SOON_" + nextOilKm;
            alertTitle = "اقترب موعد تغيير الزيت";
            alertBody = "متبقي حوالي " + remainingKm + " كم فقط حتى موعد التغيير القادم عند " + nextOilKm + " كم.";
        }

        if (alertKey == null) return;

        String lastAlertKey = prefs.getString(KEY_LAST_ALERT_KEY, "");
        if (!forceShow && alertKey.equals(lastAlertKey)) {
            return;
        }

        prefs.edit().putString(KEY_LAST_ALERT_KEY, alertKey).apply();

        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            NotificationCompat.Builder nb = new NotificationCompat.Builder(this, OIL_CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_dialog_alert)
                    .setContentTitle(alertTitle)
                    .setContentText(alertBody)
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(alertBody))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true);
            nm.notify(OIL_NOTIFICATION_ID, nb.build());
        }

        if (forceShow) {
            new AlertDialog.Builder(this)
                    .setTitle(alertTitle)
                    .setMessage(alertBody)
                    .setPositiveButton("حسناً", null)
                    .show();
        }
    }

    private void exportBackupToJson() {
        try {
            JSONObject root = new JSONObject();
            root.put("app", "AM Drive");
            root.put("exported_at", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date()));

            JSONObject car = new JSONObject();
            car.put(KEY_CAR_NAME, prefs.getString(KEY_CAR_NAME, ""));
            car.put(KEY_CAR_MODEL, prefs.getString(KEY_CAR_MODEL, ""));
            car.put(KEY_CAR_PLATE, prefs.getString(KEY_CAR_PLATE, ""));
            car.put(KEY_CAR_PHOTO_BASE64, prefs.getString(KEY_CAR_PHOTO_BASE64, ""));
            car.put(KEY_CURRENT_KM, prefs.getInt(KEY_CURRENT_KM, 0));
            car.put(KEY_OIL_INTERVAL_KM, prefs.getInt(KEY_OIL_INTERVAL_KM, 5000));
            car.put(KEY_LAST_OIL_KM, prefs.getInt(KEY_LAST_OIL_KM, 0));
            car.put(KEY_LAST_OIL_DATE, prefs.getString(KEY_LAST_OIL_DATE, ""));
            car.put(KEY_OIL_ALERT_THRESHOLD, prefs.getInt(KEY_OIL_ALERT_THRESHOLD, 500));
            root.put("car", car);

            JSONArray arr = new JSONArray();
            for (JSONObject item : allExpenses) {
                arr.put(item);
            }
            root.put("expenses", arr);

            File dir = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS);
            if (dir == null) dir = getFilesDir();
            if (!dir.exists()) dir.mkdirs();

            String fileName = "AM_Drive_Backup_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".json";
            File outFile = new File(dir, fileName);
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                fos.write(root.toString(2).getBytes(StandardCharsets.UTF_8));
            }

            Toast.makeText(this, "تم حفظ النسخة الاحتياطية في:\n" + outFile.getAbsolutePath(), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "فشل تصدير النسخة الاحتياطية: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void importBackupFromUri(Uri uri) {
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            if (is == null) return;
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int len;
            while ((len = is.read(buf)) != -1) {
                baos.write(buf, 0, len);
            }
            String content = baos.toString(StandardCharsets.UTF_8.name());
            JSONObject root = new JSONObject(content);

            SharedPreferences.Editor editor = prefs.edit();
            JSONObject car = root.optJSONObject("car");
            if (car != null) {
                if (car.has(KEY_CAR_NAME)) editor.putString(KEY_CAR_NAME, car.optString(KEY_CAR_NAME, "Golf 4"));
                if (car.has(KEY_CAR_MODEL)) editor.putString(KEY_CAR_MODEL, car.optString(KEY_CAR_MODEL, ""));
                if (car.has(KEY_CAR_PLATE)) editor.putString(KEY_CAR_PLATE, car.optString(KEY_CAR_PLATE, ""));
                if (car.has(KEY_CAR_PHOTO_BASE64)) editor.putString(KEY_CAR_PHOTO_BASE64, car.optString(KEY_CAR_PHOTO_BASE64, ""));
                if (car.has(KEY_CURRENT_KM)) editor.putInt(KEY_CURRENT_KM, car.optInt(KEY_CURRENT_KM, 0));
                if (car.has(KEY_OIL_INTERVAL_KM)) editor.putInt(KEY_OIL_INTERVAL_KM, car.optInt(KEY_OIL_INTERVAL_KM, 5000));
                if (car.has(KEY_LAST_OIL_KM)) editor.putInt(KEY_LAST_OIL_KM, car.optInt(KEY_LAST_OIL_KM, 0));
                if (car.has(KEY_LAST_OIL_DATE)) editor.putString(KEY_LAST_OIL_DATE, car.optString(KEY_LAST_OIL_DATE, ""));
                if (car.has(KEY_OIL_ALERT_THRESHOLD)) editor.putInt(KEY_OIL_ALERT_THRESHOLD, car.optInt(KEY_OIL_ALERT_THRESHOLD, 500));
            }

            JSONArray arr = root.optJSONArray("expenses");
            if (arr != null) {
                editor.putString(KEY_EXPENSES_JSON, arr.toString());
            }
            editor.apply();

            loadCarProfile();
            loadExpensesFromPrefs();
            rebuildMonthsList();
            refreshDashboard();
            checkOilAlerts(false);
            Toast.makeText(this, "تم استيراد النسخة الاحتياطية بنجاح", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "ملف النسخة الاحتياطية غير صالح", Toast.LENGTH_LONG).show();
        }
    }

    private int dp(int value) {
        float density = getResources().getDisplayMetrics().density;
        return Math.round(value * density);
    }

    private int parseIntSafe(String s, int fallback) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private double parseDoubleSafe(String s, double fallback) {
        try {
            return Double.parseDouble(s.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private String formatAmount(double amount) {
        NumberFormat nf = NumberFormat.getNumberInstance(Locale.US);
        nf.setMaximumFractionDigits(2);
        nf.setMinimumFractionDigits(0);
        return nf.format(amount);
    }
}
