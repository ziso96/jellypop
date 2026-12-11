# Creates the Google Play upload key for Jelly Pop (run ONCE).
# You choose the password yourself; it is asked here and never shown.
#
#   Run from the project folder:  .\make-upload-key.ps1
#
# Result:
#   jellypop-upload.jks   - the key itself
#   keystore.properties   - tells Gradle where the key is and its password
# BACK UP BOTH FILES (e.g. a USB stick + a password manager). If you lose them
# you can no longer sign updates without asking Google to reset the key.

$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

if (Test-Path "jellypop-upload.jks") {
    Write-Host "jellypop-upload.jks already exists - not overwriting it." -ForegroundColor Yellow
    exit 1
}

$keytool = "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe"
if (-not (Test-Path $keytool)) { $keytool = "keytool" }

$sec = Read-Host "Choose a password for the key (min 6 characters)" -AsSecureString
$sec2 = Read-Host "Type the same password again" -AsSecureString
$p1 = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec))
$p2 = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec2))
if ($p1 -ne $p2) { Write-Host "Passwords do not match." -ForegroundColor Red; exit 1 }
if ($p1.Length -lt 6) { Write-Host "Password is too short." -ForegroundColor Red; exit 1 }

$name = Read-Host "Your name or studio name (shown inside the certificate)"
if ([string]::IsNullOrWhiteSpace($name)) { $name = "Jelly Pop" }

& $keytool -genkeypair -v -keystore "jellypop-upload.jks" -alias "upload" `
    -keyalg RSA -keysize 2048 -validity 10000 `
    -storepass $p1 -keypass $p1 -dname "CN=$name"
if ($LASTEXITCODE -ne 0) { Write-Host "keytool failed." -ForegroundColor Red; exit 1 }

@"
storeFile=jellypop-upload.jks
storePassword=$p1
keyAlias=upload
keyPassword=$p1
"@ | Set-Content -Encoding ascii "keystore.properties"

Write-Host ""
Write-Host "Done. Now back up jellypop-upload.jks and keystore.properties!" -ForegroundColor Green
Write-Host "Build the Play bundle with:  .\gradlew.bat bundleRelease"
