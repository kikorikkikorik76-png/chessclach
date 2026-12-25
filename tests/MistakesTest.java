import com.chessclach.app.Mistakes;

import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

public class MistakesTest {
    static void expect(String want, String got) {
        if (want == null ? got != null : !want.equals(got)) throw new AssertionError(want + " != " + got);
    }

    public static void main(String[] args) {
        Map<Integer, Mistakes.Candidate> found = new TreeMap<>();
        Mistakes.read("info depth 9 multipv 1 score cp 40 nodes 5 pv e2e4 e7e5", found);
        expect(null, Mistakes.pick(found, "e2e4", new Random(1)));
        Mistakes.read("info depth 9 multipv 2 score cp 30 pv d2d4", found);
        Mistakes.read("info depth 9 multipv 3 score cp -100 pv g2g4", found);
        Mistakes.read("info depth 9 multipv 4 score mate -3 pv f2f3", found);
        Mistakes.read("info depth 10 multipv 3 score cp 999 lowerbound pv a2a3", found);
        for (int seed = 0; seed < 20; seed++) expect("g2g4", Mistakes.pick(found, "e2e4", new Random(seed)));
        System.out.println("OK   mistakes");
    }
}
