package com.ev.octave;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Line icons drawn in code on a 24-unit grid. */
public class Ic extends Drawable {
    public static final int BACK = 1, PLUS = 2, SEARCH = 3, TOC = 4, BOOKMARK = 5, BOOKMARK_ON = 6, TEXT = 7,
            CLOSE = 8, MOON = 9, MORE = 10, TRASH = 11, CHECK = 12, SORT = 13, BOOK = 14, NOTE = 15, PDF = 16, UNDO = 17, FOLDER = 18, GEAR = 19, REFRESH = 20, EYE = 21, CHEVRON = 22, EDIT = 23, LAYERS = 24, STAR = 25, STAR_ON = 26, UP = 27, DOWN = 28, EYE_OFF = 29, SEARCH_DOC = 30, HIGHLIGHT = 31, SUN = 32, ROTATE = 33, CROP = 34, BACKUP = 35, LIST = 36, SPARK = 37, MINUS = 38, COPY = 39,
            HOME = 40, DISC = 41, SONGS = 42, SLIDERS = 43, PLAY = 44, PAUSE = 45, NEXT = 46, PREVIOUS = 47, SHUFFLE = 48, REPEAT = 49, REPEAT_ONE = 50, HEART = 51, CLOCK = 52, MUSIC = 53, PERSON = 54, BARS = 55, TUNE = 56, MIC = 57, OVER_EAR = 58, EARBUDS = 59, WAVES = 60, NONE = 61, AROUND = 62, EAR = 63, IMAGE = 64, GRIP = 65, STEPS = 70;

    final int type;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path path = new Path();

    public Ic(int type, int color) {
        this.type = type;
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setColor(int c) { p.setColor(c); invalidateSelf(); }

    private void lines(float... at) {
        path.moveTo(at[0], at[1]);
        for (int i = 2; i < at.length; i += 2) path.lineTo(at[i], at[i + 1]);
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        float s = Math.min(b.width(), b.height()) / 24f;
        c.save();
        c.translate(b.left + (b.width() - 24 * s) / 2, b.top + (b.height() - 24 * s) / 2);
        c.scale(s, s);
        p.setStrokeWidth(2.1f * 24f / 22f);   // Duskfall: 2.1 at 22dp
        p.setStyle(Paint.Style.STROKE);
        path.reset();
        switch (type) {
            case BACK: path.moveTo(15, 5); path.lineTo(8, 12); path.lineTo(15, 19); break;
            case PLUS: path.moveTo(12, 5); path.lineTo(12, 19); path.moveTo(5, 12); path.lineTo(19, 12); break;
            case SEARCH: c.drawCircle(10.5f, 10.5f, 6, p); path.moveTo(15, 15); path.lineTo(20, 20); break;
            case TOC:
                for (int i = 0; i < 3; i++) { float y = 7 + i * 5; c.drawCircle(5, y, .6f, p); path.moveTo(9, y); path.lineTo(20, y); }
                break;
            case BOOKMARK_ON:
                p.setStyle(Paint.Style.FILL_AND_STROKE);
            case BOOKMARK:
                path.moveTo(7, 4); path.lineTo(17, 4); path.lineTo(17, 20); path.lineTo(12, 16); path.lineTo(7, 20); path.close(); break;
            case TEXT: {
                Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
                t.setColor(p.getColor());
                t.setTypeface(Typeface.create("serif", Typeface.NORMAL));
                t.setTextSize(17);
                c.drawText("A", 2, 19, t);
                t.setTextSize(12.5f);
                c.drawText("a", 13.5f, 19, t);
                break;
            }
            case CLOSE: path.moveTo(6, 6); path.lineTo(18, 18); path.moveTo(18, 6); path.lineTo(6, 18); break;
            case MOON:
                path.addCircle(12, 12, 8, Path.Direction.CW);
                Path cut = new Path(); cut.addCircle(16, 8, 7, Path.Direction.CW);
                path.op(cut, Path.Op.DIFFERENCE);
                break;
            case MORE:
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(6, 12, 1.6f, p); c.drawCircle(12, 12, 1.6f, p); c.drawCircle(18, 12, 1.6f, p);
                break;
            case TRASH:
                path.moveTo(4, 7); path.lineTo(20, 7); path.moveTo(9, 7); path.lineTo(9, 4.5f); path.lineTo(15, 4.5f); path.lineTo(15, 7);
                path.moveTo(6, 7); path.lineTo(7, 20); path.lineTo(17, 20); path.lineTo(18, 7);
                break;
            case CHECK: path.moveTo(5, 12.5f); path.lineTo(10, 17); path.lineTo(19, 7); break;
            case SORT: path.moveTo(4, 7); path.lineTo(20, 7); path.moveTo(7, 12); path.lineTo(17, 12); path.moveTo(10, 17); path.lineTo(14, 17); break;
            case BOOK:
                path.moveTo(12, 6); path.cubicTo(9, 4, 6, 4, 3, 5); path.lineTo(3, 19); path.cubicTo(6, 18, 9, 18, 12, 20);
                path.cubicTo(15, 18, 18, 18, 21, 19); path.lineTo(21, 5); path.cubicTo(18, 4, 15, 4, 12, 6); path.lineTo(12, 20);
                break;
            case NOTE:
                path.moveTo(6, 3); path.lineTo(14, 3); path.lineTo(19, 8); path.lineTo(19, 21); path.lineTo(6, 21); path.close();
                path.moveTo(14, 3); path.lineTo(14, 8); path.lineTo(19, 8);
                path.moveTo(9, 13); path.lineTo(16, 13); path.moveTo(9, 17); path.lineTo(14, 17);
                break;
            case PDF:
                path.moveTo(6, 3); path.lineTo(14, 3); path.lineTo(19, 8); path.lineTo(19, 21); path.lineTo(6, 21); path.close();
                path.moveTo(14, 3); path.lineTo(14, 8); path.lineTo(19, 8);
                break;
            case FOLDER:
                path.moveTo(3, 7); path.cubicTo(3, 5.9f, 3.9f, 5, 5, 5); path.lineTo(9.5f, 5); path.lineTo(11.5f, 7.5f); path.lineTo(19, 7.5f);
                path.cubicTo(20.1f, 7.5f, 21, 8.4f, 21, 9.5f); path.lineTo(21, 17); path.cubicTo(21, 18.1f, 20.1f, 19, 19, 19);
                path.lineTo(5, 19); path.cubicTo(3.9f, 19, 3, 18.1f, 3, 17); path.close();
                break;
            case GEAR: {
                c.drawCircle(12, 12, 3, p);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI * 2 * i / 8;
                    path.moveTo((float) (12 + Math.cos(a) * 6.2), (float) (12 + Math.sin(a) * 6.2));
                    path.lineTo((float) (12 + Math.cos(a) * 8.6), (float) (12 + Math.sin(a) * 8.6));
                }
                c.drawCircle(12, 12, 6.2f, p);
                break;
            }
            case REFRESH:
                path.addArc(new RectF(4.5f, 4.5f, 19.5f, 19.5f), 0, 312); path.lineTo(19.5f, 8.7f);
                path.moveTo(19.5f, 4.2f); path.lineTo(19.5f, 8.7f); path.lineTo(15, 8.7f);
                break;
            case EYE:
                path.moveTo(2.5f, 12); path.cubicTo(5, 7, 8.5f, 5.5f, 12, 5.5f); path.cubicTo(15.5f, 5.5f, 19, 7, 21.5f, 12);
                path.cubicTo(19, 17, 15.5f, 18.5f, 12, 18.5f); path.cubicTo(8.5f, 18.5f, 5, 17, 2.5f, 12); path.close();
                c.drawCircle(12, 12, 3, p);
                break;
            case EDIT:
                path.moveTo(4, 20); path.lineTo(4.6f, 16.4f); path.lineTo(15.5f, 5.5f); path.lineTo(18.5f, 8.5f); path.lineTo(7.6f, 19.4f); path.close();
                path.moveTo(13.5f, 7.5f); path.lineTo(16.5f, 10.5f);
                break;
            case LAYERS:
                path.moveTo(12, 4); path.lineTo(21, 8.5f); path.lineTo(12, 13); path.lineTo(3, 8.5f); path.close();
                path.moveTo(3, 12.5f); path.lineTo(12, 17); path.lineTo(21, 12.5f);
                path.moveTo(3, 16.5f); path.lineTo(12, 21); path.lineTo(21, 16.5f);
                break;
            case SPARK: {
                float[] pts = {12, 2.8f, 14.1f, 9.9f, 21.2f, 12, 14.1f, 14.1f, 12, 21.2f, 9.9f, 14.1f, 2.8f, 12, 9.9f, 9.9f};
                for (int i = 0; i < pts.length; i += 2) { if (i == 0) path.moveTo(pts[i], pts[i + 1]); else path.lineTo(pts[i], pts[i + 1]); }
                path.close();
                break;
            }
            case STAR_ON:
                p.setStyle(Paint.Style.FILL_AND_STROKE);
            case STAR:
                for (int i = 0; i < 10; i++) {
                    double a = -Math.PI / 2 + i * Math.PI / 5;
                    float r = i % 2 == 0 ? 8.5f : 3.8f;
                    float x = (float) (12 + Math.cos(a) * r), y = (float) (12.6f + Math.sin(a) * r);
                    if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                }
                path.close();
                break;
            case UP: path.moveTo(6, 15); path.lineTo(12, 9); path.lineTo(18, 15); break;
            case MINUS: path.moveTo(5, 12); path.lineTo(19, 12); break;
            case DOWN: path.moveTo(6, 9); path.lineTo(12, 15); path.lineTo(18, 9); break;
            case EYE_OFF:
                path.moveTo(2.5f, 12); path.cubicTo(5, 7, 8.5f, 5.5f, 12, 5.5f); path.cubicTo(15.5f, 5.5f, 19, 7, 21.5f, 12);
                path.cubicTo(19, 17, 15.5f, 18.5f, 12, 18.5f); path.cubicTo(8.5f, 18.5f, 5, 17, 2.5f, 12); path.close();
                path.moveTo(4, 4); path.lineTo(20, 20);
                break;
            case SEARCH_DOC:
                c.drawCircle(10.5f, 10.5f, 6, p); path.moveTo(15, 15); path.lineTo(20, 20);
                path.moveTo(8, 9); path.lineTo(13, 9); path.moveTo(8, 12); path.lineTo(11.5f, 12);
                break;
            case HIGHLIGHT:
                path.moveTo(5, 19); path.lineTo(19, 19);
                path.moveTo(8, 15); path.lineTo(9, 11); path.lineTo(16, 4); path.lineTo(19, 7); path.lineTo(12, 14); path.close();
                break;
            case SUN:
                c.drawCircle(12, 12, 4, p);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI * 2 * i / 8;
                    path.moveTo((float) (12 + Math.cos(a) * 7), (float) (12 + Math.sin(a) * 7));
                    path.lineTo((float) (12 + Math.cos(a) * 9), (float) (12 + Math.sin(a) * 9));
                }
                break;
            case ROTATE:
                path.addRoundRect(new RectF(7, 3, 17, 21), 2, 2, Path.Direction.CW);
                path.moveTo(10.5f, 18); path.lineTo(13.5f, 18);
                break;
            case CROP:
                path.moveTo(6, 3); path.lineTo(6, 18); path.lineTo(21, 18);
                path.moveTo(3, 6); path.lineTo(18, 6); path.lineTo(18, 21);
                break;
            case BACKUP:
                path.moveTo(7, 18); path.cubicTo(4, 18, 3, 16, 3, 14); path.cubicTo(3, 11.5f, 5, 10, 7, 10.2f);
                path.cubicTo(7.8f, 7, 10, 5.5f, 12.5f, 5.5f); path.cubicTo(16, 5.5f, 18, 8, 18, 11); path.cubicTo(20, 11.2f, 21, 13, 21, 14.5f);
                path.cubicTo(21, 16.5f, 19.5f, 18, 17, 18);
                path.moveTo(12, 19.5f); path.lineTo(12, 11.5f); path.moveTo(9.5f, 14); path.lineTo(12, 11.5f); path.lineTo(14.5f, 14);
                break;
            case LIST:
                path.moveTo(4, 7); path.lineTo(20, 7); path.moveTo(4, 12); path.lineTo(20, 12); path.moveTo(4, 17); path.lineTo(14, 17);
                break;
            case COPY:
                path.addRoundRect(new RectF(9, 9, 20, 20), 2, 2, Path.Direction.CW);
                path.moveTo(5.8f, 15); path.cubicTo(4.8f, 15, 4, 14.2f, 4, 13.2f); path.lineTo(4, 5.8f); path.cubicTo(4, 4.8f, 4.8f, 4, 5.8f, 4);
                path.lineTo(13.2f, 4); path.cubicTo(14.2f, 4, 15, 4.8f, 15, 5.8f);
                break;
            case HOME: lines(4, 11, 12, 4, 20, 11, 20, 20, 15, 20, 15, 14, 9, 14, 9, 20, 4, 20); path.close(); break;
            case IMAGE: path.addRoundRect(new RectF(4, 5, 20, 19), 2.5f, 2.5f, Path.Direction.CW); lines(5, 17, 9.5f, 12, 13, 15.5f, 15.5f, 13, 19, 16.5f); c.drawCircle(15, 9.2f, 1.4f, p); break;
            case DISC: c.drawCircle(12, 12, 8.5f, p); c.drawCircle(12, 12, 2.5f, p); break;
            case GRIP: lines(5, 9.5f, 19, 9.5f); lines(5, 14.5f, 19, 14.5f); break;
            case SONGS: lines(4, 7, 15, 7); lines(4, 12, 15, 12); lines(4, 17, 10, 17); lines(19.5f, 8, 19.5f, 16.5f); c.drawCircle(17.2f, 17, 2.3f, p); break;
            case SLIDERS: lines(4, 7, 13, 7); lines(19, 7, 20, 7); lines(4, 17, 5, 17); lines(11, 17, 20, 17); c.drawCircle(16, 7, 2.6f, p); c.drawCircle(8, 17, 2.6f, p); break;
            case PLAY: lines(8, 5.5f, 8, 18.5f, 18.5f, 12); path.close(); break;
            case PAUSE: lines(8.5f, 6, 8.5f, 18); lines(15.5f, 6, 15.5f, 18); break;
            case NEXT: lines(6, 6, 6, 18, 15, 12); path.close(); lines(18.5f, 6, 18.5f, 18); break;
            case PREVIOUS: lines(18, 6, 18, 18, 9, 12); path.close(); lines(5.5f, 6, 5.5f, 18); break;
            case SHUFFLE:
                lines(4, 7, 7.5f, 7, 15.5f, 17, 20, 17); lines(4, 17, 7.5f, 17, 9.5f, 14.5f); lines(13.5f, 9.5f, 15.5f, 7, 20, 7);
                lines(17.5f, 4.5f, 20, 7, 17.5f, 9.5f); lines(17.5f, 14.5f, 20, 17, 17.5f, 19.5f);
                break;
            case REPEAT_ONE: lines(11.2f, 11, 12.4f, 10.2f, 12.4f, 14); // falls through
            case REPEAT:
                path.moveTo(5, 11); path.lineTo(5, 9.5f); path.quadTo(5, 7, 7.5f, 7); path.lineTo(19, 7); lines(16.5f, 4.5f, 19, 7, 16.5f, 9.5f);
                path.moveTo(19, 13); path.lineTo(19, 14.5f); path.quadTo(19, 17, 16.5f, 17); path.lineTo(5, 17); lines(7.5f, 14.5f, 5, 17, 7.5f, 19.5f);
                break;
            case HEART:
                path.moveTo(12, 19.5f); path.cubicTo(12, 19.5f, 4, 14.8f, 4, 9.3f); path.cubicTo(4, 5, 9.7f, 3.6f, 12, 7.5f);
                path.cubicTo(14.3f, 3.6f, 20, 5, 20, 9.3f); path.cubicTo(20, 14.8f, 12, 19.5f, 12, 19.5f); path.close();
                break;
            case TUNE: lines(6, 4.5f, 6, 6.4f); lines(6, 11.6f, 6, 19.5f); lines(12, 4.5f, 12, 12.4f); lines(12, 17.6f, 12, 19.5f); lines(18, 4.5f, 18, 7.9f); lines(18, 13.1f, 18, 19.5f); c.drawCircle(6, 9, 2.6f, p); c.drawCircle(12, 15, 2.6f, p); c.drawCircle(18, 10.5f, 2.6f, p); break;
            case MIC: // a singer's microphone, for the lyrics
                c.save();
                c.rotate(45, 12, 12);
                c.drawCircle(12, 5.4f, 4.1f, p);
                path.moveTo(8.9f, 8.2f); path.lineTo(10.3f, 21); path.lineTo(13.7f, 21); path.lineTo(15.1f, 8.2f);
                c.drawPath(path, p);
                path.reset();
                c.restore();
                break;
            case OVER_EAR:
                path.moveTo(4, 14); path.lineTo(4, 12); path.arcTo(4, 4, 20, 20, 180, 180, false); path.lineTo(20, 14);
                path.addRoundRect(4, 14, 7.6f, 20.3f, 1.4f, 1.4f, Path.Direction.CW); path.addRoundRect(16.4f, 14, 20, 20.3f, 1.4f, 1.4f, Path.Direction.CW);
                break;
            case EARBUDS:
                path.moveTo(9.5f, 8.5f); path.arcTo(3.5f, 5.5f, 9.5f, 11.5f, 0, -270, false); path.lineTo(6, 18.6f); path.arcTo(6, 16.9f, 9.5f, 20.4f, 180, -180, false); path.close();
                path.moveTo(14.5f, 8.5f); path.arcTo(14.5f, 5.5f, 20.5f, 11.5f, 180, 270, false); path.lineTo(18, 18.6f); path.arcTo(14.5f, 16.9f, 18, 20.4f, 0, 180, false); path.close();
                break;
            case WAVES: for (int i = 0; i < 2; i++) { float y = 9 + 6.5f * i; path.moveTo(3.5f, y); path.cubicTo(6.3f, y - 3.2f, 9.2f, y - 3.2f, 12, y); path.cubicTo(14.8f, y + 3.2f, 17.7f, y + 3.2f, 20.5f, y); } break;
            case NONE: c.drawCircle(12, 12, 8.2f, p); lines(6.3f, 6.3f, 17.7f, 17.7f); break;
            case AROUND:
                c.drawCircle(12, 12, 2.5f, p);
                path.addArc(5, 5, 19, 19, 135, 90); path.addArc(5, 5, 19, 19, -45, 90);
                path.addArc(1.2f, 1.2f, 22.8f, 22.8f, 137, 86); path.addArc(1.2f, 1.2f, 22.8f, 22.8f, -43, 86);
                break;
            case EAR:
                path.moveTo(7, 10); path.cubicTo(7, 3.4f, 17, 3.4f, 17, 10); path.cubicTo(17, 14, 13, 14.5f, 13, 17.5f); path.cubicTo(13, 20.5f, 9.6f, 21.4f, 8.5f, 19);
                path.moveTo(9.8f, 10.5f); path.cubicTo(9.8f, 7.6f, 14.2f, 7.6f, 14.2f, 10.5f); path.cubicTo(14.2f, 11.7f, 13, 12.2f, 12.5f, 13.2f);
                break;
            case BARS: lines(6, 19, 6, 14); lines(12, 19, 12, 5); lines(18, 19, 18, 10); break;
            case CLOCK: c.drawCircle(12, 12, 8.5f, p); lines(12, 7.5f, 12, 12, 15, 14); break;
            case MUSIC: lines(9.5f, 17, 9.5f, 6, 18.5f, 4.2f, 18.5f, 15); c.drawCircle(7, 17, 2.5f, p); c.drawCircle(16, 15, 2.5f, p); break;
            case PERSON: c.drawCircle(12, 8, 4, p); path.moveTo(4.5f, 20); path.cubicTo(5.5f, 13.5f, 18.5f, 13.5f, 19.5f, 20); break;
            case STEPS: // two soles, one ahead of the other
                for (int i = 0; i < 2; i++) {
                    float x = i == 0 ? 3.2f : 13.4f, y = i == 0 ? 6.5f : 1.8f;
                    path.addRoundRect(x, y, x + 7.4f, y + 9.4f, 3.7f, 3.7f, Path.Direction.CW);
                    path.addRoundRect(x + 1, y + 12.2f, x + 6.4f, y + 15.7f, 1.7f, 1.7f, Path.Direction.CW);
                }
                break;
            case CHEVRON: path.moveTo(9, 6); path.lineTo(15, 12); path.lineTo(9, 18); break;
            case UNDO: path.moveTo(9, 6); path.lineTo(4, 11); path.lineTo(9, 16); path.moveTo(4, 11); path.lineTo(15, 11); path.cubicTo(18, 11, 20, 13, 20, 16); path.lineTo(20, 18); break;
        }
        c.drawPath(path, p);
        c.restore();
    }

    @Override public int getIntrinsicWidth() { return -1; }
    @Override public int getIntrinsicHeight() { return -1; }
    @Override public void setAlpha(int a) { p.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
