# Free Cloud Deployment Guide (GitHub + TiDB Cloud Starter + Render)

Deploy **RecordYourWork** (Web UI + Spring Boot REST API + persistent cloud database) for **\$0/month with no credit card required** using:

- **GitHub** (source repository + GitHub Actions CI)
- **TiDB Cloud Starter** (MySQL 8 compatible, **5 GiB forever-free persistent database**, no credit card)
- **Render Free Web Service** (**750 hrs/month free Docker hosting**, auto-deploys from GitHub, HTTPS URL, no credit card)

Because Spring Boot serves the `web/` frontend directly on the same domain (`app.web.static-dir=/app/web`), cookies, authentication refresh, offline IndexedDB sync, and seamless module navigation work without cross-origin CORS issues.

---

## Step 1: Create Your Free Cloud Database (TiDB Cloud Starter)

1. Go to [https://tidbcloud.com](https://tidbcloud.com) and sign up (GitHub/Google login works, no credit card needed).
2. Click **Create Cluster** -> select **TiDB Cloud Starter (Free)** -> pick any region -> create the cluster.
3. Wait ~30 seconds until status is **Active**, then open **Overview -> Connect -> Connect with MySQL Client** (or JDBC):
   - Copy **Host** (looks like `gateway01.us-west-2.prod.aws.tidbcloud.com`)
   - **Port**: `4000`
   - Click **Generate Password** and save your **Username** (`<prefix>.root`) and **Password**.
4. Open the **SQL Editor** in TiDB Cloud and run:
   ```sql
   CREATE DATABASE IF NOT EXISTS recordyourwork;
   ```
   *(Spring Boot Flyway migrations `V1`–`V4` will create all tables and seed categories automatically on first boot.)*

---

## Step 2: Push This Project to GitHub

1. Create a new empty repository on [https://github.com/new](https://github.com/new) named `recordyourwork` (keep **Do NOT initialize with README/.gitignore** unchecked/empty).
2. From `C:\Users\manik\.gemini\antigravity\scratch\recordyourwork`, connect your remote and push:
   ```powershell
   git remote add origin https://github.com/<YOUR_GITHUB_USERNAME>/recordyourwork.git
   git push -u origin main
   ```

---

## Step 3: Deploy Free on Render from GitHub (1-Click Blueprint)

1. Go to [https://render.com](https://render.com) and sign up with **GitHub** (no credit card required).
2. Click **New + -> Blueprint**.
3. Select your `recordyourwork` GitHub repository — Render automatically reads `render.yaml` and `Dockerfile`.
4. Fill in the prompted database secrets from Step 1:
   - `DB_HOST`: `<your-tidb-gateway-host>`
   - `DB_PORT`: `4000`
   - `DB_NAME`: `recordyourwork`
   - `DB_USERNAME`: `<your-tidb-username>`
   - `DB_PASSWORD`: `<your-tidb-password>`
   *(JWT_SECRET is auto-generated securely by Render via `generateValue: true`.)*
5. Click **Apply** -> Render builds the Docker container (~3–5 minutes) and launches your live HTTPS URL (e.g. `https://recordyourwork.onrender.com`).

> **Note on Render Free Sleep Behavior:** Render's free web service spins down after 15 minutes of inactivity and wakes up automatically in ~45–60 seconds on your next visit. Your TiDB Cloud data stays permanently persisted across restarts.
> Every `git push origin main` automatically triggers GitHub CI tests and redeploys your Render app.

---

## Step 4 (Optional): Enable Real Password Reset Emails for Free

Render's free web services block outbound SMTP ports (`25`, `465`, `587`), so **RecordYourWork** sends password-reset emails over **HTTPS port 443** using **Brevo** (free 300 emails/day, works with single-sender Gmail without a custom domain) or **Resend** (free 3,000 emails/month):

1. Sign up free (no credit card) at [https://www.brevo.com](https://www.brevo.com) -> **SMTP & API -> API Keys -> Generate a new API key**.
2. Verify your sender email in Brevo (**Senders, Domains & Dedicated IPs -> Senders**).
3. In your Render Web Service -> **Environment**, add:
   - `BREVO_API_KEY`: `<your-brevo-api-key>`
   - `MAIL_FROM_EMAIL`: `<your-verified-sender-email>`
   - `APP_PUBLIC_URL`: `https://<your-app>.onrender.com`
   *(Alternatively, set `RESEND_API_KEY` instead of `BREVO_API_KEY` for Resend.)*

