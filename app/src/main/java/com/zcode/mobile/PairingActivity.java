package com.zcode.mobile;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;

import java.util.List;

/** Список компьютеров; добавление возможно только явным сканированием QR. */
public class PairingActivity extends AppCompatActivity {

    private final ActivityResultLauncher<ScanOptions> barcodeLauncher =
            registerForActivityResult(new ScanContract(), result -> {
                if (result.getContents() != null) {
                    handlePairInput(result.getContents());
                }
            });

    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted != null && granted) {
                    launchScanner();
                } else {
                    Toast.makeText(this, R.string.camera_permission_denied, Toast.LENGTH_LONG).show();
                }
            });

    private PrefStore prefStore;
    private LinearLayout deviceList;
    private boolean storageErrorShown;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LegacyPrivacyCleanup.run(this);
        setContentView(R.layout.activity_pairing);
        prefStore = new PrefStore(this);
        deviceList = findViewById(R.id.device_list);
        Button scanButton = findViewById(R.id.btn_scan_add);
        scanButton.setOnClickListener(v -> startScanFlow());
        findViewById(R.id.btn_settings).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
        // VIEW/deep-link intent намеренно игнорируются: URL содержит bearer-секрет.
    }

    @Override
    protected void onResume() {
        super.onResume();
        renderDeviceList();
        showStorageErrorOnce();
    }

    private void showStorageErrorOnce() {
        if (prefStore.hasStorageError() && !storageErrorShown) {
            storageErrorShown = true;
            Toast.makeText(this, R.string.storage_error, Toast.LENGTH_LONG).show();
        }
    }

    private void renderDeviceList() {
        deviceList.removeAllViews();
        List<PairedDevice> devices = prefStore.getDevices();
        for (PairedDevice device : devices) {
            View item = LayoutInflater.from(this).inflate(R.layout.item_device, deviceList, false);
            TextView nameView = item.findViewById(R.id.device_name);
            nameView.setText(device.name);
            applyStatus(item, device);
            item.setOnClickListener(v -> onDeviceClicked(device));
            item.findViewById(R.id.device_remove).setOnClickListener(v -> confirmRemove(device));
            deviceList.addView(item);
        }
        showStorageErrorOnce();
    }

    private void applyStatus(View item, PairedDevice device) {
        View dot = item.findViewById(R.id.device_status_dot);
        TextView metaView = item.findViewById(R.id.device_meta);
        String status = CredentialHealth.statusFor(prefStore, device.id);
        int dotColor;
        String statusText;
        switch (status) {
            case CredentialHealth.STATUS_VALID:
                dotColor = 0xFF22C55E;
                statusText = getString(R.string.cred_status_valid);
                break;
            case CredentialHealth.STATUS_STALE:
                dotColor = 0xFFEF4444;
                statusText = getString(R.string.cred_status_stale);
                break;
            default:
                dotColor = 0xFF6B6B72;
                statusText = getString(R.string.cred_status_unknown);
                break;
        }
        dot.setBackgroundTintList(ColorStateList.valueOf(dotColor));
        CharSequence when = android.text.format.DateFormat.format("MM-dd HH:mm", device.boundAt);
        metaView.setText(getString(R.string.device_meta_with_status, when, statusText));
    }

    private void onDeviceClicked(PairedDevice device) {
        if (CredentialHealth.STATUS_STALE.equals(CredentialHealth.statusFor(prefStore, device.id))) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.stale_title)
                    .setMessage(getString(R.string.stale_message, device.name))
                    .setPositiveButton(R.string.btn_rescan, (dialog, which) -> startScanFlow())
                    .setNegativeButton(R.string.dialog_cancel, null)
                    .setNeutralButton(R.string.btn_open_anyway, (dialog, which) -> enterRemote(device.id))
                    .show();
            return;
        }
        enterRemote(device.id);
    }

    private void confirmRemove(PairedDevice device) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.unbind_title)
                .setMessage(getString(R.string.unbind_message, device.name))
                .setPositiveButton(R.string.dialog_unbind, (dialog, which) -> {
                    prefStore.remove(device.id);
                    if (prefStore.hasStorageError()) {
                        Toast.makeText(this, R.string.storage_error, Toast.LENGTH_LONG).show();
                    } else if (prefStore.getDevices().isEmpty()) {
                        SessionKeepAliveService.stop(this);
                    }
                    renderDeviceList();
                })
                .setNegativeButton(R.string.dialog_cancel, null)
                .show();
    }

    private void startScanFlow() {
        if (checkSelfPermission(android.Manifest.permission.CAMERA)
                == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            launchScanner();
        } else {
            cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA);
        }
    }

    private void launchScanner() {
        ScanOptions options = new ScanOptions();
        options.setDesiredBarcodeFormats(ScanOptions.QR_CODE);
        options.setPrompt(getString(R.string.scan_prompt));
        options.setBeepEnabled(false);
        options.setOrientationLocked(true);
        barcodeLauncher.launch(options);
    }

    private void handlePairInput(String raw) {
        String normalized = PairUrl.parse(raw);
        String sid = PairUrl.extractDeviceSid(normalized);
        if (normalized == null || sid == null) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.invalid_qr_title)
                    .setMessage(R.string.invalid_qr_message)
                    .setPositiveButton(R.string.dialog_retry, (dialog, which) -> startScanFlow())
                    .setNegativeButton(R.string.dialog_cancel, null)
                    .show();
            return;
        }
        String mid = PairUrl.extractDeviceMid(normalized);
        PairedDevice existing = prefStore.getDevice(sid);
        if (existing == null && mid != null) {
            existing = prefStore.getDeviceByMid(mid);
        }
        String name = PairUrl.extractDeviceName(normalized);
        prefStore.addOrReplace(new PairedDevice(sid, normalized, name, System.currentTimeMillis(), mid));
        PairedDevice saved = prefStore.getDevice(sid);
        if (prefStore.hasStorageError() || saved == null) {
            Toast.makeText(this, R.string.storage_error, Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this,
                existing == null ? getString(R.string.paired_toast, name) : getString(R.string.repaired_toast, name),
                Toast.LENGTH_SHORT).show();
        enterRemote(saved.id);
    }

    private void enterRemote(String localDeviceId) {
        Intent intent = new Intent(this, RemoteActivity.class);
        intent.putExtra(RemoteActivity.EXTRA_DEVICE_ID, localDeviceId);
        startActivity(intent);
    }
}
