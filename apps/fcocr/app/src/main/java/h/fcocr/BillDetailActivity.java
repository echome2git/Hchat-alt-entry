package h.fcocr;

import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.io.File;

public final class BillDetailActivity extends AppCompatActivity {
    private String taskId = "";
    private int index = -1;
    private EditText originView;
    private EditText paidView;
    private EditText tailView;
    private EditText timeView;
    private Bitmap photo;

    static void open(Context context, String taskId, int index) {
        Intent intent = new Intent(context, BillDetailActivity.class);
        intent.putExtra("id", taskId);
        intent.putExtra("index", index);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!License.enter(this)) return;
        taskId = getIntent().getStringExtra("id");
        if (taskId == null) taskId = "";
        index = getIntent().getIntExtra("index", -1);
        setContentView(R.layout.activity_bill);
        setSupportActionBar(findViewById(R.id.toolbar));
        originView = findViewById(R.id.origin);
        paidView = findViewById(R.id.paid);
        tailView = findViewById(R.id.tail);
        timeView = findViewById(R.id.time);
        findViewById(R.id.save).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                save();
            }
        });
        findViewById(R.id.delete).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmDelete();
            }
        });
        show();
    }

    @Override
    protected void onDestroy() {
        if (photo != null && !photo.isRecycled()) photo.recycle();
        photo = null;
        super.onDestroy();
    }

    private void show() {
        TaskStore.Task task = FcApp.store().load(taskId);
        if (task == null || index < 0 || index >= task.bills.size()) {
            Toast.makeText(this, "这条结果已经不在了", Toast.LENGTH_SHORT).show();
            FcLog.i("单据不存在 id=" + taskId + " index=" + index);
            finish();
            return;
        }
        Bill bill = task.bills.get(index);
        String title = bill.title == null || bill.title.length() == 0 ? "未识别商户" : bill.title;
        if (getSupportActionBar() != null) getSupportActionBar().setTitle(title);
        originView.setText(bill.origin == null ? "" : bill.origin);
        paidView.setText(bill.paid == null ? "" : bill.paid);
        tailView.setText(bill.tail == null ? "" : bill.tail);
        timeView.setText(bill.time == null ? "" : bill.time);
        TextView summary = findViewById(R.id.summary);
        String state;
        if (bill.duplicate) state = "重复，未计入";
        else if (bill.counted) state = "已计入";
        else if (bill.error != null && bill.error.length() > 0) state = bill.error;
        else state = "未计入";
        String pay = bill.pay == null || bill.pay.length() == 0 ? "未识别" : bill.pay;
        String discount = bill.discount == null || bill.discount.length() == 0 ? "无" : bill.discount;
        summary.setText("商户：" + title
            + "\n支付方式：" + pay
            + "\n优惠：" + discount
            + "\n状态：" + state);
        ImageView image = findViewById(R.id.photo);
        File file = FcApp.store().imageFile(taskId, bill.image);
        if (!file.isFile()) {
            image.setVisibility(View.GONE);
            FcLog.i("原图不存在 path=" + file.getAbsolutePath());
            return;
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        int sample = 1;
        long pixels = (long) bounds.outWidth * (long) bounds.outHeight;
        while (sample < 16 && pixels / ((long) sample * sample) > 1500000L) sample = sample * 2;
        BitmapFactory.Options opt = new BitmapFactory.Options();
        opt.inSampleSize = sample;
        Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), opt);
        if (bitmap == null) {
            image.setVisibility(View.GONE);
            FcLog.i("原图解码失败 path=" + file.getAbsolutePath());
            return;
        }
        image.setVisibility(View.VISIBLE);
        image.setImageBitmap(bitmap);
        if (photo != null && photo != bitmap && !photo.isRecycled()) photo.recycle();
        photo = bitmap;
        FcLog.i("显示单据 id=" + taskId + " index=" + index + " sample=" + sample
            + " path=" + file.getAbsolutePath());
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this)
            .setTitle("删除这张")
            .setMessage("确定删除这张交单图片？识别结果会一起去掉，统计按剩下的单据重算。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    boolean ok = FcApp.store().deleteBill(taskId, index);
                    if (!ok) {
                        Toast.makeText(BillDetailActivity.this, "删除失败", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Toast.makeText(BillDetailActivity.this, "已删除，统计已更新", Toast.LENGTH_SHORT).show();
                    finish();
                }
            })
            .show();
    }

    private void save() {
        String originRaw = text(originView);
        String paidRaw = text(paidView);
        String tail = text(tailView);
        String timeRaw = text(timeView);
        String origin = "";
        String paid = "";
        if (originRaw.length() > 0) {
            origin = Money.amount(originRaw);
            if (origin.length() == 0) {
                Toast.makeText(this, "原价不是金额", Toast.LENGTH_SHORT).show();
                FcLog.i("原价无效 id=" + taskId + " index=" + index + " raw=" + originRaw);
                return;
            }
        }
        if (paidRaw.length() > 0) {
            paid = Money.amount(paidRaw);
            if (paid.length() == 0) {
                Toast.makeText(this, "实付价不是金额", Toast.LENGTH_SHORT).show();
                FcLog.i("实付价无效 id=" + taskId + " index=" + index + " raw=" + paidRaw);
                return;
            }
        }
        if (tail.length() > 0 && !digits(tail)) {
            Toast.makeText(this, "尾号只填数字", Toast.LENGTH_SHORT).show();
            FcLog.i("尾号无效 id=" + taskId + " index=" + index + " raw=" + tail);
            return;
        }
        String time = timeRaw;
        if (timeRaw.length() > 0) {
            String parsed = Money.time(timeRaw);
            if (parsed.length() > 0) time = parsed;
        }
        boolean ok = FcApp.store().updateBill(taskId, index, origin, paid, tail, time);
        if (!ok) {
            Toast.makeText(this, "保存失败", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, "已保存，统计已更新", Toast.LENGTH_SHORT).show();
        finish();
    }

    private static String text(EditText view) {
        if (view.getText() == null) return "";
        return view.getText().toString().trim();
    }

    private static boolean digits(String text) {
        if (text.length() < 2 || text.length() > 6) return false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }
}
