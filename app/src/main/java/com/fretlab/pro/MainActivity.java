package com.fretlab.pro;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.SoundPool;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {
    static final int[] OPEN = {64, 59, 55, 50, 45, 40};
    static final String[] NOTES = {"Do","Do♯","Re","Re♯","Mi","Fa","Fa♯","Sol","Sol♯","La","La♯","Si"};
    static final String[] US = {"C","C♯","D","D♯","E","F","F♯","G","G♯","A","A♯","B"};
    static final int[] MARKERS = {3, 5, 7, 9, 12, 15, 17, 19};

    // Modos: 0-5 escalas/acordes, 6 práctica de notas, 7 mapa de intervalos, 8 encontrar intervalos
    static final String[] MODES = {"Explorar","Mayor","Menor","Pentatónica","Acorde M","Acorde m","Práctica","Intervalos","Encontrar"};
    static final int M_PRACTICE = 6, M_INTERVALS = 7, M_FIND = 8;

    // Intervalos
    static final String[] INTERVALS = {"1","♭2","2","♭3","3","4","♭5","5","♭6","6","♭7","7"};
    static final String[] INTERVAL_NAMES = {"unísono","2ª menor","2ª mayor","3ª menor","3ª mayor","4ª justa",
            "tritono","5ª justa","6ª menor","6ª mayor","7ª menor","7ª mayor","octava"};
    static final int[][] LEVELS = {{3, 4, 7}, {3, 4, 5, 7, 8, 9, 10, 11}, {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12}};
    static final String[] LEVEL_NAMES = {"3as y 5as", "+ 4as, 6as, 7as", "Todos"};

    // Qué notas pide la práctica (respecto al TONO)
    static final String[] PRACTICE_SCALES = {"Todas las notas", "Escala mayor", "Escala menor", "Pentatónica"};
    static final String[] SCALE_SHORT = {"", "mayor", "menor", "pentatónica"};
    static final int[][] SCALE_SETS = {{0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11}, {0, 2, 4, 5, 7, 9, 11}, {0, 2, 3, 5, 7, 8, 10}, {0, 3, 5, 7, 10}};

    // Paleta
    static final int BG_TOP = 0xFF111A2E, BG_BOTTOM = 0xFF0A0F1C;
    static final int PANEL = 0xFF131C2E, CHIP = 0xFF1E293B, BORDER = 0xFF2C3B55;
    static final int TEXT = 0xFFE2E8F0, MUTED = 0xFF94A3B8;
    static final int ACCENT = 0xFF14B8A6, ACCENT_DARK = 0xFF0F766E;
    static final int GOLD = 0xFFFFD166, INK = 0xFF0B1120, NOTE = 0xFF33476B;
    static final int VIOLET = 0xFF8B5CF6, RED = 0xFFF87171, GREEN = 0xFF22C55E;
    static final int REQ_MIC = 7;

    SoundPool pool; int[] sounds = new int[84];
    Board board; Trainer trainer; Tuner tuner; TextView status, played, bpmLabel, micChip, optionsChip;
    LinearLayout optionsPanel, header, statusRow;
    TextView title;
    Spinner keys;
    // Escucha por micrófono
    Listener listener;
    boolean wantListen = false, exactOctave = true;
    int heard = -1, lastAccepted = -1;
    float heardCents = 0;
    // Intervalos
    boolean labelIntervals = false;
    int level = 0;
    int qRoot = -1, qRootString = -1, qRootFret = -1, qInterval = 0, qTarget = -1, qId = 0;
    boolean revealing = false;
    // Zona de práctica: trastes zLo..zHi (0..19 = todo el mástil)
    int zLo = 0, zHi = 19, dragFrom = -1, savedLo = 0, savedHi = 19;
    boolean editingZone = false, dragMoved = false;
    TextView editZoneChip, allZoneChip;
    int practiceScale = 0, seqPos = 0;
    boolean practiceRun = false;
    // Partitura sin nombres: hay que leer la nota en el pentagrama
    boolean hideNames = false;

    /** Nombre de la nota pedida, o un texto neutro si se lee solo en la partitura. */
    String targetText() { return hideNames && (display == 2 || display == 3) ? "la nota de la partitura" : name(target); }

    ArrayAdapter<String> keyAdapter;
    final List<TextView> modeChips = new ArrayList<>(), viewChips = new ArrayList<>();
    int lastString = -1, lastFret = -1;
    int target = 64, score = 0, attempts = 0, root = 0, mode = 0;
    boolean quiz = false;
    int bpm = 90, display = 0;
    boolean wait = true, american = false;
    long beatStart = 0;
    int[] upcoming = new int[4];
    int streak = 0;
    Handler clock = new Handler();
    Random random = new Random();

    String name(int n) { return (american ? US : NOTES)[n % 12] + (n / 12 - 1); }
    String pitch(int n) { return (american ? US : NOTES)[n % 12]; }
    float dp(float v) { return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }
    static boolean isMarker(int f) { for (int m : MARKERS) if (m == f) return true; return false; }
    static int lighten(int c, float t) {
        int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
        return Color.argb(Color.alpha(c), (int) (r + (255 - r) * t), (int) (g + (255 - g) * t), (int) (b + (255 - b) * t));
    }
    static boolean isLight(int c) { return (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000 > 170; }
    static int semis(int from, int to) { return ((to - from) % 12 + 12) % 12; }

    // ---------- Zonas ----------
    int zoneLo() { return zLo; }
    int zoneHi() { return zHi; }
    boolean zoneActive() { return zLo > 0 || zHi < 19; }
    String zoneLabel() { return zLo == zHi ? "traste " + zLo : "trastes " + zLo + "–" + zHi; }
    String zoneShort() { return zLo == zHi ? "T" + zLo : "T" + zLo + "–" + zHi; }
    boolean fretInZone(int f) { return f >= zoneLo() && f <= zoneHi(); }
    /** ¿Se puede tocar la nota n dentro de la zona en alguna cuerda? */
    boolean noteInZone(int n) {
        for (int s = 0; s < 6; s++) if (fretInZone(n - OPEN[s])) return true;
        return false;
    }
    /** Nota al azar de una posición (cuerda, traste) dentro de la zona. */
    int zoneNote() { return OPEN[random.nextInt(6)] + zoneLo() + random.nextInt(zoneHi() - zoneLo() + 1); }

    void setZoneRange(int lo, int hi) {
        lo = Math.max(0, Math.min(19, lo));
        hi = Math.max(lo, Math.min(19, hi));
        zLo = lo; zHi = hi;
    }

    /** Desplaza la zona un traste sin cambiar su ancho. */
    void shiftZone(int d) {
        int w = zHi - zLo, lo = Math.max(0, Math.min(19 - w, zLo + d));
        setZoneRange(lo, lo + w);
        zoneChanged();
    }

    /** Ensancha (+1) o angosta (-1) la zona por el lado agudo; si ya llega al traste 19, crece hacia atrás. */
    void resizeZone(int d) {
        if (d > 0) { if (zHi < 19) zHi++; else if (zLo > 0) zLo--; }
        else if (zHi > zLo) zHi--;
        zoneChanged();
    }

    void setEditingZone(boolean on) {
        editingZone = on;
        dragFrom = -1;
        dragMoved = false;
        if (editZoneChip != null) {
            styleChip(editZoneChip, on);
            editZoneChip.setText(on ? "✕ Cancelar" : "✎ Marcar zona");
        }
        if (on) {
            savedLo = zLo; savedHi = zHi; // para poder cancelar
            setOptionsOpen(false);
            status.setText("✎ Toca el traste donde empieza la zona y luego donde termina (o arrastra de uno a otro)");
        }
        board.invalidate();
    }

    void finishZoneEdit() {
        setEditingZone(false);
        zoneChanged();
    }

    void zoneChanged() {
        if (allZoneChip != null) styleChip(allZoneChip, !zoneActive());
        refreshOptionsChip();
        if (mode == M_PRACTICE) restartPractice();
        else if (mode == M_FIND) nextInterval();
        else status.setText("Zona: " + zoneLabel());
        board.invalidate();
        trainer.invalidate();
    }

    void restartPractice() { Arrays.fill(upcoming, 0); seqPos = 0; next(); }

    boolean inScale(int n) {
        for (int a : SCALE_SETS[practiceScale]) if (semis(root, n) == a) return true;
        return false;
    }

    /** Siguiente nota pedida: de la escala elegida, dentro de la zona; al azar o subiendo y bajando. */
    int practiceNote() {
        List<Integer> cands = new ArrayList<>();
        for (int n = 40; n <= 83; n++) if (noteInZone(n) && inScale(n)) cands.add(n);
        if (cands.isEmpty()) return zoneNote();
        if (!practiceRun) return cands.get(random.nextInt(cands.size()));
        int k = cands.size();
        if (k == 1) return cands.get(0);
        int p = seqPos++ % (2 * k - 2);
        return cands.get(p < k ? p : 2 * k - 2 - p);
    }

    String practiceLabel() {
        return (practiceScale > 0 ? " · " + pitch(root) + " " + SCALE_SHORT[practiceScale] : "")
                + (zoneActive() ? " en " + zoneLabel() : "");
    }

    /** Color por familia de intervalo: 3as doradas, 5as azules, 7as rosas… */
    static int intervalColor(int iv) {
        switch (iv) {
            case 0: return ACCENT;
            case 1: case 2: return 0xFF64748B;
            case 3: case 4: return GOLD;
            case 5: return 0xFF16A34A;
            case 6: return 0xFFDC2626;
            case 7: return 0xFF3B82F6;
            case 8: case 9: return 0xFFF97316;
            default: return 0xFFEC4899;
        }
    }

    // ---------- Estilo de controles ----------
    TextView chip(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        int px = (int) dp(10), py = (int) dp(7);
        t.setPadding(px, py, px, py);
        t.setClickable(true);
        styleChip(t, false);
        return t;
    }

    void styleChip(TextView t, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(18));
        if (on) {
            g.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
            g.setColors(new int[]{ACCENT, ACCENT_DARK});
            t.setTextColor(Color.WHITE);
            t.setTypeface(Typeface.DEFAULT_BOLD);
        } else {
            g.setColor(CHIP);
            g.setStroke((int) dp(1), BORDER);
            t.setTextColor(TEXT);
            t.setTypeface(Typeface.DEFAULT);
        }
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), g, null));
    }

    void select(List<TextView> group, int index) {
        for (int i = 0; i < group.size(); i++) styleChip(group.get(i), i == index);
    }

    LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    /** Fila que se desplaza en horizontal si no cabe en pantalla. */
    LinearLayout scrollRow(LinearLayout parent) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout r = row();
        hs.addView(r);
        parent.addView(hs, new LinearLayout.LayoutParams(-1, -2));
        return r;
    }

    LinearLayout.LayoutParams cell(float weight) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(weight > 0 ? 0 : -2, -2, weight);
        int m = (int) dp(3);
        lp.setMargins(m, m, m, m);
        return lp;
    }

    TextView caption(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(11);
        t.setTextColor(MUTED);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLetterSpacing(0.08f);
        t.setPadding((int) dp(6), 0, (int) dp(4), 0);
        return t;
    }

    @Override
    public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().getDecorView().setSystemUiVisibility(5894 | 1024 | 512);
        getWindow().setStatusBarColor(BG_TOP);
        getWindow().setNavigationBarColor(BG_BOTTOM);
        pool = new SoundPool.Builder().setMaxStreams(16)
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).build()).build();
        new Thread(this::buildSounds).start();

        LinearLayout base = new LinearLayout(this);
        base.setOrientation(LinearLayout.VERTICAL);
        base.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{BG_TOP, BG_BOTTOM}));
        int pad = (int) dp(10);
        base.setPadding(pad, (int) dp(6), pad, (int) dp(8));

        // Cabecera (siempre visible): título, estado, afinador, micrófono, nota y botón de opciones
        header = row();
        title = new TextView(this);
        SpannableString ss = new SpannableString("FretLab Pro");
        ss.setSpan(new ForegroundColorSpan(ACCENT), 8, 11, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        title.setText(ss);
        title.setTextColor(TEXT);
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams tlp = cell(0);
        tlp.rightMargin = (int) dp(16);
        header.addView(title, tlp);
        status = new TextView(this);
        status.setTextColor(TEXT);
        status.setTextSize(15);
        status.setSingleLine(true);
        status.setEllipsize(TextUtils.TruncateAt.END);
        status.setText("Explorar · toca cualquier traste");
        header.addView(status, cell(1));
        tuner = new Tuner();
        tuner.setVisibility(View.GONE);
        LinearLayout.LayoutParams tulp = cell(0);
        tulp.width = (int) dp(110);
        tulp.height = (int) dp(28);
        header.addView(tuner, tulp);
        micChip = chip("🎤 Escuchar");
        header.addView(micChip, cell(0));
        micChip.setOnClickListener(v -> toggleListening());
        played = new TextView(this);
        played.setTextColor(GOLD);
        played.setTextSize(14);
        played.setTypeface(Typeface.DEFAULT_BOLD);
        played.setPadding((int) dp(12), (int) dp(5), (int) dp(12), (int) dp(5));
        GradientDrawable pg = new GradientDrawable();
        pg.setCornerRadius(dp(14));
        pg.setColor(0x26FFD166);
        pg.setStroke((int) dp(1), 0x80FFD166);
        played.setBackground(pg);
        played.setText("♪ —");
        header.addView(played, cell(0));
        optionsChip = chip("☰ Explorar");
        header.addView(optionsChip, cell(0));
        optionsChip.setOnClickListener(v -> setOptionsOpen(optionsPanel.getVisibility() != View.VISIBLE));
        base.addView(header);
        // En vertical el estado (y el afinador) bajan a su propia fila para que quepan
        statusRow = row();
        statusRow.setVisibility(View.GONE);
        LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(-1, -2);
        srlp.topMargin = (int) dp(4);
        base.addView(statusRow, srlp);

        // Panel de opciones plegable
        optionsPanel = new LinearLayout(this);
        optionsPanel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable og = new GradientDrawable();
        og.setCornerRadius(dp(14));
        og.setColor(PANEL);
        og.setStroke((int) dp(1), BORDER);
        optionsPanel.setBackground(og);
        optionsPanel.setPadding((int) dp(6), (int) dp(4), (int) dp(6), (int) dp(4));
        optionsPanel.setVisibility(View.GONE);
        LinearLayout.LayoutParams oplp = new LinearLayout.LayoutParams(-1, -2);
        oplp.topMargin = (int) dp(4);
        base.addView(optionsPanel, oplp);

        // Fila 1: modos
        LinearLayout bar = scrollRow(optionsPanel);
        bar.addView(caption("MODO"));
        for (int i = 0; i < MODES.length; i++) {
            final int k = i;
            TextView bt = chip(MODES[i]);
            modeChips.add(bt);
            bar.addView(bt, cell(0));
            bt.setOnClickListener(v -> { setMode(k); setOptionsOpen(false); });
        }
        select(modeChips, 0);

        // Fila de zonas: dónde se practica en el mástil
        LinearLayout zoneRow = scrollRow(optionsPanel);
        zoneRow.addView(caption("ZONA"));
        allZoneChip = chip("Todo el mástil");
        styleChip(allZoneChip, true);
        zoneRow.addView(allZoneChip, cell(0));
        allZoneChip.setOnClickListener(v -> { setEditingZone(false); setZoneRange(0, 19); zoneChanged(); });
        editZoneChip = chip("✎ Marcar zona");
        zoneRow.addView(editZoneChip, cell(0));
        editZoneChip.setOnClickListener(v -> {
            boolean on = !editingZone;
            if (!on) setZoneRange(savedLo, savedHi); // cancelar: vuelve a la zona anterior
            setEditingZone(on);
            if (!on) zoneChanged();
        });
        zoneRow.addView(caption("MOVER"));
        TextView left = chip("◀");
        zoneRow.addView(left, cell(0));
        left.setOnClickListener(v -> shiftZone(-1));
        TextView rightShift = chip("▶");
        zoneRow.addView(rightShift, cell(0));
        rightShift.setOnClickListener(v -> shiftZone(1));
        zoneRow.addView(caption("ANCHO"));
        TextView narrower = chip("−");
        zoneRow.addView(narrower, cell(0));
        narrower.setOnClickListener(v -> resizeZone(-1));
        TextView wider = chip("+");
        zoneRow.addView(wider, cell(0));
        wider.setOnClickListener(v -> resizeZone(1));

        // Fila de práctica: qué notas se piden y en qué orden
        LinearLayout practiceRow = scrollRow(optionsPanel);
        practiceRow.addView(caption("PRÁCTICA"));
        TextView scaleChip = chip(PRACTICE_SCALES[0]);
        practiceRow.addView(scaleChip, cell(0));
        scaleChip.setOnClickListener(v -> {
            practiceScale = (practiceScale + 1) % PRACTICE_SCALES.length;
            scaleChip.setText(PRACTICE_SCALES[practiceScale]);
            styleChip(scaleChip, practiceScale > 0);
            if (mode == M_PRACTICE) restartPractice();
        });
        TextView orderChip = chip("Al azar");
        practiceRow.addView(orderChip, cell(0));
        orderChip.setOnClickListener(v -> {
            practiceRun = !practiceRun;
            orderChip.setText(practiceRun ? "Sube y baja" : "Al azar");
            styleChip(orderChip, practiceRun);
            if (mode == M_PRACTICE) restartPractice();
        });
        TextView startPractice = chip("▶ Practicar");
        practiceRow.addView(startPractice, cell(0));
        startPractice.setOnClickListener(v -> { setMode(M_PRACTICE); setOptionsOpen(false); });

        // Fila 2: tono, etiquetas, nivel de intervalos y octava
        LinearLayout row2 = scrollRow(optionsPanel);
        row2.addView(caption("TONO"));
        keys = new Spinner(this);
        keyAdapter = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, new ArrayList<>(Arrays.asList(NOTES))) {
            @Override public View getView(int pos, View cv, ViewGroup parent) {
                TextView v = (TextView) super.getView(pos, cv, parent);
                v.setText(pitch(pos));
                v.setTextColor(GOLD);
                v.setTypeface(Typeface.DEFAULT_BOLD);
                v.setGravity(Gravity.CENTER);
                return v;
            }
            @Override public View getDropDownView(int pos, View cv, ViewGroup parent) {
                TextView v = (TextView) super.getDropDownView(pos, cv, parent);
                v.setText(pitch(pos));
                return v;
            }
        };
        keyAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        keys.setAdapter(keyAdapter);
        GradientDrawable kg = new GradientDrawable();
        kg.setCornerRadius(dp(18));
        kg.setColor(CHIP);
        kg.setStroke((int) dp(1), 0x80FFD166);
        keys.setBackground(kg);
        keys.setPopupBackgroundDrawable(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{CHIP, CHIP}));
        keys.setPadding((int) dp(8), 0, (int) dp(8), 0);
        LinearLayout.LayoutParams klp = cell(0);
        klp.width = (int) dp(72);
        row2.addView(keys, klp);
        keys.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onNothingSelected(AdapterView<?> p) {}
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                boolean changed = root != pos;
                root = pos;
                refreshOptionsChip();
                if (changed && mode == M_PRACTICE && practiceScale > 0) restartPractice();
                if (board != null) board.invalidate();
            }
        });
        row2.addView(caption("ETIQUETAS"));
        TextView labelsChip = chip("Notas");
        row2.addView(labelsChip, cell(0));
        labelsChip.setOnClickListener(v -> {
            labelIntervals = !labelIntervals;
            labelsChip.setText(labelIntervals ? "Intervalos" : "Notas");
            styleChip(labelsChip, labelIntervals);
            refreshOptionsChip();
            board.invalidate();
        });
        row2.addView(caption("NIVEL"));
        TextView levelChip = chip(LEVEL_NAMES[0]);
        row2.addView(levelChip, cell(0));
        levelChip.setOnClickListener(v -> {
            level = (level + 1) % LEVELS.length;
            levelChip.setText(LEVEL_NAMES[level]);
            if (mode == M_FIND) nextInterval();
        });
        TextView octave = chip("Octava exacta");
        row2.addView(octave, cell(0));
        octave.setOnClickListener(v -> {
            exactOctave = !exactOctave;
            octave.setText(exactOctave ? "Octava exacta" : "Cualquier octava");
        });

        // Fila 3: vistas, nomenclatura, espera y tempo
        LinearLayout controls = scrollRow(optionsPanel);
        controls.addView(caption("VISTA"));
        String[] views = {"Diapasón","Cascada","Partitura","Combinado"};
        for (int j = 0; j < views.length; j++) {
            final int d = j;
            TextView b2 = chip(views[j]);
            viewChips.add(b2);
            controls.addView(b2, cell(0));
            b2.setOnClickListener(v -> {
                display = d;
                select(viewChips, d);
                applyDisplayLayout();
                setMode(d != 0 ? M_PRACTICE : 0);
                setOptionsOpen(false);
            });
        }
        select(viewChips, 0);
        TextView lang = chip("Do Re Mi");
        controls.addView(lang, cell(0));
        lang.setOnClickListener(v -> {
            american = !american;
            lang.setText(american ? "C D E" : "Do Re Mi");
            keyAdapter.notifyDataSetChanged();
            refreshOptionsChip();
            board.invalidate();
            trainer.invalidate();
        });
        TextView namesChip = chip("Con nombres");
        controls.addView(namesChip, cell(0));
        namesChip.setOnClickListener(v -> {
            hideNames = !hideNames;
            namesChip.setText(hideNames ? "Sin nombres" : "Con nombres");
            styleChip(namesChip, hideNames);
            if (quiz) status.setText("Ubica " + targetText() + practiceLabel() + "  ·  " + score + "/" + attempts);
            trainer.invalidate();
        });
        TextView hold = chip("Espera");
        styleChip(hold, true);
        controls.addView(hold, cell(0));
        hold.setOnClickListener(v -> {
            wait = !wait;
            hold.setText(wait ? "Espera" : "Continuo");
            styleChip(hold, wait);
        });
        bpmLabel = caption("90 BPM");
        bpmLabel.setTextColor(TEXT);
        controls.addView(bpmLabel);
        SeekBar speed = new SeekBar(this);
        speed.setMax(210);
        speed.setProgress(60);
        speed.setProgressTintList(ColorStateList.valueOf(ACCENT));
        speed.setThumbTintList(ColorStateList.valueOf(ACCENT));
        speed.setProgressBackgroundTintList(ColorStateList.valueOf(BORDER));
        controls.addView(speed, new LinearLayout.LayoutParams((int) dp(140), -2));
        speed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                bpm = p + 30;
                bpmLabel.setText(bpm + " BPM");
            }
        });

        trainer = new Trainer();
        LinearLayout.LayoutParams trlp = new LinearLayout.LayoutParams(-1, 0, 1);
        trlp.topMargin = (int) dp(6);
        base.addView(trainer, trlp);
        trainer.setVisibility(View.GONE);
        board = new Board();
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, 0, 1);
        blp.topMargin = (int) dp(6);
        base.addView(board, blp);
        setContentView(base);
        applyOrientation();

        clock.post(new Runnable() {
            public void run() {
                if (display != 0 && quiz) {
                    if (!wait && SystemClock.uptimeMillis() - beatStart >= 60000 / bpm) { attempts++; streak = 0; next(); }
                    trainer.invalidate();
                }
                clock.postDelayed(this, 16);
            }
        });
    }

    boolean isPortrait() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
    }

    @Override public void onConfigurationChanged(Configuration nc) {
        super.onConfigurationChanged(nc);
        applyOrientation();
    }

    /** Reacomoda la cabecera según la pantalla esté en vertical u horizontal. */
    void applyOrientation() {
        boolean portrait = isPortrait();
        ViewGroup want = portrait ? statusRow : header;
        if (status.getParent() != want) {
            ((ViewGroup) status.getParent()).removeView(status);
            ((ViewGroup) tuner.getParent()).removeView(tuner);
            LinearLayout.LayoutParams tulp = cell(0);
            tulp.width = (int) dp(110);
            tulp.height = (int) dp(28);
            if (portrait) {
                statusRow.addView(status, cell(1));
                statusRow.addView(tuner, tulp);
            } else {
                header.addView(status, 1, cell(1));
                header.addView(tuner, 2, tulp);
            }
        }
        statusRow.setVisibility(portrait ? View.VISIBLE : View.GONE);
        title.setTextSize(portrait ? 17 : 20);
        ((LinearLayout.LayoutParams) title.getLayoutParams()).rightMargin = (int) dp(portrait ? 6 : 16);
        // En vertical el botón de opciones ocupa el espacio que sobra (y recorta su texto)
        LinearLayout.LayoutParams olp = (LinearLayout.LayoutParams) optionsChip.getLayoutParams();
        olp.width = portrait ? 0 : -2;
        olp.weight = portrait ? 1 : 0;
        optionsChip.setLayoutParams(olp);
        title.requestLayout();
        refreshMic();
        applyDisplayLayout();
    }

    /** Reparte la altura entre el entrenador y el diapasón: la cascada ocupa la mayor parte. */
    void applyDisplayLayout() {
        trainer.setVisibility(display == 0 ? View.GONE : View.VISIBLE);
        float tw = isPortrait() ? (display == 1 ? 1.4f : display == 3 ? 1.8f : 1f)
                : display == 1 ? 2.6f : display == 3 ? 1.8f : 1f;
        ((LinearLayout.LayoutParams) trainer.getLayoutParams()).weight = tw;
        ((LinearLayout.LayoutParams) board.getLayoutParams()).weight = 1;
        trainer.requestLayout();
        board.requestLayout();
    }

    void setOptionsOpen(boolean open) {
        optionsPanel.setVisibility(open ? View.VISIBLE : View.GONE);
        styleChip(optionsChip, open);
    }

    void refreshOptionsChip() {
        if (optionsChip == null) return;
        boolean usesKey = mode >= 1 && mode <= 5 || mode == M_INTERVALS || labelIntervals && mode == 0
                || mode == M_PRACTICE && practiceScale > 0;
        optionsChip.setText("☰ " + MODES[mode] + (usesKey ? " · " + pitch(root) : "")
                + (zoneActive() ? " · " + zoneShort() : ""));
    }

    void setMode(int k) {
        mode = k;
        quiz = k == M_PRACTICE;
        revealing = false;
        qId++;
        if (k != M_PRACTICE && display != 0) {
            display = 0;
            select(viewChips, 0);
            applyDisplayLayout();
        }
        select(modeChips, k);
        if (k == M_PRACTICE) next();
        else if (k == M_INTERVALS) status.setText("Intervalos desde " + pitch(root) + " · toca una nota para hacerla raíz");
        else if (k == M_FIND) { score = 0; attempts = 0; streak = 0; nextInterval(); }
        else status.setText(MODES[k]);
        refreshOptionsChip();
        board.invalidate();
    }

    void buildSounds() {
        for (int n = 40; n <= 83; n++) {
            try {
                java.io.File f = new java.io.File(getCacheDir(), "n" + n + ".wav");
                int count = 22050;
                java.nio.ByteBuffer w = java.nio.ByteBuffer.allocate(44 + count * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN);
                w.put("RIFF".getBytes()); w.putInt(36 + count * 2); w.put("WAVEfmt ".getBytes()); w.putInt(16);
                w.putShort((short) 1); w.putShort((short) 1); w.putInt(22050); w.putInt(44100);
                w.putShort((short) 2); w.putShort((short) 16); w.put("data".getBytes()); w.putInt(count * 2);
                double hz = 440 * Math.pow(2, (n - 69) / 12.0);
                for (int i = 0; i < count; i++) {
                    double t = i / 22050.0;
                    w.putShort((short) (14000 * Math.min(1, t * 200) * Math.exp(-4 * t)
                            * (Math.sin(2 * Math.PI * hz * t) + .2 * Math.sin(4 * Math.PI * hz * t))));
                }
                try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) { out.write(w.array()); }
                sounds[n] = pool.load(f.getAbsolutePath(), 1);
            } catch (Exception e) { android.util.Log.e("FretLab", "audio", e); }
        }
    }

    void next() {
        // Las notas pedidas salen solo de posiciones dentro de la zona elegida
        target = upcoming[0] >= 40 ? upcoming[0] : practiceNote();
        for (int i = 0; i < 3; i++) upcoming[i] = upcoming[i + 1] >= 40 ? upcoming[i + 1] : practiceNote();
        upcoming[3] = practiceNote();
        beatStart = SystemClock.uptimeMillis();
        status.setText("Ubica " + targetText() + practiceLabel()
                + "  ·  " + score + "/" + attempts + "  ·  Racha " + streak + "  ·  " + bpm + " BPM");
    }

    void hit(int n) {
        String hz = String.format(Locale.US, "%.2f Hz", 440 * Math.pow(2, (n - 69) / 12.0));
        played.setText("♪ " + name(n) + "  ·  C" + (lastString + 1) + " T" + lastFret + "  ·  " + hz);
        if (sounds[n] != 0) pool.play(sounds[n], .8f, .8f, 1, 0, 1);
        if (mode == M_INTERVALS) {
            root = n % 12;
            keys.setSelection(root);
            status.setText("Raíz " + name(n) + " · el mástil muestra los intervalos desde esta nota");
            refreshOptionsChip();
            return;
        }
        if (mode == M_FIND) { answerInterval(n); return; }
        if (quiz) {
            attempts++;
            if (n == target) { score++; streak++; next(); }
            else { streak = 0; status.setText("Intenta otra vez: " + targetText() + "  ·  " + score + "/" + attempts); }
        } else status.setText(name(n) + "  ·  " + hz);
    }

    // ---------- Práctica «Encontrar»: raíz + intervalo pedido ----------
    void nextInterval() {
        revealing = false;
        qId++;
        int[] choices = LEVELS[level];
        // Con "Todo el mástil" la raíz cae entre los trastes 0 y 12, como antes;
        // con una zona, la raíz y la respuesta tienen que estar dentro de ella.
        int lo = zoneLo(), hi = zoneActive() ? zoneHi() : 12;
        boolean found = false;
        for (int tries = 0; tries < 400 && !found; tries++) {
            boolean anywhere = tries >= 300; // red de seguridad: nunca quedarse sin pregunta
            int s = random.nextInt(6), f = anywhere ? random.nextInt(13) : lo + random.nextInt(hi - lo + 1);
            int iv = choices[random.nextInt(choices.length)];
            int r = OPEN[s] + f;
            if (r + iv > 83) continue; // el destino tiene que existir en el diapasón
            if (!anywhere && !noteInZone(r + iv)) continue;
            qRootString = s; qRootFret = f; qRoot = r; qInterval = iv; qTarget = r + iv;
            found = true;
        }
        lastString = -1; lastFret = -1;
        status.setText("Raíz " + name(qRoot) + " → toca la " + INTERVAL_NAMES[qInterval] + " ↑  ·  "
                + score + "/" + attempts + "  ·  Racha " + streak);
        // Sin micrófono, la app hace sonar la raíz para entrenar el oído
        if (!wantListen && sounds[qRoot] != 0) pool.play(sounds[qRoot], .8f, .8f, 1, 0, 1);
        board.invalidate();
    }

    boolean isAnswer(int n) { return exactOctave ? n == qTarget : n % 12 == qTarget % 12; }

    void answerInterval(int n) {
        if (revealing || qRoot < 0) return;
        attempts++;
        boolean ok = isAnswer(n);
        if (ok) {
            score++; streak++;
            status.setText("✓ ¡Correcto! " + INTERVAL_NAMES[qInterval] + " de " + name(qRoot) + " = " + name(qTarget)
                    + "  ·  " + score + "/" + attempts + "  ·  Racha " + streak);
        } else {
            streak = 0;
            status.setText("✗ Tocaste " + name(n) + " (" + INTERVALS[semis(qRoot, n)] + ") · la " + INTERVAL_NAMES[qInterval]
                    + " es " + name(qTarget) + "  ·  " + score + "/" + attempts);
        }
        // Muestra todas las posiciones correctas y pasa a la siguiente pregunta
        revealing = true;
        board.invalidate();
        final int id = qId;
        clock.postDelayed(() -> { if (mode == M_FIND && qId == id) nextInterval(); }, ok ? 1100 : 2200);
    }

    // ---------- Escucha de la guitarra real ----------
    void toggleListening() {
        if (wantListen) {
            wantListen = false;
            stopListening();
            status.setText("Micrófono apagado");
        } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
        } else {
            wantListen = true;
            startListening();
        }
        refreshMic();
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code != REQ_MIC) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            wantListen = true;
            startListening();
        } else status.setText("Sin permiso de micrófono: no puedo escuchar la guitarra");
        refreshMic();
    }

    void startListening() {
        if (listener != null) return;
        heard = -1; lastAccepted = -1;
        listener = new Listener();
        listener.start();
        if (mode == M_FIND) return; // conserva la pregunta en pantalla
        status.setText(quiz ? "Escuchando… toca " + targetText() : "Escuchando… toca una nota en tu guitarra");
    }

    void stopListening() {
        if (listener != null) { listener.running = false; listener = null; }
        heard = -1; lastAccepted = -1;
        if (board != null) board.invalidate();
        if (tuner != null) tuner.invalidate();
    }

    void refreshMic() {
        if (micChip == null) return;
        styleChip(micChip, wantListen);
        micChip.setText(isPortrait() ? (wantListen ? "🎤 ●" : "🎤") : wantListen ? "🎤 Escuchando" : "🎤 Escuchar");
        tuner.setVisibility(wantListen ? View.VISIBLE : View.GONE);
    }

    /** Llamado en el hilo principal cuando el detector oye una nota estable. */
    void onHeard(int n, float cents, boolean onset, boolean attack) {
        heard = n;
        heardCents = cents;
        tuner.invalidate();
        if (!onset) return;
        board.invalidate();
        String c = (cents >= 0 ? "+" : "") + Math.round(cents) + "¢";
        double hz = 440 * Math.pow(2, (n - 69 + cents / 100.0) / 12.0);
        played.setText("🎤 " + name(n) + "  ·  " + String.format(Locale.US, "%.1f Hz", hz) + "  ·  " + c);
        if (n == lastAccepted && !attack) return; // misma nota aún sonando: no cuenta otra vez
        lastAccepted = n;
        if (mode == M_FIND) answerInterval(n);
        else if (quiz) {
            attempts++;
            boolean ok = exactOctave ? n == target : n % 12 == target % 12;
            if (ok) { score++; streak++; next(); }
            else { streak = 0; status.setText("Escuché " + name(n) + " · busca " + targetText() + "  ·  " + score + "/" + attempts); }
        } else if (mode == M_INTERVALS) status.setText("Escuché " + name(n) + " = " + INTERVALS[semis(root, n)] + " de " + pitch(root) + "  ·  " + c);
        else status.setText("Escuché " + name(n) + "  ·  " + c);
    }

    /** Silencio: la siguiente nota, aunque sea la misma, cuenta como nueva. */
    void onSilence() {
        heard = -1;
        lastAccepted = -1;
        tuner.invalidate();
        board.invalidate();
    }

    class Listener extends Thread {
        volatile boolean running = true;
        static final int SR = 44100, N = 2048;

        @Override public void run() {
            AudioRecord rec;
            try {
                int min = AudioRecord.getMinBufferSize(SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                // VOICE_RECOGNITION desactiva el filtrado de voz del teléfono, que borra los graves de la guitarra
                rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SR, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, Math.max(min, N * 4));
                if (rec.getState() != AudioRecord.STATE_INITIALIZED) { rec.release(); fail(); return; }
                rec.startRecording();
            } catch (Exception e) {
                android.util.Log.e("FretLab", "mic", e);
                fail();
                return;
            }
            short[] buf = new short[N];
            float[] x = new float[N], d = new float[N / 2];
            int candidate = -2, count = 0;
            float prevRms = 0;
            boolean attack = false;
            while (running) {
                int read = 0;
                while (read < N && running) {
                    int r = rec.read(buf, read, N - read);
                    if (r <= 0) { running = false; break; }
                    read += r;
                }
                if (read < N) break;
                double sum = 0;
                for (int i = 0; i < N; i++) { x[i] = buf[i] / 32768f; sum += x[i] * x[i]; }
                float rms = (float) Math.sqrt(sum / N);
                // Un golpe nuevo (volumen que se dispara) reinicia la detección,
                // así la misma nota tocada dos veces seguidas cuenta dos veces.
                if (rms > 0.02f && rms > prevRms * 2.2f) { candidate = -2; count = 0; attack = true; }
                prevRms = rms;
                int note = -1;
                float cents = 0;
                if (rms > 0.01f) {
                    float hz = yin(x, d, SR);
                    if (hz > 60 && hz < 1400) {
                        double m = 69 + 12 * Math.log(hz / 440.0) / Math.log(2);
                        note = (int) Math.round(m);
                        cents = (float) ((m - note) * 100);
                    }
                }
                if (note == candidate) count++;
                else { candidate = note; count = 1; }
                // 3 bloques iguales seguidos (~140 ms) = nota estable
                if (count >= 3) {
                    final int n = note; final float ct = cents; final boolean onset = count == 3;
                    final boolean fresh = onset && attack;
                    if (onset) attack = false;
                    if (n >= 0) runOnUiThread(() -> { if (listener == this) onHeard(n, ct, onset, fresh); });
                    else if (onset) runOnUiThread(() -> { if (listener == this) onSilence(); });
                }
            }
            try { rec.stop(); } catch (Exception ignored) {}
            rec.release();
        }

        void fail() {
            runOnUiThread(() -> {
                if (listener != this) return;
                listener = null;
                wantListen = false;
                refreshMic();
                status.setText("No pude abrir el micrófono");
            });
        }
    }

    /** Detector de tono YIN (de Cheveigné y Kawahara, 2002). Devuelve Hz o -1. */
    static float yin(float[] x, float[] d, int sr) {
        int w = x.length / 2;
        d[0] = 1;
        float run = 0;
        for (int tau = 1; tau < w; tau++) {
            float s = 0;
            for (int i = 0; i < w; i++) { float df = x[i] - x[i + tau]; s += df * df; }
            run += s;
            d[tau] = run == 0 ? 1 : s * tau / run;
        }
        int tau = -1;
        for (int t = Math.max(2, sr / 1400); t < w - 1; t++) {
            if (d[t] < 0.12f) {
                while (t + 1 < w - 1 && d[t + 1] < d[t]) t++;
                tau = t;
                break;
            }
        }
        if (tau < 0) return -1;
        // Corrección de octava: si en el doble del periodo hay un valle mucho más profundo,
        // el detector se quedó con un armónico (una octava arriba) y el periodo real es el largo.
        // Solo se aplica si el primer valle es dudoso (no muy profundo), para no bajar notas agudas limpias.
        for (int k = 0; k < 2; k++) {
            if (d[tau] < 0.05f) break;
            int t2 = tau * 2;
            if (t2 + 3 >= w - 1) break;
            int best = t2;
            for (int t = t2 - 3; t <= t2 + 3; t++) if (d[t] < d[best]) best = t;
            if (d[best] < d[tau] * 0.5f) tau = best; else break;
        }
        float a = d[tau - 1], b = d[tau], c = d[tau + 1], den = a + c - 2 * b;
        float shift = den != 0 ? .5f * (a - c) / den : 0;
        return sr / (tau + shift);
    }

    @Override protected void onPause() {
        super.onPause();
        stopListening();
    }

    @Override protected void onResume() {
        super.onResume();
        if (wantListen && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startListening();
    }

    // ---------- Afinador (aguja de ±50 cents) ----------
    class Tuner extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF rect = new RectF();

        Tuner() { super(MainActivity.this); }

        @Override protected void onDraw(Canvas c) {
            float W = getWidth(), H = getHeight(), mid = W / 2f;
            rect.set(0, 0, W, H);
            p.setStyle(Paint.Style.FILL);
            p.setColor(CHIP);
            c.drawRoundRect(rect, H / 2, H / 2, p);
            p.setColor(BORDER);
            p.setStrokeWidth(dp(1));
            for (int k = -2; k <= 2; k++) {
                float x = mid + k * (W * .4f) / 2, len = k == 0 ? H * .5f : H * .25f;
                c.drawLine(x, H - len, x, H, p);
            }
            if (heard < 0) {
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(H * .45f);
                p.setColor(MUTED);
                c.drawText("en espera", mid, H * .62f, p);
                return;
            }
            float ac = Math.abs(heardCents);
            int col = ac < 10 ? ACCENT : ac < 25 ? GOLD : RED;
            float x = mid + Math.max(-50, Math.min(50, heardCents)) / 50f * W * .4f;
            p.setColor(col);
            p.setStrokeWidth(dp(3));
            c.drawLine(x, H * .15f, x, H * .85f, p);
            c.drawCircle(x, H * .15f, dp(3), p);
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextSize(H * .42f);
            c.drawText(pitch(heard), dp(8), H * .62f, p);
        }
    }

    // ---------- Diapasón ----------
    class Board extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        final int[][] sets = {{}, {0,2,4,5,7,9,11}, {0,2,3,5,7,8,10}, {0,3,5,7,10}, {0,4,7}, {0,3,7}, {}, {}, {}};
        Shader wood;
        final RectF rect = new RectF();
        int dragEdge = 0; // -1 arrastrando el extremo izquierdo, 1 el derecho
        /** En vertical el mástil se dibuja girado 90°: los trastes bajan y las cuerdas van de izquierda
         *  (6ª, Mi grave) a derecha (1ª). Todo se calcula en coordenadas "lógicas" horizontales LW × LH. */
        boolean vert;
        float LW = 1, LH = 1;
        final Matrix toLogical = new Matrix();

        Board() { super(MainActivity.this); }

        @Override protected void onSizeChanged(int W, int H, int ow, int oh) {
            vert = H > W * 1.1f;
            LW = vert ? H : W;
            LH = vert ? W : H;
            // Pantalla (dx, dy) → lógico (x = dy, y = W − dx)
            toLogical.setValues(new float[]{0, 1, 0, -1, 0, W, 0, 0, 1});
            float h = LH / 7f;
            wood = new LinearGradient(0, h, 0, 7 * h,
                    new int[]{0xFF6B4329, 0xFF4A2E1B, 0xFF573621, 0xFF3A2414}, null, Shader.TileMode.CLAMP);
        }

        @Override protected void onDraw(Canvas c) {
            float W = LW, H = LH, w = W / 20f, h = H / 7f, top = h, bot = 7 * h, u = Math.min(w, h);
            if (vert) {
                c.save();
                c.translate(getWidth(), 0);
                c.rotate(90);
            }
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.DEFAULT_BOLD);

            // Números de traste
            p.setTextSize(Math.min(w * .36f, h * .38f));
            for (int f = 0; f < 20; f++) {
                boolean sel = f == lastFret;
                p.setColor(sel ? GOLD : !fretInZone(f) ? 0xFF475569 : zoneActive() ? ACCENT : isMarker(f) ? TEXT : MUTED);
                text(c, "" + f, (f + .5f) * w, h * .62f);
            }

            // Zona de cuerdas al aire (clavijero)
            p.setColor(0xFF182235);
            rect.set(0, top, w, bot);
            c.drawRoundRect(rect, u * .25f, u * .25f, p);

            // Madera del diapasón y veta
            p.setShader(wood);
            c.drawRect(w, top, W, bot, p);
            p.setShader(null);
            p.setStrokeWidth(Math.max(1, u * .02f));
            for (int i = 0; i < 16; i++) {
                float y = top + (i + .5f) * (bot - top) / 16;
                p.setColor(i % 2 == 0 ? 0x12FFFFFF : 0x18000000);
                c.drawLine(w, y + (i % 3) * u * .05f, W, y - (i % 2) * u * .06f, p);
            }
            // Filetes laterales
            p.setColor(0xFFE8DCC4);
            p.setStrokeWidth(u * .05f);
            c.drawLine(w, top, W, top, p);
            c.drawLine(w, bot, W, bot, p);

            // Incrustaciones de nácar
            float r = u * .17f;
            for (int f : MARKERS) {
                float x = (f + .5f) * w;
                if (f == 12) { inlay(c, x, 3 * h, r); inlay(c, x, 5 * h, r); }
                else inlay(c, x, 4 * h, r);
            }

            // Trastes metálicos
            for (int f = 1; f < 19; f++) {
                float x = (f + 1) * w;
                p.setColor(0xFF6B7280);
                p.setStrokeWidth(u * .08f);
                c.drawLine(x, top, x, bot, p);
                p.setColor(0xFFE5E7EB);
                p.setStrokeWidth(u * .03f);
                c.drawLine(x - u * .015f, top, x - u * .015f, bot, p);
            }
            // Cejuela
            p.setColor(0xFFF5F0E1);
            c.drawRect(w - u * .06f, top, w + u * .12f, bot, p);
            p.setColor(0x33000000);
            c.drawRect(w + u * .08f, top, w + u * .12f, bot, p);

            // Cuerdas: agudas de acero, graves entorchadas
            for (int s = 0; s < 6; s++) {
                float y = (s + 1.5f) * h, t = u * (.03f + s * .02f);
                p.setColor(0x55000000);
                p.setStrokeWidth(t);
                c.drawLine(0, y + t * .9f, W, y + t * .9f, p);
                p.setColor(s < 3 ? 0xFFCBD5E1 : 0xFFC9A46A);
                c.drawLine(0, y, W, y, p);
                p.setColor(0x80FFFFFF);
                p.setStrokeWidth(Math.max(1, t * .3f));
                c.drawLine(0, y - t * .2f, W, y - t * .2f, p);
            }

            // Zona activa: oscurece el resto del mástil y enmarca la zona
            if (zoneActive() || editingZone) {
                float zl = zoneLo() * w, zr = (zoneHi() + 1) * w;
                p.setColor(0xB30A0F1C);
                if (zl > 0) c.drawRect(0, top - u * .05f, zl, bot + u * .05f, p);
                if (zr < W) c.drawRect(zr, top - u * .05f, W, bot + u * .05f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(u * (editingZone ? .1f : .07f));
                p.setColor(editingZone ? GOLD : ACCENT);
                rect.set(zl + u * .04f, top - u * .04f, zr - u * .04f, bot + u * .04f);
                c.drawRoundRect(rect, u * .2f, u * .2f, p);
                p.setStyle(Paint.Style.FILL);
            }

            // Notas
            float R = u * .40f;
            boolean findMode = mode == M_FIND && qRoot >= 0;
            boolean intervalLabels = labelIntervals || mode == M_INTERVALS || findMode;
            int base = findMode ? qRoot % 12 : root;
            for (int f = 0; f < 20; f++) for (int s = 0; s < 6; s++) {
                int n = OPEN[s] + f;
                int iv = semis(base, n);
                boolean show = mode == 0 || mode == M_INTERVALS;
                for (int a : sets[mode]) if ((n - root + 12) % 12 == a) show = true;
                boolean selected = s == lastString && f == lastFret;
                boolean fromMic = n == heard; // todas las posiciones de la nota que oye el micrófono
                boolean isQRoot = findMode && s == qRootString && f == qRootFret;
                boolean answer = findMode && revealing && isAnswer(n);
                if (findMode) show = isQRoot || answer;
                if (!fretInZone(f) && !isQRoot) show = false; // fuera de la zona solo se ve lo tocado u oído
                if (!show && !selected && !fromMic) continue;
                float x = (f + .5f) * w, y = (s + 1.5f) * h;
                int col;
                if (selected && findMode && revealing && !answer) col = RED;
                else if (selected) col = GOLD;
                else if (answer) col = GREEN;
                else if (fromMic) col = VIOLET;
                else if (intervalLabels) col = intervalColor(iv);
                else col = n % 12 == root ? ACCENT : NOTE;
                if (selected) { p.setColor(0x55FFD166); c.drawCircle(x, y, R * 1.35f, p); }
                else if (fromMic) { p.setColor(0x558B5CF6); c.drawCircle(x, y, R * 1.35f, p); }
                else if (isQRoot) { p.setColor(0x5514B8A6); c.drawCircle(x, y, R * 1.45f, p); }
                p.setColor(0x66000000);
                c.drawCircle(x, y + R * .12f, R, p);
                p.setShader(new RadialGradient(x - R * .35f, y - R * .35f, R * 1.4f, lighten(col, .35f), col, Shader.TileMode.CLAMP));
                c.drawCircle(x, y, R, p);
                p.setShader(null);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(u * (isQRoot ? .08f : .04f));
                p.setColor(selected ? 0xFFFFF3C4 : isQRoot ? Color.WHITE : 0x59FFFFFF);
                c.drawCircle(x, y, R, p);
                p.setStyle(Paint.Style.FILL);
                String label = isQRoot ? "R" : intervalLabels ? INTERVALS[iv] : pitch(n);
                p.setTextSize(R * (label.length() > 2 ? .62f : .78f));
                p.setColor(isLight(col) ? INK : Color.WHITE);
                text(c, label, x, y + p.getTextSize() / 3);
            }
            if (!editingZone) {
                handle(c, zoneLo() * w, w, h, bot, u, dragEdge == -1);
                handle(c, (zoneHi() + 1) * w, w, h, bot, u, dragEdge == 1);
            }
            if (vert) c.restore();
        }

        /** Texto siempre derecho: con el mástil girado se contrarresta el giro alrededor de su centro. */
        void text(Canvas c, String t, float x, float y) {
            if (!vert) { c.drawText(t, x, y, p); return; }
            float cy = y - p.getTextSize() * .35f;
            c.save();
            c.rotate(-90, x, cy);
            c.drawText(t, x, y, p);
            c.restore();
        }

        /** Agarradera de un extremo de la zona: pastilla arriba (en la fila de trastes) y línea guía. */
        void handle(Canvas c, float x, float w, float h, float bot, float u, boolean active) {
            float W = LW, pw = Math.max(w * .42f, dp(16)), ph = h * .86f;
            float cx = Math.max(pw / 2, Math.min(W - pw / 2, x));
            int col = active ? GOLD : ACCENT;
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(active ? 0x99FFD166 : 0x6614B8A6);
            p.setStrokeWidth(u * (active ? .08f : .05f));
            c.drawLine(cx, h, cx, bot, p);
            p.setColor(0x66000000);
            rect.set(cx - pw / 2, h * .07f + u * .05f, cx + pw / 2, h * .07f + ph + u * .05f);
            c.drawRoundRect(rect, pw / 2, pw / 2, p);
            p.setColor(col);
            rect.set(cx - pw / 2, h * .07f, cx + pw / 2, h * .07f + ph);
            c.drawRoundRect(rect, pw / 2, pw / 2, p);
            // Estrías de agarre
            p.setColor(INK);
            p.setStrokeWidth(Math.max(1, u * .035f));
            for (int k = -1; k <= 1; k++) {
                float gx = cx + k * pw * .2f;
                c.drawLine(gx, h * .07f + ph * .3f, gx, h * .07f + ph * .7f, p);
            }
        }

        void inlay(Canvas c, float x, float y, float r) {
            p.setShader(new RadialGradient(x - r * .3f, y - r * .3f, r * 1.3f, 0xFFFFFFFF, 0xFFD8CFBF, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r, p);
            p.setShader(null);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (!vert) return touch(e);
            MotionEvent t = MotionEvent.obtain(e);
            t.transform(toLogical);
            boolean r = touch(t);
            t.recycle();
            return r;
        }

        boolean touch(MotionEvent e) {
            int a = e.getActionMasked();
            float bw = LW / 20f, bh = LH / 7f, ex = e.getX();
            // Agarraderas: en la fila de números de traste, cerca de cada extremo de la zona
            if (!editingZone && a == MotionEvent.ACTION_DOWN && e.getY() < bh * 1.15f) {
                float dl = Math.abs(ex - zoneLo() * bw), dr = Math.abs(ex - (zoneHi() + 1) * bw);
                if (Math.min(dl, dr) < bw * .9f) {
                    dragEdge = dl <= dr ? -1 : 1;
                    // Con la zona de un solo traste ambos extremos están juntos: decide el lado tocado
                    if (zoneLo() == zoneHi() && dl < bw * .9f && dr < bw * .9f)
                        dragEdge = ex < (zoneLo() + .5f) * bw ? -1 : 1;
                    status.setText("↔ Zona: " + zoneLabel());
                    invalidate();
                    return true;
                }
            }
            if (dragEdge != 0) {
                int b = Math.round(ex / bw); // borde entre trastes más cercano (0..20)
                if (dragEdge < 0) setZoneRange(Math.min(b, zoneHi()), zoneHi());
                else setZoneRange(zoneLo(), Math.max(zoneLo(), b - 1));
                status.setText("↔ Zona: " + zoneLabel());
                if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    dragEdge = 0;
                    zoneChanged();
                }
                invalidate();
                return true;
            }
            if (editingZone) {
                // Marcar zona: dos toques (inicio y fin) o un arrastre de un traste a otro
                int f = Math.max(0, Math.min(19, (int) (e.getX() * 20 / LW)));
                if (a == MotionEvent.ACTION_DOWN) {
                    if (dragFrom < 0) {
                        dragFrom = f;
                        dragMoved = false;
                        setZoneRange(f, f);
                    } else {
                        // Segundo toque: cierra la zona entre ambos trastes
                        setZoneRange(Math.min(dragFrom, f), Math.max(dragFrom, f));
                        finishZoneEdit();
                        return true;
                    }
                } else if (a == MotionEvent.ACTION_MOVE && dragFrom >= 0) {
                    if (f != dragFrom) dragMoved = true;
                    setZoneRange(Math.min(dragFrom, f), Math.max(dragFrom, f));
                } else if (a == MotionEvent.ACTION_UP && dragFrom >= 0 && dragMoved) {
                    setZoneRange(Math.min(dragFrom, f), Math.max(dragFrom, f));
                    finishZoneEdit();
                    return true;
                }
                if (dragFrom >= 0) status.setText(dragMoved ? "✎ Zona: " + zoneLabel()
                        : "✎ Empieza en el traste " + dragFrom + " · ahora toca el traste donde termina");
                invalidate();
                return true;
            }
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) {
                int i = e.getActionIndex();
                int f = (int) (e.getX(i) * 20 / LW), s = (int) (e.getY(i) * 7 / LH) - 1;
                if (s >= 0 && s < 6 && f >= 0 && f < 20) {
                    lastString = s; lastFret = f;
                    hit(OPEN[s] + f);
                    invalidate();
                }
            }
            return true;
        }
    }

    // ---------- Entrenador: cascada y partitura ----------
    class Trainer extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF rect = new RectF();
        final int[] diat = {0,0,1,1,2,3,3,4,4,5,5,6};

        Trainer() { super(MainActivity.this); }

        void label(Canvas c, String t, float x, float y, float size, int color) {
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(color);
            p.setTextSize(size);
            c.drawText(t, x, y, p);
        }

        void panel(Canvas c, float l, float t, float r, float b) {
            rect.set(l, t, r, b);
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(PANEL);
            c.drawRoundRect(rect, dp(12), dp(12), p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1));
            p.setColor(BORDER);
            c.drawRoundRect(rect, dp(12), dp(12), p);
            p.setStyle(Paint.Style.FILL);
        }

        int note(int i) { return i == 0 ? target : upcoming[i - 1]; }

        final Path clef = new Path();

        /** Clave de Sol dibujada con trazos (no depende de la fuente del teléfono), con el 8 de guitarra.
         *  (x, gLine) = centro de la espiral sobre la 2ª línea (Sol4); s = espacio entre líneas. */
        void drawClef(Canvas c, float x, float gLine, float s, int color) {
            clef.reset();
            clef.moveTo(x + .15f * s, gLine - .05f * s);
            clef.cubicTo(x - .30f * s, gLine - .30f * s, x + .10f * s, gLine - .85f * s, x + .50f * s, gLine - .50f * s);
            clef.cubicTo(x + 1.0f * s, gLine - .10f * s, x + .65f * s, gLine + .95f * s, x - .10f * s, gLine + .90f * s);
            clef.cubicTo(x - .95f * s, gLine + .85f * s, x - 1.15f * s, gLine - .30f * s, x - .50f * s, gLine - .95f * s);
            clef.cubicTo(x + .05f * s, gLine - 1.45f * s, x + .65f * s, gLine - 2.05f * s, x + .55f * s, gLine - 2.95f * s);
            clef.cubicTo(x + .50f * s, gLine - 3.65f * s, x - .05f * s, gLine - 3.85f * s, x - .12f * s, gLine - 3.20f * s);
            clef.cubicTo(x - .22f * s, gLine - 2.55f * s, x + .02f * s, gLine - 1.00f * s, x + .25f * s, gLine + 1.65f * s);
            clef.cubicTo(x + .33f * s, gLine + 2.35f * s, x - .25f * s, gLine + 2.65f * s, x - .52f * s, gLine + 2.20f * s);
            p.setShader(null);
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(s * .2f);
            c.drawPath(clef, p);
            p.setStyle(Paint.Style.FILL);
            p.setStrokeCap(Paint.Cap.BUTT);
            c.drawCircle(x - .36f * s, gLine + 2.05f * s, s * .3f, p);
            // 8 debajo: la guitarra suena una octava más grave de lo escrito
            label(c, "8", x + .2f * s, gLine + 3.55f * s, s * 1.05f, color);
        }

        /** Sostenido dibujado: dos barras verticales finas y dos travesaños gruesos inclinados. */
        void drawSharp(Canvas c, float x, float y, float s, int color) {
            p.setShader(null);
            p.setColor(color);
            p.setStyle(Paint.Style.FILL);
            p.setStrokeWidth(Math.max(1, s * .1f));
            c.drawLine(x - .17f * s, y - 1.15f * s, x - .17f * s, y + 1.30f * s, p);
            c.drawLine(x + .17f * s, y - 1.30f * s, x + .17f * s, y + 1.15f * s, p);
            p.setStrokeWidth(s * .2f);
            c.drawLine(x - .42f * s, y - .30f * s, x + .42f * s, y - .52f * s, p);
            c.drawLine(x - .42f * s, y + .52f * s, x + .42f * s, y + .30f * s, p);
        }

        @Override protected void onDraw(Canvas c) {
            float W = getWidth(), H = getHeight(), gap = dp(6);
            float phase = Math.min(1, (SystemClock.uptimeMillis() - beatStart) / (60000f / bpm));
            p.setTypeface(Typeface.DEFAULT_BOLD);
            if (display == 1) cascade(c, W, H, phase);
            else if (display == 2) staff(c, W, H, phase);
            else if (display == 3) {
                c.save();
                if (H > W * .9f) {
                    // Vertical: cascada arriba y partitura abajo
                    float sh = (H - gap) / 2;
                    cascade(c, W, sh, phase);
                    c.translate(0, sh + gap);
                    staff(c, W, sh, phase);
                } else {
                    float sw = W * .45f - gap / 2;
                    cascade(c, sw, H, phase);
                    c.translate(sw + gap, 0);
                    staff(c, W - sw - gap, H, phase);
                }
                c.restore();
            }
        }

        void cascade(Canvas c, float right, float H, float phase) {
            {
                panel(c, 0, 0, right, H);
                c.save();
                c.clipRect(rect);
                float lw = right / 12f, hitY = H * .84f;
                float laneText = Math.min(lw * .38f, Math.max(dp(12), H * .055f));
                for (int i = 0; i < 12; i++) {
                    boolean sharp = i == 1 || i == 3 || i == 6 || i == 8 || i == 10;
                    if (sharp) { p.setColor(0x26000000); c.drawRect(i * lw, 0, (i + 1) * lw, H, p); }
                    if (i > 0) { p.setColor(0x1FFFFFFF); p.setStrokeWidth(dp(1)); c.drawLine(i * lw, 0, i * lw, H, p); }
                    label(c, pitch(i), (i + .5f) * lw, H - laneText * .45f, laneText, i == target % 12 ? ACCENT : MUTED);
                }
                float bh = Math.max(dp(14), Math.min(H * .075f, dp(40)));
                float bw = lw * .45f, noteText = Math.min(bh * 1.05f, bw * .75f);
                p.setColor(0x3314B8A6);
                c.drawRect(0, hitY - bh * .6f, right, hitY + bh * .6f, p);
                p.setColor(ACCENT);
                p.setStrokeWidth(dp(3));
                c.drawLine(0, hitY, right, hitY, p);
                for (int i = 3; i >= 0; i--) {
                    int n = note(i);
                    float x = (n % 12 + .5f) * lw, y = hitY + (phase - i - 1) * H * .23f;
                    int col = i == 0 ? ACCENT : 0xFF3B5B8C;
                    rect.set(x - bw, y - bh, x + bw, y + bh);
                    p.setShader(new LinearGradient(0, y - bh, 0, y + bh, lighten(col, .25f), col, Shader.TileMode.CLAMP));
                    c.drawRoundRect(rect, bh * .45f, bh * .45f, p);
                    p.setShader(null);
                    label(c, name(n), x, y + noteText * .36f, noteText, Color.WHITE);
                }
                c.restore();
            }
        }

        void staff(Canvas c, float W, float H, float phase) {
            {
                float left = 0;
                panel(c, left, 0, W, H);
                c.save();
                c.clipRect(rect);
                // Guitarra: se escribe en clave de Sol con un 8 debajo (suena una octava más grave).
                // Rango escrito: Mi3 (Mi2 real, 3 líneas adicionales abajo) hasta Si6 (5 líneas arriba).
                float space = H / 16.5f, bottom = H * .64f;          // bottom = 1ª línea (Mi4 escrito)
                float midY = bottom - 2 * space;                       // 3ª línea (Si4)
                float startX = left + dp(10) + space * 4.2f, right = W - dp(12), span = (right - startX) / 5f;
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFFCBD5E1);
                p.setStrokeWidth(Math.max(1, space * .09f));
                for (int i = 0; i < 5; i++) c.drawLine(left + dp(10), bottom - i * space, right, bottom - i * space, p);
                drawClef(c, left + dp(10) + space * 1.4f, bottom - space, space, TEXT);
                p.setColor(0x2214B8A6);
                c.drawRect(startX - space * .9f, 0, startX + space * .9f, H, p);
                p.setColor(0x9914B8A6);
                p.setStrokeWidth(dp(1.5f));
                c.drawLine(startX, 0, startX, H, p);
                for (int i = 3; i >= 0; i--) {
                    int sounding = note(i), n = sounding + 12;      // nota escrita = una octava arriba
                    int step = (n / 12 - 1) * 7 + diat[n % 12] - (4 * 7 + 2); // 0 = Mi4 (1ª línea), pasos de media línea
                    float y = bottom - step * space / 2, x = startX + (i + 1 - phase) * span;
                    if (x < startX - span * .6f || x > right + space) continue;
                    int col = i == 0 ? ACCENT : TEXT;
                    // Líneas adicionales: abajo (Do4, La3, Fa3 escritos) y arriba (La5, Do6, Mi6…)
                    p.setColor(0xFFCBD5E1);
                    p.setStrokeWidth(Math.max(1, space * .09f));
                    for (int k = -2; k >= step; k -= 2)
                        c.drawLine(x - space * 1.05f, bottom - k * space / 2, x + space * 1.05f, bottom - k * space / 2, p);
                    for (int k = 10; k <= step; k += 2)
                        c.drawLine(x - space * 1.05f, bottom - k * space / 2, x + space * 1.05f, bottom - k * space / 2, p);
                    // Cabeza de nota (negra, ovalada e inclinada)
                    p.setColor(col);
                    c.save();
                    c.rotate(-20, x, y);
                    rect.set(x - space * .62f, y - space * .43f, x + space * .62f, y + space * .43f);
                    c.drawOval(rect, p);
                    c.restore();
                    // Plica: arriba a la derecha bajo la 3ª línea, abajo a la izquierda desde ella;
                    // con líneas adicionales llega siempre hasta la línea central.
                    p.setStrokeWidth(Math.max(1.5f, space * .11f));
                    if (step < 4) {
                        float sx = x + space * .58f;
                        c.drawLine(sx, y - space * .1f, sx, Math.min(y - space * 3.5f, midY), p);
                    } else {
                        float sx = x - space * .58f;
                        c.drawLine(sx, y + space * .1f, sx, Math.max(y + space * 3.5f, midY), p);
                    }
                    if (n % 12 == 1 || n % 12 == 3 || n % 12 == 6 || n % 12 == 8 || n % 12 == 10)
                        drawSharp(c, x - space * 1.55f, y, space, col);
                    if (!hideNames) label(c, name(sounding), x, H * .965f, Math.min(dp(11), H * .065f), i == 0 ? ACCENT : MUTED);
                }
                c.restore();
            }
        }
    }

    @Override protected void onDestroy() {
        clock.removeCallbacksAndMessages(null);
        stopListening();
        super.onDestroy();
        if (pool != null) pool.release();
    }
}
