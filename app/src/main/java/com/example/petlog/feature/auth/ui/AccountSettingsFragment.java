package com.example.petlog.feature.auth.ui;

import android.app.Application;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.example.petlog.BuildConfig;
import com.example.petlog.R;
import com.example.petlog.core.auth.PrivacyConsent;
import com.example.petlog.core.auth.SessionManager;
import com.example.petlog.feature.auth.data.AuthRepository;
import com.example.petlog.feature.care.notifications.CareGoalNotifications;
import com.example.petlog.feature.care.notifications.CareGoalNotifications.ReminderType;
import com.example.petlog.feature.care.ui.CareRoutineTimeHistory;
import com.example.petlog.feature.walk.ui.Service.WalkTrackingService;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

public final class AccountSettingsFragment extends Fragment {
    public AccountSettingsFragment() {
        super(R.layout.fragment_account_settings);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Context context = requireContext();
        view.findViewById(R.id.accountSettingsBack).setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigateUp());

        SessionManager.Session session = new SessionManager(context).read();
        String email = session == null ? null : session.getEmail();
        TextView emailView = view.findViewById(R.id.accountSettingsEmail);
        if (BuildConfig.LOCAL_PREVIEW) {
            view.findViewById(R.id.accountSettingsProvider).setVisibility(View.GONE);
            emailView.setText(R.string.account_settings_preview);
        } else if (email == null || email.isEmpty()) {
            emailView.setText(R.string.account_settings_email_unavailable);
        } else {
            emailView.setText(email);
        }

        bindReminder(view, R.id.accountAppointmentAlerts, ReminderType.APPOINTMENT);
        bindReminder(view, R.id.accountRoutineAlerts, ReminderType.ROUTINE);
        view.findViewById(R.id.accountOpenNotificationSettings).setOnClickListener(v -> openNotificationSettings());
        view.findViewById(R.id.accountResetCareTimes).setOnClickListener(v ->
                new MaterialAlertDialogBuilder(context)
                        .setTitle(R.string.account_settings_reset_times)
                        .setMessage(R.string.account_settings_reset_message)
                        .setNegativeButton(R.string.account_settings_cancel, null)
                        .setPositiveButton(R.string.account_settings_reset_confirm, (dialog, button) -> {
                            CareRoutineTimeHistory.clear(context);
                            Toast.makeText(context, R.string.account_settings_reset_done, Toast.LENGTH_SHORT).show();
                        })
                        .show());
        ((TextView) view.findViewById(R.id.accountAppVersion)).setText(
                getString(R.string.account_settings_version, BuildConfig.VERSION_NAME));
        view.findViewById(R.id.accountPrivacyPolicy).setOnClickListener(v -> PrivacyPolicy.show(context));

        SignOutModel model = new ViewModelProvider(requireActivity()).get(SignOutModel.class);
        View signOut = view.findViewById(R.id.accountSignOut);
        signOut.setOnClickListener(v -> new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.account_settings_sign_out)
                .setMessage(R.string.account_settings_sign_out_message)
                .setNegativeButton(R.string.account_settings_cancel, null)
                .setPositiveButton(R.string.account_settings_sign_out, (dialog, button) -> model.signOut())
                .show());
        View delete = view.findViewById(R.id.accountDelete);
        TextView deleteStatus = view.findViewById(R.id.accountDeleteStatus);
        delete.setVisibility(BuildConfig.LOCAL_PREVIEW ? View.GONE : View.VISIBLE);
        delete.setOnClickListener(v -> new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.account_delete)
                .setMessage(R.string.account_delete_message)
                .setNegativeButton(R.string.account_settings_cancel, null)
                .setPositiveButton(R.string.account_delete_confirm, (dialog, button) -> model.deleteAccount())
                .show());
        model.state().observe(getViewLifecycleOwner(), state -> {
            boolean available = state == SignOutState.IDLE || state == SignOutState.DELETE_FAILED;
            signOut.setEnabled(available);
            delete.setEnabled(available);
            deleteStatus.setVisibility(state == SignOutState.DELETING || state == SignOutState.DELETE_FAILED
                    ? View.VISIBLE : View.GONE);
            deleteStatus.setText(state == SignOutState.DELETE_FAILED
                    ? R.string.account_delete_failed : R.string.account_delete_progress);
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        Context context = requireContext();
        boolean blocked = !CareGoalNotifications.isSystemAllowed(context, ReminderType.APPOINTMENT)
                || !CareGoalNotifications.isSystemAllowed(context, ReminderType.ROUTINE);
        requireView().findViewById(R.id.accountNotificationStatus).setVisibility(blocked ? View.VISIBLE : View.GONE);
    }

    private void bindReminder(View view, int id, ReminderType type) {
        MaterialSwitch toggle = view.findViewById(id);
        Context context = requireContext().getApplicationContext();
        toggle.setChecked(CareGoalNotifications.isEnabled(context, type));
        toggle.setOnCheckedChangeListener((button, enabled) ->
                CareGoalNotifications.setEnabled(context, type, enabled));
    }

    private void openNotificationSettings() {
        String packageName = requireContext().getPackageName();
        Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException unavailable) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", packageName, null)));
        }
    }

    public enum SignOutState { IDLE, BUSY, DELETING, DELETE_FAILED, DONE }

    public static final class SignOutModel extends AndroidViewModel {
        private final MutableLiveData<SignOutState> signOutState = new MutableLiveData<>(SignOutState.IDLE);

        public SignOutModel(@NonNull Application application) {
            super(application);
        }

        public LiveData<SignOutState> state() {
            return signOutState;
        }

        void signOut() {
            if (!canStart()) return;
            signOutState.setValue(SignOutState.BUSY);
            new AuthRepository(getApplication()).signOut(this::finishSession);
        }

        void deleteAccount() {
            if (!canStart()) return;
            signOutState.setValue(SignOutState.DELETING);
            new AuthRepository(getApplication()).deleteAccount(deleted -> {
                if (!deleted) {
                    signOutState.postValue(SignOutState.DELETE_FAILED);
                    return;
                }
                CareRoutineTimeHistory.clear(getApplication());
                getApplication().stopService(new Intent(getApplication(), WalkTrackingService.class));
                finishSession();
            });
        }

        private boolean canStart() {
            SignOutState current = signOutState.getValue();
            return current == SignOutState.IDLE || current == SignOutState.DELETE_FAILED;
        }

        private void finishSession() {
            PrivacyConsent.clear(getApplication());
            CareGoalNotifications.onSignOut(getApplication());
            signOutState.postValue(SignOutState.DONE);
        }
    }
}
