# Digital Evidence Graph - Unified Startup Script
param (
    [switch]$SkipPython = $false
)

Write-Host "==========================================================" -ForegroundColor Cyan
Write-Host "       DIGITAL EVIDENCE GRAPH & LOGIC LAB SYSTEM          " -ForegroundColor Cyan
Write-Host "==========================================================" -ForegroundColor Cyan

# 1. Start Python Extraction Microservice
if (-not $SkipPython) {
    Write-Host "[1/2] Starting Python Extraction Microservice on port 8000..." -ForegroundColor Yellow
    $pythonJob = Start-Process -FilePath "python" -ArgumentList "extraction-service/server.py" -PassThru -NoNewWindow
    Write-Host "      Python Service started (PID: $($pythonJob.Id))" -ForegroundColor Green
}

# 2. Start Spring Boot Backend
Write-Host "[2/2] Starting Spring Boot Backend on http://localhost:8080..." -ForegroundColor Yellow
Set-Location -Path "backend"
& ".\mvnw.cmd" spring-boot:run
