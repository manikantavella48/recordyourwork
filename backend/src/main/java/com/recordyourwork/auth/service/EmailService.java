package com.recordyourwork.auth.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * Sends transactional authentication emails over HTTPS Port 443 (Brevo or Resend REST APIs),
 * compatible with Render Free Web Services where outbound SMTP ports (25, 465, 587) are blocked.
 */
@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String brevoApiKey;
    private final String resendApiKey;
    private final String fromEmail;
    private final String fromName;
    private final String publicUrl;
    private final String brevoEndpoint;
    private final String resendEndpoint;

    public EmailService(
            ObjectMapper objectMapper,
            @Value("${app.mail.brevo-api-key:}") String brevoApiKey,
            @Value("${app.mail.resend-api-key:}") String resendApiKey,
            @Value("${app.mail.from-email:}") String fromEmail,
            @Value("${app.mail.from-name:RecordYourWork}") String fromName,
            @Value("${app.mail.public-url:http://localhost:3000}") String publicUrl,
            @Value("${app.mail.brevo-url:https://api.brevo.com/v3/smtp/email}") String brevoEndpoint,
            @Value("${app.mail.resend-url:https://api.resend.com/emails}") String resendEndpoint
    ) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        this.brevoApiKey = brevoApiKey == null ? "" : brevoApiKey.trim();
        this.resendApiKey = resendApiKey == null ? "" : resendApiKey.trim();
        this.fromEmail = fromEmail == null ? "" : fromEmail.trim();
        this.fromName = StringUtils.hasText(fromName) ? fromName.trim() : "RecordYourWork";
        this.publicUrl = (publicUrl == null ? "http://localhost:3000" : publicUrl.trim()).replaceAll("/+$", "");
        this.brevoEndpoint = brevoEndpoint;
        this.resendEndpoint = resendEndpoint;
    }

    public boolean isConfigured() {
        boolean brevoReady = StringUtils.hasText(brevoApiKey) && StringUtils.hasText(fromEmail);
        boolean resendReady = StringUtils.hasText(resendApiKey);
        return brevoReady || resendReady;
    }

    public boolean sendPasswordResetEmail(String toEmail, String fullName, String rawToken) {
        if (!isConfigured()) {
            log.warn("Password reset email skipped for {}: neither BREVO_API_KEY (+ MAIL_FROM_EMAIL) nor RESEND_API_KEY is configured.", toEmail);
            return false;
        }

        String resetUrl = publicUrl + "/pages/login.html?resetToken=" + URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
        String safeName = StringUtils.hasText(fullName) ? fullName.trim() : "there";
        String subject = "RecordYourWork — Password Reset Token";
        String textBody = buildTextBody(safeName, rawToken, resetUrl);
        String htmlBody = buildHtmlBody(safeName, rawToken, resetUrl);

        if (StringUtils.hasText(brevoApiKey) && StringUtils.hasText(fromEmail)) {
            if (sendViaBrevo(toEmail, safeName, subject, htmlBody, textBody)) {
                return true;
            }
        }
        if (StringUtils.hasText(resendApiKey)) {
            return sendViaResend(toEmail, subject, htmlBody, textBody);
        }
        return false;
    }

    private boolean sendViaBrevo(String toEmail, String toName, String subject, String html, String text) {
        try {
            Map<String, Object> payload = Map.of(
                    "sender", Map.of("name", fromName, "email", fromEmail),
                    "to", List.of(Map.of("email", toEmail, "name", toName)),
                    "subject", subject,
                    "htmlContent", html,
                    "textContent", text
            );
            String json = objectMapper.writeValueAsString(payload);
            HttpRequest req = HttpRequest.newBuilder(URI.create(brevoEndpoint))
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("api-key", brevoApiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (res.statusCode() >= 200 && res.statusCode() < 300) {
                log.info("Password reset email sent via Brevo to {}", toEmail);
                return true;
            }
            log.error("Brevo email API failed ({}): {}", res.statusCode(), res.body());
            return false;
        } catch (Exception ex) {
            log.error("Brevo email API exception sending to {}: {}", toEmail, ex.getMessage());
            return false;
        }
    }

    private boolean sendViaResend(String toEmail, String subject, String html, String text) {
        try {
            String sender = StringUtils.hasText(fromEmail)
                    ? fromName + " <" + fromEmail + ">"
                    : fromName + " <onboarding@resend.dev>";
            Map<String, Object> payload = Map.of(
                    "from", sender,
                    "to", List.of(toEmail),
                    "subject", subject,
                    "html", html,
                    "text", text
            );
            String json = objectMapper.writeValueAsString(payload);
            HttpRequest req = HttpRequest.newBuilder(URI.create(resendEndpoint))
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + resendApiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (res.statusCode() >= 200 && res.statusCode() < 300) {
                log.info("Password reset email sent via Resend to {}", toEmail);
                return true;
            }
            log.error("Resend email API failed ({}): {}", res.statusCode(), res.body());
            return false;
        } catch (Exception ex) {
            log.error("Resend email API exception sending to {}: {}", toEmail, ex.getMessage());
            return false;
        }
    }

    private String buildTextBody(String name, String token, String resetUrl) {
        return "Hi " + name + ",\n\n"
                + "We received a password reset request for your RecordYourWork account.\n\n"
                + "Reset Link (expires in 1 hour):\n" + resetUrl + "\n\n"
                + "Or copy & paste your Reset Token into the Sign In page:\n" + token + "\n\n"
                + "If you did not request this, you can safely ignore this email.\n"
                + "— RecordYourWork";
    }

    private String buildHtmlBody(String name, String token, String resetUrl) {
        String safeName = escapeHtml(name);
        String safeToken = escapeHtml(token);
        String safeUrl = escapeHtml(resetUrl);
        return """
                <div style="font-family:Arial,sans-serif;max-width:540px;margin:0 auto;padding:24px;background:#F5F8FF;border-radius:14px;">
                  <div style="background:linear-gradient(135deg,#2563EB,#4F46E5);color:#FFFFFF;padding:20px 24px;border-radius:12px 12px 0 0;">
                    <h2 style="margin:0;font-size:20px;">RecordYourWork — Password Reset</h2>
                  </div>
                  <div style="background:#FFFFFF;padding:24px;border-radius:0 0 12px 12px;border:1px solid #E2E8F0;">
                    <p style="margin-top:0;color:#1E293B;">Hi %s,</p>
                    <p style="color:#475569;line-height:1.5;">Use the button below to reset your password (valid for <strong>1 hour</strong>):</p>
                    <p style="text-align:center;margin:22px 0;">
                      <a href="%s" style="display:inline-block;padding:12px 24px;background:#2563EB;color:#FFFFFF;text-decoration:none;font-weight:bold;border-radius:8px;">Reset My Password</a>
                    </p>
                    <p style="color:#475569;font-size:13px;margin-bottom:6px;">Or copy this Reset Token on the Sign In page:</p>
                    <div style="background:#EFF6FF;border:1px solid #BFDBFE;padding:12px;border-radius:8px;font-family:monospace;font-size:13px;word-break:break-all;color:#1E3A8A;">%s</div>
                    <p style="margin-bottom:0;margin-top:18px;font-size:12px;color:#64748B;">If you didn't request a password reset, you can safely ignore this message.</p>
                  </div>
                </div>
                """.formatted(safeName, safeUrl, safeToken);
    }

    private String escapeHtml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
