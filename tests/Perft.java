import com.chessclach.app.Chess;

/** Counts move tree leaves and compares them with the published reference values. */
public class Perft {
    static long perft(Chess c, int depth) {
        if (depth == 0) return 1;
        long n = 0;
        for (Chess.Move m : c.legalMoves()) n += perft(c.play(m), depth - 1);
        return n;
    }

    static boolean check(String fen, int depth, long expected) {
        long got = perft(new Chess(fen), depth);
        System.out.println((got == expected ? "OK   " : "FAIL ") + got + " / " + expected + "  " + fen);
        return got == expected;
    }

    public static void main(String[] args) {
        boolean ok = check(Chess.START, 4, 197281)
                & check("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1", 3, 97862)
                & check("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1", 5, 674624)
                & check("r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1", 4, 422333)
                & check("rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8", 3, 62379);
        if (!ok) System.exit(1);
    }
}
