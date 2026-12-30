package com.example.chifaa;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.chifaa.models.Checkin;
import com.example.chifaa.utils.ValidationUtils;
import com.example.chifaa.utils.ValidationUtils.AppointmentResult;

import org.junit.Test;

import java.time.LocalDateTime;

/** Améliorations v5 : humeur, intensité des effets, rendez-vous, journal. */
public class AmeliorationsTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 26, 18, 0);

    @Test
    public void humeurEtIntensite() {
        assertFalse(ValidationUtils.isValidMood(0));
        assertTrue(ValidationUtils.isValidMood(1));
        assertTrue(ValidationUtils.isValidMood(5));
        assertFalse(ValidationUtils.isValidMood(6));
        assertTrue(ValidationUtils.isValidIntensity(0));
        assertTrue(ValidationUtils.isValidIntensity(3));
        assertFalse(ValidationUtils.isValidIntensity(4));
    }

    @Test
    public void intensiteDesBilans() {
        Checkin c = new Checkin();
        c.sideEffects.add("Fatigue");
        c.sideEffects.add("Nausea");
        c.intensities.put("Fatigue", 3);
        // Nausea : bilan d'avant la v5, intensité inconnue -> « modéré » (2)
        assertEquals(3, c.intensityOf("Fatigue"));
        assertEquals(2, c.intensityOf("Nausea"));
        assertEquals(0, c.intensityOf("Pain"));
        assertEquals(5, c.totalIntensity());
    }

    @Test
    public void rendezVous() {
        assertEquals(AppointmentResult.OK, ValidationUtils.validateAppointment("2026-12-03T10:30", "Consultation", NOW));
        assertEquals(AppointmentResult.OK, ValidationUtils.validateAppointment("2026-12-03T10:30", "", NOW));
        assertEquals(AppointmentResult.EMPTY, ValidationUtils.validateAppointment("", null, NOW));
        assertEquals(AppointmentResult.EMPTY, ValidationUtils.validateAppointment("03/12/2026", null, NOW));
        assertEquals(AppointmentResult.PAST, ValidationUtils.validateAppointment("2026-11-26T17:59", null, NOW));
        assertEquals(AppointmentResult.TOO_FAR, ValidationUtils.validateAppointment("2029-01-01T09:00", null, NOW));
        StringBuilder longLabel = new StringBuilder();
        for (int i = 0; i < 61; i++) longLabel.append('x');
        assertEquals(AppointmentResult.LABEL_TOO_LONG,
                ValidationUtils.validateAppointment("2026-12-03T10:30", longLabel.toString(), NOW));
    }

    @Test
    public void journal() {
        assertEquals(ValidationUtils.TextResult.EMPTY, ValidationUtils.validateText("  ", ValidationUtils.JOURNAL_MIN, ValidationUtils.JOURNAL_MAX));
        assertEquals(ValidationUtils.TextResult.TOO_SHORT, ValidationUtils.validateText("ok", ValidationUtils.JOURNAL_MIN, ValidationUtils.JOURNAL_MAX));
        assertEquals(ValidationUtils.TextResult.OK, ValidationUtils.validateText("Belle journée", ValidationUtils.JOURNAL_MIN, ValidationUtils.JOURNAL_MAX));
    }
}
