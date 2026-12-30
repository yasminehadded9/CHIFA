package com.example.chifaa.utils;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.widget.TextView;

import com.example.chifaa.R;
import com.example.chifaa.activities.BreathingActivity;
import com.example.chifaa.activities.ChatActivity;
import com.example.chifaa.activities.DirectoryActivity;
import com.google.android.material.bottomsheet.BottomSheetDialog;

/**
 * Feuille « Besoin d'aide ? », ouverte depuis le bouton présent sur tous les écrans
 * de l'utilisatrice connectée. Mêmes ressources que la carte de détresse du compagnon :
 * services de soutien psychologique (annuaire), compagnon, exercice de respiration.
 * Les numéros d'écoute et d'urgence sont fournis par l'équipe CHIFAA (textes à compléter).
 */
public final class HelpSheet {

    private HelpSheet() { }

    public static void show(final Activity activity) {
        final BottomSheetDialog sheet = new BottomSheetDialog(activity);
        View content = activity.getLayoutInflater().inflate(R.layout.sheet_help, null, false);
        ((TextView) content.findViewById(R.id.tvHelpEmergency)).setText(HelpText.emergency(activity, activity));
        ((TextView) content.findViewById(R.id.tvHelpResource)).setText(HelpText.listening(activity, activity));
        content.findViewById(R.id.btnHelpServices).setOnClickListener(v -> {
            sheet.dismiss();
            Intent i = new Intent(activity, DirectoryActivity.class);
            i.putExtra(DirectoryActivity.EXTRA_SERVICE_TYPE, "Psychological");
            activity.startActivity(i);
        });
        content.findViewById(R.id.btnHelpCompanion).setOnClickListener(v -> {
            sheet.dismiss();
            if (!(activity instanceof ChatActivity)) {
                activity.startActivity(new Intent(activity, ChatActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            }
        });
        content.findViewById(R.id.btnHelpBreathe).setOnClickListener(v -> {
            sheet.dismiss();
            activity.startActivity(new Intent(activity, BreathingActivity.class));
        });
        sheet.setContentView(content);
        sheet.show();
    }
}
