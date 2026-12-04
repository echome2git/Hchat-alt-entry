package h.fcocr;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

final class TaskStore {
    private final Context app;
    private final File root;
    private int seq;

    TaskStore(Context context) {
        app = context.getApplicationContext();
        root = new File(app.getFilesDir(), "tasks");
        SQLiteDatabase db = AppDb.open(app).getWritableDatabase();
        FcLog.i("数据库就绪 path=" + app.getDatabasePath(AppDb.NAME).getAbsolutePath());
        importLegacy(db);
    }

    synchronized Task create(String name) {
        Task task = new Task();
        task.id = System.currentTimeMillis() + "_" + (seq++);
        task.name = name == null ? "" : name.trim();
        if (task.name.length() == 0) task.name = "未命名任务";
        task.created = System.currentTimeMillis();
        save(task);
        FcLog.i("新建任务 id=" + task.id + " name=" + task.name);
        return task;
    }

    synchronized List<Task> list() {
        ArrayList<Task> out = new ArrayList<Task>();
        SQLiteDatabase db = AppDb.open(app).getWritableDatabase();
        Cursor cursor = null;
        try {
            cursor = db.rawQuery("SELECT id FROM task ORDER BY created DESC", null);
            while (cursor.moveToNext()) {
                Task task = loadTask(db, cursor.getString(0));
                if (task != null) out.add(task);
            }
        } catch (Throwable e) {
            FcLog.err("读取任务列表失败", e);
        } finally {
            if (cursor != null) cursor.close();
        }
        return out;
    }

    synchronized Task load(String id) {
        if (id == null || id.length() == 0) return null;
        try {
            return loadTask(AppDb.open(app).getWritableDatabase(), id);
        } catch (Throwable e) {
            FcLog.err("读取任务失败 id=" + id, e);
            return null;
        }
    }

    synchronized void save(Task task) {
        if (task == null || task.id == null || task.id.length() == 0) return;
        SQLiteDatabase db = AppDb.open(app).getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues taskRow = new ContentValues();
            taskRow.put("id", task.id);
            taskRow.put("name", task.name == null ? "" : task.name);
            taskRow.put("created", task.created);
            db.insertWithOnConflict("task", null, taskRow, SQLiteDatabase.CONFLICT_REPLACE);
            db.delete("bill", "task_id=?", new String[]{task.id});
            for (int i = 0; i < task.bills.size(); i++) {
                Bill bill = task.bills.get(i);
                ContentValues row = new ContentValues();
                row.put("task_id", task.id);
                row.put("pos", i);
                row.put("image", text(bill.image));
                row.put("title", text(bill.title));
                row.put("paid", text(bill.paid));
                row.put("origin", text(bill.origin));
                row.put("time", text(bill.time));
                row.put("pay", text(bill.pay));
                row.put("tail", text(bill.tail));
                row.put("discount", text(bill.discount));
                row.put("error", text(bill.error));
                db.insertOrThrow("bill", null, row);
            }
            db.setTransactionSuccessful();
            FcLog.i("已保存任务 id=" + task.id + " bills=" + task.bills.size() + " db=" + AppDb.NAME);
        } catch (Throwable e) {
            FcLog.err("保存任务失败 id=" + task.id, e);
        } finally {
            db.endTransaction();
        }
    }

    synchronized boolean updateBill(String taskId, int index, String origin, String paid, String tail, String time) {
        Task task = load(taskId);
        if (task == null || index < 0 || index >= task.bills.size()) {
            FcLog.i("修改单据失败 id=" + taskId + " index=" + index);
            return false;
        }
        Bill bill = task.bills.get(index);
        FcLog.i("修改前 id=" + taskId + " index=" + index
            + " 原价=" + bill.origin + " 实付价=" + bill.paid
            + " 尾号=" + bill.tail + " 时间=" + bill.time + " error=" + bill.error);
        bill.origin = origin == null ? "" : origin;
        bill.paid = paid == null ? "" : paid;
        bill.tail = tail == null ? "" : tail;
        bill.time = time == null ? "" : time;
        bill.error = "";
        Stats.apply(task.bills);
        save(task);
        FcLog.i("修改后 id=" + taskId + " index=" + index
            + " 原价=" + bill.origin + " 实付价=" + bill.paid
            + " 尾号=" + bill.tail + " 时间=" + bill.time
            + " counted=" + bill.counted + " duplicate=" + bill.duplicate);
        return true;
    }

    synchronized boolean deleteBill(String taskId, int index) {
        Task task = load(taskId);
        if (task == null || index < 0 || index >= task.bills.size()) {
            FcLog.i("删除单据失败 id=" + taskId + " index=" + index);
            return false;
        }
        Bill bill = task.bills.remove(index);
        deleteImage(taskId, bill.image);
        Stats.apply(task.bills);
        save(task);
        FcLog.i("已删除单据 id=" + taskId + " index=" + index
            + " 商户=" + bill.title + " 原价=" + bill.origin + " 实付价=" + bill.paid
            + " 尾号=" + bill.tail + " 时间=" + bill.time + " left=" + task.bills.size());
        return true;
    }

    synchronized void delete(String id) {
        SQLiteDatabase db = AppDb.open(app).getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("bill", "task_id=?", new String[]{id == null ? "" : id});
            db.delete("task", "id=?", new String[]{id == null ? "" : id});
            db.setTransactionSuccessful();
        } catch (Throwable e) {
            FcLog.err("删除任务记录失败 id=" + id, e);
        } finally {
            db.endTransaction();
        }
        File dir = taskDir(id);
        deleteDir(dir);
        FcLog.i("已删除任务 id=" + id + " path=" + dir.getAbsolutePath());
    }

    synchronized File imageFile(String taskId, String relative) {
        if (relative == null || relative.length() == 0) return new File(taskDir(taskId), "missing");
        return new File(taskDir(taskId), relative);
    }

    synchronized String copyImage(String taskId, Uri uri, int index) {
        File dir = new File(taskDir(taskId), "images");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            FcLog.i("图片目录不可用 dir=" + dir.getAbsolutePath());
            return null;
        }
        String name = System.currentTimeMillis() + "_" + index + ".img";
        File dst = new File(dir, name);
        InputStream in = null;
        FileOutputStream out = null;
        try {
            in = app.getContentResolver().openInputStream(uri);
            if (in == null) {
                FcLog.i("输入流为空 uri=" + uri);
                return null;
            }
            out = new FileOutputStream(dst);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
            FcLog.i("已保存图片 len=" + dst.length() + " path=" + dst.getAbsolutePath());
            return "images/" + name;
        } catch (Throwable e) {
            FcLog.err("复制图片失败 uri=" + uri, e);
            if (dst.exists() && !dst.delete()) FcLog.i("删除失败图片失败 path=" + dst.getAbsolutePath());
            return null;
        } finally {
            try {
                if (in != null) in.close();
            } catch (Throwable e) {
                FcLog.i("关闭图片输入失败 err=" + e);
            }
            try {
                if (out != null) out.close();
            } catch (Throwable e) {
                FcLog.i("关闭图片输出失败 err=" + e);
            }
        }
    }

    private void importLegacy(SQLiteDatabase db) {
        if (meta(db, "imported_files").length() > 0) return;
        File[] kids = root.listFiles();
        int imported = 0;
        ArrayList<File> importedJson = new ArrayList<File>();
        db.beginTransaction();
        try {
            if (kids != null) {
                for (int i = 0; i < kids.length; i++) {
                    if (!kids[i].isDirectory()) continue;
                    File json = new File(kids[i], "task.json");
                    Task task = readLegacy(json);
                    if (task == null) continue;
                    task.id = kids[i].getName();
                    writeImported(db, task);
                    importedJson.add(json);
                    imported++;
                    FcLog.i("导入旧任务 id=" + task.id + " name=" + task.name + " bills=" + task.bills.size());
                }
            }
            ContentValues flag = new ContentValues();
            flag.put("k", "imported_files");
            flag.put("v", "1");
            db.insertWithOnConflict("meta", null, flag, SQLiteDatabase.CONFLICT_REPLACE);
            db.setTransactionSuccessful();
        } catch (Throwable e) {
            FcLog.err("导入旧任务失败", e);
            return;
        } finally {
            db.endTransaction();
        }
        for (int i = 0; i < importedJson.size(); i++) {
            File json = importedJson.get(i);
            if (json.isFile() && !json.delete()) FcLog.i("删除旧任务文件失败 path=" + json.getAbsolutePath());
        }
        FcLog.i("旧任务导入完成 count=" + imported);
    }

    private void writeImported(SQLiteDatabase db, Task task) {
        ContentValues taskRow = new ContentValues();
        taskRow.put("id", task.id);
        taskRow.put("name", task.name == null ? "" : task.name);
        taskRow.put("created", task.created);
        db.insertWithOnConflict("task", null, taskRow, SQLiteDatabase.CONFLICT_REPLACE);
        db.delete("bill", "task_id=?", new String[]{task.id});
        for (int i = 0; i < task.bills.size(); i++) {
            Bill bill = task.bills.get(i);
            ContentValues row = new ContentValues();
            row.put("task_id", task.id);
            row.put("pos", i);
            row.put("image", text(bill.image));
            row.put("title", text(bill.title));
            row.put("paid", text(bill.paid));
            row.put("origin", text(bill.origin));
            row.put("time", text(bill.time));
            row.put("pay", text(bill.pay));
            row.put("tail", text(bill.tail));
            row.put("discount", text(bill.discount));
            row.put("error", text(bill.error));
            db.insertOrThrow("bill", null, row);
        }
    }

    private Task loadTask(SQLiteDatabase db, String id) {
        Cursor cursor = null;
        try {
            cursor = db.rawQuery("SELECT name, created FROM task WHERE id=?", new String[]{id});
            if (!cursor.moveToFirst()) return null;
            Task task = new Task();
            task.id = id;
            task.name = cursor.getString(0);
            task.created = cursor.getLong(1);
            cursor.close();
            cursor = null;
            loadBills(db, task);
            Stats.apply(task.bills);
            return task;
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    private void loadBills(SQLiteDatabase db, Task task) {
        Cursor cursor = null;
        try {
            cursor = db.rawQuery(
                "SELECT image, title, paid, origin, time, pay, tail, discount, error FROM bill WHERE task_id=? ORDER BY pos ASC",
                new String[]{task.id});
            while (cursor.moveToNext()) {
                Bill bill = new Bill();
                bill.image = text(cursor.getString(0));
                bill.title = text(cursor.getString(1));
                bill.paid = text(cursor.getString(2));
                bill.origin = text(cursor.getString(3));
                bill.time = text(cursor.getString(4));
                bill.pay = text(cursor.getString(5));
                bill.tail = text(cursor.getString(6));
                bill.discount = text(cursor.getString(7));
                bill.error = text(cursor.getString(8));
                task.bills.add(bill);
            }
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    private String meta(SQLiteDatabase db, String key) {
        Cursor cursor = null;
        try {
            cursor = db.rawQuery("SELECT v FROM meta WHERE k=?", new String[]{key});
            if (!cursor.moveToFirst()) return "";
            String value = cursor.getString(0);
            return value == null ? "" : value;
        } catch (Throwable e) {
            FcLog.err("读取导入标记失败", e);
            return "";
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    private Task readLegacy(File file) {
        if (file == null || !file.isFile()) return null;
        FileInputStream in = null;
        try {
            in = new FileInputStream(file);
            byte[] buf = new byte[(int) file.length()];
            int off = 0;
            while (off < buf.length) {
                int n = in.read(buf, off, buf.length - off);
                if (n < 0) break;
                off += n;
            }
            JSONObject o = new JSONObject(new String(buf, 0, off, StandardCharsets.UTF_8));
            Task task = new Task();
            task.id = o.optString("id", "");
            task.name = o.optString("name", "");
            task.created = o.optLong("created", 0L);
            JSONArray bills = o.optJSONArray("bills");
            if (bills != null) {
                for (int i = 0; i < bills.length(); i++) task.bills.add(Bill.fromJson(bills.optJSONObject(i)));
            }
            return task;
        } catch (Throwable e) {
            FcLog.err("读取旧任务失败 path=" + file.getAbsolutePath(), e);
            return null;
        } finally {
            try {
                if (in != null) in.close();
            } catch (Throwable e) {
                FcLog.i("关闭旧任务输入失败 err=" + e);
            }
        }
    }

    private void deleteImage(String taskId, String relative) {
        File image = imageFile(taskId, relative);
        File dir = taskDir(taskId);
        try {
            String imagePath = image.getCanonicalPath();
            String dirPath = dir.getCanonicalPath();
            if (image.isFile() && imagePath.startsWith(dirPath + File.separator)) {
                if (image.delete()) FcLog.i("已删除图片 path=" + imagePath);
                else FcLog.i("删除图片失败 path=" + imagePath);
            } else {
                FcLog.i("没有可删图片 path=" + imagePath);
            }
        } catch (Throwable e) {
            FcLog.err("删除图片失败 id=" + taskId, e);
        }
    }

    private File taskDir(String id) {
        return new File(root, id == null ? "" : id);
    }

    private void deleteDir(File dir) {
        if (dir == null || !dir.exists()) return;
        File[] kids = dir.listFiles();
        if (kids != null) {
            for (int i = 0; i < kids.length; i++) {
                if (kids[i].isDirectory()) deleteDir(kids[i]);
                else if (!kids[i].delete()) FcLog.i("删除文件失败 path=" + kids[i].getAbsolutePath());
            }
        }
        if (!dir.delete()) FcLog.i("删除目录失败 path=" + dir.getAbsolutePath());
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    static final class Task {
        String id = "";
        String name = "";
        long created;
        final ArrayList<Bill> bills = new ArrayList<Bill>();
    }
}
