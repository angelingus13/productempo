package com.memora.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int REQ_EDIT = 100;
    private static final int REQ_EXPORT = 200;
    private static final int REQ_IMPORT = 201;

    private DatabaseHelper db;
    private SharedPreferences prefs;
    private LinearLayout shell, content;
    private boolean dark;
    private String selectedCategory = "";
    private Calendar shownMonth = Calendar.getInstance();

    private int bg() { return dark ? Color.rgb(15,15,18) : Color.rgb(250,250,250); }
    private int panel() { return dark ? Color.rgb(28,28,31) : Color.WHITE; }
    private int text() { return dark ? Color.rgb(245,245,245) : Color.rgb(22,22,22); }
    private int muted() { return dark ? Color.rgb(170,170,175) : Color.rgb(95,95,100); }
    private int border() { return dark ? Color.rgb(58,58,63) : Color.rgb(228,228,232); }
    private int blue() { return Color.rgb(66,153,238); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        db = new DatabaseHelper(this);
        prefs = getSharedPreferences("settings", MODE_PRIVATE);
        dark = prefs.getBoolean("dark", false);
        NotificationScheduler.ensureChannel(this);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 500);
        }
        buildShell();
        showRevisions();
    }

    private int dp(int v) { return (int)(v * getResources().getDisplayMetrics().density + 0.5f); }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(color);
        gd.setCornerRadius(dp(radius));
        gd.setStroke(dp(1), border());
        return gd;
    }

    private TextView tv(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private Button simpleButton(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(text());
        b.setTextSize(14);
        b.setBackground(round(panel(), 12));
        b.setOnClickListener(l);
        return b;
    }

    private void buildShell() {
        getWindow().setStatusBarColor(bg());
        getWindow().setNavigationBarColor(panel());
        getWindow().getDecorView().setSystemUiVisibility(dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(bg());

        // Android 15 (targetSdk 35) dibuja edge-to-edge por defecto.
        // Aplicamos los insets del sistema para que la cabecera no quede debajo
        // de la hora, batería o iconos de notificación, y para mantener la
        // navegación inferior por encima de la barra de gestos.
        shell.setOnApplyWindowInsetsListener((v, insets) -> {
            int topInset = insets.getSystemWindowInsetTop();
            int bottomInset = insets.getSystemWindowInsetBottom();
            v.setPadding(0, topInset, 0, bottomInset);
            return insets;
        });

        ScrollView sc = new ScrollView(this);
        sc.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        sc.addView(content, new ScrollView.LayoutParams(-1, -2));
        shell.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER);
        nav.setBackgroundColor(panel());
        nav.setPadding(dp(12), dp(4), dp(12), dp(6));

        View revisions = navItem("▱", "Revisiones", blue(), v -> showRevisions());
        View settings = navItem("⚙", "Ajustes", muted(), v -> showSettings());

        nav.addView(revisions, new LinearLayout.LayoutParams(0, dp(76), 1));
        nav.addView(settings, new LinearLayout.LayoutParams(0, dp(76), 1));
        shell.addView(nav);
        setContentView(shell);
        shell.requestApplyInsets();
    }

    private View navItem(String icon, String label, int color, View.OnClickListener listener) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setBackgroundColor(Color.TRANSPARENT);
        item.setOnClickListener(listener);
        item.setPadding(dp(4), dp(4), dp(4), dp(4));

        TextView iconView = tv(icon, 27, color);
        iconView.setGravity(Gravity.CENTER);
        item.addView(iconView, new LinearLayout.LayoutParams(-1, dp(38)));

        TextView labelView = tv(label, 12, color);
        labelView.setGravity(Gravity.CENTER);
        item.addView(labelView, new LinearLayout.LayoutParams(-1, dp(24)));
        return item;
    }

    private void clear() {
        content.removeAllViews();
        content.setPadding(dp(20), dp(16), dp(20), dp(28));
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        c.setBackground(round(panel(), 14));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(0, dp(6), 0, dp(6));
        c.setLayoutParams(p);
        return c;
    }

    private void showRevisions() {
        clear();

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView plus = tv("⊕", 38, blue());
        plus.setGravity(Gravity.CENTER);
        plus.setOnClickListener(v -> openEditor(-1));
        top.addView(plus, new LinearLayout.LayoutParams(dp(54), dp(56)));

        TextView brand = tv("Productempo", 22, blue());
        brand.setTypeface(Typeface.DEFAULT_BOLD);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(brand, new LinearLayout.LayoutParams(0, dp(56), 1));

        TextView cal = tv("▦", 35, Color.rgb(239,68,68));
        cal.setGravity(Gravity.CENTER);
        cal.setOnClickListener(v -> showCalendar());
        top.addView(cal, new LinearLayout.LayoutParams(dp(56), dp(56)));
        content.addView(top);

        addCategoryBar();

        List<Topic> overdue = db.getOverdue(selectedCategory);
        if (!overdue.isEmpty()) {
            TextView oh = tv("Atrasadas", 24, text());
            oh.setTypeface(Typeface.DEFAULT_BOLD);
            oh.setPadding(0, dp(22), 0, dp(1));
            content.addView(oh);
            content.addView(tv("Repasos que ya deberían haberse hecho", 14, muted()));
            for (Topic t : overdue) content.addView(revisionCard(t));
        }

        TextView h = tv("Próximas", 25, text());
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setPadding(0, dp(26), 0, dp(1));
        content.addView(h);
        content.addView(tv("Tus futuras revisiones aparecerán aquí", 14, muted()));

        List<Topic> upcoming = db.getUpcoming(selectedCategory);
        if (upcoming.isEmpty()) {
            LinearLayout empty = card();
            TextView icon = tv("✓✓", 50, blue());
            icon.setGravity(Gravity.CENTER);
            icon.setPadding(0, dp(18), 0, dp(10));
            empty.addView(icon);
            TextView et = tv("No hay revisiones próximas", 16, text());
            et.setGravity(Gravity.CENTER);
            et.setPadding(0,0,0,dp(16));
            empty.addView(et);
            content.addView(empty);
        } else {
            for (Topic t : upcoming) content.addView(revisionCard(t));
        }
    }

    private void addCategoryBar() {
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(12), 0, dp(5));
        hsv.addView(row);

        addCategoryChip(row, "Todas", "");
        for (String c : db.getCategories()) addCategoryChip(row, c, c);

        Button create = simpleButton("Crear categoría  ⊕", v -> createCategory());
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, dp(48));
        cp.setMargins(dp(5), 0, dp(5), 0);
        row.addView(create, cp);

        content.addView(hsv, new LinearLayout.LayoutParams(-1, dp(66)));
        TextView tip = tv("Mantén pulsada una categoría para renombrarla o eliminarla.", 11, muted());
        tip.setPadding(dp(4), 0, 0, dp(2));
        content.addView(tip);
    }

    private void addCategoryChip(LinearLayout row, String label, String value) {
        Button b = simpleButton(label, v -> {
            selectedCategory = value;
            showRevisions();
        });
        if (selectedCategory.equals(value)) {
            GradientDrawable gd = round(dark ? Color.rgb(38,73,105) : Color.rgb(235,246,255), 12);
            gd.setStroke(dp(1), blue());
            b.setBackground(gd);
            b.setTextColor(blue());
        }
        if (!value.isEmpty()) {
            b.setOnLongClickListener(v -> { manageCategory(value); return true; });
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(48));
        p.setMargins(dp(4), 0, dp(4), 0);
        row.addView(b, p);
    }

    private void manageCategory(String categoryName) {
        String[] options = {"Renombrar", "Eliminar categoría"};
        new AlertDialog.Builder(this)
                .setTitle(categoryName)
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        final android.widget.EditText input = new android.widget.EditText(this);
                        input.setSingleLine(true);
                        input.setText(categoryName);
                        input.setSelection(input.length());
                        new AlertDialog.Builder(this)
                                .setTitle("Renombrar categoría")
                                .setView(input)
                                .setNegativeButton("Cancelar", null)
                                .setPositiveButton("Guardar", (d2,w2) -> {
                                    String n = input.getText().toString().trim();
                                    if (!n.isEmpty()) {
                                        db.renameCategory(categoryName, n);
                                        if (selectedCategory.equals(categoryName)) selectedCategory = n;
                                        showRevisions();
                                    }
                                }).show();
                    } else {
                        new AlertDialog.Builder(this)
                                .setTitle("Eliminar categoría")
                                .setMessage("Los temas no se borrarán; simplemente quedarán sin categoría.")
                                .setNegativeButton("Cancelar", null)
                                .setPositiveButton("Eliminar", (d2,w2) -> {
                                    db.deleteCategory(categoryName);
                                    if (selectedCategory.equals(categoryName)) selectedCategory = "";
                                    showRevisions();
                                }).show();
                    }
                }).show();
    }

    private void createCategory() {
        final android.widget.EditText input = new android.widget.EditText(this);
        input.setHint("Ej. Historia");
        input.setSingleLine(true);
        int pad = dp(20);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(pad, 0, pad, 0);
        box.addView(input, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(this)
                .setTitle("Nueva categoría")
                .setView(box)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Crear", (d,w) -> {
                    String name = input.getText().toString().trim();
                    if (!name.isEmpty()) {
                        db.addCategory(name);
                        selectedCategory = name;
                        showRevisions();
                    }
                }).show();
    }

    private View revisionCard(Topic t) {
        LinearLayout c = card();

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView symbol = tv(t.icon == null ? "●" : t.icon, 30, Color.BLACK);
        symbol.setGravity(Gravity.CENTER);
        try {
            GradientDrawable sg = round(Color.parseColor(t.color), 12);
            sg.setAlpha(25);
            symbol.setBackground(sg);
        } catch (Exception ignored) {}
        row.addView(symbol, new LinearLayout.LayoutParams(dp(62), dp(62)));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(10), 0, 0, 0);

        int total = db.intervalCount(t);
        TextView title = tv(t.title + "  ·  " + Math.min(t.step, total) + "/" + total, 16, text());
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        info.addView(title);

        String when;
        String today = DateUtil.today();
        String tomorrow = DateUtil.addDays(today, 1);
        if (t.nextDue.equals(today)) when = "Hoy";
        else if (t.nextDue.equals(tomorrow)) when = "Mañana";
        else when = DateUtil.display(t.nextDue);
        info.addView(tv(when, 14, text()));

        if (t.category != null && !t.category.isEmpty()) {
            TextView cat = tv(t.category, 12, muted());
            cat.setPadding(0, dp(3), 0, 0);
            info.addView(cat);
        }

        row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(row);

        View progress = new View(this);
        int done = Math.max(0, Math.min(t.step, total));
        GradientDrawable pg = new GradientDrawable();
        pg.setColor(done >= total ? Color.rgb(34,197,94) : Color.parseColor(t.color));
        pg.setCornerRadius(dp(3));
        progress.setBackground(pg);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
                done == 0 ? dp(2) : 0, dp(3), done == 0 ? 0 : done);
        if (done > 0) {
            LinearLayout wrap = new LinearLayout(this);
            wrap.setOrientation(LinearLayout.HORIZONTAL);
            wrap.setBackgroundColor(dark ? Color.rgb(60,60,65) : Color.rgb(242,242,245));
            wrap.addView(progress, new LinearLayout.LayoutParams(0, dp(3), done));
            if (done < total) wrap.addView(new View(this), new LinearLayout.LayoutParams(0, dp(3), total-done));
            LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-1, dp(3));
            wp.setMargins(0, dp(12), 0, 0);
            c.addView(wrap, wp);
        } else {
            LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-1, dp(3));
            wp.setMargins(0, dp(12), 0, 0);
            View line = new View(this);
            line.setBackgroundColor(dark ? Color.rgb(60,60,65) : Color.rgb(242,242,245));
            c.addView(line, wp);
        }

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(0, dp(42), 1);
        ap.setMargins(0, dp(10), dp(5), 0);
        actions.addView(simpleButton("Editar", v -> openEditor(t.id)), ap);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(0, dp(42), 1);
        hp.setMargins(dp(5), dp(10), 0, 0);
        Button doneBtn = simpleButton("Hecho", v -> complete(t));
        doneBtn.setTextColor(blue());
        actions.addView(doneBtn, hp);
        c.addView(actions);

        return c;
    }

    private void complete(Topic t) {
        Topic updated = db.complete(t.id);
        if (updated == null) return;

        if (updated.active) {
            NotificationScheduler.schedule(this, updated);
            Toast.makeText(this, "Siguiente: " + DateUtil.display(updated.nextDue), Toast.LENGTH_SHORT).show();
        } else {
            NotificationScheduler.cancel(this, updated.id);
            Toast.makeText(this, "Plan terminado.", Toast.LENGTH_SHORT).show();
        }
        showRevisions();
    }

    private void showCalendar() {
        clear();

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView close = tv("×", 38, text());
        close.setGravity(Gravity.CENTER);
        close.setOnClickListener(v -> showRevisions());
        top.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView spacer = tv("", 1, text());
        top.addView(spacer, new LinearLayout.LayoutParams(0, dp(48), 1));
        content.addView(top);

        LinearLayout monthHeader = new LinearLayout(this);
        monthHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView prev = tv("‹", 40, text());
        prev.setGravity(Gravity.CENTER);
        prev.setOnClickListener(v -> { shownMonth.add(Calendar.MONTH, -1); showCalendar(); });
        monthHeader.addView(prev, new LinearLayout.LayoutParams(dp(52), dp(52)));

        String monthName = new SimpleDateFormat("MMMM yyyy", new Locale("es","ES")).format(shownMonth.getTime());
        monthName = monthName.substring(0,1).toUpperCase(new Locale("es","ES")) + monthName.substring(1);
        TextView mt = tv(monthName, 22, text());
        mt.setTypeface(Typeface.DEFAULT_BOLD);
        mt.setGravity(Gravity.CENTER);
        monthHeader.addView(mt, new LinearLayout.LayoutParams(0, dp(52), 1));

        TextView next = tv("›", 40, text());
        next.setGravity(Gravity.CENTER);
        next.setOnClickListener(v -> { shownMonth.add(Calendar.MONTH, 1); showCalendar(); });
        monthHeader.addView(next, new LinearLayout.LayoutParams(dp(52), dp(52)));
        content.addView(monthHeader);

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(7);
        grid.setUseDefaultMargins(false);
        String[] wd = {"Lun","Mar","Mié","Jue","Vie","Sáb","Dom"};
        for (String w : wd) {
            TextView day = tv(w, 13, text());
            day.setGravity(Gravity.CENTER);
            grid.addView(day, new GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED, 1f),
                    GridLayout.spec(GridLayout.UNDEFINED, 1f)));
        }

        Calendar first = (Calendar) shownMonth.clone();
        first.set(Calendar.DAY_OF_MONTH, 1);
        int firstDow = first.get(Calendar.DAY_OF_WEEK);
        int offset = (firstDow + 5) % 7;
        int max = first.getActualMaximum(Calendar.DAY_OF_MONTH);

        for (int i=0;i<offset;i++) {
            TextView blank = tv("", 14, muted());
            grid.addView(blank, cellParams());
        }

        int year = shownMonth.get(Calendar.YEAR);
        int month = shownMonth.get(Calendar.MONTH) + 1;
        for (int day=1; day<=max; day++) {
            String iso = String.format(Locale.US, "%04d-%02d-%02d", year, month, day);
            List<Topic> on = db.dueOn(iso);

            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(0, dp(4), 0, dp(4));

            TextView num = tv(String.valueOf(day), 15, text());
            num.setGravity(Gravity.CENTER);
            if (iso.equals(DateUtil.today())) {
                num.setTextColor(Color.WHITE);
                GradientDrawable circle = new GradientDrawable();
                circle.setColor(blue());
                circle.setShape(GradientDrawable.OVAL);
                num.setBackground(circle);
            }
            cell.addView(num, new LinearLayout.LayoutParams(dp(36), dp(36)));

            TextView dots = tv(on.isEmpty() ? "" : dotsFor(on), 10, muted());
            dots.setGravity(Gravity.CENTER);
            cell.addView(dots, new LinearLayout.LayoutParams(-1, dp(18)));

            final String selected = iso;
            cell.setOnClickListener(v -> showDay(selected));
            grid.addView(cell, cellParams());
        }
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, -2);
        gp.setMargins(0, dp(8), 0, dp(10));
        content.addView(grid, gp);

        TextView help = tv("Los puntos indican revisiones programadas. Toca un día para verlas.", 13, muted());
        help.setPadding(0, dp(10), 0, 0);
        content.addView(help);
    }

    private GridLayout.LayoutParams cellParams() {
        GridLayout.LayoutParams p = new GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED, 1f),
                GridLayout.spec(GridLayout.UNDEFINED, 1f));
        p.width = 0;
        p.height = dp(58);
        return p;
    }

    private String dotsFor(List<Topic> list) {
        int n = Math.min(3, list.size());
        StringBuilder s = new StringBuilder();
        for (int i=0;i<n;i++) s.append("•");
        if (list.size() > 3) s.append("+");
        return s.toString();
    }

    private void showDay(String iso) {
        List<Topic> list = db.dueOn(iso);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(6), dp(18), dp(10));
        if (list.isEmpty()) {
            box.addView(tv("No hay revisiones.", 15, muted()));
        } else {
            for (Topic t : list) {
                TextView x = tv("• " + t.title + "  (" + Math.min(t.step, db.intervalCount(t)) + "/" + db.intervalCount(t) + ")", 15, text());
                x.setPadding(0, dp(7), 0, dp(7));
                box.addView(x);
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(DateUtil.display(iso))
                .setView(box)
                .setPositiveButton("Cerrar", null)
                .show();
    }

    private void showSettings() {
        clear();

        TextView title = tv("Ajustes", 28, text());
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, dp(12), 0, dp(24));
        content.addView(title);

        LinearLayout free = card();
        LinearLayout fr = new LinearLayout(this);
        fr.setGravity(Gravity.CENTER_VERTICAL);
        TextView fi = tv("✓", 34, Color.rgb(34,197,94));
        fi.setGravity(Gravity.CENTER);
        fr.addView(fi, new LinearLayout.LayoutParams(dp(58), dp(58)));
        LinearLayout ftxt = new LinearLayout(this);
        ftxt.setOrientation(LinearLayout.VERTICAL);
        TextView fh = tv("Todo desbloqueado", 18, text());
        fh.setTypeface(Typeface.DEFAULT_BOLD);
        ftxt.addView(fh);
        ftxt.addView(tv("Revisiones ilimitadas · sin pagos", 14, muted()));
        fr.addView(ftxt, new LinearLayout.LayoutParams(0, -2, 1));
        free.addView(fr);
        content.addView(free);

        sectionTitle("App");
        settingsRow("☾", "Tema", dark ? "Oscuro" : "Claro", v -> toggleTheme());
        settingsRow("▶", "Finalizadas", db.countFinished() + " planes", v -> showFinished());
        settingsRow("▥", "Estadísticas", "Progreso y racha", v -> showStats());

        sectionTitle("Datos");
        settingsRow("⇩", "Importar datos", "Restaurar copia JSON", v -> importBackup());
        settingsRow("⇧", "Exportar datos", "Guardar copia JSON", v -> exportBackup());

        sectionTitle("General");
        settingsRow("↶", "Deshacer último repaso", "Corrige un marcado accidental", v -> undo());
        settingsRow("⚑", "Notificaciones", "Abrir ajustes del sistema", v -> openNotificationSettings());

        LinearLayout about = card();
        TextView ah = tv("Productempo", 17, text());
        ah.setTypeface(Typeface.DEFAULT_BOLD);
        about.addView(ah);
        about.addView(tv("Planificador de repetición espaciada. Datos locales, sin cuenta y sin suscripción.", 14, muted()));
        content.addView(about);
    }

    private void sectionTitle(String s) {
        TextView t = tv(s, 15, text());
        t.setPadding(0, dp(18), 0, dp(4));
        content.addView(t);
    }

    private void settingsRow(String icon, String title, String subtitle, View.OnClickListener l) {
        LinearLayout c = card();
        c.setOnClickListener(l);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView ic = tv(icon, 30, blue());
        ic.setGravity(Gravity.CENTER);
        row.addView(ic, new LinearLayout.LayoutParams(dp(56), dp(56)));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        TextView tt = tv(title, 17, text());
        tt.setTypeface(Typeface.DEFAULT_BOLD);
        info.addView(tt);
        info.addView(tv(subtitle, 14, muted()));
        row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));

        TextView arrow = tv("›", 34, blue());
        arrow.setGravity(Gravity.CENTER);
        row.addView(arrow, new LinearLayout.LayoutParams(dp(36), dp(56)));
        c.addView(row);
        content.addView(c);
    }

    private void showFinished() {
        clear();
        TextView back = tv("‹  Ajustes", 17, blue());
        back.setPadding(0, dp(10), 0, dp(14));
        back.setOnClickListener(v -> showSettings());
        content.addView(back);

        TextView h = tv("Finalizadas", 28, text());
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setPadding(0,0,0,dp(12));
        content.addView(h);

        List<Topic> list = db.getFinished();
        if (list.isEmpty()) {
            content.addView(tv("Todavía no has terminado ningún plan.", 15, muted()));
        } else {
            for (Topic t : list) {
                LinearLayout c = card();
                TextView tt = tv(t.title, 17, text());
                tt.setTypeface(Typeface.DEFAULT_BOLD);
                c.addView(tt);
                c.addView(tv("Completado · " + t.completedCount + " repasos", 14, muted()));
                Button edit = simpleButton("Editar / reactivar", v -> openEditor(t.id));
                LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1, dp(44));
                ep.setMargins(0, dp(10), 0, 0);
                c.addView(edit, ep);
                content.addView(c);
            }
        }
    }

    private void showStats() {
        clear();
        TextView back = tv("‹  Ajustes", 17, blue());
        back.setPadding(0, dp(10), 0, dp(14));
        back.setOnClickListener(v -> showSettings());
        content.addView(back);

        TextView h = tv("Estadísticas", 28, text());
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setPadding(0,0,0,dp(14));
        content.addView(h);

        stat("Racha actual", db.streak() + " días");
        stat("Repasos completados", String.valueOf(db.countHistory()));
        stat("Planes activos", String.valueOf(db.countActive()));
        stat("Planes finalizados", String.valueOf(db.countFinished()));
        stat("Pendientes hoy", String.valueOf(db.countDueToday()));
        stat("Atrasados", String.valueOf(db.countOverdue()));
        weeklyChart();
    }

    private void weeklyChart() {
        int[] counts = db.historyLast7Days();
        int max = 1;
        for (int n : counts) if (n > max) max = n;

        LinearLayout c = card();
        TextView h = tv("Últimos 7 días", 17, text());
        h.setTypeface(Typeface.DEFAULT_BOLD);
        c.addView(h);

        LinearLayout bars = new LinearLayout(this);
        bars.setOrientation(LinearLayout.HORIZONTAL);
        bars.setGravity(Gravity.BOTTOM);
        bars.setPadding(0, dp(12), 0, 0);
        String[] days = {"-6","-5","-4","-3","-2","Ayer","Hoy"};
        for (int i=0;i<7;i++) {
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            TextView n = tv(String.valueOf(counts[i]), 12, muted());
            n.setGravity(Gravity.CENTER);
            col.addView(n, new LinearLayout.LayoutParams(-1, dp(22)));
            View bar = new View(this);
            bar.setBackgroundColor(blue());
            int height = dp(8 + (counts[i] * 80 / max));
            col.addView(bar, new LinearLayout.LayoutParams(dp(18), height));
            TextView d = tv(days[i], 10, muted());
            d.setGravity(Gravity.CENTER);
            col.addView(d, new LinearLayout.LayoutParams(-1, dp(24)));
            bars.addView(col, new LinearLayout.LayoutParams(0, dp(150), 1));
        }
        c.addView(bars);
        content.addView(c);
    }

    private void stat(String name, String value) {
        LinearLayout c = card();
        c.addView(tv(name, 14, muted()));
        TextView v = tv(value, 30, text());
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setPadding(0, dp(3), 0, 0);
        c.addView(v);
        content.addView(c);
    }

    private void toggleTheme() {
        dark = !dark;
        prefs.edit().putBoolean("dark", dark).apply();
        buildShell();
        showSettings();
    }

    private void undo() {
        Topic t = db.undoLastCompletion();
        if (t == null) Toast.makeText(this, "No hay nada que deshacer.", Toast.LENGTH_SHORT).show();
        else {
            if (t.active) NotificationScheduler.schedule(this, t);
            Toast.makeText(this, "Restaurado: " + t.title, Toast.LENGTH_SHORT).show();
        }
        showSettings();
    }

    private void openNotificationSettings() {
        try {
            Intent i = Build.VERSION.SDK_INT >= 26 ? new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()) : new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        }
    }

    private void openEditor(long id) {
        Intent i = new Intent(this, TopicEditorActivity.class);
        if (id != -1) i.putExtra("topic_id", id);
        startActivityForResult(i, REQ_EDIT);
    }

    private void exportBackup() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, "memora-backup-" + DateUtil.today() + ".json");
        startActivityForResult(i, REQ_EXPORT);
    }

    private void importBackup() {
        new AlertDialog.Builder(this)
                .setTitle("Importar datos")
                .setMessage("La importación sustituirá los datos actuales.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Continuar", (d,w) -> {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.setType("application/json");
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    startActivityForResult(i, REQ_IMPORT);
                }).show();
    }

    private String readAll(Uri uri) throws Exception {
        InputStream in = getContentResolver().openInputStream(uri);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        in.close();
        return out.toString(StandardCharsets.UTF_8.name());
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK) return;
        try {
            if (requestCode == REQ_EDIT) {
                showRevisions();
            } else if (requestCode == REQ_EXPORT && data != null) {
                OutputStream out = getContentResolver().openOutputStream(data.getData());
                out.write(db.exportJson().getBytes(StandardCharsets.UTF_8));
                out.close();
                Toast.makeText(this, "Copia exportada.", Toast.LENGTH_SHORT).show();
            } else if (requestCode == REQ_IMPORT && data != null) {
                db.importJson(readAll(data.getData()));
                NotificationScheduler.rescheduleAll(this);
                Toast.makeText(this, "Datos importados.", Toast.LENGTH_SHORT).show();
                showRevisions();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onDestroy() {
        if (db != null) db.close();
        super.onDestroy();
    }
}
