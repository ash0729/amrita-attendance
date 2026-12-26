package com.ash.attendance;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Manual marks using the official B.Tech 2023/2024 CYS evaluation pattern.
 * Theory and lab-integrated courses: CA 30 + mid-term 30 + end semester 40.
 * Lab courses (0-0-Z): CA 40 + mid-term 20 + end semester 40.
 * A raw score is converted with (obtained / max) * weight, so 7/10 on a 7.5 quiz becomes 5.25.
 */
final class MarksBook {
    private MarksBook() { }

    static final class Component {
        String name;
        double weight;
        double max;
        Double obtained;

        Component(String name, double weight, double max) {
            this.name = name;
            this.weight = weight;
            this.max = max;
        }

        double percent() {
            if (obtained == null || max <= 0) return Double.NaN;
            return obtained * 100.0 / max;
        }

        double converted() {
            if (obtained == null || max <= 0) return Double.NaN;
            return obtained / max * weight;
        }

        boolean internal() {
            return !"End semester".equals(name);
        }
    }

    static boolean labCourse(String code, String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        String c = code == null ? "" : code.toUpperCase(Locale.ROOT);
        return n.contains(" lab") || n.endsWith("lab") || n.contains("laboratory")
                || c.matches(".*\\d8\\d$");
    }

    static List<Component> defaults(boolean lab) {
        List<Component> out = new ArrayList<>();
        if (lab) {
            out.add(new Component("Lab CA 1", 20, 20));
            out.add(new Component("Mid-term", 20, 20));
            out.add(new Component("Lab CA 2", 20, 20));
        } else {
            out.add(new Component("CA 1", 7.5, 7.5));
            out.add(new Component("CA 2", 7.5, 7.5));
            out.add(new Component("Mid-term", 30, 30));
            out.add(new Component("CA 3", 7.5, 7.5));
            out.add(new Component("CA 4", 7.5, 7.5));
        }
        out.add(new Component("End semester", 40, 40));
        return out;
    }

    static double internalWeight(List<Component> components) {
        double sum = 0;
        for (Component c : components) if (c.internal()) sum += c.weight;
        return sum;
    }

    static double earned(List<Component> components, boolean internalOnly) {
        double sum = 0;
        for (Component c : components) {
            if (internalOnly && !c.internal()) continue;
            double v = c.converted();
            if (!Double.isNaN(v)) sum += v;
        }
        return sum;
    }

    static double enteredWeight(List<Component> components, boolean internalOnly) {
        double sum = 0;
        for (Component c : components) {
            if (internalOnly && !c.internal()) continue;
            if (c.obtained != null) sum += c.weight;
        }
        return sum;
    }

    static String format(double value) {
        if (Double.isNaN(value)) return "—";
        if (Math.abs(value - Math.rint(value)) < 0.001) return String.valueOf((int) Math.rint(value));
        return String.format(Locale.ROOT, "%.2f", value);
    }

    static JSONObject toJson(String kind, List<Component> components) throws Exception {
        JSONArray rows = new JSONArray();
        for (Component c : components) {
            JSONObject o = new JSONObject().put("name", c.name).put("weight", c.weight).put("max", c.max);
            if (c.obtained != null) o.put("obtained", c.obtained);
            rows.put(o);
        }
        return new JSONObject().put("kind", kind).put("components", rows);
    }

    static List<Component> fromJson(JSONObject data, boolean lab) {
        List<Component> fallback = defaults(lab);
        if (data == null) return fallback;
        JSONArray rows = data.optJSONArray("components");
        if (rows == null || rows.length() == 0) return fallback;
        List<Component> out = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject o = rows.optJSONObject(i);
            if (o == null) continue;
            Component c = new Component(o.optString("name", "Component"), o.optDouble("weight", 0), o.optDouble("max", 0));
            if (o.has("obtained") && !o.isNull("obtained")) c.obtained = o.optDouble("obtained");
            out.add(c);
        }
        return out.isEmpty() ? fallback : out;
    }
}
