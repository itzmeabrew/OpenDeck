#Requires -Version 7.2
param(
    [Parameter(Mandatory)][string]$Directory,
    [Parameter(Mandatory)][ValidatePattern('^[a-zA-Z0-9][a-zA-Z0-9.-]*$')][string]$DnsName,
    [Parameter(Mandatory)][string]$ListenAddress
)

$ErrorActionPreference = 'Stop'
$endpoint = [Net.IPEndPoint]::Parse($ListenAddress)
if ($endpoint.AddressFamily -ne [Net.Sockets.AddressFamily]::InterNetwork -or
    $endpoint.Address.Equals([Net.IPAddress]::Any) -or $endpoint.Port -eq 0) {
    throw 'Supply a specific LAN IPv4 address and a nonzero port.'
}
if (Test-Path -LiteralPath $Directory) {
    throw 'Choose a new directory so existing credentials cannot be overwritten.'
}
$directoryPath = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($Directory)
[IO.Directory]::CreateDirectory($directoryPath) | Out-Null

$key = [Security.Cryptography.ECDsa]::Create([Security.Cryptography.ECCurve+NamedCurves]::nistP256)
try {
    $request = [Security.Cryptography.X509Certificates.CertificateRequest]::new(
        "CN=$DnsName", $key, [Security.Cryptography.HashAlgorithmName]::SHA256)
    $names = [Security.Cryptography.X509Certificates.SubjectAlternativeNameBuilder]::new()
    $names.AddDnsName($DnsName)
    $names.AddIpAddress($endpoint.Address)
    $request.CertificateExtensions.Add($names.Build())
    $now = [DateTimeOffset]::UtcNow
    $certificate = $request.CreateSelfSigned($now.AddMinutes(-5), $now.AddYears(1))
    try {
        [IO.File]::WriteAllBytes((Join-Path $directoryPath 'certificate.der'), $certificate.RawData)
        [IO.File]::WriteAllBytes((Join-Path $directoryPath 'private-key.der'), $key.ExportPkcs8PrivateKey())
        $token = [Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32)).ToLowerInvariant()
        $config = @{
            listen = $ListenAddress
            token = $token
            certificate = 'certificate.der'
            private_key = 'private-key.der'
            terminal = $true
            shortcuts = @{
                'view-1' = @(49)
                'view-2' = @(50)
                'view-3' = @(51)
                'view-4' = @(52)
                'view-5' = @(53)
                'view-9' = @(57)
                'view-0' = @(48)
                'cut' = @(17, 88)
                'copy' = @(17, 67)
                'paste' = @(17, 86)
                'task-manager' = @(17, 16, 27)
            }
        }
        $config | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $directoryPath 'agent.json') -Encoding utf8NoBOM
        $pin = $certificate.GetCertHashString([Security.Cryptography.HashAlgorithmName]::SHA256)
        Write-Output "URL: wss://$ListenAddress/opendeck/v1"
        Write-Output "Certificate SHA-256: $pin"
        Write-Output "Pairing token: $token"
    } finally {
        $certificate.Dispose()
    }
} finally {
    $key.Dispose()
}

