package com.example.chifaa.database;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

/**
 * Base SQLite LOCALE = copie hors ligne des fiches, de l'annuaire et des modules du jeu.
 *
 *  - onCreate()  : crée les 4 tables de la copie et y met le contenu de démonstration embarqué,
 *                  pour que l'appli fonctionne hors ligne dès le premier lancement ;
 *                  la synchronisation avec l'API (CatalogSync) le remplace ensuite.
 *  - onUpgrade() : v1–v6 -> v7 : les données personnelles quittent le téléphone (elles sont sur
 *                  le serveur PostgreSQL) ; toutes les anciennes tables sont supprimées.
 * Singleton (getInstance) pour n'ouvrir qu'une connexion.
 */
public class DatabaseHelper extends SQLiteOpenHelper {

    public static final String DATABASE_NAME = "chifaa.db";
    public static final int DATABASE_VERSION = 7;

    private static DatabaseHelper instance;

    public static synchronized DatabaseHelper getInstance(Context context) {
        if (instance == null) {
            instance = new DatabaseHelper(context.getApplicationContext());
        }
        return instance;
    }

    private DatabaseHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        for (String sql : DbSchema.CREATE_TABLES) db.execSQL(sql);
        for (String sql : DbSchema.INDEXES) db.execSQL(sql);
        DbSeeder.seedLibrary(db);
        DbSeeder.seedDirectory(db);
        DbSeeder.seedGame(db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 7) rebuild(db);
    }

    @Override
    public void onDowngrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        rebuild(db);
    }

    private void rebuild(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(false);
        for (String sql : new String[]{"trg_access_log_no_update", "trg_access_log_no_delete", "trg_staff_no_delete"}) {
            db.execSQL("DROP TRIGGER IF EXISTS " + sql);
        }
        for (String table : DbSchema.DROP_ORDER) db.execSQL("DROP TABLE IF EXISTS " + table);
        db.setForeignKeyConstraintsEnabled(true);
        onCreate(db);
    }

    /** Nombre de tables (vérification au démarrage, dans Logcat). */
    public int countTables() {
        android.database.Cursor c = getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' "
                        + "AND name <> 'android_metadata'", null);
        int n = c.moveToFirst() ? c.getInt(0) : 0;
        c.close();
        return n;
    }
}
