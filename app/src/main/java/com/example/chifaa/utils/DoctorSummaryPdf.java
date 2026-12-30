package com.example.chifaa.utils;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import com.example.chifaa.R;
import com.example.chifaa.database.AppointmentDao;
import com.example.chifaa.database.HealthDao;
import com.example.chifaa.models.Appointment;
import com.example.chifaa.models.Checkin;
import com.example.chifaa.models.HealthProfile;

import java.io.OutputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Résumé PDF « pour mon médecin » (A4), dans la langue de l'interface (français ou arabe,
 * mise en page de droite à gauche pour l'arabe grâce à StaticLayout).
 *
 * Contenu (90 derniers jours) : parcours déclaré, humeur moyenne, effets les plus fréquents
 * (nombre de jours, intensité moyenne et maximale), liste des bilans, prochains rendez-vous.
 * Aucun diagnostic, aucune interprétation : uniquement ce que l'utilisatrice a saisi.
 * Exige le consentement santé (les DAO le vérifient).
 */
public final class DoctorSummaryPdf {

    public static final int DAYS = 90;
    private static final int PAGE_W = 595, PAGE_H = 842, MARGIN = 48;

    private final Context ctx;
    private final PdfDocument doc = new PdfDocument();
    private final TextPaint body = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint section = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private PdfDocument.Page page;
    private Canvas canvas;
    private int pageNo = 0;
    private float y;

    private DoctorSummaryPdf(Context ctx) {
        this.ctx = ctx;
        body.setTextSize(11);
        body.setColor(Color.rgb(40, 30, 45));
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setColor(Color.rgb(74, 26, 74));
        section.setTextSize(13);
        section.setTypeface(Typeface.DEFAULT_BOLD);
        section.setColor(Color.rgb(176, 38, 102));
        small.setTextSize(9);
        small.setColor(Color.rgb(110, 100, 115));
    }

    /**
     * Construit le PDF et l'écrit dans le flux (fichier choisi par l'utilisatrice).
     * Lit les données de santé auprès de l'API : à appeler hors du fil d'affichage (Async).
     */
    public static void write(Context ctx, OutputStream out) throws Exception {
        DoctorSummaryPdf pdf = new DoctorSummaryPdf(ctx);
        try {
            pdf.build();
            pdf.doc.writeTo(out);
        } finally {
            pdf.doc.close();
        }
    }

    private void build() {
        HealthDao health = new HealthDao(ctx);
        LocalDate today = LocalDate.now();
        LocalDate from = today.minusDays(DAYS);
        List<Checkin> checkins = health.getCheckinsSince(from.toString());
        HealthProfile p = health.getProfile();

        newPage();
        text(ctx.getString(R.string.pdf_title), title, 6);
        text(ctx.getString(R.string.pdf_period_fmt, LabelUtils.longDate(from.toString()),
                LabelUtils.longDate(today.toString())), body, 2);
        text(ctx.getString(R.string.pdf_disclaimer), small, 10);

        // 1. Parcours
        text(ctx.getString(R.string.pdf_section_journey), section, 4);
        if (p == null) {
            text(ctx.getString(R.string.pdf_none), body, 8);
        } else {
            ligne(R.string.field_cancer_type, LabelUtils.label(ctx, R.array.cancer_types, AppConstants.CANCER_TYPES, p.cancerType));
            ligne(R.string.field_care_phase, LabelUtils.label(ctx, R.array.care_phases, AppConstants.CARE_PHASES, p.carePhase));
            ligne(R.string.field_diagnosis_band, LabelUtils.label(ctx, R.array.diagnosis_bands, AppConstants.DIAGNOSIS_BANDS, p.diagnosisPeriodBand));
            ligne(R.string.field_facility, LabelUtils.label(ctx, R.array.facility_types, AppConstants.FACILITY_TYPES, p.facilityType));
            StringBuilder t = new StringBuilder();
            for (String tr : p.treatments) {
                if (t.length() > 0) t.append(", ");
                t.append(LabelUtils.label(ctx, R.array.treatment_types, AppConstants.TREATMENT_TYPES, tr));
            }
            ligne(R.string.health_label_treatments, t.length() == 0 ? "—" : t.toString());
            y += 8;
        }

        // 2. Humeur
        text(ctx.getString(R.string.pdf_section_mood), section, 4);
        int n = 0, sum = 0;
        for (Checkin c : checkins) if (c.mood != null) { n++; sum += c.mood; }
        String[] moods = ctx.getResources().getStringArray(R.array.moods);
        if (n == 0) {
            text(ctx.getString(R.string.pdf_none), body, 8);
        } else {
            int rounded = Math.max(1, Math.min(5, Math.round(sum / (float) n)));
            text(ctx.getString(R.string.pdf_mood_avg_fmt, String.format(Locale.getDefault(), "%.1f", sum / (double) n),
                    moods[rounded - 1], n), body, 8);
        }

        // 3. Effets : jours signalés, intensité moyenne et maximale
        text(ctx.getString(R.string.pdf_section_effects, checkins.size()), section, 4);
        String[] levels = ctx.getResources().getStringArray(R.array.intensities);
        List<String> lines = new ArrayList<>();
        List<Integer> days = new ArrayList<>();
        for (String effect : AppConstants.SIDE_EFFECTS) {
            int d = 0, s = 0, max = 0;
            for (Checkin c : checkins) {
                int i = c.intensityOf(effect);
                if (i > 0) { d++; s += i; max = Math.max(max, i); }
            }
            if (d == 0) continue;
            String l = ctx.getString(R.string.pdf_effect_fmt,
                    LabelUtils.label(ctx, R.array.side_effects, AppConstants.SIDE_EFFECTS, effect), d,
                    String.format(Locale.getDefault(), "%.1f", s / (double) d), levels[max].toLowerCase(Locale.getDefault()));
            // tri par nombre de jours décroissant
            int pos = 0;
            while (pos < days.size() && days.get(pos) >= d) pos++;
            days.add(pos, d);
            lines.add(pos, l);
        }
        if (lines.isEmpty()) text(ctx.getString(R.string.pdf_no_effects), body, 8);
        for (String l : lines) text("• " + l, body, 2);
        y += 8;

        // 4. Bilans, du plus récent au plus ancien
        text(ctx.getString(R.string.pdf_section_checkins), section, 4);
        if (checkins.isEmpty()) text(ctx.getString(R.string.pdf_none), body, 8);
        for (int k = checkins.size() - 1; k >= 0; k--) {
            Checkin c = checkins.get(k);
            StringBuilder e = new StringBuilder();
            for (String effect : c.sideEffects) {
                if (e.length() > 0) e.append(", ");
                e.append(LabelUtils.label(ctx, R.array.side_effects, AppConstants.SIDE_EFFECTS, effect))
                        .append(" (").append(levels[c.intensityOf(effect)].toLowerCase(Locale.getDefault())).append(")");
            }
            text(LabelUtils.mediumDate(c.date) + " — "
                    + (c.mood == null ? "" : moods[c.mood - 1] + " — ")
                    + (e.length() == 0 ? ctx.getString(R.string.health_no_effect) : e.toString()), body, 2);
        }
        y += 8;

        // 5. Prochains rendez-vous
        text(ctx.getString(R.string.pdf_section_appointments), section, 4);
        List<Appointment> next = new AppointmentDao(ctx).upcoming();
        if (next.isEmpty()) text(ctx.getString(R.string.pdf_none), body, 8);
        for (Appointment a : next) {
            text("• " + LabelUtils.appointment(a.at) + (a.label == null ? "" : " — " + a.label), body, 2);
        }

        y += 14;
        text(ctx.getString(R.string.pdf_footer), small, 0);
        finishPage();
    }

    private void ligne(int labelRes, String value) {
        text(ctx.getString(labelRes).replace(" *", "") + " : " + (value == null ? "—" : value), body, 2);
    }

    /** Paragraphe avec retour à la ligne et sens d'écriture automatique (arabe = droite à gauche). */
    private void text(String s, TextPaint paint, int after) {
        int width = PAGE_W - 2 * MARGIN;
        StaticLayout layout = StaticLayout.Builder.obtain(s, 0, s.length(), paint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(2, 1f)
                .build();
        if (y + layout.getHeight() > PAGE_H - MARGIN) {
            finishPage();
            newPage();
        }
        canvas.save();
        canvas.translate(MARGIN, y);
        layout.draw(canvas);
        canvas.restore();
        y += layout.getHeight() + after;
    }

    private void newPage() {
        pageNo++;
        page = doc.startPage(new PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create());
        canvas = page.getCanvas();
        y = MARGIN;
    }

    private void finishPage() {
        canvas.drawText("CHIFAA · " + pageNo, PAGE_W - MARGIN - 50, PAGE_H - 24, small);
        doc.finishPage(page);
    }

    /** Nom de fichier proposé : chifaa_resume_medecin_2026-11-26.pdf */
    public static String fileName() {
        return "chifaa_resume_medecin_" + LocalDate.now() + ".pdf";
    }
}
