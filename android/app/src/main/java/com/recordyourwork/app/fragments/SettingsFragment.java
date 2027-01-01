package com.recordyourwork.app.fragments;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.recordyourwork.app.R;
import com.recordyourwork.app.activities.LoginActivity;
import com.recordyourwork.app.models.AuthDtos;
import com.recordyourwork.app.network.ApiClient;
import com.recordyourwork.app.network.AuthApi;
import com.recordyourwork.app.network.TokenManager;
import java.time.ZoneId;
import java.util.concurrent.Executors;

public class SettingsFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.fragment_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        TokenManager tm = new TokenManager(requireContext());
        EditText etTimezone = view.findViewById(R.id.etTimezone);
        etTimezone.setText(tm.getTimezone());

        view.findViewById(R.id.btnSaveTimezone).setOnClickListener(v -> {
            String tz = etTimezone.getText().toString().trim();
            if (!ZoneId.getAvailableZoneIds().contains(tz)) {
                Toast.makeText(requireContext(), "Invalid IANA timezone", Toast.LENGTH_SHORT).show();
                return;
            }
            tm.setTimezone(tz);
            Executors.newSingleThreadExecutor().execute(() -> {
                try {
                    AuthApi api = ApiClient.buildRetrofit(requireContext(), tm).create(AuthApi.class);
                    AuthDtos.UpdateProfileRequest req = new AuthDtos.UpdateProfileRequest();
                    req.timezone = tz;
                    api.updateMe(req).execute();
                } catch (Exception ignored) {
                }
                if (getActivity() != null) {
                    getActivity().runOnUiThread(() ->
                            Toast.makeText(requireContext(), "Timezone saved", Toast.LENGTH_SHORT).show());
                }
            });
        });

        view.findViewById(R.id.btnLogout).setOnClickListener(v -> {
            String refresh = tm.getRefreshToken();
            Executors.newSingleThreadExecutor().execute(() -> {
                try {
                    if (refresh != null) {
                        ApiClient.buildRetrofit(requireContext(), tm).create(AuthApi.class)
                                .logout(new AuthDtos.RefreshRequest(refresh)).execute();
                    }
                } catch (Exception ignored) {
                }
                tm.clear();
                if (getActivity() != null) {
                    getActivity().runOnUiThread(() -> {
                        startActivity(new Intent(requireContext(), LoginActivity.class));
                        getActivity().finish();
                    });
                }
            });
        });
    }
}
