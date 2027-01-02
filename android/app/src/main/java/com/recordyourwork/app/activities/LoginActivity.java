package com.recordyourwork.app.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.recordyourwork.app.R;
import com.recordyourwork.app.models.AuthDtos;
import com.recordyourwork.app.network.ApiClient;
import com.recordyourwork.app.network.AuthApi;
import com.recordyourwork.app.network.TokenManager;
import java.util.concurrent.Executors;
import retrofit2.Response;

public class LoginActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TokenManager tm = new TokenManager(this);
        if (tm.getAccessToken() != null && !tm.getAccessToken().isEmpty()) {
            startActivity(new Intent(this, MainActivity.class));
            finish();
            return;
        }

        setContentView(R.layout.activity_login);

        EditText etEmail = findViewById(R.id.etEmail);
        EditText etPassword = findViewById(R.id.etPassword);
        EditText etApiUrl = findViewById(R.id.etApiUrl);
        TextView tvError = findViewById(R.id.tvError);
        etApiUrl.setText(tm.getApiBaseUrl());

        findViewById(R.id.btnGoRegister).setOnClickListener(v ->
                startActivity(new Intent(this, RegisterActivity.class)));

        findViewById(R.id.btnLogin).setOnClickListener(v -> {
            tvError.setVisibility(View.GONE);
            tm.setApiBaseUrl(etApiUrl.getText().toString());
            String email = etEmail.getText().toString().trim();
            String password = etPassword.getText().toString();

            Executors.newSingleThreadExecutor().execute(() -> {
                try {
                    AuthApi api = ApiClient.buildRetrofit(this, tm).create(AuthApi.class);
                    Response<AuthDtos.AuthResponse> res = api.login(new AuthDtos.LoginRequest(email, password)).execute();
                    if (res.isSuccessful() && res.body() != null) {
                        AuthDtos.AuthResponse body = res.body();
                        String fullName = body.user != null ? body.user.fullName : "User";
                        String tz = body.user != null ? body.user.timezone : "Asia/Kolkata";
                        tm.saveTokens(body.accessToken, body.refreshToken, fullName, tz);
                        if (body.user != null) {
                            tm.saveUserContext(body.user.role, body.user.departmentCode, body.user.departmentName);
                        }
                        runOnUiThread(() -> {
                            startActivity(new Intent(this, MainActivity.class));
                            finish();
                        });
                    } else {
                        runOnUiThread(() -> {
                            tvError.setText("Invalid email or password");
                            tvError.setVisibility(View.VISIBLE);
                        });
                    }
                } catch (Exception ex) {
                    runOnUiThread(() -> {
                        tvError.setText("Connection error: " + ex.getMessage());
                        tvError.setVisibility(View.VISIBLE);
                    });
                }
            });
        });
    }
}
