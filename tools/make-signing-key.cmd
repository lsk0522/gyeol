<# :
@echo off
rem Double-click this file on Windows 10 or 11. The batch part only starts the PowerShell part below.
chcp 65001 >nul
set "GYEOL_SCRIPT=%~f0"
powershell -NoProfile -ExecutionPolicy Bypass -Command "iex ([IO.File]::ReadAllText($env:GYEOL_SCRIPT, [Text.Encoding]::UTF8))"
echo.
pause
exit /b
#>

# Makes the key that signs Gyeol, keeps it on this computer, and helps put a copy into GitHub Secrets.
# The key and its password are never shown on screen or sent anywhere by this script.
$ErrorActionPreference = 'Stop'

$secretName = 'GYEOL_SIGNING_KEY'
$secretPage = 'https://github.com/lsk0522/gyeol/settings/secrets/actions/new'
$folder = Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'Gyeol 서명 키'
$keyFile = Join-Path $folder 'gyeol-release.p12'
$passwordFile = Join-Path $folder '비밀번호.txt'

function New-Password {
    $letters = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789'
    $random = [Security.Cryptography.RandomNumberGenerator]::Create()
    $byte = New-Object byte[] 1
    $password = ''
    while ($password.Length -lt 32) {
        $random.GetBytes($byte)
        # Bytes past the last full round would make some letters more likely.
        if ($byte[0] -lt 256 - 256 % $letters.Length) { $password += $letters[$byte[0] % $letters.Length] }
    }
    $password
}

function New-SigningKey([string] $password) {
    $rsa = [Security.Cryptography.RSA]::Create(4096)
    $request = New-Object Security.Cryptography.X509Certificates.CertificateRequest(
        'CN=Gyeol', $rsa,
        [Security.Cryptography.HashAlgorithmName]::SHA256,
        [Security.Cryptography.RSASignaturePadding]::Pkcs1)
    $now = [DateTimeOffset]::UtcNow
    $certificate = $request.CreateSelfSigned($now.AddDays(-1), $now.AddYears(50))
    , $certificate.Export([Security.Cryptography.X509Certificates.X509ContentType]::Pfx, $password)
}

Write-Host ''
Write-Host '  Gyeol 서명 키 만들기' -ForegroundColor Cyan
Write-Host ''

if (Test-Path -LiteralPath $keyFile) {
    # A new key could not update the app, so an existing one is never replaced.
    if (-not (Test-Path -LiteralPath $passwordFile)) {
        Write-Host '  키는 있는데 비밀번호.txt가 없어요. 백업해 둔 폴더에서 되찾아 주세요.' -ForegroundColor Red
        return
    }
    Write-Host '  이미 만든 키가 있어서 그대로 씁니다.'
} else {
    Write-Host '  키를 만드는 중이에요. 몇 초 걸려요.'
    New-Item -ItemType Directory -Force -Path $folder | Out-Null
    $password = New-Password
    $key = New-SigningKey $password
    [IO.File]::WriteAllText($passwordFile, $password)
    [IO.File]::WriteAllBytes($keyFile, $key)
}

$password = [IO.File]::ReadAllText($passwordFile).Trim()
$secret = $password + ':' + [Convert]::ToBase64String([IO.File]::ReadAllBytes($keyFile))

Write-Host "  저장한 곳: $folder" -ForegroundColor Green
Write-Host ''
Write-Host '  이제 GitHub에 넣을 차례예요. 붙여넣기만 두 번 하면 됩니다.'
Write-Host ''
Read-Host '  1. Enter를 누르면 GitHub 페이지가 열려요' | Out-Null
Set-Clipboard -Value $secretName
Start-Process $secretPage
Write-Host ''
Write-Host '     로그인하라고 나오면 로그인해 주세요.'
Write-Host '     Name 칸을 누르고 Ctrl+V 하세요.'
Write-Host ''
Read-Host '  2. Name을 붙여넣었으면 이 창에서 Enter를 누르세요' | Out-Null
Set-Clipboard -Value $secret
Write-Host ''
Write-Host '     Secret 칸을 누르고 Ctrl+V 하세요. 아주 긴 글자가 들어가면 맞아요.'
Write-Host '     초록색 Add secret 버튼을 누르세요.'
Write-Host ''
Read-Host '  3. 버튼까지 눌렀으면 이 창에서 Enter를 누르세요' | Out-Null
Set-Clipboard -Value ' '
Start-Process explorer.exe "`"$folder`""

Write-Host ''
Write-Host '  끝났어요. 마지막으로 꼭 해 주세요.' -ForegroundColor Green
Write-Host '  방금 열린 폴더를 통째로 USB나 본인만 보는 클라우드에 하나 더 복사해 두세요.'
Write-Host '  이 폴더를 잃어버리면 이미 설치한 앱을 업데이트할 수 없어요.' -ForegroundColor Yellow
Write-Host '  이 폴더의 파일은 누구에게도 보내지 마세요. 채팅에 올려도 안 돼요.' -ForegroundColor Yellow
