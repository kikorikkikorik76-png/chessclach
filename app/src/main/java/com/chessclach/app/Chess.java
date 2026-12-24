package com.chessclach.app;

import java.util.ArrayList;
import java.util.List;

/** Chess rules. Square 0 = a1, 63 = h8. White pieces are positive, black negative. */
public final class Chess {
    public static final int P = 1, N = 2, B = 3, R = 4, Q = 5, K = 6;
    public static final String START = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

    public static final class Move {
        public final int from, to, promo;

        Move(int from, int to, int promo) {
            this.from = from;
            this.to = to;
            this.promo = promo;
        }

        public String uci() {
            String s = name(from) + name(to);
            return promo == 0 ? s : s + "  nbrq".charAt(promo);
        }

        private static String name(int sq) {
            return "" + (char) ('a' + sq % 8) + (char) ('1' + sq / 8);
        }
    }

    public final int[] board = new int[64];
    public boolean white = true;
    private int castling; // 1=K 2=Q 4=k 8=q
    private int ep = -1;
    private int halfmove;

    private static final int[][] KNIGHT = {{1, 2}, {2, 1}, {2, -1}, {1, -2}, {-1, -2}, {-2, -1}, {-2, 1}, {-1, 2}};
    private static final int[][] DIAG = {{1, 1}, {1, -1}, {-1, -1}, {-1, 1}};
    private static final int[][] LINE = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

    public Chess() {
        this(START);
    }

    public Chess(String fen) {
        String[] f = fen.split(" ");
        int rank = 7, file = 0;
        for (char c : f[0].toCharArray()) {
            if (c == '/') {
                rank--;
                file = 0;
            } else if (Character.isDigit(c)) {
                file += c - '0';
            } else {
                int piece = "pnbrqk".indexOf(Character.toLowerCase(c)) + 1;
                board[rank * 8 + file++] = Character.isUpperCase(c) ? piece : -piece;
            }
        }
        white = f[1].equals("w");
        if (f[2].contains("K")) castling |= 1;
        if (f[2].contains("Q")) castling |= 2;
        if (f[2].contains("k")) castling |= 4;
        if (f[2].contains("q")) castling |= 8;
        if (!f[3].equals("-")) ep = (f[3].charAt(1) - '1') * 8 + f[3].charAt(0) - 'a';
        if (f.length > 4) halfmove = Integer.parseInt(f[4]);
    }

    private Chess(Chess o) {
        System.arraycopy(o.board, 0, board, 0, 64);
        white = o.white;
        castling = o.castling;
        ep = o.ep;
        halfmove = o.halfmove;
    }

    /** Returns the position after a legal move; this position is left unchanged. */
    public Chess play(Move m) {
        Chess c = new Chess(this);
        int piece = c.board[m.from];
        int type = Math.abs(piece);
        boolean capture = c.board[m.to] != 0;
        if (type == P && m.to == ep) {
            c.board[m.to + (white ? -8 : 8)] = 0;
            capture = true;
        }
        c.board[m.to] = m.promo == 0 ? piece : (white ? m.promo : -m.promo);
        c.board[m.from] = 0;
        if (type == K && Math.abs(m.to - m.from) == 2) {
            boolean shortSide = m.to > m.from;
            int rookFrom = shortSide ? m.from + 3 : m.from - 4;
            int rookTo = shortSide ? m.from + 1 : m.from - 1;
            c.board[rookTo] = c.board[rookFrom];
            c.board[rookFrom] = 0;
        }
        for (int sq : new int[]{m.from, m.to}) {
            if (sq == 4) c.castling &= ~3;
            if (sq == 60) c.castling &= ~12;
            if (sq == 7) c.castling &= ~1;
            if (sq == 0) c.castling &= ~2;
            if (sq == 63) c.castling &= ~4;
            if (sq == 56) c.castling &= ~8;
        }
        c.ep = type == P && Math.abs(m.to - m.from) == 16 ? (m.from + m.to) / 2 : -1;
        c.halfmove = type == P || capture ? 0 : halfmove + 1;
        c.white = !white;
        return c;
    }

    public List<Move> legalMoves() {
        List<Move> legal = new ArrayList<>();
        for (Move m : pseudoMoves()) {
            Chess after = play(m);
            if (!after.attacked(after.king(white), !white)) legal.add(m);
        }
        return legal;
    }

    public boolean inCheck() {
        return attacked(king(white), !white);
    }

    public int kingSquare() {
        return king(white);
    }

    private int king(boolean side) {
        int k = side ? K : -K;
        for (int i = 0; i < 64; i++) if (board[i] == k) return i;
        return -1;
    }

    private static int step(int sq, int df, int dr) {
        int f = sq % 8 + df, r = sq / 8 + dr;
        return f < 0 || f > 7 || r < 0 || r > 7 ? -1 : r * 8 + f;
    }

    private boolean attacked(int sq, boolean byWhite) {
        int s = byWhite ? 1 : -1;
        for (int df : new int[]{-1, 1}) {
            int from = step(sq, df, -s);
            if (from >= 0 && board[from] == s * P) return true;
        }
        for (int[] d : KNIGHT) {
            int from = step(sq, d[0], d[1]);
            if (from >= 0 && board[from] == s * N) return true;
        }
        return slides(sq, DIAG, s * B, s * Q, s * K) || slides(sq, LINE, s * R, s * Q, s * K);
    }

    private boolean slides(int sq, int[][] dirs, int a, int b, int king) {
        for (int[] d : dirs) {
            int t = step(sq, d[0], d[1]);
            if (t >= 0 && board[t] == king) return true;
            while (t >= 0 && board[t] == 0) t = step(t, d[0], d[1]);
            if (t >= 0 && (board[t] == a || board[t] == b)) return true;
        }
        return false;
    }

    private List<Move> pseudoMoves() {
        List<Move> out = new ArrayList<>(48);
        int s = white ? 1 : -1;
        for (int from = 0; from < 64; from++) {
            if (board[from] * s <= 0) continue;
            switch (Math.abs(board[from])) {
                case P:
                    pawn(out, from, s);
                    break;
                case N:
                    jumps(out, from, KNIGHT, s);
                    break;
                case B:
                    rays(out, from, DIAG, s);
                    break;
                case R:
                    rays(out, from, LINE, s);
                    break;
                case Q:
                    rays(out, from, DIAG, s);
                    rays(out, from, LINE, s);
                    break;
                default:
                    jumps(out, from, DIAG, s);
                    jumps(out, from, LINE, s);
                    castles(out, from, s);
            }
        }
        return out;
    }

    private void pawn(List<Move> out, int from, int s) {
        int one = step(from, 0, s);
        if (one >= 0 && board[one] == 0) {
            addPawn(out, from, one);
            if (from / 8 == (white ? 1 : 6)) {
                int two = step(from, 0, 2 * s);
                if (board[two] == 0) out.add(new Move(from, two, 0));
            }
        }
        for (int df : new int[]{-1, 1}) {
            int to = step(from, df, s);
            if (to >= 0 && (board[to] * s < 0 || to == ep)) addPawn(out, from, to);
        }
    }

    private void addPawn(List<Move> out, int from, int to) {
        if (to / 8 == 0 || to / 8 == 7) {
            for (int promo = Q; promo >= N; promo--) out.add(new Move(from, to, promo));
        } else {
            out.add(new Move(from, to, 0));
        }
    }

    private void jumps(List<Move> out, int from, int[][] dirs, int s) {
        for (int[] d : dirs) {
            int to = step(from, d[0], d[1]);
            if (to >= 0 && board[to] * s <= 0) out.add(new Move(from, to, 0));
        }
    }

    private void rays(List<Move> out, int from, int[][] dirs, int s) {
        for (int[] d : dirs) {
            int to = step(from, d[0], d[1]);
            while (to >= 0 && board[to] * s <= 0) {
                out.add(new Move(from, to, 0));
                if (board[to] != 0) break;
                to = step(to, d[0], d[1]);
            }
        }
    }

    private void castles(List<Move> out, int from, int s) {
        if (from != (white ? 4 : 60) || attacked(from, !white)) return;
        if ((castling & (white ? 1 : 4)) != 0 && board[from + 3] == s * R
                && board[from + 1] == 0 && board[from + 2] == 0 && !attacked(from + 1, !white)) {
            out.add(new Move(from, from + 2, 0));
        }
        if ((castling & (white ? 2 : 8)) != 0 && board[from - 4] == s * R
                && board[from - 1] == 0 && board[from - 2] == 0 && board[from - 3] == 0 && !attacked(from - 1, !white)) {
            out.add(new Move(from, from - 2, 0));
        }
    }

    public boolean fiftyMoves() {
        return halfmove >= 100;
    }

    /** K vs K, or K + one minor piece vs K. */
    public boolean insufficientMaterial() {
        int minors = 0;
        for (int p : board) {
            int t = Math.abs(p);
            if (t == P || t == R || t == Q) return false;
            if (t == N || t == B) minors++;
        }
        return minors <= 1;
    }

    /** Identifies a position for the threefold repetition rule. */
    public String key() {
        StringBuilder sb = new StringBuilder(72);
        for (int p : board) sb.append((char) ('g' + p));
        int realEp = -1;
        if (ep >= 0) {
            for (Move m : legalMoves()) if (m.to == ep && Math.abs(board[m.from]) == P) realEp = ep;
        }
        return sb.append(white).append(castling).append(',').append(realEp).toString();
    }
}
