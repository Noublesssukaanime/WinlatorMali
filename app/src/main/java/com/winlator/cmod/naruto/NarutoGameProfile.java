package com.winlator.cmod.naruto;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class NarutoGameProfile {
    private static final String PREFS_NAME = "naruto_launcher_profiles";
    private static final String KEY_PROFILES = "profiles_json";

    public String id;
    public String title;
    public String subtitle;
    public String accentHex;
    public String exeHint;
    public String folderPath;
    public String exePath;

    public int fpsLimit = 30;
    public boolean fpsOverlay = true;
    public String aspectMode = "WIDE"; // "16:9" or "WIDE"
    public boolean fsrEnabled = true;
    public float fsrSharpness = 1.0f;
    public String gameLanguage = "english";
    public String voiceLanguage = "japanese";

    public NarutoGameProfile(String id, String title, String subtitle, String accentHex, String exeHint) {
        this.id = id;
        this.title = title;
        this.subtitle = subtitle;
        this.accentHex = accentHex;
        this.exeHint = exeHint;
        this.folderPath = "";
        this.exePath = "";
    }

    public boolean isConfigured() {
        return folderPath != null && !folderPath.isEmpty() && exePath != null && !exePath.isEmpty();
    }

    public void applyRecommendedSettings() {
        fpsLimit = 30;
        fpsOverlay = true;
        aspectMode = "WIDE";
        fsrEnabled = true;
        fsrSharpness = 1.0f;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("id", id);
        obj.put("title", title);
        obj.put("subtitle", subtitle);
        obj.put("accentHex", accentHex);
        obj.put("exeHint", exeHint);
        obj.put("folderPath", folderPath != null ? folderPath : "");
        obj.put("exePath", exePath != null ? exePath : "");
        obj.put("fpsLimit", fpsLimit);
        obj.put("fpsOverlay", fpsOverlay);
        obj.put("aspectMode", aspectMode != null ? aspectMode : "WIDE");
        obj.put("fsrEnabled", fsrEnabled);
        obj.put("fsrSharpness", fsrSharpness);
        obj.put("gameLanguage", gameLanguage != null ? gameLanguage : "english");
        obj.put("voiceLanguage", voiceLanguage != null ? voiceLanguage : "japanese");
        return obj;
    }

    public static NarutoGameProfile fromJson(JSONObject obj) {
        NarutoGameProfile p = new NarutoGameProfile(
                obj.optString("id", "custom"),
                obj.optString("title", "Naruto Game"),
                obj.optString("subtitle", "PC Edition"),
                obj.optString("accentHex", "#FF7A1A"),
                obj.optString("exeHint", "")
        );
        p.folderPath = obj.optString("folderPath", "");
        p.exePath = obj.optString("exePath", "");
        p.fpsLimit = obj.optInt("fpsLimit", 30);
        p.fpsOverlay = obj.optBoolean("fpsOverlay", true);
        p.aspectMode = obj.optString("aspectMode", "WIDE");
        p.fsrEnabled = obj.optBoolean("fsrEnabled", true);
        p.fsrSharpness = (float) obj.optDouble("fsrSharpness", 1.0);
        p.gameLanguage = obj.optString("gameLanguage", "english");
        p.voiceLanguage = obj.optString("voiceLanguage", "japanese");
        return p;
    }

    public static List<NarutoGameProfile> getDefaultProfiles() {
        List<NarutoGameProfile> list = new ArrayList<>();
        list.add(new NarutoGameProfile("storm2", "ULTIMATE NINJA STORM 2", "Naruto Shippuden · PC", "#FF8C1A", "NSUNS2.exe"));
        list.add(new NarutoGameProfile("storm3", "ULTIMATE NINJA STORM 3", "Full Burst · PC", "#E53935", "NS3FB.exe"));
        list.add(new NarutoGameProfile("revolution", "STORM REVOLUTION", "Ninja Escapades · PC", "#FBC02D", "NSUNSR.exe"));
        list.add(new NarutoGameProfile("storm4", "ULTIMATE NINJA STORM 4", "Road to Boruto / Evolution", "#7E57C2", "NSUNS4.exe"));
        list.add(new NarutoGameProfile("connections", "STORM CONNECTIONS", "Naruto x Boruto · PC", "#FF5722", "NSC.exe"));
        return list;
    }

    public static List<NarutoGameProfile> loadProfiles(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_PROFILES, "");
        if (raw == null || raw.isEmpty()) {
            List<NarutoGameProfile> defaults = getDefaultProfiles();
            saveProfiles(context, defaults);
            return defaults;
        }
        List<NarutoGameProfile> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                list.add(fromJson(arr.getJSONObject(i)));
            }
        } catch (JSONException e) {
            return getDefaultProfiles();
        }
        return list.isEmpty() ? getDefaultProfiles() : list;
    }

    public static void saveProfiles(Context context, List<NarutoGameProfile> profiles) {
        JSONArray arr = new JSONArray();
        for (NarutoGameProfile p : profiles) {
            try {
                arr.put(p.toJson());
            } catch (JSONException ignored) {}
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_PROFILES, arr.toString())
                .apply();
    }

    public static NarutoGameProfile findById(Context context, String id) {
        for (NarutoGameProfile p : loadProfiles(context)) {
            if (p.id.equals(id)) return p;
        }
        return null;
    }

    public static void updateProfile(Context context, NarutoGameProfile updated) {
        List<NarutoGameProfile> list = loadProfiles(context);
        boolean found = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(updated.id)) {
                list.set(i, updated);
                found = true;
                break;
            }
        }
        if (!found) list.add(updated);
        saveProfiles(context, list);
    }
}
