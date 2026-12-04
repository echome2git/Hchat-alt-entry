package h.fcocr;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

final class AppDb extends SQLiteOpenHelper {
    static final String NAME = "fcocr.db";
    private static AppDb one;

    private AppDb(Context context) {
        super(context.getApplicationContext(), NAME, null, 1);
    }

    static synchronized AppDb open(Context context) {
        if (one == null) one = new AppDb(context);
        return one;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE task ("
            + "id TEXT PRIMARY KEY,"
            + "name TEXT NOT NULL,"
            + "created INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE bill ("
            + "task_id TEXT NOT NULL,"
            + "pos INTEGER NOT NULL,"
            + "image TEXT NOT NULL,"
            + "title TEXT NOT NULL,"
            + "paid TEXT NOT NULL,"
            + "origin TEXT NOT NULL,"
            + "time TEXT NOT NULL,"
            + "pay TEXT NOT NULL,"
            + "tail TEXT NOT NULL,"
            + "discount TEXT NOT NULL,"
            + "error TEXT NOT NULL,"
            + "PRIMARY KEY (task_id, pos))");
        db.execSQL("CREATE TABLE license ("
            + "id INTEGER PRIMARY KEY CHECK (id = 1),"
            + "card TEXT NOT NULL,"
            + "activated_at INTEGER NOT NULL,"
            + "last_seen INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE meta (k TEXT PRIMARY KEY, v TEXT NOT NULL)");
        FcLog.i("已创建数据库 name=" + NAME);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        FcLog.i("数据库版本 old=" + oldVersion + " new=" + newVersion);
    }
}
