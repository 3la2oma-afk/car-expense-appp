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
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationCompat;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class MainActivity extends AppCompatActivity {

        private static final String PREFS_NAME = "1990994";
    private static final String KEY_ACTIVATED_FOR_DEVICE = "activated_for_device";
    private static final String KEY_EXPENSES_JSON = "expenses_json";
    private static final String KEY_CAR_NAME = "car_name";
    private static final String KEY_CAR_PLATE = "car_plate";
    private static final String KEY_CURRENCY = "currency";
    private static final String KEY_ODOMETER = "odometer";
    private static final String KEY_NEXT_OIL_KM = "next_oil_km";
    private static final String KEY_RINGTONE_URI = "oil_ringtone_uri";
    private static final String KEY_LAST_OIL_ALERT_KM = "last_oil_alert_km";
    private static final String CAR_PHOTO_FILE = "am_drive_car_photo.jpg";
    private static final String SECRET_SALT = "AM_DRIVE_CHANGE_THIS_SECRET_2026";

    private static final String OIL_CHANNEL_BASE = "am_drive_oil_channel_";
    private static final int OIL_NOTIFICATION_ID = 1001;

    // المفتاح السري الخاص بك (غيّره متى ما شئت واجعله مطابقاً لمولّد الأكواد)
    private static final String SECRET_SALT = "AM_DRIVE_CHANGE_THIS_SECRET_2026";

    private static final String[] CATEGORIES = {
            "وقود", "غسيل", "زيوت وفلاتر", "إصلاحات", "إطارات", "أخرى"
    };

    private SharedPreferences prefs;

    // عناصر الهيدر والشاشة الرئيسية
    private Spinner spinnerMainMonth;
    private ImageView ivCarPhoto;
    private TextView tvCarNamePlate, tvOdometerInfo, tvOilStatusBadge;
    private TextView tvSelectedMonthLabel, tvMonthTotal, tvCategoryBreakdown;
    private LinearLayout containerExpensesList;
    private Button btnAddExpense;

    // عناصر المقارنة
    private Spinner spinnerCompareMonth1, spinnerCompareMonth2;
    private Button btnRunCompare;
    private TextView tvCompareResult;

    // عناصر الإعدادات والنسخة الاحتياطية
    private EditText etCarName, etCarPlate, etCurrency, etOdometer, etNextOilKm;
    private TextView tvSelectedRingtone;
    private Button btnPickRingtone, btnSaveSettings, btnBackupJson, btnRestoreJson;

    // التبويبات والأقسام
    private LinearLayout sectionExpenses, sectionCompare, sectionSettings;
    private Button btnTabExpenses, btnTabCompare, btnTabSettings;

    // البيانات
    private final List<JSONObject> allExpenses = new ArrayList<>();
    private String selectedMonth = "";
    private boolean isUpdatingMonthSpinner = false;
    private boolean appInitialized = false;

    private final ActivityResultLauncher<String> pickCarImageLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), this::handlePickedCarImage);

    private final ActivityResultLauncher<Intent> pickRingtoneLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    Uri uri = result.getData().getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
                    if (uri != null) {
                        prefs.edit().putString(KEY_RINGTONE_URI, uri.toString()).apply();
                    } else {
                        prefs.edit().remove(KEY_RINGTONE_URI).apply();
                    }
                    refreshRingtoneLabel();
                    Toast.makeText(this, "تم تحديث نغمة تنبيه غيار الزيت", Toast.LENGTH_SHORT).show();
                }
            });

    private final ActivityResultLauncher<String> createBackupJsonLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/json"), this::writeBackupToUri);

    private final ActivityResultLauncher<String[]> openBackupJsonLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::readBackupFromUri);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);

        String deviceId = getDeviceId();
        String activatedDevice = prefs.getString(KEY_ACTIVATED_FOR_DEVICE, "");

        if (!deviceId.equals(activatedDevice)) {
            showActivationScreen(deviceId);
            return;
        }

        startMainApp();
    }

    // ================= نظام التفعيل المرتبط بمعرف الجهاز =================

    private String getDeviceId() {
        String androidId = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
        if (androidId == null || androidId.trim().isEmpty()) {
            androidId = Build.BOARD + "_" + Build.BRAND + "_" + Build.DEVICE;
        }
        String hash = sha256Hex("DEV|" + androidId.trim().toUpperCase(Locale.US) + "|" + SECRET_SALT);
        return "AMD-" + hash.substring(0, 10).toUpperCase(Locale.US);
    }

    private String generateExpectedLicenseKey(String deviceId) {
        String normalizedId = deviceId.trim().toUpperCase(Locale.US);
        String hash = sha256Hex("LIC|" + normalizedId + "|" + SECRET_SALT).toUpperCase(Locale.US);
        return hash.substring(0, 4) + "-" + hash.substring(4, 8) + "-" + hash.substring(8, 12);
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : bytes) {
                String h = Integer.toHexString(0xff & b);
                if (h.length() == 1) hex.append('0');
                hex.append(h);
            }
            return hex.toString();
        } catch (Exception e) {
            return "0000000000000000";
        }
    }

    private void showActivationScreen(final String deviceId) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#F3F5F8"));
        root.setPadding(40, 64, 40, 40);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("AM Drive");
        tvTitle.setTextColor(Color.parseColor("#C62828"));
        tvTitle.setTextSize(28sp);
        tvTitle.setTypeface(tvTitle.getTypeface(), Typeface.BOLD);
        root.addView(tvTitle);

        TextView tvSubtitle = new TextView(this);
        tvSubtitle.setText("تفعيل التطبيق لمرة واحدة على هذا الجهاز");
        tvSubtitle.setTextColor(Color.parseColor("#495057"));
        tvSubtitle.setTextSize(14sp);
        tvSubtitle.setPadding(0, 6, 0, 24);
        root.addView(tvSubtitle);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card_am);
        card.setPadding(32, 32, 32, 32);

        TextView tvIdLabel = new TextView(this);
        tvIdLabel.setText("معرّف الجهاز (Device ID):");
        tvIdLabel.setTextColor(Color.parseColor("#212529"));
        tvIdLabel.setTextSize(13sp);
        tvIdLabel.setTypeface(tvIdLabel.getTypeface(), Typeface.BOLD);
        card.addView(tvIdLabel);

        TextView tvDeviceIdValue = new TextView(this);
        tvDeviceIdValue.setText(deviceId);
        tvDeviceIdValue.setTextColor(Color.parseColor("#8E0000"));
        tvDeviceIdValue.setTextSize(20sp);
        tvDeviceIdValue.setTypeface(tvDeviceIdValue.getTypeface(), Typeface.BOLD);
        tvDeviceIdValue.setPadding(0, 12, 0, 16);
        card.addView(tvDeviceIdValue);

        Button btnCopyId = new Button(this);
        btnCopyId.setText("نسخ معرّف الجهاز");
        btnCopyId.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#455A64")));
        btnCopyId.setTextColor(Color.WHITE);
        btnCopyId.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("AM Drive Device ID", deviceId));
                Toast.makeText(this, "تم نسخ معرّف الجهاز", Toast.LENGTH_SHORT).show();
            }
        });
        card.addView(btnCopyId);

        TextView tvKeyLabel = new TextView(this);
        tvKeyLabel.setText("أدخل كود التفعيل:");
        tvKeyLabel.setTextColor(Color.parseColor("#212529"));
        tvKeyLabel.setTextSize(13sp);
        tvKeyLabel.setTypeface(tvKeyLabel.getTypeface(), Typeface.BOLD);
        tvKeyLabel.setPadding(0, 24, 0, 8);
        card.addView(tvKeyLabel);

        final EditText etLicenseKey = new EditText(this);
        etLicenseKey.setHint("XXXX-XXXX-XXXX");
        etLicenseKey.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        card.addView(etLicenseKey);

        Button btnActivate = new Button(this);
        btnActivate.setText("تفعيل التطبيق");
        btnActivate.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#C62828")));
        btnActivate.setTextColor(Color.WHITE);
        btnActivate.setTypeface(btnActivate.getTypeface(), Typeface.BOLD);

        LinearLayout.LayoutParams actParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        actParams.setMargins(0, 20, 0, 0);
        btnActivate.setLayoutParams(actParams);

        btnActivate.setOnClickListener(v -> {
            String entered = etLicenseKey.getText().toString().trim().toUpperCase(Locale.US);
            String expected = generateExpectedLicenseKey(deviceId);

            if (entered.equals(expected)) {
                prefs.edit().putString(KEY_ACTIVATED_FOR_DEVICE, deviceId).apply();
                Toast.makeText(this, "تم تفعيل AM Drive بنجاح!", Toast.LENGTH_SHORT).show();
                startMainApp();
            } else {
                Toast.makeText(this, "كود التفعيل غير صحيح لهذا الجهاز", Toast.LENGTH_SHORT).show();
            }
        });

        card.addView(btnActivate);
        root.addView(card);

        setContentView(root);
    }

    // ================= تشغيل التطبيق الرئيسي =================

    private void startMainApp() {
        if (appInitialized) return;
        appInitialized = true;

        setContentView(R.layout.activity_main);

        initViews();
        loadExpensesFromPrefs();
        setupTabs();
        setupCarCard();
        setupAddExpenseButton();
        setupCompareSection();
        setupSettingsAndBackupSection();

        String currentMonth = new SimpleDateFormat("yyyy-MM", Locale.US).format(new Date());
        selectedMonth = currentMonth;

        refreshAllMonthsSpinners(currentMonth);
        refreshCarCard();
        loadSettingsFields();
        refreshRingtoneLabel();
        refreshSelectedMonthDashboard();
        checkOilReminder(false);
    }

    private void initViews() {
        spinnerMainMonth = findViewById(R.id.spinnerMainMonth);
        ivCarPhoto = findViewById(R.id.ivCarPhoto);
        tvCarNamePlate = findViewById(R.id.tvCarNamePlate);
        tvOdometerInfo = findViewById(R.id.tvOdometerInfo);
        tvOilStatusBadge = findViewById(R.id.tvOilStatusBadge);
        tvSelectedMonthLabel = findViewById(R.id.tvSelectedMonthLabel);
        tvMonthTotal = findViewById(R.id.tvMonthTotal);
        tvCategoryBreakdown = findViewById(R.id.tvCategoryBreakdown);
        containerExpensesList = findViewById(R.id.containerExpensesList);
        btnAddExpense = findViewById(R.id.btnAddExpense);

        spinnerCompareMonth1 = findViewById(R.id.spinnerCompareMonth1);
        spinnerCompareMonth2 = findViewById(R.id.spinnerCompareMonth2);
        btnRunCompare = findViewById(R.id.btnRunCompare);
        tvCompareResult = findViewById(R.id.tvCompareResult);

        etCarName = findViewById(R.id.etCarName);
        etCarPlate = findViewById(R.id.etCarPlate);
        etCurrency = findViewById(R.id.etCurrency);
        etOdometer = findViewById(R.id.etOdometer);
        etNextOilKm = findViewById(R.id.etNextOilKm);
        tvSelectedRingtone = findViewById(R.id.tvSelectedRingtone);
        btnPickRingtone = findViewById(R.id.btnPickRingtone);
        btnSaveSettings = findViewById(R.id.btnSaveSettings);
        btnBackupJson = findViewById(R.id.btnBackupJson);
        btnRestoreJson = findViewById(R.id.btnRestoreJson);

        sectionExpenses = findViewById(R.id.sectionExpenses);
        sectionCompare = findViewById(R.id.sectionCompare);
        sectionSettings = findViewById(R.id.sectionSettings);

        btnTabExpenses = findViewById(R.id.btnTabExpenses);
        btnTabCompare = findViewById(R.id.btnTabCompare);
        btnTabSettings = findViewById(R.id.btnTabSettings);
    }

    private void setupTabs() {
        btnTabExpenses.setOnClickListener(v -> showTab(0));
        btnTabCompare.setOnClickListener(v -> {
            showTab(1);
            refreshCompareSpinnersOnly();
        });
        btnTabSettings.setOnClickListener(v -> {
            showTab(2);
            loadSettingsFields();
            refreshRingtoneLabel();
        });
        showTab(0);
    }

    private void showTab(int index) {
        sectionExpenses.setVisibility(index == 0 ? View.VISIBLE : View.GONE);
        sectionCompare.setVisibility(index == 1 ? View.VISIBLE : View.GONE);
        sectionSettings.setVisibility(index == 2 ? View.VISIBLE : View.GONE);

        styleTabButton(btnTabExpenses, index == 0);
        styleTabButton(btnTabCompare, index == 1);
        styleTabButton(btnTabSettings, index == 2);
    }

    private void styleTabButton(Button btn, boolean active) {
        if (active) {
            btn.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#C62828")));
            btn.setTextColor(Color.WHITE);
        } else {
            btn.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#F1F3F5")));
            btn.setTextColor(Color.parseColor("#212529"));
        }
    }

    private void setupCarCard() {
        ivCarPhoto.setOnClickListener(v -> pickCarImageLauncher.launch("image/*"));
    }

    private void handlePickedCarImage(Uri uri) {
        if (uri == null) return;
        File outFile = new File(getFilesDir(), CAR_PHOTO_FILE);
        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(outFile)) {
            if (in == null) {
                Toast.makeText(this, "تعذر قراءة الصورة المختارة", Toast.LENGTH_SHORT).show();
                return;
            }
            byte[] buffer = new byte[4096];
            int len;
            while ((len = in.read(buffer)) != -1) {
                out.write(buffer, 0, len);
            }
            out.flush();
            loadCarPhotoIntoView();
            Toast.makeText(this, "تم حفظ صورة السيارة بنجاح", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "حدث خطأ أثناء حفظ صورة السيارة", Toast.LENGTH_SHORT).show();
        }
    }

    private void loadCarPhotoIntoView() {
        File photoFile = new File(getFilesDir(), CAR_PHOTO_FILE);
        if (photoFile.exists() && photoFile.length() > 0) {
            Bitmap bmp = BitmapFactory.decodeFile(photoFile.getAbsolutePath());
            if (bmp != null) {
                ivCarPhoto.setImageBitmap(bmp);
                return;
            }
        }
        ivCarPhoto.setImageResource(android.R.drawable.ic_menu_camera);
    }

    private void refreshCarCard() {
        loadCarPhotoIntoView();

        String name = prefs.getString(KEY_CAR_NAME, "سيارتي").trim();
        String plate = prefs.getString(KEY_CAR_PLATE, "").trim();
        int odometer = prefs.getInt(KEY_ODOMETER, 0);
        int nextOilKm = prefs.getInt(KEY_NEXT_OIL_KM, 0);

        String plateText = plate.isEmpty() ? "لوحة غير محددة" : plate;
        tvCarNamePlate.setText(name + " • " + plateText);

        String oilPart = nextOilKm > 0 ? (nextOilKm + " كم") : "-- كم";
        tvOdometerInfo.setText("العداد: " + odometer + " كم | الزيت القادم: " + oilPart);

        if (nextOilKm <= 0) {
            tvOilStatusBadge.setText("اضغط الصورة لتغييرها • حدد موعد غيار الزيت");
            tvOilStatusBadge.setTextColor(Color.parseColor("#495057"));
        } else {
            int remaining = nextOilKm - odometer;
            if (remaining <= 0) {
                tvOilStatusBadge.setText("تنبيه: حان أو تجاوز موعد غيار الزيت!");
                tvOilStatusBadge.setTextColor(Color.parseColor("#C62828"));
            } else if (remaining <= 500) {
                tvOilStatusBadge.setText("يقترب غيار الزيت خلال " + remaining + " كم");
                tvOilStatusBadge.setTextColor(Color.parseColor("#EF6C00"));
            } else {
                tvOilStatusBadge.setText("حالة الزيت جيدة (متبقي " + remaining + " كم)");
                tvOilStatusBadge.setTextColor(Color.parseColor("#2E7D32"));
            }
        }
    }

    private void loadExpensesFromPrefs() {
        allExpenses.clear();
        String raw = prefs.getString(KEY_EXPENSES_JSON, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj != null) {
                    if (!obj.has("id")) {
                        obj.put("id", System.currentTimeMillis() + "_" + i);
                    }
                    allExpenses.add(obj);
                }
            }
        } catch (JSONException e) {
            allExpenses.clear();
        }
    }

    private void saveExpensesToPrefs() {
        JSONArray arr = new JSONArray();
        for (JSONObject item : allExpenses) {
            arr.put(item);
        }
        prefs.edit().putString(KEY_EXPENSES_JSON, arr.toString()).apply();
    }

    private List<String> getAvailableMonthsSorted() {
        Set<String> monthsSet = new LinkedHashSet<>();
        String nowMonth = new SimpleDateFormat("yyyy-MM", Locale.US).format(new Date());
        monthsSet.add(nowMonth);

        for (JSONObject exp : allExpenses) {
            String m = extractMonthKey(exp.optString("date", ""));
            if (!m.isEmpty()) {
                monthsSet.add(m);
            }
        }

        List<String> sorted = new ArrayList<>(monthsSet);
        Collections.sort(sorted, Collections.reverseOrder());
        return sorted;
    }

    private void refreshAllMonthsSpinners(String preferredMonth) {
        List<String> sortedMonths = getAvailableMonthsSorted();

        isUpdatingMonthSpinner = true;
        ArrayAdapter<String> mainAdapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_spinner_item,
                sortedMonths
        );
        mainAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerMainMonth.setAdapter(mainAdapter);

        String target = (preferredMonth != null && sortedMonths.contains(preferredMonth))
                ? preferredMonth
                : (sortedMonths.contains(selectedMonth) ? selectedMonth : sortedMonths.get(0));
        selectedMonth = target;

        int pos = sortedMonths.indexOf(target);
        if (pos >= 0) {
            spinnerMainMonth.setSelection(pos, false);
        }
        isUpdatingMonthSpinner = false;

        spinnerMainMonth.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (isUpdatingMonthSpinner) return;
                Object item = parent.getItemAtPosition(position);
                if (item != null) {
                    selectedMonth = item.toString();
                    refreshSelectedMonthDashboard();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        refreshCompareSpinnersOnly();
    }

    private void refreshCompareSpinnersOnly() {
        List<String> sortedMonths = getAvailableMonthsSorted();
        ArrayAdapter<String> c1Adapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_spinner_item,
                sortedMonths
        );
        c1Adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerCompareMonth1.setAdapter(c1Adapter);

        ArrayAdapter<String> c2Adapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_spinner_item,
                sortedMonths
        );
        c2Adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerCompareMonth2.setAdapter(c2Adapter);

        if (sortedMonths.size() >= 2) {
            spinnerCompareMonth1.setSelection(0, false);
            spinnerCompareMonth2.setSelection(1, false);
        }
    }

    private String extractMonthKey(String dateStr) {
        if (dateStr == null) return "";
        String trimmed = dateStr.trim();
        if (trimmed.length() >= 7 && trimmed.charAt(4) == '-') {
            return trimmed.substring(0, 7);
        }
        return "";
    }

    private void refreshSelectedMonthDashboard() {
        String currency = prefs.getString(KEY_CURRENCY, "").trim();
        String suffix = currency.isEmpty() ? "" : (" " + currency);

        tvSelectedMonthLabel.setText("مصاريف شهر: " + selectedMonth);

        double monthTotal = 0.0;
        Map<String, Double> catTotals = new LinkedHashMap<>();
        for (String cat : CATEGORIES) {
            catTotals.put(cat, 0.0);
        }

        List<JSONObject> monthItems = new ArrayList<>();
        for (JSONObject exp : allExpenses) {
            String dateStr = exp.optString("date", "");
            if (extractMonthKey(dateStr).equals(selectedMonth)) {
                monthItems.add(exp);
                double amount = exp.optDouble("amount", 0.0);
                String category = exp.optString("category", "أخرى");
                if (!catTotals.containsKey(category)) {
                    category = "أخرى";
                }
                monthTotal += amount;
                catTotals.put(category, catTotals.get(category) + amount);
            }
        }

        tvMonthTotal.setText(formatAmount(monthTotal) + suffix);

        String breakdown = "وقود: " + formatAmount(catTotals.get("وقود"))
                + " | غسيل: " + formatAmount(catTotals.get("غسيل"))
                + " | زيوت وفلاتر: " + formatAmount(catTotals.get("زيوت وفلاتر"))
                + "\nإصلاحات: " + formatAmount(catTotals.get("إصلاحات"))
                + " | إطارات: " + formatAmount(catTotals.get("إطارات"))
                + " | أخرى: " + formatAmount(catTotals.get("أخرى"));
        tvCategoryBreakdown.setText(breakdown);

        renderMonthExpensesList(monthItems, suffix);
    }

    private void renderMonthExpensesList(List<JSONObject> monthItems, String suffix) {
        containerExpensesList.removeAllViews();

        if (monthItems.isEmpty()) {
            TextView emptyView = new TextView(this);
            emptyView.setText("لا توجد مصاريف مسجلة في الشهر المختار (" + selectedMonth + ").");
            emptyView.setTextColor(Color.parseColor("#6C757D"));
            emptyView.setTextSize(13sp);
            emptyView.setPadding(8, 16, 8, 16);
            containerExpensesList.addView(emptyView);
            return;
        }

        for (int i = monthItems.size() - 1; i >= 0; i--) {
            final JSONObject item = monthItems.get(i);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setBackgroundResource(R.drawable.bg_card_am);
            row.setPadding(14, 12, 14, 12);

            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            rowParams.setMargins(0, 0, 0, 10);
            row.setLayoutParams(rowParams);

            String cat = item.optString("category", "أخرى");
            double amt = item.optDouble("amount", 0.0);
            String dateStr = item.optString("date", "");
            int km = item.optInt("odometer", 0);
            String note = item.optString("note", "").trim();

            TextView tvTop = new TextView(this);
            tvTop.setText(cat + "  •  " + formatAmount(amt) + suffix);
            tvTop.setTextColor(Color.parseColor("#1A1D20"));
            tvTop.setTextSize(15sp);
            tvTop.setTypeface(tvTop.getTypeface(), Typeface.BOLD);
            row.addView(tvTop);

            String sub = "التاريخ: " + dateStr + (km > 0 ? ("  |  العداد: " + km + " كم") : "");
            TextView tvSub = new TextView(this);
            tvSub.setText(sub);
            tvSub.setTextColor(Color.parseColor("#495057"));
            tvSub.setTextSize(12sp);
            tvSub.setPadding(0, 4, 0, 0);
            row.addView(tvSub);

            if (!note.isEmpty()) {
                TextView tvNote = new TextView(this);
                tvNote.setText("ملاحظة: " + note);
                tvNote.setTextColor(Color.parseColor("#6C757D"));
                tvNote.setTextSize(12sp);
                tvNote.setPadding(0, 4, 0, 0);
                row.addView(tvNote);
            }

            row.setOnClickListener(v -> openExpenseDialog(item));
            row.setOnLongClickListener(v -> {
                confirmDeleteExpense(item);
                return true;
            });

            containerExpensesList.addView(row);
        }
    }

    private void setupAddExpenseButton() {
        btnAddExpense.setOnClickListener(v -> openExpenseDialog(null));
    }

    private void openExpenseDialog(final JSONObject existingItem) {
        final boolean isEdit = (existingItem != null);

        LinearLayout dialogLayout = new LinearLayout(this);
        dialogLayout.setOrientation(LinearLayout.VERTICAL);
        dialogLayout.setPadding(40, 24, 40, 12);

        final EditText etAmount = new EditText(this);
        etAmount.setHint("المبلغ");
        etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        dialogLayout.addView(etAmount);

        final Spinner spinnerCat = new Spinner(this);
        ArrayAdapter<String> catAdapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_spinner_item,
                CATEGORIES
        );
        catAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerCat.setAdapter(catAdapter);
        dialogLayout.addView(spinnerCat);

        String defaultDate = (selectedMonth != null && selectedMonth.length() == 7)
                ? (selectedMonth + "-01")
                : new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());

        final EditText etDate = new EditText(this);
        etDate.setHint("التاريخ (YYYY-MM-DD)");
        etDate.setText(defaultDate);
        dialogLayout.addView(etDate);

        int currentOdo = prefs.getInt(KEY_ODOMETER, 0);
        final EditText etOdo = new EditText(this);
        etOdo.setHint("العداد الحالي (كم)");
        etOdo.setInputType(InputType.TYPE_CLASS_NUMBER);
        if (currentOdo > 0) {
            etOdo.setText(String.valueOf(currentOdo));
        }
        dialogLayout.addView(etOdo);

        final EditText etNote = new EditText(this);
        etNote.setHint("ملاحظة (اختياري)");
        etNote.setInputType(InputType.TYPE_CLASS_TEXT);
        dialogLayout.addView(etNote);

        if (isEdit) {
            etAmount.setText(String.valueOf(existingItem.optDouble("amount", 0.0)));
            String oldCat = existingItem.optString("category", "أخرى");
            for (int i = 0; i < CATEGORIES.length; i++) {
                if (CATEGORIES[i].equals(oldCat)) {
                    spinnerCat.setSelection(i);
                    break;
                }
            }
            etDate.setText(existingItem.optString("date", defaultDate));
            int oldOdo = existingItem.optInt("odometer", 0);
            etOdo.setText(oldOdo > 0 ? String.valueOf(oldOdo) : "");
            etNote.setText(existingItem.optString("note", ""));
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(isEdit ? "تعديل مصروف" : "إضافة مصروف جديد");
        builder.setView(dialogLayout);

        builder.setPositiveButton("حفظ", (dialog, which) -> {
            String amtStr = etAmount.getText().toString().trim();
            String dateStr = etDate.getText().toString().trim();
            String odoStr = etOdo.getText().toString().trim();
            String noteStr = etNote.getText().toString().trim();
            String chosenCat = (String) spinnerCat.getSelectedItem();

            double amount;
            try {
                amount = Double.parseDouble(amtStr);
            } catch (Exception e) {
                Toast.makeText(this, "أدخل مبلغاً صحيحاً", Toast.LENGTH_SHORT).show();
                return;
            }

            if (amount <= 0) {
                Toast.makeText(this, "يجب أن يكون المبلغ أكبر من صفر", Toast.LENGTH_SHORT).show();
                return;
            }

            String monthKey = extractMonthKey(dateStr);
            if (monthKey.isEmpty()) {
                Toast.makeText(this, "صيغة التاريخ يجب أن تكون YYYY-MM-DD", Toast.LENGTH_SHORT).show();
                return;
            }

            int odoVal = 0;
            if (!odoStr.isEmpty()) {
                try {
                    odoVal = Integer.parseInt(odoStr);
                } catch (Exception ignored) {
                    odoVal = 0;
                }
            }

            try {
                JSONObject target = isEdit ? existingItem : new JSONObject();
                if (!isEdit) {
                    target.put("id", String.valueOf(System.currentTimeMillis()));
                    allExpenses.add(target);
                }
                target.put("amount", amount);
                target.put("category", chosenCat);
                target.put("date", dateStr);
                target.put("odometer", odoVal);
                target.put("note", noteStr);

                if (odoVal > prefs.getInt(KEY_ODOMETER, 0)) {
                    prefs.edit().putInt(KEY_ODOMETER, odoVal).apply();
                }

                saveExpensesToPrefs();
                selectedMonth = monthKey;
                refreshAllMonthsSpinners(monthKey);
                refreshCarCard();
                refreshSelectedMonthDashboard();
                checkOilReminder(false);

                Toast.makeText(
                        this,
                        isEdit ? "تم تعديل المصروف" : "تمت إضافة المصروف",
                        Toast.LENGTH_SHORT
                ).show();
            } catch (JSONException e) {
                Toast.makeText(this, "حدث خطأ أثناء حفظ المصروف", Toast.LENGTH_SHORT).show();
            }
        });

        if (isEdit) {
            builder.setNeutralButton("حذف", (dialog, which) -> confirmDeleteExpense(existingItem));
        }

        builder.setNegativeButton("إلغاء", null);
        builder.show();
    }

    private void confirmDeleteExpense(final JSONObject item) {
        new AlertDialog.Builder(this)
                .setTitle("تأكيد الحذف")
                .setMessage("هل أنت متأكد من حذف هذا المصروف؟")
                .setPositiveButton("حذف", (dialog, which) -> {
                    String targetId = item.optString("id", "");
                    for (int i = 0; i < allExpenses.size(); i++) {
                        JSONObject cur = allExpenses.get(i);
                        if ((!targetId.isEmpty() && targetId.equals(cur.optString("id", ""))) || cur == item) {
                            allExpenses.remove(i);
                            break;
                        }
                    }
                    saveExpensesToPrefs();
                    refreshAllMonthsSpinners(selectedMonth);
                    refreshSelectedMonthDashboard();
                    Toast.makeText(this, "تم حذف المصروف", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void setupCompareSection() {
        btnRunCompare.setOnClickListener(v -> runDetailedMonthComparison());
    }

    private void runDetailedMonthComparison() {
        Object m1Obj = spinnerCompareMonth1.getSelectedItem();
        Object m2Obj = spinnerCompareMonth2.getSelectedItem();
        if (m1Obj == null || m2Obj == null) {
            tvCompareResult.setText("لا توجد أشهر كافية للمقارنة.");
            return;
        }

        String m1 = m1Obj.toString();
        String m2 = m2Obj.toString();
        String currency = prefs.getString(KEY_CURRENCY, "").trim();
        String suffix = currency.isEmpty() ? "" : (" " + currency);

        double total1 = 0.0;
        double total2 = 0.0;
        Map<String, Double> map1 = new LinkedHashMap<>();
        Map<String, Double> map2 = new LinkedHashMap<>();
        for (String cat : CATEGORIES) {
            map1.put(cat, 0.0);
            map2.put(cat, 0.0);
        }

        for (JSONObject exp : allExpenses) {
            String mk = extractMonthKey(exp.optString("date", ""));
            double amt = exp.optDouble("amount", 0.0);
            String cat = exp.optString("category", "أخرى");
            if (!map1.containsKey(cat)) cat = "أخرى";

            if (mk.equals(m1)) {
                total1 += amt;
                map1.put(cat, map1.get(cat) + amt);
            }
            if (mk.equals(m2)) {
                total2 += amt;
                map2.put(cat, map2.get(cat) + amt);
            }
        }

        double diffTotal = total1 - total2;
        StringBuilder sb = new StringBuilder();
        sb.append("الشهر الأول (").append(m1).append("): ").append(formatAmount(total1)).append(suffix).append("\n");
        sb.append("الشهر الثاني (").append(m2).append("): ").append(formatAmount(total2)).append(suffix).append("\n");
        sb.append("الفرق الإجمالي (الأول - الثاني): ")
                .append(diffTotal >= 0 ? "+" : "")
                .append(formatAmount(diffTotal)).append(suffix)
                .append("\n------------------------------\n");

        for (String cat : CATEGORIES) {
            double v1 = map1.get(cat);
            double v2 = map2.get(cat);
            double d = v1 - v2;
            sb.append("• ").append(cat).append(": ")
                    .append(formatAmount(v1)).append(" مقابل ").append(formatAmount(v2))
                    .append(" (فرق: ").append(d >= 0 ? "+" : "").append(formatAmount(d)).append(")")
                    .append("\n");
        }

        tvCompareResult.setText(sb.toString().trim());
    }

    private void setupSettingsAndBackupSection() {
        btnPickRingtone.setOnClickListener(v -> {
            Intent intent = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
            intent.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION);
            intent.putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "اختر نغمة تنبيه غيار الزيت");
            intent.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true);
            intent.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);

            String savedUri = prefs.getString(KEY_RINGTONE_URI, null);
            if (savedUri != null) {
                intent.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(savedUri));
            } else {
                intent.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION));
            }
            pickRingtoneLauncher.launch(intent);
        });

        btnSaveSettings.setOnClickListener(v -> {
            String name = etCarName.getText().toString().trim();
            String plate = etCarPlate.getText().toString().trim();
            String curr = etCurrency.getText().toString().trim();
            String odoStr = etOdometer.getText().toString().trim();
            String nextOilStr = etNextOilKm.getText().toString().trim();

            int odo = parseIntSafe(odoStr);
            int nextOil = parseIntSafe(nextOilStr);

            prefs.edit()
                    .putString(KEY_CAR_NAME, name.isEmpty() ? "سيارتي" : name)
                    .putString(KEY_CAR_PLATE, plate)
                    .putString(KEY_CURRENCY, curr)
                    .putInt(KEY_ODOMETER, odo)
                    .putInt(KEY_NEXT_OIL_KM, nextOil)
                    .apply();

            refreshCarCard();
            refreshSelectedMonthDashboard();
            checkOilReminder(true);
            Toast.makeText(this, "تم حفظ إعدادات AM Drive", Toast.LENGTH_SHORT).show();
        });

        btnBackupJson.setOnClickListener(v -> {
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date());
            createBackupJsonLauncher.launch("AM_Drive_Backup_" + stamp + ".json");
        });

        btnRestoreJson.setOnClickListener(v -> openBackupJsonLauncher.launch(new String[]{"application/json", "*/*"}));
    }

    private void loadSettingsFields() {
        etCarName.setText(prefs.getString(KEY_CAR_NAME, ""));
        etCarPlate.setText(prefs.getString(KEY_CAR_PLATE, ""));
        etCurrency.setText(prefs.getString(KEY_CURRENCY, ""));
        int odo = prefs.getInt(KEY_ODOMETER, 0);
        int nextOil = prefs.getInt(KEY_NEXT_OIL_KM, 0);
        etOdometer.setText(odo > 0 ? String.valueOf(odo) : "");
        etNextOilKm.setText(nextOil > 0 ? String.valueOf(nextOil) : "");
    }

    private void refreshRingtoneLabel() {
        String uriStr = prefs.getString(KEY_RINGTONE_URI, null);
        if (uriStr == null) {
            tvSelectedRingtone.setText("نغمة التنبيه: النغمة الافتراضية");
            return;
        }
        try {
            Ringtone r = RingtoneManager.getRingtone(this, Uri.parse(uriStr));
            String title = (r != null) ? r.getTitle(this) : "نغمة مخصصة";
            tvSelectedRingtone.setText("نغمة التنبيه: " + title);
        } catch (Exception e) {
            tvSelectedRingtone.setText("نغمة التنبيه: نغمة مخصصة");
        }
    }

    private void checkOilReminder(boolean forceNotify) {
        int odometer = prefs.getInt(KEY_ODOMETER, 0);
        int nextOilKm = prefs.getInt(KEY_NEXT_OIL_KM, 0);
        if (nextOilKm <= 0) return;

        int remaining = nextOilKm - odometer;
        if (remaining > 0) return;

        int lastAlerted = prefs.getInt(KEY_LAST_OIL_ALERT_KM, -1);
        if (!forceNotify && lastAlerted == nextOilKm) return;

        prefs.edit().putInt(KEY_LAST_OIL_ALERT_KM, nextOilKm).apply();
        triggerOilNotification(odometer, nextOilKm);
    }

    private void triggerOilNotification(int odometer, int nextOilKm) {
        String ringtoneUriStr = prefs.getString(KEY_RINGTONE_URI, null);
        Uri soundUri = (ringtoneUriStr != null)
                ? Uri.parse(ringtoneUriStr)
                : RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);

        String channelId = OIL_CHANNEL_BASE + (ringtoneUriStr != null ? Math.abs(ringtoneUriStr.hashCode()) : "default");

        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel existing = nm.getNotificationChannel(channelId);
            if (existing == null) {
                NotificationChannel channel = new NotificationChannel(
                        channelId,
                        "تنبيه غيار الزيت - AM Drive",
                        NotificationManager.IMPORTANCE_HIGH
                );
                channel.setDescription("تنبيه صوتي عند حلول موعد غيار الزيت");
                if (soundUri != null) {
                    AudioAttributes attrs = new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build();
                    channel.setSound(soundUri, attrs);
                }
                nm.createNotificationChannel(channel);
            }
        }

        String carName = prefs.getString(KEY_CAR_NAME, "سيارتي");
        String body = carName + ": العداد الحالي " + odometer + " كم وموعد غيار الزيت " + nextOilKm + " كم.";

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("AM Drive — موعد غيار الزيت")
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true);

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O && soundUri != null) {
            builder.setSound(soundUri);
        }

        nm.notify(OIL_NOTIFICATION_ID, builder.build());
    }

    private void writeBackupToUri(Uri uri) {
        if (uri == null) return;
        try {
            JSONObject root = new JSONObject();
            root.put("app", "AM Drive");
            root.put("version", 1);
            root.put("exported_at", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()));

            JSONObject carObj = new JSONObject();
            carObj.put("car_name", prefs.getString(KEY_CAR_NAME, "سيارتي"));
            carObj.put("car_plate", prefs.getString(KEY_CAR_PLATE, ""));
            carObj.put("currency", prefs.getString(KEY_CURRENCY, ""));
            carObj.put("odometer", prefs.getInt(KEY_ODOMETER, 0));
            carObj.put("next_oil_km", prefs.getInt(KEY_NEXT_OIL_KM, 0));
            if (prefs.contains(KEY_RINGTONE_URI)) {
                carObj.put("oil_ringtone_uri", prefs.getString(KEY_RINGTONE_URI, ""));
            }
            root.put("car", carObj);

            JSONArray arr = new JSONArray();
            for (JSONObject item : allExpenses) {
                arr.put(item);
            }
            root.put("expenses", arr);

            try (OutputStream out = getContentResolver().openOutputStream(uri);
                 OutputStreamWriter writer = new OutputStreamWriter(out, StandardCharsets.UTF_8)) {
                if (out == null) {
                    Toast.makeText(this, "تعذر إنشاء ملف النسخة الاحتياطية", Toast.LENGTH_SHORT).show();
                    return;
                }
                writer.write(root.toString(2));
                writer.flush();
            }

            Toast.makeText(this, "تم حفظ النسخة الاحتياطية (JSON) بنجاح", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "حدث خطأ أثناء تصدير النسخة الاحتياطية", Toast.LENGTH_SHORT).show();
        }
    }

    private void readBackupFromUri(Uri uri) {
        if (uri == null) return;
        try {
            StringBuilder sb = new StringBuilder();
            try (InputStream in = getContentResolver().openInputStream(uri);
                 BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                if (in == null) {
                    Toast.makeText(this, "تعذر قراءة ملف النسخة الاحتياطية", Toast.LENGTH_SHORT).show();
                    return;
                }
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
            }

            JSONObject root = new JSONObject(sb.toString());
            JSONObject carObj = root.optJSONObject("car");
            if (carObj != null) {
                SharedPreferences.Editor ed = prefs.edit();
                ed.putString(KEY_CAR_NAME, carObj.optString("car_name", "سيارتي"));
                ed.putString(KEY_CAR_PLATE, carObj.optString("car_plate", ""));
                ed.putString(KEY_CURRENCY, carObj.optString("currency", ""));
                ed.putInt(KEY_ODOMETER, carObj.optInt("odometer", 0));
                ed.putInt(KEY_NEXT_OIL_KM, carObj.optInt("next_oil_km", 0));
                if (carObj.has("oil_ringtone_uri") && !carObj.optString("oil_ringtone_uri", "").isEmpty()) {
                    ed.putString(KEY_RINGTONE_URI, carObj.optString("oil_ringtone_uri", ""));
                }
                ed.apply();
            }

            JSONArray arr = root.optJSONArray("expenses");
            allExpenses.clear();
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject item = arr.optJSONObject(i);
                    if (item != null) {
                        allExpenses.add(item);
                    }
                }
            }
            saveExpensesToPrefs();

            loadSettingsFields();
            refreshRingtoneLabel();
            refreshCarCard();
            refreshAllMonthsSpinners(selectedMonth);
            refreshSelectedMonthDashboard();

            Toast.makeText(this, "تمت استعادة البيانات بنجاح (" + allExpenses.size() + " مصروف)", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "ملف النسخة الاحتياطية غير صالح أو تالف", Toast.LENGTH_SHORT).show();
        }
    }

    private int parseIntSafe(String s) {
        if (s == null || s.trim().isEmpty()) return 0;
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private String formatAmount(double val) {
        if (Math.abs(val - Math.round(val)) < 0.001) {
            return String.valueOf(Math.round(val));
        }
        return String.format(Locale.US, "%.2f", val);
    }
}
