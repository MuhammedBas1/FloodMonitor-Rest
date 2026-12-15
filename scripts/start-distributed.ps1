# PowerShell-Startskript fuer Windows (4 Messstations-Prozesse + 1 Zentrale)
$ErrorActionPreference = "Stop"

Set-Location (Join-Path $PSScriptRoot "..")

if (-not $env:FLOODMONITOR_STATION_TOKEN) {
    $bytes = New-Object byte[] 32
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    $env:FLOODMONITOR_STATION_TOKEN = -join ($bytes | ForEach-Object { $_.ToString("x2") })
}

Write-Host "==> Baue ausfuehrbares Spring-Boot-JAR..."
.\gradlew.bat bootJar -q

$jar = Get-ChildItem -Path "build\libs\*.jar" | Where-Object { $_.Name -notlike "*plain*" } | Select-Object -First 1

$stations = @("station,station1", "station,station2", "station,station3", "station,station4")
foreach ($p in $stations) {
    Write-Host "==> Starte Messstations-Prozess ($p)..."
    Start-Process -FilePath "java" -ArgumentList "-jar", $jar.FullName, "--spring.profiles.active=$p"
}

Start-Sleep -Seconds 4
Write-Host "==> Starte Zentrale-Prozess (central)..."
Start-Process -FilePath "java" -ArgumentList "-jar", $jar.FullName, "--spring.profiles.active=central"

Write-Host "Fertig! Zentrale erreichbar unter http://localhost:8080"
