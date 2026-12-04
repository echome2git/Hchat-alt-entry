package h.fcocr;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

public final class LicenseActivity extends AppCompatActivity {
    private TextView codeView;
    private EditText cardView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (License.activated(this)) {
            openMain();
            return;
        }
        setContentView(R.layout.activity_license);
        setSupportActionBar(findViewById(R.id.toolbar));
        if (getSupportActionBar() != null) getSupportActionBar().setTitle("激活");
        codeView = findViewById(R.id.device_code);
        cardView = findViewById(R.id.card);
        TextView statusView = findViewById(R.id.status);
        String status = License.savedStatus(this);
        if (status.length() == 0) {
            statusView.setVisibility(View.GONE);
        } else {
            statusView.setVisibility(View.VISIBLE);
            statusView.setText(status);
        }
        String code = License.deviceCode(this);
        codeView.setText(License.showCode(code));
        FcLog.i("打开激活页 device=" + License.showCode(code) + " status=" + status);
        findViewById(R.id.copy_code).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (clipboard == null) return;
                String text = codeView.getText() == null ? "" : codeView.getText().toString();
                clipboard.setPrimaryClip(ClipData.newPlainText("设备码", text));
                Toast.makeText(LicenseActivity.this, "已复制设备码", Toast.LENGTH_SHORT).show();
                FcLog.i("复制设备码 device=" + text);
            }
        });
        findViewById(R.id.activate).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String card = cardView.getText() == null ? "" : cardView.getText().toString();
                String err = License.activate(LicenseActivity.this, card);
                if (err.length() > 0) {
                    Toast.makeText(LicenseActivity.this, err, Toast.LENGTH_LONG).show();
                    return;
                }
                Toast.makeText(LicenseActivity.this, License.successText(LicenseActivity.this), Toast.LENGTH_LONG).show();
                openMain();
            }
        });
    }

    private void openMain() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
