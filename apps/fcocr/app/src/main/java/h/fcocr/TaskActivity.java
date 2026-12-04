package h.fcocr;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;

public final class TaskActivity extends AppCompatActivity {
    private String taskId = "";
    private TaskStore.Task task;
    private TextView progressView;
    private TextView statsView;
    private EditText tailView;
    private TextView unrecognizedView;
    private boolean onlyUnrecognized;
    private BillAdapter adapter;
    private final Recognizer.Listener listener = new Recognizer.Listener() {
        public void onMessage(String id, String message) {
            if (!taskId.equals(id)) return;
            Toast.makeText(TaskActivity.this, message, Toast.LENGTH_LONG).show();
            FcLog.i("提示 id=" + id + " text=" + message);
        }

        public void onChanged(String id) {
            if (!taskId.equals(id)) return;
            reload();
        }
    };
    private final ActivityResultLauncher<String> picker = registerForActivityResult(
        new ActivityResultContracts.GetMultipleContents(),
        uris -> {
            if (uris == null || uris.isEmpty()) {
                FcLog.i("没有选择图片 id=" + taskId);
                return;
            }
            FcLog.i("选择图片 id=" + taskId + " count=" + uris.size());
            FcApp.recognizer().enqueue(taskId, uris);
        }
    );

    static void open(Context context, String id, String tail) {
        Intent intent = new Intent(context, TaskActivity.class);
        intent.putExtra("id", id);
        intent.putExtra("tail", tail == null ? "" : tail);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!License.enter(this)) return;
        taskId = getIntent().getStringExtra("id");
        if (taskId == null) taskId = "";
        setContentView(R.layout.activity_task);
        setSupportActionBar(findViewById(R.id.toolbar));
        progressView = findViewById(R.id.progress);
        statsView = findViewById(R.id.stats);
        tailView = findViewById(R.id.tail);
        unrecognizedView = findViewById(R.id.unrecognized);
        if (savedInstanceState != null) onlyUnrecognized = savedInstanceState.getBoolean("onlyUnrecognized");
        unrecognizedView.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                onlyUnrecognized = !onlyUnrecognized;
                FcLog.i("只看未识别 id=" + taskId + " on=" + onlyUnrecognized);
                show();
            }
        });
        RecyclerView list = findViewById(R.id.list);
        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new BillAdapter();
        list.setAdapter(adapter);
        String tail = getIntent().getStringExtra("tail");
        if (tail != null && tail.length() > 0) tailView.setText(tail);
        tailView.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) {
                FcLog.i("查尾号 id=" + taskId + " q=" + s);
                show();
            }
        });
        findViewById(R.id.pick).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (FcApp.recognizer().running(taskId)) {
                    Toast.makeText(TaskActivity.this, "这个任务还在识别", Toast.LENGTH_SHORT).show();
                    return;
                }
                picker.launch("image/*");
            }
        });
        reload();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean("onlyUnrecognized", onlyUnrecognized);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (isFinishing() || progressView == null) return;
        FcApp.recognizer().addListener(listener);
        reload();
    }

    @Override
    protected void onStop() {
        FcApp.recognizer().removeListener(listener);
        super.onStop();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_task, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.copy) {
            copyStats();
            return true;
        }
        if (item.getItemId() == R.id.delete) {
            confirmDelete();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void reload() {
        task = FcApp.store().load(taskId);
        if (task == null) {
            FcLog.i("任务已不存在 id=" + taskId);
            finish();
            return;
        }
        if (getSupportActionBar() != null) getSupportActionBar().setTitle(task.name);
        Recognizer recognizer = FcApp.recognizer();
        if (recognizer.running(taskId)) {
            progressView.setText("正在识别 " + recognizer.index() + "/" + recognizer.total() + "，请稍候");
        } else if (task.bills.isEmpty()) {
            progressView.setText("请选择订单图片。图里要有付款价格、商户、交易时间和卡号。");
        } else {
            progressView.setText("共 " + task.bills.size() + " 张");
        }
        show();
    }

    private void show() {
        if (task == null) return;
        String q = tailView.getText() == null ? "" : tailView.getText().toString().trim();
        statsView.setText(Stats.report(task.bills, q));
        int missed = 0;
        ArrayList<Bill> shown = new ArrayList<Bill>();
        for (int i = 0; i < task.bills.size(); i++) {
            Bill bill = task.bills.get(i);
            if (!Stats.matchTail(bill, q)) continue;
            if (Stats.unrecognized(bill)) missed++;
            if (onlyUnrecognized && !Stats.unrecognized(bill)) continue;
            shown.add(bill);
        }
        if (onlyUnrecognized) {
            unrecognizedView.setText("只看未识别 · " + missed + " 张");
            unrecognizedView.setBackgroundColor(Color.parseColor("#07C160"));
            unrecognizedView.setTextColor(Color.WHITE);
        } else {
            unrecognizedView.setText(missed > 0 ? "只看未识别 · " + missed + " 张" : "只看未识别");
            unrecognizedView.setBackgroundResource(R.drawable.bg_card);
            unrecognizedView.setTextColor(Color.parseColor("#07C160"));
        }
        adapter.setBills(shown);
    }

    private void copyStats() {
        String text = statsView.getText() == null ? "" : statsView.getText().toString();
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard == null) return;
        clipboard.setPrimaryClip(ClipData.newPlainText("交单统计", text));
        Toast.makeText(this, "已复制统计", Toast.LENGTH_SHORT).show();
        FcLog.i("复制统计 id=" + taskId + " text=" + text);
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this)
            .setTitle("删除任务")
            .setMessage("确定删除「" + (task == null ? "" : task.name) + "」？图片和识别结果会一起删除。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    FcLog.i("删除任务 id=" + taskId);
                    FcApp.store().delete(taskId);
                    finish();
                }
            })
            .show();
    }

    private final class BillAdapter extends RecyclerView.Adapter<BillAdapter.Holder> {
        private final ArrayList<Bill> bills = new ArrayList<Bill>();

        void setBills(ArrayList<Bill> next) {
            bills.clear();
            if (next != null) bills.addAll(next);
            notifyDataSetChanged();
        }

        @NonNull
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_row, parent, false);
            return new Holder(view);
        }

        public void onBindViewHolder(@NonNull Holder holder, int position) {
            final Bill bill = bills.get(position);
            String name = bill.title == null || bill.title.length() == 0 ? "未识别商户" : bill.title;
            if (bill.duplicate) name = "重复  " + name;
            else if (!bill.counted) name = "未计入  " + name;
            holder.title.setText(name);
            holder.title.setTextColor(bill.counted ? Color.parseColor("#222222") : Color.parseColor("#C87D2F"));
            holder.line.setText("原价 " + show(bill.origin) + "    实付 " + show(bill.paid));
            String card = Stats.cardOf(bill);
            String sub = "卡号 " + show(card) + "    " + show(bill.time);
            if (bill.pay != null && bill.pay.length() > 0) sub = sub + "\n" + bill.pay;
            if (bill.discount != null && bill.discount.length() > 0) sub = sub + "\n优惠 " + bill.discount;
            if (!bill.counted && !bill.duplicate) {
                String miss = missing(bill);
                if (miss.length() > 0) sub = miss + "\n" + sub;
            }
            holder.sub.setText(sub);
            holder.itemView.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    int index = -1;
                    if (task != null) {
                        for (int i = 0; i < task.bills.size(); i++) {
                            if (task.bills.get(i) == bill) {
                                index = i;
                                break;
                            }
                        }
                    }
                    if (index < 0) {
                        Toast.makeText(TaskActivity.this, "这条结果已经不在了", Toast.LENGTH_SHORT).show();
                        FcLog.i("打开单据失败 id=" + taskId);
                        return;
                    }
                    FcLog.i("查看单据 id=" + taskId + " index=" + index
                        + " 商户=" + bill.title + " 原价=" + bill.origin + " 实付价=" + bill.paid
                        + " 尾号=" + bill.tail + " 时间=" + bill.time);
                    BillDetailActivity.open(TaskActivity.this, taskId, index);
                }
            });
        }

        public int getItemCount() {
            return bills.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            final TextView title;
            final TextView line;
            final TextView sub;

            Holder(View itemView) {
                super(itemView);
                title = itemView.findViewById(R.id.title);
                line = itemView.findViewById(R.id.line);
                sub = itemView.findViewById(R.id.sub);
            }
        }
    }

    private static String show(String value) {
        if (value == null || value.length() == 0) return "未识别";
        return value;
    }

    private static String missing(Bill bill) {
        if (bill.error != null && bill.error.length() > 0) return bill.error;
        StringBuilder sb = new StringBuilder();
        if (bill.origin == null || bill.origin.length() == 0) sb.append("缺原价 ");
        if (bill.paid == null || bill.paid.length() == 0) sb.append("缺实付价 ");
        if (bill.pay == null || bill.pay.length() == 0) sb.append("缺支付方式 ");
        if (bill.time == null || bill.time.length() == 0) sb.append("缺时间 ");
        return sb.toString().trim();
    }
}
