package com.memora.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Calendar;
import java.util.List;

public class TopicEditorActivity extends Activity {
    private DatabaseHelper db;
    private EditText title, notes, intervals, icon, due;
    private AutoCompleteTextView category;
    private Button timeBtn, colorBtn;
    private int hour = 18, minute = 0;
    private String color = "#F59E0B";
    private long editingId = -1;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Color.WHITE);
        getWindow().setNavigationBarColor(Color.WHITE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        db = new DatabaseHelper(this);
        editingId = getIntent().getLongExtra("topic_id", -1);
        render();
    }

    private int dp(int v) { return (int)(v * getResources().getDisplayMetrics().density + 0.5f); }

    private TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Color.rgb(100,116,139));
        t.setTextSize(13);
        t.setPadding(0, dp(14), 0, dp(6));
        return t;
    }

    private EditText input(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextSize(16);
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        return e;
    }

    private void render() {
        ScrollView sc = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(18), dp(20), dp(30));
        sc.addView(box);

        TextView h = new TextView(this);
        h.setText(editingId == -1 ? "Nueva revisión" : "Editar revisión");
        h.setTextSize(28);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setTextColor(Color.rgb(15,23,42));
        h.setPadding(0, 0, 0, dp(12));
        box.addView(h);

        box.addView(label("Nombre"));
        title = input("Ej. Historia · punto 1 · tema 1");
        box.addView(title);

        box.addView(label("Categoría"));
        category = new AutoCompleteTextView(this);
        category.setHint("Historia, Mates, Inglés...");
        category.setSingleLine(true);
        category.setTextSize(16);
        category.setPadding(dp(12), dp(10), dp(12), dp(10));
        List<String> cats = db.getCategories();
        category.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_dropdown_item_1line, cats));
        box.addView(category);

        box.addView(label("Símbolo"));
        icon = input("●");
        box.addView(icon);

        box.addView(label("Plan de revisión"));
        intervals = input(getString(R.string.topic_intervals_default));
        intervals.setInputType(InputType.TYPE_CLASS_TEXT);
        box.addView(intervals);
        TextView hint = label("Cada número son días hasta el siguiente repaso. Puedes usar los pasos que quieras.");
        hint.setPadding(0, dp(4), 0, 0);
        box.addView(hint);

        LinearLayout presets = new LinearLayout(this);
        presets.setOrientation(LinearLayout.HORIZONTAL);
        Button p1 = new Button(this);
        p1.setText(getResources().getQuantityString(R.plurals.topic_plan_steps, 8, 8)); p1.setAllCaps(false);
        p1.setOnClickListener(v -> intervals.setText(R.string.topic_intervals_default));
        Button p2 = new Button(this);
        p2.setText(getResources().getQuantityString(R.plurals.topic_plan_steps, 4, 4)); p2.setAllCaps(false);
        p2.setOnClickListener(v -> intervals.setText(R.string.topic_intervals_short));
        presets.addView(p1, new LinearLayout.LayoutParams(0, dp(44), 1));
        presets.addView(p2, new LinearLayout.LayoutParams(0, dp(44), 1));
        box.addView(presets);

        box.addView(label("Primera revisión"));
        due = input(DateUtil.today());
        due.setFocusable(false);
        due.setOnClickListener(v -> pickDate());
        box.addView(due);

        box.addView(label("Hora del aviso"));
        timeBtn = new Button(this);
        timeBtn.setAllCaps(false);
        timeBtn.setOnClickListener(v -> pickTime());
        box.addView(timeBtn);

        box.addView(label("Color"));
        colorBtn = new Button(this);
        colorBtn.setAllCaps(false);
        colorBtn.setOnClickListener(v -> chooseColor());
        box.addView(colorBtn);

        box.addView(label("Notas"));
        notes = input("Qué estudiar, páginas, enlaces, recordatorios...");
        notes.setSingleLine(false);
        notes.setMinLines(5);
        notes.setGravity(Gravity.TOP);
        box.addView(notes);

        Button save = new Button(this);
        save.setText(R.string.topic_save);
        save.setAllCaps(false);
        save.setTextSize(16);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, dp(52));
        sp.topMargin = dp(22);
        box.addView(save, sp);
        save.setOnClickListener(v -> save());

        if (editingId != -1) {
            Button del = new Button(this);
            del.setText(R.string.topic_delete);
            del.setAllCaps(false);
            LinearLayout.LayoutParams dpv = new LinearLayout.LayoutParams(-1, dp(50));
            dpv.topMargin = dp(10);
            box.addView(del, dpv);
            del.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("Eliminar revisión")
                    .setMessage("El tema y sus repasos se moverán a la papelera de Ajustes.")
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton(R.string.topic_delete, (d,w) -> {
                        try {
                            db.deleteTopic(editingId);
                            NotificationScheduler.cancel(this, editingId);
                            setResult(RESULT_OK);
                            finish();
                        } catch (Exception error) {
                            new AlertDialog.Builder(this).setMessage(error.getMessage()).setPositiveButton("Aceptar", null).show();
                        }
                    }).show());
        }

        if (editingId != -1) load();
        else {
            intervals.setText(R.string.topic_intervals_default);
            icon.setText("●");
            due.setText(DateUtil.addDays(DateUtil.today(), 1));
        }
        refreshButtons();

        sc.setOnApplyWindowInsetsListener((v, insets) -> {
            int topInset = insets.getSystemWindowInsetTop();
            int bottomInset = insets.getSystemWindowInsetBottom();
            v.setPadding(0, topInset, 0, bottomInset);
            return insets;
        });
        setContentView(sc);
        sc.requestApplyInsets();
    }

    private void load() {
        Topic t = db.getTopic(editingId);
        if (t == null) return;
        title.setText(t.title);
        category.setText(t.category, false);
        notes.setText(t.notes);
        intervals.setText(t.intervals);
        icon.setText(t.icon);
        due.setText(t.nextDue);
        hour = t.reminderHour;
        minute = t.reminderMinute;
        color = t.color;
    }

    private void pickDate() {
        Calendar c = Calendar.getInstance();
        new DatePickerDialog(this, (view, y, m, day) -> {
            String iso = String.format(java.util.Locale.US, "%04d-%02d-%02d", y, m+1, day);
            due.setText(iso);
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void pickTime() {
        new TimePickerDialog(this, (v,h,m) -> {
            hour = h; minute = m; refreshButtons();
        }, hour, minute, true).show();
    }

    private void chooseColor() {
        final String[] colors = {"#F59E0B","#EF4444","#3B82F6","#10B981","#8B5CF6","#EC4899","#14B8A6","#64748B"};
        final String[] names = {"Naranja","Rojo","Azul","Verde","Violeta","Rosa","Turquesa","Gris"};
        new AlertDialog.Builder(this)
                .setTitle("Color")
                .setItems(names, (d, which) -> { color = colors[which]; refreshButtons(); })
                .show();
    }

    private void refreshButtons() {
        if (timeBtn != null) timeBtn.setText(String.format(java.util.Locale.US, "%02d:%02d", hour, minute));
        if (colorBtn != null) {
            colorBtn.setText(R.string.topic_color_selected);
            try {
                GradientDrawable gd = new GradientDrawable();
                gd.setColor(Color.parseColor(color));
                gd.setCornerRadius(dp(12));
                colorBtn.setBackground(gd);
                colorBtn.setTextColor(Color.WHITE);
            } catch (Exception ignored) {}
        }
    }

    private boolean intervalsOk(String s) {
        try {
            String[] p = s.split(",");
            if (p.length == 0) return false;
            for (String x : p) if (Integer.parseInt(x.trim()) < 1) return false;
            return true;
        } catch (Exception e) { return false; }
    }

    private void save() {
        String tt = title.getText().toString().trim();
        String ints = intervals.getText().toString().trim();
        if (tt.isEmpty()) {
            Toast.makeText(this, "Pon un nombre.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!intervalsOk(ints)) {
            Toast.makeText(this, "Plan inválido. Ejemplo: 1,3,7,14,30,60,90,180", Toast.LENGTH_LONG).show();
            return;
        }

        Topic t = editingId == -1 ? new Topic() : db.getTopic(editingId);
        boolean reactivating = t != null && !t.active;
        if (t == null) t = new Topic();
        t.id = editingId;
        if (reactivating) t.step = 0;
        t.title = tt;
        t.category = category.getText().toString().trim();
        t.notes = notes.getText().toString().trim();
        t.intervals = ints;
        t.icon = icon.getText().toString().trim().isEmpty() ? "●" : icon.getText().toString().trim();
        t.nextDue = due.getText().toString().trim();
        t.reminderHour = hour;
        t.reminderMinute = minute;
        t.color = color;
        t.active = true;
        if (editingId == -1) {
            t.createdAt = System.currentTimeMillis();
            long id = db.insertTopic(t);
            t.id = id;
        } else {
            db.updateTopic(t);
        }
        NotificationScheduler.schedule(this, t);
        setResult(RESULT_OK);
        finish();
    }

    @Override
    protected void onDestroy() {
        if (db != null) db.close();
        super.onDestroy();
    }
}
