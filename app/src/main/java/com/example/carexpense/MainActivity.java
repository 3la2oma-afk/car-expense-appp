package com.example.carexpense;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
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
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public class MainActivity extends AppCompatActivity {

    private static final String PREFS_NAME = "am_drive_prefs";
    private static final String KEY_CAR_NAME = "car_name";
    private static final String KEY_CAR_MODEL = "car_model";
    private static final String KEY_CAR_PLATE = "car_plate";
    private static final String KEY_CAR_PHOTO_BASE64 = "car_photo_base64";
    private static final String KEY_CURRENT_KM = "current_km";
    private static final String KEY_OIL_INTERVAL_KM = "oil_interval_km";
    private static final String KEY_LAST_OIL_KM = "last_oil_km";
    private static final String KEY_LAST_OIL_DATE = "last_oil_date";
    private static final String KEY_OIL_ALERT_THRESHOLD = "oil_alert_threshold";
    private static final String KEY_LAST_ALERT_KEY = "last_alert_key";
    private static final String KEY_EXPENSES_JSON = "expenses_json";
    private static final String KEY_ACTIVATED_CODE = "activated_code";
    private static final String ACTIVATION_SALT = "AM_DRIVE_2026_SALT_V1";

    private static final String OIL_CHANNEL_ID = "am_drive_oil_alerts";
    private static final int OIL_NOTIFICATION_ID = 1001;

    private SharedPreferences prefs;
    private final List<JSONObject> allExpenses = new ArrayList<>();
    private final List<String> availableMonths = new ArrayList<>();
    private String selectedMonthKey;

    private ImageView ivCarPhoto;
    private TextView tvCarName;
    private TextView tvCarSubtitle;
    private TextView tvMonthPill;
    private TextView tvTotalMonth;
    private TextView tvFuelTotal;
    private TextView tvMaintenanceTotal;
    private TextView tvOtherTotal;
    private TextView tvCurrentKmInfo;
    private TextView tvOilStatusTitle;
    private TextView tvOilStatusSubtitle;
    private Button btnActivateApp;
    private LinearLayout layoutMonthsContainer;
    private LinearLayout layoutExpensesList;

    private ActivityResultLauncher<Intent> pickCarImageLauncher;
    private ActivityResultLauncher<Intent> pickBackupJsonLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);

        createOilNotificationChannel();
        registerLaunchers();
        buildUi();

        selectedMonthKey = getCurrentMonthKey();
        loadCarProfile();
        loadExpensesFromPrefs();
        rebuildMonthsList();
        refreshDashboard();
        checkOilAlerts(false);
    }

    private void registerLaunchers() {
        pickCarImageLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                        Uri uri = result.getData().getData();
                        if (uri != null) {
                            saveCarPhotoFromUri(uri);
                        }
                    }
                }
        );

        pickBackupJsonLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                        Uri uri = result.getData().getData();
                        if (uri != null) {
                            importBackupFromUri(uri);
                        }
                    }
                }
        );
    }

    private String getDeviceId() {
        String id = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
        return (id == null || id.trim().isEmpty()) ? "UNKNOWN_DEVICE" : id.trim().toUpperCase(Locale.US);
    }

    private String generateExpectedActivationCode(String deviceId) {
        try {
            String raw = deviceId.trim().toUpperCase(Locale.US) + ":" + ACTIVATION_SALT;
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 6 && i < digest.length; i++) {
                hex.append(String.format(Locale.US, "%02X", digest[i]));
            }
            String s = hex.toString();
            return "AM-" + s.substring(0, 4) + "-" + s.substring(4, 8) + "-" + s.substring(8, 12);
        } catch (Exception e) {
            return "AM-0000-0000-0000";
        }
    }

    private boolean isAppActivated() {
        String saved = prefs.getString(KEY_ACTIVATED_CODE, "");
        String expected = generateExpectedActivationCode(getDeviceId());
        return saved != null && !saved.trim().isEmpty() && saved.trim().equalsIgnoreCase(expected);
    }

    private boolean checkAccessOrPromptActivation() {
        if (isAppActivated()) {
            return true;
        }
        showActivationDialog();
        return false;
    }

    private void showActivationDialog() {
        String deviceId = getDeviceId();
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("تفعيل تطبيق AM Drive");

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        box.setPadding(pad, pad, pad, pad);

        TextView tvInfo = new TextView(this);
        tvInfo.setText("معرف الجهاز (Device ID):\n" + deviceId + "\n\nأدخل رمز التفعيل الخاص بجهازك:");
        tvInfo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tvInfo.setTextColor(Color.parseColor("#1E293B"));
        tvInfo.setTextIsSelectable(true);
        box.addView(tvInfo);

        EditText etCode = new EditText(this);
        etCode.setHint("مثال: AM-XXXX-XXXX-XXXX");
        etCode.setSingleLine(true);
        String currentSaved = prefs.getString(KEY_ACTIVATED_CODE, "");
        if (!currentSaved.isEmpty()) {
            etCode.setText(currentSaved);
        }
        box.addView(etCode);

        builder.setView(box);

        builder.setNeutralButton("نسخ المعرف", (dialog, which) -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                android.content.ClipData clip = android.content.ClipData.newPlainText("AM Drive Device ID", deviceId);
                cm.setPrimaryClip(clip);
                Toast.makeText(this, "تم نسخ معرف الجهاز", Toast.LENGTH_SHORT).show();
            }
        });

        builder.setPositiveButton("تفعيل", (dialog, which) -> {
            String entered = etCode.getText().toString().trim().toUpperCase(Locale.US);
            String expected = generateExpectedActivationCode(deviceId);
            if (entered.equalsIgnoreCase(expected)) {
                prefs.edit().putString(KEY_ACTIVATED_CODE, entered).apply();
                refreshDashboard();
                Toast.makeText(this, "تم تفعيل التطبيق بنجاح ✓", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "رمز التفعيل غير صحيح لهذا الجهاز", Toast.LENGTH_LONG).show();
            }
        });

        builder.setNegativeButton("إغلاق", null);
        builder.show();
    }

    private void buildUi() {
        ScrollView rootScroll = new ScrollView(this);
        rootScroll.setBackgroundColor(Color.parseColor("#F1F5F9"));
        rootScroll.setFillViewport(true);

        LinearLayout mainCol = new LinearLayout(this);
        mainCol.setOrientation(LinearLayout.VERTICAL);
        int p = dp(14);
        mainCol.setPadding(p, p, p, dp(28));
        rootScroll.addView(mainCol);

        LinearLayout headerCard = new LinearLayout(this);
        headerCard.setOrientation(LinearLayout.VERTICAL);
        headerCard.setBackgroundResource(R.drawable.bg_header_am);
        headerCard.setPadding(dp(16), dp(16), dp(16), dp(16));

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvBrand = new TextView(this);
        tvBrand.setText("AM DRIVE");
        tvBrand.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
        tvBrand.setTypeface(null, Typeface.BOLD);
        tvBrand.setTextColor(Color.WHITE);
        tvBrand.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        topRow.addView(tvBrand);

        btnActivateApp = new Button(this);
        btnActivateApp.setText(isAppActivated() ? "مفعّل ✓" : "تفعيل التطبيق");
        btnActivateApp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        btnActivateApp.setOnClickListener(v -> showActivationDialog());
        topRow.addView(btnActivateApp);

        headerCard.addView(topRow);

        LinearLayout carRow = new LinearLayout(this);
        carRow.setOrientation(LinearLayout.HORIZONTAL);
        carRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams carRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        carRowLp.topMargin = dp(12);
        carRow.setLayoutParams(carRowLp);

        ivCarPhoto = new ImageView(this);
        LinearLayout.LayoutParams photoLp = new LinearLayout.LayoutParams(dp(84), dp(64));
        photoLp.setMarginEnd(dp(12));
        ivCarPhoto.setLayoutParams(photoLp);
        ivCarPhoto.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ivCarPhoto.setBackgroundResource(R.drawable.bg_car_photo);
        ivCarPhoto.setOnClickListener(v -> {
            if (!checkAccessOrPromptActivation()) return;
            Intent intent = new Intent(Intent.ACTION_PICK);
            intent.setType("image/*");
            pickCarImageLauncher.launch(intent);
        });
        carRow.addView(ivCarPhoto);

        LinearLayout carTextCol = new LinearLayout(this);
        carTextCol.setOrientation(LinearLayout.VERTICAL);
        carTextCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        tvCarName = new TextView(this);
        tvCarName.setText("Golf 4");
        tvCarName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        tvCarName.setTypeface(null, Typeface.BOLD);
        tvCarName.setTextColor(Color.WHITE);
        carTextCol.addView(tvCarName);

        tvCarSubtitle = new TextView(this);
        tvCarSubtitle.setText("اضغط على الصورة لتغييرها أو عدّل بيانات السيارة");
        tvCarSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tvCarSubtitle.setTextColor(Color.parseColor("#E2E8F0"));
        carTextCol.addView(tvCarSubtitle);

        carRow.addView(carTextCol);

        Button btnEditCar = new Button(this);
        btnEditCar.setText("السيارة");
        btnEditCar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        btnEditCar.setOnClickListener(v -> {
            if (!checkAccessOrPromptActivation()) return;
            showEditCarDialog();
        });
        carRow.addView(btnEditCar);

        headerCard.addView(carRow);
        mainCol.addView(headerCard);

        LinearLayout monthBar = new LinearLayout(this);
        monthBar.setOrientation(LinearLayout.HORIZONTAL);
        monthBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams monthBarLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        monthBarLp.topMargin = dp(12);
        monthBar.setLayoutParams(monthBarLp);

        tvMonthPill = new TextView(this);
        tvMonthPill.setBackgroundResource(R.drawable.bg_pill_month);
        tvMonthPill.setTextColor(Color.parseColor("#0F172A"));
        tvMonthPill.setTypeface(null, Typeface.BOLD);
        tvMonthPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tvMonthPill.setPadding(dp(12), dp(6), dp(12), dp(6));
        monthBar.addView(tvMonthPill);

        HorizontalScrollView monthScroll = new HorizontalScrollView(this);
        monthScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout.LayoutParams msLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        msLp.setMarginStart(dp(8));
        monthScroll.setLayoutParams(msLp);

        layoutMonthsContainer = new LinearLayout(this);
        layoutMonthsContainer.setOrientation(LinearLayout.HORIZONTAL);
        monthScroll.addView(layoutMonthsContainer);
        monthBar.addView(monthScroll);

        mainCol.addView(monthBar);

        LinearLayout summaryCard = new LinearLayout(this);
        summaryCard.setOrientation(LinearLayout.VERTICAL);
        summaryCard.setBackgroundResource(R.drawable.bg_card_am);
           summaryCard.setPadding(dp(14), dp(14), dp(14), dp(14));

        LinearLayout.LayoutParams sumLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        sumLp.topMargin = dp(10);
        summaryCard.setLayoutParams(sumLp);

        TextView tvSumLabel = new TextView(this);
        tvSumLabel.setText("إجمالي مصاريف الشهر");
        tvSumLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tvSumLabel.setTextColor(Color.parseColor("#475569"));
        summaryCard.addView(tvSumLabel);

        tvTotalMonth = new TextView(this);
        tvTotalMonth.setText("0");
        tvTotalMonth.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f);
        tvTotalMonth.setTypeface(null, Typeface.BOLD);
        tvTotalMonth.setTextColor(Color.parseColor("#0F172A"));
        summaryCard.addView(tvTotalMonth);

        LinearLayout catsRow = new LinearLayout(this);
        catsRow.setOrientation(LinearLayout.HORIZONTAL);
        catsRow.setBaselineAligned(false);
        LinearLayout.LayoutParams catsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        catsLp.topMargin = dp(8);
        catsRow.setLayoutParams(catsLp);

        tvFuelTotal = createCategoryBox(catsRow, "وقود");
        tvMaintenanceTotal = createCategoryBox(catsRow, "صيانة");
        tvOtherTotal = createCategoryBox(catsRow, "أخرى");

        summaryCard.addView(catsRow);
        mainCol.addView(summaryCard);

        LinearLayout oilCard = new LinearLayout(this);
        oilCard.setOrientation(LinearLayout.VERTICAL);
        oilCard.setBackgroundResource(R.drawable.bg_card_am);
        oilCard.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout.LayoutParams oilLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        oilLp.topMargin = dp(10);
        oilCard.setLayoutParams(oilLp);

        tvOilStatusTitle = new TextView(this);
        tvOilStatusTitle.setText("حالة الزيت: غير محددة");
        tvOilStatusTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        tvOilStatusTitle.setTypeface(null, Typeface.BOLD);
        tvOilStatusTitle.setTextColor(Color.parseColor("#0F172A"));
        oilCard.addView(tvOilStatusTitle);

        tvOilStatusSubtitle = new TextView(this);
        tvOilStatusSubtitle.setText("أدخل عداد السيارة وآخر تغيير زيت لمتابعة التنبيهات");
        tvOilStatusSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tvOilStatusSubtitle.setTextColor(Color.parseColor("#475569"));
        oilCard.addView(tvOilStatusSubtitle);

        tvCurrentKmInfo = new TextView(this);
        tvCurrentKmInfo.setText("العداد: 0 كم | آخر زيت: 0 كم");
        tvCurrentKmInfo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tvCurrentKmInfo.setTextColor(Color.parseColor("#334155"));
        LinearLayout.LayoutParams kmLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        kmLp.topMargin = dp(4);
        tvCurrentKmInfo.setLayoutParams(kmLp);
        oilCard.addView(tvCurrentKmInfo);

        LinearLayout oilBtnsRow = new LinearLayout(this);
        oilBtnsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams obLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        obLp.topMargin = dp(8);
        oilBtnsRow.setLayoutParams(obLp);

        Button btnLogOil = new Button(this);
        btnLogOil.setText("تسجيل تغيير زيت");
        btnLogOil.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        btnLogOil.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        btnLogOil.setOnClickListener(v -> {
            if (!checkAccessOrPromptActivation()) return;
            showLogOilChangeDialog();
        });
        oilBtnsRow.addView(btnLogOil);

        Button btnCheckOilNow = new Button(this);
        btnCheckOilNow.setText("فحص التنبيه");
        btnCheckOilNow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        LinearLayout.LayoutParams chkLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        chkLp.setMarginStart(dp(8));
        btnCheckOilNow.setLayoutParams(chkLp);
        btnCheckOilNow.setOnClickListener(v -> checkOilAlerts(true));
        oilBtnsRow.addView(btnCheckOilNow);

        oilCard.addView(oilBtnsRow);
        mainCol.addView(oilCard);

        Button btnAddExpense = new Button(this);
        btnAddExpense.setText("+ إضافة مصروف جديد");
        btnAddExpense.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        btnAddExpense.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        addLp.topMargin = dp(10);
        btnAddExpense.setLayoutParams(addLp);
        btnAddExpense.setOnClickListener(v -> {
            if (!checkAccessOrPromptActivation()) return;
            showAddExpenseDialog();
        });
        mainCol.addView(btnAddExpense);

        LinearLayout backupRow = new LinearLayout(this);
        backupRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bkLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        bkLp.topMargin = dp(6);
        backupRow.setLayoutParams(bkLp);

        Button btnExport = new Button(this);
        btnExport.setText("تصدير نسخة JSON");
        btnExport.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        btnExport.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        btnExport.setOnClickListener(v -> {
            if (!checkAccessOrPromptActivation()) return;
            exportBackupToJson();
        });
        backupRow.addView(btnExport);

        Button btnImport = new Button(this);
        btnImport.setText("استيراد نسخة JSON");
        btnImport.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        LinearLayout.LayoutParams impLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        impLp.setMarginStart(dp(8));
        btnImport.setLayoutParams(impLp);
        btnImport.setOnClickListener(v -> {
            if (!checkAccessOrPromptActivation()) return;
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("application/json");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            pickBackupJsonLauncher.launch(Intent.createChooser(intent, "اختر ملف النسخة الاحتياطية"));
        });
        backupRow.addView(btnImport);

        mainCol.addView(backupRow);

        TextView tvListHeader = new TextView(this);
        tvListHeader.setText("سجل المصاريف");
        tvListHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        tvListHeader.setTypeface(null, Typeface.BOLD);
        tvListHeader.setTextColor(Color.parseColor("#0F172A"));
        LinearLayout.LayoutParams lhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lhLp.topMargin = dp(12);
        lhLp.bottomMargin = dp(6);
        tvListHeader.setLayoutParams(lhLp);
        mainCol.addView(tvListHeader);

        layoutExpensesList = new LinearLayout(this);
        layoutExpensesList.setOrientation(LinearLayout.VERTICAL);
        mainCol.addView(layoutExpensesList);

        setContentView(rootScroll);
    }

    private TextView createCategoryBox(LinearLayout parent, String label) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLbl = new TextView(this);
        tvLbl.setText(label);
        tvLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tvLbl.setTextColor(Color.parseColor("#64748B"));
        box.addView(tvLbl);

        TextView tvVal = new TextView(this);
        tvVal.setText("0");
        tvVal.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tvVal.setTypeface(null, Typeface.BOLD);
        tvVal.setTextColor(Color.parseColor("#0F172A"));
        box.addView(tvVal);

        parent.addView(box);
        return tvVal;
    }

    private String getCurrentMonthKey() {
        return new SimpleDateFormat("yyyy-MM", Locale.US).format(new Date());
    }

    private String getTodayDateString() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    private void loadCarProfile() {
        String name = prefs.getString(KEY_CAR_NAME, "Golf 4");
        String model = prefs.getString(KEY_CAR_MODEL, "");
        String plate = prefs.getString(KEY_CAR_PLATE, "");
        String photoB64 = prefs.getString(KEY_CAR_PHOTO_BASE64, "");

        if (tvCarName != null) {
            tvCarName.setText(name == null || name.isEmpty() ? "Golf 4" : name);
        }

        if (tvCarSubtitle != null) {
            StringBuilder sb = new StringBuilder();
            if (model != null && !model.isEmpty()) sb.append(model);
            if (plate != null && !plate.isEmpty()) {
                if (sb.length() > 0) sb.append(" • ");
                sb.append(plate);
            }
            if (sb.length() == 0) {
                sb.append("اضغط على الصورة لتغييرها أو عدّل بيانات السيارة");
            }
            tvCarSubtitle.setText(sb.toString());
        }

        if (ivCarPhoto != null) {
            if (photoB64 != null && !photoB64.isEmpty()) {
                try {
                    byte[] bytes = Base64.decode(photoB64, Base64.DEFAULT);
                    Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                    if (bmp != null) {
                        ivCarPhoto.setImageBitmap(bmp);
                        return;
                    }
                } catch (Exception ignored) {
                }
            }
            ivCarPhoto.setImageResource(android.R.drawable.ic_menu_gallery);
        }
    }

    private void saveCarPhotoFromUri(Uri uri) {
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            if (is == null) return;
            Bitmap original = BitmapFactory.decodeStream(is);
            if (original == null) return;
            Bitmap scaled = Bitmap.createScaledBitmap(original, 640, 480, true);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            scaled.compress(Bitmap.CompressFormat.JPEG, 75, baos);
            String b64 = Base64.encodeToString(baos.toByteArray(), Base64.DEFAULT);
            prefs.edit().putString(KEY_CAR_PHOTO_BASE64, b64).apply();
            loadCarProfile();
            Toast.makeText(this, "تم تحديث صورة السيارة", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "تعذر تحميل الصورة", Toast.LENGTH_SHORT).show();
        }
    }

    private void loadExpensesFromPrefs() {
        allExpenses.clear();
        String jsonStr = prefs.getString(KEY_EXPENSES_JSON, "[]");
        try {
            JSONArray arr = new JSONArray(jsonStr);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj != null) {
                    allExpenses.add(obj);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void saveExpensesToPrefs() {
        JSONArray arr = new JSONArray();
        for (JSONObject obj : allExpenses) {
            arr.put(obj);
        }
        prefs.edit().putString(KEY_EXPENSES_JSON, arr.toString()).apply();
    }

    private void rebuildMonthsList() {
        Set<String> set = new LinkedHashSet<>();
        set.add(getCurrentMonthKey());
        if (selectedMonthKey != null && !selectedMonthKey.isEmpty()) {
            set.add(selectedMonthKey);
        }
        for (JSONObject item : allExpenses) {
            String d = item.optString("date", "");
            if (d.length() >= 7) {
                set.add(d.substring(0, 7));
            }
        }
        List<String> sorted = new ArrayList<>(set);
        Collections.sort(sorted, Collections.reverseOrder());

        availableMonths.clear();
        availableMonths.addAll(sorted);
        renderMonthPills();
    }

    private void rebuildMonthsList() {
        Set<String> set = new LinkedHashSet<>();
        set.add(getCurrentMonthKey());
        if (selectedMonthKey != null && !selectedMonthKey.isEmpty()) {
            set.add(selectedMonthKey);
        }
        for (JSONObject item : allExpenses) {
            String d = item.optString("date", "");
            if (d.length() >= 7) {
                set.add(d.substring(0, 7));
            }
        }
        List<String> sorted = new ArrayList<>(set);
        Collections.sort(sorted, Collections.reverseOrder());

        availableMonths.clear();
        availableMonths.addAll(sorted);
        renderMonthPills();
    }

    private void renderMonthPills() {
        if (layoutMonthsContainer == null) return;
        layoutMonthsContainer.removeAllViews();

        for (String monthKey : availableMonths) {
            TextView pill = new TextView(this);
            pill.setText(monthKey);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            pill.setTypeface(null, Typeface.BOLD);
            pill.setPadding(dp(12), dp(6), dp(12), dp(6));
            pill.setBackgroundResource(R.drawable.bg_pill_month);

            if (monthKey.equals(selectedMonthKey)) {
                pill.setTextColor(Color.parseColor("#1D4ED8"));
            } else {
                pill.setTextColor(Color.parseColor("#475569"));
            }

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            lp.setMarginEnd(dp(6));
            pill.setLayoutParams(lp);

            pill.setOnClickListener(v -> {
                selectedMonthKey = monthKey;
                refreshDashboard();
            });

            layoutMonthsContainer.addView(pill);
        }
    }

    private void showEditCarDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("تعديل بيانات السيارة والزيت");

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
        etModel.setText(prefs.getString(KEY_CAR_MODEL, ""));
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
        etIntervalKm.setHint("المسافة المسموحة (كم، مثال: 5000)");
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

    private void showLogOilChangeDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("تسجيل تغيير زيت");

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        box.setPadding(pad, pad, pad, pad);

        int currentKmSaved = prefs.getInt(KEY_CURRENT_KM, 0);

        EditText etOilKm = new EditText(this);
        etOilKm.setHint("عداد السيارة عند تغيير الزيت (كم)");
        etOilKm.setInputType(InputType.TYPE_CLASS_NUMBER);
        if (currentKmSaved > 0) {
            etOilKm.setText(String.valueOf(currentKmSaved));
        }
        box.addView(etOilKm);

        EditText etDate = new EditText(this);
        etDate.setHint("التاريخ (YYYY-MM-DD)");
        etDate.setText(getTodayDateString());
        box.addView(etDate);

        EditText etCost = new EditText(this);
        etCost.setHint("تكلفة الزيت والفلتر (اختياري)");
        etCost.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        box.addView(etCost);

        builder.setView(box);

        builder.setPositiveButton("حفظ", (dialog, which) -> {
            int oilKm = parseIntSafe(etOilKm.getText().toString().trim(), currentKmSaved);
            String dateStr = etDate.getText().toString().trim();
            if (dateStr.isEmpty()) dateStr = getTodayDateString();
            double cost = parseDoubleSafe(etCost.getText().toString().trim(), 0.0);

            int updatedCurrentKm = Math.max(currentKmSaved, oilKm);

            prefs.edit()
                    .putInt(KEY_LAST_OIL_KM, oilKm)
                    .putInt(KEY_CURRENT_KM, updatedCurrentKm)
                    .putString(KEY_LAST_OIL_DATE, dateStr)
                    .putString(KEY_LAST_ALERT_KEY, "")
                    .apply();

            if (cost > 0) {
                addExpenseRecord("صيانة", cost, "تغيير زيت عند " + oilKm + " كم", dateStr);
                rebuildMonthsList();
            }

            refreshDashboard();
            checkOilAlerts(false);
            Toast.makeText(this, "تم تسجيل تغيير الزيت بنجاح", Toast.LENGTH_SHORT).show();
        });

        builder.setNegativeButton("إلغاء", null);
        builder.show();
    }

    private void showAddExpenseDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("إضافة مصروف جديد");

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        box.setPadding(pad, pad, pad, pad);

        Spinner spCategory = new Spinner(this);
        String[] categories = new String[]{"وقود", "صيانة", "أخرى"};
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, categories);
        spCategory.setAdapter(adapter);
        box.addView(spCategory);

        EditText etAmount = new EditText(this);
        etAmount.setHint("المبلغ");
        etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        box.addView(etAmount);

        EditText etDate = new EditText(this);
        etDate.setHint("التاريخ (YYYY-MM-DD)");
        etDate.setText(selectedMonthKey + "-" + new SimpleDateFormat("dd", Locale.US).format(new Date()));
        box.addView(etDate);

        EditText etNote = new EditText(this);
        etNote.setHint("ملاحظة (اختياري)");
        box.addView(etNote);

        EditText etKm = new EditText(this);
        etKm.setHint("تحديث عداد الكيلومتر الحالي (اختياري)");
        etKm.setInputType(InputType.TYPE_CLASS_NUMBER);
        box.addView(etKm);

        builder.setView(box);

        builder.setPositiveButton("إضافة", (dialog, which) -> {
            String cat = (String) spCategory.getSelectedItem();
            double amount = parseDoubleSafe(etAmount.getText().toString().trim(), -1);
            if (amount <= 0) {
                Toast.makeText(this, "يرجى إدخال مبلغ صحيح", Toast.LENGTH_SHORT).show();
                return;
            }
            String dateStr = etDate.getText().toString().trim();
            if (dateStr.isEmpty()) dateStr = getTodayDateString();
            String note = etNote.getText().toString().trim();

            int newKm = parseIntSafe(etKm.getText().toString().trim(), -1);
            if (newKm > 0) {
                prefs.edit().putInt(KEY_CURRENT_KM, newKm).apply();
            }

            addExpenseRecord(cat, amount, note, dateStr);
            if (dateStr.length() >= 7) {
                selectedMonthKey = dateStr.substring(0, 7);
            }
            rebuildMonthsList();
            refreshDashboard();
            checkOilAlerts(false);
            Toast.makeText(this, "تمت إضافة المصروف", Toast.LENGTH_SHORT).show();
        });

        builder.setNegativeButton("إلغاء", null);
        builder.show();
    }

    private void addExpenseRecord(String category, double amount, String note, String dateStr) {
        try {
            JSONObject obj = new JSONObject();
            obj.put("id", UUID.randomUUID().toString());
            obj.put("category", category);
            obj.put("amount", amount);
            obj.put("note", note);
            obj.put("date", dateStr);
            allExpenses.add(0, obj);
            saveExpensesToPrefs();
        } catch (Exception ignored) {
        }
    }
     private void refreshDashboard() {
        if (tvMonthPill != null) {
            tvMonthPill.setText(selectedMonthKey);
        }

        if (btnActivateApp != null) {
            if (isAppActivated()) {
                btnActivateApp.setText("مفعّل ✓");
            } else {
                btnActivateApp.setText("تفعيل التطبيق");
            }
        }

        double fuelSum = 0.0;
        double maintSum = 0.0;
        double otherSum = 0.0;
        List<JSONObject> filtered = new ArrayList<>();

        for (JSONObject item : allExpenses) {
            String dateStr = item.optString("date", "");
            if (dateStr.startsWith(selectedMonthKey)) {
                filtered.add(item);
                double amt = item.optDouble("amount", 0.0);
                String cat = item.optString("category", "أخرى");
                if ("وقود".equals(cat)) {
                    fuelSum += amt;
                } else if ("صيانة".equals(cat)) {
                    maintSum += amt;
                } else {
                    otherSum += amt;
                }
            }
        }

        double totalMonth = fuelSum + maintSum + otherSum;

        if (tvTotalMonth != null) tvTotalMonth.setText(formatAmount(totalMonth));
        if (tvFuelTotal != null) tvFuelTotal.setText(formatAmount(fuelSum));
        if (tvMaintenanceTotal != null) tvMaintenanceTotal.setText(formatAmount(maintSum));
        if (tvOtherTotal != null) tvOtherTotal.setText(formatAmount(otherSum));

        updateOilStatusCard();
        renderExpensesList(filtered);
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
         




                    
