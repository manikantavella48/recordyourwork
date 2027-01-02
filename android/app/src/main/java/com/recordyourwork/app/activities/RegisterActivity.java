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

public class RegisterActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);

        TokenManager tm = new TokenManager(this);
        EditText etName = findViewById(R.id.etFullName);
        EditText etEmail = findViewById(R.id.etEmail);
        EditText etPassword = findViewById(R.id.etPassword);
        EditText etConfirm = findViewById(R.id.etConfirmPassword);
        TextView tvError = findViewById(R.id.tvError);

        findViewById(R.id.btnRegister).setOnClickListener(v -> {
            tvError.setVisibility(View.GONE);
            AuthDtos.RegisterRequest req = new AuthDtos.RegisterRequest(
                    etName.getText().toString().trim(),
                    etEmail.getText().toString().trim(),
                    etPassword.getText().toString(),
                    etConfirm.getText().toString()
            );

            Executors.newSingleThreadExecutor().execute(() -> {
                try {
                    AuthApi api = ApiClient.buildRetrofit(this, tm).create(AuthApi.class);
                    Response<AuthDtos.AuthResponse> res = api.register(req).execute();
                    if (res.isSuccessful() && res.body() != null) {
                        AuthDtos.AuthResponse body = res.body();
                        String fullName = body.user != null ? body.user.fullName : req.fullName;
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
                            tvError.setText("Registration failed (check password policy / duplicate email)");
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
