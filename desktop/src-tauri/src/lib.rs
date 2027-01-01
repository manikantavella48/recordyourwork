use serde::Serialize;
use tauri::Manager;

#[derive(Serialize)]
struct PlatformInfo {
    platform: String,
    app_data_dir: String,
    shared_frontend: String,
}

#[tauri::command]
fn get_platform_info(app: tauri::AppHandle) -> Result<PlatformInfo, String> {
    let data_dir = app
        .path()
        .app_data_dir()
        .map(|p| p.to_string_lossy().to_string())
        .unwrap_or_default();

    Ok(PlatformInfo {
        platform: std::env::consts::OS.to_string(),
        app_data_dir: data_dir,
        shared_frontend: "web/".to_string(),
    })
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .invoke_handler(tauri::generate_handler![get_platform_info])
        .run(tauri::generate_context!())
        .expect("error while running RecordYourWork desktop shell");
}
