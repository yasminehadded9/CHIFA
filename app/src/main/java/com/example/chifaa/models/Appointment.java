package com.example.chifaa.models;

/** Un rendez-vous saisi par l'utilisatrice (table appointments, extension v5). */
public class Appointment {
    public String appointmentId;
    public String at;      // heure locale "yyyy-MM-ddTHH:mm"
    public String label;   // facultatif (60 caractères max)
}
