# Digital Evidence Graph - Unified Startup Script
param (
    [switch]$SkipPython = $false
)

Write-Host "==========================================================" -ForegroundColor Cyan
Write-Host "       DIGITAL EVIDENCE GRAPH & LOGIC LAB SYSTEM          " -ForegroundColor Cyan
Write-Host "==========================================================" -ForegroundColor Cyan

# 1. Start Python Extraction Microservice
if (-not $SkipPython) {
    $repoRoot = $PSScriptRoot
    $serviceDirectory = Join-Path $repoRoot "extraction-service"
    $requirementsPath = Join-Path $serviceDirectory "requirements.txt"
    $serverPath = Join-Path $serviceDirectory "server.py"
    $pythonCommand = Get-Command "python" -ErrorAction Stop
    $pythonExe = $pythonCommand.Source

    Write-Host "[1/2] Checking Python extraction dependencies with $pythonExe..." -ForegroundColor Yellow
    $missingModules = & $pythonExe -c "import importlib.util; required=['requests','pypdf','docx','PIL','pytesseract','tesserocr','tessdata']; print(','.join(name for name in required if importlib.util.find_spec(name) is None))"
    if ($LASTEXITCODE -ne 0) {
        throw "Could not check Python dependencies using $pythonExe."
    }
    if ($missingModules) {
        Write-Host "      Installing extraction-service requirements..." -ForegroundColor Yellow
        & $pythonExe -m pip install -r $requirementsPath
        if ($LASTEXITCODE -ne 0) {
            throw "Python requirements could not be installed. The extraction service was not started."
        }
    }

    Write-Host "      Starting Python Extraction Microservice on port 8000..." -ForegroundColor Yellow
    $pythonJob = Start-Process -FilePath $pythonExe -ArgumentList @($serverPath) -WorkingDirectory $serviceDirectory -PassThru -WindowStyle Hidden
    Write-Host "      Python Service started (PID: $($pythonJob.Id))" -ForegroundColor Green
}

# 2. Start Spring Boot Backend
Write-Host "[2/2] Starting Spring Boot Backend on http://localhost:8080..." -ForegroundColor Yellow
Set-Location -Path (Join-Path $PSScriptRoot "backend")
& ".\mvnw.cmd" spring-boot:run
