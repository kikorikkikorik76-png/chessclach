package com.chessclach.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Everything inside the floating window below the handle bar: board, setup and game controls. */
final class GamePanel extends LinearLayout {
    interface Host {
        /** The window must be focusable only while the Elo field needs the keyboard. */
        void setKeyboardEnabled(boolean enabled);
    }

    private static final int DEFAULT_ELO = 6000;
    private static final int ACTIVE = 0xFF5E8C31, IDLE = 0xFF45423E;

    private final Host host;
    private final Engine engine;
    private final SharedPreferences prefs;
    private final TextView status;
    private final BoardView board;
    private final LinearLayout setup, controls, promotion;
    private final TextView[] colorButtons = new TextView[3];
    private EditText eloInput, accuracyInput;

    private final List<Chess> positions = new ArrayList<>();
    private final List<Chess.Move> moves = new ArrayList<>();
    private boolean playing, over, thinking;
    private boolean userWhite = true;
    private int colorChoice; // 0 white, 1 black, 2 random
    private boolean turned; // view rotated to the opponent's side
    private int elo = DEFAULT_ELO;
    private int accuracy = 100;
    private int generation;
    private int promoFrom = -1, promoTo = -1;

    GamePanel(Context context, Host host) {
        super(context);
        this.host = host;
        engine = new Engine(context);
        prefs = context.getSharedPreferences("chess", Context.MODE_PRIVATE);
        setOrientation(VERTICAL);

        status = new TextView(context);
        status.setTextColor(0xFFFFFFFF);
        status.setTextSize(13);
        status.setGravity(Gravity.CENTER);
        status.setSingleLine(true);
        addView(status, new LayoutParams(LayoutParams.MATCH_PARENT, dp(24)));

        board = new BoardView(context, this::onSquare);
        addView(board, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        setup = buildSetup();
        controls = row();
        controls.addView(button("⇅ Доска", IDLE, v -> flip()), cell(1));
        controls.addView(button("↶ Назад", IDLE, v -> undo()), cell(1));
        controls.addView(button("✚ Новая", IDLE, v -> showSetup()), cell(1));
        promotion = row();
        String[] names = {"Ферзь", "Ладья", "Слон", "Конь"};
        int[] types = {Chess.Q, Chess.R, Chess.B, Chess.N};
        for (int i = 0; i < 4; i++) {
            int type = types[i];
            promotion.addView(button(names[i], ACTIVE, v -> promote(type)), cell(1));
        }
        addView(setup);
        addView(controls);
        addView(promotion);
        showSetup();
    }

    private LinearLayout buildSetup() {
        LinearLayout box = new LinearLayout(getContext());
        box.setOrientation(VERTICAL);

        LinearLayout colors = row();
        String[] names = {"Белые", "Чёрные", "Случайно"};
        for (int i = 0; i < 3; i++) {
            int choice = i;
            colorButtons[i] = button(names[i], IDLE, v -> chooseColor(choice));
            colors.addView(colorButtons[i], cell(1));
        }
        colors.addView(button("⇅", IDLE, v -> flip()), cell(0.5f));
        box.addView(colors);

        LinearLayout bottom = row();
        bottom.addView(label("ELO"), cell(0.6f));
        eloInput = numberField(prefs.getInt("elo", DEFAULT_ELO), 5);
        bottom.addView(eloInput, cell(1.1f));
        bottom.addView(label("Точн.%"), cell(0.9f));
        accuracyInput = numberField(prefs.getInt("accuracy", 100), 3);
        bottom.addView(accuracyInput, cell(0.8f));
        bottom.addView(button("Играть", ACTIVE, v -> startGame()), cell(1.2f));
        box.addView(bottom);
        return box;
    }

    private TextView label(String text) {
        TextView label = new TextView(getContext());
        label.setText(text);
        label.setTextSize(12);
        label.setSingleLine(true);
        label.setTextColor(0xFFFFFFFF);
        label.setGravity(Gravity.CENTER);
        return label;
    }

    private EditText numberField(int value, int maxLength) {
        EditText field = new EditText(getContext());
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(maxLength)});
        field.setText(String.valueOf(value));
        field.setTextColor(0xFFFFFFFF);
        field.setTextSize(14);
        field.setGravity(Gravity.CENTER);
        field.setPadding(dp(2), 0, dp(2), dp(4));
        field.setSelectAllOnFocus(true);
        field.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_UP) openKeyboard(field);
            return false;
        });
        field.setOnEditorActionListener((v, action, event) -> {
            closeKeyboard();
            return true;
        });
        return field;
    }

    private static int number(EditText field, int fallback, int min, int max) {
        String text = field.getText().toString();
        int value = text.isEmpty() ? fallback : Integer.parseInt(text);
        value = Math.max(min, Math.min(max, value));
        field.setText(String.valueOf(value));
        return value;
    }

    private void openKeyboard(EditText field) {
        host.setKeyboardEnabled(true);
        field.postDelayed(() -> {
            field.requestFocus();
            InputMethodManager imm = getContext().getSystemService(InputMethodManager.class);
            imm.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
        }, 150);
    }

    void closeKeyboard() {
        InputMethodManager imm = getContext().getSystemService(InputMethodManager.class);
        imm.hideSoftInputFromWindow(eloInput.getWindowToken(), 0);
        eloInput.clearFocus();
        accuracyInput.clearFocus();
        host.setKeyboardEnabled(false);
    }

    private void chooseColor(int choice) {
        colorChoice = choice;
        for (int i = 0; i < 3; i++) paint(colorButtons[i], i == choice ? ACTIVE : IDLE);
        // Preview from the chosen side.
        board.flipped = (choice == 1) ^ turned;
        board.invalidate();
    }

    private void showSetup() {
        generation++;
        playing = false;
        thinking = false;
        reset();
        chooseColor(colorChoice);
        status.setText("Выбери цвет, силу и точность");
        setup.setVisibility(VISIBLE);
        controls.setVisibility(GONE);
        promotion.setVisibility(GONE);
    }

    private void reset() {
        positions.clear();
        moves.clear();
        positions.add(new Chess());
        over = false;
        promoFrom = -1;
        refresh();
    }

    private void startGame() {
        elo = number(eloInput, DEFAULT_ELO, 100, 99999);
        accuracy = number(accuracyInput, 100, 0, 100);
        prefs.edit().putInt("elo", elo).putInt("accuracy", accuracy).apply();
        closeKeyboard();

        generation++;
        reset();
        userWhite = colorChoice == 0 || (colorChoice == 2 && Math.random() < 0.5);
        board.flipped = !userWhite ^ turned;
        playing = true;
        setup.setVisibility(GONE);
        controls.setVisibility(VISIBLE);
        next();
    }

    /** Only changes the point of view; the user keeps their own pieces. */
    private void flip() {
        turned = !turned;
        board.flipped = !board.flipped;
        board.invalidate();
    }

    private Chess current() {
        return positions.get(positions.size() - 1);
    }

    private void refresh() {
        board.position = current();
        board.selected = -1;
        board.targets.clear();
        Chess.Move last = moves.isEmpty() ? null : moves.get(moves.size() - 1);
        board.lastFrom = last == null ? -1 : last.from;
        board.lastTo = last == null ? -1 : last.to;
        board.invalidate();
    }

    private void onSquare(int sq) {
        Chess pos = current();
        if (!playing || over || thinking || promoFrom >= 0 || pos.white != userWhite) return;
        if (board.targets.contains(sq)) {
            for (Chess.Move m : pos.legalMoves()) {
                if (m.from != board.selected || m.to != sq) continue;
                if (m.promo != 0) {
                    promoFrom = m.from;
                    promoTo = m.to;
                    controls.setVisibility(GONE);
                    promotion.setVisibility(VISIBLE);
                    status.setText("В кого превратить пешку?");
                } else {
                    make(m);
                }
                return;
            }
        }
        board.selected = -1;
        board.targets.clear();
        for (Chess.Move m : pos.legalMoves()) {
            if (m.from == sq) {
                board.selected = sq;
                board.targets.add(m.to);
            }
        }
        board.invalidate();
    }

    private void promote(int type) {
        for (Chess.Move m : current().legalMoves()) {
            if (m.from == promoFrom && m.to == promoTo && m.promo == type) {
                promoFrom = -1;
                promotion.setVisibility(GONE);
                controls.setVisibility(VISIBLE);
                make(m);
                return;
            }
        }
    }

    private void make(Chess.Move m) {
        positions.add(current().play(m));
        moves.add(m);
        refresh();
        next();
    }

    /** Takes back moves until it is the user's turn again, one move of theirs at least. */
    private void undo() {
        int target = positions.size() - 2;
        while (target >= 0 && positions.get(target).white != userWhite) target--;
        if (target < 0) return;
        generation++;
        thinking = false;
        over = false;
        while (positions.size() > target + 1) {
            positions.remove(positions.size() - 1);
            moves.remove(moves.size() - 1);
        }
        refresh();
        next();
    }

    private String result() {
        Chess pos = current();
        if (pos.legalMoves().isEmpty()) {
            if (!pos.inCheck()) return "Пат — ничья";
            return pos.white == userWhite ? "Мат! Бот выиграл" : "Мат! Ты выиграл!";
        }
        if (pos.fiftyMoves()) return "Ничья: правило 50 ходов";
        if (pos.insufficientMaterial()) return "Ничья: мало фигур для мата";
        String key = pos.key();
        int seen = 0;
        for (Chess p : positions) if (p.key().equals(key)) seen++;
        return seen >= 3 ? "Ничья: троекратное повторение" : null;
    }

    private void next() {
        String result = result();
        if (result != null) {
            over = true;
            status.setText(result);
            return;
        }
        String side = userWhite ? "белые" : "чёрные";
        String bot = elo + (accuracy < 100 ? " · " + accuracy + "%" : "");
        if (current().white == userWhite) {
            status.setText("Твой ход: " + side + " · " + bot);
            return;
        }
        thinking = true;
        status.setText("Бот " + bot + " думает…");
        StringBuilder line = new StringBuilder();
        for (Chess.Move m : moves) line.append(line.length() == 0 ? "" : " ").append(m.uci());
        int wanted = generation;
        engine.search(line.toString(), elo, accuracy, best -> {
            if (wanted != generation) return;
            thinking = false;
            for (Chess.Move m : current().legalMoves()) {
                if (m.uci().equals(best)) {
                    make(m);
                    return;
                }
            }
            over = true;
            status.setText("Движок не запустился. ↶ Назад — повторить");
        });
    }

    void destroy() {
        generation++;
        engine.close();
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(getContext());
        row.setPadding(0, dp(2), 0, dp(2));
        return row;
    }

    private LayoutParams cell(float weight) {
        LayoutParams lp = new LayoutParams(0, dp(36), weight);
        lp.setMargins(dp(2), 0, dp(2), 0);
        return lp;
    }

    private TextView button(String text, int color, View.OnClickListener click) {
        TextView b = new TextView(getContext());
        b.setText(text);
        b.setTextColor(0xFFFFFFFF);
        b.setTextSize(13);
        b.setSingleLine(true);
        b.setGravity(Gravity.CENTER);
        paint(b, color);
        b.setOnClickListener(click);
        return b;
    }

    private void paint(TextView b, int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(6));
        b.setBackground(bg);
    }
}
