[CmdletBinding()]
param(
    [switch]$Publish,
    [string]$NotesFile
)

$ErrorActionPreference = 'Stop'
$repository = 'nefedovnd/loyalty-wallet'
$root = Split-Path -Parent $PSScriptRoot
$sdk = $env:ANDROID_HOME
$jdk = $env:JAVA_HOME
if (-not $sdk -or -not $jdk) { throw 'Set ANDROID_HOME and JAVA_HOME before building.' }
if ($NotesFile) { $NotesFile = (Resolve-Path -LiteralPath $NotesFile).Path }

function Assert-Success([string]$Action) {
    if ($LASTEXITCODE -ne 0) { throw "$Action failed with exit code $LASTEXITCODE." }
}

Push-Location $root
try {
    $build = Get-Content -LiteralPath 'gradle.properties' -Raw | ConvertFrom-StringData
    $version = $build.walletVersionName
    $code = $build.walletVersionCode
    if ($version -notmatch '^\d+\.\d+\.\d+$' -or $code -notmatch '^[1-9]\d*$') {
        throw 'Set a numeric walletVersionName and positive walletVersionCode in gradle.properties.'
    }

    if ($Publish) {
        $visibility = gh repo view $repository --json visibility --jq .visibility
        Assert-Success 'Repository lookup'
        if ($visibility -ne 'PRIVATE') { throw 'The target GitHub repository must be private.' }
        if (git status --porcelain) { throw 'Commit the release changes before publishing.' }
        $head = git rev-parse HEAD
        Assert-Success 'Git commit lookup'
        $remote = gh api "repos/$repository/commits/main" --jq .sha
        Assert-Success 'GitHub commit lookup'
        if ($remote -ne $head) { throw 'Push the release commit to main before publishing.' }
        $releases = gh release list --repo $repository --exclude-drafts --exclude-pre-releases --limit 1 --json tagName
        Assert-Success 'Release history lookup'
        $latest = $releases | ConvertFrom-Json
        if ($latest) {
            $release = gh release view $latest.tagName --repo $repository --json assets
            Assert-Success 'Release asset lookup'
            $previous = ($release | ConvertFrom-Json).assets | Where-Object name -Match '^loyalty-wallet-(\d+)\.apk$'
            if ($previous.name -match '^loyalty-wallet-(\d+)\.apk$' -and [long]$Matches[1] -ge [long]$code) {
                throw 'Increase walletVersionCode for each published update.'
            }
        }
    }

    $signing = Join-Path $env:LOCALAPPDATA 'LoyaltyWalletSigning'
    $key = Join-Path $signing 'loyalty-wallet.p12'
    $protected = Join-Path $signing 'password.dpapi'
    if ((Test-Path -LiteralPath $key) -ne (Test-Path -LiteralPath $protected)) {
        throw "Restore both signing files in $signing before continuing."
    }

    if (-not (Test-Path -LiteralPath $key)) {
        New-Item -ItemType Directory -Force -Path $signing | Out-Null
        $random = New-Object byte[] 32
        $generator = [Security.Cryptography.RandomNumberGenerator]::Create()
        try { $generator.GetBytes($random) } finally { $generator.Dispose() }
        $env:WALLET_SIGNING_PASSWORD = [Convert]::ToBase64String($random)
        $secret = ConvertTo-SecureString $env:WALLET_SIGNING_PASSWORD -AsPlainText -Force
        $keyArgs = @('-genkeypair', '-storetype', 'PKCS12', '-keystore', $key, '-storepass:env',
            'WALLET_SIGNING_PASSWORD', '-alias', 'loyalty-wallet', '-keyalg', 'RSA', '-keysize', '3072',
            '-validity', '12000', '-dname', 'CN=Loyalty Wallet Android Release')
        & (Join-Path $jdk 'bin\keytool.exe') @keyArgs
        Assert-Success 'Release key creation'
        $secret | ConvertFrom-SecureString | Set-Content -LiteralPath $protected
    } else {
        $secret = Get-Content -LiteralPath $protected | ConvertTo-SecureString
        $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secret)
        try { $env:WALLET_SIGNING_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer) }
        finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer) }
    }

    $env:WALLET_KEYSTORE = $key
    & .\gradlew.bat --no-daemon :app:testDebugUnitTest :app:assembleRelease
    Assert-Success 'Android build'
    New-Item -ItemType Directory -Force -Path 'dist' | Out-Null
    $apk = "dist\loyalty-wallet-$code.apk"
    Copy-Item -LiteralPath 'app\build\outputs\apk\release\app-release.apk' -Destination $apk
    & (Join-Path $sdk 'build-tools\37.0.0\apksigner.bat') verify --print-certs $apk
    Assert-Success 'APK signature verification'
    Get-FileHash -LiteralPath $apk -Algorithm SHA256

    if ($Publish) {
        $arguments = @('release', 'create', "v$version", $apk, '--repo', $repository, '--target', $head,
            '--title', "Karman $version", '--latest')
        if ($NotesFile) { $arguments += @('--notes-file', $NotesFile) } else { $arguments += '--generate-notes' }
        gh @arguments
        Assert-Success 'Private release publication'
    }
} finally {
    Remove-Item Env:WALLET_KEYSTORE, Env:WALLET_SIGNING_PASSWORD -ErrorAction SilentlyContinue
    Pop-Location
}
