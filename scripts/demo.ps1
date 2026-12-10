<#
.SYNOPSIS
  DepoPilot demo ortamını tek komutla açar: sunucu (8080), asistan (8081) ve web arayüzü (5173).

.DESCRIPTION
  Her servis kendi PowerShell penceresinde açılır; kapatmak için pencereyi kapatın. Docker gerekmez:
  sunucu "test-run" ile açılır ve Docker yoksa gömülü PostgreSQL kullanır (ADR-002). Veri her açılışta
  aynı demo verisiyle (seed) sıfırdan kurulur.

.PARAMETER Llm
  Sohbetin modeli. ollama (varsayılan, yerel ve ücretsiz), anthropic, openai ya da demo (anahtar
  kelimeli betik, gerçek LLM değil). ollama seçili ama Ollama açık değilse demo moduna düşülür.

.PARAMETER ServerProfile
  demo (varsayılan): sabit demo verisi. dev: arka planda yeni sipariş üreten simülatör ve /api/admin.

.EXAMPLE
  .\demo.cmd
  .\demo.cmd -Llm demo
#>
param(
    [ValidateSet('ollama', 'anthropic', 'openai', 'demo')] [string] $Llm = 'ollama',
    [ValidateSet('demo', 'dev')] [string] $ServerProfile = 'demo',
    [switch] $NoBrowser
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot

function Write-Step([string] $text) { Write-Host "`n==> $text" -ForegroundColor Cyan }
function Write-Warn([string] $text) { Write-Host "    ! $text" -ForegroundColor Yellow }

function Read-DotEnv {
    $values = @{}
    $file = Join-Path $root '.env'
    if (Test-Path $file) {
        foreach ($line in Get-Content $file -Encoding UTF8) {
            if ($line -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=(.*)$') { $values[$Matches[1]] = $Matches[2].Trim() }
        }
    }
    return $values
}

function Get-JavaMajor([string] $javaHome) {
    $release = Join-Path $javaHome 'release'
    if (-not (Test-Path $release)) { return 0 }
    $line = Select-String -Path $release -Pattern '^JAVA_VERSION="(\d+)' | Select-Object -First 1
    if ($line) { return [int] $line.Matches[0].Groups[1].Value }
    return 0
}

function Find-JavaHome {
    $candidates = @()
    if ($env:JAVA_HOME) { $candidates += $env:JAVA_HOME }
    $jdks = Join-Path $HOME '.jdks'
    if (Test-Path $jdks) { $candidates += (Get-ChildItem -Directory $jdks | Sort-Object Name -Descending).FullName }
    $java = Get-Command java -ErrorAction SilentlyContinue
    if ($java) { $candidates += (Split-Path -Parent (Split-Path -Parent $java.Source)) }
    foreach ($c in $candidates) {
        if ((Test-Path (Join-Path $c 'bin\java.exe')) -and (Get-JavaMajor $c) -ge 21) { return $c }
    }
    throw 'Java 21 veya üstü bulunamadı. JAVA_HOME ortam değişkenini bir JDK 21+ klasörüne ayarlayın.'
}

function Test-Port([int] $port) {
    return [bool] (Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue)
}

function Test-Url([string] $url) {
    try {
        $response = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 3
        return $response.StatusCode -lt 500
    } catch {
        return $false
    }
}

function Start-ServiceWindow([string] $title, [string] $command) {
    $script = "`$host.UI.RawUI.WindowTitle = '$title'; Set-Location '$root'; `$env:JAVA_HOME = '$javaHome'; $command"
    Start-Process powershell -ArgumentList @('-NoExit', '-NoProfile', '-ExecutionPolicy', 'Bypass', '-Command', $script) | Out-Null
}

function Wait-Url([string] $name, [string] $url, [int] $timeoutSeconds) {
    $deadline = (Get-Date).AddSeconds($timeoutSeconds)
    Write-Host "    $name bekleniyor ($url)" -NoNewline
    while ((Get-Date) -lt $deadline) {
        if (Test-Url $url) { Write-Host ' hazır' -ForegroundColor Green; return $true }
        Write-Host '.' -NoNewline
        Start-Sleep -Seconds 3
    }
    Write-Host ' zaman aşımı' -ForegroundColor Red
    return $false
}

Write-Step 'Ortam kontrolü'
$envValues = Read-DotEnv
if (-not (Test-Path (Join-Path $root '.env'))) {
    Write-Warn '.env yok: .env.example dosyasını .env olarak kopyalayın ve DEMO_USER_PASSWORD verin.'
}
if (-not $envValues['DEMO_USER_PASSWORD']) {
    Write-Warn ".env'de DEMO_USER_PASSWORD boş: demo kullanıcıları oluşturulmaz, giriş yapılamaz."
}
$javaHome = Find-JavaHome
Write-Host "    Java: $javaHome (sürüm $(Get-JavaMajor $javaHome))"
if (-not (Get-Command npm -ErrorAction SilentlyContinue)) { throw 'npm bulunamadı. Node.js 20+ kurun.' }

if ($Llm -eq 'ollama') {
    $ollamaUrl = if ($envValues['OLLAMA_BASE_URL']) { $envValues['OLLAMA_BASE_URL'] } else { 'http://localhost:11434' }
    $model = if ($envValues['OLLAMA_MODEL']) { $envValues['OLLAMA_MODEL'] } else { 'qwen3:8b' }
    try {
        $tags = Invoke-RestMethod -Uri "$ollamaUrl/api/tags" -TimeoutSec 3
        $names = @($tags.models | ForEach-Object { $_.name })
        if ($names -notcontains $model -and $names -notcontains "$model`:latest") {
            Write-Warn "Ollama açık ama '$model' modeli yok (ollama pull $model). Demo modeline geçiliyor."
            $Llm = 'demo'
        } else {
            Write-Host "    Ollama: $ollamaUrl, model $model"
        }
    } catch {
        Write-Warn "Ollama'ya ulaşılamadı ($ollamaUrl). Sohbet demo modeliyle (anahtar kelimeli betik) açılacak."
        $Llm = 'demo'
    }
}
if ($Llm -eq 'anthropic' -and -not $envValues['ANTHROPIC_API_KEY']) { Write-Warn ".env'de ANTHROPIC_API_KEY boş." }
if ($Llm -eq 'openai' -and -not $envValues['OPENAI_API_KEY']) { Write-Warn ".env'de OPENAI_API_KEY boş." }

Write-Step 'Servisler açılıyor (her biri kendi penceresinde)'
if (Test-Port 8080) {
    Write-Warn '8080 kullanımda; sunucu zaten açık sayılıyor.'
} else {
    Start-ServiceWindow 'DepoPilot sunucu (8080)' ".\mvnw.cmd -q -pl server spring-boot:test-run '-Dspring-boot.run.profiles=$ServerProfile'"
}
if (Test-Port 8081) {
    Write-Warn '8081 kullanımda; asistan zaten açık sayılıyor.'
} elseif ($Llm -eq 'demo') {
    Start-ServiceWindow 'DepoPilot asistan (8081, demo modeli)' '.\mvnw.cmd -q -pl assistant spring-boot:test-run'
} else {
    Start-ServiceWindow "DepoPilot asistan (8081, $Llm)" ".\mvnw.cmd -q -pl assistant spring-boot:run '-Dspring-boot.run.profiles=$Llm'"
}
if (Test-Port 5173) {
    Write-Warn '5173 kullanımda; web zaten açık sayılıyor.'
} else {
    $install = if (Test-Path (Join-Path $root 'web\node_modules')) { '' } else { 'npm --prefix web ci; ' }
    Start-ServiceWindow 'DepoPilot web (5173)' "${install}npm --prefix web run dev"
}

Write-Step 'Hazır olmaları bekleniyor (ilk açılışta derleme birkaç dakika sürebilir)'
$ok = Wait-Url 'Sunucu' 'http://localhost:8080/actuator/health' 600
$ok = (Wait-Url 'Asistan' 'http://localhost:8081/actuator/health' 600) -and $ok
$ok = (Wait-Url 'Web' 'http://localhost:5173' 180) -and $ok

Write-Step 'DepoPilot'
Write-Host '    Web arayüzü   http://localhost:5173'
Write-Host '    MCP sunucusu  http://localhost:8080/mcp'
Write-Host "    Sohbet modeli $Llm"
Write-Host '    Kullanıcılar  mudur (müdür), sevkiyat, toplayici1, toplayici2, musteri1'
Write-Host "    Şifre         .env içindeki DEMO_USER_PASSWORD"
Write-Host '    Claude Code   claude mcp add --transport http depopilot http://localhost:8080/mcp'
Write-Host '                  claude mcp login depopilot   (veri her açılışta sıfırlandığı için her seferinde)'
Write-Host '    Kapatmak için açılan üç pencereyi kapatın.'
if (-not $ok) { Write-Warn 'Bazı servisler zamanında açılmadı; ilgili pencerenin çıktısına bakın.' }
if ($ok -and -not $NoBrowser) { Start-Process 'http://localhost:5173' }
