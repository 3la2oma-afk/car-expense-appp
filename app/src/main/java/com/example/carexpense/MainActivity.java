package com.example.carexpense;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private static final String PREFS_NAME = "car_expense_prefs";
    private static final String KEY_ITEMS = "expense_items";

    private TextView tvTotal;
    private EditText etTitle, etAmount;
    private Button btnAdd;
    private ListView listExpenses;

    private final ArrayList<String> displayList = new ArrayList<>();
    private final ArrayList<JSONObject> rawItems = new ArrayList<>();
    private ArrayAdapter<String> adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvTotal = findViewById(R.id.tvTotal);
        etTitle = findViewById(R.id.etTitle);
        etAmount = findViewById(R.id.etAmount);
        btnAdd = findViewById(R.id.btnAdd);
        listExpenses = findViewById(R.id.listExpenses);

        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, displayList);
        listExpenses.setAdapter(adapter);

        loadExpenses();

        btnAdd.setOnClickListener(v -> addExpense());

        listExpenses.setOnItemLongClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < rawItems.size()) {
                rawItems.remove(position);
                saveExpenses();
                refreshUi();
                Toast.makeText(this, "تم حذف المصروف", Toast.LENGTH_SHORT).show();
            }
            return true;
        });
    }

    private void addExpense() {
        String title = etTitle.getText().toString().trim();
        String amountStr = etAmount.getText().toString().trim();

        if (title.isEmpty()) {
            etTitle.setError("أدخل نوع المصروف");
            return;
        }
        if (amountStr.isEmpty()) {
            etAmount.setError("أدخل المبلغ");
            return;
        }

        double amount;
        try {
            amount = Double.parseDouble(amountStr);
        } catch (NumberFormatException e) {
            etAmount.setError("مبلغ غير صالح");
            return;
        }

        JSONObject obj = new JSONObject();
        try {
            obj.put("title", title);
            obj.put("amount", amount);
            rawItems.add(0, obj);
            saveExpenses();
            refreshUi();

            etTitle.setText("");
            etAmount.setText("");
        } catch (JSONException e) {
            Toast.makeText(this, "حدث خطأ أثناء الحفظ", Toast.LENGTH_SHORT).show();
        }
    }

    private void loadExpenses() {
        rawItems.clear();
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String jsonStr = prefs.getString(KEY_ITEMS, "[]");
        try {
            JSONArray arr = new JSONArray(jsonStr);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj != null) {
                    rawItems.add(obj);
                }
            }
        } catch (JSONException ignored) {
        }
        refreshUi();
    }

    private void saveExpenses() {
        JSONArray arr = new JSONArray(rawItems);
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        prefs.edit().putString(KEY_ITEMS, arr.toString()).apply();
    }

    private void refreshUi() {
        displayList.clear();
        double total = 0;

        for (JSONObject obj : rawItems) {
            String title = obj.optString("title", "مصروف");
            double amount = obj.optDouble("amount", 0);
            total += amount;
            displayList.add(String.format(Locale.US, "%s — %.2f", title, amount));
        }

        tvTotal.setText(String.format(Locale.US, "إجمالي المصاريف: %.2f (مطول للحذف)", total));
        adapter.notifyDataSetChanged();
    }
}
