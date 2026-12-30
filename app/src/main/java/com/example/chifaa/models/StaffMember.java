package com.example.chifaa.models;

/** Un compte du personnel (table staff). */
public class StaffMember {

    public String staffId;       // CR-01, AD-01…
    public String login;
    public String passwordHash;  // bcrypt (jamais le mot de passe en clair)
    public String role;          // Data steward, Clinical reviewer, Safety reviewer, Content team, Admin
    public boolean mfaEnabled;
    public boolean active;
    public String createdAt;
}
