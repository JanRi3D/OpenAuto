#requires -Version 7.3
using namespace System.Security.Cryptography
using namespace System.Security.Cryptography.X509Certificates

# Install a matching accessory identity into one trusted, debuggable OpenAuto install.
param(
    [Parameter(Mandatory)][string]$Serial,
    [Parameter(Mandatory)][string]$IdentityDir
)
$ErrorActionPreference = 'Stop'
$PSNativeCommandArgumentPassing = 'Standard' # Preserve quotes in the device shell commands.
$adb = if ($env:ADB) { $env:ADB } else { (Get-Command adb -CommandType Application).Source }

function Read-IdentityFile([string]$Name, [int]$Limit) {
    $file = Get-Item -LiteralPath (Join-Path $IdentityDir $Name)
    if ($file.Length -lt 1 -or $file.Length -gt $Limit) { throw "Invalid size for $Name (limit $Limit bytes)." }
    return ,([IO.File]::ReadAllBytes($file.FullName))
}

# Verify the same bytes we will send. iAP2 allows less than the local loader's 16 KiB.
$cert = Read-IdentityFile 'certificate.p7b' 4096
$certs = [X509Certificate2Collection]::new()
if ($cert[0] -ne 0x30 -or [X509Certificate2]::GetCertContentType($cert) -notin
    @([X509ContentType]::Cert, [X509ContentType]::Pkcs7)) { throw 'Expected a DER or PKCS#7 certificate.' }
$certs.Import($cert)
if ($certs.Count -ne 1) { throw 'Expected exactly one accessory certificate.' }
$public = [ECDsaCertificateExtensions]::GetECDsaPublicKey($certs[0])
$private = [ECDsa]::Create()
$key = Read-IdentityFile 'identity.pk8' 16384
try {
    $consumed = 0
    $private.ImportPkcs8PrivateKey($key, [ref]$consumed)
    if (!$public -or $consumed -ne $key.Length -or
        $public.ExportParameters($false).Curve.Oid.Value -ne '1.2.840.10045.3.1.7' -or
        [Convert]::ToBase64String($public.ExportSubjectPublicKeyInfo()) -cne
        [Convert]::ToBase64String($private.ExportSubjectPublicKeyInfo())) {
        throw 'Expected a matching P-256 certificate and PKCS#8 private key.'
    }

    $runAs = 'run-as me.ri3d.openauto sh -c'
    $probe = @'
if [ -e files/carplay-identity ]; then echo EXISTS
elif [ -e files/.carplay-identity.new ]; then echo STAGING
elif command -v sha256sum >/dev/null; then echo sha256sum
elif command -v md5 >/dev/null; then echo md5
fi
'@
    $checksum = (& $adb -s $Serial shell "$runAs '$probe'" | Out-String).Trim()
    if ($checksum -eq 'EXISTS') { throw 'OpenAuto already has an identity directory. Left it unchanged.' }
    if ($checksum -eq 'STAGING') { throw 'Check for an active or interrupted transfer in files/.carplay-identity.new before retrying.' }
    if ($LASTEXITCODE -ne 0 -or $checksum -cnotin @('sha256sum', 'md5')) {
        throw 'Check the ADB serial, debug APK, run-as and device checksum tools.'
    }

    # Android 4.1 only has a text terminal. Feed short escaped lines to mksh's built-in
    # print via stdin. Never put key bytes in commands, shared storage or console output.
    # The legacy md5 tool only checks for transfer damage on older Android versions.
    $install = @'
set -e
umask 077
mkdir -p files
cd files
stage=.carplay-identity.new
mkdir "$stage"
cleanup() { rm -f "$stage/identity.pk8" "$stage/certificate.p7b"; rmdir "$stage"; }
trap cleanup EXIT
receive() {
    IFS= read -r expected
    while IFS= read -r line && [ -n "$line" ]; do
        print -n -- "$line"
    done > "$stage/$1"
    sum=$(CHECKSUM "$stage/$1")
    [ "${sum%% *}" = "$expected" ] || exit 1
}
receive certificate.p7b
receive identity.pk8
if [ -e carplay-identity ]; then exit 1; fi
mv "$stage" carplay-identity
trap - EXIT
echo PROVISIONED
'@
    $install = $install.Replace('CHECKSUM', $checksum)
    $payload = [Text.StringBuilder]::new()
    foreach ($bytes in $cert, $key) {
        $hash = if ($checksum -eq 'sha256sum') { [SHA256]::HashData($bytes) } else { [MD5]::HashData($bytes) }
        [void]$payload.Append([Convert]::ToHexString($hash).ToLowerInvariant() + "`n")
        for ($i = 0; $i -lt $bytes.Length; $i += 64) {
            $hex = [Convert]::ToHexString($bytes, $i, [Math]::Min(64, $bytes.Length - $i))
            [void]$payload.Append(($hex -replace '..', '\x$0') + "`n")
        }
        [void]$payload.Append("`n")
    }
    # Legacy adb echoes stdin. Capture the entire response and only report a fixed status.
    $result = $payload.ToString() | & $adb -s $Serial shell "$runAs '$install'" 2>&1
    if ($LASTEXITCODE -ne 0 -or 'PROVISIONED' -cnotin ($result -replace '\r', '')) {
        throw 'Provisioning failed. Check the device and its private OpenAuto storage.'
    }
    Write-Host 'Identity installed. Open CarPlay > Receiver check to test local signing.'
} finally {
    [Array]::Clear($key, 0, $key.Length)
    $private.Dispose()
    if ($public) { $public.Dispose() }
    $certs[0].Dispose()
}
