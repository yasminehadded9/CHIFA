package com.example.chifaa.utils;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.chifaa.R;
import com.google.android.material.card.MaterialCardView;

/**
 * Sélecteur d'humeur 1 à 5 (visages), partagé par le bilan et le journal.
 * Une seule humeur cochée à la fois ; get() renvoie 0 si rien n'est choisi.
 */
public class MoodPicker {

    public interface Listener {
        void onMoodChanged(int mood);
    }

    public static final int[] ICONS = {R.drawable.ic_mood_1, R.drawable.ic_mood_2, R.drawable.ic_mood_3,
            R.drawable.ic_mood_4, R.drawable.ic_mood_5};
    public static final int[] COLORS = {R.color.state_error, R.color.state_warning, R.color.text_secondary,
            R.color.brand_teal, R.color.state_success};

    private final MaterialCardView[] cards = new MaterialCardView[5];
    private final Context context;
    private int selected;
    private Listener listener;

    public MoodPicker(LinearLayout row) {
        context = row.getContext();
        String[] labels = context.getResources().getStringArray(R.array.moods);
        LayoutInflater inflater = LayoutInflater.from(context);
        row.removeAllViews();
        for (int i = 0; i < 5; i++) {
            final int mood = i + 1;
            MaterialCardView card = (MaterialCardView) inflater.inflate(R.layout.item_mood, row, false);
            ((ImageView) card.findViewById(R.id.ivMood)).setImageResource(ICONS[i]);
            ((ImageView) card.findViewById(R.id.ivMood)).setImageTintList(
                    ColorStateList.valueOf(ContextCompat.getColor(context, COLORS[i])));
            ((TextView) card.findViewById(R.id.tvMood)).setText(labels[i]);
            card.setContentDescription(labels[i]);
            card.setOnClickListener(v -> set(mood));
            cards[i] = card;
            row.addView(card);
        }
    }

    public void setListener(Listener l) { listener = l; }

    public int get() { return selected; }

    public void set(int mood) {
        selected = mood;
        for (int i = 0; i < 5; i++) {
            boolean on = i + 1 == mood;
            cards[i].setChecked(on);
            cards[i].setStrokeColor(ContextCompat.getColor(context, on ? COLORS[i] : R.color.outline));
            cards[i].setStrokeWidth(on ? 4 : 2);
        }
        if (listener != null) listener.onMoodChanged(mood);
    }
}
