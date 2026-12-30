package com.example.chifaa.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.core.content.ContextCompat;

import com.example.chifaa.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Anneau de répartition (tableau de bord) : une part par valeur, avec sa couleur.
 * Le texte du centre est posé par-dessus dans la mise en page. Aucune bibliothèque externe.
 */
public class DonutView extends View {

    private final List<Integer> values = new ArrayList<>();
    private final List<Integer> colors = new ArrayList<>();
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final float stroke;

    public DonutView(Context context) {
        this(context, null);
    }

    public DonutView(Context context, AttributeSet attrs) {
        super(context, attrs);
        stroke = 18 * getResources().getDisplayMetrics().density;
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(stroke);
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(stroke);
        track.setColor(ContextCompat.getColor(context, R.color.surface_variant));
    }

    /** Valeurs et couleurs (même ordre). Une valeur masquée ne doit pas être passée. */
    public void setData(List<Integer> newValues, List<Integer> newColors) {
        values.clear();
        colors.clear();
        values.addAll(newValues);
        colors.addAll(newColors);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float size = Math.min(getWidth(), getHeight());
        float left = (getWidth() - size) / 2f + stroke / 2f;
        float top = (getHeight() - size) / 2f + stroke / 2f;
        oval.set(left, top, left + size - stroke, top + size - stroke);
        canvas.drawArc(oval, 0, 360, false, track);

        int total = 0;
        for (int v : values) total += Math.max(0, v);
        if (total == 0) return;
        float start = -90f;
        float gap = values.size() > 1 ? 2f : 0f;   // petit espace blanc entre les parts
        for (int i = 0; i < values.size(); i++) {
            float sweep = 360f * Math.max(0, values.get(i)) / total;
            if (sweep <= 0) continue;
            arc.setColor(colors.get(i));
            canvas.drawArc(oval, start + gap / 2f, Math.max(0.5f, sweep - gap), false, arc);
            start += sweep;
        }
    }
}
