package com.example.chifaa.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.example.chifaa.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Courbe des 7 derniers jours de la carte statistique (accueil du back-office) :
 * une ligne framboise, une aire très claire dessous, un point blanc par jour et le
 * dernier point (aujourd'hui) plein. Aucune bibliothèque externe.
 */
public class SparklineView extends View {

    private final List<Integer> values = new ArrayList<>();
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint area = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint todayFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path fill = new Path();
    private final float density;

    public SparklineView(Context context) {
        this(context, null);
    }

    public SparklineView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        int accent = ContextCompat.getColor(context, R.color.brand_raspberry);

        line.setColor(ColorUtils.blendARGB(accent, ContextCompat.getColor(context, R.color.brand_rose), 0.35f));
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(2.5f * density);
        line.setStrokeCap(Paint.Cap.ROUND);

        area.setColor(ColorUtils.setAlphaComponent(accent, 20));
        area.setStyle(Paint.Style.FILL);

        grid.setColor(ColorUtils.setAlphaComponent(ContextCompat.getColor(context, R.color.brand_rose), 90));
        grid.setStrokeWidth(density);

        dotFill.setColor(ContextCompat.getColor(context, R.color.white));
        dotStroke.setColor(accent);
        dotStroke.setStyle(Paint.Style.STROKE);
        dotStroke.setStrokeWidth(2 * density);
        todayFill.setColor(accent);
    }

    /** 7 valeurs, de la plus ancienne à aujourd'hui. */
    public void setValues(List<Integer> newValues) {
        values.clear();
        if (newValues != null) values.addAll(newValues);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        float top = 20 * density, bottom = h - 4 * density;
        canvas.drawLine(0, top, w, top, grid);
        canvas.drawLine(0, bottom, w, bottom, grid);
        int n = values.size();
        if (n == 0) return;

        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        for (int v : values) {
            min = Math.min(min, v);
            max = Math.max(max, v);
        }
        float span = Math.max(1, max - min);
        // Même alignement que la rangée des jours : un point au centre de chaque colonne
        float col = w / n;
        float yTop = top + 6 * density, yBottom = bottom - 10 * density;

        path.reset();
        fill.reset();
        float[] xs = new float[n], ys = new float[n];
        for (int i = 0; i < n; i++) {
            xs[i] = col * i + col / 2f;
            ys[i] = max == min ? (yTop + yBottom) / 2f : yBottom - (values.get(i) - min) / span * (yBottom - yTop);
            if (i == 0) {
                path.moveTo(xs[i], ys[i]);
                fill.moveTo(xs[i], ys[i]);
            } else {
                path.lineTo(xs[i], ys[i]);
                fill.lineTo(xs[i], ys[i]);
            }
        }
        fill.lineTo(xs[n - 1], bottom);
        fill.lineTo(xs[0], bottom);
        fill.close();
        canvas.drawPath(fill, area);
        canvas.drawPath(path, line);

        for (int i = 0; i < n; i++) {
            boolean today = i == n - 1;
            float r = (today ? 5 : 4) * density;
            canvas.drawCircle(xs[i], ys[i], r, today ? todayFill : dotFill);
            canvas.drawCircle(xs[i], ys[i], r, dotStroke);
        }
    }
}
