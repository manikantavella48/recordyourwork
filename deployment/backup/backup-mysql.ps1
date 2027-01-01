param(
    [string]$DbHost = $env:DB_HOST ?? "localhost",
    [string]$DbPort = $env:DB_PORT ?? "3306",
    [string]$DbName = $env:DB_NAME ?? "recordyourwork",
    [string]$DbUser = $env:DB_USERNAME ?? "recordyourwork_app",
    [string]$BackupDir = ".\backups"
)

if (-not (Test-Path $BackupDir)) {
    New-Item -ItemType Directory -Path $BackupDir -Force | Out-Null
}

$Timestamp = Get-Date -Format "yyyyMMdd_HHmmss"
$OutFile = Join-Path $BackupDir "${DbName}_${Timestamp}.sql"
mysqldump --single-transaction --routines --triggers -h $DbHost -P $DbPort -u $DbUser -p $DbName > $OutFile
Write-Host "Backup written to $OutFile"
