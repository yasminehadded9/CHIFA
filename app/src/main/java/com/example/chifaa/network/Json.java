package com.example.chifaa.network;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Petits outils de lecture/écriture JSON (valeurs null comprises). */
public final class Json {

    private Json() { }

    /** Texte, ou null si absent / null. */
    public static String str(JSONObject o, String key) {
        return o == null || !o.has(key) || o.isNull(key) ? null : o.optString(key, null);
    }

    /** Entier, ou null si absent / null. */
    public static Integer integer(JSONObject o, String key) {
        if (o == null || !o.has(key) || o.isNull(key)) return null;
        Object v = o.opt(key);
        if (v instanceof Number) return ((Number) v).intValue();
        try {
            return Integer.parseInt(String.valueOf(v));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static int integer(JSONObject o, String key, int fallback) {
        Integer v = integer(o, key);
        return v == null ? fallback : v;
    }

    /** Nombre décimal, ou null. */
    public static Double number(JSONObject o, String key) {
        if (o == null || !o.has(key) || o.isNull(key)) return null;
        Object v = o.opt(key);
        return v instanceof Number ? ((Number) v).doubleValue() : null;
    }

    /** Booléen, ou null. */
    public static Boolean bool(JSONObject o, String key) {
        if (o == null || !o.has(key) || o.isNull(key)) return null;
        return o.optBoolean(key);
    }

    public static boolean bool(JSONObject o, String key, boolean fallback) {
        Boolean v = bool(o, key);
        return v == null ? fallback : v;
    }

    public static List<String> strings(JSONArray a) {
        List<String> list = new ArrayList<>();
        if (a == null) return list;
        for (int i = 0; i < a.length(); i++) if (!a.isNull(i)) list.add(a.optString(i));
        return list;
    }

    public static List<JSONObject> objects(JSONArray a) {
        List<JSONObject> list = new ArrayList<>();
        if (a == null) return list;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) list.add(o);
        }
        return list;
    }

    public static JSONArray array(Collection<String> values) {
        JSONArray a = new JSONArray();
        if (values != null) for (String v : values) a.put(v);
        return a;
    }

    /** Construction : Json.obj("cle", valeur, "cle2", valeur2…) ; une valeur null devient JSON null. */
    public static JSONObject obj(Object... keyValues) {
        JSONObject o = new JSONObject();
        try {
            for (int i = 0; i + 1 < keyValues.length; i += 2) {
                Object v = keyValues[i + 1];
                o.put((String) keyValues[i], v == null ? JSONObject.NULL : v);
            }
        } catch (JSONException e) {
            throw new IllegalArgumentException(e);
        }
        return o;
    }
}
