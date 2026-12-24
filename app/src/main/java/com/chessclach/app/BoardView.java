package com.chessclach.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

final class BoardView extends View {
    interface Listener {
        void onSquareTapped(int square);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Bitmap[] pieces = new Bitmap[13];
    private final Listener listener;

    Chess position = new Chess();
    boolean flipped;
    int selected = -1;
    int lastFrom = -1, lastTo = -1;
    final List<Integer> targets = new ArrayList<>();

    BoardView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        int[] ids = {
                R.drawable.bk, R.drawable.bq, R.drawable.br, R.drawable.bb, R.drawable.bn, R.drawable.bp, 0,
                R.drawable.wp, R.drawable.wn, R.drawable.wb, R.drawable.wr, R.drawable.wq, R.drawable.wk};
        for (int i = 0; i < ids.length; i++) {
            if (ids[i] != 0) pieces[i] = BitmapFactory.decodeResource(getResources(), ids[i]);
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(w, w);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float s = getWidth() / 8f;
        int check = position.inCheck() ? position.kingSquare() : -1;
        for (int sq = 0; sq < 64; sq++) {
            int file = sq % 8, rank = sq / 8;
            float x = (flipped ? 7 - file : file) * s;
            float y = (flipped ? rank : 7 - rank) * s;
            paint.setColor((file + rank) % 2 == 0 ? 0xFFB58863 : 0xFFF0D9B5);
            canvas.drawRect(x, y, x + s, y + s, paint);
            if (sq == lastFrom || sq == lastTo) fill(canvas, x, y, s, 0x809BC700);
            if (sq == selected) fill(canvas, x, y, s, 0x9014551E);
            if (sq == check) fill(canvas, x, y, s, 0xB0E02020);
            int piece = position.board[sq];
            if (piece != 0) {
                paint.setColor(0xFF000000);
                canvas.drawBitmap(pieces[piece + 6], null, new RectF(x, y, x + s, y + s), paint);
            }
            if (targets.contains(sq)) {
                paint.setColor(0x7014551E);
                canvas.drawCircle(x + s / 2, y + s / 2, piece == 0 ? s / 7 : s / 3, paint);
            }
        }
    }

    private void fill(Canvas canvas, float x, float y, float s, int color) {
        paint.setColor(color);
        canvas.drawRect(x, y, x + s, y + s, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) return true;
        if (event.getAction() != MotionEvent.ACTION_UP) return false;
        float s = getWidth() / 8f;
        int col = (int) (event.getX() / s), row = (int) (event.getY() / s);
        if (event.getX() >= 0 && event.getY() >= 0 && col < 8 && row < 8) {
            int file = flipped ? 7 - col : col;
            int rank = flipped ? row : 7 - row;
            listener.onSquareTapped(rank * 8 + file);
        }
        return true;
    }
}
