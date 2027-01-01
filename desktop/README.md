# RecordYourWork Windows Desktop (Tauri)

Hosts the shared `../web` frontend inside a native Windows WebView2 Tauri shell.

## Prerequisites
- Rust toolchain (`cargo` / `rustc`)
- Node.js LTS
- Microsoft Edge WebView2 (pre-installed on Windows 10/11)

## Run in Development
```powershell
cd desktop
npm install
npm run dev
```

## Build Windows Installer
```powershell
npm run build
```
