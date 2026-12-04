package h.fcocr;

import android.content.DialogInterface;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends AppCompatActivity {
    private TextView statsView;
    private TextView emptyView;
    private EditText tailView;
    private RowAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!License.enter(this)) return;
        setContentView(R.layout.activity_main);
        setSupportActionBar(findViewById(R.id.toolbar));
        if (getSupportActionBar() != null) getSupportActionBar().setSubtitle(License.barText(this));
        statsView = findViewById(R.id.stats);
        emptyView = findViewById(R.id.empty);
        tailView = findViewById(R.id.tail);
        RecyclerView list = findViewById(R.id.list);
        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new RowAdapter();
        list.setAdapter(adapter);
        tailView.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) {
                FcLog.i("首页查尾号 q=" + s);
                show();
            }
        });
        findViewById(R.id.create).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                askName();
            }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (isFinishing() || tailView == null) return;
        if (getSupportActionBar() != null) getSupportActionBar().setSubtitle(License.barText(this));
        show();
    }

    private void askName() {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        String now = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date());
        input.setText(now);
        input.setSelection(input.getText().length());
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        input.setPadding(pad, pad, pad, pad);
        new AlertDialog.Builder(this)
            .setTitle("新建识别任务")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("创建", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    String name = input.getText() == null ? "" : input.getText().toString().trim();
                    if (name.length() == 0) name = now;
                    TaskStore.Task task = FcApp.store().create(name);
                    TaskActivity.open(MainActivity.this, task.id, "");
                }
            })
            .show();
    }

    private void show() {
        String q = tailView.getText() == null ? "" : tailView.getText().toString().trim();
        List<TaskStore.Task> tasks = FcApp.store().list();
        ArrayList<Row> rows = new ArrayList<Row>();
        if (q.length() == 0) {
            statsView.setVisibility(View.GONE);
            for (int i = 0; i < tasks.size(); i++) {
                TaskStore.Task task = tasks.get(i);
                Row row = new Row();
                row.taskId = task.id;
                row.title = task.name;
                row.line = Stats.paidTotal(task.bills);
                int removed = 0;
                for (int j = 0; j < task.bills.size(); j++) {
                    if (task.bills.get(j).duplicate) removed++;
                }
                String when = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date(task.created));
                row.sub = when + (removed > 0 ? "    去掉 " + removed + " 笔" : "");
                rows.add(row);
            }
            emptyView.setText("还没有识别任务");
        } else {
            ArrayList<Bill> matched = new ArrayList<Bill>();
            for (int i = 0; i < tasks.size(); i++) {
                TaskStore.Task task = tasks.get(i);
                for (int j = 0; j < task.bills.size(); j++) {
                    Bill bill = task.bills.get(j);
                    if (!Stats.matchTail(bill, q)) continue;
                    matched.add(bill);
                    Row row = new Row();
                    row.taskId = task.id;
                    row.tail = q;
                    String name = bill.title == null || bill.title.length() == 0 ? "未识别商户" : bill.title;
                    if (bill.duplicate) name = "重复  " + name;
                    else if (!bill.counted) name = "未计入  " + name;
                    row.title = name;
                    row.line = "原价 " + blank(bill.origin) + "    实付 " + blank(bill.paid);
                    row.sub = task.name + "    卡号 " + blank(Stats.cardOf(bill)) + "    " + blank(bill.time);
                    rows.add(row);
                }
            }
            statsView.setVisibility(View.VISIBLE);
            statsView.setText("尾号 " + q + "，各任务单独去重，任务之间不合并\n" + Stats.report(matched, ""));
            emptyView.setText("没有这个尾号");
        }
        emptyView.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
        adapter.setRows(rows);
    }

    private static String blank(String value) {
        if (value == null || value.length() == 0) return "未识别";
        return value;
    }

    private static final class Row {
        String taskId = "";
        String tail = "";
        String title = "";
        String line = "";
        String sub = "";
    }

    private final class RowAdapter extends RecyclerView.Adapter<RowAdapter.Holder> {
        private final ArrayList<Row> rows = new ArrayList<Row>();

        void setRows(ArrayList<Row> next) {
            rows.clear();
            if (next != null) rows.addAll(next);
            notifyDataSetChanged();
        }

        @NonNull
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_row, parent, false);
            return new Holder(view);
        }

        public void onBindViewHolder(@NonNull Holder holder, int position) {
            final Row row = rows.get(position);
            holder.title.setText(row.title);
            holder.title.setTypeface(Typeface.DEFAULT_BOLD);
            holder.line.setText(row.line);
            holder.sub.setText(row.sub);
            holder.itemView.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    TaskActivity.open(MainActivity.this, row.taskId, row.tail);
                }
            });
            holder.itemView.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) {
                    if (row.tail.length() > 0) return false;
                    confirmDelete(row);
                    return true;
                }
            });
        }

        public int getItemCount() {
            return rows.size();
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

    private void confirmDelete(final Row row) {
        new AlertDialog.Builder(this)
            .setTitle("删除任务")
            .setMessage("确定删除「" + row.title + "」？")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    FcLog.i("首页删除任务 id=" + row.taskId);
                    FcApp.store().delete(row.taskId);
                    show();
                }
            })
            .show();
    }
}
