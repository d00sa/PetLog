package com.example.petlog.feature.auth.ui;

import android.content.Context;

import com.example.petlog.R;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

final class PrivacyPolicy {
    private PrivacyPolicy() {}

    static void show(Context context) {
        String message;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                context.getAssets().open("privacy-policy.ko.md"), StandardCharsets.UTF_8))) {
            reader.readLine(); // The dialog already displays the document title.
            StringBuilder body = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                body.append(line.replaceFirst("^#+ ", "").replace("**", "").trim()).append('\n');
            }
            message = body.toString().trim();
        } catch (IOException error) {
            message = context.getString(R.string.privacy_policy_unavailable);
        }
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.privacy_policy)
                .setMessage(message)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }
}
