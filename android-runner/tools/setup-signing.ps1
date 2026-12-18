# James Runner – einmalige Signierungseinrichtung (Windows, PowerShell 5.1+).
# Erzeugt ausschliesslich einen eigenen privaten APK-Signaturschlüssel.
# Keine Passwörter, PFX-Datei oder Secrets auf GitHub committen oder im Chat teilen.
$ErrorActionPreference = 'Stop'
$repo = 'maxandul/james_pwa'
$keyName = 'JAMES_RUNNER_KEYSTORE_B64'
$passName = 'JAMES_RUNNER_KEYSTORE_PASSWORD'
$fpName = 'JAMES_RUNNER_CERT_SHA256'
$dir = Join-Path $env:LOCALAPPDATA 'JamesRunnerSigning'
$pfx = Join-Path $dir 'JamesRunner-signing.pfx'
$fpPath = Join-Path $dir 'certificate-sha256.txt'

function SecretPlain([Security.SecureString]$secure) {
    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
}
function Invoke-GhSecret([string]$name, [string]$value) {
    # Value is not passed via CLI arguments, displayed or written to a plaintext file.
    $psi = New-Object Diagnostics.ProcessStartInfo
    $psi.FileName = $script:gh
    $psi.Arguments = "secret set $name --repo $repo --app actions"
    $psi.UseShellExecute = $false
    $psi.RedirectStandardInput = $true
    $psi.CreateNoWindow = $true
    $process = [Diagnostics.Process]::Start($psi)
    try {
        $process.StandardInput.Write($value)
        $process.StandardInput.Close()
        $process.WaitForExit()
        if ($process.ExitCode -ne 0) { throw "GitHub Secret $name konnte nicht angelegt werden." }
    } finally { $process.Dispose() }
}
function Get-GhState {
    $j = & $script:gh secret list --repo $repo --app actions --json name
    if ($LASTEXITCODE -ne 0) { throw 'GitHub Actions Secrets sind mit diesem Konto nicht verwaltbar.' }
    $secrets = @($j | ConvertFrom-Json)
    $j = & $script:gh variable list --repo $repo --json name,value
    if ($LASTEXITCODE -ne 0) { throw 'GitHub Actions Variablen sind mit diesem Konto nicht verwaltbar.' }
    $variables = @($j | ConvertFrom-Json)
    return @{ Secrets = @($secrets | ForEach-Object { $_.name }); Fingerprint = @($variables | Where-Object { $_.name -eq $fpName } | ForEach-Object { $_.value }) }
}

Write-Host "James Runner: eigener Android-Signaturschlüssel für $repo"
Write-Host "Der verschlüsselte private Schlüssel wird lokal gesichert, die Build-Kopie landet ausschliesslich in GitHub Actions Secrets."
$cmd = Get-Command gh.exe -ErrorAction SilentlyContinue
if (-not $cmd) { throw 'GitHub CLI (gh.exe) fehlt. Installiere sie von https://cli.github.com und starte das Skript erneut.' }
$script:gh = $cmd.Source
& $script:gh auth status --hostname github.com
if ($LASTEXITCODE -ne 0) {
    Write-Host 'Bitte melde dich über den offiziellen GitHub-Login an.'
    & $script:gh auth login --hostname github.com --web --git-protocol https
    if ($LASTEXITCODE -ne 0) { throw 'GitHub-Anmeldung wurde nicht abgeschlossen.' }
}
$state = Get-GhState
if ($state.Fingerprint.Count -gt 1) { throw 'Mehrdeutiger Zertifikatsfingerabdruck. Keine Änderung.' }
$hasSecrets = ($keyName -in $state.Secrets) -or ($passName -in $state.Secrets)
$hasFingerprint = $state.Fingerprint.Count -eq 1
if (($hasSecrets -or $hasFingerprint) -and -not (Test-Path -LiteralPath $pfx)) {
    throw "Es gibt bereits Signaturdaten auf GitHub, aber keine lokale PFX-Sicherung. Kein neuer Schlüssel erzeugt. Bitte bestehende Sicherung wiederherstellen."
}
if ($hasSecrets -and -not $hasFingerprint) {
    throw 'Signatur-Secrets vorhanden, aber kein überprüfbarer Fingerabdruck. Keine Änderung.'
}

$exists = Test-Path -LiteralPath $pfx
if ($exists) {
    Write-Host 'Vorhandene lokale PFX-Sicherung wird verwendet; kein neuer Schlüssel.'
    $secure = Read-Host 'Passphrase der bestehenden PFX-Sicherung' -AsSecureString
} else {
    Write-Host 'Wähle eine starke PFX-Passphrase (mindestens 16 ASCII-Zeichen) und sichere sie separat in deinem Passwortmanager.'
    $secure = Read-Host 'Neue PFX-Passphrase' -AsSecureString
}
$plain = SecretPlain $secure
try {
    if ($plain.Length -lt 16 -or $plain -notmatch '^[\x21-\x7E]{16,128}$') {
        throw 'Passphrase muss 16–128 druckbare ASCII-Zeichen ohne Leerzeichen enthalten.'
    }
    if (-not $exists) {
        $second = Read-Host 'Passphrase wiederholen' -AsSecureString
        try {
            if ((SecretPlain $second) -cne $plain) { throw 'Passphrasen stimmen nicht überein.' }
        } finally { $second.Dispose() }
        New-Item -ItemType Directory -Path $dir -Force | Out-Null
        $cert = New-SelfSignedCertificate -Type Custom -Subject 'CN=James Runner Private Android Signing' `
            -KeyAlgorithm RSA -KeyLength 3072 -HashAlgorithm SHA256 -KeyUsage DigitalSignature `
            -KeyExportPolicy ExportableEncrypted -CertStoreLocation 'Cert:\CurrentUser\My' `
            -Provider 'Microsoft Software Key Storage Provider' -NotAfter (Get-Date).AddYears(35)
        Export-PfxCertificate -Cert $cert -FilePath $pfx -Password $secure -NoClobber `
            -ChainOption EndEntityCertOnly -CryptoAlgorithmOption AES256_SHA256 | Out-Null
    }
    # Confirm the exact exported PFX can be opened with the provided password.
    $pfxData = Get-PfxData -FilePath $pfx -Password $secure
    $certs = @($pfxData.EndEntityCertificates)
    if ($certs.Count -ne 1) { throw 'PFX muss genau ein Endzertifikat enthalten.' }
    $sha = [Security.Cryptography.SHA256]::Create()
    try { $fingerprint = -join ($sha.ComputeHash($certs[0].RawData) | ForEach-Object { $_.ToString('x2') }) }
    finally { $sha.Dispose() }
    if ($hasFingerprint -and $state.Fingerprint[0].ToLowerInvariant() -cne $fingerprint) {
        throw 'Die lokale PFX passt nicht zum bereits hinterlegten Fingerabdruck. Keine GitHub-Secrets geändert.'
    }
    [IO.File]::WriteAllText($fpPath, $fingerprint + [Environment]::NewLine)
    Write-Host "Lokale PFX-Sicherung: $pfx"
    Write-Host 'Bitte bewahre die verschlüsselte Datei und die Passphrase separat sicher auf.'
    Write-Host "Öffentlicher Zertifikatsfingerabdruck: $fingerprint"
    $answer = Read-Host "Für $repo jetzt GitHub Actions Secrets und öffentlichen Fingerabdruck setzen? (JA/Nein)"
    if ($answer -ne 'JA') { Write-Host 'Abgebrochen. Lokale Sicherung bleibt erhalten.'; return }
    if (-not $hasFingerprint) {
        & $script:gh variable set $fpName --repo $repo --body $fingerprint
        if ($LASTEXITCODE -ne 0) { throw 'Öffentlicher GitHub-Fingerabdruck konnte nicht gesetzt werden.' }
    }
    # A matching public fingerprint permits safe restart with the exact same backup after a partial upload.
    $encoded = [Convert]::ToBase64String([IO.File]::ReadAllBytes($pfx))
    try { Invoke-GhSecret $keyName $encoded }
    finally { $encoded = $null }
    Invoke-GhSecret $passName $plain
    $after = Get-GhState
    if (($keyName -notin $after.Secrets) -or ($passName -notin $after.Secrets) -or
        ($after.Fingerprint.Count -ne 1) -or ($after.Fingerprint[0].ToLowerInvariant() -cne $fingerprint)) {
        throw 'GitHub-Secrets und Fingerabdruck konnten nicht verifiziert werden. Lokale Sicherung behalten.'
    }
    Write-Host ''
    Write-Host 'SIGNING_READY' -ForegroundColor Green
    Write-Host "Zertifikatsfingerabdruck (öffentlich): $fingerprint"
    Write-Host 'Nur SIGNING_READY und optional den öffentlichen Fingerabdruck an ChatGPT melden. Niemals PFX/Passphrase teilen.'
} finally {
    $plain = $null
    $secure.Dispose()
}
