package com.ash.attendance;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.HashMap;
import java.util.Map;

/** One database per local profile. Each verified page is committed as a single transaction. */
final class StudyDatabase extends SQLiteOpenHelper {
    private static final Map<String, StudyDatabase> OPEN = new HashMap<>();
    private final SharedPreferences legacy;

    static synchronized StudyDatabase get(Context context) {
        String profile = AcademicProfile.id(context);
        String name = "study-" + profile + ".db";
        String path = context.getDatabasePath(name).getAbsolutePath();
        StudyDatabase db = OPEN.get(path);
        if (db == null) {
            db = new StudyDatabase(context, name, profile);
            OPEN.put(path, db);
        }
        return db;
    }

    private StudyDatabase(Context c, String name, String profile) {
        super(c.getApplicationContext(), name, null, 1);
        legacy = c.getSharedPreferences("academic_study" + profile, Context.MODE_PRIVATE);
        setWriteAheadLoggingEnabled(true);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE records (id TEXT PRIMARY KEY, body TEXT NOT NULL)");
        // SQLiteOpenHelper wraps onCreate in a transaction. Leave the previous store intact.
        for (Map.Entry<String, ?> entry : legacy.getAll().entrySet()) {
            String id = entry.getKey();
            if ((id.startsWith("local:") || id.startsWith("site:") || id.startsWith("portal:"))
                    && entry.getValue() instanceof String value)
                db.execSQL("INSERT INTO records VALUES(?,?)", new Object[]{id, value});
        }
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int next) {
        throw new IllegalStateException("Unsupported study database upgrade");
    }

    Map<String, String> rows(boolean sites) {
        Map<String, String> result = new HashMap<>();
        String clause = sites ? "id GLOB 'site:*'" : "id GLOB 'local:*' OR id GLOB 'portal:*'";
        try (Cursor cursor = getReadableDatabase().query("records", new String[]{"id", "body"}, clause,
                null, null, null, null)) {
            while (cursor.moveToNext()) result.put(cursor.getString(0), cursor.getString(1));
        }
        return result;
    }

    String read(String key) {
        try (Cursor cursor = getReadableDatabase().query("records", new String[]{"body"}, "id=?",
                new String[]{key}, null, null, null)) {
            return cursor.moveToFirst() ? cursor.getString(0) : "{}";
        }
    }

    void write(Map<String, String> changes) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransactionNonExclusive();
        try {
            for (Map.Entry<String, String> change : changes.entrySet()) {
                if (change.getValue() == null) db.delete("records", "id=?", new String[]{change.getKey()});
                else {
                    ContentValues values = new ContentValues();
                    values.put("id", change.getKey());
                    values.put("body", change.getValue());
                    db.insertWithOnConflict("records", null, values, SQLiteDatabase.CONFLICT_REPLACE);
                }
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    static synchronized void closeTestDatabase(Context c) {
        String name = "study-" + AcademicProfile.id(c) + ".db";
        StudyDatabase db = OPEN.remove(c.getDatabasePath(name).getAbsolutePath());
        if (db != null) db.close();
    }
}
