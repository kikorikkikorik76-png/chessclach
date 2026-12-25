package com.chessclach.app;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.ArrayList;

/** Picks a deliberately weaker move out of the engine's candidate list. */
public final class Mistakes {
    /** A mistake worth roughly 0.7 to 3 pawns: noticeable, but not throwing the game away at once. */
    private static final int MIN_LOSS = 70, MAX_LOSS = 300;

    /** Remembers the move and score of one "info ... multipv N ..." line, keyed by N. */
    public static void read(String line, Map<Integer, Candidate> found) {
        if (!line.startsWith("info ") || line.contains("bound")) return;
        String[] t = line.split(" ");
        int index = 0;
        Integer score = null;
        String move = null;
        for (int i = 0; i < t.length - 1; i++) {
            if (t[i].equals("multipv")) {
                index = Integer.parseInt(t[i + 1]);
            } else if (t[i].equals("score") && i + 2 < t.length) {
                int value = Integer.parseInt(t[i + 2]);
                score = t[i + 1].equals("cp") ? value : (value > 0 ? 100000 - value : -100000 - value);
            } else if (t[i].equals("pv")) {
                move = t[i + 1];
                break;
            }
        }
        if (index > 0 && score != null && move != null) found.put(index, new Candidate(move, score));
    }

    public static final class Candidate {
        final String move;
        final int score;

        Candidate(String move, int score) {
            this.move = move;
            this.score = score;
        }
    }

    /** Returns a move other than the best one, or null if there is none. */
    public static String pick(Map<Integer, Candidate> found, String best, Random random) {
        Candidate top = found.get(1);
        if (top == null) return null;
        List<String> good = new ArrayList<>();
        String closest = null;
        int closestGap = Integer.MAX_VALUE;
        for (Candidate c : found.values()) {
            if (c.move.equals(best) || c.move.equals(top.move)) continue;
            int loss = top.score - c.score;
            int gap = loss < MIN_LOSS ? MIN_LOSS - loss : Math.max(0, loss - MAX_LOSS);
            if (gap == 0) good.add(c.move);
            if (gap < closestGap) {
                closestGap = gap;
                closest = c.move;
            }
        }
        return good.isEmpty() ? closest : good.get(random.nextInt(good.size()));
    }
}
