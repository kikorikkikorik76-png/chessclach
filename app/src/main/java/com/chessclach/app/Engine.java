package com.chessclach.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Talks to the bundled Stockfish process over UCI. */
final class Engine {
    static final int MAX_LIMITED_ELO = 3190;

    interface Callback {
        /** move is null when the engine failed. */
        void onMove(String move);
    }

    private final String path;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private volatile Process process;
    private BufferedReader in;
    private OutputStream out;

    Engine(Context context) {
        path = new File(context.getApplicationInfo().nativeLibraryDir, "libstockfish.so").getAbsolutePath();
    }

    /** accuracy is the percentage of moves on which the bot does not make a deliberate mistake. */
    void search(String moves, int elo, int accuracy, Callback callback) {
        worker.execute(() -> {
            String best = null;
            try {
                best = random.nextInt(100) < accuracy ? think(moves, elo) : blunder(moves, elo);
            } catch (IOException e) {
                destroy();
            }
            String result = best;
            main.post(() -> callback.onMove(result));
        });
    }

    private String think(String moves, int elo) throws IOException {
        if (process == null) start();
        boolean limited = elo >= 1320 && elo <= MAX_LIMITED_ELO;
        send("setoption name UCI_LimitStrength value " + limited);
        if (limited) send("setoption name UCI_Elo value " + elo);
        send("setoption name Skill Level value " + (elo < 1320 ? 0 : 20));
        send("isready");
        waitFor("readyok");
        send("position startpos" + (moves.isEmpty() ? "" : " moves " + moves));
        if (elo < 1320) {
            // Below Stockfish's own minimum: weakest skill and a very shallow search.
            send("go depth " + Math.max(1, elo / 260));
        } else if (elo <= MAX_LIMITED_ELO) {
            send("go movetime 600");
        } else {
            // Full strength; a higher number gives more thinking time, up to 2 seconds.
            send("go movetime " + Math.min(2000, 300 + (elo - MAX_LIMITED_ELO) / 4));
        }
        return waitFor("bestmove").split(" ")[1];
    }

    /** Looks at the ten best moves and plays one of the weaker ones. */
    private String blunder(String moves, int elo) throws IOException {
        if (process == null) start();
        send("setoption name UCI_LimitStrength value false");
        send("setoption name Skill Level value 20");
        send("setoption name MultiPV value 10");
        send("isready");
        waitFor("readyok");
        send("position startpos" + (moves.isEmpty() ? "" : " moves " + moves));
        send("go movetime 700");
        Map<Integer, Mistakes.Candidate> found = new TreeMap<>();
        String line;
        while ((line = in.readLine()) != null && !line.startsWith("bestmove")) Mistakes.read(line, found);
        if (line == null) throw new IOException("engine stopped");
        send("setoption name MultiPV value 1");
        String best = line.split(" ")[1];
        String weaker = Mistakes.pick(found, best, random);
        // Only one legal move: there is no way to go wrong.
        return weaker == null ? best : weaker;
    }

    private void start() throws IOException {
        process = new ProcessBuilder(path).redirectErrorStream(true).start();
        in = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        out = process.getOutputStream();
        send("uci");
        waitFor("uciok");
        int threads = Math.max(1, Math.min(2, Runtime.getRuntime().availableProcessors() - 1));
        send("setoption name Threads value " + threads);
        send("setoption name Hash value 32");
    }

    private void send(String line) throws IOException {
        out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private String waitFor(String prefix) throws IOException {
        String line;
        while ((line = in.readLine()) != null) {
            if (line.startsWith(prefix)) return line;
        }
        throw new IOException("engine stopped");
    }

    private void destroy() {
        Process p = process;
        process = null;
        if (p != null) p.destroy();
    }

    void close() {
        worker.shutdownNow();
        destroy();
    }
}
