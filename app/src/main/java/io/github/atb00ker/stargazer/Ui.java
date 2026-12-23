package io.github.atb00ker.stargazer;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared styling for the live sky, setup and offline reader. */
final class Ui {
    static final int ACCENT = 0xffa3d7ff;
    static final int RULE = 0xff2d4059;
    static final int CONTROL = 0xff21334c;

    private Ui() { }

    static void style(MainActivity activity, Button button, boolean primary) {
        int color = primary ? MainActivity.INK : MainActivity.PAPER;
        button.setTextColor(color);
        button.setStateListAnimator(null);
        button.setElevation(0);
        GradientDrawable background = activity.panel(primary ? ACCENT : CONTROL, 12);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(primary ?
                0x352c5b89 : 0x4478b6f2), background, null));
        button.setCompoundDrawableTintList(ColorStateList.valueOf(color));
    }

    static Drawable icon(MainActivity activity, String name, int color, int dpSize) {
        return new Symbol(name, color, activity.dp(dpSize));
    }

    static void leading(TextView text, String name) {
        int size = Math.round(20 * text.getResources().getDisplayMetrics().density);
        text.setCompoundDrawablesRelative(new Symbol(name, text.getCurrentTextColor(), size),
                null, null, null);
        text.setCompoundDrawablePadding(Math.round(size * 0.45f));
    }

    static Button iconButton(MainActivity activity, String name, String label, Runnable action) {
        Button button = activity.button("", action);
        button.setContentDescription(label);
        button.setTooltipText(label);
        button.setWidth(activity.dp(48));
        button.setHeight(activity.dp(48));
        button.setPaddingRelative(activity.dp(11), 0, activity.dp(11), 0);
        setIcon(button, name, MainActivity.PAPER);
        return button;
    }

    static void setIcon(Button button, String name, int color) {
        int size = Math.round(26 * button.getResources().getDisplayMetrics().density);
        button.setCompoundDrawableTintList(ColorStateList.valueOf(color));
        button.setCompoundDrawablesRelative(new Symbol(name, color, size), null, null, null);
    }

    static void input(EditText field) {
        float scale = field.getResources().getDisplayMetrics().density;
        StateListDrawable background = new StateListDrawable();
        for (boolean focused : new boolean[]{true, false}) {
            GradientDrawable shape = new GradientDrawable();
            shape.setCornerRadius(14 * scale);
            shape.setColor(MainActivity.SURFACE);
            shape.setStroke(Math.round(scale), focused ? ACCENT : RULE);
            background.addState(focused ? new int[]{android.R.attr.state_focused} : new int[0], shape);
        }
        field.setBackground(background);
        field.setTextSize(16);
        field.setTextColor(MainActivity.PAPER);
        field.setHintTextColor(MainActivity.MUTED);
        field.setMinHeight(Math.round(scale * 52));
        int side = Math.round(14 * scale), gap = Math.round(10 * scale);
        field.setPadding(side, gap, side, gap);
        field.setHighlightColor(0x5569b7ff);
    }

    static Dialog sheet(MainActivity activity, String title, View body) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout pane = new LinearLayout(activity);
        pane.setOrientation(LinearLayout.VERTICAL);
        int side = activity.dp(18);
        pane.setPadding(side, activity.dp(12), side, side);
        GradientDrawable surface = activity.panel(MainActivity.SURFACE, 22);
        surface.setStroke(activity.dp(1), RULE);
        pane.setBackground(surface);
        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = activity.text(title, 22);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        if (android.os.Build.VERSION.SDK_INT >= 28) name.setAccessibilityHeading(true);
        header.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(iconButton(activity, "close", "Close", dialog::dismiss));
        pane.addView(header, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = activity.dp(10);
        pane.addView(body, params);
        dialog.setContentView(pane);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setGravity(Gravity.CENTER);
        int width = activity.getWindow().getDecorView().getWidth();
        window.setLayout(Math.min(activity.dp(440), width - activity.dp(32)), -2);
        dialog.setCanceledOnTouchOutside(true);
        activity.dress(window);
        return dialog;
    }

    /** All icons share a 24-unit square and rounded strokes, independent of installed fonts. */
    private static final class Symbol extends Drawable {
        private final String name;
        private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final int size;
        private final int color;

        Symbol(String name, int color, int size) {
            this.name = name;
            this.size = size;
            this.color = color;
            pen.setColor(color);
            pen.setStrokeWidth(1.75f);
            pen.setStrokeJoin(Paint.Join.ROUND);
            pen.setStrokeCap(Paint.Cap.ROUND);
            setBounds(0, 0, size, size);
            trace();
        }

        private void line(float... points) {
            path.moveTo(points[0], points[1]);
            for (int index = 2; index < points.length; index += 2) {
                path.lineTo(points[index], points[index + 1]);
            }
        }

        private void circle(float x, float y, float radius) {
            path.addCircle(x, y, radius, Path.Direction.CW);
        }

        private void trace() {
            pen.setStyle(Paint.Style.STROKE);
            switch (name) {
                case "back": line(10,5, 3,12, 10,19); line(3,12, 21,12); break;
                case "close": line(6,6, 18,18); line(6,18, 18,6); break;
                case "right": line(9,5, 16,12, 9,19); break;
                case "down": line(6,9, 12,15, 18,9); break;
                case "check": line(4,12, 10,18, 20,6); break;
                case "external": line(10,5, 4,5, 4,20, 19,20, 19,14);
                    line(14,3, 21,3, 21,10); line(21,3, 10,14); break;
                case "play": line(6,4, 20,12, 6,20, 6,4); pen.setStyle(Paint.Style.FILL_AND_STROKE); break;
                case "pause": line(8,5, 8,19); line(16,5, 16,19); pen.setStrokeWidth(4); break;
                case "forward":
                case "rewind":
                    // End at twelve o'clock so the arrowhead follows the arc's tangent.
                    path.addArc(3,4,21,22, -42, 312);
                    line(8,1, 12,4, 8,7);
                    break;
                case "contents":
                    for (int y : new int[]{6,12,18}) { line(8,y, 21,y); line(3,y, 4,y); }
                    break;
                case "book":
                    line(12,6, 12,21);
                    path.quadTo(7,18,2,19);
                    path.lineTo(2,4);
                    path.quadTo(7,3,12,6);
                    path.quadTo(17,3,22,4);
                    path.lineTo(22,19);
                    path.quadTo(17,18,12,21);
                    break;
                case "camera":
                    line(3,7, 7,7, 9,4, 15,4, 17,7, 21,7, 21,20, 3,20, 3,7);
                    circle(12,13,3.7f); break;
                case "pin":
                    path.moveTo(12,22);
                    path.cubicTo(9,19,4,14,4,10);
                    path.cubicTo(4,0,20,0,20,10);
                    path.cubicTo(20,14,15,19,12,22);
                    circle(12,10,2.6f); break;
                case "search": circle(10,10,7); line(15,15, 21,21); break;
                case "info": circle(12,12,9); line(12,11,12,16); circle(12,7.5f,0.35f); break;
                case "compass": circle(12,12,10); line(17,7, 14,14, 7,17, 10,10, 17,7); break;
                case "settings":
                    for (int y : new int[]{5,12,19}) {
                        int x = y == 12 ? 15 : 8;
                        line(3,y,x-3,y); circle(x,y,2.5f); line(x+3,y,21,y);
                    }
                    break;
                case "menu": line(3,6, 21,6); line(3,12, 21,12); line(3,18, 21,18); break;
                case "constellation":
                    line(4,15, 9,8, 14,13, 20,5); line(14,13, 19,19);
                    circle(4,15,1.3f); circle(9,8,1.3f); circle(14,13,1.3f);
                    circle(20,5,1.3f); circle(19,19,1.3f); break;
                case "moon":
                    path.moveTo(13,3);
                    path.cubicTo(2,2,0,18,10,21);
                    path.cubicTo(15,23,20,20,22,15);
                    path.cubicTo(14,18,7,10,13,3);
                    break;
                case "star":
                    path.moveTo(12,2);
                    path.quadTo(13,11,22,12); path.quadTo(13,13,12,22);
                    path.quadTo(11,13,2,12); path.quadTo(11,11,12,2); break;
                default: throw new IllegalArgumentException("Unknown icon " + name);
            }
        }

        @Override public void draw(Canvas canvas) {
            int save = canvas.save();
            canvas.translate(getBounds().left, getBounds().top);
            canvas.scale(getBounds().width() / 24f, getBounds().height() / 24f);
            int direction = canvas.save();
            if (name.equals("rewind")) canvas.scale(-1, 1, 12, 12);
            canvas.drawPath(path, pen);
            canvas.restoreToCount(direction);
            if (name.equals("forward") || name.equals("rewind")) {
                pen.setStyle(Paint.Style.FILL);
                pen.setTypeface(Typeface.DEFAULT_BOLD);
                pen.setTextSize(9.5f);
                pen.setTextAlign(Paint.Align.CENTER);
                canvas.drawText("15", 12, 16.5f, pen);
                pen.setStyle(Paint.Style.STROKE);
            }
            canvas.restoreToCount(save);
        }

        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public void setTintList(ColorStateList colors) {
            pen.setColor(colors == null ? color : colors.getDefaultColor());
            invalidateSelf();
        }
        @Override public void setAlpha(int alpha) { pen.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { pen.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
