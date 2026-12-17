package com.example.carexpense;

import android.app.DatePickerDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends AppCompatActivity {

    private static final String PREFS_NAME = "car_expense_prefs";
    private static final String KEY_EXPENSES = "expenses_json";
    private static final String KEY_CAR_NAME = "car_name";
    private static final String KEY_CAR_PLATE = "car_plate";
    private static final String KEY_ODOMETER = "odometer";
    private static final String KEY_NEXT_OIL = "next_oil";
    private static final String KEY_CURRENCY = "currency";

    private static final String[] CATEGORIES = {
            "وقود", "غسيل", "زيوت وفلاتر", "إصلاحات", "إطارات", "أخرى"
    };

    private ScrollView tabExpenses, tabCompare, tabSettings;
    private Button navExpenses, navCompare, navSettings;

    private Spinner spinnerMonthTop, spinnerCategory;
    private TextView tvCarName, tvCarPlate, tvCurrentOdometer, tvNextOil;
    private TextView tvMonthTitle, tvMonthTotal;
    private TextView tvCatFuel, tvCatWash, tvCatOil, tvCatRepair, tvCatTires, tvCatOther;
    private TextView tvEmptyExpenses;

    private EditText etAmount, etDate, etOdometerInput, etNote;
    private Button btnSaveExpense;
    private LinearLayout containerExpensesList, containerCompareList;

    private EditText etCarNameInput, etCarPlateInput, etOdometerSetting, etNextOilSetting, etCurrencySetting;
    private Button btnSaveSettings;

    private final List<JSONObject> allExpenses = new ArrayList<>();
    private final List<String> availableMonths = new ArrayList<>();
    private String selectedMonth;
    private String selectedDateFormatted;
    private String currency = "ل.س";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        bindViews();
        loadCarSettings();
        loadExpensesFromPrefs();

        Calendar now = Calendar.getInstance();
        String currentMonth = new SimpleDateFormat("yyyy-MM", Locale.US).format(now.getTime());
        selectedDateFormatted = new SimpleDateFormat("MM/dd/yyyy", Locale.US).format(now.getTime());
        etDate.setText(selectedDateFormatted);

        rebuildMonthsList(currentMonth);
        setupSpinners();
        setupDatePicker();
        setupNavigation();
        setupActions();

        refreshAllUI();
    }

    private void bindViews() {
        tabExpenses = findViewById(R.id.tabExpenses);
        tabCompare = findViewById(R.id.tabCompare);
        tabSettings = findViewById(R.id.tabSettings);

        navExpenses = findViewById(R.id.navExpenses);
        navCompare = findViewById(R.id.navCompare);
        navSettings = findViewById(R.id.navSettings);

        spinnerMonthTop = findViewById(R.id.spinnerMonthTop);
        spinnerCategory = findViewById(R.id.spinnerCategory);

        tvCarName = findViewById(R.id.tvCarName);
        tvCarPlate = findViewById(R.id.tvCarPlate);
        tvCurrentOdometer = findViewById(R.id.tvCurrentOdometer);
        tvNextOil = findViewById(R.id.tvNextOil);

        tvMonthTitle = findViewById(R.id.tvMonthTitle);
        tvMonthTotal = findViewById(R.id.tvMonthTotal);

        tvCatFuel = findViewById(R.id.tvCatFuel);
        tvCatWash = findViewById(R.id.tvCatWash);
        tvCatOil = findViewById(R.id.tvCatOil);
        tvCatRepair = findViewById(R.id.tvCatRepair);
        tvCatTires = findViewById(R.id.tvCatTires);
        tvCatOther = findViewById(R.id.tvCatOther);

        tvEmptyExpenses = findViewById(R.id.tvEmptyExpenses);
        etAmount = findViewById(R.id.etAmount);
        etDate = findViewById(R.id.etDate);
        etOdometerInput = findViewById(R.id.etOdometerInput);
        etNote = findViewById(R.id.etNote);
        btnSaveExpense = findViewById(R.id.btnSaveExpense);
        containerExpensesList = findViewById(R.id.containerExpensesList);
        containerCompareList = findViewById(R.id.containerCompareList);

        etCarNameInput = findViewById(R.id.etCarNameInput);
        etCarPlateInput = findViewById(R.id.etCarPlateInput);
        etOdometerSetting = findViewById(R.id.etOdometerSetting);
        etNextOilSetting = findViewById(R.id.etNextOilSetting);
        etCurrencySetting = findViewById(R.id.etCurrencySetting);
        btnSaveSettings = findViewById(R.id.btnSaveSettings);
    }

    private void loadCarSettings() {
        android.content.SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String name = prefs.getString(KEY_CAR_NAME, "سيارتي");
        String plate = prefs.getString(KEY_CAR_PLATE, "غير محدد");
        int odo = prefs.getInt(KEY_ODOMETER, 0);
        int nextOil = prefs.getInt(KEY_NEXT_OIL, 5000);
        currency = prefs.getString(KEY_CURRENCY, "ل.س");

        tvCarName.setText(name);
        tvCarPlate.setText(plate);
        DecimalFormat df = new DecimalFormat("#,###");
        tvCurrentOdometer.setText(df.format(odo) + " كم");
        tvNextOil.setText(df.format(nextOil) + " كم");

        etCarNameInput.setText(name);
        etCarPlateInput.setText(plate);
        etOdometerSetting.setText(String.valueOf(odo));
        etNextOilSetting.setText(String.valueOf(nextOil));
        etCurrencySetting.setText(currency);
    }

    private void saveCarSettings() {
        String name = etCarNameInput.getText().toString().trim();
        String plate = etCarPlateInput.getText().toString().trim();
        String curr = etCurrencySetting.getText().toString().trim();

        if (TextUtils.isEmpty(name)) name = "سيارتي";
        if (TextUtils.isEmpty(plate)) plate = "غير محدد";
        if (TextUtils.isEmpty(curr)) curr = "ل.س";

        int odo = parseIntSafe(etOdometerSetting.getText().toString().trim(), 0);
        int nextOil = parseIntSafe(etNextOilSetting.getText().toString().trim(), odo + 5000);

        android.content.SharedPreferences.Editor editor = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit();
        editor.putString(KEY_CAR_NAME, name);
        editor.putString(KEY_CAR_PLATE, plate);
        editor.putInt(KEY_ODOMETER, odo);
        editor.putInt(KEY_NEXT_OIL, nextOil);
        editor.putString(KEY_CURRENCY, curr);
        editor.apply();

        loadCarSettings();
        refreshAllUI();
        Toast.makeText(this, "تم حفظ إعدادات السيارة", Toast.LENGTH_SHORT).show();
    }

    private void loadExpensesFromPrefs() {
        allExpenses.clear();
        android.content.SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String raw = prefs.getString(KEY_EXPENSES, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                allExpenses.add(arr.getJSONObject(i));
            }
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }

    private void saveExpensesToPrefs() {
        JSONArray arr = new JSONArray();
        for (JSONObject item : allExpenses) {
            arr.put(item);
        }
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putString(KEY_EXPENSES, arr.toString())
                .apply();
    }

    private void rebuildMonthsList(String defaultMonth) {
        availableMonths.clear();
        if (!availableMonths.contains(defaultMonth)) {
            availableMonths.add(defaultMonth);
        }
        for (JSONObject item : allExpenses) {
            String m = item.optString("month", defaultMonth);
            if (!availableMonths.contains(m)) {
                availableMonths.add(m);
            }
        }
        Collections.sort(availableMonths, Collections.reverseOrder());
        if (selectedMonth == null || !availableMonths.contains(selectedMonth)) {
            selectedMonth = defaultMonth;
        }
    }

    private void setupSpinners() {
        ArrayAdapter<String> catAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, CATEGORIES
        );
        catAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerCategory.setAdapter(catAdapter);

        refreshMonthSpinner();
    }

    private void refreshMonthSpinner() {
        ArrayAdapter<String> monthAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, availableMonths
        );
        monthAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerMonthTop.setAdapter(monthAdapter);

        int idx = availableMonths.indexOf(selectedMonth);
        if (idx >= 0) {
            spinnerMonthTop.setSelection(idx);
        }

        spinnerMonthTop.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                selectedMonth = availableMonths.get(position);
                refreshAllUI();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private void setupDatePicker() {
        etDate.setOnClickListener(v -> {
            Calendar cal = Calendar.getInstance();
            new DatePickerDialog(
                    MainActivity.this,
                    (view, year, month, dayOfMonth) -> {
                        Calendar chosen = Calendar.getInstance();
                        chosen.set(year, month, dayOfMonth);
                        selectedDateFormatted = new SimpleDateFormat("MM/dd/yyyy", Locale.US).format(chosen.getTime());
                        etDate.setText(selectedDateFormatted);
                    },
                    cal.get(Calendar.YEAR),
                    cal.get(Calendar.MONTH),
                    cal.get(Calendar.DAY_OF_MONTH)
            ).show();
        });
    }

    private void setupNavigation() {
        navExpenses.setOnClickListener(v -> showTab(0));
        navCompare.setOnClickListener(v -> showTab(1));
        navSettings.setOnClickListener(v -> showTab(2));
    }

    private void showTab(int index) {
        tabExpenses.setVisibility(index == 0 ? View.VISIBLE : View.GONE);
        tabCompare.setVisibility(index == 1 ? View.VISIBLE : View.GONE);
        tabSettings.setVisibility(index == 2 ? View.VISIBLE : View.GONE);

        styleNavButton(navExpenses, index == 0);
        styleNavButton(navCompare, index == 1);
        styleNavButton(navSettings, index == 2);

        if (index == 1) {
            refreshCompareTab();
        }
    }

    private void styleNavButton(Button btn, boolean active) {
        btn.setBackgroundColor(Color.parseColor(active ? "#FFEBEE" : "#FFFFFF"));
        btn.setTextColor(Color.parseColor(active ? "#C62828" : "#555555"));
    }

    private void setupActions() {
        btnSaveExpense.setOnClickListener(v -> addExpense());
        btnSaveSettings.setOnClickListener(v -> saveCarSettings());
    }

    private void addExpense() {
        String amountStr = etAmount.getText().toString().trim();
        if (TextUtils.isEmpty(amountStr)) {
            Toast.makeText(this, "أدخل المبلغ أولاً", Toast.LENGTH_SHORT).show();
            return;
        }

        double amount;
        try {
            amount = Double.parseDouble(amountStr);
        } catch (NumberFormatException e) {
            Toast.makeText(this, "المبلغ غير صالح", Toast.LENGTH_SHORT).show();
            return;
        }

        if (amount <= 0) {
            Toast.makeText(this, "يجب أن يكون المبلغ أكبر من صفر", Toast.LENGTH_SHORT).show();
            return;
        }

        String category = CATEGORIES[spinnerCategory.getSelectedItemPosition()];
        String dateText = etDate.getText().toString().trim();
        String note = etNote.getText().toString().trim();
        String monthKey = extractMonthKey(dateText);

        String odoText = etOdometerInput.getText().toString().trim();
        if (!TextUtils.isEmpty(odoText)) {
            int newOdo = parseIntSafe(odoText, -1);
            if (newOdo >= 0) {
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                        .edit()
                        .putInt(KEY_ODOMETER, newOdo)
                        .apply();
                loadCarSettings();
            }
        }

        try {
            JSONObject obj = new JSONObject();
            obj.put("id", System.currentTimeMillis());
            obj.put("category", category);
            obj.put("amount", amount);
            obj.put("date", dateText);
            obj.put("month", monthKey);
            obj.put("note", note);

            allExpenses.add(0, obj);
            saveExpensesToPrefs();
            rebuildMonthsList(monthKey);
            selectedMonth = monthKey;
            refreshMonthSpinner();
            refreshAllUI();

            etAmount.setText("");
            etOdometerInput.setText("");
            etNote.setText("");
            Toast.makeText(this, "تم حفظ المصروف", Toast.LENGTH_SHORT).show();
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }

    private String extractMonthKey(String dateStr) {
        try {
            String[] parts = dateStr.split("/");
            if (parts.length == 3) {
                int mm = Integer.parseInt(parts[0]);
                int yyyy = Integer.parseInt(parts[2]);
                return String.format(Locale.US, "%04d-%02d", yyyy, mm);
            }
        } catch (Exception ignored) {
        }
        return new SimpleDateFormat("yyyy-MM", Locale.US).format(Calendar.getInstance().getTime());
    }

    private void refreshAllUI() {
        tvMonthTitle.setText("مصروف شهر (" + selectedMonth + ")");

        double total = 0;
        Map<String, Double> catSums = new HashMap<>();
        for (String c : CATEGORIES) {
            catSums.put(c, 0.0);
        }

        containerExpensesList.removeAllViews();
        int countForMonth = 0;

        DecimalFormat numFmt = new DecimalFormat("#,###.##");

        for (int i = 0; i < allExpenses.size(); i++) {
            JSONObject item = allExpenses.get(i);
            String m = item.optString("month", "");
            if (!selectedMonth.equals(m)) continue;

            countForMonth++;
            String cat = item.optString("category", "أخرى");
            double amt = item.optDouble("amount", 0);
            String date = item.optString("date", "");
            String note = item.optString("note", "");

            total += amt;
            catSums.put(cat, (catSums.containsKey(cat) ? catSums.get(cat) : 0.0) + amt);

            addExpenseRow(i, cat, amt, date, note, numFmt);
        }

        tvMonthTotal.setText(numFmt.format(total) + " " + currency);
        tvCatFuel.setText(numFmt.format(catSums.get("وقود")));
        tvCatWash.setText(numFmt.format(catSums.get("غسيل")));
        tvCatOil.setText(numFmt.format(catSums.get("زيوت وفلاتر")));
        tvCatRepair.setText(numFmt.format(catSums.get("إصلاحات")));
        tvCatTires.setText(numFmt.format(catSums.get("إطارات")));
        tvCatOther.setText(numFmt.format(catSums.get("أخرى")));

        tvEmptyExpenses.setVisibility(countForMonth == 0 ? View.VISIBLE : View.GONE);
        refreshCompareTab();
    }

    private void addExpenseRow(final int indexInAll, String cat, double amt, String date, String note, DecimalFormat fmt) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackgroundColor(Color.parseColor("#FFFDFD"));
        row.setPadding(12, 10, 12, 10);

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        rowParams.setMargins(0, 0, 0, 8);
        row.setLayoutParams(rowParams);

        LinearLayout topLine = new LinearLayout(this);
        topLine.setOrientation(LinearLayout.HORIZONTAL);
        topLine.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvCat = new TextView(this);
        tvCat.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        tvCat.setText(cat + (TextUtils.isEmpty(note) ? "" : " — " + note));
        tvCat.setTextColor(Color.parseColor("#1C1C1C"));
        tvCat.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);

        TextView tvAmt = new TextView(this);
        tvAmt.setText(fmt.format(amt) + " " + currency);
        tvAmt.setTextColor(Color.parseColor("#C62828"));
        tvAmt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);

        topLine.addView(tvCat);
        topLine.addView(tvAmt);

        TextView tvDate = new TextView(this);
        tvDate.setText(date);
        tvDate.setTextColor(Color.parseColor("#777777"));
        tvDate.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);

        row.addView(topLine);
        row.addView(tvDate);

        row.setOnLongClickListener(v -> {
            new AlertDialog.Builder(MainActivity.this)
                    .setTitle("حذف المصروف")
                    .setMessage("هل تريد حذف هذا المصروف؟")
                    .setPositiveButton("حذف", (dialog, which) -> {
                        if (indexInAll >= 0 && indexInAll < allExpenses.size()) {
                            allExpenses.remove(indexInAll);
                            saveExpensesToPrefs();
                            refreshAllUI();
                            Toast.makeText(MainActivity.this, "تم الحذف", Toast.LENGTH_SHORT).show();
                        }
                    })
                    .setNegativeButton("إلغاء", null)
                    .show();
            return true;
        });

        containerExpensesList.addView(row);
    }

    private void refreshCompareTab() {
        containerCompareList.removeAllViews();
        Map<String, Double> monthTotals = new HashMap<>();

        for (JSONObject item : allExpenses) {
            String m = item.optString("month", "");
            double amt = item.optDouble("amount", 0);
            if (!TextUtils.isEmpty(m)) {
                monthTotals.put(m, (monthTotals.containsKey(m) ? monthTotals.get(m) : 0.0) + amt);
            }
        }

        List<String> months = new ArrayList<>(monthTotals.keySet());
        Collections.sort(months, Collections.reverseOrder());

        DecimalFormat fmt = new DecimalFormat("#,###.##");
        for (String m : months) {
            LinearLayout itemRow = new LinearLayout(this);
            itemRow.setOrientation(LinearLayout.HORIZONTAL);
            itemRow.setPadding(12, 12, 12, 12);
            itemRow.setBackgroundColor(Color.parseColor("#FFF5F5"));

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            );
            params.setMargins(0, 0, 0, 8);
            itemRow.setLayoutParams(params);

            TextView tvM = new TextView(this);
            tvM.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            tvM.setText(m);
            tvM.setTextColor(Color.parseColor("#1C1C1C"));
            tvM.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);

            TextView tvSum = new TextView(this);
            tvSum.setText(fmt.format(monthTotals.get(m)) + " " + currency);
            tvSum.setTextColor(Color.parseColor("#C62828"));
            tvSum.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);

            itemRow.addView(tvM);
            itemRow.addView(tvSum);
            containerCompareList.addView(itemRow);
        }
    }

    private int parseIntSafe(String text, int fallback) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
